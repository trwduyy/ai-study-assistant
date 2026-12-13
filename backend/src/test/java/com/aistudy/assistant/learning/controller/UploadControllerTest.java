package com.aistudy.assistant.learning.controller;

import com.aistudy.assistant.common.exception.GlobalExceptionHandler;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.entity.UserStatus;
import com.aistudy.assistant.identity.security.CustomAccessDeniedHandler;
import com.aistudy.assistant.identity.security.CustomUserDetailsService;
import com.aistudy.assistant.identity.security.JwtAuthenticationEntryPoint;
import com.aistudy.assistant.identity.security.JwtTokenProvider;
import com.aistudy.assistant.identity.security.SecurityConfig;
import com.aistudy.assistant.identity.security.UserPrincipal;
import com.aistudy.assistant.learning.service.FileStorageService;
import com.aistudy.assistant.learning.service.FileStorageService.StoredFile;
import com.aistudy.assistant.learning.service.FileStorageService.StoredImageResource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UploadController.class)
@Import({
        SecurityConfig.class,
        GlobalExceptionHandler.class,
        CustomAccessDeniedHandler.class,
        JwtAuthenticationEntryPoint.class
})
class UploadControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private FileStorageService fileStorageService;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @MockBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    @DisplayName("POST /api/v1/uploads/image requires authentication")
    void uploadImage_Unauthenticated_Returns401() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", new byte[]{1, 2, 3});

        mockMvc.perform(multipart("/api/v1/uploads/image").file(file))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("POST /api/v1/uploads/image returns 201 CREATED with public URL when authenticated")
    void uploadImage_Authenticated_Returns201WithUrl() throws Exception {
        User principalUser = User.builder()
                .id(15L)
                .email("sv@actvn.edu.vn")
                .fullName("Sinh Viên")
                .passwordHash("hash")
                .role(UserRole.STUDENT)
                .status(UserStatus.ACTIVE)
                .build();
        UserPrincipal principal = UserPrincipal.create(principalUser);

        MockMultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", new byte[]{1, 2, 3});
        StoredFile stored = new StoredFile(
                "avatar.png",
                "image/png",
                3L,
                "images/15/uuid-123_avatar.png",
                Path.of("uploads/images/15/uuid-123_avatar.png"),
                "abc"
        );
        when(fileStorageService.storeImage(any(), eq(15L))).thenReturn(stored);

        mockMvc.perform(multipart("/api/v1/uploads/image").file(file).with(user(principal)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.url").value("/api/v1/uploads/images/15/uuid-123_avatar.png"))
                .andExpect(jsonPath("$.data.fileName").value("avatar.png"))
                .andExpect(jsonPath("$.data.mimeType").value("image/png"));
    }

    @Test
    @DisplayName("GET /api/v1/uploads/images/{userId}/{fileName} serves image publicly with nosniff header")
    void getImage_Public_ReturnsImageResource() throws Exception {
        when(fileStorageService.loadImageAsResource(15L, "uuid-123_avatar.png"))
                .thenReturn(new StoredImageResource(new ByteArrayResource(new byte[]{1, 2, 3}), "image/png"));

        mockMvc.perform(get("/api/v1/uploads/images/15/uuid-123_avatar.png"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }
}
