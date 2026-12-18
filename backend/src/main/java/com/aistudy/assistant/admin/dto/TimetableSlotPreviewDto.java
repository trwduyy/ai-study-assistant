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
public class TimetableSlotPreviewDto {
    private int rowNumber;
    private String subjectName;
    private String className;
    private String teacherEmail;
    private String teacherName;
    private List<String> studentCodes;
    private Integer dayOfWeek;
    private String dayOfWeekLabel;
    private String startTime;
    private String endTime;
    private String startDate;
    private String endDate;
    private String room;
    private int generatedEventCount;
    private boolean valid;
    private List<String> errors;
}
