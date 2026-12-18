package com.aistudy.assistant.assignment.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Result payload after submitting and auto-grading a quiz-based classroom assignment.
 */
public record SubmitAssignmentQuizResultResponse(
        Long submissionId,
        Long attemptId,
        Long assignmentId,
        BigDecimal score,
        BigDecimal maxScore,
        Integer correctCount,
        Integer totalQuestions,
        Boolean late,
        Instant submittedAt
) {
}
