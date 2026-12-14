package com.aistudy.assistant.schedule.controller;

import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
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
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = GoogleIntegrationController.class)
@Import({
        SecurityConfig.class,
        GlobalExceptionHandler.class,
        CustomAccessDeniedHandler.class,
        JwtAuthenticationEntryPoint.class,
        GoogleOAuthCallbackHtmlRenderer.class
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

    @Test
    @DisplayName("GET /callback with Accept: application/json preserves V2 JSON ApiResponse")
    void callback_AcceptJson_ReturnsJsonApiResponse() throws Exception {
        when(googleIntegrationService.handleCallback("auth-code-1", "state-1")).thenReturn(new GoogleConnectionResponse(
                "GOOGLE",
                true,
                "gv@actvn.edu.vn",
                true,
                List.of(GoogleCalendarClient.READONLY_SCOPE, GoogleCalendarClient.EVENTS_WRITE_SCOPE),
                Instant.parse("2026-12-13T08:00:00Z"),
                null
        ));

        mockMvc.perform(get("/api/v1/integrations/google/callback")
                        .param("code", "auth-code-1")
                        .param("state", "state-1")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.connected").value(true))
                .andExpect(jsonPath("$.data.googleEmail").value("gv@actvn.edu.vn"))
                .andExpect(jsonPath("$.data.canCreateGoogleMeet").value(true));
    }

    @Test
    @DisplayName("GET /callback with format=json overrides browser Accept: text/html and returns JSON")
    void callback_FormatJsonOverridesHtmlAccept_ReturnsJson() throws Exception {
        when(googleIntegrationService.handleCallback("auth-code-2", "state-2")).thenReturn(new GoogleConnectionResponse(
                "GOOGLE",
                true,
                "sv@actvn.edu.vn",
                false,
                List.of(GoogleCalendarClient.READONLY_SCOPE),
                Instant.parse("2026-12-13T08:00:00Z"),
                null
        ));

        mockMvc.perform(get("/api/v1/integrations/google/callback")
                        .param("code", "auth-code-2")
                        .param("state", "state-2")
                        .param("format", "json")
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.googleEmail").value("sv@actvn.edu.vn"));
    }

    @Test
    @DisplayName("GET /callback with Accept: text/html returns escaped HTML page without raw scope URLs or secrets")
    void callback_AcceptHtmlSuccess_ReturnsSanitizedVietnameseHtml() throws Exception {
        when(googleIntegrationService.handleCallback("secret-code-999", "secret-state-888"))
                .thenReturn(new GoogleConnectionResponse(
                        "GOOGLE",
                        true,
                        "<script>xss</script>@actvn.edu.vn",
                        true,
                        List.of(GoogleCalendarClient.READONLY_SCOPE, GoogleCalendarClient.EVENTS_WRITE_SCOPE),
                        Instant.parse("2026-12-13T08:00:00Z"),
                        null
                ));

        mockMvc.perform(get("/api/v1/integrations/google/callback")
                        .param("code", "secret-code-999")
                        .param("state", "secret-state-888")
                        .accept(MediaType.TEXT_HTML, MediaType.APPLICATION_XHTML_XML))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/html;charset=UTF-8"))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(content().string(containsString("Kết nối Google thành công")))
                .andExpect(content().string(containsString("&lt;script&gt;xss&lt;/script&gt;@actvn.edu.vn")))
                .andExpect(content().string(containsString("Đồng bộ xem lịch Google Calendar")))
                .andExpect(content().string(containsString("Tự động tạo link Google Meet cho sự kiện lớp")))
                .andExpect(content().string(containsString("window.history.replaceState")))
                .andExpect(content().string(not(containsString("<script>xss</script>"))))
                .andExpect(content().string(not(containsString("https://www.googleapis.com/auth/"))))
                .andExpect(content().string(not(containsString("secret-code-999"))))
                .andExpect(content().string(not(containsString("secret-state-888"))));
    }

    @Test
    @DisplayName("GET /callback with Accept: text/html and error=access_denied renders friendly cancel HTML page")
    void callback_AcceptHtmlAccessDenied_ReturnsCancelledHtmlPage() throws Exception {
        mockMvc.perform(get("/api/v1/integrations/google/callback")
                        .param("error", "access_denied")
                        .param("state", "state-cancel")
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/html;charset=UTF-8"))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(content().string(containsString("Bạn đã hủy kết nối Google")))
                .andExpect(content().string(containsString("Đóng cửa sổ này")))
                .andExpect(content().string(not(containsString("state-cancel"))));

        verifyNoInteractions(googleIntegrationService);
    }

    @Test
    @DisplayName("GET /callback with Accept: text/html when policy rejects personal email renders friendly 403 HTML page")
    void callback_AcceptHtmlForbidden_ReturnsFriendlyErrorHtmlPage() throws Exception {
        when(googleIntegrationService.handleCallback("code-403", "state-403"))
                .thenThrow(new AppException(
                        ErrorCode.FORBIDDEN,
                        "Tài khoản cá nhân chưa được phép đồng bộ Google Calendar. Vui lòng sử dụng email tổ chức (@actvn.edu.vn) hoặc liên hệ quản trị viên."
                ));

        mockMvc.perform(get("/api/v1/integrations/google/callback")
                        .param("code", "code-403")
                        .param("state", "state-403")
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType("text/html;charset=UTF-8"))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(content().string(containsString("Không thể hoàn tất kết nối Google")))
                .andExpect(content().string(containsString("@actvn.edu.vn")))
                .andExpect(content().string(not(containsString("AppException"))))
                .andExpect(content().string(not(containsString("code-403"))))
                .andExpect(content().string(not(containsString("state-403"))));
    }
}
