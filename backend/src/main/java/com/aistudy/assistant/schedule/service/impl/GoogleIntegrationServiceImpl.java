package com.aistudy.assistant.schedule.service.impl;

import com.aistudy.assistant.admin.service.SystemSettingService;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.common.security.TokenEncryptionService;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.SecurityUtils;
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
import com.aistudy.assistant.schedule.integration.GoogleScopeUtils;
import com.aistudy.assistant.schedule.integration.GoogleTokenResponse;
import com.aistudy.assistant.schedule.repository.EventRepository;
import com.aistudy.assistant.schedule.repository.ExternalAccountRepository;
import com.aistudy.assistant.schedule.service.EventValidationSupport;
import com.aistudy.assistant.schedule.service.GoogleIntegrationService;
import com.aistudy.assistant.schedule.service.GoogleOAuthStateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Google Calendar integration service (FR-16, controlled D-06, BR-10).
 * Personal events/tasks remain read-only from Google; teachers/admins may additionally grant
 * {@code calendar.events} scope for teacher-managed classroom Google Meet events.
 * All outbound Google OAuth/Calendar API HTTP calls execute strictly outside DB transactions (BR-12).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoogleIntegrationServiceImpl implements GoogleIntegrationService {

    public static final String PROVIDER_GOOGLE = "GOOGLE";
    private static final String MODE_READ = "read";
    private static final String MODE_MEET = "meet";
    private static final String ORGANIZATION_EMAIL_DOMAIN = "@actvn.edu.vn";
    private static final Duration DEFAULT_SYNC_PAST_WINDOW = Duration.ofDays(7);
    private static final Duration DEFAULT_SYNC_FUTURE_WINDOW = Duration.ofDays(60);

    private final UserRepository userRepository;
    private final ExternalAccountRepository externalAccountRepository;
    private final EventRepository eventRepository;
    private final TokenEncryptionService tokenEncryptionService;
    private final GoogleOAuthStateService stateService;
    private final GoogleCalendarClient googleCalendarClient;
    private final TransactionTemplate transactionTemplate;
    private final SystemSettingService systemSettingService;

    @Value("${app.google.allow-personal-accounts:false}")
    private boolean allowPersonalAccounts;

    @Override
    @Transactional(readOnly = true)
    public GoogleAuthorizeResponse authorize(String mode, Boolean includeMeetWrite) {
        Long currentUserId = SecurityUtils.currentUserId();
        User user = userRepository.findById(currentUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        enforceGooglePolicy(user.getEmail());

        List<String> requestedScopes = resolveRequestedScopes(user.getRole(), mode, includeMeetWrite);
        String state = stateService.createState(currentUserId);
        String authorizeUrl = requestedScopes.size() == 1
                && GoogleCalendarClient.READONLY_SCOPE.equals(requestedScopes.get(0))
                ? googleCalendarClient.buildAuthorizeUrl(state)
                : googleCalendarClient.buildAuthorizeUrl(state, requestedScopes);
        return new GoogleAuthorizeResponse(authorizeUrl, requestedScopes);
    }

    @Override
    public GoogleConnectionResponse handleCallback(String code, String state) {
        Long userId = stateService.verifyAndExtractUserId(state);
        verifyAuthenticatedUserMatchesIfPresent(userId);

        // Brief read check before calling Google OAuth outside transaction
        String userEmail = transactionTemplate.execute(status -> {
            status.setRollbackOnly();
            return userRepository.findById(userId)
                    .map(User::getEmail)
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        });
        enforceGooglePolicy(userEmail);

        // External OAuth & best-effort primary calendar email lookup strictly outside DB transaction
        GoogleTokenResponse tokenResponse = googleCalendarClient.exchangeAuthorizationCode(code);
        String fetchedGoogleEmail = googleCalendarClient.fetchAccountEmail(tokenResponse.accessToken());
        String encryptedRefreshToken = StringUtils.hasText(tokenResponse.refreshToken())
                ? tokenEncryptionService.encrypt(tokenResponse.refreshToken())
                : null;

        ExternalAccount savedAccount = transactionTemplate.execute(status -> {
            ExternalAccount account = externalAccountRepository.findByUserIdAndProvider(userId, PROVIDER_GOOGLE)
                    .orElseGet(() -> ExternalAccount.builder()
                            .user(userRepository.getReferenceById(userId))
                            .provider(PROVIDER_GOOGLE)
                            .build());

            if (encryptedRefreshToken != null) {
                account.setRefreshTokenEncrypted(encryptedRefreshToken);
            } else if (!StringUtils.hasText(account.getRefreshTokenEncrypted())) {
                throw new AppException(
                        ErrorCode.GOOGLE_API_ERROR,
                        "Google không cấp refresh token. Vui lòng thu hồi quyền cũ và thử kết nối lại."
                );
            }

            account.setScopes(GoogleScopeUtils.normalizeGrantedScopes(
                    tokenResponse.scope(),
                    account.getScopes(),
                    GoogleCalendarClient.READONLY_SCOPE
            ));
            if (StringUtils.hasText(fetchedGoogleEmail)) {
                account.setExternalEmail(fetchedGoogleEmail.trim());
            }
            account.setConnectedAt(Instant.now());
            return externalAccountRepository.save(account);
        });

        log.info("Connected Google Calendar for userId={} canCreateMeet={}",
                userId, GoogleScopeUtils.hasMeetWriteScope(savedAccount.getScopes()));
        return toConnectionResponse(savedAccount);
    }

    @Override
    @Transactional(readOnly = true)
    public GoogleConnectionResponse getConnectionStatus() {
        Long currentUserId = SecurityUtils.currentUserId();
        return externalAccountRepository.findByUserIdAndProvider(currentUserId, PROVIDER_GOOGLE)
                .map(this::toConnectionResponse)
                .orElseGet(() -> GoogleConnectionResponse.disconnected(PROVIDER_GOOGLE));
    }

    @Override
    public GoogleSyncResponse syncCalendar(GoogleSyncRequest request) {
        Long currentUserId = SecurityUtils.currentUserId();
        Instant now = Instant.now();
        Instant from = request != null && request.getFrom() != null
                ? request.getFrom()
                : now.minus(DEFAULT_SYNC_PAST_WINDOW);
        Instant to = request != null && request.getTo() != null
                ? request.getTo()
                : now.plus(DEFAULT_SYNC_FUTURE_WINDOW);
        EventValidationSupport.validateTimeWindow(from, to);

        // 1. Read encrypted refresh token in short read-only transaction
        AccountSyncSnapshot accountSnapshot = transactionTemplate.execute(status -> {
            status.setRollbackOnly();
            ExternalAccount account = externalAccountRepository.findByUserIdAndProvider(currentUserId, PROVIDER_GOOGLE)
                    .orElseThrow(() -> new AppException(ErrorCode.EXTERNAL_ACCOUNT_NOT_FOUND));
            return new AccountSyncSnapshot(
                    account.getRefreshTokenEncrypted(),
                    StringUtils.hasText(account.getExternalEmail())
            );
        });

        // 2. Decrypt & call Google OAuth + Calendar API strictly outside DB transaction
        String refreshToken = tokenEncryptionService.decrypt(accountSnapshot.encryptedRefreshToken());
        String accessToken = googleCalendarClient.refreshAccessToken(refreshToken);
        List<GoogleCalendarEventItem> fetchedItems = googleCalendarClient.fetchPrimaryEvents(accessToken, from, to);
        String resolvedGoogleEmail = !accountSnapshot.hasEmail()
                ? googleCalendarClient.fetchAccountEmail(accessToken)
                : null;

        // 3. Upsert fetched events atomically inside DB transaction, skipping teacher-created class meetings
        GoogleSyncResponse response = transactionTemplate.execute(status -> {
            ExternalAccount account = externalAccountRepository.findByUserIdAndProvider(currentUserId, PROVIDER_GOOGLE)
                    .orElseThrow(() -> new AppException(ErrorCode.EXTERNAL_ACCOUNT_NOT_FOUND));

            List<String> externalIds = fetchedItems.stream()
                    .map(GoogleCalendarEventItem::externalId)
                    .filter(StringUtils::hasText)
                    .distinct()
                    .toList();

            Set<String> classEventExternalIds = externalIds.isEmpty()
                    ? Set.of()
                    : new HashSet<>(eventRepository.findClassEventExternalIdsByOwnerIdAndExternalIdIn(
                            currentUserId,
                            externalIds
                    ));

            Map<String, Event> existingByExternalId = externalIds.isEmpty()
                    ? Map.of()
                    : eventRepository.findByOwnerIdAndSourceAndExternalIdIn(currentUserId, EventSource.GOOGLE, externalIds)
                            .stream()
                            .collect(Collectors.toMap(Event::getExternalId, Function.identity(), (first, ignored) -> first));

            User owner = userRepository.getReferenceById(currentUserId);
            List<Event> toSave = new ArrayList<>();
            int createdCount = 0;
            int updatedCount = 0;
            int cancelledCount = 0;

            for (GoogleCalendarEventItem item : fetchedItems) {
                if (!StringUtils.hasText(item.externalId()) || classEventExternalIds.contains(item.externalId())) {
                    continue;
                }

                Event existing = existingByExternalId.get(item.externalId());
                if (existing != null && existing.isLocallyModified()) {
                    continue;
                }

                if ("cancelled".equalsIgnoreCase(item.status())) {
                    if (existing != null && existing.getStatus() != EventStatus.CANCELLED) {
                        existing.setStatus(EventStatus.CANCELLED);
                        toSave.add(existing);
                        cancelledCount++;
                    }
                    continue;
                }

                if (existing == null) {
                    Event created = Event.builder()
                            .owner(owner)
                            .classroom(null)
                            .type(EventType.PERSONAL)
                            .title(item.title())
                            .description(item.description())
                            .startAt(item.startAt())
                            .endAt(item.endAt())
                            .timezone(item.timezone())
                            .status(EventStatus.UPCOMING)
                            .meetingUrl(item.meetingUrl())
                            .source(EventSource.GOOGLE)
                            .externalId(item.externalId())
                            .build();
                    toSave.add(created);
                    createdCount++;
                } else {
                    existing.setTitle(item.title());
                    existing.setDescription(item.description());
                    existing.setStartAt(item.startAt());
                    existing.setEndAt(item.endAt());
                    existing.setTimezone(item.timezone());
                    existing.setMeetingUrl(item.meetingUrl());
                    existing.setStatus(EventStatus.UPCOMING);
                    toSave.add(existing);
                    updatedCount++;
                }
            }

            if (!toSave.isEmpty()) {
                eventRepository.saveAll(toSave);
            }

            Instant syncedAt = Instant.now();
            account.setLastSyncedAt(syncedAt);
            if (!StringUtils.hasText(account.getExternalEmail()) && StringUtils.hasText(resolvedGoogleEmail)) {
                account.setExternalEmail(resolvedGoogleEmail.trim());
            }
            externalAccountRepository.save(account);

            return new GoogleSyncResponse(
                    PROVIDER_GOOGLE,
                    createdCount + updatedCount + cancelledCount,
                    createdCount,
                    updatedCount,
                    cancelledCount,
                    syncedAt
            );
        });

        log.info("Synced Google Calendar for userId={} created={} updated={} cancelled={}",
                currentUserId, response.createdCount(), response.updatedCount(), response.cancelledCount());
        return response;
    }

    @Override
    @Transactional
    public void disconnectGoogle() {
        Long currentUserId = SecurityUtils.currentUserId();
        ExternalAccount account = externalAccountRepository.findByUserIdAndProvider(currentUserId, PROVIDER_GOOGLE)
                .orElseThrow(() -> new AppException(ErrorCode.EXTERNAL_ACCOUNT_NOT_FOUND));

        eventRepository.deleteByOwnerIdAndSource(currentUserId, EventSource.GOOGLE);
        externalAccountRepository.delete(account);
        log.info("Disconnected Google Calendar and removed synced Google events for userId={}", currentUserId);
    }

    private List<String> resolveRequestedScopes(UserRole role, String rawMode, Boolean includeMeetWrite) {
        String normalizedMode = StringUtils.hasText(rawMode) ? rawMode.trim().toLowerCase(Locale.ROOT) : null;
        if (normalizedMode != null && !MODE_READ.equals(normalizedMode) && !MODE_MEET.equals(normalizedMode)) {
            throw new AppException(
                    ErrorCode.VALIDATION_ERROR,
                    "Chế độ liên kết Google không hợp lệ (hỗ trợ: read hoặc meet)."
            );
        }

        boolean explicitReadOnly = MODE_READ.equals(normalizedMode) && !Boolean.TRUE.equals(includeMeetWrite);
        boolean explicitMeetWrite = MODE_MEET.equals(normalizedMode) || Boolean.TRUE.equals(includeMeetWrite);
        boolean privilegedRole = role == UserRole.TEACHER || role == UserRole.ADMIN;

        if (explicitMeetWrite && !privilegedRole) {
            throw new AppException(
                    ErrorCode.FORBIDDEN,
                    "Chỉ Giảng viên hoặc Quản trị viên mới được cấp quyền tạo phòng họp Google Meet."
            );
        }

        boolean grantMeetWrite = !explicitReadOnly && (explicitMeetWrite || privilegedRole);
        if (grantMeetWrite) {
            return List.of(GoogleCalendarClient.READONLY_SCOPE, GoogleCalendarClient.EVENTS_WRITE_SCOPE);
        }
        return List.of(GoogleCalendarClient.READONLY_SCOPE);
    }

    private GoogleConnectionResponse toConnectionResponse(ExternalAccount account) {
        List<String> scopes = GoogleScopeUtils.parseScopes(account.getScopes());
        return new GoogleConnectionResponse(
                PROVIDER_GOOGLE,
                true,
                account.getExternalEmail(),
                GoogleScopeUtils.hasMeetWriteScope(account.getScopes()),
                scopes,
                account.getConnectedAt(),
                account.getLastSyncedAt()
        );
    }

    private void enforceGooglePolicy(String email) {
        boolean allowPersonal = systemSettingService.getBooleanSetting(
                SystemSettingService.KEY_GOOGLE_ALLOW_PERSONAL_ACCOUNTS,
                allowPersonalAccounts
        );
        if (allowPersonal) {
            return;
        }
        String normalized = email != null ? email.trim().toLowerCase(Locale.ROOT) : "";
        if (!normalized.endsWith(ORGANIZATION_EMAIL_DOMAIN)) {
            throw new AppException(
                    ErrorCode.FORBIDDEN,
                    "Tài khoản cá nhân chưa được phép đồng bộ Google Calendar. Vui lòng sử dụng email tổ chức ("
                            + ORGANIZATION_EMAIL_DOMAIN + ") hoặc liên hệ quản trị viên."
            );
        }
    }

    private void verifyAuthenticatedUserMatchesIfPresent(Long stateUserId) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof UserPrincipal principal) {
            if (!principal.getId().equals(stateUserId)) {
                throw new AppException(ErrorCode.FORBIDDEN, "Trạng thái OAuth không khớp với người dùng đang đăng nhập.");
            }
        }
    }

    private record AccountSyncSnapshot(String encryptedRefreshToken, boolean hasEmail) {
    }
}
