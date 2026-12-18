package com.aistudy.assistant.learning.dto;

import com.aistudy.assistant.learning.entity.QuizDifficulty;

import java.util.List;

public record QuizPreviewResponse(
        Long id,
        Long courseId,
        String title,
        QuizDifficulty difficulty,
        Integer questionCount,
        Integer version,
        List<QuizPreviewQuestionDto> questions
) {
}
