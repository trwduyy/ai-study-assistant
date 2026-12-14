package com.aistudy.assistant.schedule.service;

import com.aistudy.assistant.admin.service.SystemSettingService;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.common.security.TokenEncryptionService;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.entity.UserStatus;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.UserPrincipal;
import com.aistudy.assistant.schedule.dto.GoogleAuthorizeResponse;
import com.aistudy.assistant.schedule.dto.GoogleConnectionResponse;
import com.aistudy.assistant.schedule.dto.GoogleSyncRequest;
import com.aistudy.assistant.schedule.dto.GoogleSyncResponse;
import com.aistudy.assistant.schedule.entity.Event;
import com.aistudy.assistant.schedule.entity.EventSource;
import com.aistudy.assistant.schedule.entity.EventStatus;
import com.aistudy.assistant.schedule.entity.EventType;
import com.aistudy.assistant.schedule.entity.ExternalAccount;
import com.aistudy.assistant.schedule.integration.GoogleCalendarClient;
import com.aistudy.assistant.schedule.integration.GoogleCalendarEventItem;
import com.aistudy.assistant.schedule.integration.GoogleTokenResponse;
import com.aistudy.assistant.schedule.repository.EventRepository;
import com.aistudy.assistant.schedule.repository.ExternalAccountRepository;
import com.aistudy.assistant.schedule.service.impl.GoogleIntegrationServiceImpl;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GoogleIntegrationServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private ExternalAccountRepository externalAccountRepository;
    @Mock
    private EventRepository eventRepository;
    @Mock
    private GoogleCalendarClient googleCalendarClient;
    @Mock
    private TransactionTemplate transactionTemplate;
    @Mock
    private SystemSettingService systemSettingService;

    private TokenEncryptionService tokenEncryptionService;
    private GoogleOAuthStateService stateService;
    private GoogleIntegrationServiceImpl googleIntegrationService;

    private User orgUser;
    private User personalUser;

    @BeforeEach
    void setUp() {
        String base64Key = Base64.getEncoder().encodeToString(
                "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8)
        );
        tokenEncryptionService = new TokenEncryptionService(base64Key);
        stateService = new GoogleOAuthStateService(base64Key);

        googleIntegrationService = new GoogleIntegrationServiceImpl(
                userRepository,
                externalAccountRepository,
                eventRepository,
                tokenEncryptionService,
                stateService,
                googleCalendarClient,
                transactionTemplate,
                systemSettingService
        );
        ReflectionTestUtils.setField(googleIntegrationService, "allowPersonalAccounts", false);
        org.mockito.Mockito.lenient()
                .when(systemSettingService.getBooleanSetting(
                        org.mockito.ArgumentMatchers.eq(SystemSettingService.KEY_GOOGLE_ALLOW_PERSONAL_ACCOUNTS),
                        org.mockito.ArgumentMatchers.anyBoolean()
                ))
                .thenAnswer(inv -> inv.getArgument(1));

        orgUser = User.builder()
                .id(11L)
                .email("sv01@actvn.edu.vn")
                .fullName("Nguyễn Văn A")
                .passwordHash("hash")
                .role(UserRole.STUDENT)
                .status(UserStatus.ACTIVE)
                .build();

        personalUser = User.builder()
                .id(12L)
                .email("sv02@gmail.com")
                .fullName("Trần Văn B")
                .passwordHash("hash")
                .role(UserRole.STUDENT)
                .status(UserStatus.ACTIVE)
                .build();

        authenticateAs(orgUser);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("authorize blocks personal email when allowPersonalAccounts=false with 403 FORBIDDEN")
    void authorize_PersonalEmailDisallowed_ThrowsForbidden() {
        authenticateAs(personalUser);
        when(userRepository.findById(12L)).thenReturn(Optional.of(personalUser));

        AppException ex = assertThrows(AppException.class, () -> googleIntegrationService.authorize());
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    @Test
    @DisplayName("authorize returns Google OAuth URL with read-only scope for @actvn.edu.vn user")
    void authorize_OrganizationEmail_ReturnsReadOnlyAuthorizeUrl() {
        when(userRepository.findById(11L)).thenReturn(Optional.of(orgUser));
        when(googleCalendarClient.buildAuthorizeUrl(any())).thenAnswer(inv ->
                "https://accounts.google.com/o/oauth2/v2/auth?state=" + inv.getArgument(0)
        );

        GoogleAuthorizeResponse response = googleIntegrationService.authorize();

        assertEquals(List.of(GoogleCalendarClient.READONLY_SCOPE), response.scopes());
        assertTrue(response.authorizeUrl().startsWith("https://accounts.google.com/o/oauth2/v2/auth?state="));
    }

    @Test
    @DisplayName("syncCalendar twice with same externalId upserts without creating duplicates")
    void syncCalendar_TwiceWithSameExternalId_UpsertsWithoutDuplicate() {
        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> callback = inv.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        String encryptedToken = tokenEncryptionService.encrypt("1//0gGoogleRefreshToken");
        ExternalAccount account = ExternalAccount.builder()
                .id(1L)
                .user(orgUser)
                .provider("GOOGLE")
                .scopes(GoogleCalendarClient.READONLY_SCOPE)
                .refreshTokenEncrypted(encryptedToken)
                .connectedAt(Instant.now())
                .build();

        when(externalAccountRepository.findByUserIdAndProvider(11L, "GOOGLE")).thenReturn(Optional.of(account));
        when(googleCalendarClient.refreshAccessToken("1//0gGoogleRefreshToken")).thenReturn("ya29.access");
        when(userRepository.getReferenceById(11L)).thenReturn(orgUser);

        GoogleCalendarEventItem initialGoogleEvent = new GoogleCalendarEventItem(
                "google-evt-abc",
                "confirmed",
                "Lịch Google ban đầu",
                "Mô tả 1",
                Instant.parse("2026-11-28T01:00:00Z"),
                Instant.parse("2026-11-28T02:00:00Z"),
                "Asia/Ho_Chi_Minh",
                "https://meet.google.com/aaa-bbbb-ccc"
        );
        GoogleCalendarEventItem updatedGoogleEvent = new GoogleCalendarEventItem(
                "google-evt-abc",
                "confirmed",
                "Lịch Google đã cập nhật",
                "Mô tả 2",
                Instant.parse("2026-11-28T02:00:00Z"),
                Instant.parse("2026-11-28T03:00:00Z"),
                "Asia/Ho_Chi_Minh",
                "https://meet.google.com/aaa-bbbb-ccc"
        );

        when(googleCalendarClient.fetchPrimaryEvents(any(), any(), any()))
                .thenReturn(List.of(initialGoogleEvent))
                .thenReturn(List.of(updatedGoogleEvent));

        Event persistedEvent = Event.builder()
                .id(9001L)
                .owner(orgUser)
                .type(EventType.PERSONAL)
                .source(EventSource.GOOGLE)
                .externalId("google-evt-abc")
                .title("Lịch Google ban đầu")
                .startAt(Instant.parse("2026-11-28T01:00:00Z"))
                .endAt(Instant.parse("2026-11-28T02:00:00Z"))
                .timezone("Asia/Ho_Chi_Minh")
                .status(EventStatus.UPCOMING)
                .build();

        when(eventRepository.findByOwnerIdAndSourceAndExternalIdIn(11L, EventSource.GOOGLE, List.of("google-evt-abc")))
                .thenReturn(List.of())
                .thenReturn(List.of(persistedEvent));
        when(eventRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(externalAccountRepository.save(any(ExternalAccount.class))).thenAnswer(inv -> inv.getArgument(0));

        GoogleSyncRequest syncReq = new GoogleSyncRequest(
                Instant.parse("2026-11-25T00:00:00Z"),
                Instant.parse("2026-12-25T00:00:00Z")
        );

        GoogleSyncResponse firstSync = googleIntegrationService.syncCalendar(syncReq);
        GoogleSyncResponse secondSync = googleIntegrationService.syncCalendar(syncReq);

        assertEquals(1, firstSync.createdCount());
        assertEquals(0, firstSync.updatedCount());
        assertEquals(0, secondSync.createdCount());
        assertEquals(1, secondSync.updatedCount());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Event>> savedEventsCaptor = ArgumentCaptor.forClass(List.class);
        verify(eventRepository, times(2)).saveAll(savedEventsCaptor.capture());

        List<Event> secondBatch = savedEventsCaptor.getAllValues().get(1);
        assertEquals(1, secondBatch.size());
        assertSame(persistedEvent, secondBatch.get(0), "Second sync must reuse existing Event record instead of inserting a duplicate");
        assertEquals("Lịch Google đã cập nhật", persistedEvent.getTitle());
        assertEquals(Instant.parse("2026-11-28T02:00:00Z"), persistedEvent.getStartAt());
    }

    @Test
    @DisplayName("authorize allows personal email when GOOGLE_ALLOW_PERSONAL_ACCOUNTS setting is dynamically true")
    void authorize_PersonalEmailAllowedByDynamicSetting_Succeeds() {
        authenticateAs(personalUser);
        when(userRepository.findById(12L)).thenReturn(Optional.of(personalUser));
        when(systemSettingService.getBooleanSetting(
                org.mockito.ArgumentMatchers.eq(SystemSettingService.KEY_GOOGLE_ALLOW_PERSONAL_ACCOUNTS),
                org.mockito.ArgumentMatchers.anyBoolean()
        )).thenReturn(true);
        when(googleCalendarClient.buildAuthorizeUrl(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn("https://accounts.google.com/o/oauth2/v2/auth?state=ok");

        GoogleAuthorizeResponse response = googleIntegrationService.authorize();
        assertTrue(response.authorizeUrl().startsWith("https://accounts.google.com/"));
    }

    @Test
    @DisplayName("authorize for TEACHER defaults to readonly + calendar.events Meet scope unless mode=read")
    void authorize_TeacherDefaultAndReadMode_ResolvesScopesCorrectly() {
        User teacherUser = User.builder()
                .id(20L)
                .email("gv01@actvn.edu.vn")
                .fullName("TS. Lê Văn T")
                .passwordHash("hash")
                .role(UserRole.TEACHER)
                .status(UserStatus.ACTIVE)
                .build();
        authenticateAs(teacherUser);
        when(userRepository.findById(20L)).thenReturn(Optional.of(teacherUser));
        when(googleCalendarClient.buildAuthorizeUrl(any(), anyList())).thenReturn("https://accounts.google.com/o/oauth2/v2/auth?meet=1");
        when(googleCalendarClient.buildAuthorizeUrl(any())).thenReturn("https://accounts.google.com/o/oauth2/v2/auth?read=1");

        GoogleAuthorizeResponse meetRes = googleIntegrationService.authorize(null, null);
        assertEquals(
                List.of(GoogleCalendarClient.READONLY_SCOPE, GoogleCalendarClient.EVENTS_WRITE_SCOPE),
                meetRes.scopes()
        );

        GoogleAuthorizeResponse readRes = googleIntegrationService.authorize("read", null);
        assertEquals(List.of(GoogleCalendarClient.READONLY_SCOPE), readRes.scopes());
    }

    @Test
    @DisplayName("authorize with mode=meet rejects STUDENT with 403 FORBIDDEN")
    void authorize_StudentMeetMode_ThrowsForbidden() {
        when(userRepository.findById(11L)).thenReturn(Optional.of(orgUser));

        AppException ex = assertThrows(AppException.class, () -> googleIntegrationService.authorize("meet", true));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    @Test
    @DisplayName("handleCallback stores granted scopes and email, and status returns canCreateGoogleMeet=true")
    void handleCallback_StoresScopesAndEmail_AndStatusReportsMeetReady() {
        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> callback = inv.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        User teacherUser = User.builder()
                .id(20L)
                .email("gv01@actvn.edu.vn")
                .fullName("TS. Lê Văn T")
                .passwordHash("hash")
                .role(UserRole.TEACHER)
                .status(UserStatus.ACTIVE)
                .build();
        authenticateAs(teacherUser);
        String state = stateService.createState(20L);

        when(userRepository.findById(20L)).thenReturn(Optional.of(teacherUser));
        when(userRepository.getReferenceById(20L)).thenReturn(teacherUser);
        when(googleCalendarClient.exchangeAuthorizationCode("oauth-code-1")).thenReturn(new GoogleTokenResponse(
                "ya29.access",
                "1//new-refresh-token",
                GoogleCalendarClient.READONLY_SCOPE + " " + GoogleCalendarClient.EVENTS_WRITE_SCOPE,
                3600L
        ));
        when(googleCalendarClient.fetchAccountEmail("ya29.access")).thenReturn("gv01@actvn.edu.vn");
        when(externalAccountRepository.findByUserIdAndProvider(20L, "GOOGLE")).thenReturn(Optional.empty());
        when(externalAccountRepository.save(any(ExternalAccount.class))).thenAnswer(inv -> inv.getArgument(0));

        GoogleConnectionResponse callbackRes = googleIntegrationService.handleCallback("oauth-code-1", state);

        assertTrue(callbackRes.connected());
        assertTrue(callbackRes.canCreateGoogleMeet());
        assertEquals("gv01@actvn.edu.vn", callbackRes.googleEmail());
        assertEquals(
                List.of(GoogleCalendarClient.READONLY_SCOPE, GoogleCalendarClient.EVENTS_WRITE_SCOPE),
                callbackRes.scopes()
        );
    }

    @Test
    @DisplayName("getConnectionStatus returns disconnected when no external account exists")
    void getConnectionStatus_NotConnected_ReturnsDisconnected() {
        when(externalAccountRepository.findByUserIdAndProvider(11L, "GOOGLE")).thenReturn(Optional.empty());

        GoogleConnectionResponse status = googleIntegrationService.getConnectionStatus();

        assertFalse(status.connected());
        assertFalse(status.canCreateGoogleMeet());
        assertNull(status.googleEmail());
    }

    @Test
    @DisplayName("syncCalendar skips Google event IDs already owned by a classroom event to avoid duplicates")
    void syncCalendar_SkipsClassEventExternalId_PreventsDuplicate() {
        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> callback = inv.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        User teacherUser = User.builder()
                .id(20L)
                .email("gv01@actvn.edu.vn")
                .fullName("TS. Lê Văn T")
                .passwordHash("hash")
                .role(UserRole.TEACHER)
                .status(UserStatus.ACTIVE)
                .build();
        authenticateAs(teacherUser);

        String encryptedToken = tokenEncryptionService.encrypt("1//teacherRefresh");
        ExternalAccount account = ExternalAccount.builder()
                .id(9L)
                .user(teacherUser)
                .provider("GOOGLE")
                .externalEmail("gv01@actvn.edu.vn")
                .scopes(GoogleCalendarClient.READONLY_SCOPE + " " + GoogleCalendarClient.EVENTS_WRITE_SCOPE)
                .refreshTokenEncrypted(encryptedToken)
                .connectedAt(Instant.now())
                .build();

        when(externalAccountRepository.findByUserIdAndProvider(20L, "GOOGLE")).thenReturn(Optional.of(account));
        when(googleCalendarClient.refreshAccessToken("1//teacherRefresh")).thenReturn("ya29.teacher");
        when(userRepository.getReferenceById(20L)).thenReturn(teacherUser);

        GoogleCalendarEventItem classMeetItem = new GoogleCalendarEventItem(
                "gcal-class-meet-01",
                "confirmed",
                "Họp lớp Mạng",
                null,
                Instant.parse("2026-11-28T01:00:00Z"),
                Instant.parse("2026-11-28T02:00:00Z"),
                "Asia/Ho_Chi_Minh",
                "https://meet.google.com/aaa-bbbb-ccc"
        );
        GoogleCalendarEventItem personalGoogleItem = new GoogleCalendarEventItem(
                "gcal-personal-02",
                "confirmed",
                "Họp khoa",
                null,
                Instant.parse("2026-11-28T04:00:00Z"),
                Instant.parse("2026-11-28T05:00:00Z"),
                "Asia/Ho_Chi_Minh",
                null
        );

        when(googleCalendarClient.fetchPrimaryEvents(any(), any(), any()))
                .thenReturn(List.of(classMeetItem, personalGoogleItem));
        when(eventRepository.findClassEventExternalIdsByOwnerIdAndExternalIdIn(
                20L, List.of("gcal-class-meet-01", "gcal-personal-02")
        )).thenReturn(List.of("gcal-class-meet-01"));
        when(eventRepository.findByOwnerIdAndSourceAndExternalIdIn(
                20L, EventSource.GOOGLE, List.of("gcal-class-meet-01", "gcal-personal-02")
        )).thenReturn(List.of());
        when(eventRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(externalAccountRepository.save(any(ExternalAccount.class))).thenAnswer(inv -> inv.getArgument(0));

        GoogleSyncResponse response = googleIntegrationService.syncCalendar(new GoogleSyncRequest(
                Instant.parse("2026-11-25T00:00:00Z"),
                Instant.parse("2026-12-25T00:00:00Z")
        ));

        assertEquals(1, response.createdCount());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Event>> captor = ArgumentCaptor.forClass(List.class);
        verify(eventRepository).saveAll(captor.capture());
        assertEquals(1, captor.getValue().size());
        assertEquals("gcal-personal-02", captor.getValue().get(0).getExternalId());
    }

    @Test
    @DisplayName("syncCalendar skips locallyModified Google events (both edited and locally cancelled) and excludes them from stats")
    void syncCalendar_PreservesLocallyEditedAndDeletedGoogleEvents() {
        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> callback = inv.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        String encryptedToken = tokenEncryptionService.encrypt("1//studentRefresh");
        ExternalAccount account = ExternalAccount.builder()
                .id(1L)
                .user(orgUser)
                .provider("GOOGLE")
                .scopes(GoogleCalendarClient.READONLY_SCOPE)
                .refreshTokenEncrypted(encryptedToken)
                .connectedAt(Instant.now())
                .build();

        when(externalAccountRepository.findByUserIdAndProvider(11L, "GOOGLE")).thenReturn(Optional.of(account));
        when(googleCalendarClient.refreshAccessToken("1//studentRefresh")).thenReturn("ya29.access");
        when(userRepository.getReferenceById(11L)).thenReturn(orgUser);

        Instant baseTime = Instant.parse("2026-11-28T01:00:00Z");
        GoogleCalendarEventItem gEditedOnRemote = new GoogleCalendarEventItem(
                "gcal-edited",
                "confirmed",
                "Tiêu đề mới trên Google (không được đè)",
                null,
                baseTime.plusSeconds(3600),
                baseTime.plusSeconds(7200),
                "Asia/Ho_Chi_Minh",
                null
        );
        GoogleCalendarEventItem gStillActiveOnRemote = new GoogleCalendarEventItem(
                "gcal-deleted-locally",
                "confirmed",
                "Sự kiện đã bị user xóa trên app",
                null,
                baseTime.plusSeconds(10800),
                baseTime.plusSeconds(14400),
                "Asia/Ho_Chi_Minh",
                null
        );
        GoogleCalendarEventItem gUnmodifiedOnRemote = new GoogleCalendarEventItem(
                "gcal-unmodified",
                "confirmed",
                "Lịch Google mới chưa từng sửa cục bộ",
                null,
                baseTime.plusSeconds(18000),
                baseTime.plusSeconds(21600),
                "Asia/Ho_Chi_Minh",
                null
        );

        when(googleCalendarClient.fetchPrimaryEvents(any(), any(), any()))
                .thenReturn(List.of(gEditedOnRemote, gStillActiveOnRemote, gUnmodifiedOnRemote));

        Event locallyEdited = Event.builder()
                .id(9101L)
                .owner(orgUser)
                .type(EventType.PERSONAL)
                .source(EventSource.GOOGLE)
                .externalId("gcal-edited")
                .title("Tiêu đề đã sửa tại app")
                .startAt(baseTime)
                .endAt(baseTime.plusSeconds(1800))
                .timezone("Asia/Ho_Chi_Minh")
                .status(EventStatus.UPCOMING)
                .locallyModified(true)
                .build();

        Event locallyDeleted = Event.builder()
                .id(9102L)
                .owner(orgUser)
                .type(EventType.PERSONAL)
                .source(EventSource.GOOGLE)
                .externalId("gcal-deleted-locally")
                .title("Sự kiện đã bị user xóa trên app")
                .startAt(baseTime.plusSeconds(10800))
                .endAt(baseTime.plusSeconds(14400))
                .timezone("Asia/Ho_Chi_Minh")
                .status(EventStatus.CANCELLED)
                .locallyModified(true)
                .build();

        Event unmodified = Event.builder()
                .id(9103L)
                .owner(orgUser)
                .type(EventType.PERSONAL)
                .source(EventSource.GOOGLE)
                .externalId("gcal-unmodified")
                .title("Lịch Google cũ")
                .startAt(baseTime.plusSeconds(18000))
                .endAt(baseTime.plusSeconds(21600))
                .timezone("Asia/Ho_Chi_Minh")
                .status(EventStatus.UPCOMING)
                .locallyModified(false)
                .build();

        when(eventRepository.findByOwnerIdAndSourceAndExternalIdIn(
                11L, EventSource.GOOGLE, List.of("gcal-edited", "gcal-deleted-locally", "gcal-unmodified")
        )).thenReturn(List.of(locallyEdited, locallyDeleted, unmodified));
        when(eventRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(externalAccountRepository.save(any(ExternalAccount.class))).thenAnswer(inv -> inv.getArgument(0));

        GoogleSyncResponse response = googleIntegrationService.syncCalendar(new GoogleSyncRequest(
                Instant.parse("2026-11-25T00:00:00Z"),
                Instant.parse("2026-12-25T00:00:00Z")
        ));

        assertEquals(1, response.syncedCount());
        assertEquals(0, response.createdCount());
        assertEquals(1, response.updatedCount());
        assertEquals(0, response.cancelledCount());

        assertEquals("Tiêu đề đã sửa tại app", locallyEdited.getTitle());
        assertEquals(baseTime, locallyEdited.getStartAt());
        assertEquals(EventStatus.CANCELLED, locallyDeleted.getStatus());
        assertEquals("Lịch Google mới chưa từng sửa cục bộ", unmodified.getTitle());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Event>> captor = ArgumentCaptor.forClass(List.class);
        verify(eventRepository).saveAll(captor.capture());
        assertEquals(1, captor.getValue().size());
        assertSame(unmodified, captor.getValue().get(0));
    }

    private void authenticateAs(User user) {
        UserPrincipal principal = UserPrincipal.create(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }
}
