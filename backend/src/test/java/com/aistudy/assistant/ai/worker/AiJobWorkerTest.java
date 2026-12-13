package com.aistudy.assistant.ai.worker;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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

    private ExecutorService executorService;
    private AiJobWorker worker;

    @BeforeEach
    void setUp() {
        executorService = Executors.newFixedThreadPool(4);
        ObjectMapper objectMapper = new ObjectMapper();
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
        when(geminiClientService.generateStructuredJsonWithMetadata(
                eq(GeminiTask.QUIZ), anyString(), anyString(), anyString(), any()))
                .thenReturn(new GeminiGenerationResult("{ \"questions\": [] }", "gemini-4-hydrogen", TokenUsage.EMPTY));

        worker.processJob(jobId);

        verify(geminiClientService, times(3)).generateStructuredJsonWithMetadata(
                eq(GeminiTask.QUIZ), anyString(), anyString(), anyString(), any()
        );
        verify(aiJobTxService).failJob(eq(jobId), eq(ErrorCode.AI_OUTPUT_INVALID.name()), anyString());
    }

    @Test
    @DisplayName("processJob generates and persists flashcards when FLASHCARD job succeeds")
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

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunksWithStats(List.of(401L)))
                .thenReturn(new ChunkLoadResult(List.of(chunk), 1L, false));
        when(geminiClientService.generateStructuredJsonWithMetadata(
                eq(GeminiTask.FLASHCARD), anyString(), anyString(), anyString(), any()))
                .thenReturn(new GeminiGenerationResult(
                        """
                        {
                            "cards": [
                                {
                                    "front": "TCP là gì?",
                                    "back": "Giao thức hướng kết nối tin cậy.",
                                    "sourceChunkId": 884
                                }
                            ]
                        }
                        """,
                        "gemini-4-hydrogen",
                        new TokenUsage(100, 40, 0, 50)
                ));

        worker.processJob(jobId);

        verify(aiJobTxService).completeFlashcardJob(
                eq(jobId),
                eq(null),
                eq(null),
                eq("Flashcards TCP"),
                any()
        );
    }

    @Test
    @DisplayName("processJob generates and persists PROPOSED study plan when PLAN job succeeds")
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

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadStudyPlanContext(
                10L, 51L, LocalDate.of(2026, 11, 26), LocalDate.of(2026, 12, 2)
        )).thenReturn(context);
        when(geminiClientService.generateStructuredJsonWithMetadata(
                eq(GeminiTask.PLAN), anyString(), anyString(), anyString(), any()))
                .thenReturn(new GeminiGenerationResult(
                        """
                        {
                            "rationale": "Ưu tiên ôn lại TCP Congestion Control vào buổi tối.",
                            "items": [
                                {
                                    "title": "Ôn tập Slow Start & Fast Recovery",
                                    "plannedStart": "2026-11-26T12:30:00Z",
                                    "plannedEnd": "2026-11-26T13:30:00Z"
                                }
                            ]
                        }
                        """,
                        "gemini-4-hydrogen",
                        new TokenUsage(250, 90, 64, 0)
                ));

        worker.processJob(jobId);

        verify(aiJobTxService).completeStudyPlanJob(
                eq(jobId),
                any(),
                eq("gemini-4-hydrogen"),
                eq(AiJobWorker.PROMPT_VERSION_PLAN)
        );
    }

    @Test
    @DisplayName("processJob summarizes documents <= 80,000 chars in a single pass without Map-Reduce")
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
        when(geminiClientService.generateTextWithMetadata(
                eq(GeminiTask.SUMMARY_DETAILED), eq("gemini-4-hydrogen"), anyString(), userPromptCaptor.capture()))
                .thenReturn(new GeminiGenerationResult(
                        "# Tóm tắt single-pass\n\n- Nội dung đầy đủ",
                        "gemini-4-hydrogen",
                        new TokenUsage(8000, 300, 128, 0)
                ));

        worker.processJob(jobId);

        verify(geminiClientService, times(1)).generateTextWithMetadata(
                any(), anyString(), anyString(), anyString()
        );
        // Verify full 30,000 chars were included without the old 14,000-char truncation
        assertTrue(userPromptCaptor.getValue().contains(block2));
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
    @DisplayName("processJob summarizes documents exceeding 80,000 chars using parallel Map-Reduce")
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
        when(geminiClientService.generateTextWithMetadata(
                eq(GeminiTask.SUMMARY_DETAILED), eq("gemini-4-hydrogen"), anyString(), anyString()))
                .thenReturn(new GeminiGenerationResult("# Tóm tắt tổng hợp\n\n- Nội dung đầy đủ", "gemini-4-hydrogen", new TokenUsage(1200, 400, 200, 0)));

        worker.processJob(jobId);

        verify(geminiClientService, times(6)).generateTextWithMetadata(
                eq(GeminiTask.SUMMARY_MAP), eq("gemini-4-hydrogen"), anyString(), anyString()
        );
        verify(geminiClientService, times(1)).generateTextWithMetadata(
                eq(GeminiTask.SUMMARY_DETAILED), eq("gemini-4-hydrogen"), anyString(), anyString()
        );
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
    @DisplayName("processJob stops summary early when job is already cancelled")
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

        verify(geminiClientService, never()).generateTextWithMetadata(any(), anyString(), anyString(), anyString());
        verify(aiJobTxService, never()).completeSummaryJob(anyString(), any(), any(), anyString(), anyString(), anyString());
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

        when(geminiClientService.generateStructuredJsonWithMetadata(
                eq(GeminiTask.QUIZ), eq("gemini-4-hydrogen"), anyString(), anyString(), any()))
                .thenAnswer(inv -> {
                    String prompt = inv.getArgument(3);
                    if (prompt.contains("bổ sung thêm")) {
                        return new GeminiGenerationResult(
                                buildQuizJson("Câu bổ sung", 1, 104L),
                                "gemini-4-hydrogen",
                                new TokenUsage(300, 100, 32, 0)
                        );
                    }
                    if (prompt.contains("chunkId=101")) {
                        assertFalse(prompt.contains("chunkId=103"));
                        return new GeminiGenerationResult(
                                buildQuizJson("Câu A", 6, 101L),
                                "gemini-4-hydrogen",
                                new TokenUsage(500, 200, 64, 0)
                        );
                    }
                    assertTrue(prompt.contains("chunkId=103"));
                    assertFalse(prompt.contains("chunkId=101"));
                    // Include 1 duplicate ("Câu A 1") + 5 new -> dedup leaves 11 -> triggers top-up for 1!
                    String batch2Json = buildQuizJsonWithCustomPrefix(
                            List.of("Câu A 1", "Câu B 1", "Câu B 2", "Câu B 3", "Câu B 4", "Câu B 5"),
                            103L
                    );
                    return new GeminiGenerationResult(
                            batch2Json,
                            "gemini-4-hydrogen",
                            new TokenUsage(500, 200, 64, 0)
                    );
                });

        worker.processJob(jobId);

        verify(geminiClientService, times(3)).generateStructuredJsonWithMetadata(
                eq(GeminiTask.QUIZ), eq("gemini-4-hydrogen"), anyString(), anyString(), any()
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

        when(geminiClientService.generateStructuredJsonWithMetadata(
                eq(GeminiTask.QUIZ), eq("gemini-4-hydrogen"), anyString(), anyString(), any()))
                .thenAnswer(inv -> {
                    String prompt = inv.getArgument(3);
                    if (prompt.contains("bổ sung thêm")) {
                        return new GeminiGenerationResult(
                                buildQuizJson("Câu Bù", 6, 102L),
                                "gemini-4-hydrogen",
                                new TokenUsage(400, 200, 32, 0)
                        );
                    }
                    if (prompt.contains("Lô 1/2")) {
                        return new GeminiGenerationResult(
                                buildQuizJson("Câu Lô 1", 6, 101L),
                                "gemini-4-hydrogen",
                                new TokenUsage(400, 200, 32, 0)
                        );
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

        when(geminiClientService.generateStructuredJsonWithMetadata(
                eq(GeminiTask.FLASHCARD), eq("gemini-4-hydrogen"), anyString(), anyString(), any()))
                .thenAnswer(inv -> {
                    String prompt = inv.getArgument(3);
                    if (prompt.contains("Lô 1/2")) {
                        return new GeminiGenerationResult(
                                buildFlashcardJson("Card A", 7, 101L),
                                "gemini-4-hydrogen",
                                new TokenUsage(300, 150, 0, 0)
                        );
                    }
                    return new GeminiGenerationResult(
                            buildFlashcardJson("Card B", 7, 102L),
                            "gemini-4-hydrogen",
                            new TokenUsage(300, 150, 0, 0)
                    );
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
        when(aiJobTxService.claimPendingJob(cancelJobId)).thenReturn(Optional.of(cancelSnapshot));
        // 1st in processJob, 2nd in handleFlashcardJob, 3rd & 4th in batches, 5th right before save -> true
        when(aiJobTxService.isJobCancelled(cancelJobId)).thenReturn(false, false, false, false, true);

        worker.processJob(cancelJobId);

        verify(aiJobTxService, never()).completeFlashcardJob(eq(cancelJobId), any(), any(), any(), any());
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
