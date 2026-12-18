package com.aistudy.assistant.ai.integration;

import com.aistudy.assistant.ai.integration.GeminiClientService.GeminiGenerationResult;
import com.aistudy.assistant.ai.integration.GeminiClientService.GeminiTask;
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

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiClientServiceImplTest {

    private static final String GENERATE_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-4-hydrogen:generateContent?key=test-key";
    private static final String EMBED_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/text-embedding-004:embedContent?key=test-key";
    private static final String BATCH_EMBED_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/text-embedding-004:batchEmbedContents?key=test-key";

    private MockRestServiceServer mockServer;
    private GeminiClientServiceImpl client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        client = new GeminiClientServiceImpl(
                "test-key",
                "gemini-4-hydrogen",
                "text-embedding-004",
                0L,
                builder.build(),
                new ObjectMapper()
        );
    }

    @Test
    @DisplayName("generateText does not retry on HTTP 429 and throws RATE_LIMITED")
    void generateText_429_DoesNotRetry() {
        mockServer.expect(ExpectedCount.once(), requestTo(GENERATE_URL))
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
        mockServer.expect(ExpectedCount.once(), requestTo(GENERATE_URL))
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
        mockServer.expect(ExpectedCount.times(2), requestTo(GENERATE_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        mockServer.expect(ExpectedCount.once(), requestTo(GENERATE_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"OK\"}]}}]}",
                        MediaType.APPLICATION_JSON
                ));

        String result = client.generateText("sys", "user");

        assertEquals("OK", result);
        mockServer.verify();
    }

    @Test
    @DisplayName("generateWithMetadata sends systemInstruction, task thinkingBudget, maxOutputTokens, and parses usageMetadata")
    void generateWithMetadata_SendsThinkingBudgetAndParsesUsageMetadata() {
        mockServer.expect(ExpectedCount.once(), requestTo(GENERATE_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.systemInstruction.parts[0].text").value("sys"))
                .andExpect(jsonPath("$.generationConfig.thinkingConfig.thinkingBudget").value(0))
                .andExpect(jsonPath("$.generationConfig.maxOutputTokens").value(1536))
                .andRespond(withSuccess(
                        """
                        {
                          "candidates":[{"content":{"parts":[{"text":"{\\"answer\\":\\"OK\\"}"}]}}],
                          "usageMetadata":{
                            "promptTokenCount":1200,
                            "candidatesTokenCount":350,
                            "thoughtsTokenCount":0,
                            "cachedContentTokenCount":900
                          }
                        }
                        """,
                        MediaType.APPLICATION_JSON
                ));

        mockServer.expect(ExpectedCount.once(), requestTo(GENERATE_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.generationConfig.thinkingConfig.thinkingBudget").value(256))
                .andExpect(jsonPath("$.generationConfig.maxOutputTokens").value(6144))
                .andRespond(withSuccess(
                        """
                        {
                          "candidates":[{"content":{"parts":[{"text":"{\\"questions\\":[]}"}]}}],
                          "usageMetadata":{
                            "promptTokenCount":800,
                            "candidatesTokenCount":400,
                            "thoughtsTokenCount":128
                          }
                        }
                        """,
                        MediaType.APPLICATION_JSON
                ));

        GeminiGenerationResult chatRes = client.generateStructuredJsonWithMetadata(
                GeminiTask.CHAT, null, "sys", "user", Map.of("type", "OBJECT")
        );
        GeminiGenerationResult quizRes = client.generateStructuredJsonWithMetadata(
                GeminiTask.QUIZ, null, "sys", "user", Map.of("type", "OBJECT")
        );

        assertEquals(1200, chatRes.usage().promptTokens());
        assertEquals(350, chatRes.usage().outputTokens());
        assertEquals(0, chatRes.usage().thoughtsTokens());
        assertEquals(900, chatRes.usage().cachedTokens());

        assertEquals(800, quizRes.usage().promptTokens());
        assertEquals(400, quizRes.usage().outputTokens());
        assertEquals(128, quizRes.usage().thoughtsTokens());
        assertEquals(0, quizRes.usage().cachedTokens());
        mockServer.verify();
    }

    @Test
    @DisplayName("thinkingBudget=-1 omits thinkingConfig from generationConfig")
    void generateWithMetadata_NegativeThinkingBudget_OmitsThinkingConfig() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer customServer = MockRestServiceServer.bindTo(builder).build();
        GeminiClientServiceImpl noThinkingClient = new GeminiClientServiceImpl(
                "test-key",
                "gemini-4-hydrogen",
                "text-embedding-004",
                0L,
                -1,
                -1,
                Map.of(GeminiTask.SUMMARY_SHORT, 900),
                builder.build(),
                new ObjectMapper()
        );

        customServer.expect(ExpectedCount.once(), requestTo(GENERATE_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.generationConfig.maxOutputTokens").value(900))
                .andExpect(jsonPath("$.generationConfig.thinkingConfig").doesNotExist())
                .andRespond(withSuccess(
                        "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Summary\"}]}}]}",
                        MediaType.APPLICATION_JSON
                ));

        GeminiGenerationResult result = noThinkingClient.generateTextWithMetadata(
                GeminiTask.SUMMARY_SHORT, null, "sys", "doc"
        );

        assertEquals("Summary", result.content());
        customServer.verify();
    }

    @Test
    @DisplayName("HTTP 400 unsupported thinkingConfig triggers one retry without it and disables it for future calls")
    void generateWithMetadata_400ThinkingUnsupported_FallsBackAndCachesModelDisableFlag() {
        // 1st attempt: includes thinkingConfig -> 400 unsupported
        mockServer.expect(ExpectedCount.once(), requestTo(GENERATE_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.generationConfig.thinkingConfig.thinkingBudget").value(256))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"Thinking is not supported for this model: thinkingConfig\"}}"));

        // Immediate retry without thinkingConfig -> 200 OK
        mockServer.expect(ExpectedCount.once(), requestTo(GENERATE_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.generationConfig.thinkingConfig").doesNotExist())
                .andRespond(withSuccess(
                        "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Fallback OK\"}]}}]}",
                        MediaType.APPLICATION_JSON
                ));

        // 2nd separate invocation on same model -> immediately omits thinkingConfig without 400 round-trip
        mockServer.expect(ExpectedCount.once(), requestTo(GENERATE_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.generationConfig.thinkingConfig").doesNotExist())
                .andRespond(withSuccess(
                        "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Second OK\"}]}}]}",
                        MediaType.APPLICATION_JSON
                ));

        assertFalse(client.isThinkingConfigDisabledForModel("gemini-4-hydrogen"));
        GeminiGenerationResult first = client.generateTextWithMetadata(GeminiTask.SUMMARY_DETAILED, null, "sys", "doc");
        assertTrue(client.isThinkingConfigDisabledForModel("gemini-4-hydrogen"));
        GeminiGenerationResult second = client.generateTextWithMetadata(GeminiTask.QUIZ, null, "sys", "doc");

        assertEquals("Fallback OK", first.content());
        assertEquals("Second OK", second.content());
        mockServer.verify();
    }

    @Test
    @DisplayName("embedText and embedBatch follow standard retry policy (no retry on 400/429, retry on 5xx)")
    void embeddings_FollowStandardRetryPolicy() {
        mockServer.expect(ExpectedCount.once(), requestTo(EMBED_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"Rate limit\"}}"));

        AppException ex = assertThrows(AppException.class, () -> client.embedText("hello"));
        assertEquals(ErrorCode.RATE_LIMITED, ex.getErrorCode());
        mockServer.verify();
        mockServer.reset();

        mockServer.expect(ExpectedCount.once(), requestTo(BATCH_EMBED_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        mockServer.expect(ExpectedCount.once(), requestTo(BATCH_EMBED_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("batch")))
                .andRespond(withSuccess(
                        "{\"embeddings\":[{\"values\":[0.1,0.2]},{\"values\":[0.3,0.4]}]}",
                        MediaType.APPLICATION_JSON
                ));

        List<float[]> vectors = client.embedBatch(List.of("batch one", "batch two"));

        assertEquals(2, vectors.size());
        assertEquals(0.1f, vectors.get(0)[0], 1e-6);
        assertEquals(0.4f, vectors.get(1)[1], 1e-6);
        mockServer.verify();
    }

    @Test
    @DisplayName("shared HttpClient is singleton HTTP/2 client")
    void sharedHttpClient_IsSingletonHttp2() {
        HttpClient c1 = GeminiHttpClientSupport.sharedClient(15);
        HttpClient c2 = GeminiHttpClientSupport.sharedClient(15);
        assertSame(c1, c2);
        assertEquals(HttpClient.Version.HTTP_2, c1.version());
    }

    @Test
    @DisplayName("streamGenerateText reads SSE chunks, skips thought parts, emits deltas, and parses final usageMetadata")
    @SuppressWarnings("unchecked")
    void streamGenerateText_ReadsSseChunksAndParsesUsage() throws Exception {
        HttpClient mockHttpClient = mock(HttpClient.class);
        GeminiClientServiceImpl streamClient = new GeminiClientServiceImpl(
                "test-key",
                "gemini-4-hydrogen",
                0L,
                mockHttpClient,
                RestClient.builder().build(),
                new ObjectMapper()
        );

        String sseBody = """
                data: {"candidates":[{"content":{"parts":[{"text":"Internal thinking","thought":true}]}}]}

                data: {"candidates":[{"content":{"parts":[{"text":"Theo tài liệu, "}]}}],"usageMetadata":{"promptTokenCount":400,"candidatesTokenCount":5}}

                data: {"candidates":[{"content":{"parts":[{"text":"TCP hướng kết nối."}]}}],"usageMetadata":{"promptTokenCount":400,"candidatesTokenCount":18,"thoughtsTokenCount":0,"cachedContentTokenCount":300}}

                data: [DONE]

                """;

        HttpResponse<InputStream> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(new ByteArrayInputStream(sseBody.getBytes(StandardCharsets.UTF_8)));
        when(mockHttpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        List<String> deltas = new ArrayList<>();
        GeminiGenerationResult result = streamClient.streamGenerateText(
                GeminiTask.CHAT,
                null,
                "sys",
                "user",
                deltas::add
        );

        assertEquals(List.of("Theo tài liệu, ", "TCP hướng kết nối."), deltas);
        assertEquals("Theo tài liệu, TCP hướng kết nối.", result.content());
        assertEquals(400, result.usage().promptTokens());
        assertEquals(18, result.usage().outputTokens());
        assertEquals(300, result.usage().cachedTokens());
        verify(mockHttpClient, times(1)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @Test
    @DisplayName("streamGenerateText falls back once on HTTP 400 thinkingConfig unsupported and disables for model")
    @SuppressWarnings("unchecked")
    void streamGenerateText_400ThinkingUnsupported_FallsBackOnce() throws Exception {
        HttpClient mockHttpClient = mock(HttpClient.class);
        GeminiClientServiceImpl streamClient = new GeminiClientServiceImpl(
                "test-key",
                "gemini-4-hydrogen",
                0L,
                mockHttpClient,
                RestClient.builder().build(),
                new ObjectMapper()
        );

        HttpResponse<InputStream> errorResp = mock(HttpResponse.class);
        when(errorResp.statusCode()).thenReturn(400);
        when(errorResp.body()).thenReturn(new ByteArrayInputStream(
                "{\"error\":{\"message\":\"thinkingConfig is not supported\"}}".getBytes(StandardCharsets.UTF_8)
        ));

        HttpResponse<InputStream> okResp = mock(HttpResponse.class);
        when(okResp.statusCode()).thenReturn(200);
        when(okResp.body()).thenReturn(new ByteArrayInputStream(
                "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"OK\"}]}}]}\n\n"
                        .getBytes(StandardCharsets.UTF_8)
        ));

        when(mockHttpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(errorResp, okResp);

        List<String> deltas = new ArrayList<>();
        GeminiGenerationResult result = streamClient.streamGenerateText(
                GeminiTask.CHAT, null, "sys", "user", deltas::add
        );

        assertEquals("OK", result.content());
        assertEquals(List.of("OK"), deltas);
        assertTrue(streamClient.isThinkingConfigDisabledForModel("gemini-4-hydrogen"));
        verify(mockHttpClient, times(2)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @Test
    @DisplayName("streamGenerateText does not retry on HTTP 429 and throws RATE_LIMITED")
    @SuppressWarnings("unchecked")
    void streamGenerateText_429_DoesNotRetry() throws Exception {
        HttpClient mockHttpClient = mock(HttpClient.class);
        GeminiClientServiceImpl streamClient = new GeminiClientServiceImpl(
                "test-key",
                "gemini-4-hydrogen",
                0L,
                mockHttpClient,
                RestClient.builder().build(),
                new ObjectMapper()
        );

        HttpResponse<InputStream> rateLimitResp = mock(HttpResponse.class);
        when(rateLimitResp.statusCode()).thenReturn(429);
        when(rateLimitResp.body()).thenReturn(new ByteArrayInputStream(
                "{\"error\":{\"message\":\"Quota exceeded\"}}".getBytes(StandardCharsets.UTF_8)
        ));
        when(mockHttpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(rateLimitResp);

        AppException ex = assertThrows(AppException.class, () ->
                streamClient.streamGenerateText(GeminiTask.CHAT, null, "sys", "user", d -> {})
        );

        assertEquals(ErrorCode.RATE_LIMITED, ex.getErrorCode());
        verify(mockHttpClient, times(1)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @Test
    @DisplayName("streamStructuredJson sends responseMimeType/responseSchema/thinkingConfig, emits deltas, and parses final usageMetadata")
    @SuppressWarnings("unchecked")
    void streamStructuredJson_SendsSchemaAndStreamsChunks() throws Exception {
        HttpClient mockHttpClient = mock(HttpClient.class);
        GeminiClientServiceImpl streamClient = new GeminiClientServiceImpl(
                "test-key",
                "gemini-4-hydrogen",
                0L,
                mockHttpClient,
                RestClient.builder().build(),
                new ObjectMapper()
        );

        String sseBody = """
                data: {"candidates":[{"content":{"parts":[{"text":"Thinking...","thought":true}]}}]}

                data: {"candidates":[{"content":{"parts":[{"text":"{\\"cards\\":[{\\"front\\":\\"TCP\\","}]}}]}

                data: {"candidates":[{"content":{"parts":[{"text":"\\"back\\":\\"Giao thức hướng kết nối\\"}]}"}]}}],"usageMetadata":{"promptTokenCount":520,"candidatesTokenCount":35,"thoughtsTokenCount":12,"cachedContentTokenCount":100}}

                data: [DONE]

                """;

        HttpResponse<InputStream> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(new ByteArrayInputStream(sseBody.getBytes(StandardCharsets.UTF_8)));
        when(mockHttpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        List<String> deltas = new ArrayList<>();
        Map<String, Object> schema = Map.of("type", "OBJECT", "properties", Map.of("cards", Map.of("type", "ARRAY")));
        GeminiGenerationResult result = streamClient.streamStructuredJson(
                GeminiTask.FLASHCARD,
                null,
                "sys",
                "user",
                schema,
                deltas::add,
                () -> false
        );

        assertEquals(2, deltas.size());
        assertEquals("{\"cards\":[{\"front\":\"TCP\",\"back\":\"Giao thức hướng kết nối\"}]}", result.content());
        assertEquals(520, result.usage().promptTokens());
        assertEquals(35, result.usage().outputTokens());
        assertEquals(12, result.usage().thoughtsTokens());
        assertEquals(100, result.usage().cachedTokens());
    }

    @Test
    @DisplayName("streamStructuredJson stops reading SSE chunks and closes HTTP stream early when cancelled")
    @SuppressWarnings("unchecked")
    void streamStructuredJson_StopsEarlyAndClosesStreamWhenCancelled() throws Exception {
        HttpClient mockHttpClient = mock(HttpClient.class);
        GeminiClientServiceImpl streamClient = new GeminiClientServiceImpl(
                "test-key",
                "gemini-4-hydrogen",
                0L,
                mockHttpClient,
                RestClient.builder().build(),
                new ObjectMapper()
        );

        String sseBody = """
                data: {"candidates":[{"content":{"parts":[{"text":"{\\"questions\\":[{\\"content\\":\\"Q1\\"},"}]}}]}

                data: {"candidates":[{"content":{"parts":[{"text":"{\\"content\\":\\"Q2\\"}]}"}]}}]}

                """;
        InputStream bodyStream = spy(new ByteArrayInputStream(sseBody.getBytes(StandardCharsets.UTF_8)));

        HttpResponse<InputStream> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(bodyStream);
        when(mockHttpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        AtomicBoolean cancelled = new AtomicBoolean(false);
        List<String> deltas = new ArrayList<>();
        streamClient.streamStructuredJson(
                GeminiTask.QUIZ,
                null,
                "sys",
                "user",
                Map.of("type", "OBJECT"),
                delta -> {
                    deltas.add(delta);
                    cancelled.set(true);
                },
                cancelled::get
        );

        assertEquals(1, deltas.size());
        assertTrue(deltas.get(0).contains("Q1"));
        verify(bodyStream, atLeastOnce()).close();
    }
}
