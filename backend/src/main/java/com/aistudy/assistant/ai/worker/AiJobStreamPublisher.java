package com.aistudy.assistant.ai.worker;

import com.aistudy.assistant.ai.dto.AiJobStreamEvent;
import com.aistudy.assistant.ai.entity.AiJobType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

/**
 * Publishes progressive AI job streaming events to the owning user's {@code /queue/ai-job-stream} destination.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiJobStreamPublisher {

    public static final String USER_JOB_STREAM_DESTINATION = "/queue/ai-job-stream";

    private final SimpMessagingTemplate messagingTemplate;

    public void publish(Long userId, AiJobStreamEvent event) {
        if (messagingTemplate == null || userId == null || event == null) {
            return;
        }
        try {
            messagingTemplate.convertAndSendToUser(
                    String.valueOf(userId),
                    USER_JOB_STREAM_DESTINATION,
                    event
            );
        } catch (Exception ex) {
            log.warn("Failed to push AI job stream event {} for job {}: {}",
                    event.eventType(), event.jobId(), ex.getMessage());
        }
    }

    public void publishStage(
            Long userId,
            String jobId,
            AiJobType jobType,
            String stageMessage,
            Integer completedCount,
            Integer totalExpected,
            Integer attempt) {
        publish(userId, AiJobStreamEvent.stage(jobId, jobType, stageMessage, completedCount, totalExpected, attempt));
    }

    public void publishTextDelta(
            Long userId,
            String jobId,
            AiJobType jobType,
            String textDelta,
            Integer attempt) {
        if (textDelta == null || textDelta.isEmpty()) {
            return;
        }
        publish(userId, AiJobStreamEvent.textDelta(jobId, jobType, textDelta, attempt));
    }

    public void publishItemReady(
            Long userId,
            String jobId,
            AiJobType jobType,
            Object item,
            Integer completedCount,
            Integer totalExpected,
            Integer attempt) {
        if (item == null) {
            return;
        }
        publish(userId, AiJobStreamEvent.itemReady(jobId, jobType, item, completedCount, totalExpected, attempt));
    }

    public void publishReset(
            Long userId,
            String jobId,
            AiJobType jobType,
            String stageMessage,
            Integer totalExpected,
            Integer attempt) {
        publish(userId, AiJobStreamEvent.reset(jobId, jobType, stageMessage, totalExpected, attempt));
    }
}
