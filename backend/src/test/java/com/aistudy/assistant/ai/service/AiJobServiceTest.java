package com.aistudy.assistant.ai.service;

import com.aistudy.assistant.admin.service.AiQuotaService;
import com.aistudy.assistant.ai.dto.AiJobAcceptedResponse;
import com.aistudy.assistant.ai.dto.CreateExplanationRequest;
import com.aistudy.assistant.ai.dto.CreateSummaryRequest;
import com.aistudy.assistant.ai.entity.AiJob;
import com.aistudy.assistant.ai.entity.AiJobStatus;
import com.aistudy.assistant.ai.entity.AiJobType;
import com.aistudy.assistant.ai.entity.AiSummary;
import com.aistudy.assistant.ai.entity.SummaryLength;
import com.aistudy.assistant.ai.mapper.AiMapper;
import com.aistudy.assistant.ai.repository.AiJobRepository;
import com.aistudy.assistant.ai.repository.AiSummaryRepository;
import com.aistudy.assistant.ai.service.ChunkGroundingService.ChunkCandidate;
import com.aistudy.assistant.ai.worker.AiJobCompletedEvent;
import com.aistudy.assistant.ai.worker.AiJobCreatedEvent;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.entity.UserStatus;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.UserPrincipal;
import com.aistudy.assistant.learning.entity.Material;
import com.aistudy.assistant.learning.entity.MaterialStatus;
import com.aistudy.assistant.learning.flashcard.repository.FlashcardDeckRepository;
import com.aistudy.assistant.learning.repository.CourseRepository;
import com.aistudy.assistant.learning.repository.MaterialChunkRepository;
import com.aistudy.assistant.learning.repository.MaterialRepository;
import com.aistudy.assistant.learning.repository.TopicRepository;
import com.aistudy.assistant.schedule.repository.GoalRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiJobServiceTest {

    @Mock
    private AiJobRepository aiJobRepository;
    @Mock
    private AiSummaryRepository aiSummaryRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CourseRepository courseRepository;
    @Mock
    private TopicRepository topicRepository;
    @Mock
    private MaterialRepository materialRepository;
    @Mock
    private MaterialChunkRepository materialChunkRepository;
    @Mock
    private FlashcardDeckRepository flashcardDeckRepository;
    @Mock
    private GoalRepository goalRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private AiQuotaService aiQuotaService;

    private AiRagCacheService ragCacheService;
    private AiJobServiceImpl aiJobService;
    private User student;
    private Material material;

    @BeforeEach
    void setUp() {
        ragCacheService = new AiRagCacheService();
        aiJobService = new AiJobServiceImpl(
                aiJobRepository,
                aiSummaryRepository,
                userRepository,
                courseRepository,
                topicRepository,
                materialRepository,
                materialChunkRepository,
                flashcardDeckRepository,
                goalRepository,
                new AiMapper(),
                eventPublisher,
                aiQuotaService,
                ragCacheService
        );

        student = User.builder()
                .id(10L)
                .email("student@aistudy.local")
                .passwordHash("hash")
                .fullName("Sinh Viên")
                .role(UserRole.STUDENT)
                .status(UserStatus.ACTIVE)
                .build();
        material = Material.builder()
                .id(401L)
                .owner(student)
                .fileName("Chuong1.pdf")
                .status(MaterialStatus.EXTRACTED)
                .contentHash("sha256-doc-abc")
                .updatedAt(Instant.now().minusSeconds(300))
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
    @DisplayName("requestSummary returns immediate SUCCEEDED job and pushes completion event when cached summary exists")
    void requestSummary_CacheHit_CompletesImmediately() {
        AiSummary cached = AiSummary.builder()
                .id(901L)
                .material(material)
                .user(student)
                .length(SummaryLength.MEDIUM)
                .content("# Bản tóm tắt đã có")
                .model("gemini-4-hydrogen")
                .promptVersion("summary-v2.0")
                .createdAt(Instant.now().minusSeconds(60))
                .build();

        when(materialRepository.findByIdAndDeletedAtIsNull(401L)).thenReturn(Optional.of(material));
        when(materialChunkRepository.countByMaterialId(401L)).thenReturn(3L);
        when(aiSummaryRepository.findFirstByMaterialIdAndUserIdAndLengthOrderByCreatedAtDescIdDesc(
                401L, 10L, SummaryLength.MEDIUM)).thenReturn(Optional.of(cached));
        when(userRepository.getReferenceById(10L)).thenReturn(student);
        when(aiJobRepository.save(any(AiJob.class))).thenAnswer(inv -> inv.getArgument(0));

        AiJobAcceptedResponse response = aiJobService.requestSummary(
                new CreateSummaryRequest(401L, SummaryLength.MEDIUM)
        );

        assertEquals(AiJobStatus.SUCCEEDED, response.status());
        verify(aiQuotaService).checkAndEnforceDailyQuota(10L);
        verify(eventPublisher).publishEvent(any(AiJobCompletedEvent.class));
    }

    @Test
    @DisplayName("requestSummary reuses summary from another material/user matching contentHash + length")
    void requestSummary_ContentHashCacheHit_CopiesSummaryForOwnerAndCompletesImmediately() {
        User anotherUser = User.builder().id(99L).email("other@aistudy.local").build();
        Material donorMaterial = Material.builder()
                .id(301L)
                .owner(anotherUser)
                .fileName("Original.pdf")
                .contentHash("sha256-doc-abc")
                .build();
        AiSummary donorSummary = AiSummary.builder()
                .id(777L)
                .material(donorMaterial)
                .user(anotherUser)
                .length(SummaryLength.MEDIUM)
                .content("# Tóm tắt dùng chung qua contentHash")
                .model("gemini-4-hydrogen")
                .promptVersion("summary-v2.0")
                .createdAt(Instant.now().minusSeconds(120))
                .build();

        when(materialRepository.findByIdAndDeletedAtIsNull(401L)).thenReturn(Optional.of(material));
        when(materialChunkRepository.countByMaterialId(401L)).thenReturn(3L);
        when(aiSummaryRepository.findFirstByMaterialIdAndUserIdAndLengthOrderByCreatedAtDescIdDesc(
                401L, 10L, SummaryLength.MEDIUM)).thenReturn(Optional.empty());
        when(aiSummaryRepository.findLatestByContentHashAndLength(
                eq("sha256-doc-abc"), eq(SummaryLength.MEDIUM), any(Pageable.class)))
                .thenReturn(List.of(donorSummary));
        when(userRepository.getReferenceById(10L)).thenReturn(student);
        when(aiJobRepository.save(any(AiJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(aiSummaryRepository.save(any(AiSummary.class))).thenAnswer(inv -> {
            AiSummary saved = inv.getArgument(0);
            saved.setId(902L);
            return saved;
        });

        AiJobAcceptedResponse response = aiJobService.requestSummary(
                new CreateSummaryRequest(401L, SummaryLength.MEDIUM)
        );

        assertEquals(AiJobStatus.SUCCEEDED, response.status());
        verify(aiQuotaService).checkAndEnforceDailyQuota(10L);

        ArgumentCaptor<AiSummary> summaryCaptor = ArgumentCaptor.forClass(AiSummary.class);
        verify(aiSummaryRepository).save(summaryCaptor.capture());
        assertEquals(10L, summaryCaptor.getValue().getUser().getId());
        assertEquals(401L, summaryCaptor.getValue().getMaterial().getId());
        assertEquals("# Tóm tắt dùng chung qua contentHash", summaryCaptor.getValue().getContent());

        ArgumentCaptor<AiJobCompletedEvent> eventCaptor = ArgumentCaptor.forClass(AiJobCompletedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertEquals(902L, eventCaptor.getValue().jobResponse().resultId());
        verify(eventPublisher, never()).publishEvent(any(AiJobCreatedEvent.class));
    }

    @Test
    @DisplayName("requestSummary queues PENDING job when forceRefresh is true even if cached summary exists")
    void requestSummary_ForceRefresh_QueuesPendingJob() {
        when(materialRepository.findByIdAndDeletedAtIsNull(401L)).thenReturn(Optional.of(material));
        when(materialChunkRepository.countByMaterialId(401L)).thenReturn(3L);
        when(userRepository.getReferenceById(10L)).thenReturn(student);
        when(aiJobRepository.save(any(AiJob.class))).thenAnswer(inv -> inv.getArgument(0));

        AiJobAcceptedResponse response = aiJobService.requestSummary(
                new CreateSummaryRequest(401L, SummaryLength.MEDIUM, true)
        );

        assertEquals(AiJobStatus.PENDING, response.status());
        verify(eventPublisher).publishEvent(any(AiJobCreatedEvent.class));
    }

    @Test
    @DisplayName("requestExplanation reuses explanation matching contentHash + normalized concept + snippet and remaps sources")
    void requestExplanation_ContentHashCacheHit_RemapsSourcesAndCompletesImmediately() {
        AiJob donorExplainJob = AiJob.builder()
                .id("donor-job-1")
                .type(AiJobType.EXPLAIN)
                .status(AiJobStatus.SUCCEEDED)
                .resultType("EXPLANATION")
                .resultId(301L)
                .finishedAt(Instant.now().minusSeconds(60))
                .inputJson(Map.of(
                        "materialId", 301L,
                        "concept", "sliding window",
                        "contextSnippet", "Kiểm soát luồng TCP",
                        "allowExternalKnowledge", false,
                        "output", Map.of(
                                "concept", "sliding window",
                                "explanation", "Cơ chế cửa sổ trượt điều tiết tốc độ gửi.",
                                "grounded", true,
                                "sources", List.of(Map.of(
                                        "materialId", 301L,
                                        "fileName", "Donor.pdf",
                                        "page", 5,
                                        "chunkId", 700L
                                )),
                                "model", "gemini-4-hydrogen",
                                "promptVersion", "explain-v2.0"
                        )
                ))
                .build();

        when(materialRepository.findByIdAndDeletedAtIsNull(401L)).thenReturn(Optional.of(material));
        when(materialChunkRepository.countByMaterialId(401L)).thenReturn(2L);
        when(aiJobRepository.findSucceededExplanationsByContentHash(eq("sha256-doc-abc"), any(Pageable.class)))
                .thenReturn(List.of(donorExplainJob));
        when(materialChunkRepository.findChunkCandidatesByMaterialIdIn(List.of(301L)))
                .thenReturn(List.of(new ChunkCandidate(700L, 301L, "Donor.pdf", 5, 5, "TCP", 0)));
        when(materialChunkRepository.findChunkCandidatesByMaterialIdIn(List.of(401L)))
                .thenReturn(List.of(new ChunkCandidate(884L, 401L, "Chuong1.pdf", 5, 5, "TCP", 0)));
        when(userRepository.getReferenceById(10L)).thenReturn(student);
        when(aiJobRepository.save(any(AiJob.class))).thenAnswer(inv -> inv.getArgument(0));

        AiJobAcceptedResponse response = aiJobService.requestExplanation(
                new CreateExplanationRequest(401L, "  Sliding   Window ", "Kiểm soát   luồng TCP", false)
        );

        assertEquals(AiJobStatus.SUCCEEDED, response.status());
        verify(aiQuotaService).checkAndEnforceDailyQuota(10L);
        verify(eventPublisher, never()).publishEvent(any(AiJobCreatedEvent.class));

        ArgumentCaptor<AiJobCompletedEvent> eventCaptor = ArgumentCaptor.forClass(AiJobCompletedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        Map<String, Object> payload = eventCaptor.getValue().jobResponse().resultPayload();
        assertNotNull(payload);
        assertEquals("Cơ chế cửa sổ trượt điều tiết tốc độ gửi.", payload.get("explanation"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> sources = (List<Map<String, Object>>) payload.get("sources");
        assertEquals(1, sources.size());
        assertEquals(401L, sources.get(0).get("materialId"));
        assertEquals("Chuong1.pdf", sources.get(0).get("fileName"));
        assertEquals(884L, sources.get(0).get("chunkId"));
    }

    @Test
    @DisplayName("requestExplanation queues PENDING job when forceRefresh is true")
    void requestExplanation_ForceRefresh_QueuesPendingJob() {
        when(materialRepository.findByIdAndDeletedAtIsNull(401L)).thenReturn(Optional.of(material));
        when(materialChunkRepository.countByMaterialId(401L)).thenReturn(2L);
        when(userRepository.getReferenceById(10L)).thenReturn(student);
        when(aiJobRepository.save(any(AiJob.class))).thenAnswer(inv -> inv.getArgument(0));

        AiJobAcceptedResponse response = aiJobService.requestExplanation(
                new CreateExplanationRequest(401L, "Sliding Window", null, false, true)
        );

        assertEquals(AiJobStatus.PENDING, response.status());
        verify(eventPublisher).publishEvent(any(AiJobCreatedEvent.class));
    }
}
