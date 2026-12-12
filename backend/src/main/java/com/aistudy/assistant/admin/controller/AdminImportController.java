package com.aistudy.assistant.admin.controller;

import com.aistudy.assistant.admin.dto.AdminImportConfirmResponse;
import com.aistudy.assistant.admin.dto.ConfirmAdminImportRequest;
import com.aistudy.assistant.admin.dto.StudentImportPreviewResponse;
import com.aistudy.assistant.admin.dto.TeacherImportPreviewResponse;
import com.aistudy.assistant.admin.dto.TimetableImportPreviewResponse;
import com.aistudy.assistant.admin.service.AdminImportService;
import com.aistudy.assistant.common.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/admin/imports")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Admin Excel Imports", description = "Import sinh viên, giảng viên và thời khóa biểu từ tệp Excel (.xlsx)")
@SecurityRequirement(name = "BearerAuth")
public class AdminImportController {

    private static final MediaType XLSX_MEDIA_TYPE =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final AdminImportService adminImportService;

    // -------------------------------------------------------------------------
    // Students Import
    // -------------------------------------------------------------------------

    @GetMapping("/students/template")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Tải tệp mẫu Excel (.xlsx) import sinh viên")
    public ResponseEntity<byte[]> downloadStudentsTemplate() {
        return buildXlsxResponse(adminImportService.getStudentsTemplate(), "mau_sinh_vien_CT8A_CT8B.xlsx");
    }

    @PostMapping(value = "/students/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Xem trước và kiểm tra dữ liệu import sinh viên từ tệp Excel (.xlsx)")
    public ResponseEntity<ApiResponse<StudentImportPreviewResponse>> previewStudents(
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(ApiResponse.success(adminImportService.previewStudentsImport(file)));
    }

    @PostMapping("/students/confirm")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Xác nhận import tài khoản sinh viên từ phiên preview")
    public ResponseEntity<ApiResponse<AdminImportConfirmResponse>> confirmStudents(
            @Valid @RequestBody ConfirmAdminImportRequest request) {
        return ResponseEntity.ok(ApiResponse.success(adminImportService.confirmStudentsImport(request)));
    }

    // -------------------------------------------------------------------------
    // Teachers Import
    // -------------------------------------------------------------------------

    @GetMapping("/teachers/template")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Tải tệp mẫu Excel (.xlsx) import giảng viên")
    public ResponseEntity<byte[]> downloadTeachersTemplate() {
        return buildXlsxResponse(adminImportService.getTeachersTemplate(), "mau_giang_vien.xlsx");
    }

    @PostMapping(value = "/teachers/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Xem trước và kiểm tra dữ liệu import giảng viên từ tệp Excel (.xlsx)")
    public ResponseEntity<ApiResponse<TeacherImportPreviewResponse>> previewTeachers(
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(ApiResponse.success(adminImportService.previewTeachersImport(file)));
    }

    @PostMapping("/teachers/confirm")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Xác nhận import tài khoản giảng viên từ phiên preview")
    public ResponseEntity<ApiResponse<AdminImportConfirmResponse>> confirmTeachers(
            @Valid @RequestBody ConfirmAdminImportRequest request) {
        return ResponseEntity.ok(ApiResponse.success(adminImportService.confirmTeachersImport(request)));
    }

    // -------------------------------------------------------------------------
    // Timetable & Classrooms Import
    // -------------------------------------------------------------------------

    @GetMapping("/timetable/template")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Tải tệp mẫu Excel (.xlsx) import thời khóa biểu và lớp học")
    public ResponseEntity<byte[]> downloadTimetableTemplate() {
        return buildXlsxResponse(adminImportService.getTimetableTemplate(), "mau_thoi_khoa_bieu.xlsx");
    }

    @PostMapping(value = "/timetable/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Xem trước, gộp lớp và phát hiện trùng giờ khi import thời khóa biểu (.xlsx)")
    public ResponseEntity<ApiResponse<TimetableImportPreviewResponse>> previewTimetable(
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(ApiResponse.success(adminImportService.previewTimetableImport(file)));
    }

    @PostMapping("/timetable/confirm")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Xác nhận tạo lớp học, thêm thành viên và sinh lịch học từ phiên preview")
    public ResponseEntity<ApiResponse<AdminImportConfirmResponse>> confirmTimetable(
            @Valid @RequestBody ConfirmAdminImportRequest request) {
        return ResponseEntity.ok(ApiResponse.success(adminImportService.confirmTimetableImport(request)));
    }

    private ResponseEntity<byte[]> buildXlsxResponse(byte[] bytes, String filename) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(XLSX_MEDIA_TYPE);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        return ResponseEntity.ok().headers(headers).body(bytes);
    }
}
