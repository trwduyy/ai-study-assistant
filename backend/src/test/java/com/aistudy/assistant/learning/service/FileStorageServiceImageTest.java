package com.aistudy.assistant.learning.service;

import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.learning.service.FileStorageService.StoredFile;
import com.aistudy.assistant.learning.service.FileStorageService.StoredImageResource;
import com.aistudy.assistant.learning.service.impl.FileStorageServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileStorageServiceImageTest {

    @TempDir
    Path tempDir;

    private FileStorageServiceImpl fileStorageService;

    @BeforeEach
    void setUp() {
        fileStorageService = new FileStorageServiceImpl(tempDir.toString());
        fileStorageService.init();
    }

    @Test
    @DisplayName("storeImage validates PNG magic bytes, sanitizes filename, and loads resource back")
    void storeImage_ValidPng_StoresAndLoads() throws Exception {
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x01};
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "ảnh đại diện (test)!.png",
                "image/png",
                pngBytes
        );

        StoredFile stored = fileStorageService.storeImage(file, 42L);

        assertEquals("image/png", stored.mimeType());
        assertTrue(stored.relativeStoredPath().startsWith("images/42/"));
        assertTrue(stored.sanitizedOriginalName().endsWith(".png"));
        assertFalse(stored.sanitizedOriginalName().contains(" "));
        assertTrue(Files.exists(stored.absolutePath()));

        String storedFileName = stored.absolutePath().getFileName().toString();
        StoredImageResource resource = fileStorageService.loadImageAsResource(42L, storedFileName);
        assertEquals("image/png", resource.mimeType());
        assertTrue(resource.resource().exists());
    }

    @Test
    @DisplayName("storeImage accepts valid WEBP image")
    void storeImage_ValidWebp_Stores() {
        byte[] webpBytes = new byte[]{
                'R', 'I', 'F', 'F', 0x10, 0x00, 0x00, 0x00,
                'W', 'E', 'B', 'P', 'V', 'P', '8', ' '
        };
        MockMultipartFile file = new MockMultipartFile("file", "cover.webp", "image/webp", webpBytes);

        StoredFile stored = fileStorageService.storeImage(file, 7L);

        assertEquals("image/webp", stored.mimeType());
        assertTrue(stored.relativeStoredPath().startsWith("images/7/"));
    }

    @Test
    @DisplayName("storeImage rejects files larger than 5MB with FILE_TOO_LARGE")
    void storeImage_TooLarge_ThrowsFileTooLarge() {
        byte[] oversized = new byte[(int) FileStorageServiceImpl.MAX_IMAGE_SIZE_BYTES + 1];
        oversized[0] = (byte) 0xFF;
        oversized[1] = (byte) 0xD8;
        oversized[2] = (byte) 0xFF;
        MockMultipartFile file = new MockMultipartFile("file", "huge.jpg", "image/jpeg", oversized);

        AppException ex = assertThrows(AppException.class, () -> fileStorageService.storeImage(file, 1L));
        assertEquals(ErrorCode.FILE_TOO_LARGE, ex.getErrorCode());
    }

    @Test
    @DisplayName("storeImage rejects spoofed file content whose magic bytes do not match PNG")
    void storeImage_SpoofedMagicBytes_ThrowsFileTypeNotAllowed() {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "fake.png",
                "image/png",
                "<html>not an image</html>".getBytes()
        );

        AppException ex = assertThrows(AppException.class, () -> fileStorageService.storeImage(file, 1L));
        assertEquals(ErrorCode.FILE_TYPE_NOT_ALLOWED, ex.getErrorCode());
    }

    @Test
    @DisplayName("storeImage rejects unsupported SVG format")
    void storeImage_SvgExtension_ThrowsFileTypeNotAllowed() {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "avatar.svg",
                "image/svg+xml",
                "<svg></svg>".getBytes()
        );

        AppException ex = assertThrows(AppException.class, () -> fileStorageService.storeImage(file, 1L));
        assertEquals(ErrorCode.FILE_TYPE_NOT_ALLOWED, ex.getErrorCode());
    }
}
