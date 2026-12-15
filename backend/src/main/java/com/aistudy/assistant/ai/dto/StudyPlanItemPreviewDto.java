package com.aistudy.assistant.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Study plan item preview DTO emitted progressively during AI plan generation.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record StudyPlanItemPreviewDto(
        String title,
        String description,
        String plannedStart,
        String plannedEnd
) {
}
