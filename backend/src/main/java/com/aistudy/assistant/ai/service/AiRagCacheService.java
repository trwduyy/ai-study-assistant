package com.aistudy.assistant.ai.service;

import com.aistudy.assistant.ai.service.ChunkGroundingService.ChunkCandidate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Bounded LRU + TTL in-memory cache for RAG query embeddings, material chunks, chunk embeddings,
 * and contentHash-keyed explanations.
 */
@Service
public class AiRagCacheService {

    private static final int DEFAULT_QUERY_MAX_ENTRIES = 1000;
    private static final int DEFAULT_MATERIAL_MAX_ENTRIES = 500;
    private static final int DEFAULT_EXPLANATION_MAX_ENTRIES = 500;
    private static final long DEFAULT_TTL_SECONDS = 1800L;
    private static final long DEFAULT_EXPLANATION_TTL_SECONDS = 3600L;

    private final BoundedTtlCache<QueryEmbeddingKey, float[]> queryEmbeddingCache;
    private final BoundedTtlCache<Long, List<ChunkCandidate>> materialChunksCache;
    private final BoundedTtlCache<MaterialEmbeddingKey, Map<Long, float[]>> materialEmbeddingsCache;
    private final BoundedTtlCache<ExplanationCacheKey, CachedExplanation> explanationCache;

    @Autowired
    public AiRagCacheService(
            @Value("${app.rag.cache.query-embedding-max-entries:1000}") int queryMaxEntries,
            @Value("${app.rag.cache.query-embedding-ttl-seconds:1800}") long queryTtlSeconds,
            @Value("${app.rag.cache.material-max-entries:500}") int materialMaxEntries,
            @Value("${app.rag.cache.material-ttl-seconds:1800}") long materialTtlSeconds,
            @Value("${app.rag.cache.explanation-max-entries:500}") int explanationMaxEntries,
            @Value("${app.rag.cache.explanation-ttl-seconds:3600}") long explanationTtlSeconds) {
        this(
                queryMaxEntries,
                queryTtlSeconds,
                materialMaxEntries,
                materialTtlSeconds,
                explanationMaxEntries,
                explanationTtlSeconds,
                System::nanoTime
        );
    }

    public AiRagCacheService() {
        this(
                DEFAULT_QUERY_MAX_ENTRIES,
                DEFAULT_TTL_SECONDS,
                DEFAULT_MATERIAL_MAX_ENTRIES,
                DEFAULT_TTL_SECONDS,
                DEFAULT_EXPLANATION_MAX_ENTRIES,
                DEFAULT_EXPLANATION_TTL_SECONDS,
                System::nanoTime
        );
    }

    AiRagCacheService(
            int queryMaxEntries,
            long queryTtlSeconds,
            int materialMaxEntries,
            long materialTtlSeconds,
            int explanationMaxEntries,
            long explanationTtlSeconds,
            LongSupplier nanoClock) {
        this.queryEmbeddingCache = new BoundedTtlCache<>(queryMaxEntries, queryTtlSeconds, nanoClock);
        this.materialChunksCache = new BoundedTtlCache<>(materialMaxEntries, materialTtlSeconds, nanoClock);
        this.materialEmbeddingsCache = new BoundedTtlCache<>(materialMaxEntries, materialTtlSeconds, nanoClock);
        this.explanationCache = new BoundedTtlCache<>(explanationMaxEntries, explanationTtlSeconds, nanoClock);
    }

    public static AiRagCacheService disabled() {
        return new AiRagCacheService(0, 0L, 0, 0L, 0, 0L, System::nanoTime);
    }

    public float[] getQueryEmbedding(String query, String embeddingModel) {
        if (!StringUtils.hasText(query) || !StringUtils.hasText(embeddingModel)) {
            return null;
        }
        float[] cached = queryEmbeddingCache.get(new QueryEmbeddingKey(normalizeQuery(query), embeddingModel.trim()));
        return cached != null ? Arrays.copyOf(cached, cached.length) : null;
    }

    public void putQueryEmbedding(String query, String embeddingModel, float[] vector) {
        if (!StringUtils.hasText(query) || !StringUtils.hasText(embeddingModel) || vector == null || vector.length == 0) {
            return;
        }
        queryEmbeddingCache.put(
                new QueryEmbeddingKey(normalizeQuery(query), embeddingModel.trim()),
                Arrays.copyOf(vector, vector.length)
        );
    }

    public List<ChunkCandidate> getMaterialChunks(Long materialId) {
        if (materialId == null) {
            return null;
        }
        return materialChunksCache.get(materialId);
    }

    public void putMaterialChunks(Long materialId, List<ChunkCandidate> chunks) {
        if (materialId == null || chunks == null) {
            return;
        }
        materialChunksCache.put(materialId, List.copyOf(chunks));
    }

    public Map<Long, float[]> getMaterialEmbeddings(Long materialId, String embeddingModel) {
        if (materialId == null || !StringUtils.hasText(embeddingModel)) {
            return null;
        }
        return materialEmbeddingsCache.get(new MaterialEmbeddingKey(materialId, embeddingModel.trim()));
    }

    public void putMaterialEmbeddings(Long materialId, String embeddingModel, Map<Long, float[]> vectorsByChunkId) {
        if (materialId == null || !StringUtils.hasText(embeddingModel) || vectorsByChunkId == null) {
            return;
        }
        Map<Long, float[]> copy = new HashMap<>(Math.max(16, (int) (vectorsByChunkId.size() / 0.75f) + 1));
        vectorsByChunkId.forEach((chunkId, vector) -> {
            if (chunkId != null && vector != null && vector.length > 0) {
                copy.put(chunkId, Arrays.copyOf(vector, vector.length));
            }
        });
        materialEmbeddingsCache.put(new MaterialEmbeddingKey(materialId, embeddingModel.trim()), Map.copyOf(copy));
    }

    public CachedExplanation getExplanation(
            String contentHash,
            String concept,
            String contextSnippet,
            boolean allowExternalKnowledge) {
        if (!StringUtils.hasText(contentHash) || !StringUtils.hasText(concept)) {
            return null;
        }
        return explanationCache.get(buildExplanationKey(contentHash, concept, contextSnippet, allowExternalKnowledge));
    }

    public void putExplanation(
            String contentHash,
            String concept,
            String contextSnippet,
            boolean allowExternalKnowledge,
            CachedExplanation cachedExplanation) {
        if (!StringUtils.hasText(contentHash) || !StringUtils.hasText(concept) || cachedExplanation == null) {
            return;
        }
        explanationCache.put(
                buildExplanationKey(contentHash, concept, contextSnippet, allowExternalKnowledge),
                cachedExplanation
        );
    }

    public void evictMaterial(Long materialId) {
        if (materialId == null) {
            return;
        }
        materialChunksCache.invalidate(materialId);
        evictMaterialEmbeddings(materialId);
    }

    public void evictMaterialEmbeddings(Long materialId) {
        if (materialId == null) {
            return;
        }
        materialEmbeddingsCache.invalidateIf(key -> Objects.equals(key.materialId(), materialId));
    }

    public static String normalizeQuery(String query) {
        if (!StringUtils.hasText(query)) {
            return "";
        }
        return query.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public static String normalizeConcept(String concept) {
        return normalizeQuery(concept);
    }

    public static String normalizeContextSnippet(String contextSnippet) {
        if (!StringUtils.hasText(contextSnippet)) {
            return "";
        }
        return contextSnippet.trim().replaceAll("\\s+", " ");
    }

    private ExplanationCacheKey buildExplanationKey(
            String contentHash,
            String concept,
            String contextSnippet,
            boolean allowExternalKnowledge) {
        return new ExplanationCacheKey(
                contentHash.trim(),
                normalizeConcept(concept),
                normalizeContextSnippet(contextSnippet),
                allowExternalKnowledge
        );
    }

    private record QueryEmbeddingKey(String normalizedQuery, String embeddingModel) {
    }

    private record MaterialEmbeddingKey(Long materialId, String embeddingModel) {
    }

    private record ExplanationCacheKey(
            String contentHash,
            String normalizedConcept,
            String normalizedContextSnippet,
            boolean allowExternalKnowledge
    ) {
    }

    public record CachedExplanation(
            Long sourceMaterialId,
            String explanation,
            boolean grounded,
            List<CachedExplanationSource> sources,
            String aiAddedNote,
            String model,
            String promptVersion
    ) {
    }

    public record CachedExplanationSource(
            Long materialId,
            String fileName,
            Integer page,
            Long chunkId
    ) {
    }
}
