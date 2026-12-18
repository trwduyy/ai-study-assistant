package com.aistudy.assistant.ai.controller;

import com.aistudy.assistant.ai.dto.AiChatAnswerResponse;
import com.aistudy.assistant.ai.dto.AiSourceCitationResponse;
import com.aistudy.assistant.ai.service.AiChatService;
import com.aistudy.assistant.ai.service.AiFeedbackService;
import com.aistudy.assistant.ai.service.AiJobService;
import com.aistudy.assistant.ai.worker.AiJobTxService;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AiController.class)
@Import({
        SecurityConfig.class,
        GlobalExceptionHandler.class,
        CustomAccessDeniedHandler.class,
        JwtAuthenticationEntryPoint.class
})
class AiControllerStreamTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AiJobService aiJobService;
    @MockBean
    private AiJobTxService aiJobTxService;
    @MockBean
    private AiChatService aiChatService;
    @MockBean
    private AiFeedbackService aiFeedbackService;
    @MockBean
    private JwtTokenProvider jwtTokenProvider;
    @MockBean
    private CustomUserDetailsService customUserDetailsService;
    @MockBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    @DisplayName("POST /api/v1/ai/chats/{chatId}/messages/stream requires authentication")
    void streamMessage_Unauthenticated_Returns401() throws Exception {
        mockMvc.perform(post("/api/v1/ai/chats/501/messages/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"TCP là gì?\",\"materialIds\":[401]}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/v1/ai/chats/{chatId}/messages/stream returns 429 JSON when daily quota is exceeded")
    void streamMessage_QuotaExceeded_Returns429() throws Exception {
        UserPrincipal principal = createStudentPrincipal();
        when(aiChatService.streamMessage(eq(501L), any()))
                .thenThrow(new AppException(ErrorCode.AI_QUOTA_EXCEEDED, "Hết hạn mức AI hôm nay.", 3600L));

        mockMvc.perform(post("/api/v1/ai/chats/501/messages/stream")
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"TCP là gì?\",\"materialIds\":[401]}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("AI_QUOTA_EXCEEDED"));
    }

    @Test
    @DisplayName("POST /api/v1/ai/chats/{chatId}/messages/stream streams SSE events and completes async dispatch")
    void streamMessage_Authenticated_StreamsSseEvents() throws Exception {
        UserPrincipal principal = createStudentPrincipal();
        SseEmitter emitter = new SseEmitter(10_000L);
        emitter.send(SseEmitter.event()
                .name("sources")
                .data(Map.of("grounded", true, "sources", List.of()), MediaType.APPLICATION_JSON));
        emitter.send(SseEmitter.event()
                .name("delta")
                .data(Map.of("text", "TCP là giao thức "), MediaType.APPLICATION_JSON));
        emitter.send(SseEmitter.event()
                .name("done")
                .data(new AiChatAnswerResponse(
                        8001L,
                        "TCP là giao thức hướng kết nối.",
                        true,
                        List.of(new AiSourceCitationResponse(401L, "Mang.pdf", 14, 884L)),
                        null,
                        "gemini-4-hydrogen",
                        "grounded-chat-v2.0",
                        Instant.now()
                ), MediaType.APPLICATION_JSON));
        emitter.complete();

        when(aiChatService.streamMessage(eq(501L), any())).thenReturn(emitter);

        MvcResult mvcResult = mockMvc.perform(post("/api/v1/ai/chats/501/messages/stream")
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"TCP là gì?\",\"materialIds\":[401]}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(content().string(containsString("event:sources")))
                .andExpect(content().string(containsString("event:delta")))
                .andExpect(content().string(containsString("event:done")))
                .andExpect(content().string(containsString("8001")));
    }

    private UserPrincipal createStudentPrincipal() {
        User student = User.builder()
                .id(10L)
                .email("student@aistudy.local")
                .passwordHash("hash")
                .fullName("Sinh Viên")
                .role(UserRole.STUDENT)
                .status(UserStatus.ACTIVE)
                .build();
        return UserPrincipal.create(student);
    }
}
