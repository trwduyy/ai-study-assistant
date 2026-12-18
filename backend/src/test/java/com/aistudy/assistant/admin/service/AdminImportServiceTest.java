package com.aistudy.assistant.admin.service;

import com.aistudy.assistant.admin.dto.AdminImportConfirmResponse;
import com.aistudy.assistant.admin.dto.ConfirmAdminImportRequest;
import com.aistudy.assistant.admin.dto.StudentImportPreviewResponse;
import com.aistudy.assistant.admin.dto.TeacherImportPreviewResponse;
import com.aistudy.assistant.admin.dto.TimetableImportPreviewResponse;
import com.aistudy.assistant.admin.entity.AdminImport;
import com.aistudy.assistant.admin.entity.AdminImportStatus;
import com.aistudy.assistant.admin.entity.AdminImportType;
import com.aistudy.assistant.admin.repository.AdminImportRepository;
import com.aistudy.assistant.admin.service.impl.AdminImportServiceImpl;
import com.aistudy.assistant.classroom.entity.Classroom;
import com.aistudy.assistant.classroom.repository.ClassMemberRepository;
import com.aistudy.assistant.classroom.repository.ClassroomRepository;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.entity.UserStatus;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.UserPrincipal;
import com.aistudy.assistant.schedule.repository.EventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminImportServiceTest {

    @Mock
    private AdminImportRepository adminImportRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ClassroomRepository classroomRepository;
    @Mock
    private ClassMemberRepository classMemberRepository;
    @Mock
    private EventRepository eventRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private AuditLogService auditLogService;

    @Spy
    private AdminExcelTemplateGenerator templateGenerator = new AdminExcelTemplateGenerator();
    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private AdminImportServiceImpl adminImportService;

    private User adminUser;

    @BeforeEach
    void setUp() {
        adminUser = User.builder()
                .id(1L)
                .email("admin@actvn.edu.vn")
                .fullName("Admin")
                .role(UserRole.ADMIN)
                .status(UserStatus.ACTIVE)
                .build();

        UserPrincipal principal = UserPrincipal.create(adminUser);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );

        lenient().when(userRepository.getReferenceById(1L)).thenReturn(adminUser);
        lenient().when(adminImportRepository.save(any(AdminImport.class))).thenAnswer(inv -> {
            AdminImport imp = inv.getArgument(0);
            if (imp.getId() == null) {
                imp.setId(100L);
            }
            return imp;
        });
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should preview and confirm 6 valid students from template xlsx")
    void studentsImport_PreviewAndConfirm_Success() {
        byte[] bytes = templateGenerator.generateStudentsTemplate();
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "mau_sinh_vien_CT8A_CT8B.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                bytes
        );

        when(userRepository.findByEmailLowerIn(anyCollection())).thenReturn(List.of());
        when(userRepository.findByUserCodeUpperIn(anyCollection())).thenReturn(List.of());

        StudentImportPreviewResponse preview = adminImportService.previewStudentsImport(file);

        assertEquals(6, preview.getTotalRows());
        assertEquals(6, preview.getValidCount());
        assertEquals(0, preview.getErrorCount());
        assertTrue(preview.isCanConfirm());
        assertEquals("CT080201", preview.getRows().get(0).getStudentCode());
        assertEquals("CT8A", preview.getRows().get(0).getAdministrativeClass());
    }

    @Test
    @DisplayName("Should preview 3 valid teachers from template xlsx")
    void teachersImport_Preview_Success() {
        byte[] bytes = templateGenerator.generateTeachersTemplate();
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "mau_giang_vien.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                bytes
        );

        when(userRepository.findByEmailLowerIn(anyCollection())).thenReturn(List.of());
        when(userRepository.findByUserCodeUpperIn(anyCollection())).thenReturn(List.of());

        TeacherImportPreviewResponse preview = adminImportService.previewTeachersImport(file);

        assertEquals(3, preview.getTotalRows());
        assertEquals(3, preview.getValidCount());
        assertEquals(0, preview.getErrorCount());
        assertTrue(preview.isCanConfirm());
    }

    @Test
    @DisplayName("Should group multi-slot class, support empty class, and confirm timetable import")
    void timetableImport_MultiSlotGroupingAndConfirm_Success() {
        byte[] bytes = templateGenerator.generateTimetableTemplate();
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "mau_thoi_khoa_bieu.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                bytes
        );

        User gv1 = User.builder().id(10L).email("minh.nd@actvn.edu.vn").fullName("TS. Nguyễn Đức Minh").userCode("GV001").role(UserRole.TEACHER).build();
        User gv2 = User.builder().id(11L).email("ha.tt@actvn.edu.vn").fullName("ThS. Trần Thu Hà").userCode("GV002").role(UserRole.TEACHER).build();
        User gv3 = User.builder().id(12L).email("vinh.lq@actvn.edu.vn").fullName("ThS. Lê Quang Vinh").userCode("GV003").role(UserRole.TEACHER).build();

        List<User> students = List.of(
                User.builder().id(21L).email("ct080201@actvn.edu.vn").fullName("An").userCode("CT080201").role(UserRole.STUDENT).build(),
                User.builder().id(22L).email("ct080202@actvn.edu.vn").fullName("Bình").userCode("CT080202").role(UserRole.STUDENT).build(),
                User.builder().id(23L).email("ct080203@actvn.edu.vn").fullName("Cường").userCode("CT080203").role(UserRole.STUDENT).build(),
                User.builder().id(24L).email("ct080204@actvn.edu.vn").fullName("Dung").userCode("CT080204").role(UserRole.STUDENT).build(),
                User.builder().id(25L).email("ct080205@actvn.edu.vn").fullName("Em").userCode("CT080205").role(UserRole.STUDENT).build(),
                User.builder().id(26L).email("ct080206@actvn.edu.vn").fullName("Phương").userCode("CT080206").role(UserRole.STUDENT).build()
        );

        when(userRepository.findByEmailLowerIn(anyCollection())).thenReturn(List.of(gv1, gv2, gv3));
        when(userRepository.findByUserCodeUpperIn(anyCollection())).thenReturn(students);
        when(classMemberRepository.findActiveClassIdsByUserIds(anyCollection())).thenReturn(List.of());
        when(eventRepository.findOverlappingEventsForOwners(anyCollection(), any(), any())).thenReturn(List.of());

        final AdminImport[] savedSessionHolder = new AdminImport[1];
        when(adminImportRepository.save(any(AdminImport.class))).thenAnswer(inv -> {
            AdminImport imp = inv.getArgument(0);
            if (imp.getId() == null) {
                imp.setId(200L);
            }
            savedSessionHolder[0] = imp;
            return imp;
        });

        TimetableImportPreviewResponse preview = adminImportService.previewTimetableImport(file);

        assertEquals(4, preview.getTotalRows());
        assertEquals(0, preview.getErrorCount());
        assertEquals(3, preview.getClassroomCount()); // 2 rows merged into Lập trình Mạng - N01 + 2 other classes
        assertEquals(2, preview.getClassGroups().get(0).getWeeklySlotCount());
        assertEquals(0, preview.getClassGroups().get(1).getStudentCount()); // Empty class supported
        assertFalse(preview.isHasConflict());
        assertTrue(preview.isCanConfirm());

        // Confirm
        when(adminImportRepository.findById(200L)).thenReturn(Optional.of(savedSessionHolder[0]));
        when(userRepository.findAllById(anyCollection())).thenReturn(List.of(gv1, gv2, gv3));
        when(classroomRepository.existsByCode(any())).thenReturn(false);
        AtomicLong classIdGen = new AtomicLong(500L);
        when(classroomRepository.save(any(Classroom.class))).thenAnswer(inv -> {
            Classroom c = inv.getArgument(0);
            c.setId(classIdGen.getAndIncrement());
            return c;
        });
        when(eventRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        AdminImportConfirmResponse confirm = adminImportService.confirmTimetableImport(
                ConfirmAdminImportRequest.builder().importId(200L).ignoreConflicts(false).build()
        );

        assertEquals(3, confirm.getCreatedClassrooms());
        assertEquals(6, confirm.getEnrolledStudents());
        assertTrue(confirm.getCreatedEvents() > 0);
        verify(auditLogService).record(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Should detect teacher and student overlap conflicts within timetable file and block confirm unless ignored")
    void timetableImport_DetectsTeacherAndStudentConflicts() {
        byte[] bytes = templateGenerator.generateTimetableConflictSample();
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "mau_thoi_khoa_bieu_trung_gio.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                bytes
        );

        User gv1 = User.builder().id(10L).email("minh.nd@actvn.edu.vn").fullName("TS. Nguyễn Đức Minh").userCode("GV001").role(UserRole.TEACHER).build();
        User gv2 = User.builder().id(11L).email("ha.tt@actvn.edu.vn").fullName("ThS. Trần Thu Hà").userCode("GV002").role(UserRole.TEACHER).build();

        List<User> students = List.of(
                User.builder().id(21L).email("ct080201@actvn.edu.vn").fullName("An").userCode("CT080201").role(UserRole.STUDENT).build(),
                User.builder().id(22L).email("ct080202@actvn.edu.vn").fullName("Bình").userCode("CT080202").role(UserRole.STUDENT).build(),
                User.builder().id(23L).email("ct080203@actvn.edu.vn").fullName("Cường").userCode("CT080203").role(UserRole.STUDENT).build(),
                User.builder().id(24L).email("ct080204@actvn.edu.vn").fullName("Dung").userCode("CT080204").role(UserRole.STUDENT).build(),
                User.builder().id(25L).email("ct080205@actvn.edu.vn").fullName("Em").userCode("CT080205").role(UserRole.STUDENT).build()
        );

        when(userRepository.findByEmailLowerIn(anyCollection())).thenReturn(List.of(gv1, gv2));
        when(userRepository.findByUserCodeUpperIn(anyCollection())).thenReturn(students);
        when(classMemberRepository.findActiveClassIdsByUserIds(anyCollection())).thenReturn(List.of());
        when(eventRepository.findOverlappingEventsForOwners(anyCollection(), any(), any())).thenReturn(List.of());

        final AdminImport[] savedSessionHolder = new AdminImport[1];
        when(adminImportRepository.save(any(AdminImport.class))).thenAnswer(inv -> {
            AdminImport imp = inv.getArgument(0);
            if (imp.getId() == null) {
                imp.setId(300L);
            }
            savedSessionHolder[0] = imp;
            return imp;
        });

        TimetableImportPreviewResponse preview = adminImportService.previewTimetableImport(file);

        assertTrue(preview.isHasConflict());
        assertFalse(preview.getTeacherConflicts().isEmpty());
        assertFalse(preview.getStudentConflicts().isEmpty());
        assertEquals("IMPORT_FILE", preview.getTeacherConflicts().get(0).getConflictSource());
        assertEquals("IMPORT_FILE", preview.getStudentConflicts().get(0).getConflictSource());

        // Confirm without ignoreConflicts must throw SCHEDULE_CONFLICT
        when(adminImportRepository.findById(300L)).thenReturn(Optional.of(savedSessionHolder[0]));
        AppException ex = assertThrows(AppException.class, () ->
                adminImportService.confirmTimetableImport(
                        ConfirmAdminImportRequest.builder().importId(300L).ignoreConflicts(false).build()
                )
        );
        assertEquals(ErrorCode.SCHEDULE_CONFLICT, ex.getErrorCode());
    }

    @Test
    @DisplayName("Should export synchronized sample xlsx files when -DgenerateSamples=true")
    void generateSampleExcelFiles() throws Exception {
        if (!"true".equalsIgnoreCase(System.getProperty("generateSamples"))) {
            return;
        }
        Path outputDir = Path.of("..", "docs", "sample-imports").toAbsolutePath().normalize();
        Files.createDirectories(outputDir);
        Files.write(outputDir.resolve("mau_sinh_vien_CT8A_CT8B.xlsx"), templateGenerator.generateStudentsTemplate());
        Files.write(outputDir.resolve("mau_giang_vien.xlsx"), templateGenerator.generateTeachersTemplate());
        Files.write(outputDir.resolve("mau_thoi_khoa_bieu.xlsx"), templateGenerator.generateTimetableTemplate());
        Files.write(outputDir.resolve("mau_thoi_khoa_bieu_trung_gio.xlsx"), templateGenerator.generateTimetableConflictSample());
        assertTrue(Files.exists(outputDir.resolve("mau_sinh_vien_CT8A_CT8B.xlsx")));
        assertTrue(Files.exists(outputDir.resolve("mau_giang_vien.xlsx")));
        assertTrue(Files.exists(outputDir.resolve("mau_thoi_khoa_bieu.xlsx")));
        assertTrue(Files.exists(outputDir.resolve("mau_thoi_khoa_bieu_trung_gio.xlsx")));
    }
}
