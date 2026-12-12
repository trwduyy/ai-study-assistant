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
public class TimetableClassGroupPreviewDto {
    private String className;
    private String subjectName;
    private String teacherEmail;
    private String teacherName;
    private int studentCount;
    private List<String> studentCodes;
    private int weeklySlotCount;
    private int totalEventCount;
    private String startDate;
    private String endDate;
}
