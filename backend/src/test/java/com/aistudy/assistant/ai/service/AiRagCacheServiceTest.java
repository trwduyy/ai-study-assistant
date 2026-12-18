package com.aistudy.assistant.ai.service;

import com.aistudy.assistant.ai.service.ChunkGroundingService.ChunkCandidate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class AiRagCacheServiceTest {

    @Test
    @DisplayName("BoundedTtlCache evicts LRU entries when capacity is exceeded and expires entries after TTL")
    void boundedTtlCache_EnforcesLruAndTtl() {
        AtomicLong clock = new AtomicLong(1_000_000_000L);
        BoundedTtlCache<String, String> cache = new BoundedTtlCache<>(2, 10L, clock::get);

        cache.put("k1", "v1");
        cache.put("k2", "v2");
        assertEquals("v1", cache.get("k1")); // k1 becomes most recently used; k2 is LRU

        cache.put("k3", "v3"); // evicts k2
        assertNull(cache.get("k2"));
        assertEquals("v1", cache.get("k1"));
        assertEquals("v3", cache.get("k3"));

        // Advance clock past 10s TTL
        clock.addAndGet(11_000_000_000L);
        assertNull(cache.get("k1"));
        assertNull(cache.get("k3"));
    }

    @Test
    @DisplayName("AiRagCacheService normalizes query keys and evicts material chunks & embeddings cleanly")
    void ragCacheService_NormalizesQueryAndEvictsMaterial() {
        AiRagCacheService cacheService = new AiRagCacheService();

        cacheService.putQueryEmbedding("  TCP   Sliding   Window  ", "text-embedding-004", new float[]{0.5f, 0.5f});
        float[] hit = cacheService.getQueryEmbedding("tcp sliding window", "text-embedding-004");
        assertNotNull(hit);
        assertArrayEquals(new float[]{0.5f, 0.5f}, hit);
        assertNull(cacheService.getQueryEmbedding("tcp sliding window", "other-model"));

        ChunkCandidate chunk = new ChunkCandidate(10L, 401L, "doc.pdf", 1, 1, "content", 0);
        cacheService.putMaterialChunks(401L, List.of(chunk));
        cacheService.putMaterialEmbeddings(401L, "text-embedding-004", Map.of(10L, new float[]{1f, 0f}));

        assertNotNull(cacheService.getMaterialChunks(401L));
        assertNotNull(cacheService.getMaterialEmbeddings(401L, "text-embedding-004"));

        cacheService.evictMaterial(401L);

        assertNull(cacheService.getMaterialChunks(401L));
        assertNull(cacheService.getMaterialEmbeddings(401L, "text-embedding-004"));
    }
}
