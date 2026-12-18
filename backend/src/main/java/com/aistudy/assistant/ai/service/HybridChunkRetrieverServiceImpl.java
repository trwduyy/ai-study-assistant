package com.aistudy.assistant.ai.service;

import com.aistudy.assistant.ai.entity.MaterialChunkEmbedding;
import com.aistudy.assistant.ai.integration.GeminiClientService;
import com.aistudy.assistant.ai.repository.MaterialChunkEmbeddingRepository;
import com.aistudy.assistant.ai.service.ChunkGroundingService.ChunkCandidate;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Hybrid RAG retriever combining semantic cosine similarity over {@code material_chunk_embeddings}
 * with lexical keyword scoring, bounded LRU+TTL caches for query vectors and per-material chunk vectors,
 * and automatic fallback to lexical retrieval when embeddings are absent or Gemini is unavailable.
 */
@Slf4j
@Service
public class HybridChunkRetrieverServiceImpl implements ChunkRetrieverService {

    private static final double SEMANTIC_WEIGHT = 0.75;
    private static final double KEYWORD_WEIGHT = 0.25;

    private final MaterialChunkEmbeddingRepository embeddingRepository;
    private final GeminiClientService geminiClientService;
    private final ChunkGroundingService chunkGroundingService;
    private final ObjectMapper objectMapper;
    private final AiRagCacheService ragCacheService;
    private final double minScore;

    @Autowired
    public HybridChunkRetrieverServiceImpl(
            MaterialChunkEmbeddingRepository embeddingRepository,
            GeminiClientService geminiClientService,
            ChunkGroundingService chunkGroundingService,
            ObjectMapper objectMapper,
            AiRagCacheService ragCacheService,
            @Value("${app.rag.min-score:0.45}") double minScore) {
        this.embeddingRepository = embeddingRepository;
        this.geminiClientService = geminiClientService;
        this.chunkGroundingService = chunkGroundingService;
        this.objectMapper = objectMapper;
        this.ragCacheService = ragCacheService != null ? ragCacheService : new AiRagCacheService();
        this.minScore = Math.max(0.0, Math.min(1.0, minScore));
    }

    public HybridChunkRetrieverServiceImpl(
            MaterialChunkEmbeddingRepository embeddingRepository,
            GeminiClientService geminiClientService,
            ChunkGroundingService chunkGroundingService,
            ObjectMapper objectMapper,
            double minScore) {
        this(
                embeddingRepository,
                geminiClientService,
                chunkGroundingService,
                objectMapper,
                new AiRagCacheService(),
                minScore
        );
    }

    @Override
    public List<ChunkCandidate> retrieveRelevantChunks(String query, List<ChunkCandidate> candidates, int topK) {
        return retrieveRelevantChunksWithStats(query, candidates, topK, null).chunks();
    }

    @Override
    public QueryEmbeddingOutcome prepareQueryEmbedding(String query) {
        if (!StringUtils.hasText(query) || !geminiClientService.isConfigured()) {
            return QueryEmbeddingOutcome.empty();
        }
        String embeddingModel = resolveEmbeddingModelKey();
        float[] cached = ragCacheService.getQueryEmbedding(query, embeddingModel);
        if (cached != null && cached.length > 0) {
            return new QueryEmbeddingOutcome(cached, 0L, true);
        }

        long startNs = System.nanoTime();
        try {
            float[] vector = geminiClientService.embedText(query);
            long elapsedMs = AiTelemetryLogger.elapsedMs(startNs);
            if (vector != null && vector.length > 0) {
                ragCacheService.putQueryEmbedding(query, embeddingModel, vector);
                return new QueryEmbeddingOutcome(vector, elapsedMs, false);
            }
            return new QueryEmbeddingOutcome(new float[0], elapsedMs, false);
        } catch (Exception ex) {
            long elapsedMs = AiTelemetryLogger.elapsedMs(startNs);
            log.warn("Failed to embed query for hybrid search; falling back to keyword retrieval: {}", ex.getMessage());
            return new QueryEmbeddingOutcome(new float[0], elapsedMs, false);
        }
    }

    @Override
    public RetrievalResult retrieveRelevantChunksWithStats(
            String query,
            List<ChunkCandidate> candidates,
            int topK,
            QueryEmbeddingOutcome precomputedQueryEmbedding) {
        if (!StringUtils.hasText(query) || candidates == null || candidates.isEmpty() || topK <= 0) {
            return new RetrievalResult(List.of(), 0L, 0L, false, false);
        }

        if (!geminiClientService.isConfigured()) {
            return new RetrievalResult(
                    chunkGroundingService.selectTopChunks(query, candidates, topK),
                    0L,
                    0L,
                    false,
                    false
            );
        }

        LoadedEmbeddings loaded = loadEmbeddingsWithStats(candidates);
        if (loaded.vectorsByChunkId().isEmpty()) {
            long embMs = precomputedQueryEmbedding != null ? precomputedQueryEmbedding.embeddingMs() : 0L;
            boolean qHit = precomputedQueryEmbedding != null && precomputedQueryEmbedding.cacheHit();
            return new RetrievalResult(
                    chunkGroundingService.selectTopChunks(query, candidates, topK),
                    loaded.dbReadMs(),
                    embMs,
                    loaded.cacheHit(),
                    qHit
            );
        }

        QueryEmbeddingOutcome queryOutcome = precomputedQueryEmbedding != null
                ? precomputedQueryEmbedding
                : prepareQueryEmbedding(query);

        float[] queryVector = queryOutcome.vector();
        if (queryVector == null || queryVector.length == 0) {
            return new RetrievalResult(
                    chunkGroundingService.selectTopChunks(query, candidates, topK),
                    loaded.dbReadMs(),
                    queryOutcome.embeddingMs(),
                    loaded.cacheHit(),
                    queryOutcome.cacheHit()
            );
        }

        List<ChunkCandidate> ranked = candidates.stream()
                .map(candidate -> {
                    float[] chunkVector = loaded.vectorsByChunkId().get(candidate.chunkId());
                    double keywordScore = chunkGroundingService.normalizedKeywordScore(query, candidate.content());
                    double hybridScore;
                    if (chunkVector != null && chunkVector.length > 0) {
                        double semantic = Math.max(0.0, cosineSimilarity(queryVector, chunkVector));
                        hybridScore = (SEMANTIC_WEIGHT * semantic) + (KEYWORD_WEIGHT * keywordScore);
                    } else {
                        hybridScore = keywordScore;
                    }
                    return new ScoredHybridChunk(candidate, hybridScore);
                })
                .filter(scored -> scored.score() >= minScore)
                .sorted(Comparator.comparingDouble(ScoredHybridChunk::score).reversed()
                        .thenComparingInt(s -> s.candidate().chunkIndex()))
                .limit(topK)
                .map(ScoredHybridChunk::candidate)
                .toList();

        return new RetrievalResult(
                ranked,
                loaded.dbReadMs(),
                queryOutcome.embeddingMs(),
                loaded.cacheHit(),
                queryOutcome.cacheHit()
        );
    }

    @Override
    public double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || a.length != b.length) {
            return 0.0;
        }
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        return denom == 0.0 ? 0.0 : dot / denom;
    }

    private LoadedEmbeddings loadEmbeddingsWithStats(List<ChunkCandidate> candidates) {
        String embeddingModel = resolveEmbeddingModelKey();
        Map<Long, List<Long>> chunkIdsByMaterial = new LinkedHashMap<>();
        Map<Long, Long> materialIdByChunkId = new HashMap<>();
        List<Long> uncachedChunkIds = new ArrayList<>();

        for (ChunkCandidate candidate : candidates) {
            if (candidate.chunkId() == null) {
                continue;
            }
            Long matId = candidate.materialId();
            if (matId == null) {
                uncachedChunkIds.add(candidate.chunkId());
            } else {
                chunkIdsByMaterial.computeIfAbsent(matId, ignored -> new ArrayList<>()).add(candidate.chunkId());
                materialIdByChunkId.put(candidate.chunkId(), matId);
            }
        }

        Map<Long, float[]> mergedVectors = new HashMap<>();
        List<Long> missedChunkIds = new ArrayList<>(uncachedChunkIds);
        Set<Long> missedMaterialIds = new LinkedHashSet<>();
        boolean anyCacheHit = false;

        for (Map.Entry<Long, List<Long>> entry : chunkIdsByMaterial.entrySet()) {
            Long matId = entry.getKey();
            Map<Long, float[]> cachedMap = ragCacheService.getMaterialEmbeddings(matId, embeddingModel);
            if (cachedMap != null) {
                anyCacheHit = true;
                for (Long chunkId : entry.getValue()) {
                    float[] vector = cachedMap.get(chunkId);
                    if (vector != null && vector.length > 0) {
                        mergedVectors.put(chunkId, vector);
                    }
                }
            } else {
                missedChunkIds.addAll(entry.getValue());
                missedMaterialIds.add(matId);
            }
        }

        if (missedChunkIds.isEmpty()) {
            return new LoadedEmbeddings(mergedVectors, 0L, anyCacheHit);
        }

        long dbStartNs = System.nanoTime();
        List<MaterialChunkEmbedding> rows = embeddingRepository.findByChunkIdIn(missedChunkIds);
        long dbReadMs = AiTelemetryLogger.elapsedMs(dbStartNs);

        Map<Long, Map<Long, float[]>> loadedByMaterial = new HashMap<>();
        if (rows != null) {
            for (MaterialChunkEmbedding row : rows) {
                if (row.getChunk() == null || row.getChunk().getId() == null) {
                    continue;
                }
                Long chunkId = row.getChunk().getId();
                float[] vector = deserializeVector(row.getEmbeddingJson());
                if (vector.length > 0) {
                    mergedVectors.put(chunkId, vector);
                    Long matId = materialIdByChunkId.get(chunkId);
                    if (matId != null) {
                        loadedByMaterial.computeIfAbsent(matId, ignored -> new HashMap<>()).put(chunkId, vector);
                    }
                }
            }
        }

        for (Long missedMatId : missedMaterialIds) {
            Map<Long, float[]> vectors = loadedByMaterial.getOrDefault(missedMatId, Map.of());
            ragCacheService.putMaterialEmbeddings(missedMatId, embeddingModel, vectors);
        }

        return new LoadedEmbeddings(mergedVectors, dbReadMs, anyCacheHit);
    }

    private String resolveEmbeddingModelKey() {
        String configured = geminiClientService.getEmbeddingModel();
        return StringUtils.hasText(configured) ? configured.trim() : "default";
    }

    private float[] deserializeVector(String json) {
        if (!StringUtils.hasText(json)) {
            return new float[0];
        }
        try {
            return objectMapper.readValue(json, float[].class);
        } catch (Exception ex) {
            log.warn("Failed to deserialize embedding vector: {}", ex.getMessage());
            return new float[0];
        }
    }

    private record LoadedEmbeddings(Map<Long, float[]> vectorsByChunkId, long dbReadMs, boolean cacheHit) {
    }

    private record ScoredHybridChunk(ChunkCandidate candidate, double score) {
    }
}
