package com.aistudy.assistant.admin.service.impl;

import com.aistudy.assistant.admin.dto.AdminImportConfirmResponse;
import com.aistudy.assistant.admin.dto.ConfirmAdminImportRequest;
import com.aistudy.assistant.admin.dto.ImportRowErrorDto;
import com.aistudy.assistant.admin.dto.StudentImportPreviewResponse;
import com.aistudy.assistant.admin.dto.StudentImportRowDto;
import com.aistudy.assistant.admin.dto.TeacherImportPreviewResponse;
import com.aistudy.assistant.admin.dto.TeacherImportRowDto;
import com.aistudy.assistant.admin.dto.TimetableClassGroupPreviewDto;
import com.aistudy.assistant.admin.dto.TimetableConflictDto;
import com.aistudy.assistant.admin.dto.TimetableImportPreviewResponse;
import com.aistudy.assistant.admin.dto.TimetableSlotPreviewDto;
import com.aistudy.assistant.admin.entity.AdminImport;
import com.aistudy.assistant.admin.entity.AdminImportStatus;
import com.aistudy.assistant.admin.entity.AdminImportType;
import com.aistudy.assistant.admin.repository.AdminImportRepository;
import com.aistudy.assistant.admin.service.AdminExcelTemplateGenerator;
import com.aistudy.assistant.admin.service.AdminImportService;
import com.aistudy.assistant.admin.service.AuditLogService;
import com.aistudy.assistant.classroom.entity.ClassMember;
import com.aistudy.assistant.classroom.entity.ClassMemberStatus;
import com.aistudy.assistant.classroom.entity.ClassRole;
import com.aistudy.assistant.classroom.entity.Classroom;
import com.aistudy.assistant.classroom.entity.ClassroomStatus;
import com.aistudy.assistant.classroom.event.ClassMemberActivatedEvent;
import com.aistudy.assistant.classroom.event.ClassroomCreatedEvent;
import com.aistudy.assistant.classroom.repository.ClassMemberRepository;
import com.aistudy.assistant.classroom.repository.ClassMemberRepository.UserClassMembershipProjection;
import com.aistudy.assistant.classroom.repository.ClassroomRepository;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.entity.UserStatus;
import com.aistudy.assistant.identity.event.UserAdministrativeClassSyncEvent;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.SecurityUtils;
import com.aistudy.assistant.identity.service.impl.UserServiceImpl;
import com.aistudy.assistant.schedule.entity.Event;
import com.aistudy.assistant.schedule.entity.EventSource;
import com.aistudy.assistant.schedule.entity.EventStatus;
import com.aistudy.assistant.schedule.entity.EventType;
import com.aistudy.assistant.schedule.repository.EventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminImportServiceImpl implements AdminImportService {

    private static final long MAX_EXCEL_FILE_BYTES = 10L * 1024L * 1024L;
    private static final String DEFAULT_PASSWORD = UserServiceImpl.DEFAULT_ADMIN_CREATED_PASSWORD;
    private static final String TIMEZONE_ID = "Asia/Ho_Chi_Minh";
    private static final ZoneId VN_ZONE = ZoneId.of(TIMEZONE_ID);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FLEX_DATE_FORMATTER = DateTimeFormatter.ofPattern("d/M/yyyy");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter FLEX_TIME_FORMATTER = DateTimeFormatter.ofPattern("H:mm");
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final String CLASS_CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final int CLASS_CODE_LENGTH = 8;
    private static final int MAX_CODE_GENERATION_ATTEMPTS = 25;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AdminImportRepository adminImportRepository;
    private final UserRepository userRepository;
    private final ClassroomRepository classroomRepository;
    private final ClassMemberRepository classMemberRepository;
    private final EventRepository eventRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditLogService auditLogService;
    private final AdminExcelTemplateGenerator templateGenerator;
    private final ObjectMapper objectMapper;

    @Override
    public byte[] getStudentsTemplate() {
        return templateGenerator.generateStudentsTemplate();
    }

    @Override
    public byte[] getTeachersTemplate() {
        return templateGenerator.generateTeachersTemplate();
    }

    @Override
    public byte[] getTimetableTemplate() {
        return templateGenerator.generateTimetableTemplate();
    }

    // =========================================================================
    // 1. STUDENTS IMPORT
    // =========================================================================

    @Override
    @Transactional
    public StudentImportPreviewResponse previewStudentsImport(MultipartFile file) {
        Long adminUserId = SecurityUtils.currentUserId();
        String fileName = validateExcelFile(file);
        byte[] bytes = readFileBytes(file);

        List<RawStudentRow> rawRows = parseStudentsSheet(bytes);

        Set<String> allEmails = rawRows.stream()
                .map(RawStudentRow::emailLower)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());
        Set<String> allCodes = rawRows.stream()
                .map(RawStudentRow::studentCodeUpper)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());

        Set<String> existingEmails = allEmails.isEmpty()
                ? Set.of()
                : userRepository.findByEmailLowerIn(allEmails).stream()
                        .map(u -> u.getEmail().toLowerCase(Locale.ROOT))
                        .collect(Collectors.toSet());
        Set<String> existingCodes = allCodes.isEmpty()
                ? Set.of()
                : userRepository.findByUserCodeUpperIn(allCodes).stream()
                        .map(u -> u.getUserCode().toUpperCase(Locale.ROOT))
                        .collect(Collectors.toSet());

        Map<String, Integer> seenEmailRows = new HashMap<>();
        Map<String, Integer> seenCodeRows = new HashMap<>();
        List<StudentImportRowDto> rowDtos = new ArrayList<>();
        List<ImportRowErrorDto> allErrors = new ArrayList<>();
        List<StoredStudentRecord> validRecords = new ArrayList<>();

        for (RawStudentRow raw : rawRows) {
            List<String> rowErrors = new ArrayList<>();

            if (!StringUtils.hasText(raw.studentCodeUpper())) {
                addError(raw.rowNumber(), "student_code", "Thiếu mã sinh viên (student_code).", rowErrors, allErrors);
            } else if (raw.studentCodeUpper().length() > 50) {
                addError(raw.rowNumber(), "student_code", "Mã sinh viên tối đa 50 ký tự.", rowErrors, allErrors);
            } else {
                if (existingCodes.contains(raw.studentCodeUpper())) {
                    addError(raw.rowNumber(), "student_code", "Mã sinh viên '" + raw.studentCodeUpper() + "' đã tồn tại trong hệ thống.", rowErrors, allErrors);
                }
                Integer firstRow = seenCodeRows.putIfAbsent(raw.studentCodeUpper(), raw.rowNumber());
                if (firstRow != null) {
                    addError(raw.rowNumber(), "student_code", "Mã sinh viên '" + raw.studentCodeUpper() + "' bị trùng với dòng " + firstRow + " trong tệp.", rowErrors, allErrors);
                }
            }

            if (!StringUtils.hasText(raw.fullName())) {
                addError(raw.rowNumber(), "full_name", "Thiếu họ và tên (full_name).", rowErrors, allErrors);
            } else if (raw.fullName().length() < 2 || raw.fullName().length() > 150) {
                addError(raw.rowNumber(), "full_name", "Họ và tên phải từ 2 đến 150 ký tự.", rowErrors, allErrors);
            }

            if (!StringUtils.hasText(raw.emailLower())) {
                addError(raw.rowNumber(), "email", "Thiếu email.", rowErrors, allErrors);
            } else if (!EMAIL_PATTERN.matcher(raw.emailLower()).matches() || raw.emailLower().length() > 255) {
                addError(raw.rowNumber(), "email", "Email '" + raw.emailLower() + "' không đúng định dạng.", rowErrors, allErrors);
            } else {
                if (existingEmails.contains(raw.emailLower())) {
                    addError(raw.rowNumber(), "email", "Email '" + raw.emailLower() + "' đã tồn tại trong hệ thống.", rowErrors, allErrors);
                }
                Integer firstRow = seenEmailRows.putIfAbsent(raw.emailLower(), raw.rowNumber());
                if (firstRow != null) {
                    addError(raw.rowNumber(), "email", "Email '" + raw.emailLower() + "' bị trùng với dòng " + firstRow + " trong tệp.", rowErrors, allErrors);
                }
            }

            if (!StringUtils.hasText(raw.administrativeClass())) {
                addError(raw.rowNumber(), "administrative_class", "Thiếu lớp hành chính (administrative_class).", rowErrors, allErrors);
            } else if (raw.administrativeClass().length() > 50) {
                addError(raw.rowNumber(), "administrative_class", "Lớp hành chính tối đa 50 ký tự.", rowErrors, allErrors);
            }

            boolean valid = rowErrors.isEmpty();
            if (valid) {
                validRecords.add(new StoredStudentRecord(
                        raw.rowNumber(),
                        raw.studentCodeUpper(),
                        raw.fullName(),
                        raw.emailLower(),
                        raw.administrativeClass()
                ));
            }
            rowDtos.add(StudentImportRowDto.builder()
                    .rowNumber(raw.rowNumber())
                    .studentCode(raw.studentCodeUpper())
                    .fullName(raw.fullName())
                    .email(raw.emailLower())
                    .administrativeClass(raw.administrativeClass())
                    .valid(valid)
                    .errors(rowErrors)
                    .build());
        }

        int errorCount = (int) rowDtos.stream().filter(r -> !r.isValid()).count();
        int validCount = validRecords.size();
        boolean canConfirm = errorCount == 0 && validCount > 0;

        StoredStudentsPayload payload = new StoredStudentsPayload(errorCount, validRecords);
        AdminImport savedImport = saveImportSession(adminUserId, AdminImportType.STUDENTS, fileName, payload);

        return StudentImportPreviewResponse.builder()
                .importId(savedImport.getId())
                .fileName(fileName)
                .totalRows(rowDtos.size())
                .validCount(validCount)
                .errorCount(errorCount)
                .canConfirm(canConfirm)
                .rows(rowDtos)
                .errors(allErrors)
                .build();
    }

    @Override
    @Transactional
    public AdminImportConfirmResponse confirmStudentsImport(ConfirmAdminImportRequest request) {
        Long adminUserId = SecurityUtils.currentUserId();
        AdminImport session = loadPreviewSession(request.getImportId(), AdminImportType.STUDENTS, adminUserId);
        StoredStudentsPayload payload = deserialize(session.getPreviewJson(), StoredStudentsPayload.class);

        if (payload.errorCount() > 0 || payload.records().isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Tệp import sinh viên còn lỗi hoặc không có dòng hợp lệ.");
        }

        List<String> emails = payload.records().stream().map(StoredStudentRecord::email).toList();
        List<String> codes = payload.records().stream().map(StoredStudentRecord::studentCode).toList();

        List<User> dupEmails = userRepository.findByEmailLowerIn(emails);
        if (!dupEmails.isEmpty()) {
            throw new AppException(ErrorCode.EMAIL_EXISTS, "Email đã tồn tại trong hệ thống: " + dupEmails.get(0).getEmail());
        }
        List<User> dupCodes = userRepository.findByUserCodeUpperIn(codes);
        if (!dupCodes.isEmpty()) {
            throw new AppException(ErrorCode.USER_CODE_EXISTS, "Mã sinh viên đã tồn tại trong hệ thống: " + dupCodes.get(0).getUserCode());
        }

        String encodedDefaultPassword = passwordEncoder.encode(DEFAULT_PASSWORD);
        List<User> toSave = payload.records().stream()
                .map(rec -> (User) User.builder()
                        .email(rec.email())
                        .passwordHash(encodedDefaultPassword)
                        .fullName(rec.fullName())
                        .userCode(rec.studentCode())
                        .administrativeClass(rec.administrativeClass())
                        .role(UserRole.STUDENT)
                        .status(UserStatus.ACTIVE)
                        .failedLoginCount(0)
                        .mustChangePassword(true)
                        .build())
                .toList();

        List<User> savedUsers = userRepository.saveAll(toSave);
        eventPublisher.publishEvent(new UserAdministrativeClassSyncEvent(
                savedUsers.stream().map(User::getId).toList()
        ));
        session.setStatus(AdminImportStatus.CONFIRMED);
        adminImportRepository.save(session);

        auditLogService.record(
                adminUserId,
                "ADMIN_IMPORT_STUDENTS",
                "ADMIN_IMPORT",
                session.getId(),
                Map.of("fileName", session.getFileName(), "createdUsers", savedUsers.size())
        );
        log.info("Admin id={} imported {} students via session id={}", adminUserId, savedUsers.size(), session.getId());

        return AdminImportConfirmResponse.builder()
                .importId(session.getId())
                .importType(AdminImportType.STUDENTS)
                .createdUsers(savedUsers.size())
                .message("Đã import thành công " + savedUsers.size() + " tài khoản sinh viên.")
                .build();
    }

    // =========================================================================
    // 2. TEACHERS IMPORT
    // =========================================================================

    @Override
    @Transactional
    public TeacherImportPreviewResponse previewTeachersImport(MultipartFile file) {
        Long adminUserId = SecurityUtils.currentUserId();
        String fileName = validateExcelFile(file);
        byte[] bytes = readFileBytes(file);

        List<RawTeacherRow> rawRows = parseTeachersSheet(bytes);

        Set<String> allEmails = rawRows.stream()
                .map(RawTeacherRow::emailLower)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());
        Set<String> allCodes = rawRows.stream()
                .map(RawTeacherRow::teacherCodeUpper)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());

        Set<String> existingEmails = allEmails.isEmpty()
                ? Set.of()
                : userRepository.findByEmailLowerIn(allEmails).stream()
                        .map(u -> u.getEmail().toLowerCase(Locale.ROOT))
                        .collect(Collectors.toSet());
        Set<String> existingCodes = allCodes.isEmpty()
                ? Set.of()
                : userRepository.findByUserCodeUpperIn(allCodes).stream()
                        .map(u -> u.getUserCode().toUpperCase(Locale.ROOT))
                        .collect(Collectors.toSet());

        Map<String, Integer> seenEmailRows = new HashMap<>();
        Map<String, Integer> seenCodeRows = new HashMap<>();
        List<TeacherImportRowDto> rowDtos = new ArrayList<>();
        List<ImportRowErrorDto> allErrors = new ArrayList<>();
        List<StoredTeacherRecord> validRecords = new ArrayList<>();

        for (RawTeacherRow raw : rawRows) {
            List<String> rowErrors = new ArrayList<>();

            if (StringUtils.hasText(raw.teacherCodeUpper())) {
                if (raw.teacherCodeUpper().length() > 50) {
                    addError(raw.rowNumber(), "teacher_code", "Mã giảng viên tối đa 50 ký tự.", rowErrors, allErrors);
                } else {
                    if (existingCodes.contains(raw.teacherCodeUpper())) {
                        addError(raw.rowNumber(), "teacher_code", "Mã giảng viên '" + raw.teacherCodeUpper() + "' đã tồn tại trong hệ thống.", rowErrors, allErrors);
                    }
                    Integer firstRow = seenCodeRows.putIfAbsent(raw.teacherCodeUpper(), raw.rowNumber());
                    if (firstRow != null) {
                        addError(raw.rowNumber(), "teacher_code", "Mã giảng viên '" + raw.teacherCodeUpper() + "' bị trùng với dòng " + firstRow + " trong tệp.", rowErrors, allErrors);
                    }
                }
            }

            if (!StringUtils.hasText(raw.fullName())) {
                addError(raw.rowNumber(), "full_name", "Thiếu họ và tên (full_name).", rowErrors, allErrors);
            } else if (raw.fullName().length() < 2 || raw.fullName().length() > 150) {
                addError(raw.rowNumber(), "full_name", "Họ và tên phải từ 2 đến 150 ký tự.", rowErrors, allErrors);
            }

            if (!StringUtils.hasText(raw.emailLower())) {
                addError(raw.rowNumber(), "email", "Thiếu email.", rowErrors, allErrors);
            } else if (!EMAIL_PATTERN.matcher(raw.emailLower()).matches() || raw.emailLower().length() > 255) {
                addError(raw.rowNumber(), "email", "Email '" + raw.emailLower() + "' không đúng định dạng.", rowErrors, allErrors);
            } else {
                if (existingEmails.contains(raw.emailLower())) {
                    addError(raw.rowNumber(), "email", "Email '" + raw.emailLower() + "' đã tồn tại trong hệ thống.", rowErrors, allErrors);
                }
                Integer firstRow = seenEmailRows.putIfAbsent(raw.emailLower(), raw.rowNumber());
                if (firstRow != null) {
                    addError(raw.rowNumber(), "email", "Email '" + raw.emailLower() + "' bị trùng với dòng " + firstRow + " trong tệp.", rowErrors, allErrors);
                }
            }

            boolean valid = rowErrors.isEmpty();
            if (valid) {
                validRecords.add(new StoredTeacherRecord(
                        raw.rowNumber(),
                        StringUtils.hasText(raw.teacherCodeUpper()) ? raw.teacherCodeUpper() : null,
                        raw.fullName(),
                        raw.emailLower()
                ));
            }
            rowDtos.add(TeacherImportRowDto.builder()
                    .rowNumber(raw.rowNumber())
                    .teacherCode(raw.teacherCodeUpper())
                    .fullName(raw.fullName())
                    .email(raw.emailLower())
                    .valid(valid)
                    .errors(rowErrors)
                    .build());
        }

        int errorCount = (int) rowDtos.stream().filter(r -> !r.isValid()).count();
        int validCount = validRecords.size();
        boolean canConfirm = errorCount == 0 && validCount > 0;

        StoredTeachersPayload payload = new StoredTeachersPayload(errorCount, validRecords);
        AdminImport savedImport = saveImportSession(adminUserId, AdminImportType.TEACHERS, fileName, payload);

        return TeacherImportPreviewResponse.builder()
                .importId(savedImport.getId())
                .fileName(fileName)
                .totalRows(rowDtos.size())
                .validCount(validCount)
                .errorCount(errorCount)
                .canConfirm(canConfirm)
                .rows(rowDtos)
                .errors(allErrors)
                .build();
    }

    @Override
    @Transactional
    public AdminImportConfirmResponse confirmTeachersImport(ConfirmAdminImportRequest request) {
        Long adminUserId = SecurityUtils.currentUserId();
        AdminImport session = loadPreviewSession(request.getImportId(), AdminImportType.TEACHERS, adminUserId);
        StoredTeachersPayload payload = deserialize(session.getPreviewJson(), StoredTeachersPayload.class);

        if (payload.errorCount() > 0 || payload.records().isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Tệp import giảng viên còn lỗi hoặc không có dòng hợp lệ.");
        }

        List<String> emails = payload.records().stream().map(StoredTeacherRecord::email).toList();
        List<String> codes = payload.records().stream()
                .map(StoredTeacherRecord::teacherCode)
                .filter(StringUtils::hasText)
                .toList();

        List<User> dupEmails = userRepository.findByEmailLowerIn(emails);
        if (!dupEmails.isEmpty()) {
            throw new AppException(ErrorCode.EMAIL_EXISTS, "Email đã tồn tại trong hệ thống: " + dupEmails.get(0).getEmail());
        }
        if (!codes.isEmpty()) {
            List<User> dupCodes = userRepository.findByUserCodeUpperIn(codes);
            if (!dupCodes.isEmpty()) {
                throw new AppException(ErrorCode.USER_CODE_EXISTS, "Mã giảng viên đã tồn tại trong hệ thống: " + dupCodes.get(0).getUserCode());
            }
        }

        String encodedDefaultPassword = passwordEncoder.encode(DEFAULT_PASSWORD);
        List<User> toSave = payload.records().stream()
                .map(rec -> (User) User.builder()
                        .email(rec.email())
                        .passwordHash(encodedDefaultPassword)
                        .fullName(rec.fullName())
                        .userCode(rec.teacherCode())
                        .role(UserRole.TEACHER)
                        .status(UserStatus.ACTIVE)
                        .failedLoginCount(0)
                        .mustChangePassword(true)
                        .build())
                .toList();

        List<User> savedUsers = userRepository.saveAll(toSave);
        eventPublisher.publishEvent(new UserAdministrativeClassSyncEvent(
                savedUsers.stream().map(User::getId).toList()
        ));
        session.setStatus(AdminImportStatus.CONFIRMED);
        adminImportRepository.save(session);

        auditLogService.record(
                adminUserId,
                "ADMIN_IMPORT_TEACHERS",
                "ADMIN_IMPORT",
                session.getId(),
                Map.of("fileName", session.getFileName(), "createdUsers", savedUsers.size())
        );
        log.info("Admin id={} imported {} teachers via session id={}", adminUserId, savedUsers.size(), session.getId());

        return AdminImportConfirmResponse.builder()
                .importId(session.getId())
                .importType(AdminImportType.TEACHERS)
                .createdUsers(savedUsers.size())
                .message("Đã import thành công " + savedUsers.size() + " tài khoản giảng viên.")
                .build();
    }

    // =========================================================================
    // 3. TIMETABLE & CLASSROOMS IMPORT
    // =========================================================================

    @Override
    @Transactional
    public TimetableImportPreviewResponse previewTimetableImport(MultipartFile file) {
        Long adminUserId = SecurityUtils.currentUserId();
        String fileName = validateExcelFile(file);
        byte[] bytes = readFileBytes(file);

        List<RawTimetableRow> rawRows = parseTimetableSheet(bytes);

        Set<String> allTeacherEmails = rawRows.stream()
                .map(RawTimetableRow::teacherEmailLower)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());
        Set<String> allStudentCodes = rawRows.stream()
                .flatMap(r -> r.studentCodes().stream())
                .collect(Collectors.toSet());

        Map<String, User> usersByEmail = allTeacherEmails.isEmpty()
                ? Map.of()
                : userRepository.findByEmailLowerIn(allTeacherEmails).stream()
                        .collect(Collectors.toMap(u -> u.getEmail().toLowerCase(Locale.ROOT), Function.identity(), (a, b) -> a));

        Map<String, User> usersByCode = allStudentCodes.isEmpty()
                ? Map.of()
                : userRepository.findByUserCodeUpperIn(allStudentCodes).stream()
                        .collect(Collectors.toMap(u -> u.getUserCode().toUpperCase(Locale.ROOT), Function.identity(), (a, b) -> a));

        List<ImportRowErrorDto> allErrors = new ArrayList<>();
        List<TimetableSlotPreviewDto> slotDtos = new ArrayList<>();
        List<ValidatedTimetableSlot> validSlots = new ArrayList<>();

        // Track group subject consistency: key = (classNameLower + "|" + teacherEmailLower)
        Map<String, String> groupSubjectMap = new LinkedHashMap<>();

        for (RawTimetableRow raw : rawRows) {
            List<String> rowErrors = new ArrayList<>();

            if (!StringUtils.hasText(raw.subjectName())) {
                addError(raw.rowNumber(), "subject_name", "Thiếu tên môn học (subject_name).", rowErrors, allErrors);
            } else if (raw.subjectName().length() > 150) {
                addError(raw.rowNumber(), "subject_name", "Tên môn học tối đa 150 ký tự.", rowErrors, allErrors);
            }

            if (!StringUtils.hasText(raw.className())) {
                addError(raw.rowNumber(), "class_name", "Thiếu tên lớp môn học (class_name).", rowErrors, allErrors);
            } else if (raw.className().length() > 200) {
                addError(raw.rowNumber(), "class_name", "Tên lớp môn học tối đa 200 ký tự.", rowErrors, allErrors);
            }

            User teacher = null;
            if (!StringUtils.hasText(raw.teacherEmailLower())) {
                addError(raw.rowNumber(), "teacher_email", "Thiếu email giảng viên (teacher_email).", rowErrors, allErrors);
            } else {
                teacher = usersByEmail.get(raw.teacherEmailLower());
                if (teacher == null) {
                    addError(raw.rowNumber(), "teacher_email", "Không tìm thấy giảng viên với email '" + raw.teacherEmailLower() + "' trong hệ thống.", rowErrors, allErrors);
                } else if (teacher.getRole() != UserRole.TEACHER) {
                    addError(raw.rowNumber(), "teacher_email", "Tài khoản '" + raw.teacherEmailLower() + "' không có vai trò TEACHER (hiện tại: " + teacher.getRole() + ").", rowErrors, allErrors);
                }
            }

            List<User> resolvedStudents = new ArrayList<>();
            List<String> invalidStudentCodes = new ArrayList<>();
            for (String code : raw.studentCodes()) {
                User stu = usersByCode.get(code);
                if (stu == null || stu.getRole() != UserRole.STUDENT) {
                    invalidStudentCodes.add(code);
                } else {
                    resolvedStudents.add(stu);
                }
            }
            if (!invalidStudentCodes.isEmpty()) {
                addError(
                        raw.rowNumber(),
                        "student_codes",
                        "Dòng " + raw.rowNumber() + ": Mã sinh viên không tồn tại hoặc không có vai trò STUDENT: " + String.join(", ", invalidStudentCodes),
                        rowErrors,
                        allErrors
                );
            }

            DayOfWeek parsedDayOfWeek = parseDayOfWeek(raw.dayOfWeekRaw());
            if (parsedDayOfWeek == null) {
                addError(raw.rowNumber(), "day_of_week", "Thứ trong tuần không hợp lệ ('" + raw.dayOfWeekRaw() + "'). Hỗ trợ 2..8 hoặc MON..SUN.", rowErrors, allErrors);
            }

            LocalTime startTime = raw.parsedStartTime();
            if (startTime == null) {
                addError(raw.rowNumber(), "start_time", "Giờ bắt đầu không hợp lệ ('" + raw.startTimeRaw() + "'). Định dạng chuẩn HH:mm.", rowErrors, allErrors);
            }
            LocalTime endTime = raw.parsedEndTime();
            if (endTime == null) {
                addError(raw.rowNumber(), "end_time", "Giờ kết thúc không hợp lệ ('" + raw.endTimeRaw() + "'). Định dạng chuẩn HH:mm.", rowErrors, allErrors);
            }
            if (startTime != null && endTime != null && !endTime.isAfter(startTime)) {
                addError(raw.rowNumber(), "end_time", "Giờ kết thúc (" + endTime.format(TIME_FORMATTER) + ") phải lớn hơn giờ bắt đầu (" + startTime.format(TIME_FORMATTER) + ").", rowErrors, allErrors);
            }

            LocalDate startDate = raw.parsedStartDate();
            if (startDate == null) {
                addError(raw.rowNumber(), "start_date", "Ngày bắt đầu không hợp lệ ('" + raw.startDateRaw() + "'). Định dạng chuẩn dd/MM/yyyy.", rowErrors, allErrors);
            }
            LocalDate endDate = raw.parsedEndDate();
            if (endDate == null) {
                addError(raw.rowNumber(), "end_date", "Ngày kết thúc không hợp lệ ('" + raw.endDateRaw() + "'). Định dạng chuẩn dd/MM/yyyy.", rowErrors, allErrors);
            }
            if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
                addError(raw.rowNumber(), "end_date", "Ngày kết thúc (" + endDate.format(DATE_FORMATTER) + ") phải lớn hơn hoặc bằng ngày bắt đầu (" + startDate.format(DATE_FORMATTER) + ").", rowErrors, allErrors);
            }

            // Subject consistency check for same (class_name, teacher_email)
            if (StringUtils.hasText(raw.className()) && StringUtils.hasText(raw.teacherEmailLower()) && StringUtils.hasText(raw.subjectName())) {
                String groupKey = buildGroupKey(raw.className(), raw.teacherEmailLower());
                String existingSubject = groupSubjectMap.putIfAbsent(groupKey, raw.subjectName().trim());
                if (existingSubject != null && !existingSubject.equalsIgnoreCase(raw.subjectName().trim())) {
                    addError(
                            raw.rowNumber(),
                            "subject_name",
                            "Mâu thuẫn dữ liệu: lớp '" + raw.className() + "' đã khai báo môn '" + existingSubject + "' nhưng dòng " + raw.rowNumber() + " lại ghi '" + raw.subjectName() + "'.",
                            rowErrors,
                            allErrors
                    );
                }
            }

            List<OccurrenceSlot> occurrences = List.of();
            if (rowErrors.isEmpty()) {
                occurrences = generateOccurrences(startDate, endDate, parsedDayOfWeek, startTime, endTime);
                if (occurrences.isEmpty()) {
                    addError(
                            raw.rowNumber(),
                            "day_of_week",
                            "Không có buổi học nào khớp với " + formatDayOfWeekLabel(parsedDayOfWeek) + " trong khoảng " + startDate.format(DATE_FORMATTER) + " - " + endDate.format(DATE_FORMATTER) + ".",
                            rowErrors,
                            allErrors
                    );
                }
            }

            boolean valid = rowErrors.isEmpty();
            if (valid) {
                validSlots.add(new ValidatedTimetableSlot(
                        raw.rowNumber(),
                        raw.subjectName().trim(),
                        raw.className().trim(),
                        teacher,
                        raw.studentCodes(),
                        resolvedStudents,
                        parsedDayOfWeek,
                        startTime,
                        endTime,
                        startDate,
                        endDate,
                        StringUtils.hasText(raw.room()) ? raw.room().trim() : null,
                        occurrences
                ));
            }

            slotDtos.add(TimetableSlotPreviewDto.builder()
                    .rowNumber(raw.rowNumber())
                    .subjectName(raw.subjectName())
                    .className(raw.className())
                    .teacherEmail(raw.teacherEmailLower())
                    .teacherName(teacher != null ? teacher.getFullName() : null)
                    .studentCodes(raw.studentCodes())
                    .dayOfWeek(parsedDayOfWeek != null ? toVnDayNumber(parsedDayOfWeek) : null)
                    .dayOfWeekLabel(parsedDayOfWeek != null ? formatDayOfWeekLabel(parsedDayOfWeek) : raw.dayOfWeekRaw())
                    .startTime(startTime != null ? startTime.format(TIME_FORMATTER) : raw.startTimeRaw())
                    .endTime(endTime != null ? endTime.format(TIME_FORMATTER) : raw.endTimeRaw())
                    .startDate(startDate != null ? startDate.format(DATE_FORMATTER) : raw.startDateRaw())
                    .endDate(endDate != null ? endDate.format(DATE_FORMATTER) : raw.endDateRaw())
                    .room(raw.room())
                    .generatedEventCount(occurrences.size())
                    .valid(valid)
                    .errors(rowErrors)
                    .build());
        }

        // Group valid slots by (class_name, teacher_email)
        Map<String, List<ValidatedTimetableSlot>> groupedSlots = new LinkedHashMap<>();
        for (ValidatedTimetableSlot slot : validSlots) {
            String key = buildGroupKey(slot.className(), slot.teacher().getEmail());
            groupedSlots.computeIfAbsent(key, k -> new ArrayList<>()).add(slot);
        }

        List<TimetableClassGroupPreviewDto> classGroupDtos = new ArrayList<>();
        List<StoredTimetableClassGroup> storedGroups = new ArrayList<>();
        List<ExpandedOccurrence> allExpandedOccurrences = new ArrayList<>();

        Map<Long, User> involvedUsersById = new HashMap<>();
        int totalEventsToCreate = 0;

        for (Map.Entry<String, List<ValidatedTimetableSlot>> entry : groupedSlots.entrySet()) {
            List<ValidatedTimetableSlot> slots = entry.getValue();
            ValidatedTimetableSlot first = slots.get(0);
            User teacher = first.teacher();
            involvedUsersById.put(teacher.getId(), teacher);

            // Merge deduplicated students across all slots of this classroom
            LinkedHashMap<String, User> mergedStudents = new LinkedHashMap<>();
            for (ValidatedTimetableSlot slot : slots) {
                for (User stu : slot.students()) {
                    mergedStudents.putIfAbsent(stu.getUserCode().toUpperCase(Locale.ROOT), stu);
                    involvedUsersById.put(stu.getId(), stu);
                }
            }
            List<String> mergedStudentCodes = new ArrayList<>(mergedStudents.keySet());
            Set<Long> mergedStudentIds = mergedStudents.values().stream()
                    .map(User::getId)
                    .collect(Collectors.toCollection(LinkedHashSet::new));

            LocalDate minStartDate = slots.stream().map(ValidatedTimetableSlot::startDate).min(LocalDate::compareTo).orElseThrow();
            LocalDate maxEndDate = slots.stream().map(ValidatedTimetableSlot::endDate).max(LocalDate::compareTo).orElseThrow();
            int groupEventsCount = slots.stream().mapToInt(s -> s.occurrences().size()).sum();
            totalEventsToCreate += groupEventsCount;

            classGroupDtos.add(TimetableClassGroupPreviewDto.builder()
                    .className(first.className())
                    .subjectName(first.subjectName())
                    .teacherEmail(teacher.getEmail())
                    .teacherName(teacher.getFullName())
                    .studentCount(mergedStudentCodes.size())
                    .studentCodes(mergedStudentCodes)
                    .weeklySlotCount(slots.size())
                    .totalEventCount(groupEventsCount)
                    .startDate(minStartDate.format(DATE_FORMATTER))
                    .endDate(maxEndDate.format(DATE_FORMATTER))
                    .build());

            List<StoredTimetableSlot> storedSlots = new ArrayList<>();
            for (ValidatedTimetableSlot slot : slots) {
                storedSlots.add(new StoredTimetableSlot(
                        slot.rowNumber(),
                        slot.dayOfWeek().getValue(),
                        slot.startTime().format(TIME_FORMATTER),
                        slot.endTime().format(TIME_FORMATTER),
                        slot.startDate().format(DATE_FORMATTER),
                        slot.endDate().format(DATE_FORMATTER),
                        slot.room()
                ));
                for (OccurrenceSlot occ : slot.occurrences()) {
                    allExpandedOccurrences.add(new ExpandedOccurrence(
                            slot.rowNumber(),
                            first.className(),
                            teacher.getId(),
                            mergedStudentIds,
                            occ.startAt(),
                            occ.endAt()
                    ));
                }
            }

            storedGroups.add(new StoredTimetableClassGroup(
                    first.className(),
                    first.subjectName(),
                    teacher.getId(),
                    teacher.getEmail(),
                    mergedStudentCodes,
                    minStartDate.format(DATE_FORMATTER),
                    maxEndDate.format(DATE_FORMATTER),
                    storedSlots
            ));
        }

        // Detect conflicts (both against existing DB events and within the file)
        List<TimetableConflictDto> teacherConflicts = new ArrayList<>();
        List<TimetableConflictDto> studentConflicts = new ArrayList<>();
        if (!allExpandedOccurrences.isEmpty()) {
            detectTimetableConflicts(allExpandedOccurrences, involvedUsersById, teacherConflicts, studentConflicts);
        }

        boolean hasConflict = !teacherConflicts.isEmpty() || !studentConflicts.isEmpty();
        int errorCount = (int) slotDtos.stream().filter(s -> !s.isValid()).count();
        boolean canConfirm = errorCount == 0 && !storedGroups.isEmpty();

        StoredTimetablePayload payload = new StoredTimetablePayload(errorCount, hasConflict, storedGroups);
        AdminImport savedImport = saveImportSession(adminUserId, AdminImportType.TIMETABLE, fileName, payload);

        return TimetableImportPreviewResponse.builder()
                .importId(savedImport.getId())
                .fileName(fileName)
                .totalRows(slotDtos.size())
                .validRowCount(validSlots.size())
                .errorCount(errorCount)
                .classroomCount(classGroupDtos.size())
                .totalEventsToCreate(totalEventsToCreate)
                .hasConflict(hasConflict)
                .canConfirm(canConfirm)
                .classGroups(classGroupDtos)
                .slots(slotDtos)
                .errors(allErrors)
                .teacherConflicts(teacherConflicts)
                .studentConflicts(studentConflicts)
                .build();
    }

    @Override
    @Transactional
    public AdminImportConfirmResponse confirmTimetableImport(ConfirmAdminImportRequest request) {
        Long adminUserId = SecurityUtils.currentUserId();
        AdminImport session = loadPreviewSession(request.getImportId(), AdminImportType.TIMETABLE, adminUserId);
        StoredTimetablePayload payload = deserialize(session.getPreviewJson(), StoredTimetablePayload.class);

        if (payload.errorCount() > 0 || payload.groups().isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Tệp thời khóa biểu còn lỗi dữ liệu hoặc không có ca học hợp lệ.");
        }
        if (payload.hasConflict() && !request.isIgnoreConflicts()) {
            throw new AppException(
                    ErrorCode.SCHEDULE_CONFLICT,
                    "Phát hiện trùng lịch giảng viên hoặc sinh viên. Vui lòng xác nhận bỏ qua cảnh báo hoặc chỉnh sửa tệp."
            );
        }

        Set<Long> teacherIds = payload.groups().stream()
                .map(StoredTimetableClassGroup::teacherId)
                .collect(Collectors.toSet());
        Set<String> allStudentCodes = payload.groups().stream()
                .flatMap(g -> g.studentCodes().stream())
                .collect(Collectors.toSet());

        Map<Long, User> teachersById = userRepository.findAllById(teacherIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Map<String, User> studentsByCode = allStudentCodes.isEmpty()
                ? Map.of()
                : userRepository.findByUserCodeUpperIn(allStudentCodes).stream()
                        .collect(Collectors.toMap(u -> u.getUserCode().toUpperCase(Locale.ROOT), Function.identity(), (a, b) -> a));

        int createdClassrooms = 0;
        int createdEvents = 0;
        int enrolledStudents = 0;
        Instant now = Instant.now();

        for (StoredTimetableClassGroup group : payload.groups()) {
            User teacher = teachersById.get(group.teacherId());
            if (teacher == null || teacher.getRole() != UserRole.TEACHER) {
                throw new AppException(ErrorCode.USER_NOT_FOUND, "Giảng viên không còn tồn tại hoặc đã đổi vai trò: " + group.teacherEmail());
            }

            LocalDate startDate = LocalDate.parse(group.startDate(), DATE_FORMATTER);
            LocalDate endDate = LocalDate.parse(group.endDate(), DATE_FORMATTER);
            Instant classStartAt = startDate.atStartOfDay(VN_ZONE).toInstant();
            Instant classEndAt = endDate.atTime(23, 59, 59).atZone(VN_ZONE).toInstant();

            String uniqueCode = generateUniqueClassCode();
            Classroom classroom = Classroom.builder()
                    .code(uniqueCode)
                    .name(group.className())
                    .subject(group.subjectName())
                    .startAt(classStartAt)
                    .endAt(classEndAt)
                    .status(ClassroomStatus.OPEN)
                    .owner(teacher)
                    .build();
            Classroom savedClassroom = classroomRepository.save(classroom);
            createdClassrooms++;

            // Add teacher as OWNER_TEACHER and provision classroom chat
            classMemberRepository.save(ClassMember.builder()
                    .classroom(savedClassroom)
                    .user(teacher)
                    .classRole(ClassRole.OWNER_TEACHER)
                    .status(ClassMemberStatus.ACTIVE)
                    .joinedAt(now)
                    .build());
            eventPublisher.publishEvent(new ClassroomCreatedEvent(savedClassroom.getId(), teacher.getId()));

            // Add students & sync to classroom chat
            for (String code : group.studentCodes()) {
                User student = studentsByCode.get(code.toUpperCase(Locale.ROOT));
                if (student == null || student.getRole() != UserRole.STUDENT) {
                    throw new AppException(ErrorCode.USER_NOT_FOUND, "Mã sinh viên không còn tồn tại: " + code);
                }
                classMemberRepository.save(ClassMember.builder()
                        .classroom(savedClassroom)
                        .user(student)
                        .classRole(ClassRole.STUDENT)
                        .status(ClassMemberStatus.ACTIVE)
                        .joinedAt(now)
                        .build());
                eventPublisher.publishEvent(new ClassMemberActivatedEvent(savedClassroom.getId(), student.getId()));
                enrolledStudents++;
            }

            // Generate & save all weekly class events
            List<Event> eventsToSave = new ArrayList<>();
            for (StoredTimetableSlot slot : group.slots()) {
                DayOfWeek dow = DayOfWeek.of(slot.dayOfWeekIso());
                LocalTime sTime = LocalTime.parse(slot.startTime(), TIME_FORMATTER);
                LocalTime eTime = LocalTime.parse(slot.endTime(), TIME_FORMATTER);
                LocalDate sDate = LocalDate.parse(slot.startDate(), DATE_FORMATTER);
                LocalDate eDate = LocalDate.parse(slot.endDate(), DATE_FORMATTER);
                String description = StringUtils.hasText(slot.room()) ? "Phòng học: " + slot.room().trim() : null;

                List<OccurrenceSlot> occurrences = generateOccurrences(sDate, eDate, dow, sTime, eTime);
                for (OccurrenceSlot occ : occurrences) {
                    eventsToSave.add(Event.builder()
                            .owner(teacher)
                            .classroom(savedClassroom)
                            .type(EventType.CLASS)
                            .title(group.className())
                            .description(description)
                            .startAt(occ.startAt())
                            .endAt(occ.endAt())
                            .timezone(TIMEZONE_ID)
                            .status(EventStatus.UPCOMING)
                            .source(EventSource.MANUAL)
                            .build());
                }
            }
            if (!eventsToSave.isEmpty()) {
                eventRepository.saveAll(eventsToSave);
                createdEvents += eventsToSave.size();
            }
        }

        session.setStatus(AdminImportStatus.CONFIRMED);
        adminImportRepository.save(session);

        auditLogService.record(
                adminUserId,
                "ADMIN_IMPORT_TIMETABLE",
                "ADMIN_IMPORT",
                session.getId(),
                Map.of(
                        "fileName", session.getFileName(),
                        "createdClassrooms", createdClassrooms,
                        "createdEvents", createdEvents,
                        "enrolledStudents", enrolledStudents,
                        "ignoredConflicts", payload.hasConflict() && request.isIgnoreConflicts()
                )
        );
        log.info("Admin id={} imported timetable session id={}: classrooms={}, events={}, enrolledStudents={}",
                adminUserId, session.getId(), createdClassrooms, createdEvents, enrolledStudents);

        return AdminImportConfirmResponse.builder()
                .importId(session.getId())
                .importType(AdminImportType.TIMETABLE)
                .createdClassrooms(createdClassrooms)
                .createdEvents(createdEvents)
                .enrolledStudents(enrolledStudents)
                .message("Đã tạo " + createdClassrooms + " lớp học, thêm " + enrolledStudents + " lượt sinh viên và sinh " + createdEvents + " buổi học.")
                .build();
    }

    // =========================================================================
    // CONFLICT DETECTION
    // =========================================================================

    private void detectTimetableConflicts(
            List<ExpandedOccurrence> occurrences,
            Map<Long, User> involvedUsersById,
            List<TimetableConflictDto> teacherConflicts,
            List<TimetableConflictDto> studentConflicts) {

        Instant minStart = occurrences.stream().map(ExpandedOccurrence::startAt).min(Instant::compareTo).orElseThrow();
        Instant maxEnd = occurrences.stream().map(ExpandedOccurrence::endAt).max(Instant::compareTo).orElseThrow();

        Set<Long> allUserIds = involvedUsersById.keySet();
        List<UserClassMembershipProjection> memberships = allUserIds.isEmpty()
                ? List.of()
                : classMemberRepository.findActiveClassIdsByUserIds(allUserIds);

        Map<Long, Set<Long>> classIdToUsers = new HashMap<>();
        Set<Long> allExistingClassIds = new HashSet<>();
        for (UserClassMembershipProjection m : memberships) {
            allExistingClassIds.add(m.getClassId());
            classIdToUsers.computeIfAbsent(m.getClassId(), k -> new HashSet<>()).add(m.getUserId());
        }

        List<Event> existingEvents = allUserIds.isEmpty()
                ? List.of()
                : (allExistingClassIds.isEmpty()
                        ? eventRepository.findOverlappingEventsForOwners(allUserIds, minStart, maxEnd)
                        : eventRepository.findOverlappingEventsForUsersAndClasses(allUserIds, allExistingClassIds, minStart, maxEnd));

        Map<Long, List<Event>> existingEventsByUserId = new HashMap<>();
        for (Event e : existingEvents) {
            if (e.getOwner() != null && allUserIds.contains(e.getOwner().getId())) {
                existingEventsByUserId.computeIfAbsent(e.getOwner().getId(), k -> new ArrayList<>()).add(e);
            }
            if (e.getClassroom() != null) {
                Set<Long> members = classIdToUsers.getOrDefault(e.getClassroom().getId(), Set.of());
                for (Long uid : members) {
                    if (e.getOwner() == null || !uid.equals(e.getOwner().getId())) {
                        existingEventsByUserId.computeIfAbsent(uid, k -> new ArrayList<>()).add(e);
                    }
                }
            }
        }

        // A. Check against existing DB events
        for (ExpandedOccurrence occ : occurrences) {
            // Teacher vs DB
            List<Event> teacherDbEvents = existingEventsByUserId.getOrDefault(occ.teacherId(), List.of());
            User teacher = involvedUsersById.get(occ.teacherId());
            for (Event existing : teacherDbEvents) {
                if (overlaps(occ.startAt(), occ.endAt(), existing.getStartAt(), existing.getEndAt())) {
                    teacherConflicts.add(buildConflictDto(
                            "TEACHER",
                            "EXISTING_DB",
                            teacher,
                            occ.rowNumber(),
                            occ.className(),
                            existing.getTitle(),
                            existing.getClassroom() != null ? existing.getClassroom().getName() : null,
                            occ.startAt(),
                            occ.endAt()
                    ));
                }
            }

            // Students vs DB
            for (Long studentId : occ.studentIds()) {
                List<Event> studentDbEvents = existingEventsByUserId.getOrDefault(studentId, List.of());
                User student = involvedUsersById.get(studentId);
                for (Event existing : studentDbEvents) {
                    if (overlaps(occ.startAt(), occ.endAt(), existing.getStartAt(), existing.getEndAt())) {
                        studentConflicts.add(buildConflictDto(
                                "STUDENT",
                                "EXISTING_DB",
                                student,
                                occ.rowNumber(),
                                occ.className(),
                                existing.getTitle(),
                                existing.getClassroom() != null ? existing.getClassroom().getName() : null,
                                occ.startAt(),
                                occ.endAt()
                        ));
                    }
                }
            }
        }

        // B. Check cross-row conflicts within the uploaded file
        // Sort by startAt to allow early exit (sweep-line optimization)
        List<ExpandedOccurrence> sorted = new ArrayList<>(occurrences);
        sorted.sort(Comparator.comparing(ExpandedOccurrence::startAt).thenComparingInt(ExpandedOccurrence::rowNumber));

        for (int i = 0; i < sorted.size(); i++) {
            ExpandedOccurrence a = sorted.get(i);
            for (int j = i + 1; j < sorted.size(); j++) {
                ExpandedOccurrence b = sorted.get(j);
                if (!b.startAt().isBefore(a.endAt())) {
                    break;
                }
                if (overlaps(a.startAt(), a.endAt(), b.startAt(), b.endAt())) {
                    if (a.teacherId().equals(b.teacherId())) {
                        User teacher = involvedUsersById.get(a.teacherId());
                        teacherConflicts.add(buildConflictDto(
                                "TEACHER",
                                "IMPORT_FILE",
                                teacher,
                                a.rowNumber(),
                                a.className(),
                                b.className() + " (Dòng " + b.rowNumber() + ")",
                                b.className(),
                                maxInstant(a.startAt(), b.startAt()),
                                minInstant(a.endAt(), b.endAt())
                        ));
                    }
                    for (Long studentId : a.studentIds()) {
                        if (b.studentIds().contains(studentId)) {
                            User student = involvedUsersById.get(studentId);
                            studentConflicts.add(buildConflictDto(
                                    "STUDENT",
                                    "IMPORT_FILE",
                                    student,
                                    a.rowNumber(),
                                    a.className(),
                                    b.className() + " (Dòng " + b.rowNumber() + ")",
                                    b.className(),
                                    maxInstant(a.startAt(), b.startAt()),
                                    minInstant(a.endAt(), b.endAt())
                            ));
                        }
                    }
                }
            }
        }
    }

    private TimetableConflictDto buildConflictDto(
            String conflictType,
            String conflictSource,
            User person,
            int sourceRowNumber,
            String sourceClassName,
            String conflictingTitle,
            String conflictingClassName,
            Instant startAt,
            Instant endAt) {
        return TimetableConflictDto.builder()
                .conflictType(conflictType)
                .conflictSource(conflictSource)
                .personName(person != null ? person.getFullName() : "")
                .personCode(person != null ? person.getUserCode() : null)
                .personEmail(person != null ? person.getEmail() : "")
                .sourceRowNumber(sourceRowNumber)
                .sourceClassName(sourceClassName)
                .conflictingTitle(conflictingTitle)
                .conflictingClassName(conflictingClassName)
                .startTime(DATE_TIME_FORMATTER.format(startAt.atZone(VN_ZONE)))
                .endTime(DATE_TIME_FORMATTER.format(endAt.atZone(VN_ZONE)))
                .build();
    }

    private boolean overlaps(Instant aStart, Instant aEnd, Instant bStart, Instant bEnd) {
        return aStart.isBefore(bEnd) && bStart.isBefore(aEnd);
    }

    private Instant maxInstant(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }

    private Instant minInstant(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    // =========================================================================
    // EXCEL PARSING HELPERS
    // =========================================================================

    private List<RawStudentRow> parseStudentsSheet(byte[] bytes) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = requireFirstSheet(workbook);
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            Map<String, Integer> headers = readHeaderMap(sheet, formatter);
            requireColumns(headers, List.of("student_code", "full_name", "email", "administrative_class"));

            List<RawStudentRow> rows = new ArrayList<>();
            int lastRow = sheet.getLastRowNum();
            for (int r = 1; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (isRowBlank(row, formatter)) {
                    continue;
                }
                String studentCode = getCellString(row, headers.get("student_code"), formatter).toUpperCase(Locale.ROOT);
                String fullName = getCellString(row, headers.get("full_name"), formatter);
                String email = getCellString(row, headers.get("email"), formatter).toLowerCase(Locale.ROOT);
                String adminClass = getCellString(row, headers.get("administrative_class"), formatter);
                rows.add(new RawStudentRow(r + 1, studentCode, fullName, email, adminClass));
            }
            if (rows.isEmpty()) {
                throw new AppException(ErrorCode.VALIDATION_ERROR, "Tệp Excel không có dòng dữ liệu nào.");
            }
            return rows;
        } catch (AppException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AppException(ErrorCode.BAD_REQUEST, "Không thể đọc tệp Excel (.xlsx): " + ex.getMessage());
        }
    }

    private List<RawTeacherRow> parseTeachersSheet(byte[] bytes) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = requireFirstSheet(workbook);
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            Map<String, Integer> headers = readHeaderMap(sheet, formatter);
            requireColumns(headers, List.of("full_name", "email"));

            Integer codeCol = headers.get("teacher_code");
            List<RawTeacherRow> rows = new ArrayList<>();
            int lastRow = sheet.getLastRowNum();
            for (int r = 1; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (isRowBlank(row, formatter)) {
                    continue;
                }
                String teacherCode = codeCol != null
                        ? getCellString(row, codeCol, formatter).toUpperCase(Locale.ROOT)
                        : "";
                String fullName = getCellString(row, headers.get("full_name"), formatter);
                String email = getCellString(row, headers.get("email"), formatter).toLowerCase(Locale.ROOT);
                rows.add(new RawTeacherRow(r + 1, teacherCode, fullName, email));
            }
            if (rows.isEmpty()) {
                throw new AppException(ErrorCode.VALIDATION_ERROR, "Tệp Excel không có dòng dữ liệu nào.");
            }
            return rows;
        } catch (AppException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AppException(ErrorCode.BAD_REQUEST, "Không thể đọc tệp Excel (.xlsx): " + ex.getMessage());
        }
    }

    private List<RawTimetableRow> parseTimetableSheet(byte[] bytes) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = requireFirstSheet(workbook);
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            Map<String, Integer> headers = readHeaderMap(sheet, formatter);
            requireColumns(headers, List.of(
                    "subject_name",
                    "class_name",
                    "teacher_email",
                    "day_of_week",
                    "start_time",
                    "end_time",
                    "start_date",
                    "end_date"
            ));

            Integer studentCodesCol = headers.get("student_codes");
            Integer roomCol = headers.get("room");

            List<RawTimetableRow> rows = new ArrayList<>();
            int lastRow = sheet.getLastRowNum();
            for (int r = 1; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (isRowBlank(row, formatter)) {
                    continue;
                }
                String subjectName = getCellString(row, headers.get("subject_name"), formatter);
                String className = getCellString(row, headers.get("class_name"), formatter);
                String teacherEmail = getCellString(row, headers.get("teacher_email"), formatter).toLowerCase(Locale.ROOT);
                String studentCodesRaw = studentCodesCol != null ? getCellString(row, studentCodesCol, formatter) : "";
                List<String> studentCodes = parseStudentCodes(studentCodesRaw);
                String dayOfWeekRaw = getCellString(row, headers.get("day_of_week"), formatter);

                Cell startTimeCell = row.getCell(headers.get("start_time"));
                Cell endTimeCell = row.getCell(headers.get("end_time"));
                Cell startDateCell = row.getCell(headers.get("start_date"));
                Cell endDateCell = row.getCell(headers.get("end_date"));

                String startTimeRaw = getCellString(row, headers.get("start_time"), formatter);
                String endTimeRaw = getCellString(row, headers.get("end_time"), formatter);
                String startDateRaw = getCellString(row, headers.get("start_date"), formatter);
                String endDateRaw = getCellString(row, headers.get("end_date"), formatter);

                LocalTime parsedStartTime = parseTimeCell(startTimeCell, startTimeRaw);
                LocalTime parsedEndTime = parseTimeCell(endTimeCell, endTimeRaw);
                LocalDate parsedStartDate = parseDateCell(startDateCell, startDateRaw);
                LocalDate parsedEndDate = parseDateCell(endDateCell, endDateRaw);
                String room = roomCol != null ? getCellString(row, roomCol, formatter) : "";

                rows.add(new RawTimetableRow(
                        r + 1,
                        subjectName,
                        className,
                        teacherEmail,
                        studentCodes,
                        dayOfWeekRaw,
                        startTimeRaw,
                        endTimeRaw,
                        startDateRaw,
                        endDateRaw,
                        parsedStartTime,
                        parsedEndTime,
                        parsedStartDate,
                        parsedEndDate,
                        room
                ));
            }
            if (rows.isEmpty()) {
                throw new AppException(ErrorCode.VALIDATION_ERROR, "Tệp Excel không có dòng dữ liệu nào.");
            }
            return rows;
        } catch (AppException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AppException(ErrorCode.BAD_REQUEST, "Không thể đọc tệp Excel (.xlsx): " + ex.getMessage());
        }
    }

    private Sheet requireFirstSheet(XSSFWorkbook workbook) {
        if (workbook.getNumberOfSheets() == 0) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Tệp Excel không có trang tính (sheet) nào.");
        }
        Sheet sheet = workbook.getSheetAt(0);
        if (sheet == null || sheet.getRow(0) == null) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Tệp Excel thiếu dòng tiêu đề cột.");
        }
        return sheet;
    }

    private Map<String, Integer> readHeaderMap(Sheet sheet, DataFormatter formatter) {
        Row headerRow = sheet.getRow(0);
        Map<String, Integer> map = new HashMap<>();
        for (int c = 0; c < headerRow.getLastCellNum(); c++) {
            Cell cell = headerRow.getCell(c);
            if (cell != null) {
                String key = formatter.formatCellValue(cell).trim().toLowerCase(Locale.ROOT);
                if (!key.isEmpty()) {
                    map.put(key, c);
                }
            }
        }
        return map;
    }

    private void requireColumns(Map<String, Integer> headers, List<String> required) {
        List<String> missing = required.stream()
                .filter(col -> !headers.containsKey(col))
                .toList();
        if (!missing.isEmpty()) {
            throw new AppException(
                    ErrorCode.VALIDATION_ERROR,
                    "Tệp Excel thiếu các cột bắt buộc: " + String.join(", ", missing)
            );
        }
    }

    private boolean isRowBlank(Row row, DataFormatter formatter) {
        if (row == null) {
            return true;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell != null && StringUtils.hasText(formatter.formatCellValue(cell))) {
                return false;
            }
        }
        return true;
    }

    private String getCellString(Row row, int colIdx, DataFormatter formatter) {
        if (row == null || colIdx < 0) {
            return "";
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            return "";
        }
        return formatter.formatCellValue(cell).trim();
    }

    private List<String> parseStudentCodes(String raw) {
        if (!StringUtils.hasText(raw)) {
            return List.of();
        }
        return Arrays.stream(raw.split("[,;]"))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(s -> s.toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    private DayOfWeek parseDayOfWeek(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if (norm.endsWith(".0")) {
            norm = norm.substring(0, norm.length() - 2);
        }
        return switch (norm) {
            case "2", "MON", "MONDAY", "T2", "THU 2", "THỨ 2" -> DayOfWeek.MONDAY;
            case "3", "TUE", "TUESDAY", "T3", "THU 3", "THỨ 3" -> DayOfWeek.TUESDAY;
            case "4", "WED", "WEDNESDAY", "T4", "THU 4", "THỨ 4" -> DayOfWeek.WEDNESDAY;
            case "5", "THU", "THURSDAY", "T5", "THU 5", "THỨ 5" -> DayOfWeek.THURSDAY;
            case "6", "FRI", "FRIDAY", "T6", "THU 6", "THỨ 6" -> DayOfWeek.FRIDAY;
            case "7", "SAT", "SATURDAY", "T7", "THU 7", "THỨ 7" -> DayOfWeek.SATURDAY;
            case "8", "SUN", "SUNDAY", "CN", "CHU NHAT", "CHỦ NHẬT" -> DayOfWeek.SUNDAY;
            default -> null;
        };
    }

    private int toVnDayNumber(DayOfWeek dow) {
        return dow == DayOfWeek.SUNDAY ? 8 : dow.getValue() + 1;
    }

    private String formatDayOfWeekLabel(DayOfWeek dow) {
        return switch (dow) {
            case MONDAY -> "Thứ 2";
            case TUESDAY -> "Thứ 3";
            case WEDNESDAY -> "Thứ 4";
            case THURSDAY -> "Thứ 5";
            case FRIDAY -> "Thứ 6";
            case SATURDAY -> "Thứ 7";
            case SUNDAY -> "Chủ nhật";
        };
    }

    private LocalTime parseTimeCell(Cell cell, String rawText) {
        if (cell != null && cell.getCellType() == CellType.NUMERIC) {
            double val = cell.getNumericCellValue();
            if (DateUtil.isCellDateFormatted(cell) || (val >= 0 && val < 1)) {
                return DateUtil.getLocalDateTime(val).toLocalTime().withSecond(0).withNano(0);
            }
        }
        if (!StringUtils.hasText(rawText)) {
            return null;
        }
        String trimmed = rawText.trim();
        for (DateTimeFormatter fmt : List.of(TIME_FORMATTER, FLEX_TIME_FORMATTER)) {
            try {
                return LocalTime.parse(trimmed, fmt);
            } catch (DateTimeParseException ignored) {
                // try next
            }
        }
        return null;
    }

    private LocalDate parseDateCell(Cell cell, String rawText) {
        if (cell != null && cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toLocalDate();
        }
        if (!StringUtils.hasText(rawText)) {
            return null;
        }
        String trimmed = rawText.trim();
        for (DateTimeFormatter fmt : List.of(DATE_FORMATTER, FLEX_DATE_FORMATTER)) {
            try {
                return LocalDate.parse(trimmed, fmt);
            } catch (DateTimeParseException ignored) {
                // try next
            }
        }
        return null;
    }

    private List<OccurrenceSlot> generateOccurrences(
            LocalDate startDate,
            LocalDate endDate,
            DayOfWeek targetDay,
            LocalTime startTime,
            LocalTime endTime) {
        List<OccurrenceSlot> result = new ArrayList<>();
        LocalDate current = startDate;
        while (!current.isAfter(endDate) && current.getDayOfWeek() != targetDay) {
            current = current.plusDays(1);
        }
        while (!current.isAfter(endDate)) {
            Instant startAt = ZonedDateTime.of(current, startTime, VN_ZONE).toInstant();
            Instant endAt = ZonedDateTime.of(current, endTime, VN_ZONE).toInstant();
            result.add(new OccurrenceSlot(startAt, endAt));
            current = current.plusWeeks(1);
        }
        return result;
    }

    // =========================================================================
    // COMMON UTILITIES
    // =========================================================================

    private String validateExcelFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Vui lòng chọn tệp Excel (.xlsx) để import.");
        }
        if (file.getSize() > MAX_EXCEL_FILE_BYTES) {
            throw new AppException(ErrorCode.FILE_TOO_LARGE, "Dung lượng tệp vượt quá giới hạn 10MB.");
        }
        String original = file.getOriginalFilename();
        if (!StringUtils.hasText(original)) {
            throw new AppException(ErrorCode.INVALID_FILE_NAME);
        }
        String baseName = original.replace('\\', '/');
        int slash = baseName.lastIndexOf('/');
        if (slash >= 0) {
            baseName = baseName.substring(slash + 1);
        }
        baseName = baseName.trim();
        if (!baseName.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw new AppException(ErrorCode.FILE_TYPE_NOT_ALLOWED, "Chỉ hỗ trợ định dạng tệp Excel .xlsx.");
        }
        return baseName.length() > 255 ? baseName.substring(0, 255) : baseName;
    }

    private byte[] readFileBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new AppException(ErrorCode.BAD_REQUEST, "Không thể đọc nội dung tệp tải lên.");
        }
    }

    private void addError(
            int rowNumber,
            String field,
            String message,
            List<String> rowErrors,
            List<ImportRowErrorDto> allErrors) {
        rowErrors.add(message);
        allErrors.add(new ImportRowErrorDto(rowNumber, field, message));
    }

    private String buildGroupKey(String className, String teacherEmail) {
        return className.trim().toLowerCase(Locale.ROOT) + "|" + teacherEmail.trim().toLowerCase(Locale.ROOT);
    }

    private AdminImport saveImportSession(Long adminUserId, AdminImportType type, String fileName, Object payload) {
        User admin = userRepository.getReferenceById(adminUserId);
        return adminImportRepository.save(AdminImport.builder()
                .adminUser(admin)
                .importType(type)
                .fileName(fileName)
                .status(AdminImportStatus.PREVIEW)
                .previewJson(serialize(payload))
                .build());
    }

    private AdminImport loadPreviewSession(Long importId, AdminImportType expectedType, Long adminUserId) {
        AdminImport session = adminImportRepository.findById(importId)
                .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND, "Không tìm thấy phiên import."));
        if (session.getImportType() != expectedType) {
            throw new AppException(ErrorCode.BAD_REQUEST, "Loại phiên import không khớp.");
        }
        if (!session.getAdminUser().getId().equals(adminUserId)) {
            throw new AppException(ErrorCode.FORBIDDEN, "Bạn không có quyền xác nhận phiên import này.");
        }
        if (session.getStatus() != AdminImportStatus.PREVIEW) {
            throw new AppException(ErrorCode.UNPROCESSABLE_ENTITY, "Phiên import này đã được xác nhận hoặc hủy trước đó.");
        }
        return session;
    }

    private String generateUniqueClassCode() {
        for (int attempt = 0; attempt < MAX_CODE_GENERATION_ATTEMPTS; attempt++) {
            StringBuilder sb = new StringBuilder(CLASS_CODE_LENGTH);
            for (int i = 0; i < CLASS_CODE_LENGTH; i++) {
                sb.append(CLASS_CODE_ALPHABET.charAt(SECURE_RANDOM.nextInt(CLASS_CODE_ALPHABET.length())));
            }
            String candidate = sb.toString();
            if (!classroomRepository.existsByCode(candidate)) {
                return candidate;
            }
        }
        throw new AppException(ErrorCode.INTERNAL_ERROR, "Không thể sinh mã lớp học duy nhất.");
    }

    private String serialize(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Không thể lưu dữ liệu xem trước import.");
        }
    }

    private <T> T deserialize(String json, Class<T> clazz) {
        try {
            return objectMapper.readValue(json, clazz);
        } catch (JsonProcessingException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Không thể đọc dữ liệu xem trước import.");
        }
    }

    // Internal records
    private record RawStudentRow(int rowNumber, String studentCodeUpper, String fullName, String emailLower, String administrativeClass) {}
    private record RawTeacherRow(int rowNumber, String teacherCodeUpper, String fullName, String emailLower) {}
    private record RawTimetableRow(
            int rowNumber,
            String subjectName,
            String className,
            String teacherEmailLower,
            List<String> studentCodes,
            String dayOfWeekRaw,
            String startTimeRaw,
            String endTimeRaw,
            String startDateRaw,
            String endDateRaw,
            LocalTime parsedStartTime,
            LocalTime parsedEndTime,
            LocalDate parsedStartDate,
            LocalDate parsedEndDate,
            String room
    ) {}

    private record OccurrenceSlot(Instant startAt, Instant endAt) {}

    private record ValidatedTimetableSlot(
            int rowNumber,
            String subjectName,
            String className,
            User teacher,
            List<String> studentCodes,
            List<User> students,
            DayOfWeek dayOfWeek,
            LocalTime startTime,
            LocalTime endTime,
            LocalDate startDate,
            LocalDate endDate,
            String room,
            List<OccurrenceSlot> occurrences
    ) {}

    private record ExpandedOccurrence(
            int rowNumber,
            String className,
            Long teacherId,
            Set<Long> studentIds,
            Instant startAt,
            Instant endAt
    ) {}

    // JSON-serialized preview payloads
    private record StoredStudentRecord(int rowNumber, String studentCode, String fullName, String email, String administrativeClass) {}
    private record StoredStudentsPayload(int errorCount, List<StoredStudentRecord> records) {}

    private record StoredTeacherRecord(int rowNumber, String teacherCode, String fullName, String email) {}
    private record StoredTeachersPayload(int errorCount, List<StoredTeacherRecord> records) {}

    private record StoredTimetableSlot(
            int rowNumber,
            int dayOfWeekIso,
            String startTime,
            String endTime,
            String startDate,
            String endDate,
            String room
    ) {}

    private record StoredTimetableClassGroup(
            String className,
            String subjectName,
            Long teacherId,
            String teacherEmail,
            List<String> studentCodes,
            String startDate,
            String endDate,
            List<StoredTimetableSlot> slots
    ) {}

    private record StoredTimetablePayload(int errorCount, boolean hasConflict, List<StoredTimetableClassGroup> groups) {}
}
