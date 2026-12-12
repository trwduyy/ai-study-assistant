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
public class StudentImportRowDto {
    private int rowNumber;
    private String studentCode;
    private String fullName;
    private String email;
    private String administrativeClass;
    private boolean valid;
    private List<String> errors;
}
