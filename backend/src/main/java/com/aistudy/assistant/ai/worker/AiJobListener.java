package com.aistudy.assistant.ai.worker;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Dispatches newly queued or immediately completed AI jobs only after the enclosing transaction commits.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiJobListener {

    private final AiJobWorker aiJobWorker;
    private final SimpMessagingTemplate messagingTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAiJobCreated(AiJobCreatedEvent event) {
        aiJobWorker.processJobAsync(event.jobId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAiJobCompleted(AiJobCompletedEvent event) {
        if (event.userId() == null || event.jobResponse() == null) {
            return;
        }
        try {
            messagingTemplate.convertAndSendToUser(
                    String.valueOf(event.userId()),
                    "/queue/ai-jobs",
                    event.jobResponse()
            );
        } catch (Exception ex) {
            log.warn("Failed to push immediate WebSocket completion for AI job {}: {}",
                    event.jobResponse().jobId(), ex.getMessage());
        }
    }
}
