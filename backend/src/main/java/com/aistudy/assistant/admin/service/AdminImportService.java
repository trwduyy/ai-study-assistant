package com.aistudy.assistant.admin.service;

import com.aistudy.assistant.admin.dto.AdminImportConfirmResponse;
import com.aistudy.assistant.admin.dto.ConfirmAdminImportRequest;
import com.aistudy.assistant.admin.dto.StudentImportPreviewResponse;
import com.aistudy.assistant.admin.dto.TeacherImportPreviewResponse;
import com.aistudy.assistant.admin.dto.TimetableImportPreviewResponse;
import org.springframework.web.multipart.MultipartFile;

public interface AdminImportService {

    byte[] getStudentsTemplate();

    byte[] getTeachersTemplate();

    byte[] getTimetableTemplate();

    StudentImportPreviewResponse previewStudentsImport(MultipartFile file);

    AdminImportConfirmResponse confirmStudentsImport(ConfirmAdminImportRequest request);

    TeacherImportPreviewResponse previewTeachersImport(MultipartFile file);

    AdminImportConfirmResponse confirmTeachersImport(ConfirmAdminImportRequest request);

    TimetableImportPreviewResponse previewTimetableImport(MultipartFile file);

    AdminImportConfirmResponse confirmTimetableImport(ConfirmAdminImportRequest request);
}
