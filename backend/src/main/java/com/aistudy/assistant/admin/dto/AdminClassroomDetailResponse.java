package com.aistudy.assistant.admin.dto;

import com.aistudy.assistant.classroom.dto.ClassMemberResponse;
import com.aistudy.assistant.classroom.entity.ClassroomStatus;

import java.time.Instant;
import java.util.List;

/**
 * Full administrative classroom detail payload including owner profile, co-teachers,
 * aggregate statistics, and recent classroom-targeted moderation reports.
 */
public record AdminClassroomDetailResponse(
        Long id,
        String code,
        String name,
        String description,
        String subject,
        String avatarUrl,
        Instant startAt,
        Instant endAt,
        ClassroomStatus status,
        AdminClassroomOwnerDto owner,
        List<ClassMemberResponse> coTeachers,
        AdminClassroomStatsDto stats,
        List<ReportResponse> relatedReports,
        Integer version,
        Instant createdAt,
        Instant updatedAt
) {
    public record AdminClassroomOwnerDto(
            Long id,
            String fullName,
            String email,
            String userCode,
            String avatarUrl
    ) {
    }

    public record AdminClassroomStatsDto(
            long totalActiveMembers,
            long studentCount,
            long coTeacherCount,
            long assignmentCount,
            long testCount,
            long openReportCount,
            long totalReportCount
    ) {
    }
}
