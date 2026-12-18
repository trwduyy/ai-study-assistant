package com.aistudy.assistant.learning.dto;

import java.util.List;

public record SyncClassMaterialsResponse(
        int classroomCount,
        int syncedCount,
        int skippedCount,
        int extractionQueuedCount,
        List<Long> materialIds
) {
}
