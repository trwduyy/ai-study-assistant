package com.aistudy.assistant.ai.dto;

/**
 * Flashcard preview DTO emitted as each card is parsed from the Gemini stream.
 */
public record FlashcardPreviewDto(
        String front,
        String back
) {
}
