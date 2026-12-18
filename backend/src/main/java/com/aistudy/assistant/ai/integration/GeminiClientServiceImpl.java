package com.aistudy.assistant.ai.integration;

import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * RestClient-based Gemini REST API integration using a shared singleton HTTP/2 Keep-Alive {@link HttpClient},
 * configurable per-task thinking budgets and output token caps, defensive {@code thinkingConfig} fallback,
 * {@code usageMetadata} accounting, and strict non-transactional execution.
 */
@Slf4j
@Service
public class GeminiClientServiceImpl implements GeminiClientService {

    private static final String GEMINI_API_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models";
    private static final int MAX_RETRIES = 2;
    private static final int DEFAULT_MAX_OUTPUT_TOKENS = 8192;

    private final String apiKey;
    private final String model;
    private final String fastModel;
    private final String reasoningModel;
    private final String embeddingModel;
    private final long retryBackoffMs;
    private final int timeoutSeconds;
    private final int thinkingBudgetFast;
    private final int thinkingBudgetReasoning;
    private final Map<GeminiTask, Integer> maxOutputTokensByTask;
    private final Set<String> modelsWithoutThinkingConfig = ConcurrentHashMap.newKeySet();
    private final HttpClient httpClient;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Autowired
    public GeminiClientServiceImpl(
            @Value("${app.gemini.api-key:}") String apiKey,
            @Value("${app.gemini.model:gemini-4-hydrogen}") String model,
            @Value("${app.gemini.model-fast:}") String fastModel,
            @Value("${app.gemini.model-reasoning:}") String reasoningModel,
            @Value("${app.gemini.embedding-model:text-embedding-004}") String embeddingModel,
            @Value("${app.gemini.timeout-seconds:60}") int timeoutSeconds,
            @Value("${app.gemini.connect-timeout-seconds:15}") int connectTimeoutSeconds,
            @Value("${app.gemini.retry-backoff-ms:1000}") long retryBackoffMs,
            @Value("${app.gemini.thinking-budget-fast:0}") int thinkingBudgetFast,
            @Value("${app.gemini.thinking-budget-reasoning:256}") int thinkingBudgetReasoning,
            @Value("${app.gemini.max-output-tokens.chat:1536}") int chatMaxOutputTokens,
            @Value("${app.gemini.max-output-tokens.explain:1536}") int explainMaxOutputTokens,
            @Value("${app.gemini.max-output-tokens.summary-short:1024}") int summaryShortMaxOutputTokens,
            @Value("${app.gemini.max-output-tokens.summary-map:1024}") int summaryMapMaxOutputTokens,
            @Value("${app.gemini.max-output-tokens.summary-medium:2048}") int summaryMediumMaxOutputTokens,
            @Value("${app.gemini.max-output-tokens.summary-detailed:4096}") int summaryDetailedMaxOutputTokens,
            @Value("${app.gemini.max-output-tokens.flashcard:4096}") int flashcardMaxOutputTokens,
            @Value("${app.gemini.max-output-tokens.quiz:6144}") int quizMaxOutputTokens,
            @Value("${app.gemini.max-output-tokens.plan:2048}") int planMaxOutputTokens,
            ObjectMapper objectMapper) {
        this(
                apiKey,
                model,
                fastModel,
                reasoningModel,
                embeddingModel,
                timeoutSeconds,
                retryBackoffMs,
                thinkingBudgetFast,
                thinkingBudgetReasoning,
                buildTaskMaxTokensMap(
                        chatMaxOutputTokens,
                        explainMaxOutputTokens,
                        summaryShortMaxOutputTokens,
                        summaryMapMaxOutputTokens,
                        summaryMediumMaxOutputTokens,
                        summaryDetailedMaxOutputTokens,
                        flashcardMaxOutputTokens,
                        quizMaxOutputTokens,
                        planMaxOutputTokens
                ),
                GeminiHttpClientSupport.sharedClient(connectTimeoutSeconds),
                buildRestClient(connectTimeoutSeconds, timeoutSeconds),
                objectMapper
        );
    }

    GeminiClientServiceImpl(
            String apiKey,
            String model,
            long retryBackoffMs,
            RestClient restClient,
            ObjectMapper objectMapper) {
        this(apiKey, model, "text-embedding-004", retryBackoffMs, restClient, objectMapper);
    }

    GeminiClientServiceImpl(
            String apiKey,
            String model,
            String embeddingModel,
            long retryBackoffMs,
            RestClient restClient,
            ObjectMapper objectMapper) {
        this(
                apiKey,
                model,
                model,
                model,
                embeddingModel,
                60,
                retryBackoffMs,
                0,
                256,
                defaultTaskMaxTokensMap(),
                GeminiHttpClientSupport.sharedClient(15),
                restClient,
                objectMapper
        );
    }

    GeminiClientServiceImpl(
            String apiKey,
            String model,
            String embeddingModel,
            long retryBackoffMs,
            int thinkingBudgetFast,
            int thinkingBudgetReasoning,
            Map<GeminiTask, Integer> maxOutputTokensByTask,
            RestClient restClient,
            ObjectMapper objectMapper) {
        this(
                apiKey,
                model,
                model,
                model,
                embeddingModel,
                60,
                retryBackoffMs,
                thinkingBudgetFast,
                thinkingBudgetReasoning,
                maxOutputTokensByTask,
                GeminiHttpClientSupport.sharedClient(15),
                restClient,
                objectMapper
        );
    }

    GeminiClientServiceImpl(
            String apiKey,
            String model,
            long retryBackoffMs,
            HttpClient httpClient,
            RestClient restClient,
            ObjectMapper objectMapper) {
        this(
                apiKey,
                model,
                model,
                model,
                "text-embedding-004",
                60,
                retryBackoffMs,
                0,
                256,
                defaultTaskMaxTokensMap(),
                httpClient,
                restClient,
                objectMapper
        );
    }

    private GeminiClientServiceImpl(
            String apiKey,
            String model,
            String fastModel,
            String reasoningModel,
            String embeddingModel,
            int timeoutSeconds,
            long retryBackoffMs,
            int thinkingBudgetFast,
            int thinkingBudgetReasoning,
            Map<GeminiTask, Integer> maxOutputTokensByTask,
            HttpClient httpClient,
            RestClient restClient,
            ObjectMapper objectMapper) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.model = StringUtils.hasText(model) ? model.trim() : "gemini-4-hydrogen";
        this.fastModel = StringUtils.hasText(fastModel) ? fastModel.trim() : this.model;
        this.reasoningModel = StringUtils.hasText(reasoningModel) ? reasoningModel.trim() : this.model;
        this.embeddingModel = StringUtils.hasText(embeddingModel) ? embeddingModel.trim() : "text-embedding-004";
        this.timeoutSeconds = Math.max(5, timeoutSeconds);
        this.retryBackoffMs = Math.max(0L, retryBackoffMs);
        this.thinkingBudgetFast = thinkingBudgetFast;
        this.thinkingBudgetReasoning = thinkingBudgetReasoning;
        EnumMap<GeminiTask, Integer> tokenMap = new EnumMap<>(GeminiTask.class);
        tokenMap.putAll(defaultTaskMaxTokensMap());
        if (maxOutputTokensByTask != null) {
            maxOutputTokensByTask.forEach((task, limit) -> {
                if (task != null && limit != null && limit > 0) {
                    tokenMap.put(task, limit);
                }
            });
        }
        this.maxOutputTokensByTask = Map.copyOf(tokenMap);
        this.httpClient = httpClient != null ? httpClient : GeminiHttpClientSupport.sharedClient(15);
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    private static RestClient buildRestClient(int connectTimeoutSeconds, int timeoutSeconds) {
        HttpClient httpClient = GeminiHttpClientSupport.sharedClient(connectTimeoutSeconds);
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)));
        return RestClient.builder()
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    private static Map<GeminiTask, Integer> defaultTaskMaxTokensMap() {
        return buildTaskMaxTokensMap(1536, 1536, 1024, 1024, 2048, 4096, 4096, 6144, 2048);
    }

    private static Map<GeminiTask, Integer> buildTaskMaxTokensMap(
            int chat,
            int explain,
            int summaryShort,
            int summaryMap,
            int summaryMedium,
            int summaryDetailed,
            int flashcard,
            int quiz,
            int plan) {
        EnumMap<GeminiTask, Integer> map = new EnumMap<>(GeminiTask.class);
        map.put(GeminiTask.CHAT, sanitizeMaxTokens(chat, 1536));
        map.put(GeminiTask.EXPLAIN, sanitizeMaxTokens(explain, 1536));
        map.put(GeminiTask.SUMMARY_SHORT, sanitizeMaxTokens(summaryShort, 1024));
        map.put(GeminiTask.SUMMARY_MAP, sanitizeMaxTokens(summaryMap, 1024));
        map.put(GeminiTask.SUMMARY_MEDIUM, sanitizeMaxTokens(summaryMedium, 2048));
        map.put(GeminiTask.SUMMARY_DETAILED, sanitizeMaxTokens(summaryDetailed, 4096));
        map.put(GeminiTask.FLASHCARD, sanitizeMaxTokens(flashcard, 4096));
        map.put(GeminiTask.QUIZ, sanitizeMaxTokens(quiz, 6144));
        map.put(GeminiTask.PLAN, sanitizeMaxTokens(plan, 2048));
        return map;
    }

    private static int sanitizeMaxTokens(int configured, int fallback) {
        return configured > 0 ? Math.max(configured, 128) : fallback;
    }

    @Override
    public boolean isConfigured() {
        return StringUtils.hasText(apiKey);
    }

    @Override
    public String getModel() {
        return model;
    }

    @Override
    public String getFastModel() {
        return fastModel;
    }

    @Override
    public String getReasoningModel() {
        return reasoningModel;
    }

    @Override
    public String getEmbeddingModel() {
        return embeddingModel;
    }

    @Override
    public String generateText(String systemPrompt, String userPrompt) {
        return generateText(model, systemPrompt, userPrompt);
    }

    @Override
    public String generateText(String modelOverride, String systemPrompt, String userPrompt) {
        return generateTextWithMetadata(null, modelOverride, systemPrompt, userPrompt).content();
    }

    @Override
    public GeminiGenerationResult generateTextWithMetadata(
            GeminiTask task,
            String modelOverride,
            String systemPrompt,
            String userPrompt) {
        return executeGeneration(task, modelOverride, systemPrompt, userPrompt, false, null);
    }

    @Override
    public GeminiGenerationResult streamGenerateText(
            GeminiTask task,
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            Consumer<String> deltaConsumer,
            BooleanSupplier cancelledCheck) {
        return executeStreamingGeneration(
                task, modelOverride, systemPrompt, userPrompt, false, null, deltaConsumer, cancelledCheck
        );
    }

    @Override
    public String generateStructuredJson(String systemPrompt, String userPrompt, Map<String, Object> jsonSchema) {
        return generateStructuredJson(model, systemPrompt, userPrompt, jsonSchema);
    }

    @Override
    public String generateStructuredJson(
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            Map<String, Object> jsonSchema) {
        return generateStructuredJsonWithMetadata(null, modelOverride, systemPrompt, userPrompt, jsonSchema).content();
    }

    @Override
    public GeminiGenerationResult generateStructuredJsonWithMetadata(
            GeminiTask task,
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            Map<String, Object> jsonSchema) {
        return executeGeneration(task, modelOverride, systemPrompt, userPrompt, true, jsonSchema);
    }

    @Override
    public GeminiGenerationResult streamStructuredJson(
            GeminiTask task,
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            Map<String, Object> jsonSchema,
            Consumer<String> deltaConsumer,
            BooleanSupplier cancelledCheck) {
        return executeStreamingGeneration(
                task, modelOverride, systemPrompt, userPrompt, true, jsonSchema, deltaConsumer, cancelledCheck
        );
    }

    private GeminiGenerationResult executeStreamingGeneration(
            GeminiTask task,
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            boolean isJsonOutput,
            Map<String, Object> jsonSchema,
            Consumer<String> deltaConsumer,
            BooleanSupplier cancelledCheck) {
        if (!isConfigured()) {
            throw new AppException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "Dịch vụ AI chưa được cấu hình GEMINI_API_KEY."
            );
        }

        String targetModel = StringUtils.hasText(modelOverride) ? modelOverride.trim() : model;
        if (isCancelled(cancelledCheck)) {
            return new GeminiGenerationResult("", targetModel, TokenUsage.EMPTY);
        }

        int thinkingBudget = resolveThinkingBudget(task);
        int maxOutputTokens = resolveMaxOutputTokens(task);
        boolean includeThinking = thinkingBudget >= 0 && !modelsWithoutThinkingConfig.contains(targetModel);

        Map<String, Object> requestPayload = buildRequestPayload(
                systemPrompt,
                userPrompt,
                isJsonOutput,
                jsonSchema,
                maxOutputTokens,
                includeThinking ? thinkingBudget : -1
        );

        String url = String.format("%s/%s:streamGenerateContent?alt=sse&key=%s", GEMINI_API_BASE_URL, targetModel, apiKey);
        try {
            return executeStreamWithRetry(
                    url, targetModel, requestPayload, isJsonOutput, includeThinking, deltaConsumer, cancelledCheck
            );
        } catch (ThinkingConfigUnsupportedException ex) {
            modelsWithoutThinkingConfig.add(targetModel);
            log.warn("Gemini model '{}' rejected thinkingConfig on stream (HTTP 400); disabling thinkingConfig for this model at runtime and retrying once.",
                    targetModel);
            Map<String, Object> fallbackPayload = buildRequestPayload(
                    systemPrompt,
                    userPrompt,
                    isJsonOutput,
                    jsonSchema,
                    maxOutputTokens,
                    -1
            );
            return executeStreamWithRetry(
                    url, targetModel, fallbackPayload, isJsonOutput, false, deltaConsumer, cancelledCheck
            );
        }
    }

    @Override
    public float[] embedText(String text) {
        if (!StringUtils.hasText(text)) {
            return new float[0];
        }
        Map<String, Object> payload = Map.of(
                "model", "models/" + embeddingModel,
                "content", Map.of("parts", List.of(Map.of("text", text)))
        );
        String url = String.format("%s/%s:embedContent?key=%s", GEMINI_API_BASE_URL, embeddingModel, apiKey);
        String responseBody = executePostWithRetry(url, embeddingModel, payload, false);
        return extractSingleEmbedding(responseBody);
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        if (texts.size() == 1) {
            return List.of(embedText(texts.get(0)));
        }

        List<Map<String, Object>> requests = texts.stream()
                .map(text -> Map.<String, Object>of(
                        "model", "models/" + embeddingModel,
                        "content", Map.of("parts", List.of(Map.of("text", text != null ? text : "")))
                ))
                .toList();
        Map<String, Object> payload = Map.of("requests", requests);

        String url = String.format("%s/%s:batchEmbedContents?key=%s", GEMINI_API_BASE_URL, embeddingModel, apiKey);
        String responseBody = executePostWithRetry(url, embeddingModel, payload, false);
        return extractBatchEmbeddings(responseBody, texts.size());
    }

    boolean isThinkingConfigDisabledForModel(String targetModel) {
        return StringUtils.hasText(targetModel) && modelsWithoutThinkingConfig.contains(targetModel.trim());
    }

    private GeminiGenerationResult executeGeneration(
            GeminiTask task,
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            boolean isJsonOutput,
            Map<String, Object> jsonSchema) {
        String targetModel = StringUtils.hasText(modelOverride) ? modelOverride.trim() : model;
        int thinkingBudget = resolveThinkingBudget(task);
        int maxOutputTokens = resolveMaxOutputTokens(task);
        boolean includeThinking = thinkingBudget >= 0 && !modelsWithoutThinkingConfig.contains(targetModel);

        Map<String, Object> requestPayload = buildRequestPayload(
                systemPrompt,
                userPrompt,
                isJsonOutput,
                jsonSchema,
                maxOutputTokens,
                includeThinking ? thinkingBudget : -1
        );

        String url = String.format("%s/%s:generateContent?key=%s", GEMINI_API_BASE_URL, targetModel, apiKey);
        String responseBody;
        try {
            responseBody = executePostWithRetry(url, targetModel, requestPayload, includeThinking);
        } catch (ThinkingConfigUnsupportedException ex) {
            modelsWithoutThinkingConfig.add(targetModel);
            log.warn("Gemini model '{}' rejected thinkingConfig (HTTP 400); disabling thinkingConfig for this model at runtime and retrying once.",
                    targetModel);
            Map<String, Object> fallbackPayload = buildRequestPayload(
                    systemPrompt,
                    userPrompt,
                    isJsonOutput,
                    jsonSchema,
                    maxOutputTokens,
                    -1
            );
            responseBody = executePostWithRetry(url, targetModel, fallbackPayload, false);
        }

        return extractGenerationResult(responseBody, targetModel, isJsonOutput);
    }

    private int resolveThinkingBudget(GeminiTask task) {
        if (task == null) {
            return thinkingBudgetFast;
        }
        return switch (task) {
            case QUIZ, PLAN, SUMMARY_MEDIUM, SUMMARY_DETAILED -> thinkingBudgetReasoning;
            case CHAT, EXPLAIN, SUMMARY_SHORT, SUMMARY_MAP, FLASHCARD -> thinkingBudgetFast;
        };
    }

    private int resolveMaxOutputTokens(GeminiTask task) {
        if (task == null) {
            return DEFAULT_MAX_OUTPUT_TOKENS;
        }
        return maxOutputTokensByTask.getOrDefault(task, DEFAULT_MAX_OUTPUT_TOKENS);
    }

    private Map<String, Object> buildRequestPayload(
            String systemPrompt,
            String userPrompt,
            boolean isJsonOutput,
            Map<String, Object> jsonSchema,
            int maxOutputTokens,
            int thinkingBudget) {
        Map<String, Object> payload = new HashMap<>();

        if (StringUtils.hasText(systemPrompt)) {
            payload.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))));
        }

        payload.put("contents", List.of(Map.of(
                "role", "user",
                "parts", List.of(Map.of("text", userPrompt != null ? userPrompt : ""))
        )));

        Map<String, Object> generationConfig = new HashMap<>();
        generationConfig.put("temperature", isJsonOutput ? 0.2 : 0.4);
        generationConfig.put("maxOutputTokens", maxOutputTokens);
        if (thinkingBudget >= 0) {
            generationConfig.put("thinkingConfig", Map.of("thinkingBudget", thinkingBudget));
        }
        if (isJsonOutput) {
            generationConfig.put("responseMimeType", "application/json");
            if (jsonSchema != null && !jsonSchema.isEmpty()) {
                generationConfig.put("responseSchema", jsonSchema);
            }
        }

        payload.put("generationConfig", generationConfig);
        return payload;
    }

    private String executePostWithRetry(
            String url,
            String targetModel,
            Map<String, Object> requestPayload,
            boolean allowThinkingFallback) {
        if (!isConfigured()) {
            throw new AppException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "Dịch vụ AI chưa được cấu hình GEMINI_API_KEY."
            );
        }

        int attempts = 0;
        while (attempts <= MAX_RETRIES) {
            attempts++;
            try {
                log.info("Calling Gemini model '{}' (attempt {}/{})", targetModel, attempts, MAX_RETRIES + 1);
                return restClient.post()
                        .uri(url)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(requestPayload)
                        .retrieve()
                        .body(String.class);

            } catch (RestClientResponseException ex) {
                int statusCode = ex.getStatusCode().value();
                String rawBody = ex.getResponseBodyAsString();
                if (allowThinkingFallback && isThinkingConfigUnsupported(statusCode, rawBody)) {
                    throw new ThinkingConfigUnsupportedException();
                }

                String errorSummary = extractErrorMessage(rawBody);
                log.warn("Gemini API returned HTTP {} on attempt {}: {}", statusCode, attempts, errorSummary);

                // Retry only transient 5xx responses; never retry 400-level or 429 rate-limit responses.
                boolean retryable = statusCode >= 500;
                if (retryable && attempts <= MAX_RETRIES) {
                    sleepBackoff(attempts);
                    continue;
                }

                if (statusCode == 504) {
                    throw new AppException(ErrorCode.AI_TIMEOUT);
                }
                if (statusCode == 429) {
                    throw new AppException(
                            ErrorCode.RATE_LIMITED,
                            "Hệ thống AI đang quá tải. Vui lòng thử lại sau."
                    );
                }
                throw new AppException(
                        ErrorCode.AI_PROVIDER_ERROR,
                        "Lỗi từ dịch vụ AI (" + statusCode + "): " + errorSummary
                );

            } catch (ResourceAccessException ex) {
                log.warn("Gemini API network/timeout error on attempt {}: {}", attempts, ex.getMessage());
                if (attempts <= MAX_RETRIES) {
                    sleepBackoff(attempts);
                    continue;
                }
                if (isTimeoutCause(ex)) {
                    throw new AppException(ErrorCode.AI_TIMEOUT);
                }
                throw new AppException(
                        ErrorCode.AI_PROVIDER_ERROR,
                        "Không thể kết nối tới dịch vụ AI sau nhiều lần thử."
                );

            } catch (ThinkingConfigUnsupportedException | AppException ex) {
                throw ex;
            } catch (Exception ex) {
                log.error("Unexpected error while invoking Gemini API: {}", ex.getMessage(), ex);
                if (attempts <= MAX_RETRIES) {
                    sleepBackoff(attempts);
                    continue;
                }
                throw new AppException(ErrorCode.AI_PROVIDER_ERROR);
            }
        }

        throw new AppException(ErrorCode.AI_PROVIDER_ERROR);
    }

    private GeminiGenerationResult executeStreamWithRetry(
            String url,
            String targetModel,
            Map<String, Object> requestPayload,
            boolean isJsonOutput,
            boolean allowThinkingFallback,
            Consumer<String> deltaConsumer,
            BooleanSupplier cancelledCheck) {
        String bodyJson;
        try {
            bodyJson = objectMapper.writeValueAsString(requestPayload);
        } catch (Exception ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Không thể tạo payload yêu cầu AI.");
        }

        int attempts = 0;
        while (attempts <= MAX_RETRIES) {
            if (isCancelled(cancelledCheck)) {
                return new GeminiGenerationResult("", targetModel, TokenUsage.EMPTY);
            }
            attempts++;
            boolean streamStarted = false;
            try {
                log.info("Streaming Gemini model '{}' (attempt {}/{})", targetModel, attempts, MAX_RETRIES + 1);
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(timeoutSeconds))
                        .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .header(HttpHeaders.ACCEPT, MediaType.TEXT_EVENT_STREAM_VALUE)
                        .POST(HttpRequest.BodyPublishers.ofString(bodyJson, StandardCharsets.UTF_8))
                        .build();

                HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
                int statusCode = response.statusCode();

                if (statusCode >= 400) {
                    String rawBody;
                    try (InputStream errStream = response.body()) {
                        rawBody = errStream != null ? new String(errStream.readAllBytes(), StandardCharsets.UTF_8) : "";
                    }
                    if (allowThinkingFallback && isThinkingConfigUnsupported(statusCode, rawBody)) {
                        throw new ThinkingConfigUnsupportedException();
                    }
                    String errorSummary = extractErrorMessage(rawBody);
                    log.warn("Gemini stream API returned HTTP {} on attempt {}: {}", statusCode, attempts, errorSummary);

                    boolean retryable = statusCode >= 500;
                    if (retryable && attempts <= MAX_RETRIES && !isCancelled(cancelledCheck)) {
                        sleepBackoff(attempts);
                        continue;
                    }
                    if (isCancelled(cancelledCheck)) {
                        return new GeminiGenerationResult("", targetModel, TokenUsage.EMPTY);
                    }
                    if (statusCode == 504) {
                        throw new AppException(ErrorCode.AI_TIMEOUT);
                    }
                    if (statusCode == 429) {
                        throw new AppException(
                                ErrorCode.RATE_LIMITED,
                                "Hệ thống AI đang quá tải. Vui lòng thử lại sau."
                        );
                    }
                    throw new AppException(
                            ErrorCode.AI_PROVIDER_ERROR,
                            "Lỗi từ dịch vụ AI (" + statusCode + "): " + errorSummary
                    );
                }

                if (isCancelled(cancelledCheck)) {
                    closeQuietly(response.body());
                    return new GeminiGenerationResult("", targetModel, TokenUsage.EMPTY);
                }

                StringBuilder fullText = new StringBuilder();
                TokenUsage latestUsage = TokenUsage.EMPTY;
                StringBuilder eventDataBuffer = new StringBuilder();

                try (InputStream bodyStream = response.body();
                     BufferedReader reader = new BufferedReader(new InputStreamReader(bodyStream, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (isCancelled(cancelledCheck)) {
                            closeQuietly(bodyStream);
                            break;
                        }
                        if (line.isEmpty()) {
                            if (!eventDataBuffer.isEmpty()) {
                                streamStarted = true;
                                latestUsage = processSseJsonEvent(
                                        eventDataBuffer.toString(),
                                        fullText,
                                        latestUsage,
                                        deltaConsumer,
                                        cancelledCheck
                                );
                                eventDataBuffer.setLength(0);
                                if (isCancelled(cancelledCheck)) {
                                    closeQuietly(bodyStream);
                                    break;
                                }
                            }
                            continue;
                        }
                        if (line.startsWith(":")) {
                            continue;
                        }
                        if (line.startsWith("data:")) {
                            String dataPart = line.substring(5);
                            if (dataPart.startsWith(" ")) {
                                dataPart = dataPart.substring(1);
                            }
                            if (!eventDataBuffer.isEmpty()) {
                                eventDataBuffer.append('\n');
                            }
                            eventDataBuffer.append(dataPart);
                        }
                    }
                    if (!isCancelled(cancelledCheck) && !eventDataBuffer.isEmpty()) {
                        streamStarted = true;
                        latestUsage = processSseJsonEvent(
                                eventDataBuffer.toString(),
                                fullText,
                                latestUsage,
                                deltaConsumer,
                                cancelledCheck
                        );
                    }
                }

                if (isCancelled(cancelledCheck)) {
                    return new GeminiGenerationResult(fullText.toString(), targetModel, latestUsage);
                }
                if (fullText.isEmpty()) {
                    throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Không nhận được nội dung hợp lệ từ mô hình AI.");
                }
                String content = isJsonOutput ? cleanJsonOutput(fullText.toString()) : fullText.toString();
                return new GeminiGenerationResult(content, targetModel, latestUsage);

            } catch (ThinkingConfigUnsupportedException | AppException ex) {
                throw ex;
            } catch (HttpTimeoutException | SocketTimeoutException ex) {
                if (isCancelled(cancelledCheck)) {
                    return new GeminiGenerationResult("", targetModel, TokenUsage.EMPTY);
                }
                log.warn("Gemini stream timeout on attempt {}: {}", attempts, ex.getMessage());
                if (!streamStarted && attempts <= MAX_RETRIES) {
                    sleepBackoff(attempts);
                    continue;
                }
                throw new AppException(ErrorCode.AI_TIMEOUT);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                if (isCancelled(cancelledCheck)) {
                    return new GeminiGenerationResult("", targetModel, TokenUsage.EMPTY);
                }
                throw new AppException(ErrorCode.AI_PROVIDER_ERROR, "Yêu cầu tới dịch vụ AI bị gián đoạn.");
            } catch (IOException ex) {
                if (isCancelled(cancelledCheck)) {
                    return new GeminiGenerationResult("", targetModel, TokenUsage.EMPTY);
                }
                log.warn("Gemini stream I/O error on attempt {}: {}", attempts, ex.getMessage());
                if (!streamStarted && attempts <= MAX_RETRIES) {
                    sleepBackoff(attempts);
                    continue;
                }
                throw new AppException(
                        ErrorCode.AI_PROVIDER_ERROR,
                        "Không thể kết nối tới dịch vụ AI sau nhiều lần thử."
                );
            } catch (Exception ex) {
                if (isCancelled(cancelledCheck)) {
                    return new GeminiGenerationResult("", targetModel, TokenUsage.EMPTY);
                }
                log.error("Unexpected error during Gemini SSE stream: {}", ex.getMessage(), ex);
                if (!streamStarted && attempts <= MAX_RETRIES) {
                    sleepBackoff(attempts);
                    continue;
                }
                throw new AppException(ErrorCode.AI_PROVIDER_ERROR);
            }
        }

        throw new AppException(ErrorCode.AI_PROVIDER_ERROR);
    }

    private void closeQuietly(InputStream stream) {
        if (stream == null) {
            return;
        }
        try {
            stream.close();
        } catch (IOException ignored) {
        }
    }

    private TokenUsage processSseJsonEvent(
            String rawData,
            StringBuilder fullText,
            TokenUsage currentUsage,
            Consumer<String> deltaConsumer,
            BooleanSupplier cancelledCheck) {
        if (isCancelled(cancelledCheck)) {
            return currentUsage;
        }
        String trimmed = rawData != null ? rawData.trim() : "";
        if (!StringUtils.hasText(trimmed) || "[DONE]".equals(trimmed)) {
            return currentUsage;
        }
        try {
            JsonNode root = objectMapper.readTree(trimmed);
            TokenUsage parsedUsage = parseUsageMetadata(root);
            TokenUsage effectiveUsage = hasAnyTokenCount(parsedUsage) ? parsedUsage : currentUsage;

            JsonNode promptFeedback = root.path("promptFeedback");
            if (promptFeedback.has("blockReason") && fullText.isEmpty()) {
                throw new AppException(
                        ErrorCode.AI_PROVIDER_ERROR,
                        "Nội dung bị bộ lọc an toàn của AI từ chối: " + promptFeedback.get("blockReason").asText()
                );
            }

            JsonNode candidates = root.path("candidates");
            if (candidates.isArray() && !candidates.isEmpty()) {
                JsonNode parts = candidates.get(0).path("content").path("parts");
                if (parts.isArray()) {
                    for (JsonNode part : parts) {
                        if (isCancelled(cancelledCheck)) {
                            return effectiveUsage;
                        }
                        if (part.path("thought").asBoolean(false)) {
                            continue;
                        }
                        if (part.has("text")) {
                            String delta = part.get("text").asText();
                            if (delta != null && !delta.isEmpty()) {
                                fullText.append(delta);
                                if (deltaConsumer != null && !isCancelled(cancelledCheck)) {
                                    deltaConsumer.accept(delta);
                                }
                            }
                        }
                    }
                }
            }
            return effectiveUsage;
        } catch (AppException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Failed to parse Gemini SSE chunk: {}", ex.getMessage());
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Không thể đọc dữ liệu stream từ dịch vụ AI.");
        }
    }

    private boolean hasAnyTokenCount(TokenUsage usage) {
        return usage.promptTokens() > 0
                || usage.outputTokens() > 0
                || usage.thoughtsTokens() > 0
                || usage.cachedTokens() > 0;
    }

    private boolean isCancelled(BooleanSupplier cancelledSupplier) {
        return Thread.currentThread().isInterrupted()
                || (cancelledSupplier != null && cancelledSupplier.getAsBoolean());
    }

    private boolean isThinkingConfigUnsupported(int statusCode, String rawBody) {
        if (statusCode != 400 || !StringUtils.hasText(rawBody)) {
            return false;
        }
        String normalized = rawBody.toLowerCase(Locale.ROOT);
        if (normalized.contains("thinkingconfig")
                || normalized.contains("thinking_config")
                || normalized.contains("thinkingbudget")
                || normalized.contains("thinking_budget")) {
            return true;
        }
        return normalized.contains("invalid argument")
                || (normalized.contains("thinking")
                && (normalized.contains("not supported")
                || normalized.contains("unsupported")
                || normalized.contains("does not support")
                || normalized.contains("unknown name")
                || normalized.contains("cannot find field")
                || normalized.contains("not enabled")
                || normalized.contains("not available")
                || normalized.contains("invalid")));
    }

    private float[] extractSingleEmbedding(String responseJson) {
        if (!StringUtils.hasText(responseJson)) {
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Dịch vụ embedding trả về phản hồi rỗng.");
        }
        try {
            JsonNode root = objectMapper.readTree(responseJson);
            JsonNode values = root.path("embedding").path("values");
            float[] vector = toFloatArray(values);
            if (vector.length == 0) {
                throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Vector embedding từ AI bị rỗng.");
            }
            return vector;
        } catch (AppException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Không thể đọc vector embedding từ dịch vụ AI.");
        }
    }

    private List<float[]> extractBatchEmbeddings(String responseJson, int expectedCount) {
        if (!StringUtils.hasText(responseJson)) {
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Dịch vụ batch embedding trả về phản hồi rỗng.");
        }
        try {
            JsonNode root = objectMapper.readTree(responseJson);
            JsonNode embeddingsNode = root.path("embeddings");
            if (!embeddingsNode.isArray() || embeddingsNode.size() != expectedCount) {
                throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Số lượng vector embedding trả về không khớp.");
            }
            List<float[]> vectors = new ArrayList<>(expectedCount);
            for (JsonNode item : embeddingsNode) {
                float[] vector = toFloatArray(item.path("values"));
                if (vector.length == 0) {
                    throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Vector embedding trong batch bị rỗng.");
                }
                vectors.add(vector);
            }
            return vectors;
        } catch (AppException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Không thể đọc batch vector embedding từ dịch vụ AI.");
        }
    }

    private float[] toFloatArray(JsonNode valuesNode) {
        if (!valuesNode.isArray() || valuesNode.isEmpty()) {
            return new float[0];
        }
        float[] result = new float[valuesNode.size()];
        for (int i = 0; i < valuesNode.size(); i++) {
            result[i] = (float) valuesNode.get(i).asDouble();
        }
        return result;
    }

    private void sleepBackoff(int attempt) {
        if (retryBackoffMs <= 0L) {
            return;
        }
        try {
            Thread.sleep(retryBackoffMs * attempt);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AppException(ErrorCode.AI_PROVIDER_ERROR, "Yêu cầu tới dịch vụ AI bị gián đoạn.");
        }
    }

    private boolean isTimeoutCause(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof SocketTimeoutException || cursor instanceof HttpTimeoutException) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private GeminiGenerationResult extractGenerationResult(
            String responseJson,
            String targetModel,
            boolean isJsonOutput) {
        if (!StringUtils.hasText(responseJson)) {
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Dịch vụ AI trả về phản hồi rỗng.");
        }
        try {
            JsonNode root = objectMapper.readTree(responseJson);
            TokenUsage usage = parseUsageMetadata(root);
            JsonNode candidates = root.path("candidates");

            if (candidates.isArray() && !candidates.isEmpty()) {
                JsonNode parts = candidates.get(0).path("content").path("parts");
                if (parts.isArray() && !parts.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    for (JsonNode part : parts) {
                        if (part.path("thought").asBoolean(false)) {
                            continue;
                        }
                        if (part.has("text")) {
                            sb.append(part.get("text").asText());
                        }
                    }
                    if (!sb.isEmpty()) {
                        String content = isJsonOutput ? cleanJsonOutput(sb.toString()) : sb.toString();
                        return new GeminiGenerationResult(content, targetModel, usage);
                    }
                }
            }

            JsonNode promptFeedback = root.path("promptFeedback");
            if (promptFeedback.has("blockReason")) {
                throw new AppException(
                        ErrorCode.AI_PROVIDER_ERROR,
                        "Nội dung bị bộ lọc an toàn của AI từ chối: " + promptFeedback.get("blockReason").asText()
                );
            }

            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Không nhận được nội dung hợp lệ từ mô hình AI.");
        } catch (AppException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Failed to parse Gemini API envelope: {}", ex.getMessage());
            throw new AppException(ErrorCode.AI_OUTPUT_INVALID, "Không thể đọc phản hồi từ dịch vụ AI.");
        }
    }

    private TokenUsage parseUsageMetadata(JsonNode root) {
        JsonNode usage = root.path("usageMetadata");
        if (usage.isMissingNode() || !usage.isObject()) {
            return TokenUsage.EMPTY;
        }
        return new TokenUsage(
                Math.max(0, usage.path("promptTokenCount").asInt(0)),
                Math.max(0, usage.path("candidatesTokenCount").asInt(0)),
                Math.max(0, usage.path("thoughtsTokenCount").asInt(0)),
                Math.max(0, usage.path("cachedContentTokenCount").asInt(0))
        );
    }

    private String cleanJsonOutput(String rawText) {
        if (!StringUtils.hasText(rawText)) {
            return "";
        }
        String cleaned = rawText.trim();
        if (cleaned.startsWith("```json")) {
            cleaned = cleaned.substring(7);
        } else if (cleaned.startsWith("```")) {
            cleaned = cleaned.substring(3);
        }
        if (cleaned.endsWith("```")) {
            cleaned = cleaned.substring(0, cleaned.length() - 3);
        }
        return cleaned.trim();
    }

    private String extractErrorMessage(String errorBody) {
        if (!StringUtils.hasText(errorBody)) {
            return "Lỗi không xác định";
        }
        try {
            JsonNode node = objectMapper.readTree(errorBody);
            if (node.has("error") && node.get("error").has("message")) {
                return node.get("error").get("message").asText();
            }
        } catch (Exception ignored) {
        }
        return errorBody.length() > 300 ? errorBody.substring(0, 300) : errorBody;
    }

    private static final class ThinkingConfigUnsupportedException extends RuntimeException {
    }
}
