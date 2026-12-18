package com.aistudy.assistant.assignment.service;

import com.aistudy.assistant.assignment.dto.StartAssignmentQuizResponse;
import com.aistudy.assistant.assignment.dto.SubmitAssignmentQuizResultResponse;
import com.aistudy.assistant.learning.dto.SubmitAttemptRequest;

/**
 * Handles starting and auto-grading quiz attempts for quiz-based classroom assignments.
 */
public interface AssignmentQuizService {

    StartAssignmentQuizResponse startQuizAttempt(Long assignmentId);

    SubmitAssignmentQuizResultResponse submitQuizAttempt(
            Long assignmentId,
            Long attemptId,
            String idempotencyKey,
            SubmitAttemptRequest request
    );
}
