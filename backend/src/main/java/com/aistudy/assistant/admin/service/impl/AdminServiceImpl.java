package com.aistudy.assistant.admin.service.impl;

import com.aistudy.assistant.admin.dto.AdminClassroomDetailResponse;
import com.aistudy.assistant.admin.dto.AdminClassroomDetailResponse.AdminClassroomOwnerDto;
import com.aistudy.assistant.admin.dto.AdminClassroomDetailResponse.AdminClassroomStatsDto;
import com.aistudy.assistant.admin.dto.AdminClassroomResponse;
import com.aistudy.assistant.admin.dto.AdminTransferClassOwnerRequest;
import com.aistudy.assistant.admin.dto.AdminUpdateClassroomRequest;
import com.aistudy.assistant.admin.dto.AuditLogResponse;
import com.aistudy.assistant.admin.dto.ReportResponse;
import com.aistudy.assistant.admin.dto.ResolveReportRequest;
import com.aistudy.assistant.admin.dto.SystemSettingResponse;
import com.aistudy.assistant.admin.dto.UpdateSystemSettingsRequest;
import com.aistudy.assistant.admin.entity.Report;
import com.aistudy.assistant.admin.entity.ReportStatus;
import com.aistudy.assistant.admin.repository.ReportRepository;
import com.aistudy.assistant.admin.service.AdminService;
import com.aistudy.assistant.admin.service.AuditLogService;
import com.aistudy.assistant.admin.service.SystemSettingService;
import com.aistudy.assistant.assignment.repository.AssignmentRepository;
import com.aistudy.assistant.assignment.repository.ClassTestRepository;
import com.aistudy.assistant.classroom.dto.AddCoTeacherRequest;
import com.aistudy.assistant.classroom.dto.ClassMemberResponse;
import com.aistudy.assistant.classroom.dto.CreateClassroomRequest;
import com.aistudy.assistant.classroom.dto.UpdateClassroomStatusRequest;
import com.aistudy.assistant.classroom.entity.ClassMember;
import com.aistudy.assistant.classroom.entity.ClassMemberStatus;
import com.aistudy.assistant.classroom.entity.ClassRole;
import com.aistudy.assistant.classroom.entity.Classroom;
import com.aistudy.assistant.classroom.entity.ClassroomStatus;
import com.aistudy.assistant.classroom.event.ClassMemberActivatedEvent;
import com.aistudy.assistant.classroom.event.ClassMemberDeactivatedEvent;
import com.aistudy.assistant.classroom.event.ClassroomCreatedEvent;
import com.aistudy.assistant.classroom.mapper.ClassroomMapper;
import com.aistudy.assistant.classroom.repository.ClassMemberRepository;
import com.aistudy.assistant.classroom.repository.ClassroomRepository;
import com.aistudy.assistant.classroom.support.ClassroomCodeGenerator;
import com.aistudy.assistant.common.dto.FieldErrorDetail;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.entity.UserStatus;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.SecurityUtils;
import com.aistudy.assistant.notification.service.NotificationOutboxService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminServiceImpl implements AdminService {

    private static final String REPORT_TARGET_CLASSROOM = "CLASSROOM";

    private final ClassroomRepository classroomRepository;
    private final ClassMemberRepository classMemberRepository;
    private final AssignmentRepository assignmentRepository;
    private final ClassTestRepository classTestRepository;
    private final ReportRepository reportRepository;
    private final UserRepository userRepository;
    private final SystemSettingService systemSettingService;
    private final AuditLogService auditLogService;
    private final ClassroomMapper classroomMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final NotificationOutboxService notificationOutboxService;

    @Override
    @Transactional(readOnly = true)
    public Page<AdminClassroomResponse> listClasses(
            ClassroomStatus status,
            String keyword,
            String subject,
            Long ownerId,
            Pageable pageable) {
        String normalizedKeyword = trimToNull(keyword);
        String normalizedSubject = trimToNull(subject);
        return classroomRepository.findProjectedAllForAdmin(
                status, normalizedKeyword, normalizedSubject, ownerId, pageable
        );
    }

    @Override
    @Transactional(readOnly = true)
    public AdminClassroomDetailResponse getClassroomDetail(Long classId) {
        Classroom classroom = classroomRepository.findWithOwnerById(classId)
                .orElseThrow(() -> new AppException(ErrorCode.CLASS_NOT_FOUND));

        User owner = classroom.getOwner();
        AdminClassroomOwnerDto ownerDto = owner != null
                ? new AdminClassroomOwnerDto(
                        owner.getId(),
                        owner.getFullName(),
                        owner.getEmail(),
                        owner.getUserCode(),
                        owner.getAvatarUrl()
                )
                : null;

        List<ClassMemberResponse> coTeachers = classMemberRepository
                .findActiveWithUserByClassIdAndRoles(classId, List.of(ClassRole.CO_TEACHER))
                .stream()
                .map(classroomMapper::toClassMemberResponse)
                .toList();

        long totalActiveMembers = classMemberRepository.countByClassroomIdAndStatus(
                classId, ClassMemberStatus.ACTIVE
        );
        long studentCount = classMemberRepository.countByClassroomIdAndStatusAndClassRole(
                classId, ClassMemberStatus.ACTIVE, ClassRole.STUDENT
        );
        long assignmentCount = assignmentRepository.countByClassroomIdAndIsClassTestFalse(classId);
        long testCount = classTestRepository.countByClassroomId(classId);
        long openReportCount = reportRepository.countByTargetTypeAndTargetIdAndStatus(
                REPORT_TARGET_CLASSROOM, classId, ReportStatus.OPEN
        );
        long totalReportCount = reportRepository.countByTargetTypeAndTargetId(
                REPORT_TARGET_CLASSROOM, classId
        );

        List<ReportResponse> relatedReports = reportRepository.findProjectedByTarget(
                REPORT_TARGET_CLASSROOM, classId, PageRequest.of(0, 10)
        );

        return new AdminClassroomDetailResponse(
                classroom.getId(),
                classroom.getCode(),
                classroom.getName(),
                classroom.getDescription(),
                classroom.getSubject(),
                classroom.getAvatarUrl(),
                classroom.getStartAt(),
                classroom.getEndAt(),
                classroom.getStatus(),
                ownerDto,
                coTeachers,
                new AdminClassroomStatsDto(
                        totalActiveMembers,
                        studentCount,
                        coTeachers.size(),
                        assignmentCount,
                        testCount,
                        openReportCount,
                        totalReportCount
                ),
                relatedReports,
                classroom.getVersion(),
                classroom.getCreatedAt(),
                classroom.getUpdatedAt()
        );
    }

    @Override
    @Transactional
    public AdminClassroomResponse createClassroom(CreateClassroomRequest request) {
        Long adminUserId = SecurityUtils.currentUserId();
        validateDateRange(request.getStartAt(), request.getEndAt());

        User adminUser = userRepository.findById(adminUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        User owner = (request.getOwnerId() == null || Objects.equals(request.getOwnerId(), adminUserId))
                ? adminUser
                : resolveEligibleOwner(request.getOwnerId());

        String uniqueCode = ClassroomCodeGenerator.generateUnique(classroomRepository::existsByCode);
        Instant now = Instant.now();

        Classroom classroom = Classroom.builder()
                .code(uniqueCode)
                .name(request.getName().trim())
                .description(trimToNull(request.getDescription()))
                .subject(trimToNull(request.getSubject()))
                .avatarUrl(trimToNull(request.getAvatarUrl()))
                .startAt(request.getStartAt())
                .endAt(request.getEndAt())
                .status(ClassroomStatus.OPEN)
                .owner(owner)
                .build();

        Classroom saved = classroomRepository.save(classroom);

        classMemberRepository.save(ClassMember.builder()
                .classroom(saved)
                .user(owner)
                .classRole(ClassRole.OWNER_TEACHER)
                .status(ClassMemberStatus.ACTIVE)
                .joinedAt(now)
                .build());

        eventPublisher.publishEvent(new ClassroomCreatedEvent(saved.getId(), owner.getId()));

        if (!Objects.equals(owner.getId(), adminUserId)) {
            notificationOutboxService.enqueueForAllChannels(
                    owner,
                    "CLASS_OWNER_ASSIGNED",
                    "CLASSROOM",
                    saved.getId(),
                    "owner-" + owner.getId() + "-v0",
                    Map.of("classId", saved.getId(), "className", saved.getName())
            );
        }

        Map<String, Object> auditMetadata = new LinkedHashMap<>();
        auditMetadata.put("classCode", saved.getCode());
        auditMetadata.put("className", saved.getName());
        auditMetadata.put("ownerId", owner.getId());
        auditMetadata.put("ownerEmail", owner.getEmail());
        auditLogService.record(
                adminUserId,
                "ADMIN_CLASSROOM_CREATED",
                "CLASSROOM",
                saved.getId(),
                auditMetadata
        );
        log.info("Admin userId={} created classroom id={} code={} ownerId={}",
                adminUserId, saved.getId(), saved.getCode(), owner.getId());

        return toAdminClassroomResponse(saved, 1L);
    }

    @Override
    @Transactional
    public AdminClassroomResponse updateClassroom(
            Long classId,
            AdminUpdateClassroomRequest request,
            Integer ifMatchVersion) {
        Long adminUserId = SecurityUtils.currentUserId();
        validateDateRange(request.getStartAt(), request.getEndAt());

        Classroom classroom = classroomRepository.findWithOwnerById(classId)
                .orElseThrow(() -> new AppException(ErrorCode.CLASS_NOT_FOUND));
        verifyExpectedVersion(classroom, ifMatchVersion, request.getVersion());

        classroom.setName(request.getName().trim());
        classroom.setDescription(trimToNull(request.getDescription()));
        classroom.setSubject(trimToNull(request.getSubject()));
        classroom.setAvatarUrl(trimToNull(request.getAvatarUrl()));
        classroom.setStartAt(request.getStartAt());
        classroom.setEndAt(request.getEndAt());

        User previousOwner = classroom.getOwner();
        if (request.getOwnerId() != null
                && (previousOwner == null || !Objects.equals(previousOwner.getId(), request.getOwnerId()))) {
            User newOwner = resolveEligibleOwner(request.getOwnerId());
            applyOwnerTransfer(classroom, previousOwner, newOwner, adminUserId);
        }

        Classroom updated = classroomRepository.saveAndFlush(classroom);
        long activeMemberCount = classMemberRepository.countByClassroomIdAndStatus(
                classId, ClassMemberStatus.ACTIVE
        );

        Map<String, Object> auditMetadata = new LinkedHashMap<>();
        auditMetadata.put("classCode", updated.getCode());
        auditMetadata.put("className", updated.getName());
        if (updated.getOwner() != null) {
            auditMetadata.put("ownerId", updated.getOwner().getId());
            auditMetadata.put("ownerEmail", updated.getOwner().getEmail());
        }
        auditLogService.record(
                adminUserId,
                "ADMIN_CLASSROOM_UPDATED",
                "CLASSROOM",
                classId,
                auditMetadata
        );
        log.info("Admin userId={} updated classroom id={} code={}", adminUserId, classId, updated.getCode());

        return toAdminClassroomResponse(updated, activeMemberCount);
    }

    @Override
    @Transactional
    public AdminClassroomDetailResponse transferClassroomOwner(
            Long classId,
            AdminTransferClassOwnerRequest request,
            Integer ifMatchVersion) {
        Long adminUserId = SecurityUtils.currentUserId();
        Classroom classroom = classroomRepository.findWithOwnerById(classId)
                .orElseThrow(() -> new AppException(ErrorCode.CLASS_NOT_FOUND));
        verifyExpectedVersion(classroom, ifMatchVersion, request.getVersion());

        User newOwner = resolveEligibleOwner(request.getOwnerId());
        User previousOwner = classroom.getOwner();
        if (previousOwner != null && Objects.equals(previousOwner.getId(), newOwner.getId())) {
            return getClassroomDetail(classId);
        }

        applyOwnerTransfer(classroom, previousOwner, newOwner, adminUserId);
        Classroom updated = classroomRepository.saveAndFlush(classroom);

        Map<String, Object> auditMetadata = new LinkedHashMap<>();
        auditMetadata.put("classCode", updated.getCode());
        auditMetadata.put("className", updated.getName());
        if (previousOwner != null) {
            auditMetadata.put("oldOwnerId", previousOwner.getId());
            auditMetadata.put("oldOwnerEmail", previousOwner.getEmail());
        }
        auditMetadata.put("newOwnerId", newOwner.getId());
        auditMetadata.put("newOwnerEmail", newOwner.getEmail());
        auditLogService.record(
                adminUserId,
                "ADMIN_CLASSROOM_OWNER_UPDATED",
                "CLASSROOM",
                classId,
                auditMetadata
        );
        log.info("Admin userId={} transferred owner of classroom id={} to userId={}",
                adminUserId, classId, newOwner.getId());

        return getClassroomDetail(classId);
    }

    @Override
    @Transactional
    public AdminClassroomResponse updateClassroomStatus(
            Long classId,
            UpdateClassroomStatusRequest request,
            Integer ifMatchVersion) {
        Long adminUserId = SecurityUtils.currentUserId();
        Classroom classroom = classroomRepository.findWithOwnerById(classId)
                .orElseThrow(() -> new AppException(ErrorCode.CLASS_NOT_FOUND));

        verifyExpectedVersion(classroom, ifMatchVersion, request.getVersion());

        ClassroomStatus previousStatus = classroom.getStatus();
        classroom.setStatus(request.getStatus());
        Classroom updated = classroomRepository.saveAndFlush(classroom);

        long activeMemberCount = classMemberRepository.countByClassroomIdAndStatus(
                classId, ClassMemberStatus.ACTIVE
        );

        auditLogService.record(
                adminUserId,
                "ADMIN_CLASSROOM_STATUS_UPDATED",
                "CLASSROOM",
                classId,
                Map.of(
                        "classCode", updated.getCode(),
                        "oldStatus", previousStatus.name(),
                        "newStatus", updated.getStatus().name()
                )
        );
        if (previousStatus != updated.getStatus()
                && updated.getOwner() != null
                && !Objects.equals(updated.getOwner().getId(), adminUserId)) {
            notificationOutboxService.enqueueForAllChannels(
                    updated.getOwner(),
                    "ADMIN_CLASSROOM_STATUS_UPDATED",
                    "CLASSROOM",
                    classId,
                    "status-" + updated.getStatus().name() + "-v" + updated.getVersion(),
                    Map.of(
                            "classId", classId,
                            "className", updated.getName(),
                            "newStatus", updated.getStatus().name(),
                            "statusLabel", formatClassroomStatusLabel(updated.getStatus())
                    )
            );
        }
        log.info("Admin userId={} updated classroom id={} status from {} to {}",
                adminUserId, classId, previousStatus, updated.getStatus());

        return toAdminClassroomResponse(updated, activeMemberCount);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ClassMemberResponse> getClassroomMembers(Long classId, ClassRole role, Pageable pageable) {
        if (!classroomRepository.existsById(classId)) {
            throw new AppException(ErrorCode.CLASS_NOT_FOUND);
        }
        return classMemberRepository.findProjectedActiveMembers(
                classId,
                role,
                ClassMemberRepository.toPageOnly(pageable)
        );
    }

    @Override
    @Transactional
    public ClassMemberResponse addClassroomCoTeacher(Long classId, AddCoTeacherRequest request) {
        Long adminUserId = SecurityUtils.currentUserId();
        Classroom classroom = classroomRepository.findWithOwnerById(classId)
                .orElseThrow(() -> new AppException(ErrorCode.CLASS_NOT_FOUND));

        User targetUser = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        if (targetUser.getStatus() != UserStatus.ACTIVE) {
            throw new AppException(ErrorCode.UNPROCESSABLE_ENTITY, "Tài khoản giảng viên đang bị khóa hoặc ngừng hoạt động.");
        }
        if (targetUser.getRole() != UserRole.TEACHER && targetUser.getRole() != UserRole.ADMIN) {
            throw new AppException(
                    ErrorCode.UNPROCESSABLE_ENTITY,
                    "Chỉ tài khoản có vai trò Giảng viên hoặc Quản trị viên mới có thể được thêm làm đồng giảng dạy."
            );
        }

        Instant now = Instant.now();
        ClassMember member = classMemberRepository
                .findByClassroomIdAndUserId(classId, targetUser.getId())
                .orElse(null);

        if (member != null) {
            if (member.getStatus() == ClassMemberStatus.ACTIVE
                    && (member.getClassRole() == ClassRole.OWNER_TEACHER
                    || member.getClassRole() == ClassRole.CO_TEACHER)) {
                throw new AppException(ErrorCode.ALREADY_CLASS_MEMBER, "Người dùng này đã là giảng viên của lớp.");
            }
            member.setClassRole(ClassRole.CO_TEACHER);
            member.setStatus(ClassMemberStatus.ACTIVE);
            member.setJoinedAt(now);
        } else {
            member = ClassMember.builder()
                    .classroom(classroom)
                    .user(targetUser)
                    .classRole(ClassRole.CO_TEACHER)
                    .status(ClassMemberStatus.ACTIVE)
                    .joinedAt(now)
                    .build();
        }

        ClassMember saved = classMemberRepository.save(member);
        eventPublisher.publishEvent(new ClassMemberActivatedEvent(classId, targetUser.getId()));

        if (!Objects.equals(targetUser.getId(), adminUserId)) {
            notificationOutboxService.enqueueForAllChannels(
                    targetUser,
                    "CLASS_CO_TEACHER_ADDED",
                    "CLASSROOM",
                    classId,
                    "admin-co-teacher-" + targetUser.getId() + "-" + saved.getJoinedAt().toEpochMilli(),
                    Map.of(
                            "classId", classId,
                            "className", classroom.getName(),
                            "classRole", ClassRole.CO_TEACHER.name()
                    )
            );
        }

        Map<String, Object> auditMetadata = new LinkedHashMap<>();
        auditMetadata.put("classCode", classroom.getCode());
        auditMetadata.put("className", classroom.getName());
        auditMetadata.put("targetUserId", targetUser.getId());
        auditMetadata.put("targetEmail", targetUser.getEmail());
        auditLogService.record(
                adminUserId,
                "ADMIN_CLASSROOM_CO_TEACHER_ADDED",
                "CLASSROOM",
                classId,
                auditMetadata
        );
        log.info("Admin userId={} added co-teacher userId={} to classroom id={}",
                adminUserId, targetUser.getId(), classId);

        return classroomMapper.toClassMemberResponse(saved);
    }

    @Override
    @Transactional
    public void removeClassroomMember(Long classId, Long userId) {
        Long adminUserId = SecurityUtils.currentUserId();
        Classroom classroom = classroomRepository.findWithOwnerById(classId)
                .orElseThrow(() -> new AppException(ErrorCode.CLASS_NOT_FOUND));

        ClassMember member = classMemberRepository
                .findWithClassroomAndUserByClassroomIdAndUserId(classId, userId)
                .orElseThrow(() -> new AppException(ErrorCode.NOT_CLASS_MEMBER));

        if (member.getStatus() != ClassMemberStatus.ACTIVE) {
            throw new AppException(ErrorCode.NOT_CLASS_MEMBER, "Thành viên không còn hoạt động trong lớp học.");
        }
        if (member.getClassRole() == ClassRole.OWNER_TEACHER) {
            throw new AppException(
                    ErrorCode.UNPROCESSABLE_ENTITY,
                    "Không thể gỡ giảng viên chủ nhiệm khỏi lớp. Vui lòng chuyển quyền chủ nhiệm trước."
            );
        }

        ClassRole previousRole = member.getClassRole();
        User removedUser = member.getUser();
        member.setStatus(ClassMemberStatus.REMOVED);
        classMemberRepository.save(member);

        eventPublisher.publishEvent(new ClassMemberDeactivatedEvent(classId, userId));

        if (!Objects.equals(userId, adminUserId)) {
            notificationOutboxService.enqueueForAllChannels(
                    removedUser,
                    "CLASS_MEMBER_REMOVED",
                    "CLASSROOM",
                    classId,
                    "admin-removed-" + userId + "-" + Instant.now().toEpochMilli(),
                    Map.of("classId", classId, "className", classroom.getName())
            );
        }

        Map<String, Object> auditMetadata = new LinkedHashMap<>();
        auditMetadata.put("classCode", classroom.getCode());
        auditMetadata.put("className", classroom.getName());
        auditMetadata.put("removedUserId", removedUser.getId());
        auditMetadata.put("removedUserEmail", removedUser.getEmail());
        auditMetadata.put("removedClassRole", previousRole.name());
        auditLogService.record(
                adminUserId,
                "ADMIN_CLASSROOM_MEMBER_REMOVED",
                "CLASSROOM",
                classId,
                auditMetadata
        );
        log.info("Admin userId={} removed member userId={} (role={}) from classroom id={}",
                adminUserId, userId, previousRole, classId);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ReportResponse> listReports(ReportStatus status, String type, Pageable pageable) {
        String normalizedType = StringUtils.hasText(type) ? type.trim() : null;
        return reportRepository.findProjectedReports(status, normalizedType, pageable);
    }

    @Override
    @Transactional
    public ReportResponse resolveReport(Long reportId, ResolveReportRequest request) {
        Long adminUserId = SecurityUtils.currentUserId();
        Report report = reportRepository.findWithDetailsById(reportId)
                .orElseThrow(() -> new AppException(ErrorCode.REPORT_NOT_FOUND));

        User adminUser = userRepository.findById(adminUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        ReportStatus targetStatus = request != null && request.getStatus() != null
                ? request.getStatus()
                : ReportStatus.RESOLVED;
        String resolutionNote = request != null && StringUtils.hasText(request.getResolutionNote())
                ? request.getResolutionNote().trim()
                : null;

        report.setStatus(targetStatus);
        report.setResolutionNote(resolutionNote);
        report.setHandledBy(adminUser);
        report.setHandledAt(Instant.now());

        Report saved = reportRepository.save(report);

        auditLogService.record(
                adminUserId,
                "REPORT_RESOLVED",
                "REPORT",
                saved.getId(),
                Map.of(
                        "reportType", saved.getType(),
                        "targetType", saved.getTargetType(),
                        "targetId", saved.getTargetId(),
                        "status", saved.getStatus().name()
                )
        );
        log.info("Admin userId={} resolved report id={} with status={}", adminUserId, saved.getId(), saved.getStatus());

        User reporter = saved.getReporter();
        return new ReportResponse(
                saved.getId(),
                reporter != null ? reporter.getId() : null,
                reporter != null ? reporter.getFullName() : null,
                reporter != null ? reporter.getEmail() : null,
                saved.getType(),
                saved.getTargetType(),
                saved.getTargetId(),
                saved.getDetail(),
                saved.getStatus(),
                saved.getResolutionNote(),
                adminUser.getId(),
                adminUser.getFullName(),
                saved.getHandledAt(),
                saved.getCreatedAt(),
                saved.getUpdatedAt()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<SystemSettingResponse> getSettings() {
        return systemSettingService.getAllSettings();
    }

    @Override
    @Transactional
    public List<SystemSettingResponse> updateSettings(UpdateSystemSettingsRequest request) {
        return systemSettingService.updateSettings(request);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditLogResponse> listAuditLogs(Long userId, String action, Pageable pageable) {
        return auditLogService.listAuditLogs(userId, action, pageable);
    }

    private void applyOwnerTransfer(Classroom classroom, User previousOwner, User newOwner, Long adminUserId) {
        Instant now = Instant.now();
        if (previousOwner != null && !Objects.equals(previousOwner.getId(), newOwner.getId())) {
            classMemberRepository.findByClassroomIdAndUserId(classroom.getId(), previousOwner.getId())
                    .ifPresent(oldMember -> {
                        if (oldMember.getStatus() == ClassMemberStatus.ACTIVE
                                && oldMember.getClassRole() == ClassRole.OWNER_TEACHER) {
                            oldMember.setClassRole(ClassRole.CO_TEACHER);
                            classMemberRepository.save(oldMember);
                        }
                    });
        }

        ClassMember newOwnerMember = classMemberRepository
                .findByClassroomIdAndUserId(classroom.getId(), newOwner.getId())
                .orElse(null);
        if (newOwnerMember != null) {
            newOwnerMember.setClassRole(ClassRole.OWNER_TEACHER);
            newOwnerMember.setStatus(ClassMemberStatus.ACTIVE);
            if (newOwnerMember.getJoinedAt() == null) {
                newOwnerMember.setJoinedAt(now);
            }
        } else {
            newOwnerMember = ClassMember.builder()
                    .classroom(classroom)
                    .user(newOwner)
                    .classRole(ClassRole.OWNER_TEACHER)
                    .status(ClassMemberStatus.ACTIVE)
                    .joinedAt(now)
                    .build();
        }
        classMemberRepository.save(newOwnerMember);
        classroom.setOwner(newOwner);

        eventPublisher.publishEvent(new ClassMemberActivatedEvent(classroom.getId(), newOwner.getId()));

        if (!Objects.equals(newOwner.getId(), adminUserId)) {
            notificationOutboxService.enqueueForAllChannels(
                    newOwner,
                    "CLASS_OWNER_ASSIGNED",
                    "CLASSROOM",
                    classroom.getId(),
                    "owner-" + newOwner.getId() + "-v" + classroom.getVersion(),
                    Map.of("classId", classroom.getId(), "className", classroom.getName())
            );
        }
    }

    private User resolveEligibleOwner(Long ownerId) {
        User owner = userRepository.findById(ownerId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        if (owner.getStatus() != UserStatus.ACTIVE) {
            throw new AppException(
                    ErrorCode.UNPROCESSABLE_ENTITY,
                    "Tài khoản giảng viên được chỉ định hiện không hoạt động."
            );
        }
        if (owner.getRole() != UserRole.TEACHER && owner.getRole() != UserRole.ADMIN) {
            throw new AppException(
                    ErrorCode.UNPROCESSABLE_ENTITY,
                    "Chủ nhiệm lớp phải có vai trò Giảng viên hoặc Quản trị viên."
            );
        }
        return owner;
    }

    private void verifyExpectedVersion(Classroom classroom, Integer ifMatchVersion, Integer bodyVersion) {
        Integer expectedVersion = ifMatchVersion != null ? ifMatchVersion : bodyVersion;
        if (expectedVersion != null && !Objects.equals(classroom.getVersion(), expectedVersion)) {
            throw new AppException(ErrorCode.VERSION_CONFLICT);
        }
    }

    private void validateDateRange(Instant startAt, Instant endAt) {
        if (startAt != null && endAt != null && endAt.isBefore(startAt)) {
            throw new AppException(
                    ErrorCode.VALIDATION_ERROR,
                    "Thời gian kết thúc lớp học phải sau thời gian bắt đầu.",
                    List.of(new FieldErrorDetail("endAt", "Thời gian kết thúc không được trước thời gian bắt đầu."))
            );
        }
    }

    private AdminClassroomResponse toAdminClassroomResponse(Classroom classroom, long activeMemberCount) {
        User owner = classroom.getOwner();
        return new AdminClassroomResponse(
                classroom.getId(),
                classroom.getCode(),
                classroom.getName(),
                classroom.getDescription(),
                classroom.getSubject(),
                classroom.getStatus(),
                owner != null ? owner.getId() : null,
                owner != null ? owner.getFullName() : null,
                owner != null ? owner.getEmail() : null,
                activeMemberCount,
                classroom.getVersion(),
                classroom.getCreatedAt(),
                classroom.getUpdatedAt()
        );
    }

    private String formatClassroomStatusLabel(ClassroomStatus status) {
        return switch (status) {
            case OPEN -> "Đang mở";
            case CLOSED -> "Đã đóng";
            case ARCHIVED -> "Lưu trữ";
        };
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
