package com.aistudy.assistant.learning.controller;

import com.aistudy.assistant.common.dto.ApiResponse;
import com.aistudy.assistant.identity.security.SecurityUtils;
import com.aistudy.assistant.learning.dto.ImageUploadResponse;
import com.aistudy.assistant.learning.service.FileStorageService;
import com.aistudy.assistant.learning.service.FileStorageService.StoredFile;
import com.aistudy.assistant.learning.service.FileStorageService.StoredImageResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * REST endpoints for uploading and serving validated image assets (avatars, classroom covers).
 */
@RestController
@RequestMapping("/api/v1/uploads")
@RequiredArgsConstructor
@Tag(name = "Uploads V2", description = "Tải lên và hiển thị ảnh đại diện người dùng, lớp học")
public class UploadController {

    private final FileStorageService fileStorageService;

    @PostMapping(value = "/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @SecurityRequirement(name = "BearerAuth")
    @Operation(summary = "Tải lên tệp ảnh (PNG, JPG, JPEG, WEBP, tối đa 5MB)")
    public ResponseEntity<ApiResponse<ImageUploadResponse>> uploadImage(
            @RequestPart("file") MultipartFile file) {
        Long currentUserId = SecurityUtils.currentUserId();
        StoredFile stored = fileStorageService.storeImage(file, currentUserId);
        String storedFileName = Path.of(stored.relativeStoredPath()).getFileName().toString();
        String publicUrl = "/api/v1/uploads/images/" + currentUserId + "/" + storedFileName;

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.success(new ImageUploadResponse(
                        publicUrl,
                        stored.sanitizedOriginalName(),
                        stored.mimeType(),
                        stored.sizeBytes()
                )));
    }

    @GetMapping("/images/{userId}/{fileName:.+}")
    @Operation(summary = "Tải và hiển thị tệp ảnh đã lưu")
    public ResponseEntity<Resource> getImage(
            @PathVariable Long userId,
            @PathVariable String fileName) {
        StoredImageResource image = fileStorageService.loadImageAsResource(userId, fileName);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.mimeType()))
                .cacheControl(CacheControl.maxAge(30, TimeUnit.DAYS).cachePublic())
                .header("X-Content-Type-Options", "nosniff")
                .body(image.resource());
    }
}
