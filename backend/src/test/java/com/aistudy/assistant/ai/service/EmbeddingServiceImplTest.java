package com.aistudy.assistant.ai.service;

import com.aistudy.assistant.ai.integration.GeminiClientService;
import com.aistudy.assistant.ai.repository.MaterialChunkEmbeddingRepository;
import com.aistudy.assistant.learning.entity.Material;
import com.aistudy.assistant.learning.entity.MaterialChunk;
import com.aistudy.assistant.learning.repository.MaterialChunkRepository;
import com.aistudy.assistant.learning.repository.MaterialRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmbeddingServiceImplTest {

    @Mock
    private MaterialRepository materialRepository;
    @Mock
    private MaterialChunkRepository materialChunkRepository;
    @Mock
    private MaterialChunkEmbeddingRepository embeddingRepository;
    @Mock
    private GeminiClientService geminiClientService;
    @Mock
    private AiRagCacheService ragCacheService;

    @Test
    @DisplayName("generateEmbeddingsForMaterial delegates to shared GeminiClientService and evicts cached material embeddings")
    void generateEmbeddingsForMaterial_EvictsEmbeddingCacheAfterPersist() {
        TransactionTemplate immediateTx = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                return action.doInTransaction(new SimpleTransactionStatus());
            }

            @Override
            public void executeWithoutResult(Consumer<TransactionStatus> action) {
                action.accept(new SimpleTransactionStatus());
            }
        };

        EmbeddingServiceImpl service = new EmbeddingServiceImpl(
                materialRepository,
                materialChunkRepository,
                embeddingRepository,
                geminiClientService,
                new ObjectMapper(),
                immediateTx,
                ragCacheService
        );

        MaterialChunk chunk = MaterialChunk.builder().id(101L).content("TCP Sliding Window").build();
        when(geminiClientService.isConfigured()).thenReturn(true);
        when(geminiClientService.getEmbeddingModel()).thenReturn("text-embedding-004");
        when(materialChunkRepository.findByMaterialIdOrderByChunkIndexAsc(401L)).thenReturn(List.of(chunk));
        when(geminiClientService.embedBatch(List.of("TCP Sliding Window")))
                .thenReturn(List.of(new float[]{0.25f, 0.75f}));
        when(materialRepository.getReferenceById(401L)).thenReturn(Material.builder().id(401L).build());
        when(materialChunkRepository.getReferenceById(101L)).thenReturn(chunk);

        service.generateEmbeddingsForMaterial(401L);

        verify(embeddingRepository).deleteByMaterialId(401L);
        verify(embeddingRepository).saveAll(anyList());
        verify(ragCacheService).evictMaterialEmbeddings(401L);
    }
}
