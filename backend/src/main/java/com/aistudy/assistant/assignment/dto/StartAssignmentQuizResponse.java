package com.aistudy.assistant.assignment.dto;

import com.aistudy.assistant.learning.dto.QuizTakeQuestionDto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Response payload when a student starts a quiz-based classroom assignment.
 */
public record StartAssignmentQuizResponse(
        Long attemptId,
        Long assignmentId,
        Long quizId,
        String quizTitle,
        BigDecimal maxScore,
        Instant startedAt,
        Integer version,
        List<QuizTakeQuestionDto> questions
) {
}
