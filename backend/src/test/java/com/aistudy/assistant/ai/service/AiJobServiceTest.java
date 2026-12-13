package com.aistudy.assistant.ai.service;

import com.aistudy.assistant.admin.service.AiQuotaService;
import com.aistudy.assistant.ai.dto.AiJobAcceptedResponse;
import com.aistudy.assistant.ai.dto.CreateSummaryRequest;
import com.aistudy.assistant.ai.entity.AiJob;
import com.aistudy.assistant.ai.entity.AiJobStatus;
import com.aistudy.assistant.ai.entity.AiSummary;
import com.aistudy.assistant.ai.entity.SummaryLength;
import com.aistudy.assistant.ai.mapper.AiMapper;
import com.aistudy.assistant.ai.repository.AiJobRepository;
import com.aistudy.assistant.ai.repository.AiSummaryRepository;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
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

    private AiJobServiceImpl aiJobService;
    private User student;
    private Material material;

    @BeforeEach
    void setUp() {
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
                aiQuotaService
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
}
