package com.aistudy.assistant.ai.service;

import com.aistudy.assistant.ai.service.ChunkGroundingService.ChunkCandidate;

import java.util.List;

/**
 * Abstraction for retrieving relevant document chunks (swappable for external vector stores such as Qdrant/pgvector).
 */
public interface ChunkRetrieverService {

    record QueryEmbeddingOutcome(
            float[] vector,
            long embeddingMs,
            boolean cacheHit
    ) {
        public static QueryEmbeddingOutcome empty() {
            return new QueryEmbeddingOutcome(new float[0], 0L, false);
        }
    }

    record RetrievalResult(
            List<ChunkCandidate> chunks,
            long dbReadMs,
            long embeddingMs,
            boolean chunkEmbeddingCacheHit,
            boolean queryEmbeddingCacheHit
    ) {
        public boolean anyCacheHit() {
            return chunkEmbeddingCacheHit || queryEmbeddingCacheHit;
        }
    }

    List<ChunkCandidate> retrieveRelevantChunks(String query, List<ChunkCandidate> candidates, int topK);

    default QueryEmbeddingOutcome prepareQueryEmbedding(String query) {
        return QueryEmbeddingOutcome.empty();
    }

    default RetrievalResult retrieveRelevantChunksWithStats(
            String query,
            List<ChunkCandidate> candidates,
            int topK) {
        return retrieveRelevantChunksWithStats(query, candidates, topK, null);
    }

    default RetrievalResult retrieveRelevantChunksWithStats(
            String query,
            List<ChunkCandidate> candidates,
            int topK,
            QueryEmbeddingOutcome precomputedQueryEmbedding) {
        List<ChunkCandidate> chunks = retrieveRelevantChunks(query, candidates, topK);
        long embMs = precomputedQueryEmbedding != null ? precomputedQueryEmbedding.embeddingMs() : 0L;
        boolean qHit = precomputedQueryEmbedding != null && precomputedQueryEmbedding.cacheHit();
        return new RetrievalResult(chunks, 0L, embMs, false, qHit);
    }

    double cosineSimilarity(float[] a, float[] b);
}
