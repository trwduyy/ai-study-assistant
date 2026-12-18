package com.aistudy.assistant.ai.service;

import com.aistudy.assistant.admin.service.AiQuotaService;
import com.aistudy.assistant.ai.dto.AiJobAcceptedResponse;
import com.aistudy.assistant.ai.dto.AiJobCancelResponse;
import com.aistudy.assistant.ai.dto.AiJobResponse;
import com.aistudy.assistant.ai.dto.AiSummaryResponse;
import com.aistudy.assistant.ai.dto.CreateExplanationRequest;
import com.aistudy.assistant.ai.dto.CreateSummaryRequest;
import com.aistudy.assistant.ai.dto.GenerateAiFlashcardsRequest;
import com.aistudy.assistant.ai.dto.GenerateAiQuizRequest;
import com.aistudy.assistant.ai.dto.GenerateStudyPlanRequest;
import com.aistudy.assistant.ai.entity.AiJob;
import com.aistudy.assistant.ai.entity.AiJobStatus;
import com.aistudy.assistant.ai.entity.AiJobType;
import com.aistudy.assistant.ai.entity.AiSummary;
import com.aistudy.assistant.ai.entity.SummaryLength;
import com.aistudy.assistant.ai.integration.GeminiClientService.TokenUsage;
import com.aistudy.assistant.ai.mapper.AiMapper;
import com.aistudy.assistant.ai.repository.AiJobRepository;
import com.aistudy.assistant.ai.repository.AiSummaryRepository;
import com.aistudy.assistant.ai.service.AiRagCacheService.CachedExplanation;
import com.aistudy.assistant.ai.service.AiRagCacheService.CachedExplanationSource;
import com.aistudy.assistant.ai.service.ChunkGroundingService.ChunkCandidate;
import com.aistudy.assistant.ai.worker.AiJobCompletedEvent;
import com.aistudy.assistant.ai.worker.AiJobCreatedEvent;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.common.filter.TraceIdFilter;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.SecurityUtils;
import com.aistudy.assistant.learning.entity.Course;
import com.aistudy.assistant.learning.entity.Material;
import com.aistudy.assistant.learning.entity.MaterialStatus;
import com.aistudy.assistant.learning.entity.QuestionType;
import com.aistudy.assistant.learning.entity.QuizDifficulty;
import com.aistudy.assistant.learning.entity.Topic;
import com.aistudy.assistant.learning.flashcard.entity.FlashcardDeck;
import com.aistudy.assistant.learning.flashcard.repository.FlashcardDeckRepository;
import com.aistudy.assistant.learning.repository.CourseRepository;
import com.aistudy.assistant.learning.repository.MaterialChunkRepository;
import com.aistudy.assistant.learning.repository.MaterialRepository;
import com.aistudy.assistant.learning.repository.TopicRepository;
import com.aistudy.assistant.schedule.entity.Goal;
import com.aistudy.assistant.schedule.repository.GoalRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
public class AiJobServiceImpl implements AiJobService {

    private static final int EXPLANATION_CACHE_LOOKUP_LIMIT = 50;

    private final AiJobRepository aiJobRepository;
    private final AiSummaryRepository aiSummaryRepository;
    private final UserRepository userRepository;
    private final CourseRepository courseRepository;
    private final TopicRepository topicRepository;
    private final MaterialRepository materialRepository;
    private final MaterialChunkRepository materialChunkRepository;
    private final FlashcardDeckRepository flashcardDeckRepository;
    private final GoalRepository goalRepository;
    private final AiMapper aiMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final AiQuotaService aiQuotaService;
    private final AiRagCacheService ragCacheService;

    @Autowired
    public AiJobServiceImpl(
            AiJobRepository aiJobRepository,
            AiSummaryRepository aiSummaryRepository,
            UserRepository userRepository,
            CourseRepository courseRepository,
            TopicRepository topicRepository,
            MaterialRepository materialRepository,
            MaterialChunkRepository materialChunkRepository,
            FlashcardDeckRepository flashcardDeckRepository,
            GoalRepository goalRepository,
            AiMapper aiMapper,
            ApplicationEventPublisher eventPublisher,
            AiQuotaService aiQuotaService,
            AiRagCacheService ragCacheService) {
        this.aiJobRepository = aiJobRepository;
        this.aiSummaryRepository = aiSummaryRepository;
        this.userRepository = userRepository;
        this.courseRepository = courseRepository;
        this.topicRepository = topicRepository;
        this.materialRepository = materialRepository;
        this.materialChunkRepository = materialChunkRepository;
        this.flashcardDeckRepository = flashcardDeckRepository;
        this.goalRepository = goalRepository;
        this.aiMapper = aiMapper;
        this.eventPublisher = eventPublisher;
        this.aiQuotaService = aiQuotaService;
        this.ragCacheService = ragCacheService != null ? ragCacheService : AiRagCacheService.disabled();
    }

    AiJobServiceImpl(
            AiJobRepository aiJobRepository,
            AiSummaryRepository aiSummaryRepository,
            UserRepository userRepository,
            CourseRepository courseRepository,
            TopicRepository topicRepository,
            MaterialRepository materialRepository,
            MaterialChunkRepository materialChunkRepository,
            FlashcardDeckRepository flashcardDeckRepository,
            GoalRepository goalRepository,
            AiMapper aiMapper,
            ApplicationEventPublisher eventPublisher,
            AiQuotaService aiQuotaService) {
        this(
                aiJobRepository,
                aiSummaryRepository,
                userRepository,
                courseRepository,
                topicRepository,
                materialRepository,
                materialChunkRepository,
                flashcardDeckRepository,
                goalRepository,
                aiMapper,
                eventPublisher,
                aiQuotaService,
                AiRagCacheService.disabled()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public AiJobResponse getJob(String jobId) {
        AiJob job = requireOwnedJob(jobId);
        return aiMapper.toJobResponse(job);
    }

    @Override
    @Transactional
    public AiJobCancelResponse cancelJob(String jobId) {
        AiJob job = requireOwnedJob(jobId);
        if (job.getStatus().isTerminal() && job.getStatus() != AiJobStatus.CANCELLED) {
            throw new AppException(ErrorCode.CONFLICT, "Tác vụ AI đã hoàn tất hoặc kết thúc, không thể hủy.");
        }
        if (job.getStatus() != AiJobStatus.CANCELLED) {
            job.setStatus(AiJobStatus.CANCELLED);
            job.setFinishedAt(Instant.now());
            job = aiJobRepository.save(job);
            eventPublisher.publishEvent(new AiJobCompletedEvent(job.getUser().getId(), aiMapper.toJobResponse(job)));
        }
        return new AiJobCancelResponse(job.getId(), job.getStatus());
    }

    @Override
    @Transactional
    public AiJobAcceptedResponse requestSummary(CreateSummaryRequest request) {
        long startNs = System.nanoTime();
        Long userId = SecurityUtils.currentUserId();
        Material material = requireExtractedOwnedMaterial(request.materialId(), userId);

        SummaryLength length = request.length() != null ? request.length() : SummaryLength.MEDIUM;
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("materialId", material.getId());
        input.put("length", length.name());

        if (!Boolean.TRUE.equals(request.forceRefresh())) {
            AiSummary ownCached = aiSummaryRepository
                    .findFirstByMaterialIdAndUserIdAndLengthOrderByCreatedAtDescIdDesc(material.getId(), userId, length)
                    .orElse(null);
            if (isReusableSummary(ownCached, material)) {
                aiQuotaService.checkAndEnforceDailyQuota(userId);
                User user = userRepository.getReferenceById(userId);
                AiJob cachedJob = saveSucceededJob(
                        user,
                        AiJobType.SUMMARY,
                        input,
                        "SUMMARY",
                        ownCached.getId()
                );
                eventPublisher.publishEvent(new AiJobCompletedEvent(userId, aiMapper.toJobResponse(cachedJob)));
                AiTelemetryLogger.log(
                        log,
                        TraceIdFilter.currentTraceId(),
                        "SUMMARY",
                        ownCached.getModel(),
                        true,
                        AiTelemetryLogger.elapsedMs(startNs),
                        0L,
                        0L,
                        0L,
                        AiTelemetryLogger.elapsedMs(startNs),
                        TokenUsage.EMPTY
                );
                return new AiJobAcceptedResponse(cachedJob.getId(), cachedJob.getStatus());
            }

            if (StringUtils.hasText(material.getContentHash())) {
                List<AiSummary> hashMatches = aiSummaryRepository.findLatestByContentHashAndLength(
                        material.getContentHash().trim(),
                        length,
                        PageRequest.of(0, 5)
                );
                AiSummary donor = hashMatches != null
                        ? hashMatches.stream().filter(s -> isReusableHashSummary(s, material)).findFirst().orElse(null)
                        : null;
                if (donor != null) {
                    aiQuotaService.checkAndEnforceDailyQuota(userId);
                    User user = userRepository.getReferenceById(userId);
                    Instant now = Instant.now();
                    AiJob cachedJob = AiJob.builder()
                            .id(UUID.randomUUID().toString())
                            .user(user)
                            .type(AiJobType.SUMMARY)
                            .status(AiJobStatus.SUCCEEDED)
                            .inputJson(input)
                            .resultType("SUMMARY")
                            .attempts(0)
                            .finishedAt(now)
                            .build();
                    cachedJob = aiJobRepository.save(cachedJob);

                    AiSummary copiedSummary = AiSummary.builder()
                            .material(material)
                            .user(user)
                            .length(length)
                            .content(donor.getContent())
                            .model(donor.getModel())
                            .promptVersion(donor.getPromptVersion())
                            .sourceJob(cachedJob)
                            .build();
                    copiedSummary = aiSummaryRepository.save(copiedSummary);

                    cachedJob.setResultId(copiedSummary.getId());
                    cachedJob = aiJobRepository.save(cachedJob);

                    eventPublisher.publishEvent(new AiJobCompletedEvent(userId, aiMapper.toJobResponse(cachedJob)));
                    AiTelemetryLogger.log(
                            log,
                            TraceIdFilter.currentTraceId(),
                            "SUMMARY",
                            donor.getModel(),
                            true,
                            AiTelemetryLogger.elapsedMs(startNs),
                            0L,
                            0L,
                            0L,
                            AiTelemetryLogger.elapsedMs(startNs),
                            TokenUsage.EMPTY
                    );
                    return new AiJobAcceptedResponse(cachedJob.getId(), cachedJob.getStatus());
                }
            }
        }

        return queueJob(userId, AiJobType.SUMMARY, input);
    }

    private boolean isReusableSummary(AiSummary cached, Material material) {
        if (cached == null || !StringUtils.hasText(cached.getContent())) {
            return false;
        }
        if (material.getUpdatedAt() != null && cached.getCreatedAt() != null
                && cached.getCreatedAt().isBefore(material.getUpdatedAt())) {
            return false;
        }
        return true;
    }

    private boolean isReusableHashSummary(AiSummary donor, Material targetMaterial) {
        if (donor == null || !StringUtils.hasText(donor.getContent())) {
            return false;
        }
        if (donor.getMaterial() != null && Objects.equals(donor.getMaterial().getId(), targetMaterial.getId())) {
            return isReusableSummary(donor, targetMaterial);
        }
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AiSummaryResponse> listMaterialSummaries(Long materialId) {
        Long userId = SecurityUtils.currentUserId();
        Material material = materialRepository.findByIdAndDeletedAtIsNull(materialId)
                .orElseThrow(() -> new AppException(ErrorCode.MATERIAL_NOT_FOUND));
        if (!material.getOwner().getId().equals(userId)) {
            throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
        }
        return aiSummaryRepository.findProjectedByMaterialIdAndUserId(materialId, userId);
    }

    @Override
    @Transactional(readOnly = true)
    public AiSummaryResponse getSummary(Long summaryId) {
        AiSummary summary = requireOwnedSummary(summaryId);
        return aiMapper.toSummaryResponse(summary);
    }

    @Override
    @Transactional
    public void deleteSummary(Long summaryId) {
        AiSummary summary = requireOwnedSummary(summaryId);
        aiSummaryRepository.delete(summary);
    }

    @Override
    @Transactional
    public AiJobAcceptedResponse requestExplanation(CreateExplanationRequest request) {
        long startNs = System.nanoTime();
        Long userId = SecurityUtils.currentUserId();
        Material material = requireExtractedOwnedMaterial(request.materialId(), userId);

        String concept = request.concept().trim();
        String contextSnippet = StringUtils.hasText(request.contextSnippet()) ? request.contextSnippet().trim() : null;
        boolean allowExternal = Boolean.TRUE.equals(request.allowExternalKnowledge());

        Map<String, Object> input = new LinkedHashMap<>();
        input.put("materialId", material.getId());
        input.put("concept", concept);
        input.put("contextSnippet", contextSnippet);
        input.put("allowExternalKnowledge", allowExternal);

        if (!Boolean.TRUE.equals(request.forceRefresh())) {
            CachedExplanation cached = findReusableExplanation(material, concept, contextSnippet, allowExternal);
            if (cached != null) {
                aiQuotaService.checkAndEnforceDailyQuota(userId);
                User user = userRepository.getReferenceById(userId);
                Map<String, Object> output = buildExplanationOutputForMaterial(cached, material, concept);
                Map<String, Object> cachedInput = new LinkedHashMap<>(input);
                cachedInput.put("output", output);

                AiJob cachedJob = saveSucceededJob(
                        user,
                        AiJobType.EXPLAIN,
                        cachedInput,
                        "EXPLANATION",
                        material.getId()
                );
                eventPublisher.publishEvent(new AiJobCompletedEvent(userId, aiMapper.toJobResponse(cachedJob)));
                AiTelemetryLogger.log(
                        log,
                        TraceIdFilter.currentTraceId(),
                        "EXPLAIN",
                        cached.model(),
                        true,
                        AiTelemetryLogger.elapsedMs(startNs),
                        0L,
                        0L,
                        0L,
                        AiTelemetryLogger.elapsedMs(startNs),
                        TokenUsage.EMPTY
                );
                return new AiJobAcceptedResponse(cachedJob.getId(), cachedJob.getStatus());
            }
        }

        return queueJob(userId, AiJobType.EXPLAIN, input);
    }

    private CachedExplanation findReusableExplanation(
            Material material,
            String concept,
            String contextSnippet,
            boolean allowExternal) {
        String contentHash = material.getContentHash();
        if (StringUtils.hasText(contentHash)) {
            CachedExplanation inMemory = ragCacheService.getExplanation(
                    contentHash, concept, contextSnippet, allowExternal
            );
            if (inMemory != null && StringUtils.hasText(inMemory.explanation())) {
                return inMemory;
            }
        }

        List<AiJob> candidates = StringUtils.hasText(contentHash)
                ? aiJobRepository.findSucceededExplanationsByContentHash(
                        contentHash.trim(),
                        PageRequest.of(0, EXPLANATION_CACHE_LOOKUP_LIMIT))
                : aiJobRepository.findSucceededExplanationsByMaterialId(
                        material.getId(),
                        PageRequest.of(0, EXPLANATION_CACHE_LOOKUP_LIMIT));
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }

        String normalizedConcept = AiRagCacheService.normalizeConcept(concept);
        String normalizedSnippet = AiRagCacheService.normalizeContextSnippet(contextSnippet);

        for (AiJob candidate : candidates) {
            if (candidate == null || candidate.getInputJson() == null) {
                continue;
            }
            if (Objects.equals(candidate.getResultId(), material.getId())
                    && material.getUpdatedAt() != null
                    && candidate.getFinishedAt() != null
                    && candidate.getFinishedAt().isBefore(material.getUpdatedAt())) {
                continue;
            }
            Map<String, Object> jobInput = candidate.getInputJson();
            String jobConcept = jobInput.get("concept") instanceof String c ? c : null;
            String jobSnippet = jobInput.get("contextSnippet") instanceof String cs ? cs : null;
            boolean jobAllowExternal = Boolean.TRUE.equals(jobInput.get("allowExternalKnowledge"));

            if (!normalizedConcept.equals(AiRagCacheService.normalizeConcept(jobConcept))
                    || !normalizedSnippet.equals(AiRagCacheService.normalizeContextSnippet(jobSnippet))
                    || allowExternal != jobAllowExternal) {
                continue;
            }

            if (!(jobInput.get("output") instanceof Map<?, ?> rawOutput)) {
                continue;
            }
            CachedExplanation parsed = toCachedExplanation(candidate.getResultId(), rawOutput);
            if (parsed != null) {
                if (StringUtils.hasText(contentHash)) {
                    ragCacheService.putExplanation(contentHash, concept, contextSnippet, allowExternal, parsed);
                }
                return parsed;
            }
        }
        return null;
    }

    private CachedExplanation toCachedExplanation(Long sourceMaterialId, Map<?, ?> rawOutput) {
        String explanation = rawOutput.get("explanation") instanceof String e ? e : null;
        if (!StringUtils.hasText(explanation)) {
            return null;
        }
        boolean grounded = Boolean.TRUE.equals(rawOutput.get("grounded"));
        String aiAddedNote = rawOutput.get("aiAddedNote") instanceof String note ? note : null;
        String model = rawOutput.get("model") instanceof String m ? m : "";
        String promptVersion = rawOutput.get("promptVersion") instanceof String pv ? pv : "";

        List<CachedExplanationSource> sources = new ArrayList<>();
        if (rawOutput.get("sources") instanceof List<?> rawSources) {
            for (Object item : rawSources) {
                if (item instanceof Map<?, ?> srcMap) {
                    Long srcMatId = srcMap.get("materialId") instanceof Number n ? n.longValue() : sourceMaterialId;
                    String fileName = srcMap.get("fileName") instanceof String fn ? fn : "";
                    Integer page = srcMap.get("page") instanceof Number n ? n.intValue() : null;
                    Long chunkId = srcMap.get("chunkId") instanceof Number n ? n.longValue() : null;
                    sources.add(new CachedExplanationSource(srcMatId, fileName, page, chunkId));
                }
            }
        }

        return new CachedExplanation(
                sourceMaterialId,
                explanation,
                grounded,
                List.copyOf(sources),
                aiAddedNote,
                model,
                promptVersion
        );
    }

    private Map<String, Object> buildExplanationOutputForMaterial(
            CachedExplanation cached,
            Material targetMaterial,
            String requestedConcept) {
        List<Map<String, Object>> mappedSources = remapSourcesForMaterial(
                cached.sources(),
                cached.sourceMaterialId(),
                targetMaterial
        );
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("concept", requestedConcept);
        output.put("explanation", cached.explanation());
        output.put("grounded", cached.grounded());
        output.put("sources", mappedSources);
        output.put("aiAddedNote", StringUtils.hasText(cached.aiAddedNote()) ? cached.aiAddedNote() : null);
        output.put("model", cached.model());
        output.put("promptVersion", cached.promptVersion());
        return output;
    }

    private List<Map<String, Object>> remapSourcesForMaterial(
            List<CachedExplanationSource> donorSources,
            Long donorMaterialId,
            Material targetMaterial) {
        if (donorSources == null || donorSources.isEmpty()) {
            return List.of();
        }
        if (Objects.equals(donorMaterialId, targetMaterial.getId())) {
            List<Map<String, Object>> sameMaterialSources = new ArrayList<>(donorSources.size());
            for (CachedExplanationSource src : donorSources) {
                sameMaterialSources.add(toSourceMap(src.materialId(), src.fileName(), src.page(), src.chunkId()));
            }
            return sameMaterialSources;
        }

        Map<Long, Integer> donorChunkIndexById = new HashMap<>();
        if (donorMaterialId != null) {
            List<ChunkCandidate> donorChunks = loadMaterialChunksCached(donorMaterialId);
            for (ChunkCandidate chunk : donorChunks) {
                donorChunkIndexById.put(chunk.chunkId(), chunk.chunkIndex());
            }
        }
        List<ChunkCandidate> targetChunks = loadMaterialChunksCached(targetMaterial.getId());
        Map<Integer, ChunkCandidate> targetByIndex = targetChunks.stream()
                .collect(Collectors.toMap(ChunkCandidate::chunkIndex, Function.identity(), (a, b) -> a));

        List<Map<String, Object>> remapped = new ArrayList<>(donorSources.size());
        for (CachedExplanationSource src : donorSources) {
            ChunkCandidate matched = null;
            if (src.chunkId() != null) {
                Integer idx = donorChunkIndexById.get(src.chunkId());
                if (idx != null) {
                    matched = targetByIndex.get(idx);
                }
            }
            if (matched == null && src.page() != null) {
                matched = targetChunks.stream()
                        .filter(c -> Objects.equals(c.pageFrom(), src.page()))
                        .findFirst()
                        .orElse(null);
            }
            remapped.add(toSourceMap(
                    targetMaterial.getId(),
                    targetMaterial.getFileName(),
                    matched != null ? matched.pageFrom() : src.page(),
                    matched != null ? matched.chunkId() : null
            ));
        }
        return remapped;
    }

    private List<ChunkCandidate> loadMaterialChunksCached(Long materialId) {
        List<ChunkCandidate> cached = ragCacheService.getMaterialChunks(materialId);
        if (cached != null) {
            return cached;
        }
        List<ChunkCandidate> loaded = materialChunkRepository.findChunkCandidatesByMaterialIdIn(List.of(materialId));
        List<ChunkCandidate> result = loaded != null ? loaded : List.of();
        ragCacheService.putMaterialChunks(materialId, result);
        return result;
    }

    private Map<String, Object> toSourceMap(Long materialId, String fileName, Integer page, Long chunkId) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("materialId", materialId);
        map.put("fileName", fileName);
        map.put("page", page);
        map.put("chunkId", chunkId);
        return map;
    }

    private AiJob saveSucceededJob(
            User user,
            AiJobType type,
            Map<String, Object> input,
            String resultType,
            Long resultId) {
        AiJob cachedJob = AiJob.builder()
                .id(UUID.randomUUID().toString())
                .user(user)
                .type(type)
                .status(AiJobStatus.SUCCEEDED)
                .inputJson(input)
                .resultType(resultType)
                .resultId(resultId)
                .attempts(0)
                .finishedAt(Instant.now())
                .build();
        return aiJobRepository.save(cachedJob);
    }

    @Override
    @Transactional
    public AiJobAcceptedResponse requestQuizGeneration(GenerateAiQuizRequest request) {
        Long userId = SecurityUtils.currentUserId();

        Course course = courseRepository.findByIdAndDeletedAtIsNull(request.courseId())
                .orElseThrow(() -> new AppException(ErrorCode.COURSE_NOT_FOUND));
        if (!course.getOwner().getId().equals(userId)) {
            throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
        }

        if (request.topicId() != null) {
            Topic topic = topicRepository.findWithChapterCourseAndOwnerById(request.topicId())
                    .orElseThrow(() -> new AppException(ErrorCode.TOPIC_NOT_FOUND));
            if (!topic.getChapter().getCourse().getId().equals(course.getId())) {
                throw new AppException(ErrorCode.BAD_REQUEST, "Chủ đề không thuộc khóa học đã chọn.");
            }
        }

        List<Long> distinctMaterialIds = request.materialIds().stream().distinct().toList();
        List<Material> materials = materialRepository.findByIdInAndDeletedAtIsNull(distinctMaterialIds);
        if (materials.size() != distinctMaterialIds.size()) {
            throw new AppException(ErrorCode.MATERIAL_NOT_FOUND);
        }

        Map<Long, Material> byId = materials.stream().collect(Collectors.toMap(Material::getId, m -> m));
        for (Long materialId : distinctMaterialIds) {
            Material material = byId.get(materialId);
            if (!material.getOwner().getId().equals(userId)) {
                throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
            }
            if (!material.getCourse().getId().equals(course.getId())) {
                throw new AppException(ErrorCode.BAD_REQUEST, "Tài liệu nguồn không thuộc khóa học đã chọn.");
            }
            if (material.getStatus() != MaterialStatus.EXTRACTED
                    || materialChunkRepository.countByMaterialId(materialId) == 0) {
                throw new AppException(ErrorCode.TEXT_NOT_EXTRACTED);
            }
        }

        Map<String, Object> input = new LinkedHashMap<>();
        input.put("courseId", course.getId());
        input.put("materialIds", distinctMaterialIds);
        input.put("topicId", request.topicId());
        input.put("title", request.title().trim());
        input.put("topic", request.topic() != null ? request.topic().trim() : null);
        input.put("questionCount", request.questionCount() != null ? request.questionCount() : 10);
        input.put("difficulty", (request.difficulty() != null ? request.difficulty() : QuizDifficulty.MEDIUM).name());
        input.put("type", (request.type() != null ? request.type() : QuestionType.SINGLE_CHOICE).name());

        return queueJob(userId, AiJobType.QUIZ, input);
    }

    @Override
    @Transactional
    public AiJobAcceptedResponse requestFlashcardGeneration(GenerateAiFlashcardsRequest request) {
        Long userId = SecurityUtils.currentUserId();

        if (request.deckId() != null) {
            FlashcardDeck deck = flashcardDeckRepository.findWithDetailsById(request.deckId())
                    .orElseThrow(() -> new AppException(ErrorCode.FLASHCARD_DECK_NOT_FOUND));
            if (!deck.getOwner().getId().equals(userId)) {
                throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
            }
        }
        if (request.courseId() != null) {
            Course course = courseRepository.findByIdAndDeletedAtIsNull(request.courseId())
                    .orElseThrow(() -> new AppException(ErrorCode.COURSE_NOT_FOUND));
            if (!course.getOwner().getId().equals(userId)) {
                throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
            }
        }

        List<Long> distinctMaterialIds = request.materialIds().stream().distinct().toList();
        List<Material> materials = materialRepository.findByIdInAndDeletedAtIsNull(distinctMaterialIds);
        if (materials.size() != distinctMaterialIds.size()) {
            throw new AppException(ErrorCode.MATERIAL_NOT_FOUND);
        }
        Map<Long, Material> byId = materials.stream().collect(Collectors.toMap(Material::getId, m -> m));
        for (Long materialId : distinctMaterialIds) {
            Material material = byId.get(materialId);
            if (!material.getOwner().getId().equals(userId)) {
                throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
            }
            if (material.getStatus() != MaterialStatus.EXTRACTED
                    || materialChunkRepository.countByMaterialId(materialId) == 0) {
                throw new AppException(ErrorCode.TEXT_NOT_EXTRACTED);
            }
        }

        Map<String, Object> input = new LinkedHashMap<>();
        input.put("materialIds", distinctMaterialIds);
        input.put("deckId", request.deckId());
        input.put("deckTitle", request.deckTitle() != null ? request.deckTitle().trim() : null);
        input.put("courseId", request.courseId());
        input.put("cardCount", request.cardCount() != null ? request.cardCount() : 10);

        return queueJob(userId, AiJobType.FLASHCARD, input);
    }

    @Override
    @Transactional
    public AiJobAcceptedResponse requestStudyPlan(GenerateStudyPlanRequest request) {
        Long userId = SecurityUtils.currentUserId();
        boolean allGoals = Boolean.TRUE.equals(request.includeAllGoals()) || request.goalId() == null;
        Long validatedGoalId = null;

        if (allGoals) {
            boolean hasActiveGoal = !goalRepository.findByUserIdAndStatus(
                    userId,
                    com.aistudy.assistant.schedule.entity.GoalStatus.ACTIVE,
                    org.springframework.data.domain.PageRequest.of(0, 1)
            ).isEmpty();
            if (!hasActiveGoal) {
                throw new AppException(ErrorCode.VALIDATION_ERROR, "Bạn chưa có mục tiêu đang thực hiện nào.");
            }
        } else {
            Goal goal = goalRepository.findById(request.goalId())
                    .orElseThrow(() -> new AppException(ErrorCode.GOAL_NOT_FOUND));
            if (!goal.getUser().getId().equals(userId)) {
                throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
            }
            validatedGoalId = goal.getId();
        }

        java.time.LocalDate fromDate = request.fromDate() != null
                ? request.fromDate()
                : java.time.LocalDate.now(java.time.ZoneOffset.UTC);
        java.time.LocalDate toDate = request.toDate() != null
                ? request.toDate()
                : fromDate.plusDays(6);

        if (toDate.isBefore(fromDate)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Ngày kết thúc (toDate) không được trước ngày bắt đầu (fromDate).");
        }
        if (java.time.temporal.ChronoUnit.DAYS.between(fromDate, toDate) > 31) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Khoảng thời gian lập lộ trình tối đa là 31 ngày.");
        }

        Map<String, Object> input = new LinkedHashMap<>();
        if (allGoals) {
            input.put("includeAllGoals", true);
        } else {
            input.put("goalId", validatedGoalId);
        }
        input.put("fromDate", fromDate.toString());
        input.put("toDate", toDate.toString());

        return queueJob(userId, AiJobType.PLAN, input);
    }

    private AiJobAcceptedResponse queueJob(Long userId, AiJobType type, Map<String, Object> input) {
        aiQuotaService.checkAndEnforceDailyQuota(userId);
        User user = userRepository.getReferenceById(userId);
        AiJob job = AiJob.builder()
                .id(UUID.randomUUID().toString())
                .user(user)
                .type(type)
                .status(AiJobStatus.PENDING)
                .inputJson(input)
                .attempts(0)
                .build();
        job = aiJobRepository.save(job);
        eventPublisher.publishEvent(new AiJobCreatedEvent(job.getId()));
        return new AiJobAcceptedResponse(job.getId(), job.getStatus());
    }

    private AiJob requireOwnedJob(String jobId) {
        Long userId = SecurityUtils.currentUserId();
        AiJob job = aiJobRepository.findWithUserById(jobId)
                .orElseThrow(() -> new AppException(ErrorCode.AI_JOB_NOT_FOUND));
        if (!job.getUser().getId().equals(userId)) {
            throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
        }
        return job;
    }

    private AiSummary requireOwnedSummary(Long summaryId) {
        Long userId = SecurityUtils.currentUserId();
        AiSummary summary = aiSummaryRepository.findWithDetailsById(summaryId)
                .orElseThrow(() -> new AppException(ErrorCode.AI_SUMMARY_NOT_FOUND));
        if (!summary.getUser().getId().equals(userId)) {
            throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
        }
        return summary;
    }

    private Material requireExtractedOwnedMaterial(Long materialId, Long userId) {
        Material material = materialRepository.findByIdAndDeletedAtIsNull(materialId)
                .orElseThrow(() -> new AppException(ErrorCode.MATERIAL_NOT_FOUND));
        if (!material.getOwner().getId().equals(userId)) {
            throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
        }
        if (material.getStatus() != MaterialStatus.EXTRACTED
                || materialChunkRepository.countByMaterialId(materialId) == 0) {
            throw new AppException(ErrorCode.TEXT_NOT_EXTRACTED);
        }
        return material;
    }
}
