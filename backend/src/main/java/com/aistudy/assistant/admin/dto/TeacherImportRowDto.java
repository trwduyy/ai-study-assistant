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
public class TeacherImportRowDto {
    private int rowNumber;
    private String teacherCode;
    private String fullName;
    private String email;
    private boolean valid;
    private List<String> errors;
}
