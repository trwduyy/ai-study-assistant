package com.aistudy.assistant.assignment.service.impl;

import com.aistudy.assistant.assignment.dto.StartAssignmentQuizResponse;
import com.aistudy.assistant.assignment.dto.SubmitAssignmentQuizResultResponse;
import com.aistudy.assistant.assignment.entity.Assignment;
import com.aistudy.assistant.assignment.entity.AssignmentType;
import com.aistudy.assistant.assignment.entity.Submission;
import com.aistudy.assistant.assignment.entity.SubmissionStatus;
import com.aistudy.assistant.assignment.repository.AssignmentRepository;
import com.aistudy.assistant.assignment.repository.SubmissionRepository;
import com.aistudy.assistant.assignment.service.AssignmentQuizService;
import com.aistudy.assistant.classroom.service.ClassroomAccessService;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.common.idempotency.IdempotencyService;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.SecurityUtils;
import com.aistudy.assistant.learning.dto.AttemptAnswerInput;
import com.aistudy.assistant.learning.dto.QuizTakeOptionDto;
import com.aistudy.assistant.learning.dto.QuizTakeQuestionDto;
import com.aistudy.assistant.learning.dto.SubmitAttemptRequest;
import com.aistudy.assistant.learning.entity.AttemptAnswer;
import com.aistudy.assistant.learning.entity.AttemptStatus;
import com.aistudy.assistant.learning.entity.Question;
import com.aistudy.assistant.learning.entity.QuestionOption;
import com.aistudy.assistant.learning.entity.Quiz;
import com.aistudy.assistant.learning.entity.QuizAttempt;
import com.aistudy.assistant.learning.repository.AttemptAnswerRepository;
import com.aistudy.assistant.learning.repository.QuestionOptionRepository;
import com.aistudy.assistant.learning.repository.QuestionRepository;
import com.aistudy.assistant.learning.repository.QuizAttemptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AssignmentQuizServiceImpl implements AssignmentQuizService {

    private static final Duration SUBMIT_IDEMPOTENCY_TTL = Duration.ofHours(24);
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 64;
    private static final long SUBMIT_NETWORK_GRACE_SECONDS = 30L;

    private final AssignmentRepository assignmentRepository;
    private final SubmissionRepository submissionRepository;
    private final ClassroomAccessService classroomAccessService;
    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository questionOptionRepository;
    private final QuizAttemptRepository quizAttemptRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final UserRepository userRepository;
    private final IdempotencyService idempotencyService;

    @Override
    @Transactional
    public StartAssignmentQuizResponse startQuizAttempt(Long assignmentId) {
        Long currentUserId = SecurityUtils.currentUserId();
        Assignment assignment = assignmentRepository.findWithDetailsById(assignmentId)
                .orElseThrow(() -> new AppException(ErrorCode.ASSIGNMENT_NOT_FOUND));
        classroomAccessService.requireActiveMember(assignment.getClassroom().getId(), currentUserId);

        Quiz quiz = requireQuizAssignment(assignment);
        Instant now = Instant.now();
        validateAssignmentWindow(assignment, now);

        Submission existing = submissionRepository.findByAssignmentIdAndStudentId(assignmentId, currentUserId)
                .orElse(null);
        if (existing != null && !existing.isReopenedForResubmission()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Bạn đã hoàn thành bài tập Quiz này rồi.");
        }

        List<Question> questions = questionRepository.findByQuizIdWithDetails(quiz.getId());
        Map<Long, List<QuestionOption>> optionsMap = loadOptionsMap(questions);
        List<QuizTakeQuestionDto> questionDtos = questions.stream()
                .map(q -> new QuizTakeQuestionDto(
                        q.getId(),
                        q.getTopic() != null ? q.getTopic().getId() : null,
                        q.getPosition(),
                        q.getContent(),
                        q.getType(),
                        optionsMap.getOrDefault(q.getId(), List.of()).stream()
                                .map(opt -> new QuizTakeOptionDto(opt.getId(), opt.getLabel(), opt.getContent()))
                                .toList()
                ))
                .toList();

        User student = userRepository.getReferenceById(currentUserId);
        QuizAttempt attempt = QuizAttempt.builder()
                .quiz(quiz)
                .user(student)
                .status(AttemptStatus.IN_PROGRESS)
                .startedAt(now)
                .deadlineAt(assignment.getDueAt())
                .score(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .maxScore(assignment.getMaxScore())
                .correctCount(0)
                .totalQuestions(questions.size())
                .build();
        QuizAttempt savedAttempt = quizAttemptRepository.save(attempt);

        log.info("Started quiz assignment attemptId={} for assignmentId={} studentId={}",
                savedAttempt.getId(), assignmentId, currentUserId);
        return new StartAssignmentQuizResponse(
                savedAttempt.getId(),
                assignment.getId(),
                quiz.getId(),
                quiz.getTitle(),
                assignment.getMaxScore(),
                savedAttempt.getStartedAt(),
                savedAttempt.getVersion(),
                questionDtos
        );
    }

    @Override
    @Transactional
    public SubmitAssignmentQuizResultResponse submitQuizAttempt(
            Long assignmentId,
            Long attemptId,
            String idempotencyKey,
            SubmitAttemptRequest request) {
        String normalizedKey = validateAndNormalizeIdempotencyKey(idempotencyKey);
        Long currentUserId = SecurityUtils.currentUserId();
        String endpoint = "POST:/api/v1/assignments/" + assignmentId + "/quiz/attempts/" + attemptId + "/submit";
        String requestHash = idempotencyService.hashPayload(request);

        Optional<SubmitAssignmentQuizResultResponse> cached = idempotencyService.findCachedResponse(
                currentUserId, normalizedKey, endpoint, requestHash, SubmitAssignmentQuizResultResponse.class);
        if (cached.isPresent()) {
            return cached.get();
        }

        Assignment assignment = assignmentRepository.findWithDetailsById(assignmentId)
                .orElseThrow(() -> new AppException(ErrorCode.ASSIGNMENT_NOT_FOUND));
        classroomAccessService.requireActiveMember(assignment.getClassroom().getId(), currentUserId);
        Quiz quiz = requireQuizAssignment(assignment);

        QuizAttempt attempt = quizAttemptRepository.findWithQuizAndUserById(attemptId)
                .orElseThrow(() -> new AppException(ErrorCode.ATTEMPT_NOT_FOUND));
        if (!attempt.getUser().getId().equals(currentUserId)) {
            throw new AppException(ErrorCode.NOT_RESOURCE_OWNER);
        }
        if (!attempt.getQuiz().getId().equals(quiz.getId())) {
            throw new AppException(ErrorCode.BAD_REQUEST, "Lượt làm bài không khớp với bộ câu hỏi của bài tập.");
        }
        if (attempt.getStatus() == AttemptStatus.SUBMITTED) {
            throw new AppException(ErrorCode.QUIZ_ALREADY_SUBMITTED);
        }

        Instant now = Instant.now();
        if (assignment.getDueAt() != null
                && !Boolean.TRUE.equals(assignment.getAllowLate())
                && now.isAfter(assignment.getDueAt().plusSeconds(SUBMIT_NETWORK_GRACE_SECONDS))) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Đã quá hạn nộp bài tập.");
        }

        List<Question> questions = questionRepository.findByQuizIdWithDetails(quiz.getId());
        Map<Long, List<QuestionOption>> optionsMap = loadOptionsMap(questions);
        Map<Long, Set<Long>> allowedOptionIds = buildAllowedOptionIdMap(questions, optionsMap);

        Map<Long, List<Long>> submittedByQuestion = new LinkedHashMap<>();
        if (request != null && request.answers() != null) {
            for (AttemptAnswerInput input : request.answers()) {
                if (input.questionId() == null) {
                    continue;
                }
                Set<Long> allowed = allowedOptionIds.get(input.questionId());
                if (allowed == null) {
                    throw new AppException(ErrorCode.BAD_REQUEST, "Câu hỏi không thuộc bộ câu hỏi của bài tập.");
                }
                submittedByQuestion.put(
                        input.questionId(),
                        validateAndDeduplicateSelections(input.selectedOptionIds(), allowed)
                );
            }
        }

        Map<Long, AttemptAnswer> existingDrafts = attemptAnswerRepository.findByAttemptId(attemptId).stream()
                .collect(Collectors.toMap(a -> a.getQuestion().getId(), a -> a));

        int totalQuestions = questions.size();
        int correctCount = 0;
        List<AttemptAnswer> answersToPersist = new ArrayList<>();

        for (Question question : questions) {
            Set<Long> correctSet = optionsMap.getOrDefault(question.getId(), List.of()).stream()
                    .filter(QuestionOption::isCorrectOption)
                    .map(QuestionOption::getId)
                    .collect(Collectors.toCollection(LinkedHashSet::new));

            List<Long> selectedIds = submittedByQuestion.getOrDefault(question.getId(), List.of());
            Set<Long> selectedSet = new LinkedHashSet<>(selectedIds);
            boolean isCorrect = !correctSet.isEmpty() && selectedSet.equals(correctSet);
            if (isCorrect) {
                correctCount++;
            }

            AttemptAnswer answer = existingDrafts.getOrDefault(
                    question.getId(),
                    AttemptAnswer.builder().attempt(attempt).question(question).build()
            );
            answer.setSelectedOptionIds(selectedIds);
            answer.setIsCorrect(isCorrect);
            answersToPersist.add(answer);
        }
        attemptAnswerRepository.saveAll(answersToPersist);

        int durationSeconds = (request != null && request.durationSeconds() != null)
                ? request.durationSeconds()
                : (int) Math.max(0L, Duration.between(attempt.getStartedAt(), now).getSeconds());

        BigDecimal maxScore = assignment.getMaxScore() != null
                ? assignment.getMaxScore()
                : new BigDecimal("10.00");
        BigDecimal score = totalQuestions == 0
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : maxScore.multiply(BigDecimal.valueOf(correctCount))
                        .divide(BigDecimal.valueOf(totalQuestions), 2, RoundingMode.HALF_UP);

        attempt.setStatus(AttemptStatus.SUBMITTED);
        attempt.setSubmittedAt(now);
        attempt.setDurationSeconds(durationSeconds);
        attempt.setCorrectCount(correctCount);
        attempt.setTotalQuestions(totalQuestions);
        attempt.setScore(score);
        attempt.setMaxScore(maxScore);
        attempt.setIdempotencyKey(normalizedKey);
        QuizAttempt savedAttempt = quizAttemptRepository.saveAndFlush(attempt);

        boolean isLate = assignment.getDueAt() != null && now.isAfter(assignment.getDueAt());
        User student = userRepository.getReferenceById(currentUserId);
        Submission submission = submissionRepository.findByAssignmentIdAndStudentId(assignmentId, currentUserId)
                .orElseGet(() -> Submission.builder()
                        .assignment(assignment)
                        .student(student)
                        .build());

        if (submission.getId() != null && !submission.isReopenedForResubmission()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Bạn đã nộp bài tập này rồi.");
        }

        String summaryText = String.format("Hoàn thành bài tập Quiz (%d/%d câu đúng)", correctCount, totalQuestions);
        submission.setTextAnswer(summaryText);
        submission.setStatus(SubmissionStatus.GRADED);
        submission.setIsLate(isLate);
        submission.setSubmittedAt(now);
        submission.setScore(score);
        submission.setFeedback(summaryText);
        submission.setGradedBy(null);
        submission.setGradedAt(now);
        submission.setQuizAttempt(savedAttempt);
        Submission savedSubmission = submissionRepository.saveAndFlush(submission);

        boolean showScore = assignment.getShowScore() == null || Boolean.TRUE.equals(assignment.getShowScore());
        SubmitAssignmentQuizResultResponse response = new SubmitAssignmentQuizResultResponse(
                savedSubmission.getId(),
                savedAttempt.getId(),
                assignmentId,
                showScore ? score : null,
                maxScore,
                showScore ? correctCount : null,
                totalQuestions,
                isLate,
                now
        );

        idempotencyService.saveResponse(
                currentUserId,
                normalizedKey,
                endpoint,
                requestHash,
                200,
                response,
                SUBMIT_IDEMPOTENCY_TTL
        );

        log.info("Submitted quiz assignmentId={} attemptId={} submissionId={} score={}/{}",
                assignmentId, attemptId, savedSubmission.getId(), score, maxScore);
        return response;
    }

    private Quiz requireQuizAssignment(Assignment assignment) {
        if (assignment.getAssignmentType() != AssignmentType.QUIZ || assignment.getQuiz() == null) {
            throw new AppException(ErrorCode.BAD_REQUEST, "Bài tập này không phải dạng Quiz.");
        }
        Quiz quiz = assignment.getQuiz();
        if (quiz.isDeleted()) {
            throw new AppException(ErrorCode.QUIZ_NOT_FOUND);
        }
        return quiz;
    }

    private void validateAssignmentWindow(Assignment assignment, Instant now) {
        if (assignment.getOpenAt() != null && now.isBefore(assignment.getOpenAt())) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Bài tập chưa đến thời gian mở.");
        }
        if (assignment.getDueAt() != null
                && now.isAfter(assignment.getDueAt())
                && !Boolean.TRUE.equals(assignment.getAllowLate())) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Đã quá hạn nộp bài tập.");
        }
    }

    private String validateAndNormalizeIdempotencyKey(String idempotencyKey) {
        if (!StringUtils.hasText(idempotencyKey)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Header Idempotency-Key là bắt buộc.");
        }
        String trimmed = idempotencyKey.trim();
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Idempotency-Key không được vượt quá 64 ký tự.");
        }
        return trimmed;
    }

    private Map<Long, List<QuestionOption>> loadOptionsMap(List<Question> questions) {
        if (questions.isEmpty()) {
            return Map.of();
        }
        List<Long> questionIds = questions.stream().map(Question::getId).toList();
        return questionOptionRepository.findByQuestionIdInOrderByLabel(questionIds).stream()
                .collect(Collectors.groupingBy(opt -> opt.getQuestion().getId()));
    }

    private Map<Long, Set<Long>> buildAllowedOptionIdMap(
            List<Question> questions,
            Map<Long, List<QuestionOption>> optionsMap) {
        Map<Long, Set<Long>> allowedMap = new LinkedHashMap<>();
        for (Question question : questions) {
            Set<Long> optionIds = optionsMap.getOrDefault(question.getId(), List.of()).stream()
                    .map(QuestionOption::getId)
                    .collect(Collectors.toSet());
            allowedMap.put(question.getId(), optionIds);
        }
        return allowedMap;
    }

    private List<Long> validateAndDeduplicateSelections(List<Long> rawSelected, Set<Long> allowedOptionIds) {
        if (rawSelected == null || rawSelected.isEmpty()) {
            return List.of();
        }
        Set<Long> cleaned = new LinkedHashSet<>();
        for (Long optionId : rawSelected) {
            if (optionId == null || !allowedOptionIds.contains(optionId)) {
                throw new AppException(ErrorCode.BAD_REQUEST, "Lựa chọn đáp án không thuộc câu hỏi tương ứng.");
            }
            cleaned.add(optionId);
        }
        return new ArrayList<>(cleaned);
    }
}
