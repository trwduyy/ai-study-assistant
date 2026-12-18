package com.aistudy.assistant.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TimetableImportPreviewResponse {
    private Long importId;
    private String fileName;
    private int totalRows;
    private int validRowCount;
    private int errorCount;
    private int classroomCount;
    private int totalEventsToCreate;
    private boolean hasConflict;
    private boolean canConfirm;
    private List<TimetableClassGroupPreviewDto> classGroups;
    private List<TimetableSlotPreviewDto> slots;
    private List<ImportRowErrorDto> errors;
    private List<TimetableConflictDto> teacherConflicts;
    private List<TimetableConflictDto> studentConflicts;
}
