package com.aistudy.assistant.chat.dto;

import com.aistudy.assistant.identity.entity.UserRole;

/**
 * Lightweight active member summary for a chat conversation.
 */
public record ConversationMemberResponse(
        Long userId,
        String fullName,
        String email,
        String userCode,
        UserRole role
) {
}
