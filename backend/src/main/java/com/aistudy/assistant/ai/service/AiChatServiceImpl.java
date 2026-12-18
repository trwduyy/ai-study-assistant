package com.aistudy.assistant.ai.service;

import com.aistudy.assistant.admin.service.AiQuotaService;
import com.aistudy.assistant.ai.dto.AiChatAnswerResponse;
import com.aistudy.assistant.ai.dto.AiChatDetailResponse;
import com.aistudy.assistant.ai.dto.AiChatMessageDto;
import com.aistudy.assistant.ai.dto.AiChatResponse;
import com.aistudy.assistant.ai.dto.AiSourceCitationResponse;
import com.aistudy.assistant.ai.dto.CreateAiChatRequest;
import com.aistudy.assistant.ai.dto.SendAiChatMessageRequest;
import com.aistudy.assistant.ai.entity.AiChat;
import com.aistudy.assistant.ai.entity.AiChatMessage;
import com.aistudy.assistant.ai.entity.AiMessageRole;
import com.aistudy.assistant.ai.entity.AiMessageSource;
import com.aistudy.assistant.ai.integration.GeminiClientService;
import com.aistudy.assistant.ai.integration.GeminiClientService.GeminiGenerationResult;
import com.aistudy.assistant.ai.integration.GeminiClientService.GeminiTask;
import com.aistudy.assistant.ai.integration.GeminiClientService.TokenUsage;
import com.aistudy.assistant.ai.mapper.AiMapper;
import com.aistudy.assistant.ai.repository.AiChatMessageRepository;
import com.aistudy.assistant.ai.repository.AiChatRepository;
import com.aistudy.assistant.ai.repository.AiMessageSourceRepository;
import com.aistudy.assistant.ai.service.AiChatTxService.ChatHistoryTurn;
import com.aistudy.assistant.ai.service.AiChatTxService.LoadedChatContext;
import com.aistudy.assistant.ai.service.AiChatTxService.SavedUserTurn;
import com.aistudy.assistant.ai.service.ChunkGroundingService.ChunkCandidate;
import com.aistudy.assistant.ai.service.ChunkRetrieverService.QueryEmbeddingOutcome;
import com.aistudy.assistant.ai.service.ChunkRetrieverService.RetrievalResult;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.common.filter.TraceIdFilter;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.SecurityUtils;
import com.aistudy.assistant.learning.entity.Course;
import com.aistudy.assistant.learning.repository.CourseRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
public class AiChatServiceImpl implements AiChatService {

    public static final String NOT_ENOUGH_INFO_ANSWER = "Tài liệu hiện tại chưa có thông tin để kết luận";
    public static final String PROMPT_VERSION_CHAT = "grounded-chat-v2.0";
    private static final String EXTERNAL_NOTE_PREFIX = "Phần giải thích thêm của AI:";
    private static final Pattern EXTERNAL_NOTE_MARKER_PATTERN =
            Pattern.compile("(?i)Phần\\s+giải\\s+thích\\s+thêm\\s+của\\s+AI\\s*:");
    private static final long SSE_STREAM_TIMEOUT_MS = 120_000L;
    private static final int DEFAULT_TOP_K_CHUNKS = 5;
    private static final int DEFAULT_MAX_CONTEXT_CHARS = 10000;
    private static final int DEFAULT_MAX_HISTORY_CHARS = 1600;
    private static final int MAX_SINGLE_HISTORY_TURN_CHARS = 400;

    private final AiChatRepository aiChatRepository;
    private final AiChatMessageRepository aiChatMessageRepository;
    private final AiMessageSourceRepository aiMessageSourceRepository;
    private final UserRepository userRepository;
    private final CourseRepository courseRepository;
    private final AiChatTxService aiChatTxService;
    private final ChunkRetrieverService chunkRetrieverService;
    private final GeminiClientService geminiClientService;
    private final AiMapper aiMapper;
    private final ObjectMapper objectMapper;
    private final AiQuotaService aiQuotaService;
    private final Executor ragExecutor;
    private final int topKChunks;
    private final int maxContextChars;
    private final int maxHistoryChars;

    @Autowired
    public AiChatServiceImpl(
            AiChatRepository aiChatRepository,
            AiChatMessageRepository aiChatMessageRepository,
            AiMessageSourceRepository aiMessageSourceRepository,
            UserRepository userRepository,
            CourseRepository courseRepository,
            AiChatTxService aiChatTxService,
            ChunkRetrieverService chunkRetrieverService,
            GeminiClientService geminiClientService,
            AiMapper aiMapper,
            ObjectMapper objectMapper,
            AiQuotaService aiQuotaService,
            @Qualifier("ragExecutor") Executor ragExecutor,
            @Value("${app.rag.top-k:5}") int topKChunks,
            @Value("${app.rag.max-context-chars:10000}") int maxContextChars,
            @Value("${app.rag.max-history-chars:1600}") int maxHistoryChars) {
        this.aiChatRepository = aiChatRepository;
        this.aiChatMessageRepository = aiChatMessageRepository;
        this.aiMessageSourceRepository = aiMessageSourceRepository;
        this.userRepository = userRepository;
        this.courseRepository = courseRepository;
        this.aiChatTxService = aiChatTxService;
        this.chunkRetrieverService = chunkRetrieverService;
        this.geminiClientService = geminiClientService;
        this.aiMapper = aiMapper;
        this.objectMapper = objectMapper;
        this.aiQuotaService = aiQuotaService;
        this.ragExecutor = ragExecutor != null ? ragExecutor : ForkJoinPool.commonPool();
        this.topKChunks = Math.min(Math.max(topKChunks, 1), 10);
        this.maxContextChars = Math.max(maxContextChars, 2000);
        this.maxHistoryChars = Math.max(maxHistoryChars, 400);
    }

    AiChatServiceImpl(
            AiChatRepository aiChatRepository,
            AiChatMessageRepository aiChatMessageRepository,
            AiMessageSourceRepository aiMessageSourceRepository,
            UserRepository userRepository,
            CourseRepository courseRepository,
            AiChatTxService aiChatTxService,
            ChunkRetrieverService chunkRetrieverService,
            GeminiClientService geminiClientService,
            AiMapper aiMapper,
            ObjectMapper objectMapper,
            AiQuotaService aiQuotaService) {
        this(
                aiChatRepository,
                aiChatMessageRepository,
                aiMessageSourceRepository,
                userRepository,
                courseRepository,
                aiChatTxService,
                chunkRetrieverService,
                geminiClientService,
                aiMapper,
                objectMapper,
                aiQuotaService,
                ForkJoinPool.commonPool(),
                DEFAULT_TOP_K_CHUNKS,
                DEFAULT_MAX_CONTEXT_CHARS,
                DEFAULT_MAX_HISTORY_CHARS
        );
    }

    @Override
    @Transactional
    public AiChatResponse createChat(CreateAiChatRequest request) {
        Long userId = SecurityUtils.currentUserId();
        User user = userRepository.getReferenceById(userId);

        Course course = null;
        if (request.courseId() != null) {
            course = courseRepository.findByIdAndDeletedAtIsNull(request.courseId())
                    .orElseThrow(() -> new AppException(ErrorCode.COURSE_NOT_FOUND));
            if (!course.getOwner().getId().equals(userId)) {
                throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
            }
        }

        AiChat chat = AiChat.builder()
                .user(user)
                .course(course)
                .title(request.title().trim())
                .build();
        chat = aiChatRepository.save(chat);
        return aiMapper.toChatResponse(chat);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AiChatResponse> listChats(Long courseId, Pageable pageable) {
        Long userId = SecurityUtils.currentUserId();
        return aiChatRepository.findProjectedByUserId(userId, courseId, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public ChatDetailSlice getChatDetail(Long chatId, Long cursor, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 100);
        AiChat chat = requireOwnedChat(chatId);

        List<AiChatMessage> fetched = aiChatMessageRepository.findRecentMessages(
                chatId,
                cursor,
                PageRequest.of(0, safeLimit + 1)
        );
        boolean hasMore = fetched.size() > safeLimit;
        List<AiChatMessage> pageSlice = hasMore
                ? new ArrayList<>(fetched.subList(0, safeLimit))
                : new ArrayList<>(fetched);
        Long nextCursor = hasMore ? pageSlice.get(pageSlice.size() - 1).getId() : null;

        Collections.reverse(pageSlice);

        Map<Long, List<AiMessageSource>> sourcesByMessageId = Map.of();
        if (!pageSlice.isEmpty()) {
            List<Long> messageIds = pageSlice.stream().map(AiChatMessage::getId).toList();
            sourcesByMessageId = aiMessageSourceRepository.findWithMaterialByMessageIdIn(messageIds).stream()
                    .collect(Collectors.groupingBy(ms -> ms.getMessage().getId()));
        }

        Map<Long, List<AiMessageSource>> finalSourcesMap = sourcesByMessageId;
        List<AiChatMessageDto> messageDtos = pageSlice.stream()
                .map(msg -> aiMapper.toMessageDto(msg, finalSourcesMap.getOrDefault(msg.getId(), List.of())))
                .toList();

        return new ChatDetailSlice(
                new AiChatDetailResponse(
                        chat.getId(),
                        chat.getCourse() != null ? chat.getCourse().getId() : null,
                        chat.getTitle(),
                        messageDtos
                ),
                safeLimit,
                nextCursor
        );
    }

    @Override
    @Transactional
    public void deleteChat(Long chatId) {
        AiChat chat = requireOwnedChat(chatId);
        aiChatRepository.delete(chat);
    }

    @Override
    public AiChatAnswerResponse sendMessage(Long chatId, SendAiChatMessageRequest request) {
        PreparedTurnContext ctx = prepareTurnAndRetrieve(chatId, request);

        if (ctx.topChunks().isEmpty() && !ctx.allowExternal()) {
            long dbWrite2StartNs = System.nanoTime();
            AiChatAnswerResponse response = aiChatTxService.saveAssistantTurn(
                    chatId,
                    NOT_ENOUGH_INFO_ANSWER,
                    false,
                    List.of(),
                    "Bạn có thể bật tùy chọn tham khảo kiến thức ngoài để AI giải thích mở rộng.",
                    ctx.chatModel(),
                    PROMPT_VERSION_CHAT
            );
            long dbWrite2Ms = AiTelemetryLogger.elapsedMs(dbWrite2StartNs);
            AiTelemetryLogger.log(
                    log,
                    ctx.traceId(),
                    "CHAT",
                    ctx.chatModel(),
                    ctx.cacheHit(),
                    ctx.dbReadMs(),
                    ctx.embeddingMs(),
                    0L,
                    ctx.dbWrite1Ms() + dbWrite2Ms,
                    AiTelemetryLogger.elapsedMs(ctx.totalStartNs()),
                    TokenUsage.EMPTY
            );
            return response;
        }

        List<ChunkCandidate> promptChunks = ctx.topChunks().isEmpty()
                ? ctx.chatContext().candidateChunks().stream().limit(3).toList()
                : ctx.topChunks();
        Long fallbackChunkId = promptChunks.isEmpty() ? null : promptChunks.get(0).chunkId();

        long geminiStartNs = System.nanoTime();
        GeminiGenerationResult genResult = callGeminiStructuredJson(
                ctx.chatModel(),
                buildChatSystemPrompt(ctx.allowExternal()),
                buildChatUserPrompt(ctx.question(), ctx.allowExternal(), ctx.chatContext().recentHistory(), promptChunks),
                buildChatResponseSchema()
        );
        long geminiTotalMs = AiTelemetryLogger.elapsedMs(geminiStartNs);

        ParsedChatOutput parsed = parseChatResponse(genResult.content(), promptChunks, fallbackChunkId, ctx.allowExternal());
        long dbWrite2StartNs = System.nanoTime();
        AiChatAnswerResponse response = aiChatTxService.saveAssistantTurn(
                chatId,
                parsed.answer(),
                parsed.grounded(),
                parsed.citedChunks(),
                parsed.aiAddedNote(),
                ctx.chatModel(),
                PROMPT_VERSION_CHAT
        );
        long dbWrite2Ms = AiTelemetryLogger.elapsedMs(dbWrite2StartNs);

        AiTelemetryLogger.log(
                log,
                ctx.traceId(),
                "CHAT",
                ctx.chatModel(),
                ctx.cacheHit(),
                ctx.dbReadMs(),
                ctx.embeddingMs(),
                geminiTotalMs,
                ctx.dbWrite1Ms() + dbWrite2Ms,
                AiTelemetryLogger.elapsedMs(ctx.totalStartNs()),
                genResult.usage()
        );
        return response;
    }

    @Override
    public SseEmitter streamMessage(Long chatId, SendAiChatMessageRequest request) {
        PreparedTurnContext ctx = prepareTurnAndRetrieve(chatId, request);
        SseEmitter emitter = new SseEmitter(SSE_STREAM_TIMEOUT_MS);
        AtomicBoolean disconnected = new AtomicBoolean(false);
        emitter.onCompletion(() -> disconnected.set(true));
        emitter.onTimeout(() -> {
            disconnected.set(true);
            emitter.complete();
        });
        emitter.onError(ex -> disconnected.set(true));

        ChatStreamSink sink = new SseEmitterChatStreamSink(emitter, disconnected);
        CompletableFuture.runAsync(() -> executeStreamTurn(chatId, ctx, sink), ragExecutor);
        return emitter;
    }

    void streamMessageWithSink(Long chatId, SendAiChatMessageRequest request, ChatStreamSink sink) {
        PreparedTurnContext ctx = prepareTurnAndRetrieve(chatId, request);
        executeStreamTurn(chatId, ctx, sink);
    }

    private PreparedTurnContext prepareTurnAndRetrieve(Long chatId, SendAiChatMessageRequest request) {
        long totalStartNs = System.nanoTime();
        String traceId = TraceIdFilter.currentTraceId();
        Long userId = SecurityUtils.currentUserId();
        aiQuotaService.checkAndEnforceDailyQuota(userId);
        String question = request.content().trim();
        boolean allowExternal = Boolean.TRUE.equals(request.allowExternalKnowledge());

        long dbWrite1StartNs = System.nanoTime();
        SavedUserTurn savedTurn = aiChatTxService.saveUserTurnAndResolveMaterials(
                chatId,
                userId,
                question,
                request.materialIds()
        );
        long dbWrite1Ms = AiTelemetryLogger.elapsedMs(dbWrite1StartNs);

        boolean hasTargetMaterials = savedTurn.targetMaterialIds() != null && !savedTurn.targetMaterialIds().isEmpty();

        // Parallelize query embedding HTTP call and DB/cache chat context loading outside @Transactional.
        CompletableFuture<QueryEmbeddingOutcome> embedFuture = hasTargetMaterials
                ? CompletableFuture.supplyAsync(() -> chunkRetrieverService.prepareQueryEmbedding(question), ragExecutor)
                : CompletableFuture.completedFuture(QueryEmbeddingOutcome.empty());
        CompletableFuture<LoadedChatContext> contextFuture = CompletableFuture.supplyAsync(
                () -> aiChatTxService.loadChatContext(chatId, savedTurn.userMessageId(), savedTurn.targetMaterialIds()),
                ragExecutor
        );

        QueryEmbeddingOutcome embedOutcome;
        LoadedChatContext chatContext;
        try {
            CompletableFuture.allOf(embedFuture, contextFuture).join();
            embedOutcome = embedFuture.join();
            chatContext = contextFuture.join();
        } catch (CompletionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof AppException ae) {
                throw ae;
            }
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Không thể chuẩn bị ngữ cảnh hội thoại AI.");
        }

        RetrievalResult retrieval = chunkRetrieverService.retrieveRelevantChunksWithStats(
                question,
                chatContext.candidateChunks(),
                topKChunks,
                embedOutcome
        );

        boolean cacheHit = chatContext.chunkCacheHit() || retrieval.anyCacheHit();
        long dbReadMs = chatContext.dbReadMs() + retrieval.dbReadMs();
        long embeddingMs = retrieval.embeddingMs();
        String chatModel = resolveFastModel();

        return new PreparedTurnContext(
                totalStartNs,
                traceId,
                question,
                allowExternal,
                chatModel,
                chatContext,
                retrieval.chunks(),
                dbWrite1Ms,
                dbReadMs,
                embeddingMs,
                cacheHit
        );
    }

    private void executeStreamTurn(Long chatId, PreparedTurnContext ctx, ChatStreamSink sink) {
        long geminiTotalMs = 0L;
        long dbWrite2Ms = 0L;
        TokenUsage usage = TokenUsage.EMPTY;

        try {
            if (sink.isDisconnected()) {
                return;
            }
            if (ctx.topChunks().isEmpty() && !ctx.allowExternal()) {
                sink.onSources(false, List.of());
                sink.onDelta(NOT_ENOUGH_INFO_ANSWER);

                long dbWrite2StartNs = System.nanoTime();
                AiChatAnswerResponse response = aiChatTxService.saveAssistantTurn(
                        chatId,
                        NOT_ENOUGH_INFO_ANSWER,
                        false,
                        List.of(),
                        "Bạn có thể bật tùy chọn tham khảo kiến thức ngoài để AI giải thích mở rộng.",
                        ctx.chatModel(),
                        PROMPT_VERSION_CHAT
                );
                dbWrite2Ms = AiTelemetryLogger.elapsedMs(dbWrite2StartNs);
                sink.onDone(response);
                sink.complete();
                return;
            }

            List<AiSourceCitationResponse> initialSources = ctx.topChunks().stream()
                    .map(c -> new AiSourceCitationResponse(c.materialId(), c.fileName(), c.pageFrom(), c.chunkId()))
                    .toList();
            sink.onSources(!ctx.topChunks().isEmpty(), initialSources);

            List<ChunkCandidate> promptChunks = ctx.topChunks().isEmpty()
                    ? ctx.chatContext().candidateChunks().stream().limit(3).toList()
                    : ctx.topChunks();

            String systemPrompt = buildStreamChatSystemPrompt(ctx.allowExternal(), !ctx.topChunks().isEmpty());
            String userPrompt = buildChatUserPrompt(
                    ctx.question(),
                    ctx.allowExternal(),
                    ctx.chatContext().recentHistory(),
                    promptChunks
            );

            long geminiStartNs = System.nanoTime();
            GeminiGenerationResult genResult;
            try {
                genResult = geminiClientService.streamGenerateText(
                        GeminiTask.CHAT,
                        ctx.chatModel(),
                        systemPrompt,
                        userPrompt,
                        delta -> sink.onDelta(delta),
                        sink::isDisconnected
                );
            } finally {
                geminiTotalMs = AiTelemetryLogger.elapsedMs(geminiStartNs);
            }

            if (sink.isDisconnected()) {
                return;
            }
            usage = genResult != null && genResult.usage() != null ? genResult.usage() : TokenUsage.EMPTY;
            String rawText = genResult != null ? genResult.content() : "";
            ParsedChatOutput parsed = parseStreamedChatOutput(rawText, ctx.topChunks(), ctx.allowExternal());

            long dbWrite2StartNs = System.nanoTime();
            AiChatAnswerResponse savedResponse = aiChatTxService.saveAssistantTurn(
                    chatId,
                    parsed.answer(),
                    parsed.grounded(),
                    parsed.citedChunks(),
                    parsed.aiAddedNote(),
                    ctx.chatModel(),
                    PROMPT_VERSION_CHAT
            );
            dbWrite2Ms = AiTelemetryLogger.elapsedMs(dbWrite2StartNs);

            sink.onDone(savedResponse);
            sink.complete();
        } catch (AppException ex) {
            log.warn("SSE chat stream failed for chatId={} with {}: {}", chatId, ex.getErrorCode().name(), ex.getMessage());
            if (!sink.isDisconnected()) {
                sink.onError(ex.getErrorCode().name(), ex.getMessage(), ex.getErrorCode().getStatus().value());
                sink.complete();
            }
        } catch (Exception ex) {
            log.error("Unexpected SSE chat stream error for chatId={}: {}", chatId, ex.getMessage(), ex);
            if (!sink.isDisconnected()) {
                sink.onError(
                        ErrorCode.AI_PROVIDER_ERROR.name(),
                        "Không thể kết nối hoặc nhận phản hồi từ AI.",
                        ErrorCode.AI_PROVIDER_ERROR.getStatus().value()
                );
                sink.complete();
            }
        } finally {
            AiTelemetryLogger.log(
                    log,
                    ctx.traceId(),
                    "CHAT_STREAM",
                    ctx.chatModel(),
                    ctx.cacheHit(),
                    ctx.dbReadMs(),
                    ctx.embeddingMs(),
                    geminiTotalMs,
                    ctx.dbWrite1Ms() + dbWrite2Ms,
                    AiTelemetryLogger.elapsedMs(ctx.totalStartNs()),
                    usage
            );
        }
    }

    private ParsedChatOutput parseStreamedChatOutput(
            String rawText,
            List<ChunkCandidate> topChunks,
            boolean allowExternal) {
        String trimmed = rawText != null ? rawText.trim() : "";
        if (!StringUtils.hasText(trimmed)) {
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "AI trả về câu trả lời rỗng.");
        }

        if (!allowExternal) {
            if (isNotEnoughInfoText(trimmed)) {
                return new ParsedChatOutput(
                        NOT_ENOUGH_INFO_ANSWER,
                        false,
                        List.of(),
                        "Bạn có thể bật tùy chọn tham khảo kiến thức ngoài để AI giải thích mở rộng."
                );
            }
            return new ParsedChatOutput(
                    trimmed,
                    !topChunks.isEmpty(),
                    topChunks,
                    null
            );
        }

        Matcher markerMatcher = EXTERNAL_NOTE_MARKER_PATTERN.matcher(trimmed);
        if (markerMatcher.find()) {
            String mainPart = trimmed.substring(0, markerMatcher.start()).trim();
            String extraPart = trimmed.substring(markerMatcher.end()).trim();
            String aiAddedNote = StringUtils.hasText(extraPart) ? EXTERNAL_NOTE_PREFIX + " " + extraPart : null;

            boolean hasEvidence = !topChunks.isEmpty() && StringUtils.hasText(mainPart) && !isNotEnoughInfoText(mainPart);
            String answer = StringUtils.hasText(mainPart) ? mainPart : NOT_ENOUGH_INFO_ANSWER;
            return new ParsedChatOutput(
                    answer,
                    hasEvidence,
                    hasEvidence ? topChunks : List.of(),
                    aiAddedNote
            );
        }

        if (topChunks.isEmpty()) {
            return new ParsedChatOutput(
                    NOT_ENOUGH_INFO_ANSWER,
                    false,
                    List.of(),
                    EXTERNAL_NOTE_PREFIX + " " + trimmed
            );
        }

        boolean grounded = !isNotEnoughInfoText(trimmed);
        return new ParsedChatOutput(
                trimmed,
                grounded,
                grounded ? topChunks : List.of(),
                null
        );
    }

    private boolean isNotEnoughInfoText(String text) {
        if (!StringUtils.hasText(text)) {
            return true;
        }
        String normalized = text.trim().replaceAll("[.。!]+$", "").toLowerCase(Locale.ROOT);
        return normalized.equals(NOT_ENOUGH_INFO_ANSWER.toLowerCase(Locale.ROOT));
    }

    private String buildStreamChatSystemPrompt(boolean allowExternal, boolean hasMatchedChunks) {
        if (!allowExternal) {
            return "Trợ lý học tập AI. Trả lời súc tích bằng tiếng Việt phổ thông (Markdown rõ ràng, KHÔNG bọc JSON).\n"
                    + "- Chỉ trả lời thông tin được chứng minh từ các đoạn tài liệu đính kèm.\n"
                    + "- Nếu tài liệu không có thông tin để kết luận câu hỏi, chỉ trả về đúng một câu: \""
                    + NOT_ENOUGH_INFO_ANSWER + "\".";
        }
        if (!hasMatchedChunks) {
            return "Trợ lý học tập AI. Trả lời bằng tiếng Việt phổ thông (Markdown rõ ràng, KHÔNG bọc JSON).\n"
                    + "- Tài liệu hiện tại chưa có thông tin trực tiếp về câu hỏi này.\n"
                    + "- Dòng đầu tiên ghi: \"" + NOT_ENOUGH_INFO_ANSWER + "\".\n"
                    + "- Sau đó xuống 2 dòng và giải thích thêm kiến thức mở rộng bắt đầu bằng tiền tố chính xác: \""
                    + EXTERNAL_NOTE_PREFIX + " \".";
        }
        return "Trợ lý học tập AI. Trả lời súc tích bằng tiếng Việt phổ thông (Markdown rõ ràng, KHÔNG bọc JSON).\n"
                + "- Ưu tiên trả lời phần nội dung có trong tài liệu trước.\n"
                + "- Nếu cần bổ sung kiến thức ngoài tài liệu, tách xuống 2 dòng ở cuối bắt đầu bằng tiền tố chính xác: \""
                + EXTERNAL_NOTE_PREFIX + " \".";
    }

    private String resolveFastModel() {
        String fast = geminiClientService.getFastModel();
        return StringUtils.hasText(fast) ? fast : geminiClientService.getModel();
    }

    private GeminiGenerationResult callGeminiStructuredJson(
            String targetModel,
            String systemPrompt,
            String userPrompt,
            Map<String, Object> schema) {
        return geminiClientService.generateStructuredJsonWithMetadata(
                GeminiTask.CHAT,
                targetModel,
                systemPrompt,
                userPrompt,
                schema
        );
    }

    private ParsedChatOutput parseChatResponse(
            String rawJson,
            List<ChunkCandidate> promptChunks,
            Long fallbackChunkId,
            boolean allowExternal) {
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            boolean grounded = root.path("grounded").asBoolean(!promptChunks.isEmpty());
            String answer = root.path("answer").asText("").trim();
            String aiAddedNote = root.has("aiAddedNote") && !root.get("aiAddedNote").isNull()
                    ? root.get("aiAddedNote").asText("").trim()
                    : null;

            if (!StringUtils.hasText(answer)) {
                throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "AI trả về câu trả lời rỗng.");
            }

            if (!grounded && !allowExternal) {
                answer = NOT_ENOUGH_INFO_ANSWER;
            }

            List<ChunkCandidate> citedChunks = new ArrayList<>();
            if (grounded && !promptChunks.isEmpty()) {
                Map<Long, ChunkCandidate> byId = promptChunks.stream()
                        .collect(Collectors.toMap(ChunkCandidate::chunkId, c -> c, (a, b) -> a));
                Set<Long> selectedIds = new LinkedHashSet<>();

                JsonNode citedNode = root.path("citedChunkIds");
                if (citedNode.isArray()) {
                    for (JsonNode item : citedNode) {
                        if (item.canConvertToLong() && byId.containsKey(item.asLong())) {
                            selectedIds.add(item.asLong());
                        }
                    }
                }
                if (selectedIds.isEmpty() && fallbackChunkId != null && byId.containsKey(fallbackChunkId)) {
                    selectedIds.add(fallbackChunkId);
                } else if (selectedIds.isEmpty()) {
                    selectedIds.add(promptChunks.get(0).chunkId());
                }
                for (Long id : selectedIds) {
                    citedChunks.add(byId.get(id));
                }
            }

            if (citedChunks.isEmpty() && !allowExternal) {
                grounded = false;
                answer = NOT_ENOUGH_INFO_ANSWER;
            }

            if (!StringUtils.hasText(aiAddedNote)) {
                aiAddedNote = null;
            }

            return new ParsedChatOutput(answer, grounded, citedChunks, aiAddedNote);
        } catch (AppException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Failed to parse grounded chat JSON: {}", ex.getMessage());
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Không thể đọc phản hồi JSON từ dịch vụ AI.");
        }
    }

    private String buildChatSystemPrompt(boolean allowExternal) {
        String externalRule = allowExternal
                ? "Nếu cần mở rộng ngoài tài liệu, đặt toàn bộ phần mở rộng vào `aiAddedNote` với tiền tố \"Phần giải thích thêm của AI: \"."
                : "Không suy diễn ngoài tài liệu. Nếu thiếu thông tin để kết luận, đặt grounded=false, citedChunkIds=[] và answer=\""
                        + NOT_ENOUGH_INFO_ANSWER + "\".";

        return "Trợ lý học tập AI. Trả lời súc tích bằng tiếng Việt phổ thông theo JSON schema.\n"
                + "- `answer`: chỉ nêu nội dung được chứng minh từ tài liệu.\n"
                + "- `citedChunkIds`: danh sách `chunkId` đã dùng.\n"
                + "- " + externalRule;
    }

    private String buildChatUserPrompt(
            String question,
            boolean allowExternal,
            List<ChatHistoryTurn> history,
            List<ChunkCandidate> chunks) {
        StringBuilder sb = new StringBuilder();
        sb.append("Tài liệu tham chiếu:\n");
        if (chunks.isEmpty()) {
            sb.append("(Không có đoạn tài liệu phù hợp)\n\n");
        } else {
            List<ChunkCandidate> orderedChunks = chunks.stream()
                    .sorted(Comparator.comparing(ChunkCandidate::materialId, Comparator.nullsLast(Comparator.naturalOrder()))
                            .thenComparingInt(ChunkCandidate::chunkIndex))
                    .toList();
            int contextChars = 0;
            for (int i = 0; i < orderedChunks.size(); i++) {
                ChunkCandidate chunk = orderedChunks.get(i);
                String block = String.format(
                        "[chunkId=%d | materialId=%d | file=%s | page=%s]\n%s\n\n",
                        chunk.chunkId(),
                        chunk.materialId(),
                        chunk.fileName(),
                        chunk.pageFrom() != null ? chunk.pageFrom() : "N/A",
                        chunk.content()
                );
                if (i > 0 && contextChars + block.length() > maxContextChars) {
                    break;
                }
                sb.append(block);
                contextChars += block.length();
            }
        }

        if (history != null && !history.isEmpty()) {
            List<String> selectedHistoryLines = new ArrayList<>();
            int historyChars = 0;
            for (int i = history.size() - 1; i >= 0; i--) {
                ChatHistoryTurn turn = history.get(i);
                String turnText = turn.content() != null ? turn.content().trim() : "";
                if (turnText.length() > MAX_SINGLE_HISTORY_TURN_CHARS) {
                    turnText = turnText.substring(0, MAX_SINGLE_HISTORY_TURN_CHARS) + "...";
                }
                String line = (turn.role() == AiMessageRole.USER ? "Người học: " : "AI: ") + turnText + "\n";
                if (!selectedHistoryLines.isEmpty() && historyChars + line.length() > maxHistoryChars) {
                    break;
                }
                selectedHistoryLines.add(line);
                historyChars += line.length();
            }
            if (!selectedHistoryLines.isEmpty()) {
                Collections.reverse(selectedHistoryLines);
                sb.append("Hội thoại gần nhất:\n");
                for (String line : selectedHistoryLines) {
                    sb.append(line);
                }
                sb.append("\n");
            }
        }

        sb.append("allowExternalKnowledge: ").append(allowExternal).append("\n");
        sb.append("Câu hỏi: ").append(question);
        return sb.toString();
    }

    private Map<String, Object> buildChatResponseSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("grounded", Map.of("type", "BOOLEAN"));
        properties.put("answer", Map.of("type", "STRING"));
        properties.put("aiAddedNote", Map.of("type", "STRING"));
        properties.put("citedChunkIds", Map.of("type", "ARRAY", "items", Map.of("type", "INTEGER")));

        return Map.of(
                "type", "OBJECT",
                "properties", properties,
                "required", List.of("grounded", "answer", "citedChunkIds")
        );
    }

    private AiChat requireOwnedChat(Long chatId) {
        Long userId = SecurityUtils.currentUserId();
        AiChat chat = aiChatRepository.findWithDetailsById(chatId)
                .orElseThrow(() -> new AppException(ErrorCode.AI_CHAT_NOT_FOUND));
        if (!chat.getUser().getId().equals(userId)) {
            throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
        }
        return chat;
    }

    private record ParsedChatOutput(
            String answer,
            boolean grounded,
            List<ChunkCandidate> citedChunks,
            String aiAddedNote
    ) {
    }

    private record PreparedTurnContext(
            long totalStartNs,
            String traceId,
            String question,
            boolean allowExternal,
            String chatModel,
            LoadedChatContext chatContext,
            List<ChunkCandidate> topChunks,
            long dbWrite1Ms,
            long dbReadMs,
            long embeddingMs,
            boolean cacheHit
    ) {
    }

    interface ChatStreamSink {
        void onSources(boolean grounded, List<AiSourceCitationResponse> sources);

        void onDelta(String text);

        void onDone(AiChatAnswerResponse response);

        void onError(String code, String message, int status);

        void complete();

        boolean isDisconnected();
    }

    private static final class SseEmitterChatStreamSink implements ChatStreamSink {
        private final SseEmitter emitter;
        private final AtomicBoolean disconnected;

        private SseEmitterChatStreamSink(SseEmitter emitter, AtomicBoolean disconnected) {
            this.emitter = emitter;
            this.disconnected = disconnected;
        }

        @Override
        public void onSources(boolean grounded, List<AiSourceCitationResponse> sources) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("grounded", grounded);
            payload.put("sources", sources != null ? sources : List.of());
            send("sources", payload);
        }

        @Override
        public void onDelta(String text) {
            if (text != null && !text.isEmpty()) {
                send("delta", Map.of("text", text));
            }
        }

        @Override
        public void onDone(AiChatAnswerResponse response) {
            send("done", response);
        }

        @Override
        public void onError(String code, String message, int status) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("code", code);
            payload.put("message", message);
            payload.put("status", status);
            send("error", payload);
        }

        @Override
        public void complete() {
            if (disconnected.compareAndSet(false, true)) {
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                }
            }
        }

        @Override
        public boolean isDisconnected() {
            return disconnected.get();
        }

        private void send(String eventName, Object data) {
            if (disconnected.get()) {
                return;
            }
            try {
                emitter.send(SseEmitter.event()
                        .name(eventName)
                        .data(data, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException ex) {
                disconnected.set(true);
            }
        }
    }
}
