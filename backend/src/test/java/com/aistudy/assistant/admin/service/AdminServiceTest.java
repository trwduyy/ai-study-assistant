package com.aistudy.assistant.admin.service;

import com.aistudy.assistant.admin.dto.AdminClassroomDetailResponse;
import com.aistudy.assistant.admin.dto.AdminClassroomResponse;
import com.aistudy.assistant.admin.dto.AdminTransferClassOwnerRequest;
import com.aistudy.assistant.admin.dto.ReportResponse;
import com.aistudy.assistant.admin.dto.ResolveReportRequest;
import com.aistudy.assistant.admin.dto.SystemSettingResponse;
import com.aistudy.assistant.admin.dto.UpdateSystemSettingsRequest;
import com.aistudy.assistant.admin.dto.UpdateSystemSettingsRequest.SettingUpdateItem;
import com.aistudy.assistant.admin.entity.Report;
import com.aistudy.assistant.admin.entity.ReportStatus;
import com.aistudy.assistant.admin.entity.SystemSetting;
import com.aistudy.assistant.admin.repository.ReportRepository;
import com.aistudy.assistant.admin.repository.SystemSettingRepository;
import com.aistudy.assistant.admin.service.impl.AdminServiceImpl;
import com.aistudy.assistant.admin.service.impl.SystemSettingServiceImpl;
import com.aistudy.assistant.assignment.repository.AssignmentRepository;
import com.aistudy.assistant.assignment.repository.ClassTestRepository;
import com.aistudy.assistant.classroom.dto.AddCoTeacherRequest;
import com.aistudy.assistant.classroom.dto.ClassMemberResponse;
import com.aistudy.assistant.classroom.dto.UpdateClassroomStatusRequest;
import com.aistudy.assistant.classroom.entity.ClassMember;
import com.aistudy.assistant.classroom.entity.ClassMemberStatus;
import com.aistudy.assistant.classroom.entity.ClassRole;
import com.aistudy.assistant.classroom.entity.Classroom;
import com.aistudy.assistant.classroom.entity.ClassroomStatus;
import com.aistudy.assistant.classroom.event.ClassMemberActivatedEvent;
import com.aistudy.assistant.classroom.event.ClassMemberDeactivatedEvent;
import com.aistudy.assistant.classroom.mapper.ClassroomMapper;
import com.aistudy.assistant.classroom.repository.ClassMemberRepository;
import com.aistudy.assistant.classroom.repository.ClassroomRepository;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.entity.UserStatus;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.UserPrincipal;
import com.aistudy.assistant.notification.service.NotificationOutboxService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    @Mock
    private ClassroomRepository classroomRepository;
    @Mock
    private ClassMemberRepository classMemberRepository;
    @Mock
    private AssignmentRepository assignmentRepository;
    @Mock
    private ClassTestRepository classTestRepository;
    @Mock
    private ReportRepository reportRepository;
    @Mock
    private SystemSettingRepository systemSettingRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private NotificationOutboxService notificationOutboxService;

    private SystemSettingServiceImpl systemSettingService;
    private AdminServiceImpl adminService;

    private User adminUser;
    private User teacherUser;
    private User newTeacherUser;
    private User reporterUser;

    @BeforeEach
    void setUp() {
        systemSettingService = new SystemSettingServiceImpl(systemSettingRepository, userRepository, auditLogService);
        adminService = new AdminServiceImpl(
                classroomRepository,
                classMemberRepository,
                assignmentRepository,
                classTestRepository,
                reportRepository,
                userRepository,
                systemSettingService,
                auditLogService,
                new ClassroomMapper(),
                eventPublisher,
                notificationOutboxService
        );

        adminUser = User.builder()
                .id(1L)
                .email("admin@actvn.edu.vn")
                .fullName("Quản trị viên")
                .passwordHash("hash")
                .role(UserRole.ADMIN)
                .status(UserStatus.ACTIVE)
                .build();

        teacherUser = User.builder()
                .id(2L)
                .email("gv01@actvn.edu.vn")
                .fullName("TS. Lê Quang Vinh")
                .userCode("GV001")
                .passwordHash("hash")
                .role(UserRole.TEACHER)
                .status(UserStatus.ACTIVE)
                .build();

        newTeacherUser = User.builder()
                .id(3L)
                .email("gv02@actvn.edu.vn")
                .fullName("ThS. Trần Thu Hà")
                .userCode("GV002")
                .passwordHash("hash")
                .role(UserRole.TEACHER)
                .status(UserStatus.ACTIVE)
                .build();

        reporterUser = User.builder()
                .id(11L)
                .email("sv01@actvn.edu.vn")
                .fullName("Sinh Viên A")
                .passwordHash("hash")
                .role(UserRole.STUDENT)
                .status(UserStatus.ACTIVE)
                .build();

        UserPrincipal principal = UserPrincipal.create(adminUser);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("updateSettings updates GOOGLE_ALLOW_PERSONAL_ACCOUNTS and records audit log")
    void updateSettings_GoogleAllowPersonalAccounts_UpdatesAndAudits() {
        SystemSetting googleSetting = SystemSetting.builder()
                .settingKey(SystemSettingService.KEY_GOOGLE_ALLOW_PERSONAL_ACCOUNTS)
                .settingValue("false")
                .description("Allow personal accounts")
                .updatedAt(Instant.now())
                .build();

        when(userRepository.getReferenceById(1L)).thenReturn(adminUser);
        when(systemSettingRepository.findById(SystemSettingService.KEY_GOOGLE_ALLOW_PERSONAL_ACCOUNTS))
                .thenReturn(Optional.of(googleSetting));
        when(systemSettingRepository.save(any(SystemSetting.class))).thenAnswer(inv -> inv.getArgument(0));
        when(systemSettingRepository.findAllByOrderBySettingKeyAsc()).thenReturn(List.of(googleSetting));

        SettingUpdateItem item = new SettingUpdateItem();
        item.setSettingKey("google_allow_personal_accounts");
        item.setSettingValue("true");
        UpdateSystemSettingsRequest request = new UpdateSystemSettingsRequest();
        request.setSettings(List.of(item));

        List<SystemSettingResponse> responses = adminService.updateSettings(request);

        assertEquals(1, responses.size());
        assertEquals("true", responses.get(0).settingValue());
        assertTrue(systemSettingService.getBooleanSetting(
                SystemSettingService.KEY_GOOGLE_ALLOW_PERSONAL_ACCOUNTS, false
        ));

        ArgumentCaptor<Map<String, Object>> metadataCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditLogService).record(
                eq(1L),
                eq("SYSTEM_SETTINGS_UPDATED"),
                eq("SYSTEM_SETTING"),
                isNull(),
                metadataCaptor.capture()
        );
        assertEquals(List.of(SystemSettingService.KEY_GOOGLE_ALLOW_PERSONAL_ACCOUNTS),
                metadataCaptor.getValue().get("updatedKeys"));
    }

    @Test
    @DisplayName("updateSettings rejects invalid boolean for GOOGLE_ALLOW_PERSONAL_ACCOUNTS")
    void updateSettings_InvalidBoolean_ThrowsValidationError() {
        SystemSetting googleSetting = SystemSetting.builder()
                .settingKey(SystemSettingService.KEY_GOOGLE_ALLOW_PERSONAL_ACCOUNTS)
                .settingValue("false")
                .updatedAt(Instant.now())
                .build();

        when(userRepository.getReferenceById(1L)).thenReturn(adminUser);
        when(systemSettingRepository.findById(SystemSettingService.KEY_GOOGLE_ALLOW_PERSONAL_ACCOUNTS))
                .thenReturn(Optional.of(googleSetting));

        SettingUpdateItem item = new SettingUpdateItem();
        item.setSettingKey(SystemSettingService.KEY_GOOGLE_ALLOW_PERSONAL_ACCOUNTS);
        item.setSettingValue("not-a-bool");
        UpdateSystemSettingsRequest request = new UpdateSystemSettingsRequest();
        request.setSettings(List.of(item));

        AppException ex = assertThrows(AppException.class, () -> adminService.updateSettings(request));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getErrorCode());
    }

    @Test
    @DisplayName("resolveReport marks report RESOLVED with handler metadata and writes audit log")
    void resolveReport_MarksResolvedAndWritesAuditLog() {
        Report report = Report.builder()
                .id(301L)
                .reporter(reporterUser)
                .type("AI_INACCURATE")
                .targetType("AI_CHAT_MESSAGE")
                .targetId(812L)
                .detail("Trích dẫn sai số trang.")
                .status(ReportStatus.OPEN)
                .build();

        when(reportRepository.findWithDetailsById(301L)).thenReturn(Optional.of(report));
        when(userRepository.findById(1L)).thenReturn(Optional.of(adminUser));
        when(reportRepository.save(any(Report.class))).thenAnswer(inv -> inv.getArgument(0));

        ResolveReportRequest request = new ResolveReportRequest();
        request.setStatus(ReportStatus.RESOLVED);
        request.setResolutionNote("Đã cập nhật prompt grounding.");

        ReportResponse response = adminService.resolveReport(301L, request);

        assertEquals(ReportStatus.RESOLVED, response.status());
        assertEquals("Đã cập nhật prompt grounding.", response.resolutionNote());
        assertEquals(1L, response.handledById());
        assertNotNull(response.handledAt());

        verify(auditLogService).record(
                eq(1L),
                eq("REPORT_RESOLVED"),
                eq("REPORT"),
                eq(301L),
                any()
        );
    }

    @Test
    @DisplayName("getClassroomDetail returns class metadata, owner, co-teachers, aggregate stats, and related reports")
    void getClassroomDetail_ReturnsFullSummary() {
        Classroom classroom = Classroom.builder()
                .id(100L)
                .code("KMA7N9P4")
                .name("Lập trình Mạng")
                .subject("Mạng máy tính")
                .status(ClassroomStatus.OPEN)
                .owner(teacherUser)
                .version(2)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        ClassMember coTeacherMember = ClassMember.builder()
                .id(501L)
                .classroom(classroom)
                .user(newTeacherUser)
                .classRole(ClassRole.CO_TEACHER)
                .status(ClassMemberStatus.ACTIVE)
                .joinedAt(Instant.now())
                .build();

        when(classroomRepository.findWithOwnerById(100L)).thenReturn(Optional.of(classroom));
        when(classMemberRepository.findActiveWithUserByClassIdAndRoles(100L, List.of(ClassRole.CO_TEACHER)))
                .thenReturn(List.of(coTeacherMember));
        when(classMemberRepository.countByClassroomIdAndStatus(100L, ClassMemberStatus.ACTIVE)).thenReturn(22L);
        when(classMemberRepository.countByClassroomIdAndStatusAndClassRole(
                100L, ClassMemberStatus.ACTIVE, ClassRole.STUDENT)).thenReturn(20L);
        when(assignmentRepository.countByClassroomIdAndIsClassTestFalse(100L)).thenReturn(4L);
        when(classTestRepository.countByClassroomId(100L)).thenReturn(2L);
        when(reportRepository.countByTargetTypeAndTargetIdAndStatus("CLASSROOM", 100L, ReportStatus.OPEN))
                .thenReturn(1L);
        when(reportRepository.countByTargetTypeAndTargetId("CLASSROOM", 100L)).thenReturn(3L);
        when(reportRepository.findProjectedByTarget("CLASSROOM", 100L, PageRequest.of(0, 10)))
                .thenReturn(List.of());

        AdminClassroomDetailResponse detail = adminService.getClassroomDetail(100L);

        assertEquals(100L, detail.id());
        assertEquals("KMA7N9P4", detail.code());
        assertEquals(2L, detail.owner().id());
        assertEquals(1, detail.coTeachers().size());
        assertEquals(22L, detail.stats().totalActiveMembers());
        assertEquals(20L, detail.stats().studentCount());
        assertEquals(4L, detail.stats().assignmentCount());
        assertEquals(2L, detail.stats().testCount());
        assertEquals(1L, detail.stats().openReportCount());
        assertEquals(3L, detail.stats().totalReportCount());
    }

    @Test
    @DisplayName("transferClassroomOwner demotes previous owner, activates new owner, emits event, notifies outbox, and records audit log")
    void transferClassroomOwner_UpdatesMembersAndEmitsEvents() {
        Classroom classroom = Classroom.builder()
                .id(100L)
                .code("KMA7N9P4")
                .name("Lập trình Mạng")
                .status(ClassroomStatus.OPEN)
                .owner(teacherUser)
                .version(1)
                .build();

        ClassMember oldOwnerMember = ClassMember.builder()
                .id(500L)
                .classroom(classroom)
                .user(teacherUser)
                .classRole(ClassRole.OWNER_TEACHER)
                .status(ClassMemberStatus.ACTIVE)
                .joinedAt(Instant.now())
                .build();

        when(classroomRepository.findWithOwnerById(100L)).thenReturn(Optional.of(classroom));
        when(userRepository.findById(3L)).thenReturn(Optional.of(newTeacherUser));
        when(classMemberRepository.findByClassroomIdAndUserId(100L, 2L)).thenReturn(Optional.of(oldOwnerMember));
        when(classMemberRepository.findByClassroomIdAndUserId(100L, 3L)).thenReturn(Optional.empty());
        when(classroomRepository.saveAndFlush(any(Classroom.class))).thenAnswer(inv -> inv.getArgument(0));
        when(classMemberRepository.findActiveWithUserByClassIdAndRoles(100L, List.of(ClassRole.CO_TEACHER)))
                .thenReturn(List.of(oldOwnerMember));
        when(reportRepository.findProjectedByTarget("CLASSROOM", 100L, PageRequest.of(0, 10))).thenReturn(List.of());

        AdminTransferClassOwnerRequest request = new AdminTransferClassOwnerRequest(3L, 1);
        AdminClassroomDetailResponse response = adminService.transferClassroomOwner(100L, request, null);

        assertEquals(ClassRole.CO_TEACHER, oldOwnerMember.getClassRole());
        assertEquals(3L, response.owner().id());
        verify(eventPublisher).publishEvent(new ClassMemberActivatedEvent(100L, 3L));
        verify(notificationOutboxService).enqueueForAllChannels(
                eq(newTeacherUser),
                eq("CLASS_OWNER_ASSIGNED"),
                eq("CLASSROOM"),
                eq(100L),
                anyString(),
                anyMap()
        );
        verify(auditLogService).record(
                eq(1L),
                eq("ADMIN_CLASSROOM_OWNER_UPDATED"),
                eq("CLASSROOM"),
                eq(100L),
                anyMap()
        );
    }

    @Test
    @DisplayName("updateClassroomStatus throws 409 VERSION_CONFLICT when version mismatches")
    void updateClassroomStatus_VersionMismatch_ThrowsConflict() {
        Classroom classroom = Classroom.builder()
                .id(100L)
                .code("KMA7N9P4")
                .name("Lập trình Mạng")
                .status(ClassroomStatus.OPEN)
                .owner(teacherUser)
                .version(3)
                .build();

        when(classroomRepository.findWithOwnerById(100L)).thenReturn(Optional.of(classroom));

        UpdateClassroomStatusRequest request = new UpdateClassroomStatusRequest();
        request.setStatus(ClassroomStatus.CLOSED);
        request.setVersion(1);

        AppException ex = assertThrows(
                AppException.class,
                () -> adminService.updateClassroomStatus(100L, request, null)
        );
        assertEquals(ErrorCode.VERSION_CONFLICT, ex.getErrorCode());
        verify(classroomRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("addClassroomCoTeacher adds active teacher, emits ClassMemberActivatedEvent, notifies outbox, and records audit log")
    void addClassroomCoTeacher_AddsTeacherAndEmitsEvent() {
        Classroom classroom = Classroom.builder()
                .id(100L)
                .code("KMA7N9P4")
                .name("Lập trình Mạng")
                .status(ClassroomStatus.OPEN)
                .owner(teacherUser)
                .build();

        when(classroomRepository.findWithOwnerById(100L)).thenReturn(Optional.of(classroom));
        when(userRepository.findById(3L)).thenReturn(Optional.of(newTeacherUser));
        when(classMemberRepository.findByClassroomIdAndUserId(100L, 3L)).thenReturn(Optional.empty());
        when(classMemberRepository.save(any(ClassMember.class))).thenAnswer(inv -> {
            ClassMember m = inv.getArgument(0);
            m.setId(502L);
            return m;
        });

        ClassMemberResponse response = adminService.addClassroomCoTeacher(100L, new AddCoTeacherRequest(3L));

        assertEquals(ClassRole.CO_TEACHER, response.getClassRole());
        assertEquals(3L, response.getUserId());
        verify(eventPublisher).publishEvent(new ClassMemberActivatedEvent(100L, 3L));
        verify(notificationOutboxService).enqueueForAllChannels(
                eq(newTeacherUser),
                eq("CLASS_CO_TEACHER_ADDED"),
                eq("CLASSROOM"),
                eq(100L),
                anyString(),
                anyMap()
        );
        verify(auditLogService).record(
                eq(1L),
                eq("ADMIN_CLASSROOM_CO_TEACHER_ADDED"),
                eq("CLASSROOM"),
                eq(100L),
                anyMap()
        );
    }

    @Test
    @DisplayName("removeClassroomMember revokes chat membership via ClassMemberDeactivatedEvent and records audit log")
    void removeClassroomMember_MarksRemovedAndDeactivatesChat() {
        Classroom classroom = Classroom.builder()
                .id(100L)
                .code("KMA7N9P4")
                .name("Lập trình Mạng")
                .status(ClassroomStatus.OPEN)
                .owner(teacherUser)
                .build();

        ClassMember studentMember = ClassMember.builder()
                .id(503L)
                .classroom(classroom)
                .user(reporterUser)
                .classRole(ClassRole.STUDENT)
                .status(ClassMemberStatus.ACTIVE)
                .build();

        when(classroomRepository.findWithOwnerById(100L)).thenReturn(Optional.of(classroom));
        when(classMemberRepository.findWithClassroomAndUserByClassroomIdAndUserId(100L, 11L))
                .thenReturn(Optional.of(studentMember));

        adminService.removeClassroomMember(100L, 11L);

        assertEquals(ClassMemberStatus.REMOVED, studentMember.getStatus());
        verify(classMemberRepository).save(studentMember);
        verify(eventPublisher).publishEvent(new ClassMemberDeactivatedEvent(100L, 11L));
        verify(notificationOutboxService).enqueueForAllChannels(
                eq(reporterUser),
                eq("CLASS_MEMBER_REMOVED"),
                eq("CLASSROOM"),
                eq(100L),
                anyString(),
                anyMap()
        );
        verify(auditLogService).record(
                eq(1L),
                eq("ADMIN_CLASSROOM_MEMBER_REMOVED"),
                eq("CLASSROOM"),
                eq(100L),
                anyMap()
        );
    }

    @Test
    @DisplayName("removeClassroomMember rejects removing OWNER_TEACHER directly")
    void removeClassroomMember_OwnerTeacher_ThrowsUnprocessableEntity() {
        Classroom classroom = Classroom.builder()
                .id(100L)
                .code("KMA7N9P4")
                .name("Lập trình Mạng")
                .status(ClassroomStatus.OPEN)
                .owner(teacherUser)
                .build();

        ClassMember ownerMember = ClassMember.builder()
                .id(500L)
                .classroom(classroom)
                .user(teacherUser)
                .classRole(ClassRole.OWNER_TEACHER)
                .status(ClassMemberStatus.ACTIVE)
                .build();

        when(classroomRepository.findWithOwnerById(100L)).thenReturn(Optional.of(classroom));
        when(classMemberRepository.findWithClassroomAndUserByClassroomIdAndUserId(100L, 2L))
                .thenReturn(Optional.of(ownerMember));

        AppException ex = assertThrows(
                AppException.class,
                () -> adminService.removeClassroomMember(100L, 2L)
        );
        assertEquals(ErrorCode.UNPROCESSABLE_ENTITY, ex.getErrorCode());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    @DisplayName("getClassroomMembers strips external sort and preserves totalElements for paginated role order")
    void getClassroomMembers_StripsExternalSortAndPreservesTotalElements() {
        when(classroomRepository.existsById(100L)).thenReturn(true);

        ClassMemberResponse owner = ClassMemberResponse.builder()
                .id(1L).classId(100L).userId(2L)
                .fullName("GV Phụ trách").email("teacher@kma.edu.vn")
                .classRole(ClassRole.OWNER_TEACHER)
                .status(ClassMemberStatus.ACTIVE)
                .joinedAt(Instant.parse("2026-12-10T10:00:00Z"))
                .build();
        ClassMemberResponse student = ClassMemberResponse.builder()
                .id(2L).classId(100L).userId(11L)
                .fullName("Sinh viên 1").email("sv1@kma.edu.vn")
                .classRole(ClassRole.STUDENT)
                .status(ClassMemberStatus.ACTIVE)
                .joinedAt(Instant.parse("2026-12-08T10:00:00Z"))
                .build();

        when(classMemberRepository.findProjectedActiveMembers(eq(100L), isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(owner, student), PageRequest.of(0, 10), 25L));

        Pageable incoming = PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "joinedAt"));
        Page<ClassMemberResponse> page = adminService.getClassroomMembers(100L, null, incoming);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(classMemberRepository).findProjectedActiveMembers(eq(100L), isNull(), pageableCaptor.capture());
        assertEquals(0, pageableCaptor.getValue().getPageNumber());
        assertEquals(10, pageableCaptor.getValue().getPageSize());
        assertTrue(pageableCaptor.getValue().getSort().isUnsorted());
        assertEquals(25L, page.getTotalElements());
        assertEquals(ClassRole.OWNER_TEACHER, page.getContent().get(0).getClassRole());
    }
}
