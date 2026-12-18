package com.aistudy.assistant.schedule.integration;

import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Shared helpers for normalizing, parsing, and inspecting granted Google OAuth2 scopes.
 */
public final class GoogleScopeUtils {

    public static final String FULL_CALENDAR_SCOPE = "https://www.googleapis.com/auth/calendar";
    private static final int MAX_SCOPES_COLUMN_LENGTH = 500;

    private GoogleScopeUtils() {
    }

    public static List<String> parseScopes(String rawScopes) {
        if (!StringUtils.hasText(rawScopes)) {
            return List.of();
        }
        Set<String> unique = new LinkedHashSet<>();
        Arrays.stream(rawScopes.trim().split("\\s+"))
                .filter(StringUtils::hasText)
                .forEach(unique::add);
        return List.copyOf(unique);
    }

    public static boolean hasMeetWriteScope(String rawScopes) {
        List<String> scopes = parseScopes(rawScopes);
        return scopes.contains(GoogleCalendarClient.EVENTS_WRITE_SCOPE)
                || scopes.contains(FULL_CALENDAR_SCOPE);
    }

    /**
     * Normalizes the scope string returned by Google OAuth token response so {@code external_accounts.scopes}
     * faithfully mirrors the exact permissions currently active on Google.
     */
    public static String normalizeGrantedScopes(String incomingScopes, String existingScopes, String fallbackScope) {
        List<String> parsed = parseScopes(incomingScopes);
        if (parsed.isEmpty()) {
            parsed = parseScopes(existingScopes);
        }
        if (parsed.isEmpty() && StringUtils.hasText(fallbackScope)) {
            parsed = List.of(fallbackScope.trim());
        }
        String joined = String.join(" ", parsed);
        return joined.length() > MAX_SCOPES_COLUMN_LENGTH
                ? joined.substring(0, MAX_SCOPES_COLUMN_LENGTH)
                : joined;
    }
}
