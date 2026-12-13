package com.aistudy.assistant.schedule.integration;

import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.schedule.service.EventValidationSupport;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * RestClient-based Google OAuth2 and Google Calendar API v3 integration.
 * Uses {@link JdkClientHttpRequestFactory} ({@link HttpClient} HTTP/2) so HTTP {@code PATCH} and timeouts
 * are natively supported without relying on legacy {@code HttpURLConnection}.
 */
@Slf4j
@Service
public class GoogleCalendarClientImpl implements GoogleCalendarClient {

    private static final String GOOGLE_AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String GOOGLE_TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token";
    private static final String GOOGLE_PRIMARY_CALENDAR_ENDPOINT = "https://www.googleapis.com/calendar/v3/calendars/primary";
    private static final String GOOGLE_CALENDAR_EVENTS_ENDPOINT = GOOGLE_PRIMARY_CALENDAR_ENDPOINT + "/events";
    private static final int MAX_SYNC_PAGES = 10;

    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Autowired
    public GoogleCalendarClientImpl(
            @Value("${app.google.client-id:}") String clientId,
            @Value("${app.google.client-secret:}") String clientSecret,
            @Value("${app.google.redirect-uri:http://localhost:8080/api/v1/integrations/google/callback}") String redirectUri,
            ObjectMapper objectMapper) {
        this.clientId = clientId != null ? clientId.trim() : "";
        this.clientSecret = clientSecret != null ? clientSecret.trim() : "";
        this.redirectUri = redirectUri != null ? redirectUri.trim() : "";
        this.objectMapper = objectMapper;

        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_2)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(30));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    GoogleCalendarClientImpl(
            String clientId,
            String clientSecret,
            String redirectUri,
            RestClient restClient,
            ObjectMapper objectMapper) {
        this.clientId = clientId != null ? clientId.trim() : "";
        this.clientSecret = clientSecret != null ? clientSecret.trim() : "";
        this.redirectUri = redirectUri != null ? redirectUri.trim() : "";
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public String buildAuthorizeUrl(String state) {
        return buildAuthorizeUrl(state, List.of(READONLY_SCOPE));
    }

    @Override
    public String buildAuthorizeUrl(String state, List<String> scopes) {
        ensureOAuthConfigured();
        List<String> effectiveScopes = (scopes == null || scopes.isEmpty())
                ? List.of(READONLY_SCOPE)
                : scopes.stream().filter(StringUtils::hasText).map(String::trim).distinct().toList();
        if (effectiveScopes.isEmpty()) {
            effectiveScopes = List.of(READONLY_SCOPE);
        }

        return UriComponentsBuilder.fromHttpUrl(GOOGLE_AUTH_ENDPOINT)
                .queryParam("client_id", clientId)
                .queryParam("redirect_uri", redirectUri)
                .queryParam("response_type", "code")
                .queryParam("scope", String.join(" ", effectiveScopes))
                .queryParam("access_type", "offline")
                .queryParam("prompt", "consent")
                .queryParam("include_granted_scopes", "true")
                .queryParam("state", state)
                .build()
                .encode()
                .toUriString();
    }

    @Override
    public GoogleTokenResponse exchangeAuthorizationCode(String code) {
        ensureOAuthConfigured();
        if (!StringUtils.hasText(code)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Thiếu mã ủy quyền (code) từ Google.");
        }

        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
        formData.add("code", code.trim());
        formData.add("client_id", clientId);
        formData.add("client_secret", clientSecret);
        formData.add("redirect_uri", redirectUri);
        formData.add("grant_type", "authorization_code");

        JsonNode root = postFormForJson(GOOGLE_TOKEN_ENDPOINT, formData);
        String accessToken = textOrNull(root, "access_token");
        String refreshToken = textOrNull(root, "refresh_token");
        String scope = textOrNull(root, "scope");
        Long expiresIn = root.hasNonNull("expires_in") ? root.get("expires_in").asLong() : null;

        if (!StringUtils.hasText(accessToken)) {
            throw new AppException(ErrorCode.GOOGLE_API_ERROR, "Google không trả về access token hợp lệ.");
        }
        return new GoogleTokenResponse(accessToken, refreshToken, scope, expiresIn);
    }

    @Override
    public String refreshAccessToken(String refreshToken) {
        ensureOAuthConfigured();
        if (!StringUtils.hasText(refreshToken)) {
            throw new AppException(ErrorCode.GOOGLE_API_ERROR, "Refresh token Google không hợp lệ.");
        }

        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
        formData.add("refresh_token", refreshToken);
        formData.add("client_id", clientId);
        formData.add("client_secret", clientSecret);
        formData.add("grant_type", "refresh_token");

        JsonNode root = postFormForJson(GOOGLE_TOKEN_ENDPOINT, formData);
        String accessToken = textOrNull(root, "access_token");
        if (!StringUtils.hasText(accessToken)) {
            throw new AppException(ErrorCode.GOOGLE_API_ERROR, "Không thể làm mới access token từ Google.");
        }
        return accessToken;
    }

    @Override
    public String fetchAccountEmail(String accessToken) {
        if (!StringUtils.hasText(accessToken)) {
            return null;
        }
        try {
            String raw = restClient.get()
                    .uri(GOOGLE_PRIMARY_CALENDAR_ENDPOINT)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .body(String.class);
            JsonNode root = parseJson(raw);
            String id = textOrNull(root, "id");
            if (id != null && id.contains("@")) {
                return id;
            }
            String summary = textOrNull(root, "summary");
            if (summary != null && summary.contains("@")) {
                return summary;
            }
            return null;
        } catch (Exception ex) {
            log.debug("Could not fetch primary Google Calendar email during best-effort lookup: {}", ex.getMessage());
            return null;
        }
    }

    @Override
    public List<GoogleCalendarEventItem> fetchPrimaryEvents(String accessToken, Instant timeMin, Instant timeMax) {
        if (!StringUtils.hasText(accessToken)) {
            throw new AppException(ErrorCode.GOOGLE_API_ERROR, "Thiếu access token Google Calendar.");
        }

        List<GoogleCalendarEventItem> results = new ArrayList<>();
        String pageToken = null;
        int pageCount = 0;

        do {
            UriComponentsBuilder uriBuilder = UriComponentsBuilder.fromHttpUrl(GOOGLE_CALENDAR_EVENTS_ENDPOINT)
                    .queryParam("singleEvents", "true")
                    .queryParam("orderBy", "startTime")
                    .queryParam("maxResults", "250")
                    .queryParam("timeMin", timeMin.toString())
                    .queryParam("timeMax", timeMax.toString());
            if (StringUtils.hasText(pageToken)) {
                uriBuilder.queryParam("pageToken", pageToken);
            }

            JsonNode root = getJsonWithBearer(uriBuilder.build(true).toUriString(), accessToken);
            String calendarDefaultTz = normalizeZoneOrDefault(textOrNull(root, "timeZone"));

            JsonNode itemsNode = root.get("items");
            if (itemsNode != null && itemsNode.isArray()) {
                for (JsonNode item : itemsNode) {
                    GoogleCalendarEventItem parsed = parseCalendarItem(item, calendarDefaultTz);
                    if (parsed != null) {
                        results.add(parsed);
                    }
                }
            }

            pageToken = textOrNull(root, "nextPageToken");
            pageCount++;
        } while (StringUtils.hasText(pageToken) && pageCount < MAX_SYNC_PAGES);

        return results;
    }

    @Override
    public GoogleCreatedEventResult createMeetEvent(String accessToken, GoogleMeetEventRequest request) {
        if (!StringUtils.hasText(accessToken)) {
            throw new AppException(ErrorCode.GOOGLE_MEET_PERMISSION_REQUIRED);
        }
        if (request == null || request.startAt() == null || request.endAt() == null) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Thiếu thông tin thời gian để tạo lịch Google Meet.");
        }

        ZoneId zoneId = ZoneId.of(normalizeZoneOrDefault(request.timezone()));
        Map<String, Object> body = buildGoogleEventPayload(request, zoneId, true, false);
        String url = UriComponentsBuilder.fromHttpUrl(GOOGLE_CALENDAR_EVENTS_ENDPOINT)
                .queryParam("conferenceDataVersion", "1")
                .build()
                .toUriString();

        JsonNode root = sendJsonMutation("POST", url, accessToken, body, false);
        String externalId = textOrNull(root, "id");
        if (!StringUtils.hasText(externalId)) {
            throw new AppException(
                    ErrorCode.GOOGLE_API_ERROR,
                    "Google Calendar không trả về mã sự kiện hợp lệ sau khi tạo."
            );
        }
        String normalizedExternalId = externalId.length() > 255 ? externalId.substring(0, 255) : externalId;
        String meetingUrl = extractMeetUrl(root);
        if (!StringUtils.hasText(meetingUrl)) {
            deleteCalendarEventQuietly(accessToken, normalizedExternalId);
            throw new AppException(
                    ErrorCode.GOOGLE_API_ERROR,
                    "Google Calendar chưa tạo được liên kết Google Meet cho tài khoản này."
            );
        }
        String htmlLink = textOrNull(root, "htmlLink");
        return new GoogleCreatedEventResult(normalizedExternalId, meetingUrl, htmlLink);
    }

    @Override
    public void updateCalendarEvent(String accessToken, String externalId, GoogleMeetEventRequest request) {
        if (!StringUtils.hasText(accessToken)) {
            throw new AppException(ErrorCode.GOOGLE_MEET_PERMISSION_REQUIRED);
        }
        if (!StringUtils.hasText(externalId) || request == null) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Thiếu thông tin sự kiện để đồng bộ sang Google Calendar.");
        }

        ZoneId zoneId = ZoneId.of(normalizeZoneOrDefault(request.timezone()));
        Map<String, Object> body = buildGoogleEventPayload(request, zoneId, false, true);
        String url = UriComponentsBuilder.fromHttpUrl(GOOGLE_CALENDAR_EVENTS_ENDPOINT)
                .pathSegment(externalId.trim())
                .build()
                .toUriString();

        sendJsonMutation("PATCH", url, accessToken, body, false);
    }

    @Override
    public void deleteCalendarEvent(String accessToken, String externalId) {
        if (!StringUtils.hasText(accessToken) || !StringUtils.hasText(externalId)) {
            return;
        }
        String url = UriComponentsBuilder.fromHttpUrl(GOOGLE_CALENDAR_EVENTS_ENDPOINT)
                .pathSegment(externalId.trim())
                .build()
                .toUriString();

        try {
            restClient.delete()
                    .uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            if (status == 404 || status == 410) {
                log.debug("Google Calendar event externalId={} already deleted/gone (status={})", externalId, status);
                return;
            }
            throw mapGoogleApiHttpException(status, ex.getResponseBodyAsString(), "Không thể hủy sự kiện trên Google Calendar.");
        } catch (ResourceAccessException ex) {
            throw mapNetworkException(ex);
        }
    }

    private void deleteCalendarEventQuietly(String accessToken, String externalId) {
        try {
            deleteCalendarEvent(accessToken, externalId);
        } catch (RuntimeException cleanupEx) {
            log.warn("Best-effort cleanup failed for incomplete Google Calendar event externalId={}: {}",
                    externalId, cleanupEx.getMessage());
        }
    }

    private Map<String, Object> buildGoogleEventPayload(
            GoogleMeetEventRequest request,
            ZoneId zoneId,
            boolean includeConferenceCreateRequest,
            boolean includeEmptyDescriptionWhenNull) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("summary", request.title());

        if (request.description() != null) {
            payload.put("description", request.description());
        } else if (includeEmptyDescriptionWhenNull) {
            payload.put("description", "");
        }

        payload.put("start", Map.of(
                "dateTime", formatGoogleOffsetDateTime(request.startAt(), zoneId),
                "timeZone", zoneId.getId()
        ));
        payload.put("end", Map.of(
                "dateTime", formatGoogleOffsetDateTime(request.endAt(), zoneId),
                "timeZone", zoneId.getId()
        ));

        if (includeConferenceCreateRequest) {
            payload.put("conferenceData", Map.of(
                    "createRequest", Map.of(
                            "requestId", UUID.randomUUID().toString(),
                            "conferenceSolutionKey", Map.of("type", "hangoutsMeet")
                    )
            ));
        }
        return payload;
    }

    private String formatGoogleOffsetDateTime(Instant instant, ZoneId zoneId) {
        return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(instant.atZone(zoneId));
    }

    private JsonNode sendJsonMutation(
            String method,
            String url,
            String accessToken,
            Map<String, Object> payload,
            boolean allowNotFound) {
        String jsonBody;
        try {
            jsonBody = objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Không thể tạo dữ liệu đồng bộ Google Calendar.");
        }

        try {
            RestClient.RequestBodySpec spec = "PATCH".equalsIgnoreCase(method)
                    ? restClient.patch().uri(url)
                    : restClient.post().uri(url);
            String raw = spec
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(jsonBody)
                    .retrieve()
                    .body(String.class);
            return parseJson(raw);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            if (allowNotFound && (status == 404 || status == 410)) {
                return null;
            }
            throw mapGoogleApiHttpException(status, ex.getResponseBodyAsString(), "Không thể cập nhật sự kiện trên Google Calendar.");
        } catch (ResourceAccessException ex) {
            throw mapNetworkException(ex);
        }
    }

    private GoogleCalendarEventItem parseCalendarItem(JsonNode item, String calendarDefaultTz) {
        String id = textOrNull(item, "id");
        if (!StringUtils.hasText(id)) {
            return null;
        }
        String status = textOrNull(item, "status");
        String title = textOrNull(item, "summary");
        if (!StringUtils.hasText(title)) {
            title = "(Sự kiện Google Calendar)";
        }
        if (title.length() > 255) {
            title = title.substring(0, 255);
        }

        if ("cancelled".equalsIgnoreCase(status)) {
            return new GoogleCalendarEventItem(id, "cancelled", title, null, null, null, calendarDefaultTz, null);
        }

        JsonNode startNode = item.get("start");
        JsonNode endNode = item.get("end");
        if (startNode == null || endNode == null) {
            return null;
        }

        String timezone = normalizeZoneOrDefault(textOrNull(startNode, "timeZone"), calendarDefaultTz);
        ZoneId zoneId = ZoneId.of(timezone);
        Instant startAt = parseGoogleDateOrDateTime(startNode, zoneId);
        Instant endAt = parseGoogleDateOrDateTime(endNode, zoneId);
        if (startAt == null || endAt == null || !endAt.isAfter(startAt)) {
            return null;
        }

        String description = EventValidationSupport.trimToNull(textOrNull(item, "description"));
        String meetingUrl = extractMeetUrl(item);

        return new GoogleCalendarEventItem(
                id.length() > 255 ? id.substring(0, 255) : id,
                status != null ? status : "confirmed",
                title,
                description,
                startAt,
                endAt,
                timezone,
                meetingUrl
        );
    }

    private String extractMeetUrl(JsonNode eventNode) {
        if (eventNode == null) {
            return null;
        }
        String hangoutLink = sanitizeMeetingUrl(textOrNull(eventNode, "hangoutLink"));
        if (StringUtils.hasText(hangoutLink)) {
            return hangoutLink;
        }
        JsonNode entryPoints = eventNode.path("conferenceData").path("entryPoints");
        if (entryPoints.isArray()) {
            for (JsonNode entry : entryPoints) {
                String entryType = textOrNull(entry, "entryPointType");
                if ("video".equalsIgnoreCase(entryType)) {
                    String uri = sanitizeMeetingUrl(textOrNull(entry, "uri"));
                    if (StringUtils.hasText(uri)) {
                        return uri;
                    }
                }
            }
        }
        return null;
    }

    private Instant parseGoogleDateOrDateTime(JsonNode node, ZoneId zoneId) {
        String dateTimeStr = textOrNull(node, "dateTime");
        if (StringUtils.hasText(dateTimeStr)) {
            try {
                return OffsetDateTime.parse(dateTimeStr).toInstant();
            } catch (DateTimeException ex) {
                return Instant.parse(dateTimeStr);
            }
        }
        String dateStr = textOrNull(node, "date");
        if (StringUtils.hasText(dateStr)) {
            return LocalDate.parse(dateStr).atStartOfDay(zoneId).toInstant();
        }
        return null;
    }

    private JsonNode postFormForJson(String url, MultiValueMap<String, String> formData) {
        try {
            String raw = restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formData)
                    .retrieve()
                    .body(String.class);
            return parseJson(raw);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            String oauthError = extractSafeGoogleErrorCode(ex.getResponseBodyAsString());
            log.warn("Google OAuth HTTP error status={} oauthError={}", status, oauthError);
            if ("invalid_grant".equalsIgnoreCase(oauthError) || status == 401 || status == 403) {
                throw new AppException(
                        ErrorCode.GOOGLE_MEET_PERMISSION_REQUIRED,
                        "Phiên liên kết Google đã hết hạn hoặc bị thu hồi. Vui lòng kết nối lại tài khoản Google."
                );
            }
            throw new AppException(ErrorCode.GOOGLE_API_ERROR, "Google OAuth từ chối hoặc gặp lỗi kết nối.");
        } catch (ResourceAccessException ex) {
            throw mapNetworkException(ex);
        }
    }

    private JsonNode getJsonWithBearer(String url, String accessToken) {
        try {
            String raw = restClient.get()
                    .uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .body(String.class);
            return parseJson(raw);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            log.warn("Google Calendar API read error status={}", status);
            if (status == 401 || status == 403) {
                throw new AppException(
                        ErrorCode.GOOGLE_API_ERROR,
                        "Quyền đọc Google Calendar đã hết hạn hoặc bị thu hồi. Vui lòng kết nối lại."
                );
            }
            throw new AppException(ErrorCode.GOOGLE_API_ERROR, "Không thể đọc dữ liệu từ Google Calendar API.");
        } catch (ResourceAccessException ex) {
            throw mapNetworkException(ex);
        }
    }

    private AppException mapGoogleApiHttpException(int status, String responseBody, String fallbackMessage) {
        String googleError = extractSafeGoogleErrorCode(responseBody);
        log.warn("Google Calendar API error status={} reason={}", status, googleError);
        if (status == 401 || status == 403) {
            return new AppException(
                    ErrorCode.GOOGLE_MEET_PERMISSION_REQUIRED,
                    "Tài khoản Google chưa có quyền hoặc quyền tạo sự kiện Google Calendar đã bị thu hồi. Vui lòng cấp quyền lại."
            );
        }
        if (status == 404 || status == 410) {
            return new AppException(
                    ErrorCode.GOOGLE_API_ERROR,
                    "Không tìm thấy sự kiện liên kết trên Google Calendar."
            );
        }
        return new AppException(ErrorCode.GOOGLE_API_ERROR, fallbackMessage);
    }

    private String extractSafeGoogleErrorCode(String rawBody) {
        if (!StringUtils.hasText(rawBody)) {
            return "unknown";
        }
        try {
            JsonNode node = objectMapper.readTree(rawBody);
            if (node.has("error")) {
                JsonNode err = node.get("error");
                if (err.isTextual()) {
                    return err.asText("unknown");
                }
                if (err.isObject()) {
                    String status = textOrNull(err, "status");
                    if (StringUtils.hasText(status)) {
                        return status;
                    }
                    JsonNode errors = err.get("errors");
                    if (errors != null && errors.isArray() && !errors.isEmpty()) {
                        String reason = textOrNull(errors.get(0), "reason");
                        if (StringUtils.hasText(reason)) {
                            return reason;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // Never propagate parse error or log raw payload
        }
        return "unknown";
    }

    private JsonNode parseJson(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new AppException(ErrorCode.GOOGLE_API_ERROR, "Phản hồi từ Google API rỗng.");
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception ex) {
            throw new AppException(ErrorCode.GOOGLE_API_ERROR, "Không thể phân tích phản hồi JSON từ Google API.");
        }
    }

    private AppException mapNetworkException(ResourceAccessException ex) {
        Throwable cause = ex.getCause();
        if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException) {
            return new AppException(ErrorCode.EXTERNAL_API_TIMEOUT, "Kết nối Google API bị quá thời gian chờ.");
        }
        return new AppException(ErrorCode.GOOGLE_API_ERROR, "Không thể kết nối tới Google API.");
    }

    private void ensureOAuthConfigured() {
        if (!StringUtils.hasText(clientId) || !StringUtils.hasText(clientSecret) || !StringUtils.hasText(redirectUri)) {
            throw new AppException(ErrorCode.GOOGLE_API_ERROR, "Google Calendar OAuth chưa được cấu hình trên máy chủ.");
        }
    }

    private String normalizeZoneOrDefault(String rawZone) {
        return normalizeZoneOrDefault(rawZone, EventValidationSupport.DEFAULT_TIMEZONE);
    }

    private String normalizeZoneOrDefault(String rawZone, String fallback) {
        if (!StringUtils.hasText(rawZone)) {
            return fallback;
        }
        try {
            ZoneId.of(rawZone.trim());
            return rawZone.trim();
        } catch (DateTimeException ex) {
            return fallback;
        }
    }

    private String sanitizeMeetingUrl(String rawUrl) {
        try {
            return EventValidationSupport.normalizeAndValidateMeetingUrl(rawUrl);
        } catch (AppException ignored) {
            return null;
        }
    }

    private String textOrNull(JsonNode node, String fieldName) {
        if (node == null || !node.hasNonNull(fieldName)) {
            return null;
        }
        String value = node.get(fieldName).asText();
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
