package com.aistudy.assistant.schedule.integration;

import java.time.Instant;
import java.util.List;

/**
 * Google OAuth2 and Google Calendar v3 REST client.
 * Supports read-only calendar synchronization for all users and controlled Google Meet
 * creation/update/cancellation for teacher-managed class events (always outside DB transactions).
 */
public interface GoogleCalendarClient {

    String READONLY_SCOPE = "https://www.googleapis.com/auth/calendar.readonly";
    String EVENTS_WRITE_SCOPE = "https://www.googleapis.com/auth/calendar.events";

    String buildAuthorizeUrl(String state);

    String buildAuthorizeUrl(String state, List<String> scopes);

    GoogleTokenResponse exchangeAuthorizationCode(String code);

    String refreshAccessToken(String refreshToken);

    String fetchAccountEmail(String accessToken);

    List<GoogleCalendarEventItem> fetchPrimaryEvents(String accessToken, Instant timeMin, Instant timeMax);

    GoogleCreatedEventResult createMeetEvent(String accessToken, GoogleMeetEventRequest request);

    void updateCalendarEvent(String accessToken, String externalId, GoogleMeetEventRequest request);

    void deleteCalendarEvent(String accessToken, String externalId);
}
