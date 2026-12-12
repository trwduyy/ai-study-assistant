package com.aistudy.assistant.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TimetableConflictDto {
    /** TEACHER or STUDENT */
    private String conflictType;
    /** EXISTING_DB or IMPORT_FILE */
    private String conflictSource;
    private String personName;
    private String personCode;
    private String personEmail;
    private int sourceRowNumber;
    private String sourceClassName;
    private String conflictingTitle;
    private String conflictingClassName;
    /** dd/MM/yyyy HH:mm */
    private String startTime;
    /** dd/MM/yyyy HH:mm */
    private String endTime;
}
