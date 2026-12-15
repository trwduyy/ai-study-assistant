package com.aistudy.assistant.ai.dto;

/**
 * Progressive streaming event types emitted over {@code /user/queue/ai-job-stream}.
 */
public enum AiJobStreamEventType {
    STAGE,
    TEXT_DELTA,
    ITEM_READY,
    RESET
}
