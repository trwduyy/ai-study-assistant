package com.aistudy.assistant.meeting.service.impl;

import com.aistudy.assistant.classroom.entity.ClassMember;
import com.aistudy.assistant.classroom.entity.ClassRole;
import com.aistudy.assistant.classroom.entity.Classroom;
import com.aistudy.assistant.classroom.repository.ClassMemberRepository;
import com.aistudy.assistant.classroom.service.ClassroomAccessService;
import com.aistudy.assistant.common.dto.FieldErrorDetail;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.common.idempotency.IdempotencyService;
import com.aistudy.assistant.common.security.TokenEncryptionService;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.SecurityUtils;
import com.aistudy.assistant.meeting.dto.ClassEventResponse;
import com.aistudy.assistant.meeting.dto.CreateClassEventRequest;
import com.aistudy.assistant.meeting.dto.UpdateClassEventRequest;
import com.aistudy.assistant.meeting.mapper.ClassEventMapper;
import com.aistudy.assistant.meeting.service.ClassEventService;
import com.aistudy.assistant.notification.service.NotificationOutboxService;
import com.aistudy.assistant.schedule.entity.Event;
import com.aistudy.assistant.schedule.entity.EventSource;
import com.aistudy.assistant.schedule.entity.EventStatus;
import com.aistudy.assistant.schedule.entity.EventType;
import com.aistudy.assistant.schedule.entity.ExternalAccount;
import com.aistudy.assistant.schedule.integration.GoogleCalendarClient;
import com.aistudy.assistant.schedule.integration.GoogleCreatedEventResult;
import com.aistudy.assistant.schedule.integration.GoogleMeetEventRequest;
import com.aistudy.assistant.schedule.integration.GoogleScopeUtils;
import com.aistudy.assistant.schedule.repository.EventRepository;
import com.aistudy.assistant.schedule.repository.ExternalAccountRepository;
import com.aistudy.assistant.schedule.service.EventValidationSupport;
import com.aistudy.assistant.schedule.service.impl.GoogleIntegrationServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Business service for classroom learning/test/meeting events (FR-15, controlled D-06)
 * with outbox notifications to active students, optimistic locking, idempotent Google Meet
 * provisioning, and strict non-transactional isolation during external Google HTTP calls (BR-12).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClassEventServiceImpl implements ClassEventService {

    private static final Set<EventType> ALLOWED_CLASS_EVENT_TYPES = EnumSet.of(
            EventType.CLASS,
            EventType.TEST,
            EventType.MEETING
    );
    private static final Duration CREATE_EVENT_IDEMPOTENCY_TTL = Duration.ofHours(24);

    private final EventRepository eventRepository;
    private final ClassMemberRepository classMemberRepository;
    private final UserRepository userRepository;
    private final ClassroomAccessService classroomAccessService;
    private final NotificationOutboxService notificationOutboxService;
    private final ClassEventMapper classEventMapper;
    private final ExternalAccountRepository externalAccountRepository;
    private final TokenEncryptionService tokenEncryptionService;
    private final GoogleCalendarClient googleCalendarClient;
    private final TransactionTemplate transactionTemplate;
    private final IdempotencyService idempotencyService;

    @Override
    public ClassEventResponse createClassEvent(Long classId, CreateClassEventRequest request, String idempotencyKey) {
        Long currentUserId = SecurityUtils.currentUserId();
        boolean autoCreateMeet = request.isAutoCreateGoogleMeet();
        String trimmedTitle = request.getTitle().trim();
        String normalizedDesc = EventValidationSupport.trimToNull(request.getDescription());
        String timezone = EventValidationSupport.normalizeAndValidateTimezone(request.getTimezone());
        String manualMeetingUrl = EventValidationSupport.normalizeAndValidateMeetingUrl(request.getMeetingUrl());

        String normalizedIdempotencyKey = StringUtils.hasText(idempotencyKey) ? idempotencyKey.trim() : null;
        String endpoint = "POST:/api/v1/classes/" + classId + "/events";
        String requestHash = normalizedIdempotencyKey != null
                ? buildCreateRequestHash(classId, request, timezone, manualMeetingUrl, autoCreateMeet)
                : null;

        // Step 1: Brief read-only DB transaction for role checks, input checks, idempotency, and OAuth token lookup
        CreatePrepResult prep = executeRead(() -> {
            classroomAccessService.requireTeacherInClass(classId, currentUserId);
            classroomAccessService.requireClassroomExists(classId);

            validateClassEventType(request.getType());
            EventValidationSupport.validateTimeWindow(request.getStartAt(), request.getEndAt());
            if (autoCreateMeet && manualMeetingUrl != null) {
                throw new AppException(
                        ErrorCode.VALIDATION_ERROR,
                        "Không thể vừa chọn tự động tạo Google Meet vừa nhập đường dẫn cuộc họp thủ công.",
                        List.of(new FieldErrorDetail("meetingUrl", "Vui lòng để trống đường dẫn khi bật tự động tạo Google Meet."))
                );
            }

            if (normalizedIdempotencyKey != null) {
                var cached = idempotencyService.findCachedResponse(
                        currentUserId,
                        normalizedIdempotencyKey,
                        endpoint,
                        requestHash,
                        ClassEventResponse.class
                );
                if (cached.isPresent()) {
                    return CreatePrepResult.cached(cached.get());
                }
            }

            if (!autoCreateMeet) {
                return CreatePrepResult.proceedManual();
            }

            ExternalAccount account = externalAccountRepository
                    .findByUserIdAndProvider(currentUserId, GoogleIntegrationServiceImpl.PROVIDER_GOOGLE)
                    .orElseThrow(() -> new AppException(ErrorCode.GOOGLE_MEET_NOT_CONNECTED));
            if (!GoogleScopeUtils.hasMeetWriteScope(account.getScopes())) {
                throw new AppException(ErrorCode.GOOGLE_MEET_PERMISSION_REQUIRED);
            }
            return CreatePrepResult.proceedWithGoogle(account.getRefreshTokenEncrypted());
        });

        if (prep.cachedResponse() != null) {
            return prep.cachedResponse();
        }

        // Step 2 & 3: Call Google OAuth & Google Calendar API strictly outside DB transactions
        String resolvedMeetingUrl = manualMeetingUrl;
        String googleExternalId = null;
        String googleAccessToken = null;

        if (autoCreateMeet) {
            String refreshToken = tokenEncryptionService.decrypt(prep.encryptedRefreshToken());
            googleAccessToken = googleCalendarClient.refreshAccessToken(refreshToken);
            GoogleCreatedEventResult created = googleCalendarClient.createMeetEvent(
                    googleAccessToken,
                    new GoogleMeetEventRequest(
                            trimmedTitle,
                            normalizedDesc,
                            request.getStartAt(),
                            request.getEndAt(),
                            timezone
                    )
            );
            if (created == null || !StringUtils.hasText(created.externalId()) || !StringUtils.hasText(created.meetingUrl())) {
                if (created != null && StringUtils.hasText(created.externalId())) {
                    bestEffortDeleteGoogleEvent(googleAccessToken, created.externalId(), null);
                }
                throw new AppException(
                        ErrorCode.GOOGLE_API_ERROR,
                        "Google Calendar không trả về liên kết Google Meet hợp lệ."
                );
            }
            String validatedMeetUrl = EventValidationSupport.normalizeAndValidateMeetingUrl(created.meetingUrl());
            if (!StringUtils.hasText(validatedMeetUrl)) {
                bestEffortDeleteGoogleEvent(googleAccessToken, created.externalId(), null);
                throw new AppException(
                        ErrorCode.GOOGLE_API_ERROR,
                        "Google Calendar trả về liên kết Google Meet không hợp lệ."
                );
            }
            googleExternalId = created.externalId().trim();
            resolvedMeetingUrl = validatedMeetUrl;
        }

        // Step 4: Persist event + outbox + idempotency atomically inside DB transaction
        final String finalMeetingUrl = resolvedMeetingUrl;
        final String finalExternalId = googleExternalId;
        try {
            ClassEventResponse savedResponse = executeWrite(() -> {
                classroomAccessService.requireTeacherInClass(classId, currentUserId);
                Classroom classroom = classroomAccessService.requireClassroomExists(classId);

                User owner = userRepository.getReferenceById(currentUserId);
                Event event = Event.builder()
                        .owner(owner)
                        .classroom(classroom)
                        .type(request.getType())
                        .title(trimmedTitle)
                        .description(normalizedDesc)
                        .startAt(request.getStartAt())
                        .endAt(request.getEndAt())
                        .timezone(timezone)
                        .status(EventStatus.UPCOMING)
                        .meetingUrl(finalMeetingUrl)
                        .source(EventSource.MANUAL)
                        .externalId(finalExternalId)
                        .build();

                Event saved = eventRepository.save(event);
                notifyClassStudents(classroom, saved, "CLASS_EVENT_CREATED", "");

                ClassEventResponse response = classEventMapper.toResponse(saved, Instant.now());
                if (normalizedIdempotencyKey != null) {
                    idempotencyService.saveResponse(
                            currentUserId,
                            normalizedIdempotencyKey,
                            endpoint,
                            requestHash,
                            HttpStatus.CREATED.value(),
                            response,
                            CREATE_EVENT_IDEMPOTENCY_TTL
                    );
                }

                log.info("Created class event id={} type={} classId={} googleMeetGenerated={} by teacher userId={}",
                        saved.getId(), saved.getType(), classId, finalExternalId != null, currentUserId);
                return response;
            });
            return savedResponse;
        } catch (RuntimeException dbEx) {
            if (autoCreateMeet && googleAccessToken != null && googleExternalId != null) {
                bestEffortDeleteGoogleEvent(googleAccessToken, googleExternalId, null);
            }
            throw dbEx;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ClassEventResponse> getClassEvents(Long classId, Instant from, Instant to, Pageable pageable) {
        Long currentUserId = SecurityUtils.currentUserId();
        classroomAccessService.requireActiveMember(classId, currentUserId);

        if (from != null && to != null && !to.isAfter(from)) {
            EventValidationSupport.validateTimeWindow(from, to);
        }

        Instant now = Instant.now();
        return eventRepository.findClassEventsByClassId(classId, from, to, pageable)
                .map(event -> classEventMapper.toResponse(event, now));
    }

    @Override
    public ClassEventResponse updateClassEvent(Long eventId, UpdateClassEventRequest request, Integer ifMatchVersion) {
        Long currentUserId = SecurityUtils.currentUserId();
        Integer expectedVersion = EventValidationSupport.resolveExpectedVersion(ifMatchVersion, request.getVersion());

        String trimmedTitle = request.getTitle().trim();
        String normalizedDesc = EventValidationSupport.trimToNull(request.getDescription());
        String timezone = EventValidationSupport.normalizeAndValidateTimezone(request.getTimezone());
        String normalizedManualUrl = EventValidationSupport.normalizeAndValidateMeetingUrl(request.getMeetingUrl());

        // Step 1: Read existing event, validate teacher role + version, and fetch Google token if linked
        UpdatePrepResult prep = executeRead(() -> {
            Event event = eventRepository.findWithDetailsById(eventId)
                    .orElseThrow(() -> new AppException(ErrorCode.EVENT_NOT_FOUND));
            if (event.getClassroom() == null) {
                throw new AppException(ErrorCode.FORBIDDEN, "Chỉ sự kiện thuộc lớp học mới được chỉnh sửa qua endpoint này.");
            }

            Classroom classroom = event.getClassroom();
            classroomAccessService.requireTeacherInClass(classroom.getId(), currentUserId);

            if (event.getStatus() == EventStatus.CANCELLED) {
                throw new AppException(ErrorCode.UNPROCESSABLE_ENTITY, "Không thể cập nhật sự kiện đã bị hủy.");
            }
            if (!Objects.equals(event.getVersion(), expectedVersion)) {
                throw new AppException(ErrorCode.VERSION_CONFLICT);
            }

            validateClassEventType(request.getType());
            EventValidationSupport.validateTimeWindow(request.getStartAt(), request.getEndAt());

            if (!StringUtils.hasText(event.getExternalId())) {
                return UpdatePrepResult.localOnly();
            }

            ExternalAccount ownerAccount = externalAccountRepository
                    .findByUserIdAndProvider(event.getOwner().getId(), GoogleIntegrationServiceImpl.PROVIDER_GOOGLE)
                    .orElseThrow(() -> new AppException(ErrorCode.GOOGLE_MEET_PERMISSION_REQUIRED));
            if (!GoogleScopeUtils.hasMeetWriteScope(ownerAccount.getScopes())) {
                throw new AppException(ErrorCode.GOOGLE_MEET_PERMISSION_REQUIRED);
            }
            return UpdatePrepResult.withGoogle(event.getExternalId(), ownerAccount.getRefreshTokenEncrypted());
        });

        // Step 2: Sync changes to Google Calendar strictly outside DB transactions
        if (StringUtils.hasText(prep.externalId())) {
            String refreshToken = tokenEncryptionService.decrypt(prep.encryptedRefreshToken());
            String accessToken = googleCalendarClient.refreshAccessToken(refreshToken);
            googleCalendarClient.updateCalendarEvent(
                    accessToken,
                    prep.externalId(),
                    new GoogleMeetEventRequest(
                            trimmedTitle,
                            normalizedDesc,
                            request.getStartAt(),
                            request.getEndAt(),
                            timezone
                    )
            );
        }

        // Step 3: Commit updated event and outbox notifications inside DB transaction
        return executeWrite(() -> {
            Event event = eventRepository.findWithDetailsById(eventId)
                    .orElseThrow(() -> new AppException(ErrorCode.EVENT_NOT_FOUND));
            if (event.getClassroom() == null) {
                throw new AppException(ErrorCode.FORBIDDEN, "Chỉ sự kiện thuộc lớp học mới được chỉnh sửa qua endpoint này.");
            }
            Classroom classroom = event.getClassroom();
            classroomAccessService.requireTeacherInClass(classroom.getId(), currentUserId);

            if (event.getStatus() == EventStatus.CANCELLED) {
                throw new AppException(ErrorCode.UNPROCESSABLE_ENTITY, "Không thể cập nhật sự kiện đã bị hủy.");
            }
            if (!Objects.equals(event.getVersion(), expectedVersion)) {
                throw new AppException(ErrorCode.VERSION_CONFLICT);
            }

            String finalMeetingUrl = normalizedManualUrl != null
                    ? normalizedManualUrl
                    : (StringUtils.hasText(event.getExternalId()) ? event.getMeetingUrl() : null);

            event.setType(request.getType());
            event.setTitle(trimmedTitle);
            event.setDescription(normalizedDesc);
            event.setStartAt(request.getStartAt());
            event.setEndAt(request.getEndAt());
            event.setTimezone(timezone);
            event.setMeetingUrl(finalMeetingUrl);

            Event updated = eventRepository.saveAndFlush(event);
            String reminderKey = "V" + updated.getVersion();
            notifyClassStudents(classroom, updated, "CLASS_EVENT_UPDATED", reminderKey);

            log.info("Updated class event id={} newVersion={} classId={} by teacher userId={}",
                    updated.getId(), updated.getVersion(), classroom.getId(), currentUserId);
            return classEventMapper.toResponse(updated, Instant.now());
        });
    }

    @Override
    public void cancelClassEvent(Long eventId) {
        Long currentUserId = SecurityUtils.currentUserId();

        // Step 1: Read event and Google link metadata in short read-only transaction
        CancelPrepResult prep = executeRead(() -> {
            Event event = eventRepository.findWithDetailsById(eventId)
                    .orElseThrow(() -> new AppException(ErrorCode.EVENT_NOT_FOUND));
            if (event.getClassroom() == null) {
                throw new AppException(ErrorCode.FORBIDDEN, "Chỉ sự kiện thuộc lớp học mới được hủy qua endpoint này.");
            }

            Classroom classroom = event.getClassroom();
            classroomAccessService.requireTeacherInClass(classroom.getId(), currentUserId);

            if (event.getStatus() == EventStatus.CANCELLED) {
                return CancelPrepResult.skipAlreadyCancelled();
            }

            if (!StringUtils.hasText(event.getExternalId())) {
                return CancelPrepResult.proceedLocalOnly();
            }

            String encryptedRefreshToken = externalAccountRepository
                    .findByUserIdAndProvider(event.getOwner().getId(), GoogleIntegrationServiceImpl.PROVIDER_GOOGLE)
                    .filter(account -> GoogleScopeUtils.hasMeetWriteScope(account.getScopes()))
                    .map(ExternalAccount::getRefreshTokenEncrypted)
                    .orElse(null);

            return CancelPrepResult.proceedWithBestEffortGoogleDelete(event.getExternalId(), encryptedRefreshToken);
        });

        if (prep.alreadyCancelled()) {
            return;
        }

        // Step 2: Best-effort DELETE on Google Calendar strictly outside DB transaction (ignores 404/410)
        if (StringUtils.hasText(prep.externalId()) && StringUtils.hasText(prep.encryptedRefreshToken())) {
            try {
                String refreshToken = tokenEncryptionService.decrypt(prep.encryptedRefreshToken());
                String accessToken = googleCalendarClient.refreshAccessToken(refreshToken);
                bestEffortDeleteGoogleEvent(accessToken, prep.externalId(), eventId);
            } catch (RuntimeException ex) {
                log.warn("Skipped best-effort Google Calendar delete for cancelled eventId={} externalId={}: {}",
                        eventId, prep.externalId(), ex.getMessage());
            }
        }

        // Step 3: Mark event CANCELLED and enqueue CLASS_EVENT_CANCELLED outbox notifications
        executeWrite(() -> {
            Event event = eventRepository.findWithDetailsById(eventId)
                    .orElseThrow(() -> new AppException(ErrorCode.EVENT_NOT_FOUND));
            if (event.getClassroom() == null) {
                throw new AppException(ErrorCode.FORBIDDEN, "Chỉ sự kiện thuộc lớp học mới được hủy qua endpoint này.");
            }
            Classroom classroom = event.getClassroom();
            classroomAccessService.requireTeacherInClass(classroom.getId(), currentUserId);

            if (event.getStatus() == EventStatus.CANCELLED) {
                return null;
            }

            event.setStatus(EventStatus.CANCELLED);
            Event cancelled = eventRepository.save(event);
            notifyClassStudents(classroom, cancelled, "CLASS_EVENT_CANCELLED", "");

            log.info("Cancelled class event id={} classId={} by teacher userId={}",
                    cancelled.getId(), classroom.getId(), currentUserId);
            return null;
        });
    }

    private void bestEffortDeleteGoogleEvent(String accessToken, String externalId, Long eventId) {
        try {
            googleCalendarClient.deleteCalendarEvent(accessToken, externalId);
        } catch (RuntimeException ex) {
            log.warn("Best-effort Google Calendar delete failed for eventId={} externalId={}: {}",
                    eventId, externalId, ex.getMessage());
        }
    }

    private <T> T executeRead(Supplier<T> supplier) {
        return transactionTemplate.execute(status -> {
            status.setRollbackOnly();
            return supplier.get();
        });
    }

    private <T> T executeWrite(Supplier<T> supplier) {
        return transactionTemplate.execute(status -> supplier.get());
    }

    private String buildCreateRequestHash(
            Long classId,
            CreateClassEventRequest request,
            String normalizedTimezone,
            String normalizedMeetingUrl,
            boolean autoCreateGoogleMeet) {
        Map<String, Object> hashPayload = new LinkedHashMap<>();
        hashPayload.put("classId", classId);
        hashPayload.put("type", request.getType() != null ? request.getType().name() : null);
        hashPayload.put("title", request.getTitle().trim());
        hashPayload.put("description", EventValidationSupport.trimToNull(request.getDescription()));
        hashPayload.put("startAt", request.getStartAt());
        hashPayload.put("endAt", request.getEndAt());
        hashPayload.put("timezone", normalizedTimezone);
        hashPayload.put("meetingUrl", normalizedMeetingUrl);
        hashPayload.put("autoCreateGoogleMeet", autoCreateGoogleMeet);
        return idempotencyService.hashPayload(hashPayload);
    }

    private void validateClassEventType(EventType type) {
        if (type == null || !ALLOWED_CLASS_EVENT_TYPES.contains(type)) {
            throw new AppException(
                    ErrorCode.VALIDATION_ERROR,
                    "Sự kiện lớp học chỉ hỗ trợ loại CLASS, TEST hoặc MEETING.",
                    List.of(new FieldErrorDetail("type", "Loại sự kiện hợp lệ: CLASS, TEST, MEETING."))
            );
        }
    }

    private void notifyClassStudents(Classroom classroom, Event event, String eventType, String reminderKey) {
        List<ClassMember> activeStudents = classMemberRepository.findActiveWithUserByClassIdAndRoles(
                classroom.getId(),
                List.of(ClassRole.STUDENT)
        );
        if (activeStudents.isEmpty()) {
            return;
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", event.getId());
        payload.put("classId", classroom.getId());
        payload.put("className", classroom.getName());
        payload.put("type", event.getType().name());
        payload.put("title", event.getTitle());
        payload.put("startAt", event.getStartAt().toString());
        payload.put("endAt", event.getEndAt().toString());
        payload.put("timezone", event.getTimezone());
        if (event.getMeetingUrl() != null) {
            payload.put("meetingUrl", event.getMeetingUrl());
        }

        for (ClassMember student : activeStudents) {
            notificationOutboxService.enqueueForAllChannels(
                    student.getUser(),
                    eventType,
                    "EVENT",
                    event.getId(),
                    reminderKey,
                    payload
            );
        }
    }

    private record CreatePrepResult(ClassEventResponse cachedResponse, String encryptedRefreshToken) {
        static CreatePrepResult cached(ClassEventResponse cachedResponse) {
            return new CreatePrepResult(cachedResponse, null);
        }

        static CreatePrepResult proceedManual() {
            return new CreatePrepResult(null, null);
        }

        static CreatePrepResult proceedWithGoogle(String encryptedRefreshToken) {
            return new CreatePrepResult(null, encryptedRefreshToken);
        }
    }

    private record UpdatePrepResult(String externalId, String encryptedRefreshToken) {
        static UpdatePrepResult localOnly() {
            return new UpdatePrepResult(null, null);
        }

        static UpdatePrepResult withGoogle(String externalId, String encryptedRefreshToken) {
            return new UpdatePrepResult(externalId, encryptedRefreshToken);
        }
    }

    private record CancelPrepResult(boolean alreadyCancelled, String externalId, String encryptedRefreshToken) {
        static CancelPrepResult skipAlreadyCancelled() {
            return new CancelPrepResult(true, null, null);
        }

        static CancelPrepResult proceedLocalOnly() {
            return new CancelPrepResult(false, null, null);
        }

        static CancelPrepResult proceedWithBestEffortGoogleDelete(String externalId, String encryptedRefreshToken) {
            return new CancelPrepResult(false, externalId, encryptedRefreshToken);
        }
    }
}
