package com.aistudy.assistant.schedule.controller;

import com.aistudy.assistant.common.exception.GlobalExceptionHandler;
import com.aistudy.assistant.identity.security.CustomAccessDeniedHandler;
import com.aistudy.assistant.identity.security.CustomUserDetailsService;
import com.aistudy.assistant.identity.security.JwtAuthenticationEntryPoint;
import com.aistudy.assistant.identity.security.JwtTokenProvider;
import com.aistudy.assistant.identity.security.SecurityConfig;
import com.aistudy.assistant.schedule.dto.GoogleAuthorizeResponse;
import com.aistudy.assistant.schedule.dto.GoogleConnectionResponse;
import com.aistudy.assistant.schedule.integration.GoogleCalendarClient;
import com.aistudy.assistant.schedule.service.GoogleIntegrationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = GoogleIntegrationController.class)
@Import({
        SecurityConfig.class,
        GlobalExceptionHandler.class,
        CustomAccessDeniedHandler.class,
        JwtAuthenticationEntryPoint.class
})
class GoogleIntegrationControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private GoogleIntegrationService googleIntegrationService;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @MockBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    @DisplayName("GET /api/v1/integrations/google/status requires authentication")
    void getStatus_Unauthenticated_Returns401() throws Exception {
        mockMvc.perform(get("/api/v1/integrations/google/status"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "TEACHER")
    @DisplayName("GET /api/v1/integrations/google/status returns connection and canCreateGoogleMeet flags")
    void getStatus_Authenticated_ReturnsConnectionPayload() throws Exception {
        when(googleIntegrationService.getConnectionStatus()).thenReturn(new GoogleConnectionResponse(
                "GOOGLE",
                true,
                "gv@actvn.edu.vn",
                true,
                List.of(GoogleCalendarClient.READONLY_SCOPE, GoogleCalendarClient.EVENTS_WRITE_SCOPE),
                Instant.parse("2026-12-13T08:00:00Z"),
                Instant.parse("2026-12-13T09:00:00Z")
        ));

        mockMvc.perform(get("/api/v1/integrations/google/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.provider").value("GOOGLE"))
                .andExpect(jsonPath("$.data.connected").value(true))
                .andExpect(jsonPath("$.data.googleEmail").value("gv@actvn.edu.vn"))
                .andExpect(jsonPath("$.data.canCreateGoogleMeet").value(true));
    }

    @Test
    @WithMockUser(roles = "TEACHER")
    @DisplayName("GET /api/v1/integrations/google/authorize?mode=meet passes mode param cleanly")
    void authorize_MeetMode_ReturnsAuthorizeUrlAndScopes() throws Exception {
        when(googleIntegrationService.authorize("meet", null)).thenReturn(new GoogleAuthorizeResponse(
                "https://accounts.google.com/o/oauth2/v2/auth?scope=calendar.events",
                List.of(GoogleCalendarClient.READONLY_SCOPE, GoogleCalendarClient.EVENTS_WRITE_SCOPE)
        ));

        mockMvc.perform(get("/api/v1/integrations/google/authorize").param("mode", "meet"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.authorizeUrl").value("https://accounts.google.com/o/oauth2/v2/auth?scope=calendar.events"))
                .andExpect(jsonPath("$.data.scopes[1]").value(GoogleCalendarClient.EVENTS_WRITE_SCOPE));
    }
}
