package com.aistudy.assistant.schedule.service.impl;

import com.aistudy.assistant.classroom.repository.ClassMemberRepository;
import com.aistudy.assistant.classroom.repository.ClassMemberRepository.ActiveClassRoleProjection;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.SecurityUtils;
import com.aistudy.assistant.schedule.dto.CreateGoalRequest;
import com.aistudy.assistant.schedule.dto.GoalResponse;
import com.aistudy.assistant.schedule.dto.UpdateGoalRequest;
import com.aistudy.assistant.schedule.entity.Event;
import com.aistudy.assistant.schedule.entity.Goal;
import com.aistudy.assistant.schedule.entity.GoalPriority;
import com.aistudy.assistant.schedule.entity.GoalStatus;
import com.aistudy.assistant.schedule.entity.Task;
import com.aistudy.assistant.schedule.entity.TaskStatus;
import com.aistudy.assistant.schedule.repository.EventRepository;
import com.aistudy.assistant.schedule.repository.GoalRepository;
import com.aistudy.assistant.schedule.repository.TaskRepository;
import com.aistudy.assistant.schedule.service.EventValidationSupport;
import com.aistudy.assistant.schedule.service.GoalService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Business service for managing personal study goals (FR-17).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoalServiceImpl implements GoalService {

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MAX_AUTO_DAYS = 14;
    private static final int DEFAULT_AUTO_DAYS = 7;
    private static final int MAX_AUTO_TASKS = 8;
    private static final int[] CANDIDATE_START_HOURS = {19, 20, 18, 14, 16, 9};

    private final GoalRepository goalRepository;
    private final UserRepository userRepository;
    private final TaskRepository taskRepository;
    private final EventRepository eventRepository;
    private final ClassMemberRepository classMemberRepository;

    @Override
    @Transactional(readOnly = true)
    public Page<GoalResponse> listGoals(GoalStatus status, Pageable pageable) {
        Long currentUserId = SecurityUtils.currentUserId();
        return goalRepository.findByUserIdAndStatus(currentUserId, status, pageable)
                .map(goal -> toResponse(goal, null));
    }

    @Override
    @Transactional
    public GoalResponse createGoal(CreateGoalRequest request) {
        Long currentUserId = SecurityUtils.currentUserId();
        User user = userRepository.getReferenceById(currentUserId);

        Goal goal = Goal.builder()
                .user(user)
                .title(request.getTitle().trim())
                .subject(EventValidationSupport.trimToNull(request.getSubject()))
                .dueDate(request.getDueDate())
                .priority(request.getPriority() != null ? request.getPriority() : GoalPriority.MEDIUM)
                .status(GoalStatus.ACTIVE)
                .freeTime(request.getFreeTime())
                .build();
        Goal saved = goalRepository.save(goal);

        int generatedCount = 0;
        if (Boolean.TRUE.equals(request.getAutoGenerateTasks())) {
            generatedCount = autoGenerateTasksForGoal(user, saved);
        }

        log.info("Created goal id={} by userId={} generatedTasks={}", saved.getId(), currentUserId, generatedCount);
        return toResponse(saved, generatedCount);
    }

    @Override
    @Transactional
    public GoalResponse updateGoal(Long goalId, UpdateGoalRequest request) {
        Long currentUserId = SecurityUtils.currentUserId();
        Goal goal = requireOwnedGoal(goalId, currentUserId);

        goal.setTitle(request.getTitle().trim());
        goal.setSubject(EventValidationSupport.trimToNull(request.getSubject()));
        goal.setDueDate(request.getDueDate());
        if (request.getPriority() != null) {
            goal.setPriority(request.getPriority());
        }
        if (request.getStatus() != null) {
            goal.setStatus(request.getStatus());
        }
        goal.setFreeTime(request.getFreeTime());

        Goal saved = goalRepository.save(goal);
        log.info("Updated goal id={} by userId={}", saved.getId(), currentUserId);
        return toResponse(saved, null);
    }

    @Override
    @Transactional
    public void deleteGoal(Long goalId) {
        Long currentUserId = SecurityUtils.currentUserId();
        Goal goal = requireOwnedGoal(goalId, currentUserId);
        goalRepository.delete(goal);
        log.info("Deleted goal id={} by userId={}", goalId, currentUserId);
    }

    private int autoGenerateTasksForGoal(User user, Goal goal) {
        Map<String, Object> freeTime = goal.getFreeTime();
        Set<DayOfWeek> freeWeekdays = parseFreeWeekdays(freeTime);
        if (freeWeekdays.isEmpty()) {
            return 0;
        }
        int sessionHours = parseSessionHours(freeTime);

        LocalDate today = LocalDate.now(DEFAULT_ZONE);
        LocalDate maxEnd = today.plusDays(MAX_AUTO_DAYS - 1L);
        LocalDate endDate;
        if (goal.getDueDate() != null && !goal.getDueDate().isBefore(today)) {
            endDate = goal.getDueDate().isBefore(maxEnd) ? goal.getDueDate() : maxEnd;
        } else {
            endDate = today.plusDays(DEFAULT_AUTO_DAYS - 1L);
        }

        Instant rangeFrom = today.atStartOfDay(DEFAULT_ZONE).toInstant();
        Instant rangeTo = endDate.plusDays(1).atStartOfDay(DEFAULT_ZONE).toInstant();

        List<Long> activeClassIds = classMemberRepository.findActiveClassRolesByUserId(user.getId()).stream()
                .map(ActiveClassRoleProjection::getClassId)
                .distinct()
                .toList();
        List<Event> busyEvents = activeClassIds.isEmpty()
                ? eventRepository.findOverlappingOwnerEvents(user.getId(), rangeFrom, rangeTo, null)
                : eventRepository.findOverlappingCalendarEvents(user.getId(), activeClassIds, rangeFrom, rangeTo, null);

        List<Task> tasksToSave = new ArrayList<>();
        int sessionIndex = 1;
        for (LocalDate date = today; !date.isAfter(endDate) && tasksToSave.size() < MAX_AUTO_TASKS; date = date.plusDays(1)) {
            if (!freeWeekdays.contains(date.getDayOfWeek())) {
                continue;
            }
            Instant slotStart = findAvailableSlotStart(date, sessionHours, busyEvents);
            if (slotStart == null) {
                continue;
            }
            String title = buildAutoTaskTitle(sessionIndex++, goal.getTitle());
            tasksToSave.add(Task.builder()
                    .user(user)
                    .goal(goal)
                    .title(title)
                    .taskDate(date)
                    .priority(goal.getPriority())
                    .status(TaskStatus.TODO)
                    .remindAt(slotStart)
                    .build());
        }

        if (!tasksToSave.isEmpty()) {
            taskRepository.saveAll(tasksToSave);
        }
        return tasksToSave.size();
    }

    private Instant findAvailableSlotStart(LocalDate date, int sessionHours, List<Event> busyEvents) {
        Duration duration = Duration.ofHours(sessionHours);
        for (int hour : CANDIDATE_START_HOURS) {
            Instant start = date.atTime(hour, 0).atZone(DEFAULT_ZONE).toInstant();
            Instant end = start.plus(duration);
            boolean overlaps = busyEvents.stream()
                    .anyMatch(event -> event.getStartAt().isBefore(end) && start.isBefore(event.getEndAt()));
            if (!overlaps) {
                return start;
            }
        }
        return null;
    }

    private String buildAutoTaskTitle(int sessionNumber, String goalTitle) {
        String raw = "Buổi " + sessionNumber + ": " + goalTitle;
        return raw.length() > 255 ? raw.substring(0, 255) : raw;
    }

    private Set<DayOfWeek> parseFreeWeekdays(Map<String, Object> freeTime) {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        if (freeTime == null) {
            return days;
        }
        Object rawWeekdays = freeTime.get("weekdays");
        if (rawWeekdays instanceof Collection<?> list) {
            for (Object item : list) {
                if (item == null) {
                    continue;
                }
                DayOfWeek mapped = switch (item.toString().trim().toUpperCase(Locale.ROOT)) {
                    case "MON" -> DayOfWeek.MONDAY;
                    case "TUE" -> DayOfWeek.TUESDAY;
                    case "WED" -> DayOfWeek.WEDNESDAY;
                    case "THU" -> DayOfWeek.THURSDAY;
                    case "FRI" -> DayOfWeek.FRIDAY;
                    case "SAT" -> DayOfWeek.SATURDAY;
                    case "SUN" -> DayOfWeek.SUNDAY;
                    default -> null;
                };
                if (mapped != null) {
                    days.add(mapped);
                }
            }
        }
        return days;
    }

    private int parseSessionHours(Map<String, Object> freeTime) {
        if (freeTime == null) {
            return 2;
        }
        Object raw = freeTime.get("hoursPerDay");
        int hours = 2;
        if (raw instanceof Number n) {
            hours = n.intValue();
        } else if (raw instanceof String s) {
            try {
                hours = Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                hours = 2;
            }
        }
        return Math.max(1, Math.min(hours, 4));
    }

    private Goal requireOwnedGoal(Long goalId, Long userId) {
        Goal goal = goalRepository.findById(goalId)
                .orElseThrow(() -> new AppException(ErrorCode.GOAL_NOT_FOUND));
        if (!goal.getUser().getId().equals(userId)) {
            throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
        }
        return goal;
    }

    private GoalResponse toResponse(Goal goal, Integer generatedTasksCount) {
        return new GoalResponse(
                goal.getId(),
                goal.getTitle(),
                goal.getSubject(),
                goal.getDueDate(),
                goal.getPriority(),
                goal.getStatus(),
                goal.getFreeTime(),
                goal.getCreatedAt(),
                goal.getUpdatedAt(),
                generatedTasksCount
        );
    }
}
