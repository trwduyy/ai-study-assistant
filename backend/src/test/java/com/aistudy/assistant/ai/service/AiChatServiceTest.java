package com.aistudy.assistant.ai.service;

import com.aistudy.assistant.admin.service.AiQuotaService;
import com.aistudy.assistant.ai.dto.AiChatAnswerResponse;
import com.aistudy.assistant.ai.dto.AiSourceCitationResponse;
import com.aistudy.assistant.ai.dto.SendAiChatMessageRequest;
import com.aistudy.assistant.ai.entity.AiMessageRole;
import com.aistudy.assistant.ai.entity.MaterialChunkEmbedding;
import com.aistudy.assistant.ai.integration.GeminiClientService;
import com.aistudy.assistant.ai.integration.GeminiClientService.GeminiGenerationResult;
import com.aistudy.assistant.ai.integration.GeminiClientService.GeminiTask;
import com.aistudy.assistant.ai.integration.GeminiClientService.TokenUsage;
import com.aistudy.assistant.ai.mapper.AiMapper;
import com.aistudy.assistant.ai.repository.AiChatMessageRepository;
import com.aistudy.assistant.ai.repository.AiChatRepository;
import com.aistudy.assistant.ai.repository.AiMessageSourceRepository;
import com.aistudy.assistant.ai.repository.MaterialChunkEmbeddingRepository;
import com.aistudy.assistant.ai.service.AiChatTxService.ChatHistoryTurn;
import com.aistudy.assistant.ai.service.AiChatTxService.LoadedChatContext;
import com.aistudy.assistant.ai.service.AiChatTxService.SavedUserTurn;
import com.aistudy.assistant.ai.service.ChunkGroundingService.ChunkCandidate;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.entity.UserStatus;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.UserPrincipal;
import com.aistudy.assistant.learning.entity.MaterialChunk;
import com.aistudy.assistant.learning.repository.CourseRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiChatServiceTest {

    @Mock
    private AiChatRepository aiChatRepository;
    @Mock
    private AiChatMessageRepository aiChatMessageRepository;
    @Mock
    private AiMessageSourceRepository aiMessageSourceRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CourseRepository courseRepository;
    @Mock
    private AiChatTxService aiChatTxService;
    @Mock
    private GeminiClientService geminiClientService;
    @Mock
    private MaterialChunkEmbeddingRepository embeddingRepository;
    @Mock
    private AiQuotaService aiQuotaService;

    private HybridChunkRetrieverServiceImpl retrieverService;
    private AiChatServiceImpl aiChatService;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        retrieverService = new HybridChunkRetrieverServiceImpl(
                embeddingRepository,
                geminiClientService,
                new ChunkGroundingService(),
                objectMapper,
                new AiRagCacheService(),
                0.45
        );
        aiChatService = new AiChatServiceImpl(
                aiChatRepository,
                aiChatMessageRepository,
                aiMessageSourceRepository,
                userRepository,
                courseRepository,
                aiChatTxService,
                retrieverService,
                geminiClientService,
                new AiMapper(),
                objectMapper,
                aiQuotaService
        );

        User student = User.builder()
                .id(10L)
                .email("student@aistudy.local")
                .passwordHash("hash")
                .fullName("Sinh Viên")
                .role(UserRole.STUDENT)
                .status(UserStatus.ACTIVE)
                .build();
        UserPrincipal principal = UserPrincipal.create(student);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("sendMessage returns fixed not-enough-info response with grounded=false when no chunk matches")
    void sendMessage_ReturnsNotEnoughInfoWhenNoMatchingChunk() {
        ChunkCandidate unrelatedChunk = new ChunkCandidate(
                880L,
                401L,
                "Giai-thuat.pdf",
                3,
                4,
                "Thuật toán QuickSort chia để trị chọn pivot để phân hoạch mảng.",
                0
        );
        SavedUserTurn savedTurn = new SavedUserTurn(501L, 9001L, List.of(401L));
        LoadedChatContext context = new LoadedChatContext(
                List.of(unrelatedChunk),
                List.of(new ChatHistoryTurn(AiMessageRole.USER, "Chào AI")),
                2L,
                false
        );

        when(aiChatTxService.saveUserTurnAndResolveMaterials(eq(501L), eq(10L), anyString(), any()))
                .thenReturn(savedTurn);
        when(aiChatTxService.loadChatContext(501L, 9001L, List.of(401L)))
                .thenReturn(context);
        when(geminiClientService.getModel()).thenReturn("gemini-4-hydrogen");
        when(aiChatTxService.saveAssistantTurn(
                eq(501L),
                eq(AiChatServiceImpl.NOT_ENOUGH_INFO_ANSWER),
                eq(false),
                eq(List.of()),
                anyString(),
                eq("gemini-4-hydrogen"),
                eq(AiChatServiceImpl.PROMPT_VERSION_CHAT)))
                .thenReturn(new AiChatAnswerResponse(
                        5523L,
                        AiChatServiceImpl.NOT_ENOUGH_INFO_ANSWER,
                        false,
                        List.of(),
                        "Bạn có thể bật tùy chọn tham khảo kiến thức ngoài để AI giải thích mở rộng.",
                        "gemini-4-hydrogen",
                        AiChatServiceImpl.PROMPT_VERSION_CHAT,
                        Instant.now()
                ));

        AiChatAnswerResponse response = aiChatService.sendMessage(
                501L,
                new SendAiChatMessageRequest("Giao thức OSPF định tuyến trạng thái liên kết như thế nào?", List.of(401L), false)
        );

        assertFalse(response.grounded());
        assertEquals(AiChatServiceImpl.NOT_ENOUGH_INFO_ANSWER, response.answer());
        assertTrue(response.sources().isEmpty());
        verify(geminiClientService, never()).generateStructuredJsonWithMetadata(any(), any(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("sendMessage cites matching chunks and keeps grounded=true when evidence exists")
    void sendMessage_ReturnsGroundedAnswerWithCitations() {
        ChunkCandidate tcpChunk = new ChunkCandidate(
                884L,
                401L,
                "Mang-may-tinh-chuong-3.pdf",
                14,
                14,
                "TCP là giao thức hướng kết nối, đảm bảo độ tin cậy và kiểm soát luồng bằng Sliding Window.",
                3
        );
        SavedUserTurn savedTurn = new SavedUserTurn(501L, 9002L, List.of(401L));
        LoadedChatContext context = new LoadedChatContext(List.of(tcpChunk), List.of(), 1L, false);

        when(aiChatTxService.saveUserTurnAndResolveMaterials(eq(501L), eq(10L), anyString(), any()))
                .thenReturn(savedTurn);
        when(aiChatTxService.loadChatContext(501L, 9002L, List.of(401L)))
                .thenReturn(context);
        when(geminiClientService.getModel()).thenReturn("gemini-4-hydrogen");
        when(geminiClientService.generateStructuredJsonWithMetadata(
                eq(GeminiTask.CHAT), eq("gemini-4-hydrogen"), anyString(), anyString(), any()))
                .thenReturn(new GeminiGenerationResult(
                        """
                        {
                            "grounded": true,
                            "answer": "Theo tài liệu, TCP là giao thức hướng kết nối và dùng Sliding Window để kiểm soát luồng.",
                            "citedChunkIds": [884],
                            "aiAddedNote": null
                        }
                        """,
                        "gemini-4-hydrogen",
                        new TokenUsage(300, 60, 0, 200)
                ));
        when(aiChatTxService.saveAssistantTurn(
                eq(501L),
                anyString(),
                eq(true),
                anyList(),
                any(),
                eq("gemini-4-hydrogen"),
                eq(AiChatServiceImpl.PROMPT_VERSION_CHAT)))
                .thenAnswer(inv -> {
                    @SuppressWarnings("unchecked")
                    List<ChunkCandidate> chunks = inv.getArgument(3);
                    assertEquals(1, chunks.size());
                    assertEquals(884L, chunks.get(0).chunkId());
                    return new AiChatAnswerResponse(
                            5521L,
                            inv.getArgument(1),
                            true,
                            List.of(new AiSourceCitationResponse(
                                    401L, "Mang-may-tinh-chuong-3.pdf", 14, 884L)),
                            null,
                            "gemini-4-hydrogen",
                            AiChatServiceImpl.PROMPT_VERSION_CHAT,
                            Instant.now()
                    );
                });

        AiChatAnswerResponse response = aiChatService.sendMessage(
                501L,
                new SendAiChatMessageRequest("TCP kiểm soát luồng bằng cơ chế nào?", List.of(401L), false)
        );

        assertTrue(response.grounded());
        assertEquals(1, response.sources().size());
        assertEquals(884L, response.sources().get(0).chunkId());
        assertEquals(14, response.sources().get(0).page());
        verify(aiChatTxService).saveAssistantTurn(any(), anyString(), anyBoolean(), anyList(), any(), anyString(), anyString());
    }

    @Test
    @DisplayName("sendMessage runs query embedding and DB context load concurrently and places fixed chunks before history/question")
    void sendMessage_RunsParallelPreprocessingAndOrdersContextFirst() {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            ObjectMapper objectMapper = new ObjectMapper();
            AiChatServiceImpl parallelChatService = new AiChatServiceImpl(
                    aiChatRepository,
                    aiChatMessageRepository,
                    aiMessageSourceRepository,
                    userRepository,
                    courseRepository,
                    aiChatTxService,
                    retrieverService,
                    geminiClientService,
                    new AiMapper(),
                    objectMapper,
                    aiQuotaService,
                    executor,
                    5,
                    10000,
                    1600
            );

            ChunkCandidate c2 = new ChunkCandidate(202L, 401L, "Doc.pdf", 2, 2, "TCP Sliding Window flow control.", 1);
            ChunkCandidate c1 = new ChunkCandidate(201L, 401L, "Doc.pdf", 1, 1, "TCP header format and ports.", 0);
            SavedUserTurn savedTurn = new SavedUserTurn(501L, 9003L, List.of(401L));
            LoadedChatContext context = new LoadedChatContext(
                    List.of(c2, c1),
                    List.of(new ChatHistoryTurn(AiMessageRole.USER, "Lượt trước hỏi về TCP")),
                    4L,
                    false
            );
            MaterialChunkEmbedding emb1 = MaterialChunkEmbedding.builder()
                    .chunk(MaterialChunk.builder().id(201L).build())
                    .embeddingJson("[0.9, 0.1]")
                    .build();
            MaterialChunkEmbedding emb2 = MaterialChunkEmbedding.builder()
                    .chunk(MaterialChunk.builder().id(202L).build())
                    .embeddingJson("[1.0, 0.0]")
                    .build();

            CountDownLatch concurrentBarrier = new CountDownLatch(2);
            when(geminiClientService.isConfigured()).thenReturn(true);
            when(geminiClientService.getEmbeddingModel()).thenReturn("text-embedding-004");
            when(geminiClientService.getModel()).thenReturn("gemini-4-hydrogen");
            when(aiChatTxService.saveUserTurnAndResolveMaterials(eq(501L), eq(10L), anyString(), any()))
                    .thenReturn(savedTurn);

            when(geminiClientService.embedText("TCP Sliding Window là gì?")).thenAnswer(inv -> {
                concurrentBarrier.countDown();
                assertTrue(concurrentBarrier.await(2, TimeUnit.SECONDS), "embedText must run concurrently with loadChatContext");
                return new float[]{1.0f, 0.0f};
            });
            when(aiChatTxService.loadChatContext(501L, 9003L, List.of(401L))).thenAnswer(inv -> {
                concurrentBarrier.countDown();
                assertTrue(concurrentBarrier.await(2, TimeUnit.SECONDS), "loadChatContext must run concurrently with embedText");
                return context;
            });
            when(embeddingRepository.findByChunkIdIn(anyList())).thenReturn(List.of(emb2, emb1));

            ArgumentCaptor<String> userPromptCaptor = ArgumentCaptor.forClass(String.class);
            when(geminiClientService.generateStructuredJsonWithMetadata(
                    eq(GeminiTask.CHAT), eq("gemini-4-hydrogen"), anyString(), userPromptCaptor.capture(), any()))
                    .thenReturn(new GeminiGenerationResult(
                            "{\"grounded\":true,\"answer\":\"Sliding Window\",\"citedChunkIds\":[202]}",
                            "gemini-4-hydrogen",
                            new TokenUsage(500, 40, 0, 350)
                    ));
            when(aiChatTxService.saveAssistantTurn(any(), anyString(), anyBoolean(), anyList(), any(), anyString(), anyString()))
                    .thenReturn(new AiChatAnswerResponse(
                            5529L, "Sliding Window", true, List.of(), null,
                            "gemini-4-hydrogen", AiChatServiceImpl.PROMPT_VERSION_CHAT, Instant.now()
                    ));

            parallelChatService.sendMessage(
                    501L,
                    new SendAiChatMessageRequest("TCP Sliding Window là gì?", List.of(401L), false)
            );

            String prompt = userPromptCaptor.getValue();
            int docsPos = prompt.indexOf("Tài liệu tham chiếu:");
            int chunk1Pos = prompt.indexOf("chunkId=201");
            int chunk2Pos = prompt.indexOf("chunkId=202");
            int historyPos = prompt.indexOf("Hội thoại gần nhất:");
            int questionPos = prompt.indexOf("Câu hỏi:");
            assertTrue(docsPos >= 0 && docsPos < chunk1Pos && chunk1Pos < chunk2Pos);
            assertTrue(chunk2Pos < historyPos && historyPos < questionPos);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("streamMessageWithSink emits sources, delta chunks, and final done response after saving DB")
    @SuppressWarnings("unchecked")
    void streamMessageWithSink_StreamsSourcesDeltasAndDone() {
        ChunkCandidate tcpChunk = new ChunkCandidate(
                884L, 401L, "Mang.pdf", 14, 14,
                "TCP kiểm soát luồng bằng Sliding Window.", 0
        );
        SavedUserTurn savedTurn = new SavedUserTurn(501L, 9010L, List.of(401L));
        LoadedChatContext context = new LoadedChatContext(List.of(tcpChunk), List.of(), 1L, false);

        when(aiChatTxService.saveUserTurnAndResolveMaterials(eq(501L), eq(10L), anyString(), any()))
                .thenReturn(savedTurn);
        when(aiChatTxService.loadChatContext(501L, 9010L, List.of(401L)))
                .thenReturn(context);
        when(geminiClientService.getModel()).thenReturn("gemini-4-hydrogen");
        when(geminiClientService.streamGenerateText(
                eq(GeminiTask.CHAT), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any(BooleanSupplier.class)))
                .thenAnswer(inv -> {
                    Consumer<String> deltaConsumer = inv.getArgument(4);
                    deltaConsumer.accept("TCP dùng ");
                    deltaConsumer.accept("Sliding Window.\n\nPhần giải thích thêm của AI: Giúp tránh tràn bộ đệm.");
                    return new GeminiGenerationResult(
                            "TCP dùng Sliding Window.\n\nPhần giải thích thêm của AI: Giúp tránh tràn bộ đệm.",
                            "gemini-4-hydrogen",
                            new TokenUsage(300, 30, 0, 100)
                    );
                });
        when(aiChatTxService.saveAssistantTurn(
                eq(501L),
                eq("TCP dùng Sliding Window."),
                eq(true),
                anyList(),
                eq("Phần giải thích thêm của AI: Giúp tránh tràn bộ đệm."),
                eq("gemini-4-hydrogen"),
                eq(AiChatServiceImpl.PROMPT_VERSION_CHAT)))
                .thenReturn(new AiChatAnswerResponse(
                        7001L,
                        "TCP dùng Sliding Window.",
                        true,
                        List.of(new AiSourceCitationResponse(401L, "Mang.pdf", 14, 884L)),
                        "Phần giải thích thêm của AI: Giúp tránh tràn bộ đệm.",
                        "gemini-4-hydrogen",
                        AiChatServiceImpl.PROMPT_VERSION_CHAT,
                        Instant.now()
                ));

        RecordingSink sink = new RecordingSink();
        aiChatService.streamMessageWithSink(
                501L,
                new SendAiChatMessageRequest("TCP kiểm soát luồng bằng gì?", List.of(401L), true),
                sink
        );

        assertTrue(sink.completed);
        assertEquals(1, sink.sources.size());
        assertTrue(sink.grounded);
        assertEquals(2, sink.deltas.size());
        assertEquals(7001L, sink.doneResponse.messageId());
        assertEquals("Phần giải thích thêm của AI: Giúp tránh tràn bộ đệm.", sink.doneResponse.aiAddedNote());
    }

    @Test
    @DisplayName("streamMessageWithSink returns immediate not-enough-info without calling Gemini when ungrounded")
    void streamMessageWithSink_NoMatchingChunk_SkipsGemini() {
        ChunkCandidate unrelated = new ChunkCandidate(880L, 401L, "Doc.pdf", 1, 1, "QuickSort chia để trị.", 0);
        SavedUserTurn savedTurn = new SavedUserTurn(501L, 9011L, List.of(401L));
        LoadedChatContext context = new LoadedChatContext(List.of(unrelated), List.of(), 1L, false);

        when(aiChatTxService.saveUserTurnAndResolveMaterials(eq(501L), eq(10L), anyString(), any()))
                .thenReturn(savedTurn);
        when(aiChatTxService.loadChatContext(501L, 9011L, List.of(401L))).thenReturn(context);
        when(geminiClientService.getModel()).thenReturn("gemini-4-hydrogen");
        when(aiChatTxService.saveAssistantTurn(
                eq(501L),
                eq(AiChatServiceImpl.NOT_ENOUGH_INFO_ANSWER),
                eq(false),
                eq(List.of()),
                anyString(),
                eq("gemini-4-hydrogen"),
                eq(AiChatServiceImpl.PROMPT_VERSION_CHAT)))
                .thenReturn(new AiChatAnswerResponse(
                        7002L,
                        AiChatServiceImpl.NOT_ENOUGH_INFO_ANSWER,
                        false,
                        List.of(),
                        "Bạn có thể bật tùy chọn tham khảo kiến thức ngoài để AI giải thích mở rộng.",
                        "gemini-4-hydrogen",
                        AiChatServiceImpl.PROMPT_VERSION_CHAT,
                        Instant.now()
                ));

        RecordingSink sink = new RecordingSink();
        aiChatService.streamMessageWithSink(
                501L,
                new SendAiChatMessageRequest("Giao thức OSPF hoạt động ra sao?", List.of(401L), false),
                sink
        );

        assertTrue(sink.completed);
        assertFalse(sink.grounded);
        assertTrue(sink.sources.isEmpty());
        assertEquals(List.of(AiChatServiceImpl.NOT_ENOUGH_INFO_ANSWER), sink.deltas);
        assertEquals(AiChatServiceImpl.NOT_ENOUGH_INFO_ANSWER, sink.doneResponse.answer());
        verify(geminiClientService, never()).streamGenerateText(any(), any(), anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("streamMessageWithSink emits standard error SSE event when Gemini times out")
    void streamMessageWithSink_GeminiTimeout_EmitsErrorEvent() {
        ChunkCandidate tcpChunk = new ChunkCandidate(
                884L, 401L, "Mang.pdf", 14, 14,
                "TCP kiểm soát luồng bằng Sliding Window.", 0
        );
        SavedUserTurn savedTurn = new SavedUserTurn(501L, 9012L, List.of(401L));
        LoadedChatContext context = new LoadedChatContext(List.of(tcpChunk), List.of(), 1L, false);

        when(aiChatTxService.saveUserTurnAndResolveMaterials(eq(501L), eq(10L), anyString(), any()))
                .thenReturn(savedTurn);
        when(aiChatTxService.loadChatContext(501L, 9012L, List.of(401L))).thenReturn(context);
        when(geminiClientService.getModel()).thenReturn("gemini-4-hydrogen");
        when(geminiClientService.streamGenerateText(
                eq(GeminiTask.CHAT), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any(BooleanSupplier.class)))
                .thenThrow(new AppException(ErrorCode.AI_TIMEOUT));

        RecordingSink sink = new RecordingSink();
        aiChatService.streamMessageWithSink(
                501L,
                new SendAiChatMessageRequest("TCP kiểm soát luồng bằng gì?", List.of(401L), false),
                sink
        );

        assertTrue(sink.completed);
        assertEquals("AI_TIMEOUT", sink.errorCode);
        assertEquals(504, sink.errorStatus);
        verify(aiChatTxService, never()).saveAssistantTurn(any(), anyString(), anyBoolean(), anyList(), any(), anyString(), anyString());
    }

    private static final class RecordingSink implements AiChatServiceImpl.ChatStreamSink {
        boolean grounded;
        List<AiSourceCitationResponse> sources = List.of();
        final List<String> deltas = new ArrayList<>();
        AiChatAnswerResponse doneResponse;
        String errorCode;
        int errorStatus;
        boolean completed;

        @Override
        public void onSources(boolean grounded, List<AiSourceCitationResponse> sources) {
            this.grounded = grounded;
            this.sources = sources != null ? sources : List.of();
        }

        @Override
        public void onDelta(String text) {
            deltas.add(text);
        }

        @Override
        public void onDone(AiChatAnswerResponse response) {
            this.doneResponse = response;
        }

        @Override
        public void onError(String code, String message, int status) {
            this.errorCode = code;
            this.errorStatus = status;
        }

        @Override
        public void complete() {
            this.completed = true;
        }

        @Override
        public boolean isDisconnected() {
            return false;
        }
    }
}
