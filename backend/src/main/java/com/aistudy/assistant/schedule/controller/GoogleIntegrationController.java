package com.aistudy.assistant.schedule.controller;

import com.aistudy.assistant.common.dto.ApiResponse;
import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import com.aistudy.assistant.schedule.dto.GoogleAuthorizeResponse;
import com.aistudy.assistant.schedule.dto.GoogleConnectionResponse;
import com.aistudy.assistant.schedule.dto.GoogleSyncRequest;
import com.aistudy.assistant.schedule.dto.GoogleSyncResponse;
import com.aistudy.assistant.schedule.service.GoogleIntegrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * REST endpoints for Google Calendar OAuth, connection status, and read-sync (FR-16, D-06).
 * Teachers/Admins may additionally grant calendar write permission ({@code mode=meet})
 * strictly for creating Google Meet links on classroom events.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/integrations/google")
@RequiredArgsConstructor
@Tag(name = "Google Calendar Integration V2", description = "Kết nối OAuth, kiểm tra trạng thái và đồng bộ Google Calendar")
@SecurityRequirement(name = "BearerAuth")
public class GoogleIntegrationController {

    private static final MediaType TEXT_HTML_UTF8 = new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);

    private final GoogleIntegrationService googleIntegrationService;
    private final GoogleOAuthCallbackHtmlRenderer callbackHtmlRenderer;

    @GetMapping("/authorize")
    @Operation(summary = "Khởi tạo liên kết OAuth Google Calendar (mode=read mặc định chỉ đọc hoặc mode=meet để bật tạo Google Meet cho giảng viên)")
    public ResponseEntity<ApiResponse<GoogleAuthorizeResponse>> authorize(
            @RequestParam(value = "mode", required = false) String mode,
            @RequestParam(value = "includeMeetWrite", required = false) Boolean includeMeetWrite) {
        return ResponseEntity.ok(ApiResponse.success(googleIntegrationService.authorize(mode, includeMeetWrite)));
    }

    @GetMapping("/status")
    @Operation(summary = "Kiểm tra trạng thái kết nối Google Calendar và quyền tạo Google Meet hiện tại")
    public ResponseEntity<ApiResponse<GoogleConnectionResponse>> status() {
        return ResponseEntity.ok(ApiResponse.success(googleIntegrationService.getConnectionStatus()));
    }

    @GetMapping("/callback")
    @Operation(summary = "Callback nhận OAuth code (trả trang HTML thân thiện cho trình duyệt hoặc JSON ApiResponse cho API client)")
    public ResponseEntity<?> callback(
            @RequestParam(value = "code", required = false) String code,
            @RequestParam(value = "state", required = false) String state,
            @RequestParam(value = "error", required = false) String error,
            @RequestParam(value = "format", required = false) String format,
            @RequestHeader(value = HttpHeaders.ACCEPT, required = false) String acceptHeader) {

        boolean renderHtml = prefersHtmlResponse(acceptHeader, format);
        if (!renderHtml) {
            return handleJsonCallback(code, state, error);
        }
        return handleHtmlCallback(code, state, error);
    }

    @PostMapping("/sync")
    @Operation(summary = "Đồng bộ đọc sự kiện từ Google Calendar (bỏ qua sự kiện lớp đã gắn external_id)")
    public ResponseEntity<ApiResponse<GoogleSyncResponse>> sync(
            @RequestBody(required = false) GoogleSyncRequest request) {
        return ResponseEntity.ok(ApiResponse.success(googleIntegrationService.syncCalendar(request)));
    }

    @DeleteMapping
    @Operation(summary = "Ngắt kết nối Google Calendar và xóa token đã lưu")
    public ResponseEntity<ApiResponse<Void>> disconnect() {
        googleIntegrationService.disconnectGoogle();
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    private ResponseEntity<ApiResponse<GoogleConnectionResponse>> handleJsonCallback(
            String code,
            String state,
            String error) {
        if (StringUtils.hasText(error)) {
            if ("access_denied".equalsIgnoreCase(error.trim())) {
                throw new AppException(ErrorCode.FORBIDDEN, "Bạn đã hủy quá trình kết nối Google Calendar.");
            }
            throw new AppException(ErrorCode.GOOGLE_API_ERROR, "Google không thể hoàn tất quá trình xác thực kết nối.");
        }
        if (!StringUtils.hasText(code)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Thiếu mã ủy quyền (code) từ Google.");
        }
        if (!StringUtils.hasText(state)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Thiếu tham số state OAuth.");
        }
        GoogleConnectionResponse response = googleIntegrationService.handleCallback(code, state);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(response));
    }

    private ResponseEntity<String> handleHtmlCallback(String code, String state, String error) {
        if (StringUtils.hasText(error)) {
            String normalizedError = error.trim().toLowerCase(Locale.ROOT);
            if ("access_denied".equals(normalizedError)) {
                return buildHtmlResponse(HttpStatus.OK, callbackHtmlRenderer.renderCancelled());
            }
            return buildHtmlResponse(
                    HttpStatus.BAD_REQUEST,
                    callbackHtmlRenderer.renderError(
                            "Không thể hoàn tất kết nối Google",
                            "Google đã từ chối yêu cầu liên kết hoặc phiên đăng nhập chưa được hoàn tất. Vui lòng quay lại ứng dụng AI Study Assistant và thử lại."
                    )
            );
        }

        if (!StringUtils.hasText(code) || !StringUtils.hasText(state)) {
            return buildHtmlResponse(
                    HttpStatus.BAD_REQUEST,
                    callbackHtmlRenderer.renderError(
                            "Không thể hoàn tất kết nối Google",
                            "Đường dẫn xác thực từ Google thiếu thông tin cần thiết. Vui lòng quay lại ứng dụng AI Study Assistant và thử kết nối lại."
                    )
            );
        }

        try {
            GoogleConnectionResponse connection = googleIntegrationService.handleCallback(code, state);
            return buildHtmlResponse(HttpStatus.OK, callbackHtmlRenderer.renderSuccess(connection));
        } catch (AppException ex) {
            log.warn("Google browser callback rejected status={} code={}",
                    ex.getErrorCode().getStatus().value(), ex.getErrorCode());
            return buildHtmlResponse(
                    ex.getErrorCode().getStatus(),
                    callbackHtmlRenderer.renderError(
                            "Không thể hoàn tất kết nối Google",
                            mapSafeHtmlErrorMessage(ex)
                    )
            );
        } catch (Exception ex) {
            log.error("Unexpected error during Google browser callback type={}", ex.getClass().getSimpleName());
            return buildHtmlResponse(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    callbackHtmlRenderer.renderError(
                            "Không thể hoàn tất kết nối Google",
                            "Hệ thống tạm thời gặp sự cố khi lưu liên kết Google. Vui lòng quay lại ứng dụng AI Study Assistant và thử lại sau."
                    )
            );
        }
    }

    private ResponseEntity<String> buildHtmlResponse(HttpStatus status, String html) {
        return ResponseEntity.status(status)
                .contentType(TEXT_HTML_UTF8)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header("Referrer-Policy", "no-referrer")
                .body(html);
    }

    private boolean prefersHtmlResponse(String acceptHeader, String format) {
        if (StringUtils.hasText(format)) {
            String normalized = format.trim().toLowerCase(Locale.ROOT);
            if ("json".equals(normalized)) {
                return false;
            }
            if ("html".equals(normalized)) {
                return true;
            }
        }
        if (!StringUtils.hasText(acceptHeader)) {
            return false;
        }
        try {
            List<MediaType> mediaTypes = MediaType.parseMediaTypes(acceptHeader);
            double htmlQuality = 0.0;
            double jsonQuality = 0.0;
            for (MediaType mediaType : mediaTypes) {
                if (mediaType.isWildcardType()) {
                    continue;
                }
                if (MediaType.TEXT_HTML.equalsTypeAndSubtype(mediaType)) {
                    htmlQuality = Math.max(htmlQuality, mediaType.getQualityValue());
                } else if (MediaType.APPLICATION_JSON.equalsTypeAndSubtype(mediaType)) {
                    jsonQuality = Math.max(jsonQuality, mediaType.getQualityValue());
                }
            }
            return htmlQuality > 0.0 && htmlQuality >= jsonQuality;
        } catch (InvalidMediaTypeException ex) {
            return false;
        }
    }

    private String mapSafeHtmlErrorMessage(AppException ex) {
        ErrorCode errorCode = ex.getErrorCode();
        String rawMsg = ex.getMessage() != null ? ex.getMessage() : "";
        return switch (errorCode) {
            case FORBIDDEN -> {
                if (rawMsg.contains("cá nhân") || rawMsg.contains("tổ chức")) {
                    yield rawMsg;
                }
                yield "Tài khoản đang xác thực không khớp với người dùng hiện tại hoặc chưa được phép liên kết Google. Vui lòng mở lại liên kết từ ứng dụng AI Study Assistant.";
            }
            case VALIDATION_ERROR ->
                    "Phiên liên kết Google đã hết hạn hoặc đường dẫn không còn hợp lệ. Vui lòng quay lại ứng dụng AI Study Assistant và thử kết nối lại.";
            case USER_NOT_FOUND ->
                    "Không tìm thấy tài khoản người dùng tương ứng trong hệ thống. Vui lòng đăng nhập lại và thử lại.";
            case EXTERNAL_API_TIMEOUT ->
                    "Kết nối tới máy chủ Google bị quá thời gian chờ. Vui lòng thử lại sau ít phút.";
            case GOOGLE_API_ERROR, GOOGLE_MEET_PERMISSION_REQUIRED -> {
                if (rawMsg.contains("thu hồi")) {
                    yield "Google chưa cấp đủ quyền duy trì kết nối. Vui lòng thử kết nối lại và xác nhận đầy đủ các quyền được yêu cầu.";
                }
                yield "Không thể xác nhận liên kết với máy chủ Google lúc này. Vui lòng quay lại ứng dụng AI Study Assistant và thử lại.";
            }
            default ->
                    "Không thể hoàn tất kết nối Google lúc này. Vui lòng quay lại ứng dụng AI Study Assistant và thử lại sau.";
        };
    }
}
