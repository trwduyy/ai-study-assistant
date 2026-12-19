package com.aistudy.assistant.assignment.dto;

import com.aistudy.assistant.assignment.entity.ClassTestType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Classroom timed test summary DTO.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClassTestResponse {

    private Long id;
    private Long classId;
    private Long quizId;
    private ClassTestType testType;
    private String title;
    private String instructions;
    private BigDecimal maxScore;
    private Long assignmentId;
    private Instant startAt;
    private Instant endAt;
    private Integer durationMinutes;
    private Integer maxAttempts;
    private Boolean shuffleQuestions;
    private Boolean showScore;
    private Boolean showAnswers;
    private Long myAttemptsUsed;
    private Instant createdAt;
    private Instant updatedAt;
}
