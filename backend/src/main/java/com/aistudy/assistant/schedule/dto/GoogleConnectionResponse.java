package com.aistudy.assistant.schedule.dto;

import java.time.Instant;
import java.util.List;

public record GoogleConnectionResponse(
        String provider,
        boolean connected,
        String googleEmail,
        boolean canCreateGoogleMeet,
        List<String> scopes,
        Instant connectedAt,
        Instant lastSyncedAt
) {

    public static GoogleConnectionResponse disconnected(String provider) {
        return new GoogleConnectionResponse(provider, false, null, false, List.of(), null, null);
    }
}
