package com.aistudy.assistant.learning.dto;

import com.aistudy.assistant.learning.entity.QuizDifficulty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateQuizRequest(
        @NotBlank(message = "Tiêu đề quiz không được để trống.")
        @Size(max = 200, message = "Tiêu đề quiz tối đa 200 ký tự.")
        String title,
        @NotNull(message = "Độ khó quiz không được để trống.")
        QuizDifficulty difficulty,
        @NotNull(message = "Phiên bản (version) không được để trống.")
        Integer version,
        @Valid
        List<QuestionInput> questions
) {
    public record QuestionInput(
            Long id,
            @NotBlank(message = "Nội dung câu hỏi không được để trống.")
            String content,
            String explanation,
            @NotEmpty(message = "Mỗi câu hỏi cần có ít nhất 2 đáp án.")
            @Size(min = 2, max = 8, message = "Mỗi câu hỏi phải có từ 2 đến 8 đáp án.")
            @Valid
            List<OptionInput> options
    ) {
    }

    public record OptionInput(
            Long id,
            @NotBlank(message = "Nhãn đáp án không được để trống.")
            @Size(max = 10, message = "Nhãn đáp án tối đa 10 ký tự.")
            String label,
            @NotBlank(message = "Nội dung đáp án không được để trống.")
            String content,
            boolean correct
    ) {
    }
}
