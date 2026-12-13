package com.aistudy.assistant.ai.integration;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared singleton {@link HttpClient} registry configured for HTTP/2 and persistent Keep-Alive connection pooling
 * across Gemini generation and embedding requests.
 */
public final class GeminiHttpClientSupport {

    private static final ConcurrentHashMap<Long, HttpClient> CLIENTS_BY_CONNECT_TIMEOUT_MS = new ConcurrentHashMap<>();

    private GeminiHttpClientSupport() {
    }

    /**
     * Returns a thread-safe singleton {@link HttpClient} with HTTP/2 multiplexing and Keep-Alive pooling.
     */
    public static HttpClient sharedClient(int connectTimeoutSeconds) {
        long timeoutMs = Duration.ofSeconds(Math.max(3, connectTimeoutSeconds)).toMillis();
        return CLIENTS_BY_CONNECT_TIMEOUT_MS.computeIfAbsent(timeoutMs, ms -> HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_2)
                .connectTimeout(Duration.ofMillis(ms))
                .build());
    }
}
