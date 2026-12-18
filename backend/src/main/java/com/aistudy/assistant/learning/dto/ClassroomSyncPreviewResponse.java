package com.aistudy.assistant.learning.dto;

import java.time.Instant;
import java.util.List;

public record ClassroomSyncPreviewResponse(
        int totalClassrooms,
        int totalMaterials,
        int unsyncedCount,
        List<ClassroomSyncGroup> classrooms
) {
    public record ClassroomSyncGroup(
            Long classId,
            String className,
            String role,
            int totalCount,
            int unsyncedCount,
            List<ClassroomMaterialSyncItem> materials
    ) {
    }

    public record ClassroomMaterialSyncItem(
            Long classMaterialId,
            Long classId,
            String fileName,
            String mimeType,
            Long sizeBytes,
            String uploaderName,
            Instant createdAt,
            boolean alreadySynced,
            Long syncedMaterialId
    ) {
    }
}
