package com.aistudy.assistant.admin.controller;

import com.aistudy.assistant.admin.dto.AdminClassroomDetailResponse;
import com.aistudy.assistant.admin.dto.AdminClassroomResponse;
import com.aistudy.assistant.admin.dto.AdminTransferClassOwnerRequest;
import com.aistudy.assistant.admin.dto.AdminUpdateClassroomRequest;
import com.aistudy.assistant.admin.dto.AuditLogResponse;
import com.aistudy.assistant.admin.dto.ReportResponse;
import com.aistudy.assistant.admin.dto.ResolveReportRequest;
import com.aistudy.assistant.admin.dto.SystemSettingResponse;
import com.aistudy.assistant.admin.dto.UpdateSystemSettingsRequest;
import com.aistudy.assistant.admin.entity.ReportStatus;
import com.aistudy.assistant.admin.service.AdminService;
import com.aistudy.assistant.classroom.dto.AddCoTeacherRequest;
import com.aistudy.assistant.classroom.dto.ClassMemberResponse;
import com.aistudy.assistant.classroom.dto.CreateClassroomRequest;
import com.aistudy.assistant.classroom.dto.UpdateClassroomStatusRequest;
import com.aistudy.assistant.classroom.entity.ClassRole;
import com.aistudy.assistant.classroom.entity.ClassroomStatus;
import com.aistudy.assistant.common.dto.ApiResponse;
import com.aistudy.assistant.common.dto.PageMeta;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Administrative governance endpoints protected by strict {@code ROLE_ADMIN} authorization.
 */
@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Admin Governance V2", description = "Quản trị lớp học, báo cáo, cấu hình hệ thống và audit log")
@SecurityRequirement(name = "BearerAuth")
public class AdminController {

    private final AdminService adminService;

    @GetMapping("/classes")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Danh sách toàn bộ lớp học kèm số lượng thành viên (Admin)")
    public ResponseEntity<ApiResponse<List<AdminClassroomResponse>>> listClasses(
            @RequestParam(value = "status", required = false) ClassroomStatus status,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "subject", required = false) String subject,
            @RequestParam(value = "ownerId", required = false) Long ownerId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<AdminClassroomResponse> page = adminService.listClasses(status, keyword, subject, ownerId, pageable);
        return ResponseEntity.ok(ApiResponse.success(page.getContent(), PageMeta.ofPage(page)));
    }

    @GetMapping("/classes/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Xem chi tiết lớp học, chủ nhiệm, đồng giảng dạy, thống kê và báo cáo liên quan (Admin)")
    public ResponseEntity<ApiResponse<AdminClassroomDetailResponse>> getClassroomDetail(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(adminService.getClassroomDetail(id)));
    }

    @PostMapping("/classes")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Tạo lớp học mới và gán giảng viên chủ nhiệm (Admin)")
    public ResponseEntity<ApiResponse<AdminClassroomResponse>> createClassroom(
            @Valid @RequestBody CreateClassroomRequest request) {
        AdminClassroomResponse response = adminService.createClassroom(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(response));
    }

    @PutMapping("/classes/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Cập nhật thông tin lớp học và tùy chọn chuyển chủ nhiệm (Admin)")
    public ResponseEntity<ApiResponse<AdminClassroomResponse>> updateClassroom(
            @PathVariable Long id,
            @Valid @RequestBody AdminUpdateClassroomRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatchHeader) {
        Integer ifMatchVersion = parseIfMatchVersion(ifMatchHeader);
        return ResponseEntity.ok(ApiResponse.success(
                adminService.updateClassroom(id, request, ifMatchVersion)
        ));
    }

    @PutMapping("/classes/{id}/owner")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Gán hoặc chuyển giảng viên chủ nhiệm OWNER_TEACHER của lớp (Admin)")
    public ResponseEntity<ApiResponse<AdminClassroomDetailResponse>> transferClassroomOwner(
            @PathVariable Long id,
            @Valid @RequestBody AdminTransferClassOwnerRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatchHeader) {
        Integer ifMatchVersion = parseIfMatchVersion(ifMatchHeader);
        return ResponseEntity.ok(ApiResponse.success(
                adminService.transferClassroomOwner(id, request, ifMatchVersion)
        ));
    }

    @PutMapping("/classes/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Khóa, mở khóa hoặc lưu trữ lớp học (Admin)")
    public ResponseEntity<ApiResponse<AdminClassroomResponse>> updateClassroomStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateClassroomStatusRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatchHeader) {
        Integer ifMatchVersion = parseIfMatchVersion(ifMatchHeader);
        return ResponseEntity.ok(ApiResponse.success(
                adminService.updateClassroomStatus(id, request, ifMatchVersion)
        ));
    }

    @GetMapping("/classes/{id}/members")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Danh sách thành viên ACTIVE trong lớp học (Admin)")
    public ResponseEntity<ApiResponse<List<ClassMemberResponse>>> getClassroomMembers(
            @PathVariable Long id,
            @RequestParam(value = "role", required = false) ClassRole role,
            @PageableDefault(size = 20, sort = "joinedAt", direction = Sort.Direction.ASC) Pageable pageable) {
        Page<ClassMemberResponse> page = adminService.getClassroomMembers(id, role, pageable);
        return ResponseEntity.ok(ApiResponse.success(page.getContent(), PageMeta.ofPage(page)));
    }

    @PostMapping("/classes/{id}/co-teachers")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Thêm giảng viên đồng giảng dạy vào lớp học (Admin)")
    public ResponseEntity<ApiResponse<ClassMemberResponse>> addClassroomCoTeacher(
            @PathVariable Long id,
            @Valid @RequestBody AddCoTeacherRequest request) {
        ClassMemberResponse response = adminService.addClassroomCoTeacher(id, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(response));
    }

    @DeleteMapping("/classes/{id}/members/{userId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Gỡ thành viên khỏi lớp học và thu hồi quyền phòng chat (Admin)")
    public ResponseEntity<ApiResponse<Void>> removeClassroomMember(
            @PathVariable Long id,
            @PathVariable Long userId) {
        adminService.removeClassroomMember(id, userId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/reports")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Danh sách báo cáo từ người dùng (Admin)")
    public ResponseEntity<ApiResponse<List<ReportResponse>>> listReports(
            @RequestParam(value = "status", required = false) ReportStatus status,
            @RequestParam(value = "type", required = false) String type,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<ReportResponse> page = adminService.listReports(status, type, pageable);
        return ResponseEntity.ok(ApiResponse.success(page.getContent(), PageMeta.ofPage(page)));
    }

    @PutMapping("/reports/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Cập nhật trạng thái xử lý báo cáo (Admin)")
    public ResponseEntity<ApiResponse<ReportResponse>> resolveReport(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ResolveReportRequest request) {
        return ResponseEntity.ok(ApiResponse.success(adminService.resolveReport(id, request)));
    }

    @GetMapping("/settings")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Xem danh sách cấu hình hệ thống (Admin)")
    public ResponseEntity<ApiResponse<List<SystemSettingResponse>>> getSettings() {
        return ResponseEntity.ok(ApiResponse.success(adminService.getSettings()));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Cập nhật cấu hình hệ thống (Admin)")
    public ResponseEntity<ApiResponse<List<SystemSettingResponse>>> updateSettings(
            @Valid @RequestBody UpdateSystemSettingsRequest request) {
        return ResponseEntity.ok(ApiResponse.success(adminService.updateSettings(request)));
    }

    @GetMapping("/audit-logs")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Tra cứu nhật ký audit hệ thống (Admin)")
    public ResponseEntity<ApiResponse<List<AuditLogResponse>>> listAuditLogs(
            @RequestParam(value = "userId", required = false) Long userId,
            @RequestParam(value = "action", required = false) String action,
            @PageableDefault(size = 30, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<AuditLogResponse> page = adminService.listAuditLogs(userId, action, pageable);
        return ResponseEntity.ok(ApiResponse.success(page.getContent(), PageMeta.ofPage(page)));
    }

    private Integer parseIfMatchVersion(String ifMatchHeader) {
        if (!StringUtils.hasText(ifMatchHeader)) {
            return null;
        }
        String normalized = ifMatchHeader.trim();
        if (normalized.startsWith("W/")) {
            normalized = normalized.substring(2).trim();
        }
        if (normalized.startsWith("\"") && normalized.endsWith("\"") && normalized.length() >= 2) {
            normalized = normalized.substring(1, normalized.length() - 1).trim();
        }
        try {
            return Integer.parseInt(normalized);
        } catch (NumberFormatException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Header If-Match phải là số nguyên version hợp lệ.");
        }
    }
}
