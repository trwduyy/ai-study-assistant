package com.aistudy.assistant.ai.dto;

import java.time.LocalDate;

public record GenerateStudyPlanRequest(
        Long goalId,
        LocalDate fromDate,
        LocalDate toDate,
        Boolean includeAllGoals
) {
}
