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
public class StudentImportPreviewResponse {
    private Long importId;
    private String fileName;
    private int totalRows;
    private int validCount;
    private int errorCount;
    private boolean canConfirm;
    private List<StudentImportRowDto> rows;
    private List<ImportRowErrorDto> errors;
}
