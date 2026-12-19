package com.aistudy.assistant.learning.service;

import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.repository.UserRepository;
import com.aistudy.assistant.identity.security.SecurityUtils;
import com.aistudy.assistant.learning.dto.QuizSummaryResponse;
import com.aistudy.assistant.learning.entity.Course;
import com.aistudy.assistant.learning.entity.Question;
import com.aistudy.assistant.learning.entity.QuestionOption;
import com.aistudy.assistant.learning.entity.QuestionType;
import com.aistudy.assistant.learning.entity.Quiz;
import com.aistudy.assistant.learning.entity.QuizDifficulty;
import com.aistudy.assistant.learning.repository.CourseRepository;
import com.aistudy.assistant.learning.repository.QuestionOptionRepository;
import com.aistudy.assistant.learning.repository.QuestionRepository;
import com.aistudy.assistant.learning.repository.QuizRepository;
import com.opencsv.CSVReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Imports multiple-choice quiz questions from Excel (.xlsx) or CSV (.csv) files
 * into a teacher-owned {@link Quiz} ready for classroom assignments and timed tests.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuizImportService {

    private static final String DEFAULT_IMPORT_COURSE_NAME = "Quiz Import";
    private static final int MAX_QUESTIONS = 200;

    private final QuizRepository quizRepository;
    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository questionOptionRepository;
    private final CourseRepository courseRepository;
    private final UserRepository userRepository;

    private record ParsedQuestionRow(
            int rowNumber,
            String content,
            Map<String, String> options,
            Set<String> correctLabels,
            String explanation
    ) {
    }

    @Transactional
    public QuizSummaryResponse importQuizFromFile(MultipartFile file, String title, Long courseId) {
        if (file == null || file.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Vui lòng chọn tệp Excel (.xlsx) hoặc CSV (.csv).");
        }

        String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename().trim() : "";
        String lowerName = originalName.toLowerCase(Locale.ROOT);
        List<String[]> rawRows;
        if (lowerName.endsWith(".xlsx") || lowerName.endsWith(".xls")) {
            rawRows = readExcelRows(file);
        } else if (lowerName.endsWith(".csv")) {
            rawRows = readCsvRows(file);
        } else {
            throw new AppException(
                    ErrorCode.VALIDATION_ERROR,
                    "Chỉ hỗ trợ định dạng tệp .xlsx, .xls hoặc .csv."
            );
        }

        if (rawRows.size() < 2) {
            throw new AppException(
                    ErrorCode.VALIDATION_ERROR,
                    "Tệp import phải có dòng tiêu đề và ít nhất 1 dòng câu hỏi."
            );
        }

        List<ParsedQuestionRow> parsedQuestions = parseQuestionRows(rawRows);
        if (parsedQuestions.isEmpty()) {
            throw new AppException(
                    ErrorCode.VALIDATION_ERROR,
                    "Không tìm thấy câu hỏi hợp lệ nào trong tệp import."
            );
        }
        if (parsedQuestions.size() > MAX_QUESTIONS) {
            throw new AppException(
                    ErrorCode.VALIDATION_ERROR,
                    "Mỗi tệp import tối đa " + MAX_QUESTIONS + " câu hỏi."
            );
        }

        Long currentUserId = SecurityUtils.currentUserId();
        User owner = userRepository.findById(currentUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        Course course = resolveTargetCourse(courseId, owner);

        String quizTitle = StringUtils.hasText(title)
                ? title.trim()
                : deriveTitleFromFilename(originalName);
        if (quizTitle.length() > 200) {
            quizTitle = quizTitle.substring(0, 200);
        }

        Quiz quiz = quizRepository.save(Quiz.builder()
                .owner(owner)
                .course(course)
                .title(quizTitle)
                .difficulty(QuizDifficulty.MEDIUM)
                .questionCount(parsedQuestions.size())
                .model("IMPORT")
                .promptVersion("file-import-v1")
                .build());

        List<QuestionOption> allOptions = new ArrayList<>();
        int position = 1;
        for (ParsedQuestionRow pq : parsedQuestions) {
            QuestionType qType = pq.correctLabels().size() > 1
                    ? QuestionType.MULTI_CHOICE
                    : QuestionType.SINGLE_CHOICE;
            Question question = questionRepository.save(Question.builder()
                    .quiz(quiz)
                    .position(position++)
                    .content(pq.content())
                    .type(qType)
                    .explanation(pq.explanation())
                    .build());

            for (Map.Entry<String, String> entry : pq.options().entrySet()) {
                allOptions.add(QuestionOption.builder()
                        .question(question)
                        .label(entry.getKey())
                        .content(entry.getValue())
                        .isCorrect(pq.correctLabels().contains(entry.getKey()))
                        .build());
            }
        }
        questionOptionRepository.saveAll(allOptions);

        log.info("Imported quiz id={} title='{}' questions={} by userId={}",
                quiz.getId(), quiz.getTitle(), parsedQuestions.size(), currentUserId);

        return new QuizSummaryResponse(
                quiz.getId(),
                course.getId(),
                quiz.getTitle(),
                quiz.getDifficulty(),
                quiz.getQuestionCount(),
                quiz.getModel(),
                quiz.getPromptVersion(),
                quiz.getVersion(),
                quiz.getCreatedAt(),
                quiz.getUpdatedAt()
        );
    }

    private Course resolveTargetCourse(Long courseId, User owner) {
        if (courseId != null) {
            return courseRepository.findByIdAndOwnerIdAndDeletedAtIsNull(courseId, owner.getId())
                    .orElseThrow(() -> new AppException(ErrorCode.COURSE_NOT_FOUND, "Không tìm thấy môn học."));
        }
        return courseRepository.findFirstByOwnerIdAndNameAndDeletedAtIsNull(owner.getId(), DEFAULT_IMPORT_COURSE_NAME)
                .orElseGet(() -> courseRepository.save(Course.builder()
                        .owner(owner)
                        .name(DEFAULT_IMPORT_COURSE_NAME)
                        .description("Các bộ câu hỏi Quiz được import từ tệp Excel/CSV.")
                        .build()));
    }

    private String deriveTitleFromFilename(String filename) {
        if (!StringUtils.hasText(filename)) {
            return "Bộ câu hỏi Quiz (Import)";
        }
        int dotIdx = filename.lastIndexOf('.');
        String base = dotIdx > 0 ? filename.substring(0, dotIdx) : filename;
        base = base.replace('_', ' ').replace('-', ' ').trim();
        return StringUtils.hasText(base) ? base : "Bộ câu hỏi Quiz (Import)";
    }

    private List<String[]> readExcelRows(MultipartFile file) {
        List<String[]> rows = new ArrayList<>();
        DataFormatter formatter = new DataFormatter();
        try (InputStream is = file.getInputStream();
             Workbook workbook = WorkbookFactory.create(is)) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new AppException(ErrorCode.VALIDATION_ERROR, "Tệp Excel không có sheet dữ liệu nào.");
            }
            Sheet sheet = workbook.getSheetAt(0);
            int lastCol = 0;
            for (Row row : sheet) {
                if (row == null) continue;
                int rowLast = Math.max(lastCol, row.getLastCellNum());
                if (rowLast <= 0) continue;
                lastCol = rowLast;
                String[] cells = new String[lastCol];
                boolean hasAny = false;
                for (int c = 0; c < lastCol; c++) {
                    Cell cell = row.getCell(c);
                    String val = cell == null ? "" : formatter.formatCellValue(cell).trim();
                    cells[c] = val;
                    if (!val.isEmpty()) {
                        hasAny = true;
                    }
                }
                if (hasAny) {
                    rows.add(cells);
                }
            }
        } catch (AppException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Failed to read Excel quiz import file: {}", ex.getMessage());
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Không thể đọc tệp Excel. Vui lòng kiểm tra định dạng tệp.");
        }
        return rows;
    }

    private List<String[]> readCsvRows(MultipartFile file) {
        List<String[]> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8));
             CSVReader csvReader = new CSVReader(reader)) {
            String[] line;
            while ((line = csvReader.readNext()) != null) {
                boolean hasAny = false;
                for (int i = 0; i < line.length; i++) {
                    String val = line[i] == null ? "" : line[i].trim();
                    if (rows.isEmpty() && i == 0 && val.startsWith("\uFEFF")) {
                        val = val.substring(1).trim();
                    }
                    line[i] = val;
                    if (!val.isEmpty()) {
                        hasAny = true;
                    }
                }
                if (hasAny) {
                    rows.add(line);
                }
            }
        } catch (IOException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Không thể đọc tệp CSV.");
        } catch (Exception ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Định dạng CSV không hợp lệ.");
        }
        return rows;
    }

    private List<ParsedQuestionRow> parseQuestionRows(List<String[]> rawRows) {
        String[] headerRow = rawRows.get(0);
        Map<String, Integer> colIndex = new HashMap<>();
        for (int i = 0; i < headerRow.length; i++) {
            String key = normalizeHeader(headerRow[i]);
            if (!key.isEmpty()) {
                colIndex.putIfAbsent(key, i);
            }
        }

        Integer qIdx = findColumn(colIndex, "question", "cau_hoi", "cauhoi", "noi_dung", "noidung");
        Integer aIdx = findColumn(colIndex, "option_a", "optiona", "a", "dap_an_a", "dapana");
        Integer bIdx = findColumn(colIndex, "option_b", "optionb", "b", "dap_an_b", "dapanb");
        Integer cIdx = findColumn(colIndex, "option_c", "optionc", "c", "dap_an_c", "dapanc");
        Integer dIdx = findColumn(colIndex, "option_d", "optiond", "d", "dap_an_d", "dapand");
        Integer correctIdx = findColumn(colIndex, "correct", "answer", "dap_an_dung", "dapandung", "dapan");
        Integer expIdx = findColumn(colIndex, "explanation", "giai_thich", "giaithich");

        if (qIdx == null || aIdx == null || bIdx == null || correctIdx == null) {
            throw new AppException(
                    ErrorCode.VALIDATION_ERROR,
                    "Thiếu cột bắt buộc trong tệp import. Các cột cần có: question, option_a, option_b, option_c, option_d, correct (tùy chọn: explanation)."
            );
        }

        List<ParsedQuestionRow> result = new ArrayList<>();
        for (int i = 1; i < rawRows.size(); i++) {
            int rowNum = i + 1;
            String[] row = rawRows.get(i);
            String questionText = getCell(row, qIdx);
            if (questionText.isEmpty()) {
                continue;
            }

            Map<String, String> options = new LinkedHashMap<>();
            addOptionIfPresent(options, "A", getCell(row, aIdx));
            addOptionIfPresent(options, "B", getCell(row, bIdx));
            addOptionIfPresent(options, "C", getCell(row, cIdx));
            addOptionIfPresent(options, "D", getCell(row, dIdx));

            if (options.size() < 2) {
                throw new AppException(
                        ErrorCode.VALIDATION_ERROR,
                        "Dòng " + rowNum + ": mỗi câu hỏi cần có ít nhất 2 đáp án (A, B)."
                );
            }

            String rawCorrect = getCell(row, correctIdx);
            Set<String> correctLabels = parseCorrectLabels(rawCorrect, options.keySet(), rowNum);
            String explanation = getCell(row, expIdx);
            result.add(new ParsedQuestionRow(
                    rowNum,
                    questionText,
                    options,
                    correctLabels,
                    explanation.isEmpty() ? null : explanation
            ));
        }
        return result;
    }

    private Set<String> parseCorrectLabels(String raw, Set<String> availableLabels, int rowNum) {
        if (raw == null || raw.isBlank()) {
            throw new AppException(
                    ErrorCode.VALIDATION_ERROR,
                    "Dòng " + rowNum + ": thiếu cột đáp án đúng (correct)."
            );
        }
        Set<String> labels = new LinkedHashSet<>();
        for (String token : raw.toUpperCase(Locale.ROOT).split("[,;\\s]+")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) continue;
            if (!availableLabels.contains(trimmed)) {
                throw new AppException(
                        ErrorCode.VALIDATION_ERROR,
                        "Dòng " + rowNum + ": đáp án đúng '" + trimmed + "' không khớp với các lựa chọn " + availableLabels + "."
                );
            }
            labels.add(trimmed);
        }
        if (labels.isEmpty()) {
            throw new AppException(
                    ErrorCode.VALIDATION_ERROR,
                    "Dòng " + rowNum + ": giá trị đáp án đúng không hợp lệ."
            );
        }
        return labels;
    }

    private void addOptionIfPresent(Map<String, String> options, String label, String value) {
        if (value != null && !value.isBlank()) {
            options.put(label, value.trim());
        }
    }

    private Integer findColumn(Map<String, Integer> colIndex, String... aliases) {
        for (String alias : aliases) {
            Integer idx = colIndex.get(alias);
            if (idx != null) return idx;
        }
        return null;
    }

    private String getCell(String[] row, Integer idx) {
        if (idx == null || idx < 0 || idx >= row.length || row[idx] == null) {
            return "";
        }
        return row[idx].trim();
    }

    private String normalizeHeader(String raw) {
        if (raw == null) return "";
        String lower = raw.trim().toLowerCase(Locale.ROOT)
                .replace("à", "a").replace("á", "a").replace("ả", "a").replace("ã", "a").replace("ạ", "a")
                .replace("ă", "a").replace("ằ", "a").replace("ắ", "a").replace("ẳ", "a").replace("ẵ", "a").replace("ặ", "a")
                .replace("â", "a").replace("ầ", "a").replace("ấ", "a").replace("ẩ", "a").replace("ẫ", "a").replace("ậ", "a")
                .replace("đ", "d")
                .replace("è", "e").replace("é", "e").replace("ẻ", "e").replace("ẽ", "e").replace("ẹ", "e")
                .replace("ê", "e").replace("ề", "e").replace("ế", "e").replace("ể", "e").replace("ễ", "e").replace("ệ", "e")
                .replace("ì", "i").replace("í", "i").replace("ỉ", "i").replace("ĩ", "i").replace("ị", "i")
                .replace("ò", "o").replace("ó", "o").replace("ỏ", "o").replace("õ", "o").replace("ọ", "o")
                .replace("ô", "o").replace("ồ", "o").replace("ố", "o").replace("ổ", "o").replace("ỗ", "o").replace("ộ", "o")
                .replace("ơ", "o").replace("ờ", "o").replace("ớ", "o").replace("ở", "o").replace("ỡ", "o").replace("ợ", "o")
                .replace("ù", "u").replace("ú", "u").replace("ủ", "u").replace("ũ", "u").replace("ụ", "u")
                .replace("ư", "u").replace("ừ", "u").replace("ứ", "u").replace("ử", "u").replace("ữ", "u").replace("ự", "u")
                .replace("ỳ", "y").replace("ý", "y").replace("ỷ", "y").replace("ỹ", "y").replace("ỵ", "y");
        return lower.replaceAll("\\s+", "_");
    }
}
