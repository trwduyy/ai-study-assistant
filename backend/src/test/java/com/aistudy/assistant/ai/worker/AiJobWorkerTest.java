package com.aistudy.assistant.ai.worker;

import com.aistudy.assistant.ai.entity.AiJobType;
import com.aistudy.assistant.ai.entity.SummaryLength;
import com.aistudy.assistant.ai.integration.GeminiClientService;
import com.aistudy.assistant.ai.repository.AiJobRepository;
import com.aistudy.assistant.ai.repository.MaterialChunkEmbeddingRepository;
import com.aistudy.assistant.ai.service.AiFlashcardValidator;
import com.aistudy.assistant.ai.service.AiQuizValidator;
import com.aistudy.assistant.ai.service.AiStudyPlanValidator;
import com.aistudy.assistant.ai.service.ChunkGroundingService;
import com.aistudy.assistant.ai.service.ChunkGroundingService.ChunkCandidate;
import com.aistudy.assistant.ai.service.HybridChunkRetrieverServiceImpl;
import com.aistudy.assistant.ai.worker.AiJobTxService.ClaimedJobSnapshot;
import com.aistudy.assistant.ai.worker.AiJobTxService.StudyPlanContext;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.schedule.entity.GoalPriority;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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

    private AiJobWorker worker;

    @BeforeEach
    void setUp() {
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
                        0.45
                ),
                new AiQuizValidator(objectMapper),
                new AiFlashcardValidator(objectMapper),
                new AiStudyPlanValidator(objectMapper),
                objectMapper,
                messagingTemplate
        );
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
        when(aiJobTxService.loadChunks(List.of(401L))).thenReturn(List.of(chunk));
        when(geminiClientService.generateStructuredJson(anyString(), anyString(), any()))
                .thenReturn("{ \"questions\": [] }");

        worker.processJob(jobId);

        verify(geminiClientService, times(3)).generateStructuredJson(anyString(), anyString(), any());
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
        when(aiJobTxService.loadChunks(List.of(401L))).thenReturn(List.of(chunk));
        when(geminiClientService.generateStructuredJson(anyString(), anyString(), any()))
                .thenReturn("""
                        {
                            "cards": [
                                {
                                    "front": "TCP là gì?",
                                    "back": "Giao thức hướng kết nối tin cậy.",
                                    "sourceChunkId": 884
                                }
                            ]
                        }
                        """);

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
        when(geminiClientService.getModel()).thenReturn("gemini-4-hydrogen");
        when(geminiClientService.generateStructuredJson(anyString(), anyString(), any()))
                .thenReturn("""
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
                        """);

        worker.processJob(jobId);

        verify(aiJobTxService).completeStudyPlanJob(
                eq(jobId),
                any(),
                eq("gemini-4-hydrogen"),
                eq(AiJobWorker.PROMPT_VERSION_PLAN)
        );
    }

    @Test
    @DisplayName("processJob summarizes long multi-batch documents in parallel then merges final summary")
    void processJob_Summary_LongDocumentRunsMapReduce() {
        String jobId = "job-uuid-sum-long";
        ClaimedJobSnapshot snapshot = new ClaimedJobSnapshot(
                jobId,
                10L,
                AiJobType.SUMMARY,
                Map.of("materialId", 401L, "length", "DETAILED")
        );
        String longBlock1 = "A".repeat(7500);
        String longBlock2 = "B".repeat(7500);
        ChunkCandidate c1 = new ChunkCandidate(881L, 401L, "Book.pdf", 1, 5, longBlock1, 0);
        ChunkCandidate c2 = new ChunkCandidate(882L, 401L, "Book.pdf", 6, 10, longBlock2, 1);

        when(aiJobTxService.claimPendingJob(jobId)).thenReturn(Optional.of(snapshot));
        when(aiJobTxService.loadChunks(List.of(401L))).thenReturn(List.of(c1, c2));
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false);
        when(geminiClientService.getModel()).thenReturn("gemini-4-hydrogen");
        when(geminiClientService.generateText(anyString(), anyString()))
                .thenReturn("- Ý chính đoạn 1")
                .thenReturn("- Ý chính đoạn 2")
                .thenReturn("# Tóm tắt tổng hợp\n\n- Nội dung đầy đủ");

        worker.processJob(jobId);

        verify(geminiClientService, times(3)).generateText(anyString(), anyString());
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
        when(aiJobTxService.loadChunks(List.of(401L))).thenReturn(List.of(c1));
        when(aiJobTxService.isJobCancelled(jobId)).thenReturn(false, true);

        worker.processJob(jobId);

        verify(geminiClientService, never()).generateText(anyString(), anyString());
        verify(aiJobTxService, never()).completeSummaryJob(anyString(), any(), any(), anyString(), anyString(), anyString());
    }
}
