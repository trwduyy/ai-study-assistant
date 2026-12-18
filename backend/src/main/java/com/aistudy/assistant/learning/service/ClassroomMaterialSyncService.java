package com.aistudy.assistant.learning.service;

import com.aistudy.assistant.classroom.entity.ClassMaterial;
import com.aistudy.assistant.classroom.entity.Classroom;
import com.aistudy.assistant.classroom.repository.ClassMaterialRepository;
import com.aistudy.assistant.classroom.repository.ClassMemberRepository;
import com.aistudy.assistant.classroom.repository.ClassMemberRepository.ActiveClassRoleProjection;
import com.aistudy.assistant.classroom.repository.ClassroomRepository;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.SecurityUtils;
import com.aistudy.assistant.learning.dto.ClassroomSyncPreviewResponse;
import com.aistudy.assistant.learning.dto.ClassroomSyncPreviewResponse.ClassroomMaterialSyncItem;
import com.aistudy.assistant.learning.dto.ClassroomSyncPreviewResponse.ClassroomSyncGroup;
import com.aistudy.assistant.learning.dto.SyncClassMaterialsRequest;
import com.aistudy.assistant.learning.dto.SyncClassMaterialsResponse;
import com.aistudy.assistant.learning.entity.Course;
import com.aistudy.assistant.learning.entity.Material;
import com.aistudy.assistant.learning.entity.MaterialStatus;
import com.aistudy.assistant.learning.repository.CourseRepository;
import com.aistudy.assistant.learning.repository.MaterialRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * One-way sync from shared classroom materials ({@code class_materials}) into the user's personal
 * AI materials library ({@code materials}), reusing physical files via {@code storedPath}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClassroomMaterialSyncService {

    private final ClassMemberRepository classMemberRepository;
    private final ClassroomRepository classroomRepository;
    private final ClassMaterialRepository classMaterialRepository;
    private final CourseRepository courseRepository;
    private final MaterialRepository materialRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public ClassroomSyncPreviewResponse previewSync() {
        Long currentUserId = SecurityUtils.currentUserId();
        List<ActiveClassRoleProjection> roles = classMemberRepository.findActiveClassRolesByUserId(currentUserId);
        if (roles.isEmpty()) {
            return new ClassroomSyncPreviewResponse(0, 0, 0, List.of());
        }

        Map<Long, String> roleByClassId = new LinkedHashMap<>();
        for (ActiveClassRoleProjection r : roles) {
            roleByClassId.putIfAbsent(r.getClassId(), r.getClassRole() != null ? r.getClassRole().name() : "STUDENT");
        }
        List<Long> classIds = new ArrayList<>(roleByClassId.keySet());
        List<Classroom> classrooms = classroomRepository.findAllById(classIds);
        Map<Long, Classroom> classroomMap = classrooms.stream()
                .collect(Collectors.toMap(Classroom::getId, c -> c));

        List<ClassMaterial> allClassMaterials = classMaterialRepository.findByClassroomIdInOrderByCreatedAtDesc(classIds);
        Set<String> storedPaths = allClassMaterials.stream()
                .map(ClassMaterial::getStoredPath)
                .collect(Collectors.toSet());

        Map<String, Long> syncedMaterialIdByPath = new HashMap<>();
        if (!storedPaths.isEmpty()) {
            List<Material> existing = materialRepository.findByOwnerIdAndStoredPathInAndDeletedAtIsNull(
                    currentUserId, storedPaths
            );
            for (Material m : existing) {
                syncedMaterialIdByPath.putIfAbsent(m.getStoredPath(), m.getId());
            }
        }

        Map<Long, List<ClassMaterial>> materialsByClassId = allClassMaterials.stream()
                .collect(Collectors.groupingBy(cm -> cm.getClassroom().getId(), LinkedHashMap::new, Collectors.toList()));

        List<ClassroomSyncGroup> groups = new ArrayList<>();
        int totalMaterials = 0;
        int totalUnsynced = 0;

        for (Long classId : classIds) {
            Classroom classroom = classroomMap.get(classId);
            if (classroom == null) {
                continue;
            }
            List<ClassMaterial> items = materialsByClassId.getOrDefault(classId, List.of());
            List<ClassroomMaterialSyncItem> itemDtos = new ArrayList<>();
            int classUnsynced = 0;
            for (ClassMaterial cm : items) {
                Long syncedId = syncedMaterialIdByPath.get(cm.getStoredPath());
                boolean alreadySynced = syncedId != null;
                if (!alreadySynced) {
                    classUnsynced++;
                }
                itemDtos.add(new ClassroomMaterialSyncItem(
                        cm.getId(),
                        classId,
                        cm.getFileName(),
                        cm.getMimeType(),
                        cm.getSizeBytes(),
                        cm.getUploader() != null ? cm.getUploader().getFullName() : null,
                        cm.getCreatedAt(),
                        alreadySynced,
                        syncedId
                ));
            }
            totalMaterials += itemDtos.size();
            totalUnsynced += classUnsynced;
            groups.add(new ClassroomSyncGroup(
                    classId,
                    classroom.getName(),
                    roleByClassId.getOrDefault(classId, "STUDENT"),
                    itemDtos.size(),
                    classUnsynced,
                    itemDtos
            ));
        }

        return new ClassroomSyncPreviewResponse(groups.size(), totalMaterials, totalUnsynced, groups);
    }

    @Transactional
    public SyncClassMaterialsResponse syncMaterials(SyncClassMaterialsRequest request) {
        Long currentUserId = SecurityUtils.currentUserId();
        User owner = userRepository.getReferenceById(currentUserId);

        List<ActiveClassRoleProjection> roles = classMemberRepository.findActiveClassRolesByUserId(currentUserId);
        Set<Long> allowedClassIds = roles.stream()
                .map(ActiveClassRoleProjection::getClassId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (allowedClassIds.isEmpty()) {
            return new SyncClassMaterialsResponse(0, 0, 0, 0, List.of());
        }

        Course explicitTargetCourse = null;
        if (request != null && request.targetCourseId() != null) {
            explicitTargetCourse = courseRepository.findByIdAndOwnerIdAndDeletedAtIsNull(
                    request.targetCourseId(), currentUserId
            ).orElseThrow(() -> new AppException(ErrorCode.COURSE_NOT_FOUND));
        }

        List<ClassMaterial> candidates = resolveCandidates(request, allowedClassIds);
        if (candidates.isEmpty()) {
            return new SyncClassMaterialsResponse(0, 0, 0, 0, List.of());
        }

        Set<String> candidatePaths = candidates.stream()
                .map(ClassMaterial::getStoredPath)
                .collect(Collectors.toSet());
        Set<String> existingOwnerPaths = materialRepository
                .findByOwnerIdAndStoredPathInAndDeletedAtIsNull(currentUserId, candidatePaths)
                .stream()
                .map(Material::getStoredPath)
                .collect(Collectors.toSet());

        Map<Long, Course> courseByClassId = new HashMap<>();
        Set<Long> touchedClassIds = new LinkedHashSet<>();
        List<Long> createdMaterialIds = new ArrayList<>();
        int syncedCount = 0;
        int skippedCount = 0;

        for (ClassMaterial cm : candidates) {
            Long classId = cm.getClassroom().getId();
            touchedClassIds.add(classId);

            if (existingOwnerPaths.contains(cm.getStoredPath())) {
                skippedCount++;
                continue;
            }

            Course targetCourse = explicitTargetCourse != null
                    ? explicitTargetCourse
                    : courseByClassId.computeIfAbsent(classId, id -> findOrCreateCourseForClassroom(owner, cm.getClassroom()));

            Material saved = materialRepository.save(Material.builder()
                    .course(targetCourse)
                    .owner(owner)
                    .fileName(cm.getFileName())
                    .storedPath(cm.getStoredPath())
                    .mimeType(cm.getMimeType())
                    .sizeBytes(cm.getSizeBytes())
                    .category("LECTURE")
                    .status(MaterialStatus.UPLOADED)
                    .build());

            existingOwnerPaths.add(cm.getStoredPath());
            createdMaterialIds.add(saved.getId());
            syncedCount++;
            eventPublisher.publishEvent(new MaterialExtractionEvent(saved.getId()));
        }

        log.info("Synced classroom materials for userId={}: classrooms={} synced={} skipped={}",
                currentUserId, touchedClassIds.size(), syncedCount, skippedCount);
        return new SyncClassMaterialsResponse(
                touchedClassIds.size(),
                syncedCount,
                skippedCount,
                syncedCount,
                createdMaterialIds
        );
    }

    private List<ClassMaterial> resolveCandidates(SyncClassMaterialsRequest request, Set<Long> allowedClassIds) {
        if (request != null && request.classMaterialIds() != null && !request.classMaterialIds().isEmpty()) {
            List<Long> distinctIds = request.classMaterialIds().stream().distinct().toList();
            List<ClassMaterial> found = classMaterialRepository.findAllById(distinctIds);
            return found.stream()
                    .filter(cm -> cm.getClassroom() != null && allowedClassIds.contains(cm.getClassroom().getId()))
                    .toList();
        }

        Collection<Long> targetClassIds;
        if (request != null && request.classIds() != null && !request.classIds().isEmpty()) {
            targetClassIds = request.classIds().stream()
                    .filter(allowedClassIds::contains)
                    .distinct()
                    .toList();
        } else {
            targetClassIds = allowedClassIds;
        }

        if (targetClassIds.isEmpty()) {
            return List.of();
        }
        return classMaterialRepository.findByClassroomIdInOrderByCreatedAtDesc(targetClassIds);
    }

    private Course findOrCreateCourseForClassroom(User owner, Classroom classroom) {
        String courseName = classroom.getName();
        return courseRepository
                .findFirstByOwnerIdAndNameAndDeletedAtIsNull(owner.getId(), courseName)
                .orElseGet(() -> courseRepository.save(Course.builder()
                        .owner(owner)
                        .name(courseName)
                        .description("Tài liệu đồng bộ từ lớp học " + courseName)
                        .build()));
    }
}
