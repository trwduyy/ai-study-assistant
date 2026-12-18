package com.aistudy.assistant.learning.dto;

import java.util.List;

public record SyncClassMaterialsRequest(
        List<Long> classIds,
        List<Long> classMaterialIds,
        Long targetCourseId
) {
}
