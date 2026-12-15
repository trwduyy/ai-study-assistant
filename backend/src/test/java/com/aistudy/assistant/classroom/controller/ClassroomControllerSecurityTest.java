package com.aistudy.assistant.classroom.controller;

import com.aistudy.assistant.classroom.dto.ClassMemberResponse;
import com.aistudy.assistant.classroom.dto.ClassroomResponse;
import com.aistudy.assistant.classroom.dto.CreateClassroomRequest;
import com.aistudy.assistant.classroom.entity.ClassMemberStatus;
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
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

    @Test
    @WithMockUser(roles = "STUDENT")
    @DisplayName("GET /api/v1/classes/{id}/members defaults to unsorted Pageable(size=20) and returns role-ordered payload with meta")
    void getMembers_DefaultPageableUnsortedAndPreservesResponseStructure() throws Exception {
        ClassMemberResponse owner = ClassMemberResponse.builder()
                .id(1L).classId(100L).userId(1L)
                .fullName("GV Phụ trách").email("owner@kma.edu.vn")
                .classRole(ClassRole.OWNER_TEACHER)
                .status(ClassMemberStatus.ACTIVE)
                .joinedAt(Instant.parse("2026-12-10T10:00:00Z"))
                .build();
        ClassMemberResponse student = ClassMemberResponse.builder()
                .id(2L).classId(100L).userId(2L)
                .fullName("SV A").email("sv@kma.edu.vn")
                .classRole(ClassRole.STUDENT)
                .status(ClassMemberStatus.ACTIVE)
                .joinedAt(Instant.parse("2026-12-09T10:00:00Z"))
                .build();

        when(classroomService.getMembers(eq(100L), isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(owner, student), PageRequest.of(0, 20), 2L));

        mockMvc.perform(get("/api/v1/classes/100/members"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].classRole").value("OWNER_TEACHER"))
                .andExpect(jsonPath("$.data[1].classRole").value("STUDENT"))
                .andExpect(jsonPath("$.meta.totalElements").value(2));

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(classroomService).getMembers(eq(100L), isNull(), pageableCaptor.capture());
        assertEquals(0, pageableCaptor.getValue().getPageNumber());
        assertEquals(20, pageableCaptor.getValue().getPageSize());
        assertTrue(pageableCaptor.getValue().getSort().isUnsorted());
    }
}
