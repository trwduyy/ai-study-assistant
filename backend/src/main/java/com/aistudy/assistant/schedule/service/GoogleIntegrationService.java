package com.aistudy.assistant.schedule.service;

import com.aistudy.assistant.schedule.dto.GoogleAuthorizeResponse;
import com.aistudy.assistant.schedule.dto.GoogleConnectionResponse;
import com.aistudy.assistant.schedule.dto.GoogleSyncRequest;
import com.aistudy.assistant.schedule.dto.GoogleSyncResponse;

public interface GoogleIntegrationService {

    default GoogleAuthorizeResponse authorize() {
        return authorize(null, null);
    }

    GoogleAuthorizeResponse authorize(String mode, Boolean includeMeetWrite);

    GoogleConnectionResponse handleCallback(String code, String state);

    GoogleConnectionResponse getConnectionStatus();

    GoogleSyncResponse syncCalendar(GoogleSyncRequest request);

    void disconnectGoogle();
}
