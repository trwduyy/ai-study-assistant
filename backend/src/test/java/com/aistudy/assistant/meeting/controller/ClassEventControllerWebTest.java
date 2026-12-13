package com.aistudy.assistant.meeting.controller;

import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.common.exception.GlobalExceptionHandler;
import com.aistudy.assistant.identity.security.CustomAccessDeniedHandler;
import com.aistudy.assistant.identity.security.CustomUserDetailsService;
import com.aistudy.assistant.identity.security.JwtAuthenticationEntryPoint;
import com.aistudy.assistant.identity.security.JwtTokenProvider;
import com.aistudy.assistant.identity.security.SecurityConfig;
import com.aistudy.assistant.meeting.dto.ClassEventResponse;
import com.aistudy.assistant.meeting.dto.CreateClassEventRequest;
import com.aistudy.assistant.meeting.service.ClassEventService;
import com.aistudy.assistant.schedule.entity.EventSource;
import com.aistudy.assistant.schedule.entity.EventStatus;
import com.aistudy.assistant.schedule.entity.EventType;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ClassEventController.class)
@Import({
        SecurityConfig.class,
        GlobalExceptionHandler.class,
        CustomAccessDeniedHandler.class,
        JwtAuthenticationEntryPoint.class
})
class ClassEventControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ClassEventService classEventService;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @MockBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    @WithMockUser(roles = "TEACHER")
    @DisplayName("POST /api/v1/classes/{id}/events forwards Idempotency-Key and returns googleMeetGenerated")
    void createClassEvent_AutoCreateGoogleMeet_Returns201AndGeneratedFlag() throws Exception {
        ClassEventResponse response = new ClassEventResponse(
                501L,
                2L,
                10L,
                "Lập trình Mạng",
                EventType.MEETING,
                "Họp lớp tuần 10",
                null,
                Instant.parse("2026-12-15T02:00:00Z"),
                Instant.parse("2026-12-15T03:30:00Z"),
                "Asia/Ho_Chi_Minh",
                EventStatus.UPCOMING,
                "https://meet.google.com/new-abc-xyz",
                EventSource.MANUAL,
                0,
                Instant.parse("2026-12-13T10:00:00Z"),
                Instant.parse("2026-12-13T10:00:00Z"),
                true
        );

        when(classEventService.createClassEvent(eq(10L), any(CreateClassEventRequest.class), eq("req-uuid-1")))
                .thenReturn(response);

        mockMvc.perform(post("/api/v1/classes/10/events")
                        .header("Idempotency-Key", "req-uuid-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "type": "MEETING",
                                  "title": "Họp lớp tuần 10",
                                  "startAt": "2026-12-15T02:00:00Z",
                                  "endAt": "2026-12-15T03:30:00Z",
                                  "timezone": "Asia/Ho_Chi_Minh",
                                  "autoCreateGoogleMeet": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.meetingUrl").value("https://meet.google.com/new-abc-xyz"))
                .andExpect(jsonPath("$.data.googleMeetGenerated").value(true));
    }

    @Test
    @WithMockUser(roles = "TEACHER")
    @DisplayName("POST /api/v1/classes/{id}/events maps GOOGLE_MEET_PERMISSION_REQUIRED to 422")
    void createClassEvent_MeetPermissionRequired_Returns422() throws Exception {
        when(classEventService.createClassEvent(eq(10L), any(CreateClassEventRequest.class), eq(null)))
                .thenThrow(new AppException(ErrorCode.GOOGLE_MEET_PERMISSION_REQUIRED));

        mockMvc.perform(post("/api/v1/classes/10/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "type": "MEETING",
                                  "title": "Họp lớp tuần 10",
                                  "startAt": "2026-12-15T02:00:00Z",
                                  "endAt": "2026-12-15T03:30:00Z",
                                  "timezone": "Asia/Ho_Chi_Minh",
                                  "autoCreateGoogleMeet": true
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("GOOGLE_MEET_PERMISSION_REQUIRED"));
    }

    @Test
    @WithMockUser(roles = "STUDENT")
    @DisplayName("POST /api/v1/classes/{id}/events by STUDENT returns 403 FORBIDDEN")
    void createClassEvent_Student_Returns403Forbidden() throws Exception {
        when(classEventService.createClassEvent(eq(10L), any(CreateClassEventRequest.class), eq(null)))
                .thenThrow(new AppException(ErrorCode.FORBIDDEN));

        mockMvc.perform(post("/api/v1/classes/10/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "type": "MEETING",
                                  "title": "Sinh viên tạo trái phép",
                                  "startAt": "2026-12-15T02:00:00Z",
                                  "endAt": "2026-12-15T03:30:00Z"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }
}
