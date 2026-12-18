package com.aistudy.assistant.ai.dto;

import java.util.List;

/**
 * Sanitized quiz question preview DTO used during live streaming (excludes answers and explanations).
 */
public record QuizQuestionPreviewDto(
        Integer position,
        String content,
        String type,
        List<QuizOptionPreviewDto> options
) {
}
