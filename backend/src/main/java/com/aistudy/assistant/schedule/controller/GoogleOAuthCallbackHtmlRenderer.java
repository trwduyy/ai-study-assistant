package com.aistudy.assistant.schedule.controller;

import com.aistudy.assistant.schedule.dto.GoogleConnectionResponse;
import com.aistudy.assistant.schedule.integration.GoogleCalendarClient;
import com.aistudy.assistant.schedule.integration.GoogleScopeUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders lightweight, self-contained HTML pages for browser-based Google OAuth callbacks
 * aligned with the AI Study Assistant design system. Never leaks tokens, codes, state, or trace IDs.
 */
@Component
public class GoogleOAuthCallbackHtmlRenderer {

    private static final String CLOSE_SCRIPT = """
            <script>
            (function () {
              try {
                if (window.history && typeof window.history.replaceState === "function") {
                  window.history.replaceState({}, document.title, window.location.pathname);
                }
              } catch (e) {}
              var btn = document.getElementById("close-btn");
              if (btn) {
                btn.addEventListener("click", function () {
                  window.close();
                  var hint = document.getElementById("close-hint");
                  if (hint) {
                    hint.textContent = "Trình duyệt không cho phép tự đóng tab — hãy nhấn Ctrl + W (hoặc Cmd + W) để đóng tab này và quay lại ứng dụng.";
                  }
                });
              }
            })();
            </script>
            """;

    public String renderSuccess(GoogleConnectionResponse connection) {
        String displayEmail = connection != null && StringUtils.hasText(connection.googleEmail())
                ? escapeHtml(connection.googleEmail().trim())
                : "Tài khoản Google của bạn";

        List<String> capabilityLabels = resolveVietnameseCapabilities(connection);
        StringBuilder capabilitiesHtml = new StringBuilder();
        for (String capability : capabilityLabels) {
            capabilitiesHtml.append("""
                    <li class="perm-item">
                      <span class="perm-check" aria-hidden="true">✓</span>
                      <span>%s</span>
                    </li>
                    """.formatted(escapeHtml(capability)));
        }

        String content = """
                <div class="status-icon status-success" aria-hidden="true">
                  <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
                    <path d="M20 6 9 17l-5-5"/>
                  </svg>
                </div>
                <h1>Kết nối Google thành công</h1>
                <p class="subtitle">Tài khoản Google đã được liên kết an toàn với AI Study Assistant.</p>
                <div class="info-box">
                  <div class="info-row">
                    <span class="info-label">Tài khoản đã liên kết</span>
                    <span class="info-value">%s</span>
                  </div>
                  <div class="divider"></div>
                  <div class="perm-title">Quyền đã kích hoạt</div>
                  <ul class="perm-list">
                    %s
                  </ul>
                </div>
                <p class="guide">Bạn có thể đóng tab này và quay lại ứng dụng AI Study Assistant.</p>
                """.formatted(displayEmail, capabilitiesHtml.toString());

        return wrapDocument("Kết nối Google thành công - AI Study Assistant", content);
    }

    public String renderCancelled() {
        return renderFailure(
                "Bạn đã hủy kết nối Google",
                "Bạn đã hủy quá trình xác nhận trên trang Google. Hiện tại tài khoản Google vẫn chưa được liên kết vào ứng dụng.",
                "Bạn có thể đóng tab này, quay lại ứng dụng AI Study Assistant và bấm kết nối lại bất cứ lúc nào.",
                false
        );
    }

    public String renderError(String title, String message) {
        String safeTitle = StringUtils.hasText(title) ? title : "Không thể hoàn tất kết nối Google";
        String safeMessage = StringUtils.hasText(message)
                ? message
                : "Đã xảy ra lỗi trong quá trình xác nhận với Google. Vui lòng quay lại ứng dụng AI Study Assistant và thử lại.";
        return renderFailure(
                safeTitle,
                safeMessage,
                "Vui lòng đóng tab này và quay lại ứng dụng AI Study Assistant để thử lại.",
                true
        );
    }

    private String renderFailure(String title, String message, String suggestion, boolean isError) {
        String iconClass = isError ? "status-error" : "status-warn";
        String content = """
                <div class="status-icon %s" aria-hidden="true">
                  <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
                    <circle cx="12" cy="12" r="10"/>
                    <line x1="12" y1="8" x2="12" y2="12"/>
                    <line x1="12" y1="16" x2="12.01" y2="16"/>
                  </svg>
                </div>
                <h1>%s</h1>
                <div class="alert-box %s">
                  <p>%s</p>
                </div>
                <p class="guide">%s</p>
                """.formatted(
                iconClass,
                escapeHtml(title),
                isError ? "alert-error" : "alert-warn",
                escapeHtml(message),
                escapeHtml(suggestion)
        );

        return wrapDocument(title + " - AI Study Assistant", content);
    }

    private List<String> resolveVietnameseCapabilities(GoogleConnectionResponse connection) {
        List<String> items = new ArrayList<>();
        List<String> scopes = connection != null && connection.scopes() != null ? connection.scopes() : List.of();
        boolean hasRead = scopes.isEmpty()
                || scopes.contains(GoogleCalendarClient.READONLY_SCOPE)
                || scopes.contains(GoogleScopeUtils.FULL_CALENDAR_SCOPE);
        if (hasRead) {
            items.add("Đồng bộ xem lịch Google Calendar");
        }
        if (connection != null && connection.canCreateGoogleMeet()) {
            items.add("Tự động tạo link Google Meet cho sự kiện lớp");
        }
        return items;
    }

    private String wrapDocument(String pageTitle, String bodyContent) {
        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>%s</title>
                  <style>
                    * { box-sizing: border-box; margin: 0; padding: 0; }
                    body {
                      min-height: 100vh;
                      display: flex;
                      align-items: center;
                      justify-content: center;
                      padding: 20px;
                      background-color: #F8FAFC;
                      color: #0F172A;
                      font-family: Inter, -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
                      line-height: 1.5;
                    }
                    .card {
                      width: 100%%;
                      max-width: 460px;
                      background: #FFFFFF;
                      border: 1px solid #E2E8F0;
                      border-radius: 16px;
                      box-shadow: 0 10px 25px -5px rgba(15, 23, 42, 0.08), 0 8px 10px -6px rgba(15, 23, 42, 0.04);
                      padding: 32px 28px;
                      text-align: center;
                    }
                    .brand {
                      display: inline-flex;
                      align-items: center;
                      gap: 8px;
                      padding: 5px 12px;
                      border-radius: 9999px;
                      background: #EFF6FF;
                      color: #2563EB;
                      font-size: 12px;
                      font-weight: 700;
                      letter-spacing: 0.01em;
                      margin-bottom: 22px;
                    }
                    .status-icon {
                      width: 64px;
                      height: 64px;
                      border-radius: 9999px;
                      display: inline-flex;
                      align-items: center;
                      justify-content: center;
                      margin: 0 auto 16px;
                    }
                    .status-success {
                      background: #F0FDF4;
                      border: 2px solid #BBF7D0;
                      color: #15803D;
                    }
                    .status-error {
                      background: #FEF2F2;
                      border: 2px solid #FECACA;
                      color: #B91C1C;
                    }
                    .status-warn {
                      background: #FFFBEB;
                      border: 2px solid #FDE68A;
                      color: #B45309;
                    }
                    h1 {
                      font-size: 20px;
                      font-weight: 700;
                      color: #0F172A;
                      margin-bottom: 6px;
                    }
                    .subtitle {
                      font-size: 13px;
                      color: #475569;
                      margin-bottom: 20px;
                    }
                    .info-box {
                      text-align: left;
                      background: #F8FAFC;
                      border: 1px solid #E2E8F0;
                      border-radius: 12px;
                      padding: 14px 16px;
                      margin-bottom: 18px;
                    }
                    .info-row {
                      display: flex;
                      flex-wrap: wrap;
                      align-items: center;
                      justify-content: space-between;
                      gap: 6px;
                      font-size: 13px;
                    }
                    .info-label { color: #475569; }
                    .info-value {
                      font-weight: 600;
                      color: #0F172A;
                      word-break: break-all;
                    }
                    .divider {
                      height: 1px;
                      background: #E2E8F0;
                      margin: 12px 0;
                    }
                    .perm-title {
                      font-size: 12px;
                      font-weight: 600;
                      color: #475569;
                      margin-bottom: 8px;
                    }
                    .perm-list {
                      list-style: none;
                      display: flex;
                      flex-direction: column;
                      gap: 6px;
                    }
                    .perm-item {
                      display: flex;
                      align-items: flex-start;
                      gap: 8px;
                      font-size: 13px;
                      color: #0F172A;
                    }
                    .perm-check {
                      display: inline-flex;
                      align-items: center;
                      justify-content: center;
                      width: 18px;
                      height: 18px;
                      border-radius: 9999px;
                      background: #DCFCE7;
                      color: #15803D;
                      font-size: 11px;
                      font-weight: 700;
                      flex-shrink: 0;
                      margin-top: 2px;
                    }
                    .alert-box {
                      text-align: left;
                      border-radius: 12px;
                      padding: 14px 16px;
                      font-size: 13px;
                      margin: 14px 0 18px;
                    }
                    .alert-error {
                      background: #FEF2F2;
                      border: 1px solid #FECACA;
                      color: #991B1B;
                    }
                    .alert-warn {
                      background: #FFFBEB;
                      border: 1px solid #FDE68A;
                      color: #92400E;
                    }
                    .guide {
                      font-size: 13px;
                      color: #475569;
                      margin-bottom: 18px;
                    }
                    .btn-primary {
                      width: 100%%;
                      height: 40px;
                      border: none;
                      border-radius: 10px;
                      background: #2563EB;
                      color: #FFFFFF;
                      font-size: 14px;
                      font-weight: 600;
                      cursor: pointer;
                      transition: background-color 0.15s ease;
                    }
                    .btn-primary:hover { background: #1D4ED8; }
                    .hint {
                      font-size: 11px;
                      color: #64748B;
                      margin-top: 10px;
                    }
                    @media (max-width: 480px) {
                      .card { padding: 24px 18px; }
                    }
                  </style>
                </head>
                <body>
                  <main class="card" role="main">
                    <div class="brand">
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                        <path d="M22 10v6M2 10l10-5 10 5-10 5z"/>
                        <path d="M6 12v5c3 3 9 3 12 0v-5"/>
                      </svg>
                      <span>AI Study Assistant</span>
                    </div>
                    %s
                    <button id="close-btn" type="button" class="btn-primary">Đóng cửa sổ này</button>
                    <p id="close-hint" class="hint">Nếu trình duyệt không tự đóng tab, vui lòng nhấn Ctrl + W hoặc đóng tab thủ công.</p>
                  </main>
                  %s
                </body>
                </html>
                """.formatted(
                escapeHtml(pageTitle),
                bodyContent,
                CLOSE_SCRIPT
        );
    }

    private String escapeHtml(String value) {
        return HtmlUtils.htmlEscape(value, StandardCharsets.UTF_8.name());
    }
}
