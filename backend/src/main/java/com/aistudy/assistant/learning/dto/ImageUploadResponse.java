package com.aistudy.assistant.learning.dto;

/**
 * Response payload returned after storing a validated uploaded image.
 */
public record ImageUploadResponse(
        String url,
        String fileName,
        String mimeType,
        long sizeBytes
) {
}
