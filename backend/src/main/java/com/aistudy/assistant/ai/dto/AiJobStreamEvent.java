package com.aistudy.assistant.ai.dto;

import com.aistudy.assistant.ai.entity.AiJobType;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Real-time progressive streaming payload delivered to {@code /user/queue/ai-job-stream}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AiJobStreamEvent(
        String jobId,
        AiJobType jobType,
        AiJobStreamEventType eventType,
        String stageMessage,
        String textDelta,
        Object item,
        Integer completedCount,
        Integer totalExpected,
        Integer attempt
) {

    public static AiJobStreamEvent stage(
            String jobId,
            AiJobType jobType,
            String stageMessage,
            Integer completedCount,
            Integer totalExpected,
            Integer attempt) {
        return new AiJobStreamEvent(
                jobId,
                jobType,
                AiJobStreamEventType.STAGE,
                stageMessage,
                null,
                null,
                completedCount,
                totalExpected,
                attempt
        );
    }

    public static AiJobStreamEvent textDelta(
            String jobId,
            AiJobType jobType,
            String textDelta,
            Integer attempt) {
        return new AiJobStreamEvent(
                jobId,
                jobType,
                AiJobStreamEventType.TEXT_DELTA,
                null,
                textDelta,
                null,
                null,
                null,
                attempt
        );
    }

    public static AiJobStreamEvent itemReady(
            String jobId,
            AiJobType jobType,
            Object item,
            Integer completedCount,
            Integer totalExpected,
            Integer attempt) {
        return new AiJobStreamEvent(
                jobId,
                jobType,
                AiJobStreamEventType.ITEM_READY,
                null,
                null,
                item,
                completedCount,
                totalExpected,
                attempt
        );
    }

    public static AiJobStreamEvent reset(
            String jobId,
            AiJobType jobType,
            String stageMessage,
            Integer totalExpected,
            Integer attempt) {
        return new AiJobStreamEvent(
                jobId,
                jobType,
                AiJobStreamEventType.RESET,
                stageMessage,
                null,
                null,
                0,
                totalExpected,
                attempt
        );
    }
}
