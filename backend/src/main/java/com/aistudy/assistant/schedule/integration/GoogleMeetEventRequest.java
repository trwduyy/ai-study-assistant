package com.aistudy.assistant.schedule.integration;

import java.time.Instant;

/**
 * Payload parameters used to create or update an event on Google Calendar with Google Meet metadata.
 */
public record GoogleMeetEventRequest(
        String title,
        String description,
        Instant startAt,
        Instant endAt,
        String timezone
) {
}
