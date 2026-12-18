package com.aistudy.assistant.ai.service;

import com.aistudy.assistant.ai.integration.GeminiClientService.TokenUsage;
import com.aistudy.assistant.common.filter.TraceIdFilter;
import org.slf4j.Logger;
import org.springframework.util.StringUtils;

/**
 * Emits standardized single-line INFO telemetry logs for AI latency stages and Gemini token accounting.
 * Never logs prompts, API keys, tokens, or document text (NFR-04).
 */
public final class AiTelemetryLogger {

    private AiTelemetryLogger() {
    }

    public static void log(
            Logger logger,
            String traceId,
            String taskType,
            String model,
            boolean cacheHit,
            long dbReadMs,
            long embeddingMs,
            long geminiTotalMs,
            long dbWriteMs,
            long totalMs,
            TokenUsage usage) {
        TokenUsage safeUsage = usage != null ? usage : TokenUsage.EMPTY;
        String safeTraceId = StringUtils.hasText(traceId) ? traceId : TraceIdFilter.currentTraceId();
        String safeModel = StringUtils.hasText(model) ? model : "none";
        logger.info(
                "AI_TELEMETRY traceId={} taskType={} model={} cacheHit={} dbReadMs={} embeddingMs={} geminiTotalMs={} dbWriteMs={} totalMs={} promptTokens={} outputTokens={} thoughtsTokens={} cachedTokens={}",
                safeTraceId,
                taskType,
                safeModel,
                cacheHit,
                Math.max(0L, dbReadMs),
                Math.max(0L, embeddingMs),
                Math.max(0L, geminiTotalMs),
                Math.max(0L, dbWriteMs),
                Math.max(0L, totalMs),
                Math.max(0, safeUsage.promptTokens()),
                Math.max(0, safeUsage.outputTokens()),
                Math.max(0, safeUsage.thoughtsTokens()),
                Math.max(0, safeUsage.cachedTokens())
        );
    }

    public static long elapsedMs(long startNs) {
        return Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
    }
}
