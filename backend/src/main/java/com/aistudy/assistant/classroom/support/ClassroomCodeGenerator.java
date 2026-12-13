package com.aistudy.assistant.classroom.support;

import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;

import java.security.SecureRandom;
import java.util.function.Predicate;

/**
 * Generates unique 8-character classroom join codes excluding visually ambiguous characters.
 */
public final class ClassroomCodeGenerator {

    private static final String CLASS_CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final int CLASS_CODE_LENGTH = 8;
    private static final int MAX_CODE_GENERATION_ATTEMPTS = 20;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private ClassroomCodeGenerator() {
    }

    public static String generateUnique(Predicate<String> existsByCode) {
        for (int attempt = 0; attempt < MAX_CODE_GENERATION_ATTEMPTS; attempt++) {
            String candidate = randomCode();
            if (!existsByCode.test(candidate)) {
                return candidate;
            }
        }
        throw new AppException(ErrorCode.INTERNAL_ERROR, "Không thể sinh mã lớp học duy nhất. Vui lòng thử lại.");
    }

    private static String randomCode() {
        StringBuilder sb = new StringBuilder(CLASS_CODE_LENGTH);
        for (int i = 0; i < CLASS_CODE_LENGTH; i++) {
            int idx = SECURE_RANDOM.nextInt(CLASS_CODE_ALPHABET.length());
            sb.append(CLASS_CODE_ALPHABET.charAt(idx));
        }
        return sb.toString();
    }
}
