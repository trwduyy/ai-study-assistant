package com.aistudy.assistant.ai.worker;

import com.aistudy.assistant.ai.dto.AiJobStreamEvent;
import com.aistudy.assistant.ai.dto.AiJobStreamEventType;
import com.aistudy.assistant.ai.dto.FlashcardPreviewDto;
import com.aistudy.assistant.ai.dto.QuizQuestionPreviewDto;
import com.aistudy.assistant.ai.dto.StudyPlanItemPreviewDto;
import com.aistudy.assistant.ai.entity.AiJobType;
import com.aistudy.assistant.ai.entity.SummaryLength;
import com.aistudy.assistant.ai.integration.GeminiClientService;
import com.aistudy.assistant.ai.integration.GeminiClientService.GeminiGenerationResult;
import com.aistudy.assistant.ai.integration.GeminiClientService.GeminiTask;
import com.aistudy.assistant.ai.integration.GeminiClientService.TokenUsage;
import com.aistudy.assistant.ai.repository.AiJobRepository;
import com.aistudy.assistant.ai.repository.MaterialChunkEmbeddingRepository;
import com.aistudy.assistant.ai.service.AiFlashcardValidator;
import com.aistudy.assistant.ai.service.AiFlashcardValidator.GeneratedFlashcard;
import com.aistudy.assistant.ai.service.AiQuizValidator;
import com.aistudy.assistant.ai.service.AiQuizValidator.GeneratedQuestion;
import com.aistudy.assistant.ai.service.AiRagCacheService;
import com.aistudy.assistant.ai.service.AiStudyPlanValidator;
import com.aistudy.assistant.ai.service.ChunkGroundingService;
import com.aistudy.assistant.ai.service.ChunkGroundingService.ChunkCandidate;
import com.aistudy.assistant.ai.service.HybridChunkRetrieverServiceImpl;
import com.aistudy.assistant.ai.worker.AiJobTxService.ChunkLoadResult;
import com.aistudy.assistant.ai.worker.AiJobTxService.ClaimedJobSnapshot;
import com.aistudy.assistant.ai.worker.AiJobTxService.StudyPlanContext;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.learning.entity.QuestionType;
import com.aistudy.assistant.learning.entity.QuizDifficulty;
import com.aistudy.assistant.schedule.entity.GoalPriority;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiJobWorkerTest {

    @Mock
    private AiJobRepository aiJobRepository;
    @Mock
    private AiJobTxService aiJobTxService;
    @Mock
    private GeminiClientService geminiClientService;
    @Mock
    private MaterialChunkEmbeddingRepository embeddingRepository;
    @Mock
    private SimpMessagingTemplate messagingTemplate;

    private ObjectMapper objectMapper;
    private ExecutorService executorService;
    private AiJobWorker worker;

    @BeforeEach
    void setUp() {
        executorService = Executors.newFixedThreadPool(4);
        objectMapper = new ObjectMapper();
        worker = new AiJobWorker(
                aiJobRepository,
                aiJobTxService,
                geminiClientService,
                new HybridChunkRetrieverServiceImpl(
                        embeddingRepository,
                        geminiClientService,
                        new ChunkGroundingService(),
                        objectMapper,
                        new AiRagCacheService(),
                        0.45
                ),
                new AiQuizValidator(objectMapper),
                new AiFlashcardValidator(objectMapper),
                new AiStudyPlanValidator(objectMapper),
                objectMapper,
                messagingTemplate,
                executorService,
                AiJobWorker.DEFAULT_SUMMARY_MAP_REDUCE_THRESHOLD_CHARS
        );
        lenient().when(geminiClientService.getModel()).thenReturn("gemini-4-hydrogen");
        lenient().when(geminiClientService.getFastModel()).thenReturn("gemini-4-hydrogen");
        lenient().when(geminiClientService.getReasoningModel()).thenReturn("gemini-4-hydrogen");
    }

    @AfterEach
    void tearDown() {
        executorService.shutdownNow();
    }

    @Test
    @DisplayName("processJob retries Gemini up to 2 times on invalid quiz JSON before failing job")
    void processJob_QuizRetriesTwiceThenFails() {
        String jobId = "job-uuid-001";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.QUIZ,
                Map.of(
                        "courseId", 101L,
                        "materialIds", List.of(401L),
                        "title", "Quiz Test",
                        "questionCount", 1,
                        "difficulty", "MEDIUM",
                        "type", "SINGLE_CHOICE"
                )
        );
        ChunkCandidate chunk = new ChunkCandidate(
                884L, 401L, "Slide.pdf", 1, 2, "TCP là giao thức hướng kết nối.", 0
        );

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunksWithStats(List.of(401L)))
                .thenReturn(new ChunkLoadResult(List.of(chunk), 1L, false));
        when(geminiClientService.streamStructuredJson(
                eq(GeminiTask.QUIZ), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn(new GeminiGenerationResult("{ \"questions\": [] }", "gemini-4-hydrogen", TokenUsage.EMPTY));

        worker.processJob(jobId);

        verify(geminiClientService, times(3)).streamStructuredJson(
                eq(GeminiTask.QUIZ), anyString(), anyString(), anyString(), any(), any(), any()
        );
        verify(aiJobTxService).failJob(eq(jobId), eq(ErrorCode.AI_OUTPUT_INVALID.name()), anyString());
    }

    @Test
    @DisplayName("processJob emits QUIZ ITEM_READY previews strictly without isCorrect or explanation")
    void processJob_Quiz_EmitsItemReadyWithoutAnswerOrExplanation() throws Exception {
        String jobId = "job-uuid-quiz-stream";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.QUIZ,
                Map.of(
                        "courseId", 101L,
                        "materialIds", List.of(401L),
                        "title", "Quiz Stream",
                        "questionCount", 2,
                        "difficulty", "MEDIUM",
                        "type", "SINGLE_CHOICE"
                )
        );
        ChunkCandidate chunk = new ChunkCandidate(
                884L, 401L, "Slide.pdf", 1, 2, "TCP là giao thức hướng kết nối sử dụng bắt tay 3 bước.", 0
        );

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunksWithStats(List.of(401L)))
                .thenReturn(new ChunkLoadResult(List.of(chunk), 1L, false));
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false);

        String quizJson = buildQuizJson("Câu hỏi", 2, 884L);
        when(geminiClientService.streamStructuredJson(
                eq(GeminiTask.QUIZ), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any(), any()))
                .thenAnswer(inv -> {
                    Consumer<String> deltaConsumer = inv.getArgument(5);
                    int mid = quizJson.length() / 2;
                    deltaConsumer.accept(quizJson.substring(0, mid));
                    deltaConsumer.accept(quizJson.substring(mid));
                    return new GeminiGenerationResult(quizJson, "gemini-4-hydrogen", new TokenUsage(300, 120, 0, 0));
                });

        worker.processJob(jobId);

        List<AiJobStreamEvent> events = captureStreamEvents("10");
        List<AiJobStreamEvent> stageEvents = events.stream()
                .filter(e -> e.eventType() == AiJobStreamEventType.STAGE)
                .toList();
        List<AiJobStreamEvent> itemEvents = events.stream()
                .filter(e -> e.eventType() == AiJobStreamEventType.ITEM_READY)
                .toList();

        assertTrue(stageEvents.size() >= 2);
        assertEquals(2, itemEvents.size());
        for (int i = 0; i < itemEvents.size(); i++) {
            AiJobStreamEvent event = itemEvents.get(i);
            assertEquals(jobId, event.jobId());
            assertEquals(AiJobType.QUIZ, event.jobType());
            assertEquals(i + 1, event.completedCount());
            assertEquals(2, event.totalExpected());

            QuizQuestionPreviewDto preview = assertInstanceOf(QuizQuestionPreviewDto.class, event.item());
            assertEquals(4, preview.options().size());
            String serializedItem = objectMapper.writeValueAsString(preview);
            assertFalse(serializedItem.contains("isCorrect"), "Quiz preview must never leak isCorrect");
            assertFalse(serializedItem.contains("explanation"), "Quiz preview must never leak explanation");
            assertFalse(serializedItem.contains("Giải thích ngắn"));
        }

        verify(aiJobTxService).completeQuizJob(
                eq(jobId), eq(101L), eq(List.of(401L)), eq(null),
                eq("Quiz Stream"), eq(QuizDifficulty.MEDIUM), eq(QuestionType.SINGLE_CHOICE),
                any(), eq("gemini-4-hydrogen"), eq(AiJobWorker.PROMPT_VERSION_QUIZ)
        );
    }

    @Test
    @DisplayName("processJob emits RESET event before retrying quiz generation when validation fails")
    void processJob_Quiz_EmitsResetOnValidationRetry() {
        String jobId = "job-uuid-quiz-retry-reset";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.QUIZ,
                Map.of(
                        "courseId", 101L,
                        "materialIds", List.of(401L),
                        "title", "Quiz Retry",
                        "questionCount", 1,
                        "difficulty", "EASY",
                        "type", "SINGLE_CHOICE"
                )
        );
        ChunkCandidate chunk = new ChunkCandidate(
                884L, 401L, "Slide.pdf", 1, 2, "TCP là giao thức hướng kết nối.", 0
        );

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunksWithStats(List.of(401L)))
                .thenReturn(new ChunkLoadResult(List.of(chunk), 1L, false));
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false);

        // Attempt 0: missing explanation -> streams 1 item preview, then fails validation
        String invalidQuizJson = """
                {
                  "questions": [
                    {
                      "content": "Câu lỗi thiếu giải thích",
                      "sourceChunkId": 884,
                      "options": [
                        {"label": "A", "content": "Opt A", "isCorrect": true},
                        {"label": "B", "content": "Opt B", "isCorrect": false}
                      ]
                    }
                  ]
                }
                """;
        String validQuizJson = buildQuizJson("Câu hợp lệ", 1, 884L);

        AtomicInteger callCount = new AtomicInteger(0);
        when(geminiClientService.streamStructuredJson(
                eq(GeminiTask.QUIZ), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any(), any()))
                .thenAnswer(inv -> {
                    Consumer<String> deltaConsumer = inv.getArgument(5);
                    if (callCount.getAndIncrement() == 0) {
                        deltaConsumer.accept(invalidQuizJson);
                        return new GeminiGenerationResult(invalidQuizJson, "gemini-4-hydrogen", TokenUsage.EMPTY);
                    }
                    deltaConsumer.accept(validQuizJson);
                    return new GeminiGenerationResult(validQuizJson, "gemini-4-hydrogen", TokenUsage.EMPTY);
                });

        worker.processJob(jobId);

        List<AiJobStreamEvent> events = captureStreamEvents("10");
        List<AiJobStreamEventType> sequence = events.stream().map(AiJobStreamEvent::eventType).toList();

        int firstItemIdx = sequence.indexOf(AiJobStreamEventType.ITEM_READY);
        int resetIdx = sequence.indexOf(AiJobStreamEventType.RESET);
        int lastItemIdx = sequence.lastIndexOf(AiJobStreamEventType.ITEM_READY);

        assertTrue(firstItemIdx >= 0);
        assertTrue(resetIdx > firstItemIdx, "RESET must follow failed attempt's streamed items");
        assertTrue(lastItemIdx > resetIdx, "Retry attempt must stream new ITEM_READY after RESET");

        AiJobStreamEvent resetEvent = events.get(resetIdx);
        assertEquals(2, resetEvent.attempt());
        assertEquals(0, resetEvent.completedCount());
        assertEquals(1, resetEvent.totalExpected());
        assertTrue(resetEvent.stageMessage().contains("rà soát"));

        verify(aiJobTxService).completeQuizJob(
                eq(jobId), eq(101L), eq(List.of(401L)), eq(null),
                eq("Quiz Retry"), eq(QuizDifficulty.EASY), eq(QuestionType.SINGLE_CHOICE),
                any(), eq("gemini-4-hydrogen"), eq(AiJobWorker.PROMPT_VERSION_QUIZ)
        );
    }

    @Test
    @DisplayName("processJob generates, streams ITEM_READY, and persists flashcards when FLASHCARD job succeeds")
    void processJob_Flashcard_GeneratesAndSavesCards() {
        String jobId = "job-uuid-fc-1";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.FLASHCARD,
                Map.of(
                        "materialIds", List.of(401L),
                        "deckTitle", "Flashcards TCP",
                        "cardCount", 2
                )
        );
        ChunkCandidate chunk = new ChunkCandidate(
                884L, 401L, "Slide.pdf", 1, 2, "TCP là giao thức hướng kết nối.", 0
        );

        String cardJson = """
                {
                    "cards": [
                        {
                            "front": "TCP là gì?",
                            "back": "Giao thức hướng kết nối tin cậy.",
                            "sourceChunkId": 884
                        }
                    ]
                }
                """;

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunksWithStats(List.of(401L)))
                .thenReturn(new ChunkLoadResult(List.of(chunk), 1L, false));
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false);
        when(geminiClientService.streamStructuredJson(
                eq(GeminiTask.FLASHCARD), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenAnswer(inv -> {
                    Consumer<String> deltaConsumer = inv.getArgument(5);
                    deltaConsumer.accept(cardJson);
                    return new GeminiGenerationResult(cardJson, "gemini-4-hydrogen", new TokenUsage(100, 40, 0, 50));
                });

        worker.processJob(jobId);

        List<AiJobStreamEvent> itemEvents = captureStreamEvents("10").stream()
                .filter(e -> e.eventType() == AiJobStreamEventType.ITEM_READY)
                .toList();
        assertEquals(1, itemEvents.size());
        FlashcardPreviewDto preview = assertInstanceOf(FlashcardPreviewDto.class, itemEvents.get(0).item());
        assertEquals("TCP là gì?", preview.front());
        assertEquals("Giao thức hướng kết nối tin cậy.", preview.back());

        verify(aiJobTxService).completeFlashcardJob(
                eq(jobId),
                eq(null),
                eq(null),
                eq("Flashcards TCP"),
                any()
        );
    }

    @Test
    @DisplayName("processJob streams PLAN items and persists PROPOSED study plan when PLAN job succeeds")
    void processJob_Plan_AggregatesContextAndSavesProposedPlan() {
        String jobId = "job-uuid-plan-1";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.PLAN,
                Map.of(
                        "goalId", 51L,
                        "fromDate", "2026-11-26",
                        "toDate", "2026-12-02"
                )
        );
        StudyPlanContext context = new StudyPlanContext(
                "Đạt 9.0 Mạng máy tính",
                "Mạng máy tính",
                LocalDate.of(2026, 12, 20),
                GoalPriority.HIGH,
                Map.of("weekdays", List.of("MON", "WED")),
                List.of(),
                List.of(),
                List.of()
        );

        String planJson = """
                {
                    "rationale": "Ưu tiên ôn lại TCP Congestion Control vào buổi tối.",
                    "items": [
                        {
                            "title": "Ôn tập Slow Start & Fast Recovery",
                            "description": "Đọc lại slide chương 3",
                            "plannedStart": "2026-11-26T12:30:00Z",
                            "plannedEnd": "2026-11-26T13:30:00Z"
                        }
                    ]
                }
                """;

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadStudyPlanContext(
                10L, 51L, LocalDate.of(2026, 11, 26), LocalDate.of(2026, 12, 2)
        )).thenReturn(context);
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false);
        when(geminiClientService.streamStructuredJson(
                eq(GeminiTask.PLAN), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenAnswer(inv -> {
                    Consumer<String> deltaConsumer = inv.getArgument(5);
                    deltaConsumer.accept(planJson);
                    return new GeminiGenerationResult(planJson, "gemini-4-hydrogen", new TokenUsage(250, 90, 64, 0));
                });

        worker.processJob(jobId);

        List<AiJobStreamEvent> itemEvents = captureStreamEvents("10").stream()
                .filter(e -> e.eventType() == AiJobStreamEventType.ITEM_READY)
                .toList();
        assertEquals(1, itemEvents.size());
        StudyPlanItemPreviewDto preview = assertInstanceOf(StudyPlanItemPreviewDto.class, itemEvents.get(0).item());
        assertEquals("Ôn tập Slow Start & Fast Recovery", preview.title());
        assertEquals("Đọc lại slide chương 3", preview.description());

        verify(aiJobTxService).completeStudyPlanJob(
                eq(jobId),
                any(),
                eq("gemini-4-hydrogen"),
                eq(AiJobWorker.PROMPT_VERSION_PLAN)
        );
    }

    @Test
    @DisplayName("processJob summarizes documents <= 80,000 chars in a single pass and streams TEXT_DELTA")
    void processJob_Summary_UnderThresholdRunsSinglePass() {
        String jobId = "job-uuid-sum-single";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.SUMMARY,
                Map.of("materialId", 401L, "length", "DETAILED")
        );
        String block1 = "A".repeat(15000);
        String block2 = "B".repeat(15000);
        ChunkCandidate c1 = new ChunkCandidate(881L, 401L, "Book.pdf", 1, 5, block1, 0);
        ChunkCandidate c2 = new ChunkCandidate(882L, 401L, "Book.pdf", 6, 10, block2, 1);

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunksWithStats(List.of(401L)))
                .thenReturn(new ChunkLoadResult(List.of(c1, c2), 2L, false));
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false);

        ArgumentCaptor<String> userPromptCaptor = ArgumentCaptor.forClass(String.class);
        when(geminiClientService.streamGenerateText(
                eq(GeminiTask.SUMMARY_DETAILED), eq("gemini-4-hydrogen"), anyString(), userPromptCaptor.capture(), any(), any()))
                .thenAnswer(inv -> {
                    Consumer<String> deltaConsumer = inv.getArgument(4);
                    deltaConsumer.accept("# Tóm tắt single-pass\n\n");
                    deltaConsumer.accept("- Nội dung đầy đủ");
                    return new GeminiGenerationResult(
                            "# Tóm tắt single-pass\n\n- Nội dung đầy đủ",
                            "gemini-4-hydrogen",
                            new TokenUsage(8000, 300, 128, 0)
                    );
                });

        worker.processJob(jobId);

        verify(geminiClientService, times(1)).streamGenerateText(
                any(), anyString(), anyString(), anyString(), any(), any()
        );
        // Verify full 30,000 chars were included without the old 14,000-char truncation
        assertTrue(userPromptCaptor.getValue().contains(block2));

        List<AiJobStreamEvent> textEvents = captureStreamEvents("10").stream()
                .filter(e -> e.eventType() == AiJobStreamEventType.TEXT_DELTA)
                .toList();
        assertFalse(textEvents.isEmpty());
        String reconstructed = textEvents.stream().map(AiJobStreamEvent::textDelta).reduce("", String::concat);
        assertEquals("# Tóm tắt single-pass\n\n- Nội dung đầy đủ", reconstructed);

        verify(aiJobTxService).completeSummaryJob(
                eq(jobId),
                eq(401L),
                eq(SummaryLength.DETAILED),
                eq("# Tóm tắt single-pass\n\n- Nội dung đầy đủ"),
                eq("gemini-4-hydrogen"),
                eq(AiJobWorker.PROMPT_VERSION_SUMMARY)
        );
    }

    @Test
    @DisplayName("processJob streams TEXT_DELTA for EXPLAIN and persists grounded explanation")
    void processJob_Explain_StreamsTextDeltaAndPersists() {
        String jobId = "job-uuid-explain-stream";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.EXPLAIN,
                Map.of(
                        "materialId", 401L,
                        "concept", "Sliding Window",
                        "allowExternalKnowledge", true
                )
        );
        ChunkCandidate chunk = new ChunkCandidate(
                884L, 401L, "Mang.pdf", 14, 14,
                "TCP kiểm soát luồng bằng Sliding Window.", 0
        );

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunksWithStats(List.of(401L)))
                .thenReturn(new ChunkLoadResult(List.of(chunk), 1L, false));
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false);

        String streamedAnswer = "Sliding Window điều tiết tốc độ gửi gói tin.\n\nPhần giải thích thêm của AI: Giúp tránh nghẽn bên nhận.";
        when(geminiClientService.streamGenerateText(
                eq(GeminiTask.EXPLAIN), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any()))
                .thenAnswer(inv -> {
                    Consumer<String> deltaConsumer = inv.getArgument(4);
                    deltaConsumer.accept("Sliding Window điều tiết tốc độ gửi gói tin.");
                    deltaConsumer.accept("\n\nPhần giải thích thêm của AI: Giúp tránh nghẽn bên nhận.");
                    return new GeminiGenerationResult(
                            streamedAnswer, "gemini-4-hydrogen", new TokenUsage(200, 50, 0, 0)
                    );
                });

        worker.processJob(jobId);

        List<AiJobStreamEvent> events = captureStreamEvents("10");
        assertTrue(events.stream().anyMatch(e -> e.eventType() == AiJobStreamEventType.STAGE));
        String deltaText = events.stream()
                .filter(e -> e.eventType() == AiJobStreamEventType.TEXT_DELTA)
                .map(AiJobStreamEvent::textDelta)
                .reduce("", String::concat);
        assertEquals(streamedAnswer, deltaText);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> outputCaptor = ArgumentCaptor.forClass(Map.class);
        verify(aiJobTxService).completeExplainJob(eq(jobId), eq(401L), outputCaptor.capture());
        assertEquals("Sliding Window điều tiết tốc độ gửi gói tin.", outputCaptor.getValue().get("explanation"));
        assertEquals(true, outputCaptor.getValue().get("grounded"));
        assertEquals("Phần giải thích thêm của AI: Giúp tránh nghẽn bên nhận.", outputCaptor.getValue().get("aiAddedNote"));
    }

    @Test
    @DisplayName("processJob summarizes documents exceeding 80,000 chars using parallel Map-Reduce with stage progress and reduce stream")
    void processJob_Summary_LongDocumentExceedingThresholdRunsMapReduce() {
        String jobId = "job-uuid-sum-long";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.SUMMARY,
                Map.of("materialId", 401L, "length", "DETAILED")
        );
        List<ChunkCandidate> chunks = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            chunks.add(new ChunkCandidate(
                    880L + i, 401L, "Book.pdf", i * 5 + 1, (i + 1) * 5,
                    String.valueOf((char) ('A' + i)).repeat(15000), i
            ));
        }

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunksWithStats(List.of(401L)))
                .thenReturn(new ChunkLoadResult(chunks, 3L, false));
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false);
        when(geminiClientService.generateTextWithMetadata(
                eq(GeminiTask.SUMMARY_MAP), eq("gemini-4-hydrogen"), anyString(), anyString()))
                .thenReturn(new GeminiGenerationResult("- Ý chính từng phần", "gemini-4-hydrogen", new TokenUsage(4000, 100, 0, 0)));
        when(geminiClientService.streamGenerateText(
                eq(GeminiTask.SUMMARY_DETAILED), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any()))
                .thenAnswer(inv -> {
                    Consumer<String> deltaConsumer = inv.getArgument(4);
                    deltaConsumer.accept("# Tóm tắt tổng hợp\n\n- Nội dung đầy đủ");
                    return new GeminiGenerationResult("# Tóm tắt tổng hợp\n\n- Nội dung đầy đủ", "gemini-4-hydrogen", new TokenUsage(1200, 400, 200, 0));
                });

        worker.processJob(jobId);

        verify(geminiClientService, times(6)).generateTextWithMetadata(
                eq(GeminiTask.SUMMARY_MAP), eq("gemini-4-hydrogen"), anyString(), anyString()
        );
        verify(geminiClientService, times(1)).streamGenerateText(
                eq(GeminiTask.SUMMARY_DETAILED), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any()
        );

        List<AiJobStreamEvent> events = captureStreamEvents("10");
        assertTrue(events.stream().anyMatch(e ->
                e.eventType() == AiJobStreamEventType.STAGE
                        && e.stageMessage() != null
                        && e.stageMessage().contains("Đang phân tích phần")));
        assertTrue(events.stream().anyMatch(e -> e.eventType() == AiJobStreamEventType.TEXT_DELTA));

        verify(aiJobTxService).completeSummaryJob(
                eq(jobId),
                eq(401L),
                eq(SummaryLength.DETAILED),
                eq("# Tóm tắt tổng hợp\n\n- Nội dung đầy đủ"),
                eq("gemini-4-hydrogen"),
                eq(AiJobWorker.PROMPT_VERSION_SUMMARY)
        );
    }

    @Test
    @DisplayName("processJob stops summary early when job is already cancelled or cancelled mid-stream")
    void processJob_Summary_StopsEarlyWhenCancelled() {
        String jobId = "job-uuid-sum-cancel";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.SUMMARY,
                Map.of("materialId", 401L, "length", "MEDIUM")
        );
        ChunkCandidate c1 = new ChunkCandidate(881L, 401L, "Book.pdf", 1, 2, "Nội dung bài học", 0);

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunksWithStats(List.of(401L)))
                .thenReturn(new ChunkLoadResult(List.of(c1), 1L, false));
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false, true);

        worker.processJob(jobId);

        verify(geminiClientService, never()).streamGenerateText(any(), anyString(), anyString(), anyString(), any(), any());
        verify(aiJobTxService, never()).completeSummaryJob(anyString(), any(), any(), anyString(), anyString(), anyString());

        // Mid-stream cancellation
        String midCancelJobId = "job-uuid-sum-mid-cancel";
        ClaimedJobSnapshot midSnapshot = new ClaimedJobSnapshot(
                midCancelJobId,
                10L,
                AiJobType.SUMMARY,
                Map.of("materialId", 401L, "length", "SHORT")
        );
        AtomicBoolean cancelledFlag = new AtomicBoolean(false);
        when(aiJobTxService.claimPendingJob(midCancelJobId)).thenReturn(Optional.of(midSnapshot));
        when(aiJobTxService.isJobCancelled(midCancelJobId)).thenAnswer(inv -> cancelledFlag.get());
        when(geminiClientService.streamGenerateText(
                eq(GeminiTask.SUMMARY_SHORT), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any()))
                .thenAnswer(inv -> {
                    Consumer<String> deltaConsumer = inv.getArgument(4);
                    BooleanSupplier cancelledCheck = inv.getArgument(5);
                    deltaConsumer.accept("Phần 1...");
                    cancelledFlag.set(true);
                    assertTrue(cancelledCheck.getAsBoolean());
                    return new GeminiGenerationResult("Phần 1...", "gemini-4-hydrogen", TokenUsage.EMPTY);
                });

        worker.processJob(midCancelJobId);

        verify(aiJobTxService, never()).completeSummaryJob(eq(midCancelJobId), any(), any(), anyString(), anyString(), anyString());
        verify(aiJobTxService, never()).failJob(eq(midCancelJobId), anyString(), anyString());
    }

    @Test
    @DisplayName("processJob splits Quiz >= 12 into 2 parallel batches across distinct chunk ranges and deduplicates")
    void processJob_Quiz_LargeCountSplitsParallelAndDeduplicates() {
        String jobId = "job-uuid-quiz-12";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.QUIZ,
                Map.of(
                        "courseId", 101L,
                        "materialIds", List.of(401L),
                        "title", "Quiz Lớn",
                        "questionCount", 12,
                        "difficulty", "MEDIUM",
                        "type", "SINGLE_CHOICE"
                )
        );
        List<ChunkCandidate> chunks = List.of(
                new ChunkCandidate(101L, 401L, "Doc.pdf", 1, 1, "Chunk 1 content", 0),
                new ChunkCandidate(102L, 401L, "Doc.pdf", 2, 2, "Chunk 2 content", 1),
                new ChunkCandidate(103L, 401L, "Doc.pdf", 3, 3, "Chunk 3 content", 2),
                new ChunkCandidate(104L, 401L, "Doc.pdf", 4, 4, "Chunk 4 content", 3)
        );

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunksWithStats(List.of(401L)))
                .thenReturn(new ChunkLoadResult(chunks, 1L, false));
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false);

        when(geminiClientService.streamStructuredJson(
                eq(GeminiTask.QUIZ), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any(), any()))
                .thenAnswer(inv -> {
                    String prompt = inv.getArgument(3);
                    Consumer<String> deltaConsumer = inv.getArgument(5);
                    String json;
                    if (prompt.contains("bổ sung thêm")) {
                        json = buildQuizJson("Câu bổ sung", 1, 104L);
                        deltaConsumer.accept(json);
                        return new GeminiGenerationResult(json, "gemini-4-hydrogen", new TokenUsage(300, 100, 32, 0));
                    }
                    if (prompt.contains("chunkId=101")) {
                        assertFalse(prompt.contains("chunkId=103"));
                        json = buildQuizJson("Câu A", 6, 101L);
                        deltaConsumer.accept(json);
                        return new GeminiGenerationResult(json, "gemini-4-hydrogen", new TokenUsage(500, 200, 64, 0));
                    }
                    assertTrue(prompt.contains("chunkId=103"));
                    assertFalse(prompt.contains("chunkId=101"));
                    // Include 1 duplicate ("Câu A 1") + 5 new -> dedup leaves 11 -> triggers top-up for 1!
                    json = buildQuizJsonWithCustomPrefix(
                            List.of("Câu A 1", "Câu B 1", "Câu B 2", "Câu B 3", "Câu B 4", "Câu B 5"),
                            103L
                    );
                    deltaConsumer.accept(json);
                    return new GeminiGenerationResult(json, "gemini-4-hydrogen", new TokenUsage(500, 200, 64, 0));
                });

        worker.processJob(jobId);

        verify(geminiClientService, times(3)).streamStructuredJson(
                eq(GeminiTask.QUIZ), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any(), any()
        );

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<GeneratedQuestion>> questionsCaptor = ArgumentCaptor.forClass(List.class);
        verify(aiJobTxService).completeQuizJob(
                eq(jobId),
                eq(101L),
                eq(List.of(401L)),
                eq(null),
                eq("Quiz Lớn"),
                eq(QuizDifficulty.MEDIUM),
                eq(QuestionType.SINGLE_CHOICE),
                questionsCaptor.capture(),
                eq("gemini-4-hydrogen"),
                eq(AiJobWorker.PROMPT_VERSION_QUIZ)
        );
        List<GeneratedQuestion> saved = questionsCaptor.getValue();
        assertEquals(12, saved.size());
        assertEquals(12, saved.stream().map(GeneratedQuestion::content).distinct().count());
    }

    @Test
    @DisplayName("processJob recovers via safe top-up when 1 parallel Quiz batch fails")
    void processJob_Quiz_OneBatchFails_FallbackRecoversRemainingQuestions() {
        String jobId = "job-uuid-quiz-fallback";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.QUIZ,
                Map.of(
                        "courseId", 101L,
                        "materialIds", List.of(401L),
                        "title", "Quiz Fallback",
                        "questionCount", 12,
                        "difficulty", "MEDIUM",
                        "type", "SINGLE_CHOICE"
                )
        );
        List<ChunkCandidate> chunks = List.of(
                new ChunkCandidate(101L, 401L, "Doc.pdf", 1, 1, "Chunk 1", 0),
                new ChunkCandidate(102L, 401L, "Doc.pdf", 2, 2, "Chunk 2", 1)
        );

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunksWithStats(List.of(401L)))
                .thenReturn(new ChunkLoadResult(chunks, 1L, false));
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false);

        when(geminiClientService.streamStructuredJson(
                eq(GeminiTask.QUIZ), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any(), any()))
                .thenAnswer(inv -> {
                    String prompt = inv.getArgument(3);
                    Consumer<String> deltaConsumer = inv.getArgument(5);
                    if (prompt.contains("bổ sung thêm")) {
                        String json = buildQuizJson("Câu Bù", 6, 102L);
                        deltaConsumer.accept(json);
                        return new GeminiGenerationResult(json, "gemini-4-hydrogen", new TokenUsage(400, 200, 32, 0));
                    }
                    if (prompt.contains("Lô 1/2")) {
                        String json = buildQuizJson("Câu Lô 1", 6, 101L);
                        deltaConsumer.accept(json);
                        return new GeminiGenerationResult(json, "gemini-4-hydrogen", new TokenUsage(400, 200, 32, 0));
                    }
                    throw new AppException(ErrorCode.AI_TIMEOUT);
                });

        worker.processJob(jobId);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<GeneratedQuestion>> questionsCaptor = ArgumentCaptor.forClass(List.class);
        verify(aiJobTxService).completeQuizJob(
                eq(jobId), eq(101L), eq(List.of(401L)), eq(null),
                eq("Quiz Fallback"), eq(QuizDifficulty.MEDIUM), eq(QuestionType.SINGLE_CHOICE),
                questionsCaptor.capture(), eq("gemini-4-hydrogen"), eq(AiJobWorker.PROMPT_VERSION_QUIZ)
        );
        assertEquals(12, questionsCaptor.getValue().size());
    }

    @Test
    @DisplayName("processJob splits Flashcard >= 12 into 2 parallel batches and respects cancellation before save")
    void processJob_Flashcard_LargeCountSplitsParallelAndChecksCancelBeforeSave() {
        String jobId = "job-uuid-fc-14";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.FLASHCARD,
                Map.of(
                        "materialIds", List.of(401L),
                        "deckTitle", "Deck 14",
                        "cardCount", 14
                )
        );
        List<ChunkCandidate> chunks = List.of(
                new ChunkCandidate(101L, 401L, "Doc.pdf", 1, 1, "Chunk 1", 0),
                new ChunkCandidate(102L, 401L, "Doc.pdf", 2, 2, "Chunk 2", 1)
        );

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunksWithStats(List.of(401L)))
                .thenReturn(new ChunkLoadResult(chunks, 1L, false));
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false);

        when(geminiClientService.streamStructuredJson(
                eq(GeminiTask.FLASHCARD), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any(), any()))
                .thenAnswer(inv -> {
                    String prompt = inv.getArgument(3);
                    Consumer<String> deltaConsumer = inv.getArgument(5);
                    String json = prompt.contains("Lô 1/2")
                            ? buildFlashcardJson("Card A", 7, 101L)
                            : buildFlashcardJson("Card B", 7, 102L);
                    deltaConsumer.accept(json);
                    return new GeminiGenerationResult(json, "gemini-4-hydrogen", new TokenUsage(300, 150, 0, 0));
                });

        worker.processJob(jobId);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<GeneratedFlashcard>> cardsCaptor = ArgumentCaptor.forClass(List.class);
        verify(aiJobTxService).completeFlashcardJob(
                eq(jobId), eq(null), eq(null), eq("Deck 14"), cardsCaptor.capture()
        );
        assertEquals(14, cardsCaptor.getValue().size());

        // Now verify cancellation right before save skips persistence
        String cancelJobId = "job-uuid-fc-cancel-save";
        ClaimedJobSnapshot cancelSnapshot = new ClaimedJobSnapshot(
                cancelJobId, 10L, AiJobType.FLASHCARD,
                Map.of("materialIds", List.of(401L), "deckTitle", "Deck Cancel", "cardCount", 12)
        );
        AtomicBoolean cancelledBeforeSave = new AtomicBoolean(false);
        AtomicInteger streamCalls = new AtomicInteger(0);
        when(aiJobTxService.claimPendingJob(cancelJobId)).thenReturn(Optional.of(cancelSnapshot));
        when(aiJobTxService.isJobCancelled(cancelJobId)).thenAnswer(inv -> cancelledBeforeSave.get());
        when(geminiClientService.streamStructuredJson(
                eq(GeminiTask.FLASHCARD), eq("gemini-4-hydrogen"), anyString(), anyString(), any(), any(), any()))
                .thenAnswer(inv -> {
                    String json = buildFlashcardJson("Card C", 6, 101L);
                    if (streamCalls.incrementAndGet() >= 2) {
                        cancelledBeforeSave.set(true);
                    }
                    return new GeminiGenerationResult(json, "gemini-4-hydrogen", new TokenUsage(100, 50, 0, 0));
                });

        worker.processJob(cancelJobId);

        verify(aiJobTxService, never()).completeFlashcardJob(eq(cancelJobId), any(), any(), any(), any());
    }

    private List<AiJobStreamEvent> captureStreamEvents(String userId) {
        ArgumentCaptor<AiJobStreamEvent> captor = ArgumentCaptor.forClass(AiJobStreamEvent.class);
        verify(messagingTemplate, atLeastOnce()).convertAndSendToUser(
                eq(userId),
                eq("/queue/ai-job-stream"),
                captor.capture()
        );
        return captor.getAllValues();
    }

    private String buildQuizJson(String prefix, int count, long chunkId) {
        List<String> titles = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            titles.add(prefix + " " + i);
        }
        return buildQuizJsonWithCustomPrefix(titles, chunkId);
    }

    private String buildQuizJsonWithCustomPrefix(List<String> contents, long chunkId) {
        StringBuilder sb = new StringBuilder("{\"questions\":[");
        for (int i = 0; i < contents.size(); i++) {
            if (i > 0) {
                sb.append(",");
            }
            sb.append(String.format(
                    """
                    {"content":"%s","explanation":"Giải thích ngắn","sourceChunkId":%d,"options":[
                      {"label":"A","content":"Opt A","isCorrect":true},
                      {"label":"B","content":"Opt B","isCorrect":false},
                      {"label":"C","content":"Opt C","isCorrect":false},
                      {"label":"D","content":"Opt D","isCorrect":false}
                    ]}
                    """,
                    contents.get(i), chunkId
            ));
        }
        sb.append("]}");
        return sb.toString();
    }

    private String buildFlashcardJson(String prefix, int count, long chunkId) {
        StringBuilder sb = new StringBuilder("{\"cards\":[");
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                sb.append(",");
            }
            sb.append(String.format(
                    "{\"front\":\"%s %d\",\"back\":\"Đáp án %d\",\"sourceChunkId\":%d}",
                    prefix, i, i, chunkId
            ));
        }
        sb.append("]}");
        return sb.toString();
    }
}
