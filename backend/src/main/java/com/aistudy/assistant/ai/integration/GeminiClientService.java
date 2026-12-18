package com.aistudy.assistant.ai.integration;

import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * HTTP client abstraction for invoking the configured Gemini AI provider (generation and embeddings).
 */
public interface GeminiClientService {

    enum GeminiTask {
        CHAT,
        EXPLAIN,
        SUMMARY_SHORT,
        SUMMARY_MAP,
        SUMMARY_MEDIUM,
        SUMMARY_DETAILED,
        FLASHCARD,
        QUIZ,
        PLAN
    }

    record TokenUsage(
            int promptTokens,
            int outputTokens,
            int thoughtsTokens,
            int cachedTokens
    ) {
        public static final TokenUsage EMPTY = new TokenUsage(0, 0, 0, 0);

        public TokenUsage plus(TokenUsage other) {
            if (other == null) {
                return this;
            }
            return new TokenUsage(
                    this.promptTokens + Math.max(0, other.promptTokens),
                    this.outputTokens + Math.max(0, other.outputTokens),
                    this.thoughtsTokens + Math.max(0, other.thoughtsTokens),
                    this.cachedTokens + Math.max(0, other.cachedTokens)
            );
        }
    }

    record GeminiGenerationResult(
            String content,
            String model,
            TokenUsage usage
    ) {
    }

    String generateText(String systemPrompt, String userPrompt);

    default String generateText(String modelOverride, String systemPrompt, String userPrompt) {
        return generateText(systemPrompt, userPrompt);
    }

    default GeminiGenerationResult generateTextWithMetadata(
            GeminiTask task,
            String modelOverride,
            String systemPrompt,
            String userPrompt) {
        String targetModel = (modelOverride != null && !modelOverride.isBlank()) ? modelOverride.trim() : getModel();
        String defaultModel = getModel();
        String text = (targetModel != null && !targetModel.equals(defaultModel))
                ? generateText(targetModel, systemPrompt, userPrompt)
                : generateText(systemPrompt, userPrompt);
        return new GeminiGenerationResult(text, targetModel, TokenUsage.EMPTY);
    }

    default GeminiGenerationResult streamGenerateText(
            GeminiTask task,
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            Consumer<String> deltaConsumer) {
        return streamGenerateText(task, modelOverride, systemPrompt, userPrompt, deltaConsumer, () -> false);
    }

    default GeminiGenerationResult streamGenerateText(
            GeminiTask task,
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            Consumer<String> deltaConsumer,
            BooleanSupplier cancelledCheck) {
        if (cancelledCheck != null && cancelledCheck.getAsBoolean()) {
            String targetModel = (modelOverride != null && !modelOverride.isBlank()) ? modelOverride.trim() : getModel();
            return new GeminiGenerationResult("", targetModel, TokenUsage.EMPTY);
        }
        GeminiGenerationResult result = generateTextWithMetadata(task, modelOverride, systemPrompt, userPrompt);
        if (result != null && result.content() != null && !result.content().isEmpty()
                && deltaConsumer != null && (cancelledCheck == null || !cancelledCheck.getAsBoolean())) {
            deltaConsumer.accept(result.content());
        }
        return result;
    }

    String generateStructuredJson(String systemPrompt, String userPrompt, Map<String, Object> jsonSchema);

    default String generateStructuredJson(
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            Map<String, Object> jsonSchema) {
        return generateStructuredJson(systemPrompt, userPrompt, jsonSchema);
    }

    default GeminiGenerationResult generateStructuredJsonWithMetadata(
            GeminiTask task,
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            Map<String, Object> jsonSchema) {
        String targetModel = (modelOverride != null && !modelOverride.isBlank()) ? modelOverride.trim() : getModel();
        String defaultModel = getModel();
        String json = (targetModel != null && !targetModel.equals(defaultModel))
                ? generateStructuredJson(targetModel, systemPrompt, userPrompt, jsonSchema)
                : generateStructuredJson(systemPrompt, userPrompt, jsonSchema);
        return new GeminiGenerationResult(json, targetModel, TokenUsage.EMPTY);
    }

    default GeminiGenerationResult streamStructuredJson(
            GeminiTask task,
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            Map<String, Object> jsonSchema,
            Consumer<String> deltaConsumer) {
        return streamStructuredJson(task, modelOverride, systemPrompt, userPrompt, jsonSchema, deltaConsumer, () -> false);
    }

    default GeminiGenerationResult streamStructuredJson(
            GeminiTask task,
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            Map<String, Object> jsonSchema,
            Consumer<String> deltaConsumer,
            BooleanSupplier cancelledCheck) {
        if (cancelledCheck != null && cancelledCheck.getAsBoolean()) {
            String targetModel = (modelOverride != null && !modelOverride.isBlank()) ? modelOverride.trim() : getModel();
            return new GeminiGenerationResult("", targetModel, TokenUsage.EMPTY);
        }
        GeminiGenerationResult result = generateStructuredJsonWithMetadata(
                task, modelOverride, systemPrompt, userPrompt, jsonSchema
        );
        if (result != null && result.content() != null && !result.content().isEmpty()
                && deltaConsumer != null && (cancelledCheck == null || !cancelledCheck.getAsBoolean())) {
            deltaConsumer.accept(result.content());
        }
        return result;
    }

    float[] embedText(String text);

    List<float[]> embedBatch(List<String> texts);

    boolean isConfigured();

    String getModel();

    default String getFastModel() {
        return getModel();
    }

    default String getReasoningModel() {
        return getModel();
    }

    String getEmbeddingModel();
}
