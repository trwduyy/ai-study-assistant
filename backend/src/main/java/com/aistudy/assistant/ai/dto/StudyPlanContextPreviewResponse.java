package com.aistudy.assistant.ai.dto;

import java.time.LocalDate;

public record StudyPlanContextPreviewResponse(
        Long goalId,
        String goalTitle,
        LocalDate fromDate,
        LocalDate toDate,
        int busyEventCount,
        int dueAssignmentCount,
        int weakTopicCount,
        boolean hasPersonalizationData
) {
}
