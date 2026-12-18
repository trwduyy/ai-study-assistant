package com.aistudy.assistant.schedule.integration;

/**
 * Result returned after creating a Google Calendar event accompanied by an auto-generated Google Meet link.
 */
public record GoogleCreatedEventResult(
        String externalId,
        String meetingUrl,
        String htmlLink
) {
}
