package com.aistudy.assistant.learning.dto;

import com.aistudy.assistant.learning.entity.QuestionType;

import java.util.List;

public record QuizPreviewQuestionDto(
        Long id,
        Long topicId,
        Integer position,
        String content,
        QuestionType type,
        String explanation,
        List<ReviewOptionDto> options
) {
}
