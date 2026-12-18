package com.aistudy.assistant.meeting.service;

import com.aistudy.assistant.classroom.entity.ClassMember;
import com.aistudy.assistant.classroom.entity.ClassMemberStatus;
import com.aistudy.assistant.classroom.entity.ClassRole;
import com.aistudy.assistant.classroom.entity.Classroom;
import com.aistudy.assistant.classroom.entity.ClassroomStatus;
import com.aistudy.assistant.classroom.repository.ClassMemberRepository;
import com.aistudy.assistant.classroom.service.ClassroomAccessService;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.common.idempotency.IdempotencyService;
import com.aistudy.assistant.common.security.TokenEncryptionService;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.entity.UserStatus;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.UserPrincipal;
import com.aistudy.assistant.meeting.dto.ClassEventResponse;
import com.aistudy.assistant.meeting.dto.CreateClassEventRequest;
import com.aistudy.assistant.meeting.dto.UpdateClassEventRequest;
import com.aistudy.assistant.meeting.mapper.ClassEventMapper;
import com.aistudy.assistant.meeting.service.impl.ClassEventServiceImpl;
import com.aistudy.assistant.notification.service.NotificationOutboxService;
import com.aistudy.assistant.schedule.entity.Event;
import com.aistudy.assistant.schedule.entity.EventSource;
import com.aistudy.assistant.schedule.entity.EventStatus;
import com.aistudy.assistant.schedule.entity.EventType;
import com.aistudy.assistant.schedule.entity.ExternalAccount;
import com.aistudy.assistant.schedule.integration.GoogleCalendarClient;
import com.aistudy.assistant.schedule.integration.GoogleCreatedEventResult;
import com.aistudy.assistant.schedule.integration.GoogleMeetEventRequest;
import com.aistudy.assistant.schedule.repository.EventRepository;
import com.aistudy.assistant.schedule.repository.ExternalAccountRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClassEventServiceTest {

    @Mock
    private EventRepository eventRepository;
    @Mock
    private ClassMemberRepository classMemberRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ClassroomAccessService classroomAccessService;
    @Mock
    private NotificationOutboxService notificationOutboxService;
    @Mock
    private ExternalAccountRepository externalAccountRepository;
    @Mock
    private GoogleCalendarClient googleCalendarClient;
    @Mock
    private TransactionTemplate transactionTemplate;
    @Mock
    private IdempotencyService idempotencyService;

    private TokenEncryptionService tokenEncryptionService;
    private ClassEventMapper classEventMapper;
    private ClassEventServiceImpl classEventService;

    private User teacherUser;
    private User studentUser1;
    private User studentUser2;
    private Classroom classroom;
    private ClassMember teacherMember;
    private ClassMember studentMember1;
    private ClassMember studentMember2;

    @BeforeEach
    void setUp() {
        String base64Key = Base64.getEncoder().encodeToString(
                "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8)
        );
        tokenEncryptionService = new TokenEncryptionService(base64Key);
        classEventMapper = new ClassEventMapper();
        classEventService = new ClassEventServiceImpl(
                eventRepository,
                classMemberRepository,
                userRepository,
                classroomAccessService,
                notificationOutboxService,
                classEventMapper,
                externalAccountRepository,
                tokenEncryptionService,
                googleCalendarClient,
                transactionTemplate,
                idempotencyService
        );

        lenient().when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> callback = inv.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        teacherUser = User.builder()
                .id(2L)
                .email("gv@actvn.edu.vn")
                .fullName("TS. Trần Văn B")
                .passwordHash("hash")
                .role(UserRole.TEACHER)
                .status(UserStatus.ACTIVE)
                .build();

        studentUser1 = User.builder()
                .id(11L)
                .email("sv01@actvn.edu.vn")
                .fullName("Nguyễn Văn A")
                .passwordHash("hash")
                .role(UserRole.STUDENT)
                .status(UserStatus.ACTIVE)
                .build();

        studentUser2 = User.builder()
                .id(12L)
                .email("sv02@actvn.edu.vn")
                .fullName("Lê Thị C")
                .passwordHash("hash")
                .role(UserRole.STUDENT)
                .status(UserStatus.ACTIVE)
                .build();

        classroom = Classroom.builder()
                .id(10L)
                .code("KMA7N9P4")
                .name("Lập trình Mạng - K19A")
                .status(ClassroomStatus.OPEN)
                .owner(teacherUser)
                .build();

        teacherMember = ClassMember.builder()
                .id(100L)
                .classroom(classroom)
                .user(teacherUser)
                .classRole(ClassRole.OWNER_TEACHER)
                .status(ClassMemberStatus.ACTIVE)
                .build();

        studentMember1 = ClassMember.builder()
                .id(101L)
                .classroom(classroom)
                .user(studentUser1)
                .classRole(ClassRole.STUDENT)
                .status(ClassMemberStatus.ACTIVE)
                .build();

        studentMember2 = ClassMember.builder()
                .id(102L)
                .classroom(classroom)
                .user(studentUser2)
                .classRole(ClassRole.STUDENT)
                .status(ClassMemberStatus.ACTIVE)
                .build();

        authenticateAs(teacherUser);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("createClassEvent manual meetingUrl keeps backward compatibility and enqueues CLASS_EVENT_CREATED")
    void createClassEvent_Teacher_EnqueuesOutboxForAllActiveStudents() {
        Instant startAt = Instant.now().plus(2, ChronoUnit.HOURS);
        Instant endAt = startAt.plus(90, ChronoUnit.MINUTES);
        CreateClassEventRequest request = CreateClassEventRequest.builder()
                .type(EventType.MEETING)
                .title("Họp giải đáp đồ án")
                .description("Thảo luận Socket TCP")
                .startAt(startAt)
                .endAt(endAt)
                .timezone("Asia/Ho_Chi_Minh")
                .meetingUrl("https://meet.google.com/abc-defg-hij")
                .build();

        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);
        when(classroomAccessService.requireClassroomExists(10L)).thenReturn(classroom);
        when(userRepository.getReferenceById(2L)).thenReturn(teacherUser);
        when(eventRepository.save(any(Event.class))).thenAnswer(inv -> {
            Event saved = inv.getArgument(0);
            saved.setId(1001L);
            saved.setVersion(0);
            saved.setCreatedAt(Instant.now());
            saved.setUpdatedAt(Instant.now());
            return saved;
        });
        when(classMemberRepository.findActiveWithUserByClassIdAndRoles(10L, List.of(ClassRole.STUDENT)))
                .thenReturn(List.of(studentMember1, studentMember2));

        ClassEventResponse response = classEventService.createClassEvent(10L, request);

        assertEquals(1001L, response.id());
        assertEquals(10L, response.classId());
        assertEquals(EventType.MEETING, response.type());
        assertEquals("https://meet.google.com/abc-defg-hij", response.meetingUrl());
        assertEquals("Asia/Ho_Chi_Minh", response.timezone());
        assertFalse(response.googleMeetGenerated());
        verify(googleCalendarClient, never()).createMeetEvent(any(), any());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> payloadCaptor = ArgumentCaptor.forClass(Map.class);
        verify(notificationOutboxService).enqueueForAllChannels(
                eq(studentUser1),
                eq("CLASS_EVENT_CREATED"),
                eq("EVENT"),
                eq(1001L),
                eq(""),
                payloadCaptor.capture()
        );
        verify(notificationOutboxService).enqueueForAllChannels(
                eq(studentUser2),
                eq("CLASS_EVENT_CREATED"),
                eq("EVENT"),
                eq(1001L),
                eq(""),
                anyMap()
        );
        assertEquals("Lập trình Mạng - K19A", payloadCaptor.getValue().get("className"));
        assertEquals(1001L, payloadCaptor.getValue().get("eventId"));
    }

    @Test
    @DisplayName("createClassEvent with autoCreateGoogleMeet=true creates Google Meet, saves DB + externalId + outbox")
    void createClassEvent_AutoCreateGoogleMeet_Success() {
        Instant startAt = Instant.now().plus(2, ChronoUnit.HOURS);
        Instant endAt = startAt.plus(90, ChronoUnit.MINUTES);
        CreateClassEventRequest request = CreateClassEventRequest.builder()
                .type(EventType.MEETING)
                .title("Họp hướng dẫn đồ án")
                .description("Chuẩn bị demo tuần 8")
                .startAt(startAt)
                .endAt(endAt)
                .timezone("Asia/Ho_Chi_Minh")
                .autoCreateGoogleMeet(true)
                .build();

        ExternalAccount teacherGoogle = ExternalAccount.builder()
                .id(50L)
                .user(teacherUser)
                .provider("GOOGLE")
                .scopes(GoogleCalendarClient.READONLY_SCOPE + " " + GoogleCalendarClient.EVENTS_WRITE_SCOPE)
                .refreshTokenEncrypted(tokenEncryptionService.encrypt("1//teacher-refresh-token"))
                .connectedAt(Instant.now())
                .build();

        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);
        when(classroomAccessService.requireClassroomExists(10L)).thenReturn(classroom);
        when(externalAccountRepository.findByUserIdAndProvider(2L, "GOOGLE")).thenReturn(Optional.of(teacherGoogle));
        when(googleCalendarClient.refreshAccessToken("1//teacher-refresh-token")).thenReturn("ya29.teacher-access");
        when(googleCalendarClient.createMeetEvent(eq("ya29.teacher-access"), any(GoogleMeetEventRequest.class)))
                .thenReturn(new GoogleCreatedEventResult(
                        "gcal-class-meet-001",
                        "https://meet.google.com/new-meet-xyz",
                        "https://calendar.google.com/event?eid=1"
                ));
        when(userRepository.getReferenceById(2L)).thenReturn(teacherUser);
        when(eventRepository.save(any(Event.class))).thenAnswer(inv -> {
            Event saved = inv.getArgument(0);
            saved.setId(2002L);
            saved.setVersion(0);
            saved.setCreatedAt(Instant.now());
            saved.setUpdatedAt(Instant.now());
            return saved;
        });
        when(classMemberRepository.findActiveWithUserByClassIdAndRoles(10L, List.of(ClassRole.STUDENT)))
                .thenReturn(List.of(studentMember1));

        ClassEventResponse response = classEventService.createClassEvent(10L, request);

        assertEquals(2002L, response.id());
        assertEquals("https://meet.google.com/new-meet-xyz", response.meetingUrl());
        assertTrue(response.googleMeetGenerated());

        ArgumentCaptor<Event> eventCaptor = ArgumentCaptor.forClass(Event.class);
        verify(eventRepository).save(eventCaptor.capture());
        assertEquals("gcal-class-meet-001", eventCaptor.getValue().getExternalId());
        assertEquals(EventSource.MANUAL, eventCaptor.getValue().getSource());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> payloadCaptor = ArgumentCaptor.forClass(Map.class);
        verify(notificationOutboxService).enqueueForAllChannels(
                eq(studentUser1),
                eq("CLASS_EVENT_CREATED"),
                eq("EVENT"),
                eq(2002L),
                eq(""),
                payloadCaptor.capture()
        );
        assertEquals("https://meet.google.com/new-meet-xyz", payloadCaptor.getValue().get("meetingUrl"));
    }

    @Test
    @DisplayName("createClassEvent with autoCreateGoogleMeet=true and manual meetingUrl throws 400 VALIDATION_ERROR")
    void createClassEvent_AutoCreateAndManualUrl_ThrowsValidationError() {
        Instant startAt = Instant.now().plus(2, ChronoUnit.HOURS);
        CreateClassEventRequest request = CreateClassEventRequest.builder()
                .type(EventType.MEETING)
                .title("Họp xung đột")
                .startAt(startAt)
                .endAt(startAt.plus(1, ChronoUnit.HOURS))
                .meetingUrl("https://meet.google.com/abc-defg-hij")
                .autoCreateGoogleMeet(true)
                .build();

        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);
        when(classroomAccessService.requireClassroomExists(10L)).thenReturn(classroom);

        AppException ex = assertThrows(AppException.class, () -> classEventService.createClassEvent(10L, request));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getErrorCode());
        verify(googleCalendarClient, never()).createMeetEvent(any(), any());
        verify(eventRepository, never()).save(any());
    }

    @Test
    @DisplayName("createClassEvent with autoCreateGoogleMeet=true without Google link returns GOOGLE_MEET_NOT_CONNECTED")
    void createClassEvent_AutoCreateWithoutGoogleAccount_ThrowsNotConnected() {
        Instant startAt = Instant.now().plus(2, ChronoUnit.HOURS);
        CreateClassEventRequest request = CreateClassEventRequest.builder()
                .type(EventType.MEETING)
                .title("Họp chưa liên kết")
                .startAt(startAt)
                .endAt(startAt.plus(1, ChronoUnit.HOURS))
                .autoCreateGoogleMeet(true)
                .build();

        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);
        when(classroomAccessService.requireClassroomExists(10L)).thenReturn(classroom);
        when(externalAccountRepository.findByUserIdAndProvider(2L, "GOOGLE")).thenReturn(Optional.empty());

        AppException ex = assertThrows(AppException.class, () -> classEventService.createClassEvent(10L, request));
        assertEquals(ErrorCode.GOOGLE_MEET_NOT_CONNECTED, ex.getErrorCode());
        verify(eventRepository, never()).save(any());
        verify(googleCalendarClient, never()).createMeetEvent(any(), any());
    }

    @Test
    @DisplayName("createClassEvent with autoCreateGoogleMeet=true and readonly scope returns GOOGLE_MEET_PERMISSION_REQUIRED")
    void createClassEvent_AutoCreateWithReadOnlyScope_ThrowsPermissionRequired() {
        Instant startAt = Instant.now().plus(2, ChronoUnit.HOURS);
        CreateClassEventRequest request = CreateClassEventRequest.builder()
                .type(EventType.MEETING)
                .title("Họp thiếu quyền")
                .startAt(startAt)
                .endAt(startAt.plus(1, ChronoUnit.HOURS))
                .autoCreateGoogleMeet(true)
                .build();

        ExternalAccount readOnlyGoogle = ExternalAccount.builder()
                .id(50L)
                .user(teacherUser)
                .provider("GOOGLE")
                .scopes(GoogleCalendarClient.READONLY_SCOPE)
                .refreshTokenEncrypted(tokenEncryptionService.encrypt("1//teacher-readonly"))
                .connectedAt(Instant.now())
                .build();

        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);
        when(classroomAccessService.requireClassroomExists(10L)).thenReturn(classroom);
        when(externalAccountRepository.findByUserIdAndProvider(2L, "GOOGLE")).thenReturn(Optional.of(readOnlyGoogle));

        AppException ex = assertThrows(AppException.class, () -> classEventService.createClassEvent(10L, request));
        assertEquals(ErrorCode.GOOGLE_MEET_PERMISSION_REQUIRED, ex.getErrorCode());
        verify(eventRepository, never()).save(any());
        verify(googleCalendarClient, never()).createMeetEvent(any(), any());
    }

    @Test
    @DisplayName("createClassEvent with autoCreateGoogleMeet=true when Google API times out saves nothing to DB")
    void createClassEvent_GoogleTimeout_DoesNotPersistGarbageEvent() {
        Instant startAt = Instant.now().plus(2, ChronoUnit.HOURS);
        CreateClassEventRequest request = CreateClassEventRequest.builder()
                .type(EventType.MEETING)
                .title("Họp timeout")
                .startAt(startAt)
                .endAt(startAt.plus(1, ChronoUnit.HOURS))
                .autoCreateGoogleMeet(true)
                .build();

        ExternalAccount teacherGoogle = ExternalAccount.builder()
                .id(50L)
                .user(teacherUser)
                .provider("GOOGLE")
                .scopes(GoogleCalendarClient.READONLY_SCOPE + " " + GoogleCalendarClient.EVENTS_WRITE_SCOPE)
                .refreshTokenEncrypted(tokenEncryptionService.encrypt("1//teacher-refresh"))
                .connectedAt(Instant.now())
                .build();

        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);
        when(classroomAccessService.requireClassroomExists(10L)).thenReturn(classroom);
        when(externalAccountRepository.findByUserIdAndProvider(2L, "GOOGLE")).thenReturn(Optional.of(teacherGoogle));
        when(googleCalendarClient.refreshAccessToken("1//teacher-refresh")).thenReturn("ya29.teacher");
        when(googleCalendarClient.createMeetEvent(eq("ya29.teacher"), any()))
                .thenThrow(new AppException(ErrorCode.EXTERNAL_API_TIMEOUT));

        AppException ex = assertThrows(AppException.class, () -> classEventService.createClassEvent(10L, request));
        assertEquals(ErrorCode.EXTERNAL_API_TIMEOUT, ex.getErrorCode());
        verify(eventRepository, never()).save(any());
        verify(notificationOutboxService, never()).enqueueForAllChannels(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("createClassEvent compensates by deleting orphan Google event if DB write fails")
    void createClassEvent_DbFailureAfterGoogleCreate_CompensatesGoogleEvent() {
        Instant startAt = Instant.now().plus(2, ChronoUnit.HOURS);
        CreateClassEventRequest request = CreateClassEventRequest.builder()
                .type(EventType.MEETING)
                .title("Họp lỗi DB")
                .startAt(startAt)
                .endAt(startAt.plus(1, ChronoUnit.HOURS))
                .autoCreateGoogleMeet(true)
                .build();

        ExternalAccount teacherGoogle = ExternalAccount.builder()
                .id(50L)
                .user(teacherUser)
                .provider("GOOGLE")
                .scopes(GoogleCalendarClient.EVENTS_WRITE_SCOPE)
                .refreshTokenEncrypted(tokenEncryptionService.encrypt("1//teacher-refresh"))
                .connectedAt(Instant.now())
                .build();

        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);
        when(classroomAccessService.requireClassroomExists(10L)).thenReturn(classroom);
        when(externalAccountRepository.findByUserIdAndProvider(2L, "GOOGLE")).thenReturn(Optional.of(teacherGoogle));
        when(googleCalendarClient.refreshAccessToken("1//teacher-refresh")).thenReturn("ya29.teacher");
        when(googleCalendarClient.createMeetEvent(eq("ya29.teacher"), any()))
                .thenReturn(new GoogleCreatedEventResult("gcal-orphan-01", "https://meet.google.com/aaa-bbbb-ccc", null));
        when(userRepository.getReferenceById(2L)).thenReturn(teacherUser);
        when(eventRepository.save(any(Event.class))).thenThrow(new RuntimeException("Simulated DB write failure"));

        assertThrows(RuntimeException.class, () -> classEventService.createClassEvent(10L, request));
        verify(googleCalendarClient).deleteCalendarEvent("ya29.teacher", "gcal-orphan-01");
    }

    @Test
    @DisplayName("createClassEvent with Idempotency-Key returns cached response without calling Google twice")
    void createClassEvent_WithIdempotencyKey_ReusesCachedResponse() {
        Instant startAt = Instant.now().plus(2, ChronoUnit.HOURS);
        CreateClassEventRequest request = CreateClassEventRequest.builder()
                .type(EventType.MEETING)
                .title("Họp idempotent")
                .startAt(startAt)
                .endAt(startAt.plus(1, ChronoUnit.HOURS))
                .autoCreateGoogleMeet(true)
                .build();

        ClassEventResponse cached = new ClassEventResponse(
                3003L, 2L, 10L, classroom.getName(), EventType.MEETING, "Họp idempotent", null,
                startAt, startAt.plus(1, ChronoUnit.HOURS), "Asia/Ho_Chi_Minh",
                EventStatus.UPCOMING, "https://meet.google.com/cached-meet-url",
                EventSource.MANUAL, 0, Instant.now(), Instant.now(), true
        );

        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);
        when(classroomAccessService.requireClassroomExists(10L)).thenReturn(classroom);
        when(idempotencyService.hashPayload(any())).thenReturn("hash-123");
        when(idempotencyService.findCachedResponse(
                eq(2L),
                eq("idem-key-1"),
                eq("POST:/api/v1/classes/10/events"),
                eq("hash-123"),
                eq(ClassEventResponse.class)
        )).thenReturn(Optional.of(cached));

        ClassEventResponse result = classEventService.createClassEvent(10L, request, "idem-key-1");

        assertEquals(3003L, result.id());
        assertEquals("https://meet.google.com/cached-meet-url", result.meetingUrl());
        verify(googleCalendarClient, never()).createMeetEvent(any(), any());
        verify(eventRepository, never()).save(any());
        verify(idempotencyService, never()).saveResponse(any(), anyString(), anyString(), anyString(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("createClassEvent with endAt <= startAt throws 400 VALIDATION_ERROR")
    void createClassEvent_EndBeforeOrEqualStart_ThrowsValidationError() {
        Instant startAt = Instant.now().plus(2, ChronoUnit.HOURS);
        CreateClassEventRequest request = CreateClassEventRequest.builder()
                .type(EventType.CLASS)
                .title("Buổi học không hợp lệ")
                .startAt(startAt)
                .endAt(startAt)
                .build();

        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);
        when(classroomAccessService.requireClassroomExists(10L)).thenReturn(classroom);

        AppException ex = assertThrows(AppException.class, () -> classEventService.createClassEvent(10L, request));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getErrorCode());
        verify(eventRepository, never()).save(any());
        verify(notificationOutboxService, never()).enqueueForAllChannels(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("createClassEvent with PERSONAL type throws 400 VALIDATION_ERROR")
    void createClassEvent_PersonalType_ThrowsValidationError() {
        Instant startAt = Instant.now().plus(2, ChronoUnit.HOURS);
        CreateClassEventRequest request = CreateClassEventRequest.builder()
                .type(EventType.PERSONAL)
                .title("Không hợp lệ")
                .startAt(startAt)
                .endAt(startAt.plus(1, ChronoUnit.HOURS))
                .build();

        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);
        when(classroomAccessService.requireClassroomExists(10L)).thenReturn(classroom);

        AppException ex = assertThrows(AppException.class, () -> classEventService.createClassEvent(10L, request));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getErrorCode());
        verify(eventRepository, never()).save(any());
    }

    @Test
    @DisplayName("createClassEvent with invalid meetingUrl throws 400 VALIDATION_ERROR")
    void createClassEvent_InvalidMeetingUrl_ThrowsValidationError() {
        Instant startAt = Instant.now().plus(2, ChronoUnit.HOURS);
        CreateClassEventRequest request = CreateClassEventRequest.builder()
                .type(EventType.MEETING)
                .title("Họp lớp")
                .startAt(startAt)
                .endAt(startAt.plus(1, ChronoUnit.HOURS))
                .meetingUrl("ftp://invalid-meeting-url")
                .build();

        AppException ex = assertThrows(AppException.class, () -> classEventService.createClassEvent(10L, request));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getErrorCode());
        verify(eventRepository, never()).save(any());
    }

    @Test
    @DisplayName("createClassEvent by student throws 403 FORBIDDEN even when autoCreateGoogleMeet=true")
    void createClassEvent_Student_ThrowsForbidden() {
        authenticateAs(studentUser1);
        Instant startAt = Instant.now().plus(2, ChronoUnit.HOURS);
        CreateClassEventRequest request = CreateClassEventRequest.builder()
                .type(EventType.CLASS)
                .title("Sinh viên tạo trái phép")
                .startAt(startAt)
                .endAt(startAt.plus(1, ChronoUnit.HOURS))
                .autoCreateGoogleMeet(true)
                .build();

        doThrow(new AppException(ErrorCode.FORBIDDEN))
                .when(classroomAccessService).requireTeacherInClass(10L, 11L);

        AppException ex = assertThrows(AppException.class, () -> classEventService.createClassEvent(10L, request));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verify(eventRepository, never()).save(any());
        verify(googleCalendarClient, never()).createMeetEvent(any(), any());
    }

    @Test
    @DisplayName("updateClassEvent with mismatched version throws 409 VERSION_CONFLICT")
    void updateClassEvent_VersionMismatch_ThrowsVersionConflict() {
        Instant startAt = Instant.now().plus(3, ChronoUnit.HOURS);
        Event existing = Event.builder()
                .id(1001L)
                .owner(teacherUser)
                .classroom(classroom)
                .type(EventType.MEETING)
                .title("Họp cũ")
                .startAt(startAt)
                .endAt(startAt.plus(1, ChronoUnit.HOURS))
                .timezone("Asia/Ho_Chi_Minh")
                .status(EventStatus.UPCOMING)
                .source(EventSource.MANUAL)
                .version(2)
                .build();

        UpdateClassEventRequest request = UpdateClassEventRequest.builder()
                .type(EventType.MEETING)
                .title("Họp mới")
                .startAt(startAt.plus(1, ChronoUnit.HOURS))
                .endAt(startAt.plus(2, ChronoUnit.HOURS))
                .version(1)
                .build();

        when(eventRepository.findWithDetailsById(1001L)).thenReturn(Optional.of(existing));
        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);

        AppException ex = assertThrows(
                AppException.class,
                () -> classEventService.updateClassEvent(1001L, request, null)
        );
        assertEquals(ErrorCode.VERSION_CONFLICT, ex.getErrorCode());
        verify(eventRepository, never()).saveAndFlush(any());
        verify(notificationOutboxService, never()).enqueueForAllChannels(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("updateClassEvent syncs PATCH to Google Calendar when externalId is present")
    void updateClassEvent_WithExternalId_SyncsPatchToGoogleCalendar() {
        Instant startAt = Instant.now().plus(3, ChronoUnit.HOURS);
        Event existing = Event.builder()
                .id(1002L)
                .owner(teacherUser)
                .classroom(classroom)
                .type(EventType.MEETING)
                .title("Họp cũ")
                .description("Mô tả cũ")
                .startAt(startAt)
                .endAt(startAt.plus(1, ChronoUnit.HOURS))
                .timezone("Asia/Ho_Chi_Minh")
                .status(EventStatus.UPCOMING)
                .meetingUrl("https://meet.google.com/aaa-bbbb-ccc")
                .source(EventSource.MANUAL)
                .externalId("gcal-evt-sync-1")
                .version(0)
                .build();

        ExternalAccount teacherGoogle = ExternalAccount.builder()
                .id(50L)
                .user(teacherUser)
                .provider("GOOGLE")
                .scopes(GoogleCalendarClient.EVENTS_WRITE_SCOPE)
                .refreshTokenEncrypted(tokenEncryptionService.encrypt("1//teacher-refresh"))
                .connectedAt(Instant.now())
                .build();

        UpdateClassEventRequest request = UpdateClassEventRequest.builder()
                .type(EventType.MEETING)
                .title("Họp đã dời lịch")
                .description("Nội dung mới")
                .startAt(startAt.plus(2, ChronoUnit.HOURS))
                .endAt(startAt.plus(3, ChronoUnit.HOURS))
                .timezone("Asia/Ho_Chi_Minh")
                .version(0)
                .build();

        when(eventRepository.findWithDetailsById(1002L)).thenReturn(Optional.of(existing));
        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);
        when(externalAccountRepository.findByUserIdAndProvider(2L, "GOOGLE")).thenReturn(Optional.of(teacherGoogle));
        when(googleCalendarClient.refreshAccessToken("1//teacher-refresh")).thenReturn("ya29.teacher");
        when(eventRepository.saveAndFlush(any(Event.class))).thenAnswer(inv -> {
            Event e = inv.getArgument(0);
            e.setVersion(1);
            return e;
        });
        when(classMemberRepository.findActiveWithUserByClassIdAndRoles(10L, List.of(ClassRole.STUDENT)))
                .thenReturn(List.of(studentMember1));

        ClassEventResponse response = classEventService.updateClassEvent(1002L, request, null);

        verify(googleCalendarClient).updateCalendarEvent(
                eq("ya29.teacher"),
                eq("gcal-evt-sync-1"),
                any(GoogleMeetEventRequest.class)
        );
        assertEquals("Họp đã dời lịch", response.title());
        assertEquals("https://meet.google.com/aaa-bbbb-ccc", response.meetingUrl());
        assertTrue(response.googleMeetGenerated());
        verify(notificationOutboxService).enqueueForAllChannels(
                eq(studentUser1),
                eq("CLASS_EVENT_UPDATED"),
                eq("EVENT"),
                eq(1002L),
                eq("V1"),
                anyMap()
        );
    }

    @Test
    @DisplayName("cancelClassEvent deletes linked Google Calendar event, sets CANCELLED, and enqueues outbox")
    void cancelClassEvent_WithExternalId_DeletesGoogleEventAndSetsCancelled() {
        Instant startAt = Instant.now().plus(4, ChronoUnit.HOURS);
        Event existing = Event.builder()
                .id(1001L)
                .owner(teacherUser)
                .classroom(classroom)
                .type(EventType.MEETING)
                .title("Họp lớp hủy")
                .startAt(startAt)
                .endAt(startAt.plus(2, ChronoUnit.HOURS))
                .timezone("Asia/Ho_Chi_Minh")
                .status(EventStatus.UPCOMING)
                .meetingUrl("https://meet.google.com/aaa-bbbb-ccc")
                .source(EventSource.MANUAL)
                .externalId("gcal-cancel-001")
                .version(0)
                .build();

        ExternalAccount teacherGoogle = ExternalAccount.builder()
                .id(50L)
                .user(teacherUser)
                .provider("GOOGLE")
                .scopes(GoogleCalendarClient.EVENTS_WRITE_SCOPE)
                .refreshTokenEncrypted(tokenEncryptionService.encrypt("1//teacher-refresh"))
                .connectedAt(Instant.now())
                .build();

        when(eventRepository.findWithDetailsById(1001L)).thenReturn(Optional.of(existing));
        when(classroomAccessService.requireTeacherInClass(10L, 2L)).thenReturn(teacherMember);
        when(externalAccountRepository.findByUserIdAndProvider(2L, "GOOGLE")).thenReturn(Optional.of(teacherGoogle));
        when(googleCalendarClient.refreshAccessToken("1//teacher-refresh")).thenReturn("ya29.teacher");
        when(eventRepository.save(any(Event.class))).thenAnswer(inv -> inv.getArgument(0));
        when(classMemberRepository.findActiveWithUserByClassIdAndRoles(10L, List.of(ClassRole.STUDENT)))
                .thenReturn(List.of(studentMember1, studentMember2));

        classEventService.cancelClassEvent(1001L);

        verify(googleCalendarClient).deleteCalendarEvent("ya29.teacher", "gcal-cancel-001");
        assertEquals(EventStatus.CANCELLED, existing.getStatus());
        verify(eventRepository).save(existing);
        verify(notificationOutboxService).enqueueForAllChannels(
                eq(studentUser1),
                eq("CLASS_EVENT_CANCELLED"),
                eq("EVENT"),
                eq(1001L),
                eq(""),
                anyMap()
        );
        verify(notificationOutboxService).enqueueForAllChannels(
                eq(studentUser2),
                eq("CLASS_EVENT_CANCELLED"),
                eq("EVENT"),
                eq(1001L),
                eq(""),
                anyMap()
        );
    }

    @Test
    @DisplayName("updateClassEvent and cancelClassEvent reject STUDENT with 403 FORBIDDEN")
    void updateAndCancelClassEvent_Student_ThrowsForbidden() {
        authenticateAs(studentUser1);
        Instant startAt = Instant.now().plus(4, ChronoUnit.HOURS);
        Event existing = Event.builder()
                .id(1001L)
                .owner(teacherUser)
                .classroom(classroom)
                .type(EventType.MEETING)
                .title("Họp lớp")
                .startAt(startAt)
                .endAt(startAt.plus(1, ChronoUnit.HOURS))
                .timezone("Asia/Ho_Chi_Minh")
                .status(EventStatus.UPCOMING)
                .source(EventSource.MANUAL)
                .version(0)
                .build();

        UpdateClassEventRequest updateReq = UpdateClassEventRequest.builder()
                .type(EventType.MEETING)
                .title("Sinh viên sửa")
                .startAt(startAt.plus(1, ChronoUnit.HOURS))
                .endAt(startAt.plus(2, ChronoUnit.HOURS))
                .version(0)
                .build();

        when(eventRepository.findWithDetailsById(1001L)).thenReturn(Optional.of(existing));
        doThrow(new AppException(ErrorCode.FORBIDDEN))
                .when(classroomAccessService).requireTeacherInClass(10L, 11L);

        AppException updateEx = assertThrows(AppException.class,
                () -> classEventService.updateClassEvent(1001L, updateReq, null));
        AppException cancelEx = assertThrows(AppException.class,
                () -> classEventService.cancelClassEvent(1001L));

        assertEquals(ErrorCode.FORBIDDEN, updateEx.getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, cancelEx.getErrorCode());
        verify(eventRepository, never()).saveAndFlush(any());
        verify(eventRepository, never()).save(any());
        verify(googleCalendarClient, never()).updateCalendarEvent(any(), any(), any());
        verify(googleCalendarClient, never()).deleteCalendarEvent(any(), any());
    }

    private void authenticateAs(User user) {
        UserPrincipal principal = UserPrincipal.create(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }
}
