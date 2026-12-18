package com.aistudy.assistant.ai.worker;

import com.aistudy.assistant.ai.dto.FlashcardPreviewDto;
import com.aistudy.assistant.ai.dto.QuizOptionPreviewDto;
import com.aistudy.assistant.ai.dto.QuizQuestionPreviewDto;
import com.aistudy.assistant.ai.dto.StudyPlanItemPreviewDto;
import com.aistudy.assistant.ai.entity.AiJob;
import com.aistudy.assistant.ai.entity.AiJobStatus;
import com.aistudy.assistant.ai.entity.AiJobType;
import com.aistudy.assistant.ai.entity.SummaryLength;
import com.aistudy.assistant.ai.integration.GeminiClientService;
import com.aistudy.assistant.ai.integration.GeminiClientService.GeminiGenerationResult;
import com.aistudy.assistant.ai.integration.GeminiClientService.GeminiTask;
import com.aistudy.assistant.ai.integration.GeminiClientService.TokenUsage;
import com.aistudy.assistant.ai.integration.IncrementalJsonArrayExtractor;
import com.aistudy.assistant.ai.repository.AiJobRepository;
import com.aistudy.assistant.ai.service.AiFlashcardValidator;
import com.aistudy.assistant.ai.service.AiFlashcardValidator.GeneratedFlashcard;
import com.aistudy.assistant.ai.service.AiQuizValidator;
import com.aistudy.assistant.ai.service.AiQuizValidator.GeneratedQuestion;
import com.aistudy.assistant.ai.service.AiStudyPlanValidator;
import com.aistudy.assistant.ai.service.AiStudyPlanValidator.GeneratedStudyPlan;
import com.aistudy.assistant.ai.service.AiTelemetryLogger;
import com.aistudy.assistant.ai.service.ChunkGroundingService.ChunkCandidate;
import com.aistudy.assistant.ai.service.ChunkRetrieverService;
import com.aistudy.assistant.ai.service.ChunkRetrieverService.RetrievalResult;
import com.aistudy.assistant.ai.worker.AiJobTxService.BusyEventSummary;
import com.aistudy.assistant.ai.worker.AiJobTxService.ChunkLoadResult;
import com.aistudy.assistant.ai.worker.AiJobTxService.ClaimedJobSnapshot;
import com.aistudy.assistant.ai.worker.AiJobTxService.StudyPlanContext;
import com.aistudy.assistant.ai.worker.AiJobTxService.WeakTopicSummary;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.common.filter.TraceIdFilter;
import com.aistudy.assistant.learning.dto.StudentDashboardResponse.DueAssignmentSummary;
import com.aistudy.assistant.learning.entity.QuestionType;
import com.aistudy.assistant.learning.entity.QuizDifficulty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Asynchronous background worker executing {@code ai_jobs}.
 * Never holds database transactions open while waiting on external Gemini requests.
 */
@Slf4j
@Component
public class AiJobWorker {

    public static final String PROMPT_VERSION_SUMMARY = "summary-v2.0";
    public static final String PROMPT_VERSION_EXPLAIN = "explain-v2.0";
    public static final String PROMPT_VERSION_QUIZ = "quiz-v2.0";
    public static final String PROMPT_VERSION_PLAN = "plan-v2.0";
    public static final int DEFAULT_SUMMARY_MAP_REDUCE_THRESHOLD_CHARS = 80000;
    public static final int PARALLEL_GENERATION_THRESHOLD = 12;

    private static final String NOT_ENOUGH_INFO_MESSAGE = "Tài liệu hiện tại chưa có thông tin để kết luận";
    private static final String EXTERNAL_NOTE_PREFIX = "Phần giải thích thêm của AI:";
    private static final Pattern EXTERNAL_NOTE_MARKER_PATTERN =
            Pattern.compile("(?i)Phần\\s+giải\\s+thích\\s+thêm\\s+của\\s+AI\\s*:");
    private static final String STAGE_RETRY_STRUCTURE_MESSAGE = "Đang rà soát và hoàn thiện lại cấu trúc...";
    private static final long DEFAULT_STREAM_DELTA_FLUSH_INTERVAL_MS = 70L;
    private static final int DEFAULT_STREAM_DELTA_FLUSH_CHARS = 40;
    private static final long DEFAULT_CANCELLATION_CHECK_INTERVAL_MS = 350L;
    private static final int MAX_CONTEXT_CHARS = 14000;
    private static final int SUMMARY_BATCH_MAX_CHARS = 16000;
    private static final int MAX_SUMMARY_BATCHES = 16;
    private static final int MAX_QUIZ_VALIDATION_RETRIES = 2;
    private static final int MAX_EXISTING_ITEMS_IN_TOPUP_PROMPT = 30;

    private final AiJobRepository aiJobRepository;
    private final AiJobTxService aiJobTxService;
    private final GeminiClientService geminiClientService;
    private final ChunkRetrieverService chunkRetrieverService;
    private final AiQuizValidator aiQuizValidator;
    private final AiFlashcardValidator aiFlashcardValidator;
    private final AiStudyPlanValidator aiStudyPlanValidator;
    private final ObjectMapper objectMapper;
    private final SimpMessagingTemplate messagingTemplate;
    private final AiJobStreamPublisher streamPublisher;
    private final Executor summaryChunkExecutor;
    private final int summaryMapReduceThresholdChars;
    private final long cancellationCheckIntervalMs;

    @Autowired
    public AiJobWorker(
            AiJobRepository aiJobRepository,
            AiJobTxService aiJobTxService,
            GeminiClientService geminiClientService,
            ChunkRetrieverService chunkRetrieverService,
            AiQuizValidator aiQuizValidator,
            AiFlashcardValidator aiFlashcardValidator,
            AiStudyPlanValidator aiStudyPlanValidator,
            ObjectMapper objectMapper,
            SimpMessagingTemplate messagingTemplate,
            AiJobStreamPublisher streamPublisher,
            @Qualifier("summaryChunkExecutor") Executor summaryChunkExecutor,
            @Value("${app.ai.summary-map-reduce-threshold-chars:80000}") int summaryMapReduceThresholdChars) {
        this(
                aiJobRepository,
                aiJobTxService,
                geminiClientService,
                chunkRetrieverService,
                aiQuizValidator,
                aiFlashcardValidator,
                aiStudyPlanValidator,
                objectMapper,
                messagingTemplate,
                streamPublisher,
                summaryChunkExecutor,
                summaryMapReduceThresholdChars,
                DEFAULT_CANCELLATION_CHECK_INTERVAL_MS
        );
    }

    AiJobWorker(
            AiJobRepository aiJobRepository,
            AiJobTxService aiJobTxService,
            GeminiClientService geminiClientService,
            ChunkRetrieverService chunkRetrieverService,
            AiQuizValidator aiQuizValidator,
            AiFlashcardValidator aiFlashcardValidator,
            AiStudyPlanValidator aiStudyPlanValidator,
            ObjectMapper objectMapper,
            SimpMessagingTemplate messagingTemplate,
            Executor summaryChunkExecutor,
            int summaryMapReduceThresholdChars) {
        this(
                aiJobRepository,
                aiJobTxService,
                geminiClientService,
                chunkRetrieverService,
                aiQuizValidator,
                aiFlashcardValidator,
                aiStudyPlanValidator,
                objectMapper,
                messagingTemplate,
                new AiJobStreamPublisher(messagingTemplate),
                summaryChunkExecutor,
                summaryMapReduceThresholdChars,
                0L
        );
    }

    AiJobWorker(
            AiJobRepository aiJobRepository,
            AiJobTxService aiJobTxService,
            GeminiClientService geminiClientService,
            ChunkRetrieverService chunkRetrieverService,
            AiQuizValidator aiQuizValidator,
            AiFlashcardValidator aiFlashcardValidator,
            AiStudyPlanValidator aiStudyPlanValidator,
            ObjectMapper objectMapper,
            SimpMessagingTemplate messagingTemplate,
            AiJobStreamPublisher streamPublisher,
            Executor summaryChunkExecutor,
            int summaryMapReduceThresholdChars,
            long cancellationCheckIntervalMs) {
        this.aiJobRepository = aiJobRepository;
        this.aiJobTxService = aiJobTxService;
        this.geminiClientService = geminiClientService;
        this.chunkRetrieverService = chunkRetrieverService;
        this.aiQuizValidator = aiQuizValidator;
        this.aiFlashcardValidator = aiFlashcardValidator;
        this.aiStudyPlanValidator = aiStudyPlanValidator;
        this.objectMapper = objectMapper;
        this.messagingTemplate = messagingTemplate;
        this.streamPublisher = streamPublisher != null ? streamPublisher : new AiJobStreamPublisher(messagingTemplate);
        this.summaryChunkExecutor = summaryChunkExecutor != null ? summaryChunkExecutor : ForkJoinPool.commonPool();
        this.summaryMapReduceThresholdChars = Math.max(summaryMapReduceThresholdChars, 2000);
        this.cancellationCheckIntervalMs = Math.max(0L, cancellationCheckIntervalMs);
    }

    AiJobWorker(
            AiJobRepository aiJobRepository,
            AiJobTxService aiJobTxService,
            GeminiClientService geminiClientService,
            ChunkRetrieverService chunkRetrieverService,
            AiQuizValidator aiQuizValidator,
            AiFlashcardValidator aiFlashcardValidator,
            AiStudyPlanValidator aiStudyPlanValidator,
            ObjectMapper objectMapper,
            SimpMessagingTemplate messagingTemplate) {
        this(
                aiJobRepository,
                aiJobTxService,
                geminiClientService,
                chunkRetrieverService,
                aiQuizValidator,
                aiFlashcardValidator,
                aiStudyPlanValidator,
                objectMapper,
                messagingTemplate,
                ForkJoinPool.commonPool(),
                DEFAULT_SUMMARY_MAP_REDUCE_THRESHOLD_CHARS
        );
    }

    AiJobWorker(
            AiJobRepository aiJobRepository,
            AiJobTxService aiJobTxService,
            GeminiClientService geminiClientService,
            ChunkRetrieverService chunkRetrieverService,
            AiQuizValidator aiQuizValidator,
            AiFlashcardValidator aiFlashcardValidator,
            AiStudyPlanValidator aiStudyPlanValidator,
            ObjectMapper objectMapper,
            SimpMessagingTemplate messagingTemplate,
            int summaryMapReduceThresholdChars) {
        this(
                aiJobRepository,
                aiJobTxService,
                geminiClientService,
                chunkRetrieverService,
                aiQuizValidator,
                aiFlashcardValidator,
                aiStudyPlanValidator,
                objectMapper,
                messagingTemplate,
                ForkJoinPool.commonPool(),
                summaryMapReduceThresholdChars
        );
    }

    @Async("aiJobExecutor")
    public void processJobAsync(String jobId) {
        processJob(jobId);
    }

    @Scheduled(fixedDelayString = "${app.ai.worker-poll-ms:3000}")
    public void pollPendingJobs() {
        List<AiJob> pendingJobs = aiJobRepository.findTop20ByStatusOrderByCreatedAtAsc(AiJobStatus.PENDING);
        for (AiJob pending : pendingJobs) {
            processJobAsync(pending.getId());
        }
    }

    public void processJob(String jobId) {
        Optional<ClaimedJobSnapshot> claimedOpt = aiJobTxService.claimPendingJob(jobId);
        if (claimedOpt.isEmpty()) {
            return;
        }
        ClaimedJobSnapshot job = claimedOpt.get();
        JobTelemetry telemetry = new JobTelemetry();
        String existingTraceId = MDC.get(TraceIdFilter.TRACE_ID_MDC_KEY);
        boolean addedTraceId = !StringUtils.hasText(existingTraceId);
        String traceId = addedTraceId ? TraceIdFilter.generateTraceId() : existingTraceId;
        if (addedTraceId) {
            MDC.put(TraceIdFilter.TRACE_ID_MDC_KEY, traceId);
        }

        try {
            if (aiJobTxService.isJobCancelled(job.jobId())) {
                return;
            }
            switch (job.type()) {
                case SUMMARY -> handleSummaryJob(job, telemetry);
                case EXPLAIN -> handleExplainJob(job, telemetry);
                case QUIZ -> handleQuizJob(job, telemetry);
                case FLASHCARD -> handleFlashcardJob(job, telemetry);
                case PLAN -> handlePlanJob(job, telemetry);
                default -> {
                    long dbWriteStartNs = System.nanoTime();
                    aiJobTxService.failJob(
                            job.jobId(),
                            ErrorCode.UNPROCESSABLE_ENTITY.name(),
                            "Loại tác vụ AI '" + job.type() + "' chưa được hỗ trợ ở giai đoạn hiện tại."
                    );
                    telemetry.dbWriteMs += AiTelemetryLogger.elapsedMs(dbWriteStartNs);
                }
            }
        } catch (CancellationException ex) {
            log.info("AI job {} stopped early due to cancellation", job.jobId());
        } catch (AppException ex) {
            log.warn("AI job {} failed with code {}: {}", job.jobId(), ex.getErrorCode().name(), ex.getMessage());
            long dbWriteStartNs = System.nanoTime();
            aiJobTxService.failJob(job.jobId(), ex.getErrorCode().name(), ex.getMessage());
            telemetry.dbWriteMs += AiTelemetryLogger.elapsedMs(dbWriteStartNs);
        } catch (Exception ex) {
            log.error("AI job {} failed unexpectedly: {}", job.jobId(), ex.getMessage(), ex);
            long dbWriteStartNs = System.nanoTime();
            aiJobTxService.failJob(
                    job.jobId(),
                    ErrorCode.INTERNAL_ERROR.name(),
                    "Xử lý tác vụ AI thất bại: " + ex.getMessage()
            );
            telemetry.dbWriteMs += AiTelemetryLogger.elapsedMs(dbWriteStartNs);
        } finally {
            pushJobCompletionUpdate(job);
            AiTelemetryLogger.log(
                    log,
                    traceId,
                    job.type().name(),
                    telemetry.model,
                    telemetry.cacheHit,
                    telemetry.dbReadMs,
                    telemetry.embeddingMs,
                    telemetry.geminiTotalMs,
                    telemetry.dbWriteMs,
                    AiTelemetryLogger.elapsedMs(telemetry.startNs),
                    telemetry.snapshotUsage()
            );
            if (addedTraceId) {
                MDC.remove(TraceIdFilter.TRACE_ID_MDC_KEY);
            }
        }
    }

    private void pushJobCompletionUpdate(ClaimedJobSnapshot job) {
        try {
            aiJobTxService.findJobResponse(job.jobId()).ifPresent(dto -> {
                if (dto.status() != null && dto.status().isTerminal()) {
                    messagingTemplate.convertAndSendToUser(
                            String.valueOf(job.userId()),
                            "/queue/ai-jobs",
                            dto
                    );
                }
            });
        } catch (Exception ex) {
            log.warn("Failed to push WebSocket update for AI job {}: {}", job.jobId(), ex.getMessage());
        }
    }

    private ChunkLoadResult loadChunksWithFallback(List<Long> materialIds) {
        ChunkLoadResult result = aiJobTxService.loadChunksWithStats(materialIds);
        if (result != null) {
            return result;
        }
        List<ChunkCandidate> fallback = aiJobTxService.loadChunks(materialIds);
        return new ChunkLoadResult(fallback != null ? fallback : List.of(), 0L, false);
    }

    private void handleSummaryJob(ClaimedJobSnapshot job, JobTelemetry telemetry) {
        Long materialId = asLong(job.inputJson().get("materialId"));
        if (materialId == null) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Thiếu materialId trong tác vụ tóm tắt.");
        }
        SummaryLength length = parseEnum(job.inputJson().get("length"), SummaryLength.class, SummaryLength.MEDIUM);

        streamPublisher.publishStage(
                job.userId(), job.jobId(), AiJobType.SUMMARY,
                "Đang đọc nội dung tài liệu...", null, null, 1
        );

        ChunkLoadResult chunkLoad = loadChunksWithFallback(List.of(materialId));
        telemetry.dbReadMs += chunkLoad.dbReadMs();
        telemetry.cacheHit |= chunkLoad.cacheHit();
        List<ChunkCandidate> chunks = chunkLoad.chunks();
        if (chunks.isEmpty()) {
            throw new AppException(ErrorCode.TEXT_NOT_EXTRACTED);
        }
        if (aiJobTxService.isJobCancelled(job.jobId())) {
            throw new CancellationException("Job cancelled before summary generation");
        }

        String lengthInstruction = switch (length) {
            case SHORT -> "Tóm tắt súc tích 150-250 từ bằng gạch đầu dòng nêu các ý cốt lõi.";
            case DETAILED -> "Tóm tắt chi tiết theo đề mục Markdown rõ ràng, giữ định nghĩa và công thức quan trọng.";
            case MEDIUM -> "Tóm tắt 300-500 từ theo cấu trúc Markdown: Khái niệm cốt lõi, Nội dung chính, Điểm cần lưu ý.";
        };

        String systemPrompt = "Trợ lý học tập AI. Tóm tắt tài liệu bằng tiếng Việt phổ thông chính xác, "
                + "chỉ dựa trên tài liệu được cung cấp, định dạng Markdown, không viết lời mở đầu hay kết luận thừa.";

        String fastModel = resolveFastModel();
        String finalModel = length == SummaryLength.SHORT ? fastModel : resolveReasoningModel();
        GeminiTask finalTask = switch (length) {
            case SHORT -> GeminiTask.SUMMARY_SHORT;
            case DETAILED -> GeminiTask.SUMMARY_DETAILED;
            case MEDIUM -> GeminiTask.SUMMARY_MEDIUM;
        };
        telemetry.model = finalModel;

        BooleanSupplier cancelledCheck = createCancellationCheck(job.jobId());
        int totalChars = chunks.stream().mapToInt(c -> c.content() != null ? c.content().length() : 0).sum();
        String summaryContent;

        if (totalChars <= summaryMapReduceThresholdChars || chunks.size() <= 1) {
            streamPublisher.publishStage(
                    job.userId(), job.jobId(), AiJobType.SUMMARY,
                    "AI đang viết tóm tắt...", null, null, 1
            );
            String contextText = buildSummarySinglePassContext(chunks);
            String userPrompt = "Nội dung tài liệu:\n" + contextText + "\nYêu cầu: " + lengthInstruction;
            long geminiStartNs = System.nanoTime();
            try {
                summaryContent = callGeminiStreamText(
                        job, finalTask, finalModel, systemPrompt, userPrompt, telemetry, cancelledCheck, 1
                );
            } finally {
                telemetry.geminiTotalMs += AiTelemetryLogger.elapsedMs(geminiStartNs);
            }
        } else {
            summaryContent = summarizeLongMaterialInParallel(
                    job,
                    chunks,
                    lengthInstruction,
                    systemPrompt,
                    fastModel,
                    finalTask,
                    finalModel,
                    telemetry,
                    cancelledCheck
            );
        }

        if (cancelledCheck.getAsBoolean() || aiJobTxService.isJobCancelled(job.jobId())) {
            throw new CancellationException("Job cancelled before summary persistence");
        }
        if (!StringUtils.hasText(summaryContent)) {
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "AI trả về bản tóm tắt rỗng.");
        }

        long dbWriteStartNs = System.nanoTime();
        aiJobTxService.completeSummaryJob(
                job.jobId(),
                materialId,
                length,
                summaryContent.trim(),
                finalModel,
                PROMPT_VERSION_SUMMARY
        );
        telemetry.dbWriteMs += AiTelemetryLogger.elapsedMs(dbWriteStartNs);
    }

    private String summarizeLongMaterialInParallel(
            ClaimedJobSnapshot job,
            List<ChunkCandidate> chunks,
            String lengthInstruction,
            String systemPrompt,
            String mapModel,
            GeminiTask reduceTask,
            String reduceModel,
            JobTelemetry telemetry,
            BooleanSupplier cancelledCheck) {
        String jobId = job.jobId();
        List<String> batches = partitionSummaryBatches(chunks);
        if (batches.size() <= 1) {
            streamPublisher.publishStage(
                    job.userId(), jobId, AiJobType.SUMMARY,
                    "AI đang viết tóm tắt...", null, null, 1
            );
            String singleText = batches.isEmpty() ? buildSummarySinglePassContext(chunks) : batches.get(0);
            long geminiStartNs = System.nanoTime();
            try {
                return callGeminiStreamText(
                        job,
                        reduceTask,
                        reduceModel,
                        systemPrompt,
                        "Nội dung tài liệu:\n" + singleText + "\nYêu cầu: " + lengthInstruction,
                        telemetry,
                        cancelledCheck,
                        1
                );
            } finally {
                telemetry.geminiTotalMs += AiTelemetryLogger.elapsedMs(geminiStartNs);
            }
        }

        int totalBatches = batches.size();
        streamPublisher.publishStage(
                job.userId(), jobId, AiJobType.SUMMARY,
                String.format("Đang phân tích phần 1/%d...", totalBatches),
                0, totalBatches, 1
        );

        String mapSystemPrompt = "Trợ lý học tập AI. Tóm tắt ngắn gọn ý chính, định nghĩa và công thức quan trọng "
                + "trong đoạn tài liệu bằng gạch đầu dòng Markdown tiếng Việt. Không thêm thông tin ngoài văn bản.";

        AtomicInteger completedBatches = new AtomicInteger(0);
        long mapStartNs = System.nanoTime();
        List<CompletableFuture<String>> futures = new ArrayList<>(totalBatches);
        for (int i = 0; i < totalBatches; i++) {
            final int batchNumber = i + 1;
            final String batchContent = batches.get(i);
            futures.add(CompletableFuture.supplyAsync(() -> {
                if (cancelledCheck.getAsBoolean() || aiJobTxService.isJobCancelled(jobId)) {
                    throw new CancellationException("Job cancelled before chunk summary");
                }
                String mapPrompt = String.format(
                        "%s\n\nYêu cầu: Tóm tắt phần %d/%d (100-180 từ, giữ thuật ngữ chính).",
                        batchContent,
                        batchNumber,
                        totalBatches
                );
                String partResult = callGeminiText(GeminiTask.SUMMARY_MAP, mapModel, mapSystemPrompt, mapPrompt, telemetry);
                int done = completedBatches.incrementAndGet();
                int nextPart = Math.min(done + 1, totalBatches);
                streamPublisher.publishStage(
                        job.userId(), jobId, AiJobType.SUMMARY,
                        String.format("Đang phân tích phần %d/%d...", nextPart, totalBatches),
                        done, totalBatches, 1
                );
                return partResult;
            }, summaryChunkExecutor));
        }

        List<String> partialSummaries = new ArrayList<>(totalBatches);
        try {
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
            for (CompletableFuture<String> future : futures) {
                String part = future.join();
                if (StringUtils.hasText(part)) {
                    partialSummaries.add(part.trim());
                }
            }
        } catch (CompletionException ex) {
            futures.forEach(f -> f.cancel(true));
            Throwable cause = ex.getCause();
            if (cause instanceof CancellationException ce) {
                throw ce;
            }
            if (cause instanceof AppException ae) {
                throw ae;
            }
            throw new AppException(ErrorCode.AI_PROVIDER_ERROR, "Không thể tóm tắt song song các đoạn tài liệu.");
        } finally {
            telemetry.geminiTotalMs += AiTelemetryLogger.elapsedMs(mapStartNs);
        }

        if (cancelledCheck.getAsBoolean() || aiJobTxService.isJobCancelled(jobId)) {
            throw new CancellationException("Job cancelled before final summary merge");
        }
        if (partialSummaries.isEmpty()) {
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "AI trả về bản tóm tắt từng đoạn rỗng.");
        }

        StringBuilder mergedInput = new StringBuilder();
        for (int i = 0; i < partialSummaries.size(); i++) {
            mergedInput.append("### Tóm tắt đoạn ").append(i + 1).append("\n")
                    .append(partialSummaries.get(i)).append("\n\n");
        }

        streamPublisher.publishStage(
                job.userId(), jobId, AiJobType.SUMMARY,
                "AI đang viết tóm tắt...", totalBatches, totalBatches, 1
        );

        String reducePrompt = mergedInput
                + "\nYêu cầu: Tổng hợp, loại bỏ trùng lặp và biên tập mạch lạc theo hướng dẫn: "
                + lengthInstruction;
        long reduceStartNs = System.nanoTime();
        try {
            return callGeminiStreamText(
                    job, reduceTask, reduceModel, systemPrompt, reducePrompt, telemetry, cancelledCheck, 1
            );
        } finally {
            telemetry.geminiTotalMs += AiTelemetryLogger.elapsedMs(reduceStartNs);
        }
    }

    private List<String> partitionSummaryBatches(List<ChunkCandidate> chunks) {
        List<String> batches = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        for (ChunkCandidate chunk : chunks) {
            String pageLabel = chunk.pageFrom() != null ? " (Trang " + chunk.pageFrom() + ")" : "";
            String block = "[Phần " + (chunk.chunkIndex() + 1) + pageLabel + "]\n" + chunk.content() + "\n\n";
            if (block.length() > SUMMARY_BATCH_MAX_CHARS) {
                if (!current.isEmpty()) {
                    batches.add(current.toString());
                    current.setLength(0);
                    if (batches.size() >= MAX_SUMMARY_BATCHES) {
                        break;
                    }
                }
                for (int offset = 0; offset < block.length() && batches.size() < MAX_SUMMARY_BATCHES; offset += SUMMARY_BATCH_MAX_CHARS) {
                    int end = Math.min(offset + SUMMARY_BATCH_MAX_CHARS, block.length());
                    batches.add(block.substring(offset, end));
                }
                if (batches.size() >= MAX_SUMMARY_BATCHES) {
                    break;
                }
                continue;
            }
            if (!current.isEmpty() && current.length() + block.length() > SUMMARY_BATCH_MAX_CHARS) {
                batches.add(current.toString());
                current.setLength(0);
                if (batches.size() >= MAX_SUMMARY_BATCHES) {
                    break;
                }
            }
            current.append(block);
        }
        if (!current.isEmpty() && batches.size() < MAX_SUMMARY_BATCHES) {
            batches.add(current.toString());
        }
        return batches;
    }

    private void handleExplainJob(ClaimedJobSnapshot job, JobTelemetry telemetry) {
        Long materialId = asLong(job.inputJson().get("materialId"));
        String concept = asString(job.inputJson().get("concept"));
        String contextSnippet = asString(job.inputJson().get("contextSnippet"));
        boolean allowExternal = asBoolean(job.inputJson().get("allowExternalKnowledge"));

        if (materialId == null || !StringUtils.hasText(concept)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Thiếu thông tin khái niệm hoặc tài liệu.");
        }

        streamPublisher.publishStage(
                job.userId(), job.jobId(), AiJobType.EXPLAIN,
                "Đang đọc nội dung tài liệu...", null, null, 1
        );

        ChunkLoadResult chunkLoad = loadChunksWithFallback(List.of(materialId));
        telemetry.dbReadMs += chunkLoad.dbReadMs();
        telemetry.cacheHit |= chunkLoad.cacheHit();
        List<ChunkCandidate> allChunks = chunkLoad.chunks();
        if (allChunks.isEmpty()) {
            throw new AppException(ErrorCode.TEXT_NOT_EXTRACTED);
        }
        if (aiJobTxService.isJobCancelled(job.jobId())) {
            throw new CancellationException("Job cancelled before explanation retrieval");
        }

        String query = StringUtils.hasText(contextSnippet) ? concept + " " + contextSnippet : concept;
        RetrievalResult retrieval = chunkRetrieverService.retrieveRelevantChunksWithStats(query, allChunks, 5);
        telemetry.dbReadMs += retrieval.dbReadMs();
        telemetry.embeddingMs += retrieval.embeddingMs();
        telemetry.cacheHit |= retrieval.anyCacheHit();
        List<ChunkCandidate> matched = retrieval.chunks();

        String explainModel = resolveFastModel();
        telemetry.model = explainModel;

        if (matched.isEmpty() && !allowExternal) {
            streamPublisher.publishStage(
                    job.userId(), job.jobId(), AiJobType.EXPLAIN,
                    "AI đang viết giải thích...", null, null, 1
            );
            streamPublisher.publishTextDelta(job.userId(), job.jobId(), AiJobType.EXPLAIN, NOT_ENOUGH_INFO_MESSAGE, 1);

            Map<String, Object> output = new LinkedHashMap<>();
            output.put("concept", concept);
            output.put("explanation", NOT_ENOUGH_INFO_MESSAGE);
            output.put("grounded", false);
            output.put("sources", List.of());
            output.put("aiAddedNote", "Bạn có thể bật tùy chọn tham khảo kiến thức ngoài để AI giải thích mở rộng.");
            output.put("model", explainModel);
            output.put("promptVersion", PROMPT_VERSION_EXPLAIN);
            if (aiJobTxService.isJobCancelled(job.jobId())) {
                throw new CancellationException("Job cancelled before saving ungrounded explanation");
            }
            long dbWriteStartNs = System.nanoTime();
            aiJobTxService.completeExplainJob(job.jobId(), materialId, output);
            telemetry.dbWriteMs += AiTelemetryLogger.elapsedMs(dbWriteStartNs);
            return;
        }

        List<ChunkCandidate> promptChunks = matched.isEmpty()
                ? allChunks.stream().limit(3).toList()
                : matched;

        streamPublisher.publishStage(
                job.userId(), job.jobId(), AiJobType.EXPLAIN,
                "AI đang viết giải thích...", null, null, 1
        );

        String systemPrompt = buildExplainStreamSystemPrompt(allowExternal, !matched.isEmpty());
        String userPrompt = String.format(
                "Tài liệu tham chiếu:\n%sKhái niệm: %s\nNgữ cảnh chọn: %s",
                formatGroundedChunks(promptChunks),
                concept,
                StringUtils.hasText(contextSnippet) ? contextSnippet : "(Không có)"
        );

        BooleanSupplier cancelledCheck = createCancellationCheck(job.jobId());
        long geminiStartNs = System.nanoTime();
        String rawText;
        try {
            rawText = callGeminiStreamText(
                    job, GeminiTask.EXPLAIN, explainModel, systemPrompt, userPrompt, telemetry, cancelledCheck, 1
            );
        } finally {
            telemetry.geminiTotalMs += AiTelemetryLogger.elapsedMs(geminiStartNs);
        }

        if (cancelledCheck.getAsBoolean() || aiJobTxService.isJobCancelled(job.jobId())) {
            throw new CancellationException("Job cancelled before explanation persistence");
        }
        Map<String, Object> parsedOutput = parseStreamedExplainOutput(
                rawText, concept, matched, promptChunks, allowExternal, explainModel
        );
        long dbWriteStartNs = System.nanoTime();
        aiJobTxService.completeExplainJob(job.jobId(), materialId, parsedOutput);
        telemetry.dbWriteMs += AiTelemetryLogger.elapsedMs(dbWriteStartNs);
    }

    private void handleQuizJob(ClaimedJobSnapshot job, JobTelemetry telemetry) {
        Long courseId = asLong(job.inputJson().get("courseId"));
        List<Long> materialIds = asLongList(job.inputJson().get("materialIds"));
        Long topicId = asLong(job.inputJson().get("topicId"));
        String title = asString(job.inputJson().get("title"));
        String topic = asString(job.inputJson().get("topic"));
        int questionCount = Math.min(Math.max(asInteger(job.inputJson().get("questionCount"), 10), 1), 50);
        QuizDifficulty difficulty = parseEnum(job.inputJson().get("difficulty"), QuizDifficulty.class, QuizDifficulty.MEDIUM);
        QuestionType questionType = parseEnum(job.inputJson().get("type"), QuestionType.class, QuestionType.SINGLE_CHOICE);

        streamPublisher.publishStage(
                job.userId(), job.jobId(), AiJobType.QUIZ,
                "Đang chuẩn bị ngữ cảnh từ tài liệu...", 0, questionCount, 1
        );

        ChunkLoadResult chunkLoad = loadChunksWithFallback(materialIds);
        telemetry.dbReadMs += chunkLoad.dbReadMs();
        telemetry.cacheHit |= chunkLoad.cacheHit();
        List<ChunkCandidate> allChunks = chunkLoad.chunks();
        if (allChunks.isEmpty()) {
            throw new AppException(ErrorCode.TEXT_NOT_EXTRACTED);
        }

        List<ChunkCandidate> selectedChunks;
        if (StringUtils.hasText(topic)) {
            int topicTopK = questionCount >= PARALLEL_GENERATION_THRESHOLD ? 16 : 10;
            RetrievalResult retrieval = chunkRetrieverService.retrieveRelevantChunksWithStats(topic, allChunks, topicTopK);
            telemetry.dbReadMs += retrieval.dbReadMs();
            telemetry.embeddingMs += retrieval.embeddingMs();
            telemetry.cacheHit |= retrieval.anyCacheHit();
            selectedChunks = retrieval.chunks();
        } else {
            selectedChunks = List.of();
        }
        if (selectedChunks.isEmpty()) {
            selectedChunks = allChunks;
        }

        if (aiJobTxService.isJobCancelled(job.jobId())) {
            throw new CancellationException("Job cancelled before quiz generation");
        }

        String reasoningModel = resolveReasoningModel();
        telemetry.model = reasoningModel;
        Map<String, Object> schema = aiQuizValidator.buildQuizJsonSchema();
        String systemPrompt = buildQuizSystemPrompt(questionType);
        Set<Long> allAllowedChunkIds = selectedChunks.stream()
                .map(ChunkCandidate::chunkId)
                .collect(Collectors.toSet());

        streamPublisher.publishStage(
                job.userId(), job.jobId(), AiJobType.QUIZ,
                "AI đang soạn câu hỏi trắc nghiệm...", 0, questionCount, 1
        );

        AtomicInteger completedCounter = new AtomicInteger(0);
        BooleanSupplier cancelledCheck = createCancellationCheck(job.jobId());

        List<GeneratedQuestion> validatedQuestions;
        if (questionCount >= PARALLEL_GENERATION_THRESHOLD) {
            validatedQuestions = generateQuizInParallel(
                    job,
                    title,
                    topic,
                    questionCount,
                    difficulty,
                    questionType,
                    selectedChunks,
                    allAllowedChunkIds,
                    reasoningModel,
                    systemPrompt,
                    schema,
                    telemetry,
                    completedCounter,
                    cancelledCheck
            );
        } else {
            validatedQuestions = generateQuizSingleBatch(
                    job,
                    title,
                    topic,
                    questionCount,
                    questionCount,
                    difficulty,
                    questionType,
                    selectedChunks,
                    allAllowedChunkIds,
                    reasoningModel,
                    systemPrompt,
                    schema,
                    telemetry,
                    null,
                    true,
                    false,
                    completedCounter,
                    cancelledCheck
            );
        }

        if (validatedQuestions == null || validatedQuestions.isEmpty()) {
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID);
        }
        if (cancelledCheck.getAsBoolean() || aiJobTxService.isJobCancelled(job.jobId())) {
            throw new CancellationException("Job cancelled before quiz persistence");
        }

        long dbWriteStartNs = System.nanoTime();
        aiJobTxService.completeQuizJob(
                job.jobId(),
                courseId,
                materialIds,
                topicId,
                StringUtils.hasText(title) ? title : "Quiz ôn tập AI",
                difficulty,
                questionType,
                validatedQuestions,
                reasoningModel,
                PROMPT_VERSION_QUIZ
        );
        telemetry.dbWriteMs += AiTelemetryLogger.elapsedMs(dbWriteStartNs);
    }

    private List<GeneratedQuestion> generateQuizInParallel(
            ClaimedJobSnapshot job,
            String title,
            String topic,
            int totalCount,
            QuizDifficulty difficulty,
            QuestionType questionType,
            List<ChunkCandidate> selectedChunks,
            Set<Long> allAllowedChunkIds,
            String model,
            String systemPrompt,
            Map<String, Object> schema,
            JobTelemetry telemetry,
            AtomicInteger completedCounter,
            BooleanSupplier cancelledCheck) {
        List<GeneratedQuestion> merged = executeParallelBatchedGeneration(
                job.jobId(),
                totalCount,
                selectedChunks,
                (batchNumber, batchCount, batchChunks, focusHint) -> {
                    Set<Long> batchAllowedIds = batchChunks.stream()
                            .map(ChunkCandidate::chunkId)
                            .collect(Collectors.toSet());
                    return generateQuizSingleBatch(
                            job,
                            title,
                            topic,
                            batchCount,
                            totalCount,
                            difficulty,
                            questionType,
                            batchChunks,
                            batchAllowedIds,
                            model,
                            systemPrompt,
                            schema,
                            telemetry,
                            focusHint,
                            false,
                            true,
                            completedCounter,
                            cancelledCheck
                    );
                },
                (missingCount, existingQuestions) -> {
                    streamPublisher.publishStage(
                            job.userId(), job.jobId(), AiJobType.QUIZ,
                            "Đang bổ sung thêm câu hỏi để đủ số lượng...",
                            Math.min(completedCounter.get(), totalCount), totalCount, 1
                    );
                    String avoidList = formatAvoidList(existingQuestions, GeneratedQuestion::content);
                    String focusHint = "Cần bổ sung thêm " + missingCount + " câu hỏi MỚI, KHÔNG trùng lặp các câu sau:\n" + avoidList;
                    return generateQuizSingleBatch(
                            job,
                            title,
                            topic,
                            missingCount,
                            totalCount,
                            difficulty,
                            questionType,
                            selectedChunks,
                            allAllowedChunkIds,
                            model,
                            systemPrompt,
                            schema,
                            telemetry,
                            focusHint,
                            false,
                            true,
                            completedCounter,
                            cancelledCheck
                    );
                },
                q -> normalizeForDedup(q.content()),
                telemetry,
                cancelledCheck
        );
        return aiQuizValidator.validateQuestions(merged, questionType, allAllowedChunkIds);
    }

    private List<GeneratedQuestion> generateQuizSingleBatch(
            ClaimedJobSnapshot job,
            String title,
            String topic,
            int questionCount,
            int totalExpected,
            QuizDifficulty difficulty,
            QuestionType questionType,
            List<ChunkCandidate> chunks,
            Set<Long> allowedChunkIds,
            String model,
            String systemPrompt,
            Map<String, Object> schema,
            JobTelemetry telemetry,
            String extraInstruction,
            boolean recordLatency,
            boolean isParallelSubBatch,
            AtomicInteger completedCounter,
            BooleanSupplier cancelledCheck) {
        String jobId = job.jobId();
        String contextText = formatChunksWithIds(chunks);
        StringBuilder userPromptBuilder = new StringBuilder();
        userPromptBuilder.append("Tài liệu tham chiếu:\n").append(contextText)
                .append(String.format(
                        "Yêu cầu tạo quiz:\n- Tiêu đề: %s\n- Chủ đề: %s\n- Số câu hỏi: %d\n- Độ khó: %s\n- Loại: %s",
                        StringUtils.hasText(title) ? title : "Quiz ôn tập",
                        StringUtils.hasText(topic) ? topic : "Tổng hợp nội dung tài liệu",
                        questionCount,
                        difficulty.name(),
                        questionType.name()
                ));
        if (StringUtils.hasText(extraInstruction)) {
            userPromptBuilder.append("\n- Lưu ý: ").append(extraInstruction);
        }
        String basePrompt = userPromptBuilder.toString();

        AppException lastValidationError = null;
        int prevBatchEmitted = 0;

        for (int attempt = 0; attempt <= MAX_QUIZ_VALIDATION_RETRIES; attempt++) {
            if (cancelledCheck.getAsBoolean() || aiJobTxService.isJobCancelled(jobId)) {
                throw new CancellationException("Job cancelled before quiz batch generation");
            }
            int attemptNumber = attempt + 1;
            if (attempt > 0) {
                if (!isParallelSubBatch) {
                    completedCounter.set(0);
                    streamPublisher.publishReset(
                            job.userId(), jobId, AiJobType.QUIZ,
                            STAGE_RETRY_STRUCTURE_MESSAGE, totalExpected, attemptNumber
                    );
                } else {
                    streamPublisher.publishStage(
                            job.userId(), jobId, AiJobType.QUIZ,
                            STAGE_RETRY_STRUCTURE_MESSAGE,
                            Math.min(completedCounter.get(), totalExpected), totalExpected, attemptNumber
                    );
                }
            }

            final int skipAlreadyEmitted = isParallelSubBatch ? prevBatchEmitted : 0;
            AtomicInteger currentAttemptSeen = new AtomicInteger(0);
            IncrementalJsonArrayExtractor extractor = new IncrementalJsonArrayExtractor(
                    objectMapper,
                    "questions",
                    qNode -> {
                        int localIdx = currentAttemptSeen.incrementAndGet();
                        if (isParallelSubBatch && localIdx <= skipAlreadyEmitted) {
                            return;
                        }
                        int completed = completedCounter.incrementAndGet();
                        QuizQuestionPreviewDto preview = toQuizQuestionPreview(qNode, completed, questionType);
                        if (preview != null) {
                            streamPublisher.publishItemReady(
                                    job.userId(),
                                    jobId,
                                    AiJobType.QUIZ,
                                    preview,
                                    Math.min(completed, totalExpected),
                                    totalExpected,
                                    attemptNumber
                            );
                        }
                    }
            );

            try {
                String prompt = attempt == 0
                        ? basePrompt
                        : basePrompt + "\n\nSỬA LỖI ĐỊNH DẠNG: " + lastValidationError.getMessage();
                long geminiStartNs = System.nanoTime();
                String rawJson;
                try {
                    rawJson = callGeminiStreamStructuredJson(
                            GeminiTask.QUIZ, model, systemPrompt, prompt, schema, telemetry, extractor, cancelledCheck
                    );
                } finally {
                    if (recordLatency) {
                        telemetry.geminiTotalMs += AiTelemetryLogger.elapsedMs(geminiStartNs);
                    }
                    prevBatchEmitted = Math.max(prevBatchEmitted, currentAttemptSeen.get());
                }
                if (cancelledCheck.getAsBoolean()) {
                    throw new CancellationException("Job cancelled during quiz batch stream");
                }
                return aiQuizValidator.parseAndValidate(rawJson, questionType, allowedChunkIds);
            } catch (AppException ex) {
                if (ex.getErrorCode() == ErrorCode.AI_OUTPUT_INVALID && attempt < MAX_QUIZ_VALIDATION_RETRIES) {
                    lastValidationError = ex;
                    log.warn("Quiz JSON validation failed for job {} (attempt {}/{}): {}",
                            jobId, attempt + 1, MAX_QUIZ_VALIDATION_RETRIES + 1, ex.getMessage());
                    continue;
                }
                throw ex;
            }
        }
        throw lastValidationError != null ? lastValidationError : new AppException(ErrorCode.AI_OUTPUT_INVALID);
    }

    private String buildQuizSystemPrompt(QuestionType questionType) {
        String typeRule = questionType == QuestionType.SINGLE_CHOICE
                ? "Mỗi câu hỏi có đúng 4 đáp án (A, B, C, D) và đúng 1 đáp án isCorrect=true."
                : "Mỗi câu hỏi có 4 đáp án (A, B, C, D) và ít nhất 1 đáp án isCorrect=true.";

        return "Chuyên gia ra đề trắc nghiệm. Sinh câu hỏi tiếng Việt phổ thông chỉ bám sát tài liệu được cấp.\n"
                + "1. " + typeRule + "\n"
                + "2. `explanation` ngắn gọn (1-2 câu) giải thích đáp án đúng.\n"
                + "3. Gắn `sourceChunkId` tương ứng.\n"
                + "4. Trả về đúng JSON theo schema.";
    }

    private void handleFlashcardJob(ClaimedJobSnapshot job, JobTelemetry telemetry) {
        List<Long> materialIds = asLongList(job.inputJson().get("materialIds"));
        Long deckId = asLong(job.inputJson().get("deckId"));
        Long courseId = asLong(job.inputJson().get("courseId"));
        String deckTitle = asString(job.inputJson().get("deckTitle"));
        int cardCount = Math.min(Math.max(asInteger(job.inputJson().get("cardCount"), 10), 1), 30);

        streamPublisher.publishStage(
                job.userId(), job.jobId(), AiJobType.FLASHCARD,
                "Đang đọc nội dung tài liệu...", 0, cardCount, 1
        );

        ChunkLoadResult chunkLoad = loadChunksWithFallback(materialIds);
        telemetry.dbReadMs += chunkLoad.dbReadMs();
        telemetry.cacheHit |= chunkLoad.cacheHit();
        List<ChunkCandidate> allChunks = chunkLoad.chunks();
        if (allChunks.isEmpty()) {
            throw new AppException(ErrorCode.TEXT_NOT_EXTRACTED);
        }
        if (aiJobTxService.isJobCancelled(job.jobId())) {
            throw new CancellationException("Job cancelled before flashcard generation");
        }

        String fastModel = resolveFastModel();
        telemetry.model = fastModel;
        Map<String, Object> schema = aiFlashcardValidator.buildFlashcardJsonSchema();
        String systemPrompt = "Trợ lý học tập AI. Tạo flashcard tiếng Việt phổ thông chỉ bám sát tài liệu.\n"
                + "1. `front`: câu hỏi/khái niệm ngắn gọn; `back`: định nghĩa/đáp án súc tích (1-3 câu).\n"
                + "2. Gắn `sourceChunkId` tương ứng.\n"
                + "3. Trả về đúng JSON theo schema.";
        Set<Long> allAllowedChunkIds = allChunks.stream()
                .map(ChunkCandidate::chunkId)
                .collect(Collectors.toSet());

        streamPublisher.publishStage(
                job.userId(), job.jobId(), AiJobType.FLASHCARD,
                "AI đang tạo thẻ ghi nhớ...", 0, cardCount, 1
        );

        AtomicInteger completedCounter = new AtomicInteger(0);
        BooleanSupplier cancelledCheck = createCancellationCheck(job.jobId());

        List<GeneratedFlashcard> validatedCards;
        if (cardCount >= PARALLEL_GENERATION_THRESHOLD) {
            validatedCards = generateFlashcardsInParallel(
                    job,
                    cardCount,
                    allChunks,
                    allAllowedChunkIds,
                    fastModel,
                    systemPrompt,
                    schema,
                    telemetry,
                    completedCounter,
                    cancelledCheck
            );
        } else {
            validatedCards = generateFlashcardsSingleBatch(
                    job,
                    cardCount,
                    cardCount,
                    allChunks,
                    allAllowedChunkIds,
                    fastModel,
                    systemPrompt,
                    schema,
                    telemetry,
                    null,
                    true,
                    false,
                    completedCounter,
                    cancelledCheck
            );
        }

        if (validatedCards == null || validatedCards.isEmpty()) {
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID);
        }
        if (cancelledCheck.getAsBoolean() || aiJobTxService.isJobCancelled(job.jobId())) {
            throw new CancellationException("Job cancelled before flashcard persistence");
        }

        long dbWriteStartNs = System.nanoTime();
        aiJobTxService.completeFlashcardJob(
                job.jobId(),
                deckId,
                courseId,
                StringUtils.hasText(deckTitle) ? deckTitle.trim() : "Flashcards ôn tập AI",
                validatedCards
        );
        telemetry.dbWriteMs += AiTelemetryLogger.elapsedMs(dbWriteStartNs);
    }

    private List<GeneratedFlashcard> generateFlashcardsInParallel(
            ClaimedJobSnapshot job,
            int totalCount,
            List<ChunkCandidate> allChunks,
            Set<Long> allAllowedChunkIds,
            String model,
            String systemPrompt,
            Map<String, Object> schema,
            JobTelemetry telemetry,
            AtomicInteger completedCounter,
            BooleanSupplier cancelledCheck) {
        List<GeneratedFlashcard> merged = executeParallelBatchedGeneration(
                job.jobId(),
                totalCount,
                allChunks,
                (batchNumber, batchCount, batchChunks, focusHint) -> {
                    Set<Long> batchAllowedIds = batchChunks.stream()
                            .map(ChunkCandidate::chunkId)
                            .collect(Collectors.toSet());
                    return generateFlashcardsSingleBatch(
                            job,
                            batchCount,
                            totalCount,
                            batchChunks,
                            batchAllowedIds,
                            model,
                            systemPrompt,
                            schema,
                            telemetry,
                            focusHint,
                            false,
                            true,
                            completedCounter,
                            cancelledCheck
                    );
                },
                (missingCount, existingCards) -> {
                    streamPublisher.publishStage(
                            job.userId(), job.jobId(), AiJobType.FLASHCARD,
                            "Đang bổ sung thêm thẻ ghi nhớ...",
                            Math.min(completedCounter.get(), totalCount), totalCount, 1
                    );
                    String avoidList = formatAvoidList(existingCards, GeneratedFlashcard::front);
                    String focusHint = "Cần bổ sung thêm " + missingCount + " thẻ MỚI, KHÔNG trùng lặp mặt trước sau:\n" + avoidList;
                    return generateFlashcardsSingleBatch(
                            job,
                            missingCount,
                            totalCount,
                            allChunks,
                            allAllowedChunkIds,
                            model,
                            systemPrompt,
                            schema,
                            telemetry,
                            focusHint,
                            false,
                            true,
                            completedCounter,
                            cancelledCheck
                    );
                },
                card -> normalizeForDedup(card.front()),
                telemetry,
                cancelledCheck
        );
        return aiFlashcardValidator.validateCards(merged, allAllowedChunkIds);
    }

    private List<GeneratedFlashcard> generateFlashcardsSingleBatch(
            ClaimedJobSnapshot job,
            int cardCount,
            int totalExpected,
            List<ChunkCandidate> chunks,
            Set<Long> allowedChunkIds,
            String model,
            String systemPrompt,
            Map<String, Object> schema,
            JobTelemetry telemetry,
            String extraInstruction,
            boolean recordLatency,
            boolean isParallelSubBatch,
            AtomicInteger completedCounter,
            BooleanSupplier cancelledCheck) {
        String jobId = job.jobId();
        String contextText = formatChunksWithIds(chunks);
        StringBuilder userPromptBuilder = new StringBuilder();
        userPromptBuilder.append("Tài liệu tham chiếu:\n").append(contextText)
                .append("Số lượng thẻ cần tạo: ").append(cardCount);
        if (StringUtils.hasText(extraInstruction)) {
            userPromptBuilder.append("\nLưu ý: ").append(extraInstruction);
        }
        String basePrompt = userPromptBuilder.toString();

        AppException lastValidationError = null;
        int prevBatchEmitted = 0;

        for (int attempt = 0; attempt <= MAX_QUIZ_VALIDATION_RETRIES; attempt++) {
            if (cancelledCheck.getAsBoolean() || aiJobTxService.isJobCancelled(jobId)) {
                throw new CancellationException("Job cancelled before flashcard batch generation");
            }
            int attemptNumber = attempt + 1;
            if (attempt > 0) {
                if (!isParallelSubBatch) {
                    completedCounter.set(0);
                    streamPublisher.publishReset(
                            job.userId(), jobId, AiJobType.FLASHCARD,
                            STAGE_RETRY_STRUCTURE_MESSAGE, totalExpected, attemptNumber
                    );
                } else {
                    streamPublisher.publishStage(
                            job.userId(), jobId, AiJobType.FLASHCARD,
                            STAGE_RETRY_STRUCTURE_MESSAGE,
                            Math.min(completedCounter.get(), totalExpected), totalExpected, attemptNumber
                    );
                }
            }

            final int skipAlreadyEmitted = isParallelSubBatch ? prevBatchEmitted : 0;
            AtomicInteger currentAttemptSeen = new AtomicInteger(0);
            IncrementalJsonArrayExtractor extractor = new IncrementalJsonArrayExtractor(
                    objectMapper,
                    "cards",
                    cardNode -> {
                        int localIdx = currentAttemptSeen.incrementAndGet();
                        if (isParallelSubBatch && localIdx <= skipAlreadyEmitted) {
                            return;
                        }
                        String front = cardNode.path("front").asText("").trim();
                        String back = cardNode.path("back").asText("").trim();
                        if (!StringUtils.hasText(front) && !StringUtils.hasText(back)) {
                            return;
                        }
                        int completed = completedCounter.incrementAndGet();
                        streamPublisher.publishItemReady(
                                job.userId(),
                                jobId,
                                AiJobType.FLASHCARD,
                                new FlashcardPreviewDto(front, back),
                                Math.min(completed, totalExpected),
                                totalExpected,
                                attemptNumber
                        );
                    }
            );

            try {
                String prompt = attempt == 0
                        ? basePrompt
                        : basePrompt + "\n\nSỬA LỖI ĐỊNH DẠNG: " + lastValidationError.getMessage();
                long geminiStartNs = System.nanoTime();
                String rawJson;
                try {
                    rawJson = callGeminiStreamStructuredJson(
                            GeminiTask.FLASHCARD, model, systemPrompt, prompt, schema, telemetry, extractor, cancelledCheck
                    );
                } finally {
                    if (recordLatency) {
                        telemetry.geminiTotalMs += AiTelemetryLogger.elapsedMs(geminiStartNs);
                    }
                    prevBatchEmitted = Math.max(prevBatchEmitted, currentAttemptSeen.get());
                }
                if (cancelledCheck.getAsBoolean()) {
                    throw new CancellationException("Job cancelled during flashcard batch stream");
                }
                return aiFlashcardValidator.parseAndValidate(rawJson, allowedChunkIds);
            } catch (AppException ex) {
                if (ex.getErrorCode() == ErrorCode.AI_OUTPUT_INVALID && attempt < MAX_QUIZ_VALIDATION_RETRIES) {
                    lastValidationError = ex;
                    log.warn("Flashcard JSON validation failed for job {} (attempt {}/{}): {}",
                            jobId, attempt + 1, MAX_QUIZ_VALIDATION_RETRIES + 1, ex.getMessage());
                    continue;
                }
                throw ex;
            }
        }
        throw lastValidationError != null ? lastValidationError : new AppException(ErrorCode.AI_OUTPUT_INVALID);
    }

    private <T> List<T> executeParallelBatchedGeneration(
            String jobId,
            int targetCount,
            List<ChunkCandidate> allChunks,
            BatchGenerator<T> batchGenerator,
            TopUpGenerator<T> topUpGenerator,
            Function<T, String> dedupKeyFn,
            JobTelemetry telemetry,
            BooleanSupplier cancelledCheck) {
        int firstBatchCount = (targetCount + 1) / 2;
        int secondBatchCount = targetCount - firstBatchCount;

        List<ChunkCandidate> batch1Chunks;
        List<ChunkCandidate> batch2Chunks;
        String batch1Hint;
        String batch2Hint;
        if (allChunks.size() >= 2) {
            int mid = (allChunks.size() + 1) / 2;
            batch1Chunks = allChunks.subList(0, mid);
            batch2Chunks = allChunks.subList(mid, allChunks.size());
            batch1Hint = "Lô 1/2: tập trung vào các đoạn đầu tài liệu.";
            batch2Hint = "Lô 2/2: tập trung vào các đoạn sau tài liệu, tránh trùng nội dung cơ bản.";
        } else {
            batch1Chunks = allChunks;
            batch2Chunks = allChunks;
            batch1Hint = "Lô 1/2: tập trung vào khái niệm cốt lõi và định nghĩa.";
            batch2Hint = "Lô 2/2: tập trung vào chi tiết, ví dụ, ứng dụng và điểm khác biệt.";
        }

        long parallelStartNs = System.nanoTime();
        CompletableFuture<BatchOutcome<T>> future1 = CompletableFuture.supplyAsync(
                () -> runBatchSafely(jobId, 1, firstBatchCount, batch1Chunks, batch1Hint, batchGenerator, cancelledCheck),
                summaryChunkExecutor
        );
        CompletableFuture<BatchOutcome<T>> future2 = CompletableFuture.supplyAsync(
                () -> runBatchSafely(jobId, 2, secondBatchCount, batch2Chunks, batch2Hint, batchGenerator, cancelledCheck),
                summaryChunkExecutor
        );

        BatchOutcome<T> outcome1;
        BatchOutcome<T> outcome2;
        try {
            CompletableFuture.allOf(future1, future2).join();
            outcome1 = future1.join();
            outcome2 = future2.join();
        } finally {
            telemetry.geminiTotalMs += AiTelemetryLogger.elapsedMs(parallelStartNs);
        }

        if (outcome1.error() instanceof CancellationException ce) {
            throw ce;
        }
        if (outcome2.error() instanceof CancellationException ce) {
            throw ce;
        }

        if (outcome1.error() != null && outcome2.error() != null) {
            throw unwrapBatchFailure(outcome1.error());
        }

        Map<String, T> deduplicated = new LinkedHashMap<>();
        appendDeduplicated(deduplicated, outcome1.items(), dedupKeyFn);
        appendDeduplicated(deduplicated, outcome2.items(), dedupKeyFn);

        if (deduplicated.size() < targetCount) {
            if (cancelledCheck.getAsBoolean() || aiJobTxService.isJobCancelled(jobId)) {
                throw new CancellationException("Job cancelled before top-up generation");
            }
            int missing = targetCount - deduplicated.size();
            long topUpStartNs = System.nanoTime();
            try {
                List<T> topUpItems = topUpGenerator.generateMissing(missing, List.copyOf(deduplicated.values()));
                appendDeduplicated(deduplicated, topUpItems, dedupKeyFn);
            } catch (CancellationException ce) {
                throw ce;
            } catch (Exception ex) {
                if (deduplicated.isEmpty()) {
                    throw unwrapBatchFailure(ex);
                }
                log.warn("Top-up fallback failed for job {} with {} items already generated: {}",
                        jobId, deduplicated.size(), ex.getMessage());
            } finally {
                telemetry.geminiTotalMs += AiTelemetryLogger.elapsedMs(topUpStartNs);
            }
        }

        List<T> result = new ArrayList<>(deduplicated.values());
        if (result.size() > targetCount) {
            return new ArrayList<>(result.subList(0, targetCount));
        }
        return result;
    }

    private <T> BatchOutcome<T> runBatchSafely(
            String jobId,
            int batchNumber,
            int count,
            List<ChunkCandidate> chunks,
            String hint,
            BatchGenerator<T> generator,
            BooleanSupplier cancelledCheck) {
        try {
            if (cancelledCheck.getAsBoolean() || aiJobTxService.isJobCancelled(jobId)) {
                return new BatchOutcome<>(List.of(), new CancellationException("Job cancelled before batch " + batchNumber));
            }
            List<T> items = generator.generate(batchNumber, count, chunks, hint);
            return new BatchOutcome<>(items != null ? items : List.of(), null);
        } catch (Throwable ex) {
            Throwable unwrapped = ex instanceof CompletionException && ex.getCause() != null ? ex.getCause() : ex;
            if (!(unwrapped instanceof CancellationException)) {
                log.warn("Parallel generation batch {} failed for job {}: {}", batchNumber, jobId, unwrapped.getMessage());
            }
            return new BatchOutcome<>(List.of(), unwrapped);
        }
    }

    private <T> void appendDeduplicated(
            Map<String, T> target,
            List<T> source,
            Function<T, String> dedupKeyFn) {
        if (source == null || source.isEmpty()) {
            return;
        }
        for (T item : source) {
            if (item == null) {
                continue;
            }
            String key = dedupKeyFn.apply(item);
            if (StringUtils.hasText(key)) {
                target.putIfAbsent(key, item);
            }
        }
    }

    private <T> String formatAvoidList(List<T> existingItems, Function<T, String> textFn) {
        if (existingItems == null || existingItems.isEmpty()) {
            return "(Không có)";
        }
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(existingItems.size(), MAX_EXISTING_ITEMS_IN_TOPUP_PROMPT);
        for (int i = 0; i < limit; i++) {
            String text = textFn.apply(existingItems.get(i));
            if (StringUtils.hasText(text)) {
                String compact = text.trim().replaceAll("\\s+", " ");
                if (compact.length() > 140) {
                    compact = compact.substring(0, 140) + "...";
                }
                sb.append("- ").append(compact).append("\n");
            }
        }
        return sb.toString();
    }

    private String normalizeForDedup(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return text.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private RuntimeException unwrapBatchFailure(Throwable error) {
        if (error instanceof AppException ae) {
            return ae;
        }
        if (error instanceof RuntimeException re) {
            return re;
        }
        return new AppException(ErrorCode.AI_PROVIDER_ERROR, "Xử lý song song tác vụ AI thất bại: " + error.getMessage());
    }

    private void handlePlanJob(ClaimedJobSnapshot job, JobTelemetry telemetry) {
        Map<String, Object> input = job.inputJson() != null ? job.inputJson() : Map.of();
        Long goalId = asLong(input.get("goalId"));
        boolean includeAllGoals = Boolean.TRUE.equals(input.get("includeAllGoals"))
                || "true".equalsIgnoreCase(asString(input.get("includeAllGoals")));
        if (goalId == null && !includeAllGoals) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Thiếu goalId cho tác vụ lập lộ trình học tập.");
        }

        String fromDateRaw = asString(input.get("fromDate"));
        String toDateRaw = asString(input.get("toDate"));
        LocalDate fromDate = StringUtils.hasText(fromDateRaw)
                ? LocalDate.parse(fromDateRaw.trim())
                : LocalDate.now(ZoneOffset.UTC);
        LocalDate toDate = StringUtils.hasText(toDateRaw)
                ? LocalDate.parse(toDateRaw.trim())
                : fromDate.plusDays(6);

        streamPublisher.publishStage(
                job.userId(), job.jobId(), AiJobType.PLAN,
                "Đang tổng hợp mục tiêu và lịch học của bạn...", 0, null, 1
        );

        long dbReadStartNs = System.nanoTime();
        StudyPlanContext context = aiJobTxService.loadStudyPlanContext(job.userId(), goalId, fromDate, toDate);
        telemetry.dbReadMs += AiTelemetryLogger.elapsedMs(dbReadStartNs);

        String freeTimeJson;
        try {
            freeTimeJson = objectMapper.writeValueAsString(context.freeTime());
        } catch (Exception ex) {
            freeTimeJson = "{}";
        }

        StringBuilder busyBuilder = new StringBuilder();
        if (context.busyEvents().isEmpty()) {
            busyBuilder.append("- Không có sự kiện bận.\n");
        } else {
            for (BusyEventSummary event : context.busyEvents()) {
                busyBuilder.append(String.format(
                        "- [%s] %s: %s -> %s\n",
                        event.type(), event.title(), event.startAt(), event.endAt()
                ));
            }
        }

        StringBuilder assignmentBuilder = new StringBuilder();
        if (context.dueAssignments().isEmpty()) {
            assignmentBuilder.append("- Không có bài tập sắp đến hạn.\n");
        } else {
            for (DueAssignmentSummary assignment : context.dueAssignments()) {
                assignmentBuilder.append(String.format(
                        "- %s (Lớp: %s, Hạn: %s)\n",
                        assignment.title(), assignment.className(), assignment.dueAt()
                ));
            }
        }

        StringBuilder weakTopicsBuilder = new StringBuilder();
        if (context.weakTopics().isEmpty()) {
            weakTopicsBuilder.append("- Chưa có chủ đề yếu cụ thể.\n");
        } else {
            for (WeakTopicSummary topic : context.weakTopics()) {
                weakTopicsBuilder.append(String.format(
                        "- %s (%.1f%% trên %d câu)\n",
                        topic.topicTitle(), topic.accuracyRate(), topic.sampleSize()
                ));
            }
        }

        String systemPrompt = "Trợ lý lập kế hoạch học tập cho sinh viên.\n"
                + "1. Đề xuất 3-10 buổi học trong khoảng ngày yêu cầu, KHÔNG trùng lịch bận.\n"
                + "2. Ưu tiên bài tập sắp đến hạn và chủ đề độ chính xác thấp.\n"
                + "3. plannedStart/plannedEnd phải theo chuẩn UTC ISO-8601 kết thúc bằng 'Z' (vd: 2026-11-26T12:30:00Z).\n"
                + "4. Trả về đúng JSON theo schema, rationale ngắn gọn.";

        String userPrompt = String.format("""
                Mục tiêu: %s | Môn: %s | Hạn: %s | Ưu tiên: %s
                Thời gian rảnh (JSON): %s
                Khoảng ngày: %s -> %s

                Lịch bận:
                %s
                Bài tập sắp hạn:
                %s
                Chủ đề yếu:
                %s""",
                context.goalTitle(),
                StringUtils.hasText(context.subject()) ? context.subject() : "Tổng hợp",
                context.goalDueDate() != null ? context.goalDueDate() : "Không giới hạn",
                context.priority() != null ? context.priority().name() : "MEDIUM",
                freeTimeJson,
                fromDate,
                toDate,
                busyBuilder,
                assignmentBuilder,
                weakTopicsBuilder
        );

        String reasoningModel = resolveReasoningModel();
        telemetry.model = reasoningModel;
        Map<String, Object> schema = aiStudyPlanValidator.buildStudyPlanJsonSchema();
        GeneratedStudyPlan validatedPlan = null;
        AppException lastValidationError = null;

        streamPublisher.publishStage(
                job.userId(), job.jobId(), AiJobType.PLAN,
                "AI đang sắp xếp các buổi học phù hợp...", 0, null, 1
        );

        AtomicInteger completedCounter = new AtomicInteger(0);
        BooleanSupplier cancelledCheck = createCancellationCheck(job.jobId());

        for (int attempt = 0; attempt <= MAX_QUIZ_VALIDATION_RETRIES; attempt++) {
            if (cancelledCheck.getAsBoolean() || aiJobTxService.isJobCancelled(job.jobId())) {
                throw new CancellationException("Job cancelled before study plan generation");
            }
            int attemptNumber = attempt + 1;
            if (attempt > 0) {
                completedCounter.set(0);
                streamPublisher.publishReset(
                        job.userId(), job.jobId(), AiJobType.PLAN,
                        STAGE_RETRY_STRUCTURE_MESSAGE, null, attemptNumber
                );
            }

            IncrementalJsonArrayExtractor extractor = new IncrementalJsonArrayExtractor(
                    objectMapper,
                    "items",
                    itemNode -> {
                        String itemTitle = itemNode.path("title").asText("").trim();
                        if (!StringUtils.hasText(itemTitle)) {
                            return;
                        }
                        String description = itemNode.hasNonNull("description")
                                ? itemNode.get("description").asText("").trim()
                                : null;
                        if (!StringUtils.hasText(description)) {
                            description = null;
                        }
                        String plannedStart = itemNode.path("plannedStart").asText("").trim();
                        String plannedEnd = itemNode.path("plannedEnd").asText("").trim();
                        int completed = completedCounter.incrementAndGet();
                        streamPublisher.publishItemReady(
                                job.userId(),
                                job.jobId(),
                                AiJobType.PLAN,
                                new StudyPlanItemPreviewDto(itemTitle, description, plannedStart, plannedEnd),
                                completed,
                                null,
                                attemptNumber
                        );
                    }
            );

            try {
                String prompt = attempt == 0
                        ? userPrompt
                        : userPrompt + "\n\nSỬA LỖI ĐỊNH DẠNG: " + lastValidationError.getMessage();
                long geminiStartNs = System.nanoTime();
                String rawJson;
                try {
                    rawJson = callGeminiStreamStructuredJson(
                            GeminiTask.PLAN, reasoningModel, systemPrompt, prompt, schema, telemetry, extractor, cancelledCheck
                    );
                } finally {
                    telemetry.geminiTotalMs += AiTelemetryLogger.elapsedMs(geminiStartNs);
                }
                if (cancelledCheck.getAsBoolean()) {
                    throw new CancellationException("Job cancelled during study plan stream");
                }
                validatedPlan = aiStudyPlanValidator.parseAndValidate(rawJson);
                break;
            } catch (AppException ex) {
                if (ex.getErrorCode() == ErrorCode.AI_OUTPUT_INVALID && attempt < MAX_QUIZ_VALIDATION_RETRIES) {
                    lastValidationError = ex;
                    log.warn("StudyPlan JSON validation failed for job {} (attempt {}/{}): {}",
                            job.jobId(), attempt + 1, MAX_QUIZ_VALIDATION_RETRIES + 1, ex.getMessage());
                    continue;
                }
                throw ex;
            }
        }

        if (validatedPlan == null) {
            throw lastValidationError != null
                    ? lastValidationError
                    : new AppException(ErrorCode.AI_OUTPUT_INVALID);
        }
        if (cancelledCheck.getAsBoolean() || aiJobTxService.isJobCancelled(job.jobId())) {
            throw new CancellationException("Job cancelled before study plan persistence");
        }

        String modelName = StringUtils.hasText(reasoningModel) ? reasoningModel.trim() : "gemini";
        long dbWriteStartNs = System.nanoTime();
        aiJobTxService.completeStudyPlanJob(job.jobId(), validatedPlan, modelName, PROMPT_VERSION_PLAN);
        telemetry.dbWriteMs += AiTelemetryLogger.elapsedMs(dbWriteStartNs);
    }

    private BooleanSupplier createCancellationCheck(String jobId) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicLong lastCheckedNanos = new AtomicLong(0L);
        long intervalNanos = TimeUnit.MILLISECONDS.toNanos(cancellationCheckIntervalMs);
        return () -> {
            if (cancelled.get() || Thread.currentThread().isInterrupted()) {
                cancelled.set(true);
                return true;
            }
            long now = System.nanoTime();
            long prev = lastCheckedNanos.get();
            if (intervalNanos == 0L || prev == 0L || (now - prev) >= intervalNanos) {
                if (lastCheckedNanos.compareAndSet(prev, now)) {
                    if (aiJobTxService.isJobCancelled(jobId)) {
                        cancelled.set(true);
                        return true;
                    }
                }
            }
            return cancelled.get();
        };
    }

    private String resolveFastModel() {
        String fast = geminiClientService.getFastModel();
        return StringUtils.hasText(fast) ? fast : geminiClientService.getModel();
    }

    private String resolveReasoningModel() {
        String reasoning = geminiClientService.getReasoningModel();
        return StringUtils.hasText(reasoning) ? reasoning : geminiClientService.getModel();
    }

    private String callGeminiText(
            GeminiTask task,
            String targetModel,
            String systemPrompt,
            String userPrompt,
            JobTelemetry telemetry) {
        GeminiGenerationResult result = geminiClientService.generateTextWithMetadata(
                task,
                targetModel,
                systemPrompt,
                userPrompt
        );
        if (result == null) {
            return null;
        }
        telemetry.addUsage(result.usage());
        return result.content();
    }

    private String callGeminiStreamText(
            ClaimedJobSnapshot job,
            GeminiTask task,
            String targetModel,
            String systemPrompt,
            String userPrompt,
            JobTelemetry telemetry,
            BooleanSupplier cancelledCheck,
            int attemptNumber) {
        TextDeltaFlusher flusher = new TextDeltaFlusher(
                text -> streamPublisher.publishTextDelta(job.userId(), job.jobId(), job.type(), text, attemptNumber),
                DEFAULT_STREAM_DELTA_FLUSH_INTERVAL_MS,
                DEFAULT_STREAM_DELTA_FLUSH_CHARS
        );
        GeminiGenerationResult result = geminiClientService.streamGenerateText(
                task,
                targetModel,
                systemPrompt,
                userPrompt,
                delta -> {
                    if (!cancelledCheck.getAsBoolean()) {
                        flusher.append(delta);
                    }
                },
                cancelledCheck
        );
        if (cancelledCheck.getAsBoolean()) {
            throw new CancellationException("Job cancelled during text stream");
        }
        flusher.flush();
        if (result == null) {
            return null;
        }
        telemetry.addUsage(result.usage());
        return result.content();
    }

    private String callGeminiStreamStructuredJson(
            GeminiTask task,
            String targetModel,
            String systemPrompt,
            String userPrompt,
            Map<String, Object> schema,
            JobTelemetry telemetry,
            IncrementalJsonArrayExtractor extractor,
            BooleanSupplier cancelledCheck) {
        GeminiGenerationResult result = geminiClientService.streamStructuredJson(
                task,
                targetModel,
                systemPrompt,
                userPrompt,
                schema,
                delta -> {
                    if (!cancelledCheck.getAsBoolean()) {
                        extractor.accept(delta);
                    }
                },
                cancelledCheck
        );
        if (cancelledCheck.getAsBoolean()) {
            throw new CancellationException("Job cancelled during structured JSON stream");
        }
        if (result == null) {
            return null;
        }
        telemetry.addUsage(result.usage());
        return result.content();
    }

    private QuizQuestionPreviewDto toQuizQuestionPreview(
            JsonNode qNode,
            int position,
            QuestionType questionType) {
        if (qNode == null || !qNode.isObject()) {
            return null;
        }
        String content = qNode.path("content").asText("").trim();
        if (!StringUtils.hasText(content)) {
            return null;
        }
        JsonNode optionsNode = qNode.path("options");
        if (!optionsNode.isArray() || optionsNode.isEmpty()) {
            return null;
        }
        List<QuizOptionPreviewDto> previewOptions = new ArrayList<>(optionsNode.size());
        for (int i = 0; i < optionsNode.size(); i++) {
            JsonNode optNode = optionsNode.get(i);
            String label = optNode.path("label").asText("").trim();
            if (!StringUtils.hasText(label)) {
                label = String.valueOf((char) ('A' + i));
            } else {
                label = label.toUpperCase(Locale.ROOT);
            }
            String optContent = optNode.path("content").asText("").trim();
            if (StringUtils.hasText(optContent)) {
                // Never forward isCorrect or explanation in live preview events
                previewOptions.add(new QuizOptionPreviewDto(label, optContent));
            }
        }
        if (previewOptions.isEmpty()) {
            return null;
        }
        String type = questionType != null ? questionType.name() : QuestionType.SINGLE_CHOICE.name();
        return new QuizQuestionPreviewDto(position, content, type, List.copyOf(previewOptions));
    }

    private String buildExplainStreamSystemPrompt(boolean allowExternal, boolean hasMatchedChunks) {
        if (!allowExternal) {
            return "Trợ lý học tập AI. Giải thích khái niệm súc tích bằng tiếng Việt phổ thông (Markdown rõ ràng, KHÔNG bọc JSON).\n"
                    + "- Chỉ giải thích dựa trên thông tin được chứng minh từ các đoạn tài liệu tham chiếu.\n"
                    + "- Nếu tài liệu không có thông tin để giải thích khái niệm này, chỉ trả về đúng một câu: \""
                    + NOT_ENOUGH_INFO_MESSAGE + "\".";
        }
        if (!hasMatchedChunks) {
            return "Trợ lý học tập AI. Giải thích khái niệm bằng tiếng Việt phổ thông (Markdown rõ ràng, KHÔNG bọc JSON).\n"
                    + "- Tài liệu hiện tại chưa có thông tin trực tiếp về khái niệm này.\n"
                    + "- Dòng đầu tiên ghi: \"" + NOT_ENOUGH_INFO_MESSAGE + "\".\n"
                    + "- Sau đó xuống 2 dòng và giải thích thêm kiến thức mở rộng bắt đầu bằng tiền tố chính xác: \""
                    + EXTERNAL_NOTE_PREFIX + " \".";
        }
        return "Trợ lý học tập AI. Giải thích khái niệm súc tích bằng tiếng Việt phổ thông (Markdown rõ ràng, KHÔNG bọc JSON).\n"
                + "- Ưu tiên giải thích phần nội dung có trong tài liệu trước.\n"
                + "- Nếu cần bổ sung kiến thức ngoài tài liệu, tách xuống 2 dòng ở cuối bắt đầu bằng tiền tố chính xác: \""
                + EXTERNAL_NOTE_PREFIX + " \".";
    }

    private Map<String, Object> parseStreamedExplainOutput(
            String rawText,
            String concept,
            List<ChunkCandidate> matchedChunks,
            List<ChunkCandidate> promptChunks,
            boolean allowExternal,
            String modelName) {
        String trimmed = rawText != null ? rawText.trim() : "";
        if (!StringUtils.hasText(trimmed)) {
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "AI trả về nội dung giải thích rỗng.");
        }
        if (trimmed.startsWith("{")) {
            try {
                JsonNode probe = objectMapper.readTree(trimmed);
                if (probe.isObject() && probe.has("explanation")) {
                    return parseExplainOutput(trimmed, concept, promptChunks, allowExternal, modelName);
                }
            } catch (Exception ignored) {
            }
        }

        String explanation;
        boolean grounded;
        String aiAddedNote = null;

        if (!allowExternal) {
            if (isNotEnoughInfoText(trimmed)) {
                explanation = NOT_ENOUGH_INFO_MESSAGE;
                grounded = false;
                aiAddedNote = "Bạn có thể bật tùy chọn tham khảo kiến thức ngoài để AI giải thích mở rộng.";
            } else {
                explanation = trimmed;
                grounded = !matchedChunks.isEmpty();
            }
        } else {
            Matcher markerMatcher = EXTERNAL_NOTE_MARKER_PATTERN.matcher(trimmed);
            if (markerMatcher.find()) {
                String mainPart = trimmed.substring(0, markerMatcher.start()).trim();
                String extraPart = trimmed.substring(markerMatcher.end()).trim();
                aiAddedNote = StringUtils.hasText(extraPart) ? EXTERNAL_NOTE_PREFIX + " " + extraPart : null;
                boolean hasEvidence = !matchedChunks.isEmpty()
                        && StringUtils.hasText(mainPart)
                        && !isNotEnoughInfoText(mainPart);
                explanation = StringUtils.hasText(mainPart) ? mainPart : NOT_ENOUGH_INFO_MESSAGE;
                grounded = hasEvidence;
            } else if (matchedChunks.isEmpty()) {
                explanation = NOT_ENOUGH_INFO_MESSAGE;
                grounded = false;
                aiAddedNote = EXTERNAL_NOTE_PREFIX + " " + trimmed;
            } else {
                grounded = !isNotEnoughInfoText(trimmed);
                explanation = trimmed;
            }
        }

        List<Map<String, Object>> sources = grounded
                ? matchedChunks.stream().map(this::toSourceMap).toList()
                : List.of();

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("concept", concept);
        output.put("explanation", explanation);
        output.put("grounded", grounded);
        output.put("sources", sources);
        output.put("aiAddedNote", StringUtils.hasText(aiAddedNote) ? aiAddedNote : null);
        output.put("model", modelName);
        output.put("promptVersion", PROMPT_VERSION_EXPLAIN);
        return output;
    }

    private boolean isNotEnoughInfoText(String text) {
        if (!StringUtils.hasText(text)) {
            return true;
        }
        String normalized = text.trim().replaceAll("[.。!]+$", "").toLowerCase(Locale.ROOT);
        return normalized.equals(NOT_ENOUGH_INFO_MESSAGE.toLowerCase(Locale.ROOT));
    }

    private static final class TextDeltaFlusher {
        private final java.util.function.Consumer<String> sink;
        private final long flushIntervalNanos;
        private final int flushCharsThreshold;
        private final StringBuilder buffer = new StringBuilder();
        private long lastFlushNanos = 0L;

        TextDeltaFlusher(java.util.function.Consumer<String> sink, long flushIntervalMs, int flushCharsThreshold) {
            this.sink = sink;
            this.flushIntervalNanos = TimeUnit.MILLISECONDS.toNanos(Math.max(0L, flushIntervalMs));
            this.flushCharsThreshold = Math.max(1, flushCharsThreshold);
        }

        synchronized void append(String delta) {
            if (delta == null || delta.isEmpty()) {
                return;
            }
            buffer.append(delta);
            long now = System.nanoTime();
            if (lastFlushNanos == 0L
                    || buffer.length() >= flushCharsThreshold
                    || (now - lastFlushNanos) >= flushIntervalNanos) {
                flushLocked(now);
            }
        }

        synchronized void flush() {
            if (!buffer.isEmpty()) {
                flushLocked(System.nanoTime());
            }
        }

        private void flushLocked(long now) {
            String text = buffer.toString();
            buffer.setLength(0);
            lastFlushNanos = now;
            if (!text.isEmpty()) {
                sink.accept(text);
            }
        }
    }

    private Map<String, Object> parseExplainOutput(
            String rawJson,
            String concept,
            List<ChunkCandidate> promptChunks,
            boolean allowExternal,
            String modelName) {
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            boolean grounded = root.path("grounded").asBoolean(true);
            String explanation = root.path("explanation").asText("").trim();
            String aiAddedNote = root.has("aiAddedNote") && !root.get("aiAddedNote").isNull()
                    ? root.get("aiAddedNote").asText("").trim()
                    : null;

            if (!StringUtils.hasText(explanation)) {
                explanation = NOT_ENOUGH_INFO_MESSAGE;
                grounded = false;
            }
            if (!grounded && !allowExternal) {
                explanation = NOT_ENOUGH_INFO_MESSAGE;
            }

            Map<Long, ChunkCandidate> byId = promptChunks.stream()
                    .collect(Collectors.toMap(ChunkCandidate::chunkId, c -> c, (a, b) -> a));

            List<Map<String, Object>> sources = new ArrayList<>();
            if (grounded) {
                JsonNode cited = root.path("citedChunkIds");
                if (cited.isArray()) {
                    for (JsonNode idNode : cited) {
                        if (idNode.canConvertToLong()) {
                            ChunkCandidate candidate = byId.get(idNode.asLong());
                            if (candidate != null) {
                                sources.add(toSourceMap(candidate));
                            }
                        }
                    }
                }
                if (sources.isEmpty() && !promptChunks.isEmpty()) {
                    sources.add(toSourceMap(promptChunks.get(0)));
                }
            }

            Map<String, Object> output = new LinkedHashMap<>();
            output.put("concept", concept);
            output.put("explanation", explanation);
            output.put("grounded", grounded);
            output.put("sources", sources);
            output.put("aiAddedNote", StringUtils.hasText(aiAddedNote) ? aiAddedNote : null);
            output.put("model", modelName);
            output.put("promptVersion", PROMPT_VERSION_EXPLAIN);
            return output;
        } catch (Exception ex) {
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Không thể phân tích kết quả giải thích từ AI.");
        }
    }

    private Map<String, Object> toSourceMap(ChunkCandidate candidate) {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("materialId", candidate.materialId());
        source.put("fileName", candidate.fileName());
        source.put("page", candidate.pageFrom());
        source.put("chunkId", candidate.chunkId());
        return source;
    }

    private String buildSummarySinglePassContext(List<ChunkCandidate> chunks) {
        StringBuilder sb = new StringBuilder();
        for (ChunkCandidate chunk : chunks) {
            String pageLabel = chunk.pageFrom() != null ? " (Trang " + chunk.pageFrom() + ")" : "";
            sb.append("[Phần ").append(chunk.chunkIndex() + 1).append(pageLabel).append("]\n")
                    .append(chunk.content()).append("\n\n");
        }
        return sb.toString();
    }

    private String formatGroundedChunks(List<ChunkCandidate> chunks) {
        StringBuilder sb = new StringBuilder();
        for (ChunkCandidate chunk : chunks) {
            sb.append(String.format(
                    "[chunkId=%d | materialId=%d | file=%s | page=%s]\n%s\n\n",
                    chunk.chunkId(),
                    chunk.materialId(),
                    chunk.fileName(),
                    chunk.pageFrom() != null ? chunk.pageFrom() : "N/A",
                    chunk.content()
            ));
        }
        return sb.toString();
    }

    private String formatChunksWithIds(List<ChunkCandidate> chunks) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            ChunkCandidate chunk = chunks.get(i);
            String block = String.format(
                    "[chunkId=%d | page=%s]\n%s\n\n",
                    chunk.chunkId(),
                    chunk.pageFrom() != null ? chunk.pageFrom() : "N/A",
                    chunk.content()
            );
            if (i > 0 && sb.length() + block.length() > MAX_CONTEXT_CHARS) {
                break;
            }
            sb.append(block);
        }
        return sb.toString();
    }

    private Long asLong(Object val) {
        if (val instanceof Number number) {
            return number.longValue();
        }
        if (val instanceof String str && StringUtils.hasText(str)) {
            return Long.parseLong(str.trim());
        }
        return null;
    }

    private Integer asInteger(Object val, int defaultValue) {
        if (val instanceof Number number) {
            return number.intValue();
        }
        if (val instanceof String str && StringUtils.hasText(str)) {
            return Integer.parseInt(str.trim());
        }
        return defaultValue;
    }

    private String asString(Object val) {
        return val != null ? String.valueOf(val) : null;
    }

    private boolean asBoolean(Object val) {
        if (val instanceof Boolean b) {
            return b;
        }
        if (val instanceof String s) {
            return Boolean.parseBoolean(s);
        }
        return false;
    }

    private List<Long> asLongList(Object val) {
        if (!(val instanceof List<?> list)) {
            return List.of();
        }
        List<Long> result = new ArrayList<>();
        for (Object item : list) {
            Long id = asLong(item);
            if (id != null) {
                result.add(id);
            }
        }
        return result;
    }

    private <E extends Enum<E>> E parseEnum(Object val, Class<E> enumType, E fallback) {
        if (val == null) {
            return fallback;
        }
        try {
            return Enum.valueOf(enumType, String.valueOf(val).trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    @FunctionalInterface
    private interface BatchGenerator<T> {
        List<T> generate(int batchNumber, int count, List<ChunkCandidate> chunks, String focusHint);
    }

    @FunctionalInterface
    private interface TopUpGenerator<T> {
        List<T> generateMissing(int missingCount, List<T> existingItems);
    }

    private record BatchOutcome<T>(List<T> items, Throwable error) {
    }

    private static final class JobTelemetry {
        final long startNs = System.nanoTime();
        String model = "none";
        boolean cacheHit = false;
        long dbReadMs = 0L;
        long embeddingMs = 0L;
        long geminiTotalMs = 0L;
        long dbWriteMs = 0L;
        final AtomicInteger promptTokens = new AtomicInteger(0);
        final AtomicInteger outputTokens = new AtomicInteger(0);
        final AtomicInteger thoughtsTokens = new AtomicInteger(0);
        final AtomicInteger cachedTokens = new AtomicInteger(0);

        void addUsage(TokenUsage usage) {
            if (usage == null) {
                return;
            }
            promptTokens.addAndGet(Math.max(0, usage.promptTokens()));
            outputTokens.addAndGet(Math.max(0, usage.outputTokens()));
            thoughtsTokens.addAndGet(Math.max(0, usage.thoughtsTokens()));
            cachedTokens.addAndGet(Math.max(0, usage.cachedTokens()));
        }

        TokenUsage snapshotUsage() {
            return new TokenUsage(
                    promptTokens.get(),
                    outputTokens.get(),
                    thoughtsTokens.get(),
                    cachedTokens.get()
            );
        }
    }
}
