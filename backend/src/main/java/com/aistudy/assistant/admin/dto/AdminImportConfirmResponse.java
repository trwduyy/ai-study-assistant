package com.aistudy.assistant.admin.dto;

import com.aistudy.assistant.admin.entity.AdminImportType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminImportConfirmResponse {
    private Long importId;
    private AdminImportType importType;
    private int createdUsers;
    private int createdClassrooms;
    private int createdEvents;
    private int enrolledStudents;
    private String message;
}
