package com.aistudy.assistant.ai.worker;

import com.aistudy.assistant.ai.dto.AiJobResponse;
import com.aistudy.assistant.ai.entity.AiJob;
import com.aistudy.assistant.ai.entity.AiJobStatus;
import com.aistudy.assistant.ai.entity.AiJobType;
import com.aistudy.assistant.ai.entity.AiSummary;
import com.aistudy.assistant.ai.entity.SummaryLength;
import com.aistudy.assistant.ai.mapper.AiMapper;
import com.aistudy.assistant.ai.repository.AiJobRepository;
import com.aistudy.assistant.ai.repository.AiSummaryRepository;
import com.aistudy.assistant.ai.service.AiFlashcardValidator;
import com.aistudy.assistant.ai.service.AiQuizValidator;
import com.aistudy.assistant.ai.service.AiRagCacheService;
import com.aistudy.assistant.ai.service.AiRagCacheService.CachedExplanation;
import com.aistudy.assistant.ai.service.AiRagCacheService.CachedExplanationSource;
import com.aistudy.assistant.ai.service.AiStudyPlanValidator;
import com.aistudy.assistant.ai.service.AiTelemetryLogger;
import com.aistudy.assistant.ai.service.ChunkGroundingService.ChunkCandidate;
import com.aistudy.assistant.assignment.repository.AssignmentRepository;
import com.aistudy.assistant.classroom.repository.ClassMemberRepository;
import com.aistudy.assistant.classroom.repository.ClassMemberRepository.ActiveClassRoleProjection;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.learning.dto.StudentDashboardResponse.DueAssignmentSummary;
import com.aistudy.assistant.learning.entity.AttemptStatus;
import com.aistudy.assistant.learning.entity.Course;
import com.aistudy.assistant.learning.entity.Material;
import com.aistudy.assistant.learning.entity.MaterialChunk;
import com.aistudy.assistant.learning.entity.Question;
import com.aistudy.assistant.learning.entity.QuestionOption;
import com.aistudy.assistant.learning.entity.QuestionType;
import com.aistudy.assistant.learning.entity.Quiz;
import com.aistudy.assistant.learning.entity.QuizDifficulty;
import com.aistudy.assistant.learning.entity.QuizMaterial;
import com.aistudy.assistant.learning.entity.QuizMaterialId;
import com.aistudy.assistant.learning.entity.Topic;
import com.aistudy.assistant.learning.flashcard.entity.Flashcard;
import com.aistudy.assistant.learning.flashcard.entity.FlashcardDeck;
import com.aistudy.assistant.learning.flashcard.repository.FlashcardDeckRepository;
import com.aistudy.assistant.learning.flashcard.repository.FlashcardRepository;
import com.aistudy.assistant.learning.repository.AttemptAnswerRepository;
import com.aistudy.assistant.learning.repository.AttemptAnswerRepository.TopicPerformanceProjection;
import com.aistudy.assistant.learning.repository.CourseRepository;
import com.aistudy.assistant.learning.repository.MaterialChunkRepository;
import com.aistudy.assistant.learning.repository.MaterialRepository;
import com.aistudy.assistant.learning.repository.QuestionOptionRepository;
import com.aistudy.assistant.learning.repository.QuestionRepository;
import com.aistudy.assistant.learning.repository.QuizMaterialRepository;
import com.aistudy.assistant.learning.repository.QuizRepository;
import com.aistudy.assistant.learning.repository.TopicRepository;
import com.aistudy.assistant.schedule.entity.Event;
import com.aistudy.assistant.schedule.entity.Goal;
import com.aistudy.assistant.schedule.entity.GoalPriority;
import com.aistudy.assistant.schedule.entity.StudyPlan;
import com.aistudy.assistant.schedule.entity.StudyPlanItem;
import com.aistudy.assistant.schedule.entity.StudyPlanItemDecision;
import com.aistudy.assistant.schedule.entity.StudyPlanStatus;
import com.aistudy.assistant.schedule.repository.EventRepository;
import com.aistudy.assistant.schedule.repository.GoalRepository;
import com.aistudy.assistant.schedule.repository.StudyPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Short-lived transactional persistence helper for {@link AiJobWorker}.
 * Isolates database reads and writes from slow external Gemini requests.
 */
@Service
@RequiredArgsConstructor(onConstructor_ = @Autowired)
public class AiJobTxService {

    private final AiJobRepository aiJobRepository;
    private final AiSummaryRepository aiSummaryRepository;
    private final MaterialRepository materialRepository;
    private final MaterialChunkRepository materialChunkRepository;
    private final CourseRepository courseRepository;
    private final TopicRepository topicRepository;
    private final QuizRepository quizRepository;
    private final QuizMaterialRepository quizMaterialRepository;
    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository questionOptionRepository;
    private final FlashcardDeckRepository flashcardDeckRepository;
    private final FlashcardRepository flashcardRepository;
    private final GoalRepository goalRepository;
    private final ClassMemberRepository classMemberRepository;
    private final EventRepository eventRepository;
    private final AssignmentRepository assignmentRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final StudyPlanRepository studyPlanRepository;
    private final AiMapper aiMapper;
    private final AiRagCacheService ragCacheService;
    private final TransactionTemplate transactionTemplate;

    public record ChunkLoadResult(
            List<ChunkCandidate> chunks,
            long dbReadMs,
            boolean cacheHit
    ) {
    }

    public record ClaimedJobSnapshot(
            String jobId,
            Long userId,
            AiJobType type,
            Map<String, Object> inputJson
    ) {
    }

    @Transactional
    public Optional<ClaimedJobSnapshot> claimPendingJob(String jobId) {
        int claimed = aiJobRepository.claimPendingJob(
                jobId,
                AiJobStatus.PENDING,
                AiJobStatus.RUNNING,
                Instant.now()
        );
        if (claimed == 0) {
            return Optional.empty();
        }
        return aiJobRepository.findWithUserById(jobId)
                .map(job -> new ClaimedJobSnapshot(
                        job.getId(),
                        job.getUser().getId(),
                        job.getType(),
                        job.getInputJson() != null ? new HashMap<>(job.getInputJson()) : new HashMap<>()
                ));
    }

    @Transactional(readOnly = true)
    public boolean isJobCancelled(String jobId) {
        return aiJobRepository.existsByIdAndStatus(jobId, AiJobStatus.CANCELLED);
    }

    public List<ChunkCandidate> loadChunks(List<Long> materialIds) {
        return loadChunksWithStats(materialIds).chunks();
    }

    public ChunkLoadResult loadChunksWithStats(List<Long> materialIds) {
        if (materialIds == null || materialIds.isEmpty()) {
            return new ChunkLoadResult(List.of(), 0L, false);
        }

        List<Long> distinctIds = materialIds.stream().distinct().toList();
        Map<Long, List<ChunkCandidate>> chunksByMaterial = new LinkedHashMap<>();
        List<Long> missedIds = new ArrayList<>();
        boolean cacheHit = false;

        for (Long materialId : distinctIds) {
            List<ChunkCandidate> cached = ragCacheService != null ? ragCacheService.getMaterialChunks(materialId) : null;
            if (cached != null) {
                chunksByMaterial.put(materialId, cached);
                cacheHit = true;
            } else {
                missedIds.add(materialId);
            }
        }

        long dbReadMs = 0L;
        if (!missedIds.isEmpty()) {
            long dbStartNs = System.nanoTime();
            List<ChunkCandidate> loaded = transactionTemplate != null
                    ? transactionTemplate.execute(status -> {
                        status.setRollbackOnly();
                        return materialChunkRepository.findChunkCandidatesByMaterialIdIn(missedIds);
                    })
                    : materialChunkRepository.findChunkCandidatesByMaterialIdIn(missedIds);
            dbReadMs = AiTelemetryLogger.elapsedMs(dbStartNs);

            Map<Long, List<ChunkCandidate>> grouped = (loaded != null ? loaded : List.<ChunkCandidate>of()).stream()
                    .collect(Collectors.groupingBy(ChunkCandidate::materialId));
            for (Long missedId : missedIds) {
                List<ChunkCandidate> matChunks = grouped.getOrDefault(missedId, List.of());
                if (ragCacheService != null) {
                    ragCacheService.putMaterialChunks(missedId, matChunks);
                }
                chunksByMaterial.put(missedId, matChunks);
            }
        }

        List<ChunkCandidate> ordered = new ArrayList<>();
        for (Long materialId : distinctIds) {
            List<ChunkCandidate> matChunks = chunksByMaterial.get(materialId);
            if (matChunks != null && !matChunks.isEmpty()) {
                ordered.addAll(matChunks);
            }
        }
        return new ChunkLoadResult(ordered, dbReadMs, cacheHit);
    }

    @Transactional
    public void completeSummaryJob(
            String jobId,
            Long materialId,
            SummaryLength length,
            String content,
            String model,
            String promptVersion) {
        AiJob job = aiJobRepository.findWithUserById(jobId)
                .orElseThrow(() -> new AppException(ErrorCode.AI_JOB_NOT_FOUND));
        if (job.getStatus() == AiJobStatus.CANCELLED) {
            return;
        }
        Material material = materialRepository.findByIdAndDeletedAtIsNull(materialId)
                .orElseThrow(() -> new AppException(ErrorCode.MATERIAL_NOT_FOUND));

        AiSummary summary = AiSummary.builder()
                .material(material)
                .user(job.getUser())
                .length(length != null ? length : SummaryLength.MEDIUM)
                .content(content)
                .model(model)
                .promptVersion(promptVersion)
                .sourceJob(job)
                .build();
        summary = aiSummaryRepository.save(summary);

        job.setStatus(AiJobStatus.SUCCEEDED);
        job.setResultType("SUMMARY");
        job.setResultId(summary.getId());
        job.setErrorCode(null);
        job.setErrorMessage(null);
        job.setFinishedAt(Instant.now());
        aiJobRepository.save(job);
    }

    @Transactional
    public void completeExplainJob(
            String jobId,
            Long materialId,
            Map<String, Object> explanationOutput) {
        AiJob job = aiJobRepository.findById(jobId)
                .orElseThrow(() -> new AppException(ErrorCode.AI_JOB_NOT_FOUND));
        if (job.getStatus() == AiJobStatus.CANCELLED) {
            return;
        }

        Map<String, Object> updatedInput = job.getInputJson() != null
                ? new HashMap<>(job.getInputJson())
                : new HashMap<>();
        updatedInput.put("output", explanationOutput);
        job.setInputJson(updatedInput);
        job.setStatus(AiJobStatus.SUCCEEDED);
        job.setResultType("EXPLANATION");
        job.setResultId(materialId);
        job.setErrorCode(null);
        job.setErrorMessage(null);
        job.setFinishedAt(Instant.now());
        aiJobRepository.save(job);

        cacheExplanationAfterCommit(materialId, updatedInput, explanationOutput);
    }

    @SuppressWarnings("unchecked")
    private void cacheExplanationAfterCommit(
            Long materialId,
            Map<String, Object> input,
            Map<String, Object> output) {
        if (ragCacheService == null || materialId == null || output == null) {
            return;
        }
        String concept = output.get("concept") instanceof String c ? c : (input.get("concept") instanceof String ic ? ic : null);
        String explanation = output.get("explanation") instanceof String e ? e : null;
        if (!StringUtils.hasText(concept) || !StringUtils.hasText(explanation)) {
            return;
        }
        String contentHash = materialRepository.findByIdAndDeletedAtIsNull(materialId)
                .map(Material::getContentHash)
                .orElse(null);
        if (!StringUtils.hasText(contentHash)) {
            return;
        }

        String contextSnippet = input.get("contextSnippet") instanceof String cs ? cs : null;
        boolean allowExternal = Boolean.TRUE.equals(input.get("allowExternalKnowledge"));
        boolean grounded = Boolean.TRUE.equals(output.get("grounded"));
        String aiAddedNote = output.get("aiAddedNote") instanceof String note ? note : null;
        String model = output.get("model") instanceof String m ? m : "";
        String promptVersion = output.get("promptVersion") instanceof String pv ? pv : "";

        List<CachedExplanationSource> sources = new ArrayList<>();
        if (output.get("sources") instanceof List<?> rawSources) {
            for (Object item : rawSources) {
                if (item instanceof Map<?, ?> srcMap) {
                    Long srcMatId = srcMap.get("materialId") instanceof Number n ? n.longValue() : materialId;
                    String fileName = srcMap.get("fileName") instanceof String fn ? fn : "";
                    Integer page = srcMap.get("page") instanceof Number n ? n.intValue() : null;
                    Long chunkId = srcMap.get("chunkId") instanceof Number n ? n.longValue() : null;
                    sources.add(new CachedExplanationSource(srcMatId, fileName, page, chunkId));
                }
            }
        }

        CachedExplanation cached = new CachedExplanation(
                materialId,
                explanation,
                grounded,
                List.copyOf(sources),
                aiAddedNote,
                model,
                promptVersion
        );

        Runnable cacheTask = () -> ragCacheService.putExplanation(contentHash, concept, contextSnippet, allowExternal, cached);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cacheTask.run();
                }
            });
        } else {
            cacheTask.run();
        }
    }

    @Transactional
    public void completeQuizJob(
            String jobId,
            Long courseId,
            List<Long> materialIds,
            Long topicId,
            String title,
            QuizDifficulty difficulty,
            QuestionType questionType,
            List<AiQuizValidator.GeneratedQuestion> generatedQuestions,
            String model,
            String promptVersion) {
        AiJob job = aiJobRepository.findWithUserById(jobId)
                .orElseThrow(() -> new AppException(ErrorCode.AI_JOB_NOT_FOUND));
        if (job.getStatus() == AiJobStatus.CANCELLED) {
            return;
        }

        Course course = courseRepository.findByIdAndDeletedAtIsNull(courseId)
                .orElseThrow(() -> new AppException(ErrorCode.COURSE_NOT_FOUND));
        Topic topic = topicId != null ? topicRepository.findById(topicId).orElse(null) : null;

        List<Material> materials = materialRepository.findByIdInAndDeletedAtIsNull(materialIds);
        if (materials.isEmpty()) {
            throw new AppException(ErrorCode.MATERIAL_NOT_FOUND);
        }

        Quiz quiz = Quiz.builder()
                .owner(job.getUser())
                .course(course)
                .title(title)
                .difficulty(difficulty != null ? difficulty : QuizDifficulty.MEDIUM)
                .questionCount(generatedQuestions.size())
                .sourceJobId(job.getId())
                .model(model)
                .promptVersion(promptVersion)
                .build();
        quiz = quizRepository.save(quiz);

        List<QuizMaterial> quizMaterials = new ArrayList<>();
        for (Material material : materials) {
            quizMaterials.add(QuizMaterial.builder()
                    .id(new QuizMaterialId(quiz.getId(), material.getId()))
                    .quiz(quiz)
                    .material(material)
                    .build());
        }
        quizMaterialRepository.saveAll(quizMaterials);

        List<Long> chunkIds = generatedQuestions.stream()
                .map(AiQuizValidator.GeneratedQuestion::sourceChunkId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        Map<Long, MaterialChunk> chunkMap = chunkIds.isEmpty()
                ? Map.of()
                : materialChunkRepository.findAllById(chunkIds).stream()
                        .collect(Collectors.toMap(MaterialChunk::getId, Function.identity()));

        List<Question> questionsToSave = new ArrayList<>(generatedQuestions.size());
        for (int index = 0; index < generatedQuestions.size(); index++) {
            AiQuizValidator.GeneratedQuestion generated = generatedQuestions.get(index);
            MaterialChunk sourceChunk = generated.sourceChunkId() != null
                    ? chunkMap.get(generated.sourceChunkId())
                    : null;

            questionsToSave.add(Question.builder()
                    .quiz(quiz)
                    .topic(topic)
                    .position(index + 1)
                    .content(generated.content())
                    .type(questionType != null ? questionType : QuestionType.SINGLE_CHOICE)
                    .explanation(generated.explanation())
                    .sourceChunk(sourceChunk)
                    .build());
        }
        List<Question> savedQuestions = questionRepository.saveAll(questionsToSave);

        List<QuestionOption> allOptions = new ArrayList<>();
        for (int index = 0; index < generatedQuestions.size(); index++) {
            Question question = savedQuestions.get(index);
            for (AiQuizValidator.GeneratedOption opt : generatedQuestions.get(index).options()) {
                allOptions.add(QuestionOption.builder()
                        .question(question)
                        .label(opt.label())
                        .content(opt.content())
                        .isCorrect(opt.isCorrect())
                        .build());
            }
        }
        questionOptionRepository.saveAll(allOptions);

        job.setStatus(AiJobStatus.SUCCEEDED);
        job.setResultType("QUIZ");
        job.setResultId(quiz.getId());
        job.setErrorCode(null);
        job.setErrorMessage(null);
        job.setFinishedAt(Instant.now());
        aiJobRepository.save(job);
    }

    @Transactional
    public void completeFlashcardJob(
            String jobId,
            Long deckId,
            Long courseId,
            String deckTitle,
            List<AiFlashcardValidator.GeneratedFlashcard> generatedCards) {
        AiJob job = aiJobRepository.findWithUserById(jobId)
                .orElseThrow(() -> new AppException(ErrorCode.AI_JOB_NOT_FOUND));
        if (job.getStatus() == AiJobStatus.CANCELLED) {
            return;
        }

        FlashcardDeck deck;
        if (deckId != null) {
            deck = flashcardDeckRepository.findWithDetailsById(deckId)
                    .orElseThrow(() -> new AppException(ErrorCode.FLASHCARD_DECK_NOT_FOUND));
            if (!deck.getOwner().getId().equals(job.getUser().getId())) {
                throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
            }
        } else {
            Course course = courseId != null
                    ? courseRepository.findByIdAndDeletedAtIsNull(courseId).orElse(null)
                    : null;
            deck = flashcardDeckRepository.save(FlashcardDeck.builder()
                    .owner(job.getUser())
                    .course(course)
                    .title(deckTitle)
                    .build());
        }

        List<Long> chunkIds = generatedCards.stream()
                .map(AiFlashcardValidator.GeneratedFlashcard::sourceChunkId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        Map<Long, MaterialChunk> chunkMap = chunkIds.isEmpty()
                ? Map.of()
                : materialChunkRepository.findAllById(chunkIds).stream()
                        .collect(Collectors.toMap(MaterialChunk::getId, Function.identity()));

        List<Flashcard> cards = new ArrayList<>(generatedCards.size());
        for (AiFlashcardValidator.GeneratedFlashcard generated : generatedCards) {
            MaterialChunk sourceChunk = generated.sourceChunkId() != null
                    ? chunkMap.get(generated.sourceChunkId())
                    : null;
            cards.add(Flashcard.builder()
                    .deck(deck)
                    .front(generated.front())
                    .back(generated.back())
                    .sourceChunk(sourceChunk)
                    .build());
        }
        flashcardRepository.saveAll(cards);

        job.setStatus(AiJobStatus.SUCCEEDED);
        job.setResultType("FLASHCARD_DECK");
        job.setResultId(deck.getId());
        job.setErrorCode(null);
        job.setErrorMessage(null);
        job.setFinishedAt(Instant.now());
        aiJobRepository.save(job);
    }

    public record BusyEventSummary(
            String title,
            String type,
            Instant startAt,
            Instant endAt
    ) {
    }

    public record WeakTopicSummary(
            String topicTitle,
            double accuracyRate,
            long sampleSize
    ) {
    }

    public record StudyPlanContext(
            String goalTitle,
            String subject,
            LocalDate goalDueDate,
            GoalPriority priority,
            Map<String, Object> freeTime,
            List<BusyEventSummary> busyEvents,
            List<DueAssignmentSummary> dueAssignments,
            List<WeakTopicSummary> weakTopics
    ) {
    }

    @Transactional(readOnly = true)
    public StudyPlanContext loadStudyPlanContext(Long userId, Long goalId, LocalDate fromDate, LocalDate toDate) {
        String goalTitle;
        String subject;
        LocalDate goalDueDate;
        com.aistudy.assistant.schedule.entity.GoalPriority priority;
        Map<String, Object> freeTime;

        if (goalId != null) {
            Goal goal = goalRepository.findByIdAndUserId(goalId, userId)
                    .orElseThrow(() -> new AppException(ErrorCode.GOAL_NOT_FOUND));
            goalTitle = goal.getTitle();
            subject = goal.getSubject();
            goalDueDate = goal.getDueDate();
            priority = goal.getPriority();
            freeTime = goal.getFreeTime() != null ? goal.getFreeTime() : Map.of();
        } else {
            List<Goal> activeGoals = goalRepository.findByUserIdAndStatus(
                    userId,
                    com.aistudy.assistant.schedule.entity.GoalStatus.ACTIVE,
                    PageRequest.of(0, 20)
            ).getContent();
            if (activeGoals.isEmpty()) {
                throw new AppException(ErrorCode.GOAL_NOT_FOUND, "Bạn chưa có mục tiêu đang thực hiện nào.");
            }
            goalTitle = activeGoals.stream()
                    .map(g -> g.getTitle() + (g.getSubject() != null && !g.getSubject().isBlank() ? " (" + g.getSubject() + ")" : ""))
                    .reduce((a, b) -> a + "; " + b)
                    .orElse("Tất cả mục tiêu đang thực hiện");
            subject = activeGoals.stream()
                    .map(Goal::getSubject)
                    .filter(s -> s != null && !s.isBlank())
                    .distinct()
                    .reduce((a, b) -> a + ", " + b)
                    .orElse("Tổng hợp");
            goalDueDate = activeGoals.stream()
                    .map(Goal::getDueDate)
                    .filter(java.util.Objects::nonNull)
                    .min(LocalDate::compareTo)
                    .orElse(null);
            priority = activeGoals.stream()
                    .map(Goal::getPriority)
                    .filter(java.util.Objects::nonNull)
                    .max(java.util.Comparator.comparingInt(p -> switch (p) {
                        case HIGH -> 3;
                        case MEDIUM -> 2;
                        case LOW -> 1;
                    }))
                    .orElse(com.aistudy.assistant.schedule.entity.GoalPriority.MEDIUM);

            java.util.LinkedHashSet<String> mergedWeekdays = new java.util.LinkedHashSet<>();
            int maxHoursPerDay = 2;
            for (Goal g : activeGoals) {
                Map<String, Object> ft = g.getFreeTime();
                if (ft == null) continue;
                Object wd = ft.get("weekdays");
                if (wd instanceof java.util.Collection<?> list) {
                    for (Object item : list) {
                        if (item != null) mergedWeekdays.add(item.toString());
                    }
                }
                Object h = ft.get("hoursPerDay");
                if (h instanceof Number n) {
                    maxHoursPerDay = Math.max(maxHoursPerDay, n.intValue());
                }
            }
            freeTime = Map.of(
                    "weekdays", new ArrayList<>(mergedWeekdays),
                    "hoursPerDay", maxHoursPerDay
            );
        }

        Instant rangeFrom = fromDate.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant rangeTo = toDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();

        List<Long> activeClassIds = classMemberRepository.findActiveClassRolesByUserId(userId).stream()
                .map(ActiveClassRoleProjection::getClassId)
                .distinct()
                .toList();
        List<Event> events = activeClassIds.isEmpty()
                ? eventRepository.findOwnerEventsInRange(userId, rangeFrom, rangeTo)
                : eventRepository.findCalendarEventsInRange(userId, activeClassIds, rangeFrom, rangeTo);
        List<BusyEventSummary> busyEvents = events.stream()
                .map(e -> new BusyEventSummary(
                        e.getTitle(),
                        e.getType().name(),
                        e.getStartAt(),
                        e.getEndAt()
                ))
                .toList();

        List<DueAssignmentSummary> dueAssignments = assignmentRepository.findUpcomingUnsubmittedForStudent(
                userId,
                Instant.now(),
                PageRequest.of(0, 10)
        );

        List<WeakTopicSummary> weakTopics = attemptAnswerRepository.findTopicPerformance(userId, AttemptStatus.SUBMITTED)
                .stream()
                .map(row -> {
                    long total = row.getSampleSize() != null ? row.getSampleSize() : 0L;
                    long correct = row.getCorrectCount() != null ? row.getCorrectCount() : 0L;
                    double accuracy = total > 0 ? Math.round((correct * 1000.0) / total) / 10.0 : 0.0;
                    return new WeakTopicSummary(row.getTopicTitle(), accuracy, total);
                })
                .filter(topic -> topic.accuracyRate() < 85.0 || topic.sampleSize() >= 3)
                .limit(10)
                .toList();

        return new StudyPlanContext(
                goalTitle,
                subject,
                goalDueDate,
                priority,
                freeTime,
                busyEvents,
                dueAssignments,
                weakTopics
        );
    }

    @Transactional
    public void completeStudyPlanJob(
            String jobId,
            AiStudyPlanValidator.GeneratedStudyPlan generatedPlan,
            String model,
            String promptVersion) {
        AiJob job = aiJobRepository.findWithUserById(jobId)
                .orElseThrow(() -> new AppException(ErrorCode.AI_JOB_NOT_FOUND));
        if (job.getStatus() == AiJobStatus.CANCELLED) {
            return;
        }

        StudyPlan plan = StudyPlan.builder()
                .user(job.getUser())
                .job(job)
                .status(StudyPlanStatus.PROPOSED)
                .rationale(generatedPlan.rationale())
                .model(model)
                .promptVersion(promptVersion)
                .items(new ArrayList<>())
                .build();

        for (AiStudyPlanValidator.GeneratedPlanItem itemDto : generatedPlan.items()) {
            StudyPlanItem item = StudyPlanItem.builder()
                    .plan(plan)
                    .title(itemDto.title())
                    .plannedStart(itemDto.plannedStart())
                    .plannedEnd(itemDto.plannedEnd())
                    .decision(StudyPlanItemDecision.PENDING)
                    .build();
            plan.getItems().add(item);
        }

        StudyPlan savedPlan = studyPlanRepository.save(plan);

        job.setStatus(AiJobStatus.SUCCEEDED);
        job.setResultType("STUDY_PLAN");
        job.setResultId(savedPlan.getId());
        job.setErrorCode(null);
        job.setErrorMessage(null);
        job.setFinishedAt(Instant.now());
        aiJobRepository.save(job);
    }

    @Transactional
    public void failJob(String jobId, String errorCode, String errorMessage) {
        aiJobRepository.findById(jobId).ifPresent(job -> {
            if (job.getStatus() == AiJobStatus.CANCELLED) {
                return;
            }
            job.setStatus(AiJobStatus.FAILED);
            job.setErrorCode(errorCode);
            job.setErrorMessage(errorMessage);
            job.setFinishedAt(Instant.now());
            aiJobRepository.save(job);
        });
    }

    @Transactional(readOnly = true)
    public Optional<AiJobResponse> findJobResponse(String jobId) {
        return aiJobRepository.findById(jobId).map(aiMapper::toJobResponse);
    }
}
