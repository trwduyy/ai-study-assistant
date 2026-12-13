package com.aistudy.assistant.classroom.controller;

import com.aistudy.assistant.classroom.dto.ClassroomResponse;
import com.aistudy.assistant.classroom.dto.CreateClassroomRequest;
import com.aistudy.assistant.classroom.entity.ClassRole;
import com.aistudy.assistant.classroom.entity.ClassroomStatus;
import com.aistudy.assistant.classroom.service.ClassroomService;
import com.aistudy.assistant.common.exception.GlobalExceptionHandler;
import com.aistudy.assistant.identity.security.CustomAccessDeniedHandler;
import com.aistudy.assistant.identity.security.CustomUserDetailsService;
import com.aistudy.assistant.identity.security.JwtAuthenticationEntryPoint;
import com.aistudy.assistant.identity.security.JwtTokenProvider;
import com.aistudy.assistant.identity.security.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ClassroomController.class)
@Import({
        SecurityConfig.class,
        GlobalExceptionHandler.class,
        CustomAccessDeniedHandler.class,
        JwtAuthenticationEntryPoint.class
})
class ClassroomControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ClassroomService classroomService;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @MockBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("ADMIN calling POST /api/v1/classes succeeds with 201 CREATED")
    void adminCreateClass_Returns201Created() throws Exception {
        ClassroomResponse response = ClassroomResponse.builder()
                .id(101L)
                .code("KMA7N9P4")
                .name("An toàn thông tin - K20A")
                .subject("An toàn mạng")
                .status(ClassroomStatus.OPEN)
                .ownerId(1L)
                .ownerName("TS. Trần Văn B")
                .myClassRole(null)
                .memberCount(1L)
                .version(0)
                .createdAt(Instant.parse("2026-12-13T10:00:00Z"))
                .updatedAt(Instant.parse("2026-12-13T10:00:00Z"))
                .build();

        when(classroomService.createClassroom(any(CreateClassroomRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/classes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"An toàn thông tin - K20A\",\"subject\":\"An toàn mạng\",\"ownerId\":1}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.code").value("KMA7N9P4"))
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andExpect(jsonPath("$.data.createdAt").value("2026-12-13T10:00:00Z"));
    }

    @Test
    @WithMockUser(roles = "TEACHER")
    @DisplayName("TEACHER calling POST /api/v1/classes succeeds with 201 CREATED")
    void teacherCreateClass_Returns201Created() throws Exception {
        ClassroomResponse response = ClassroomResponse.builder()
                .id(102L)
                .code("ABCD2345")
                .name("Mạng máy tính")
                .status(ClassroomStatus.OPEN)
                .ownerId(2L)
                .myClassRole(ClassRole.OWNER_TEACHER)
                .memberCount(1L)
                .version(0)
                .build();

        when(classroomService.createClassroom(any(CreateClassroomRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/classes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Mạng máy tính\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.code").value("ABCD2345"));
    }

    @Test
    @WithMockUser(roles = "STUDENT")
    @DisplayName("STUDENT calling POST /api/v1/classes is rejected with 403 FORBIDDEN")
    void studentCreateClass_Returns403Forbidden() throws Exception {
        mockMvc.perform(post("/api/v1/classes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Lớp trái phép\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }
}
