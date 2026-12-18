package com.aistudy.assistant.schedule.integration;

import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleCalendarClientImplTest {

    private MockRestServiceServer mockServer;
    private GoogleCalendarClientImpl client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        client = new GoogleCalendarClientImpl(
                "client-id-123",
                "client-secret-xyz",
                "http://localhost:8080/api/v1/integrations/google/callback",
                builder.build(),
                new ObjectMapper()
        );
    }

    @Test
    @DisplayName("buildAuthorizeUrl includes both readonly and events scopes when requested")
    void buildAuthorizeUrl_WithMeetScopes_ContainsEventsScope() {
        String url = client.buildAuthorizeUrl(
                "state-token",
                List.of(GoogleCalendarClient.READONLY_SCOPE, GoogleCalendarClient.EVENTS_WRITE_SCOPE)
        );

        assertTrue(url.contains("calendar.readonly"));
        assertTrue(url.contains("calendar.events"));
        assertTrue(url.contains("access_type=offline"));
        assertTrue(url.contains("prompt=consent"));
    }

    @Test
    @DisplayName("createMeetEvent posts conferenceDataVersion=1 and extracts hangoutLink + id")
    void createMeetEvent_ValidResponse_ExtractsMeetUrlAndExternalId() {
        mockServer.expect(requestTo("https://www.googleapis.com/calendar/v3/calendars/primary/events?conferenceDataVersion=1"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer ya29.test"))
                .andExpect(jsonPath("$.summary").value("Họp đồ án tuần 4"))
                .andExpect(jsonPath("$.conferenceData.createRequest.conferenceSolutionKey.type").value("hangoutsMeet"))
                .andRespond(withSuccess("""
                        {
                          "id": "gcal-meet-evt-001",
                          "hangoutLink": "https://meet.google.com/abc-defg-hij",
                          "htmlLink": "https://calendar.google.com/event?eid=1"
                        }
                        """, MediaType.APPLICATION_JSON));

        GoogleCreatedEventResult result = client.createMeetEvent(
                "ya29.test",
                new GoogleMeetEventRequest(
                        "Họp đồ án tuần 4",
                        "Review API",
                        Instant.parse("2026-12-15T02:00:00Z"),
                        Instant.parse("2026-12-15T03:30:00Z"),
                        "Asia/Ho_Chi_Minh"
                )
        );

        assertEquals("gcal-meet-evt-001", result.externalId());
        assertEquals("https://meet.google.com/abc-defg-hij", result.meetingUrl());
        mockServer.verify();
    }

    @Test
    @DisplayName("createMeetEvent falls back to conferenceData.entryPoints[video].uri when hangoutLink absent")
    void createMeetEvent_EntryPointFallback_ExtractsVideoUri() {
        mockServer.expect(requestTo("https://www.googleapis.com/calendar/v3/calendars/primary/events?conferenceDataVersion=1"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {
                          "id": "gcal-meet-evt-002",
                          "conferenceData": {
                            "entryPoints": [
                              { "entryPointType": "video", "uri": "https://meet.google.com/xyz-1234-abc" }
                            ]
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        GoogleCreatedEventResult result = client.createMeetEvent(
                "ya29.test",
                new GoogleMeetEventRequest(
                        "Họp nhóm",
                        null,
                        Instant.parse("2026-12-15T02:00:00Z"),
                        Instant.parse("2026-12-15T03:00:00Z"),
                        "Asia/Ho_Chi_Minh"
                )
        );

        assertEquals("https://meet.google.com/xyz-1234-abc", result.meetingUrl());
        mockServer.verify();
    }

    @Test
    @DisplayName("createMeetEvent cleans up orphan Google event when Meet link is missing")
    void createMeetEvent_MissingMeetLink_CleansUpAndThrows() {
        mockServer.expect(requestTo("https://www.googleapis.com/calendar/v3/calendars/primary/events?conferenceDataVersion=1"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {
                          "id": "gcal-orphan-999"
                        }
                        """, MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://www.googleapis.com/calendar/v3/calendars/primary/events/gcal-orphan-999"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withNoContent());

        AppException ex = assertThrows(AppException.class, () -> client.createMeetEvent(
                "ya29.test",
                new GoogleMeetEventRequest(
                        "Không có Meet",
                        null,
                        Instant.parse("2026-12-15T02:00:00Z"),
                        Instant.parse("2026-12-15T03:00:00Z"),
                        "Asia/Ho_Chi_Minh"
                )
        ));

        assertEquals(ErrorCode.GOOGLE_API_ERROR, ex.getErrorCode());
        mockServer.verify();
    }

    @Test
    @DisplayName("createMeetEvent maps HTTP 403 to GOOGLE_MEET_PERMISSION_REQUIRED")
    void createMeetEvent_Forbidden_ThrowsMeetPermissionRequired() {
        mockServer.expect(requestTo("https://www.googleapis.com/calendar/v3/calendars/primary/events?conferenceDataVersion=1"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON).body("""
                        { "error": { "code": 403, "status": "PERMISSION_DENIED" } }
                        """));

        AppException ex = assertThrows(AppException.class, () -> client.createMeetEvent(
                "ya29.test",
                new GoogleMeetEventRequest(
                        "Họp lớp",
                        null,
                        Instant.parse("2026-12-15T02:00:00Z"),
                        Instant.parse("2026-12-15T03:00:00Z"),
                        "Asia/Ho_Chi_Minh"
                )
        ));

        assertEquals(ErrorCode.GOOGLE_MEET_PERMISSION_REQUIRED, ex.getErrorCode());
        mockServer.verify();
    }

    @Test
    @DisplayName("updateCalendarEvent sends PATCH payload with summary, start, end")
    void updateCalendarEvent_SendsPatchRequest() {
        mockServer.expect(requestTo("https://www.googleapis.com/calendar/v3/calendars/primary/events/gcal-123"))
                .andExpect(method(HttpMethod.PATCH))
                .andExpect(content().string(containsString("Họp cập nhật")))
                .andRespond(withSuccess("{\"id\":\"gcal-123\"}", MediaType.APPLICATION_JSON));

        client.updateCalendarEvent(
                "ya29.test",
                "gcal-123",
                new GoogleMeetEventRequest(
                        "Họp cập nhật",
                        "Mô tả mới",
                        Instant.parse("2026-12-16T02:00:00Z"),
                        Instant.parse("2026-12-16T03:00:00Z"),
                        "Asia/Ho_Chi_Minh"
                )
        );

        mockServer.verify();
    }

    @Test
    @DisplayName("deleteCalendarEvent ignores 404 or 410 from Google Calendar")
    void deleteCalendarEvent_410Gone_IgnoresSilently() {
        mockServer.expect(requestTo("https://www.googleapis.com/calendar/v3/calendars/primary/events/gcal-gone"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(HttpStatus.GONE));

        client.deleteCalendarEvent("ya29.test", "gcal-gone");
        mockServer.verify();
    }
}
