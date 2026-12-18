package com.aistudy.assistant.chat.dto;

/**
 * Request payload for opening or retrieving a 1-1 direct conversation by internal {@code userId}
 * or public {@code userCode} (e.g., student/teacher code).
 */
public record CreateDirectConversationRequest(
        Long userId,
        String userCode
) {
    public CreateDirectConversationRequest(Long userId) {
        this(userId, null);
    }

    public static CreateDirectConversationRequest ofUserCode(String userCode) {
        return new CreateDirectConversationRequest(null, userCode);
    }
}
