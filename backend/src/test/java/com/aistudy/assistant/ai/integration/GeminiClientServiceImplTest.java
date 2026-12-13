package com.aistudy.assistant.ai.integration;

import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiClientServiceImplTest {

    private MockRestServiceServer mockServer;
    private GeminiClientServiceImpl client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        client = new GeminiClientServiceImpl(
                "test-key",
                "gemini-fast-test",
                "text-embedding-004",
                0L,
                builder.build(),
                new ObjectMapper()
        );
    }

    @Test
    @DisplayName("generateText does not retry on HTTP 429 and throws RATE_LIMITED")
    void generateText_429_DoesNotRetry() {
        mockServer.expect(ExpectedCount.once(),
                        requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-fast-test:generateContent?key=test-key"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"Quota exceeded\"}}"));

        AppException ex = assertThrows(AppException.class, () -> client.generateText("sys", "user"));

        assertEquals(ErrorCode.RATE_LIMITED, ex.getErrorCode());
        mockServer.verify();
    }

    @Test
    @DisplayName("generateText does not retry on HTTP 400 and throws AI_PROVIDER_ERROR")
    void generateText_400_DoesNotRetry() {
        mockServer.expect(ExpectedCount.once(),
                        requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-fast-test:generateContent?key=test-key"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"Bad request\"}}"));

        AppException ex = assertThrows(AppException.class, () -> client.generateText("sys", "user"));

        assertEquals(ErrorCode.AI_PROVIDER_ERROR, ex.getErrorCode());
        mockServer.verify();
    }

    @Test
    @DisplayName("generateText retries up to 2 times on 5xx and succeeds on third attempt")
    void generateText_503_RetriesAndSucceeds() {
        String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-fast-test:generateContent?key=test-key";
        mockServer.expect(ExpectedCount.times(2), requestTo(url))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        mockServer.expect(ExpectedCount.once(), requestTo(url))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"OK\"}]}}]}",
                        MediaType.APPLICATION_JSON
                ));

        String result = client.generateText("sys", "user");

        assertEquals("OK", result);
        mockServer.verify();
    }
}
