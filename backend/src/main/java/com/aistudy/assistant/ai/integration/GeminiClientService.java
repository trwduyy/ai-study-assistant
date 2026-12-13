package com.aistudy.assistant.ai.integration;

import java.util.List;
import java.util.Map;

/**
 * HTTP client abstraction for invoking the configured Gemini AI provider (generation and embeddings).
 */
public interface GeminiClientService {

    String generateText(String systemPrompt, String userPrompt);

    default String generateText(String modelOverride, String systemPrompt, String userPrompt) {
        return generateText(systemPrompt, userPrompt);
    }

    String generateStructuredJson(String systemPrompt, String userPrompt, Map<String, Object> jsonSchema);

    default String generateStructuredJson(
            String modelOverride,
            String systemPrompt,
            String userPrompt,
            Map<String, Object> jsonSchema) {
        return generateStructuredJson(systemPrompt, userPrompt, jsonSchema);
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
