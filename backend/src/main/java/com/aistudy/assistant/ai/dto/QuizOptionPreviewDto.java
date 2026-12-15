package com.aistudy.assistant.ai.dto;

/**
 * Sanitized quiz option preview DTO used during live streaming (excludes {@code isCorrect}).
 */
public record QuizOptionPreviewDto(
        String label,
        String content
) {
}
