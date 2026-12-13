package com.aistudy.assistant.ai.worker;

import com.aistudy.assistant.ai.dto.AiJobResponse;

/**
 * Domain event published when an AI job finishes immediately (e.g., cache hit) inside a transaction.
 */
public record AiJobCompletedEvent(Long userId, AiJobResponse jobResponse) {
}
