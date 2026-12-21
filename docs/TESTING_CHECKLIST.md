# Danh sách Kiểm thử Nghiệm thu V2 — StudyNest (AI Study Assistant)

Tài liệu kiểm thử đầu cuối (End-to-End Acceptance Checklist) cho phiên bản V2 (Backend Spring Boot 3.2.5 + Frontend Desktop React 18/Electron 45), phủ đầy đủ 10 phân hệ nghiệp vụ, import Excel/CSV và đóng gói đa nền tảng.

---

## Phân hệ 1: Xác thực V2, Xoay vòng Token & Layout theo Vai trò (FE-1A)
- [ ] Đăng nhập (`POST /api/v1/auth/login`) bằng tài khoản `STUDENT`, `TEACHER`, `ADMIN`: lưu `accessToken` + `refreshToken`, cả 3 vai trò chuyển hướng về `/dashboard` (tự render đúng Dashboard: `DashboardPage` cho `STUDENT`, `TeacherDashboardPage` cho `TEACHER`, `AdminDashboardPage` cho `ADMIN`) và hiển thị đúng bộ menu Sidebar.
- [ ] **Vô hiệu hóa tự đăng ký công khai:** Truy cập `#/register` tự chuyển hướng về `#/login` kèm thông báo tài khoản do Quản trị viên cấp; gọi trực tiếp `POST /api/v1/auth/register` trả `403 REGISTRATION_DISABLED`.
- [ ] **Khóa tạm đăng nhập sai:** Nhập sai mật khẩu 5 lần liên tiếp $\rightarrow$ tạm khóa 15 phút (`403 ACCOUNT_LOCKED`).
- [ ] **Lưu tài khoản chuyển đổi nhanh (Electron):** Lưu/chuyển/xóa tài khoản nhanh qua `safeStorage` (`saved-accounts.enc`).
- [ ] **Xoay vòng Refresh Token chống gọi lặp:** Khi `accessToken` hết hạn (`401 TOKEN_EXPIRED`) và có nhiều API chạy song song, chỉ gọi `POST /api/v1/auth/refresh` đúng **1 lần**, xếp hàng các request khác và chạy lại thành công sau khi có token mới. Phát hiện tái sử dụng refresh token đã thu hồi sẽ thu hồi toàn bộ phiên của user.
- [ ] Khi `refreshToken` hết hạn/bị thu hồi: xóa phiên cục bộ, ngắt kết nối WebSocket STOMP và chuyển về `#/login`.
- [ ] Truy cập route trái quyền (ví dụ `STUDENT` mở `#/admin/users` hoặc `#/tests/1/results`): hiển thị trang **403 Không có quyền truy cập** kèm nút quay về trang chính.
- [ ] Truy cập route không tồn tại (`#/duong-dan-la`): hiển thị trang **404 Không tìm thấy trang**.
- [ ] Trạng thái kết nối WebSocket STOMP trên Header hiển thị chính xác (*Đã kết nối trực tiếp / Đang kết nối lại / Lỗi*).

---

## Phân hệ 2: Học tập Cá nhân, Tài liệu & AI Async V2 (FE-1B)
- [ ] **Khóa học $\rightarrow$ Chương $\rightarrow$ Chủ đề (`/ai-materials`, `/ai-materials/:courseId`):** Tạo, sửa (kiểm tra `version` optimistic locking), xóa mềm khóa học; CRUD chương & chủ đề sắp xếp theo `position`. Đường dẫn cũ `/courses` và `/courses/:courseId` tự redirect sang `/ai-materials`. `TEACHER` truy cập `/ai-materials` tự redirect về `/my-classes`.
- [ ] **Đồng bộ tài liệu từ lớp học & Upload bất đồng bộ:** Xem trước & đồng bộ một chiều tài liệu từ lớp học đang tham gia (`GET /materials/classroom-sync/preview`, `POST /materials/classroom-sync`). Tải tệp `.pdf`, `.docx`, `.txt` ($\le$ 20MB); trạng thái cập nhật `UPLOADED` $\rightarrow$ `EXTRACTING` $\rightarrow$ `EXTRACTED` hoặc `FAILED`; nút **Trích xuất lại** hoạt động khi lỗi.
- [ ] **Tab AI trên chi tiết khóa học (`CourseAiTabs`) & Không gian học tập AI (`/materials/:materialId`):**
  - Xem nội dung văn bản trích xuất phân trang từng đoạn/trang và tải tệp gốc.
  - **AI Tóm tắt:** Chọn độ dài (*Ngắn / Vừa / Chi tiết*) $\rightarrow$ `useAiJob` nhận sự kiện STOMP `/user/queue/ai-jobs` (hoặc polling fallback 2s), có nút **Hủy tác vụ**, render Markdown kèm model & lịch sử bản tóm tắt (tài liệu `> 80.000` ký tự chạy Map-Reduce song song).
  - **Grounded Chat (Hybrid RAG + SSE Streaming):** Gọi `/messages/stream` hiển thị phản hồi theo luồng; bật/tắt `allowExternalKnowledge`; hiển thị trích dẫn nguồn (`sources[]`: tên tài liệu + số trang); tách riêng hộp **"Phần AI giải thích thêm"** (`aiAddedNote`); cảnh báo nhẹ khi `grounded === false`; nút **"Báo câu trả lời sai"** gửi `POST /api/v1/ai/feedback`.
  - **Giải thích nhanh khái niệm:** Gửi `POST /api/v1/ai/explanations` và nhận kết quả qua `useAiJob`.
- [ ] **Quiz V2, Import CSV/Excel & Analytics:** Tạo quiz AI (hiển thị live preview tăng dần) hoặc giảng viên/admin import từ CSV/Excel (`POST /api/v1/quizzes/import` với `docs/sample-imports/mau_cau_hoi_quiz.csv`); xem trước đề (`QuizPreviewModal`); làm bài tự động lưu nháp; nộp bài gắn `Idempotency-Key`; xem giải thích chi tiết & trích dẫn; kiểm tra biểu đồ xu hướng điểm số, lỗi sai thường gặp và chủ đề gợi ý ôn tập trên `/dashboard`.
- [ ] **Flashcards & SM-2 (`/flashcards`, `/flashcards/:deckId/review`):** Danh sách bộ thẻ dạng hàng ngang, chọn khóa học **tùy chọn**; bấm vào bộ thẻ mở thẳng màn ôn tập; sinh bộ thẻ AI (live preview) hoặc thêm thủ công; lật thẻ 3D bằng phím `Space`, chấm điểm SM-2 bằng phím `1-4` (*Quên / Khó / Tạm / Dễ*) và tính `nextReviewAt`.

---

## Phân hệ 3: Lớp học, Bài tập & Bài kiểm tra Định thời (FE-2A)
- [ ] **Lớp học (`/classes`, `/my-classes`, `/classes/:classId`):**
  - Giảng viên tạo lớp mới sinh mã 8 ký tự kèm nút sao chép; đổi trạng thái lớp (*Đang mở / Đã đóng / Lưu trữ*); duyệt/từ chối yêu cầu tham gia; thêm đồng giảng dạy; gỡ thành viên.
  - Sinh viên gửi yêu cầu tham gia bằng mã lớp (`GET /classes/join-requests/me` theo dõi trạng thái) và nhận thông báo chờ duyệt; tự rời lớp có hộp thoại xác nhận.
  - 5 Tab lớp học hoạt động đầy đủ: *Bảng tin* (đăng/ghim/bỏ ghim/xóa), *Tài liệu lớp* (upload/download/xóa bảo vệ quyền thành viên, tạo Quiz AI trực tiếp từ tài liệu lớp `POST /classes/{id}/quizzes/from-materials`), *Bài tập*, *Bài kiểm tra*, *Thành viên* (sắp xếp theo vai trò ưu tiên).
- [ ] **Bài tập & Chấm điểm (`/assignments`, `/assignments/:assignmentId`):**
  - Hỗ trợ danh sách hàng ngang có bộ lọc; tạo bài tập dạng **`ESSAY`** (kèm tệp đính kèm đề bài) hoặc **`QUIZ`** (tự chấm), cấu hình `showScore` và `showAnswers`.
  - Sinh viên nộp bài (`ESSAY`: văn bản + nhiều tệp với `Idempotency-Key`; `QUIZ`: `/quiz/start` và `/quiz/attempts/{attemptId}/submit`); hiển thị đúng trạng thái *Đúng hạn / Nộp muộn*, khóa form sau khi nộp và hiển thị điểm/đáp án theo đúng cờ `showScore`/`showAnswers`.
  - Giảng viên lọc bài nộp, chấm điểm ($0 \le score \le maxScore$), xem chi tiết từng câu quiz trong modal bài nộp, trả bài (`RETURNED`) và mở lại quyền nộp (`reopen`: `status = RETURNED`, `reopened = true`).
- [ ] **Bài kiểm tra định thời (`/tests`, `/tests/:testId/take`, `/tests/:testId/results`):**
  - Trang `/tests` hiển thị danh sách hàng ngang có bộ lọc màu sắc, hiển thị số lượt làm còn lại và **khóa bài `QUIZ` khi hết lượt**.
  - Hỗ trợ cả bài kiểm tra **`QUIZ`** (JSON) và **`ESSAY`** (multipart kèm tệp đề), cấu hình `showScore`/`showAnswers`.
  - Sinh viên làm bài với đồng hồ đếm ngược theo `deadlineAt`, cảnh báo khi còn dưới 2 phút, gửi kèm `version` và tự động nộp bài khi hết giờ.
  - Giảng viên xem bảng điểm tổng hợp cả lớp, xem trước đề qua `QuizPreviewModal` và tìm kiếm theo tên sinh viên.
- [ ] **Dashboard Giảng viên (`/teacher/dashboard` hoặc `/dashboard` khi đăng nhập `TEACHER`) & Giảng viên mở rộng (`/meetings`, `/class-statistics`):** Hiển thị KPI, tiến độ thu bài, kết quả kiểm tra, danh sách cuộc họp Meet và biểu đồ thống kê lớp.

---

## Phân hệ 4: Chat Thời gian thực & Hệ thống Thông báo (FE-2B)
- [ ] **Chat 2 cột (`/messages`, `/messages/:conversationId`):**
  - Phân biệt rõ *Phòng lớp học phần* (`CLASSROOM`), *Lớp hành chính* (`ADMIN_CLASS`, tự đồng bộ theo `users.administrative_class`) và *Tin nhắn riêng* (`DIRECT`), xem danh sách thành viên (`GET /conversations/{id}/members`), tìm kiếm và mở chat 1-1 (`POST /api/v1/conversations/direct`).
  - Phân trang lịch sử theo **cursor** với nút **"Tải tin nhắn cũ hơn"** giữ nguyên vị trí cuộn.
  - Gửi tin nhắn với `clientMessageId`: hiển thị ngay trạng thái *Đang gửi* $\rightarrow$ *Đã gửi*, chống trùng khi nhận qua `/topic/conversations/{id}`, tự chuyển sang REST fallback khi mất WebSocket và tự động tải bù tin nhắn bị lỡ khi WebSocket kết nối lại.
  - Debounce 500ms gọi `PUT /conversations/{id}/read`; khóa khung chat rõ ràng khi bị lỗi `403` (rời lớp / bị gỡ).
- [ ] **Thông báo (`NotificationContext` + Chuông Header + `/notifications`):**
  - Chuông Header ẩn badge khi `0`, hiển thị `99+` khi `> 99`; mở dropdown 10 thông báo mới nhất; nhận push `/user/queue/notifications` kèm Toast có nút **Xem nhanh**.
  - Trang `/notifications`: lọc *Tất cả / Chưa đọc*, tải thêm theo cursor, đánh dấu đã đọc & điều hướng đúng màn hình đích theo `targetType` + `targetId`.
  - Tab `/notifications/settings`: bật/tắt 2 kênh *Trong ứng dụng* và *Email* theo từng loại sự kiện (`PUT /api/v1/notifications/settings`).

---

## Phân hệ 5: Lịch học Tổng hợp, Import, Google Calendar & AI Study Plan (FE-3A)
- [ ] **Lịch tổng hợp (`/calendar` / `/schedule`):** Chuyển đổi 3 chế độ *Ngày / Tuần / Tháng*, nút *Hôm nay / Trước / Sau*; phân biệt bằng icon + nhãn chữ (*Lịch lớp / Kiểm tra / Cuộc họp / Cá nhân / Google*); hiển thị giờ địa phương và gửi chuẩn UTC lên Backend; tích hợp hiển thị task Study Plan trong ngày kèm toggle hoàn thành nhanh.
- [ ] **Sự kiện & Google Meet (D-06 kiểm soát):** Giảng viên tạo/sửa (`version`)/hủy sự kiện lớp kèm dán link Meet thủ công **hoặc** tự động tạo Google Meet (khi đã cấp quyền `mode=meet` ở Google OAuth); sinh viên quản lý sự kiện cá nhân và chỉ được xem (*Chỉ đọc*) đối với sự kiện lớp; bấm **"Mở link Google Meet"** mở trình duyệt ngoài hệ thống.
- [ ] **Import `.ics` / `.csv`:** Tải tệp CSV mẫu (`calendar-template.csv`); tải tệp xem trước; cảnh báo rõ các mục `hasConflict === true` kèm sự kiện trùng; cho phép tick chọn từng mục trước khi xác nhận nhập.
- [ ] **Google Calendar (Cá nhân chỉ đọc + Meet tùy chọn cho GV/Admin):** Kiểm tra trạng thái (`GET /integrations/google/status` hiện `googleEmail`, `canCreateGoogleMeet`, `scopes`); kết nối OAuth (`mode=read` hoặc `mode=meet`) mở trình duyệt mặc định; đồng bộ về (`POST /integrations/google/sync`); sửa/xóa cục bộ sự kiện Google gắn `locally_modified` không bị ghi đè khi sync lại; nút khôi phục (`POST /personal-events/{id}/reset-google`) và ngắt kết nối (`DELETE /integrations/google`).
- [ ] **Mục tiêu, Nhiệm vụ & AI Study Plan (`/study-plan`):** CRUD mục tiêu (kèm `freeTime`) và nhiệm vụ theo ngày (tick hoàn thành trên `/study-plan`, `/calendar` và `/dashboard`; kiểm tra trạng thái quá hạn `MISSED`); xem trước ngữ cảnh (`GET /ai/study-plans/context-preview`), đề xuất lộ trình qua `useAiJob` (theo 1 mục tiêu hoặc tất cả mục tiêu đang hoạt động `includeAllGoals`), duyệt từng mục theo BR-11 (*Chấp nhận*, *Chỉnh sửa & Chấp nhận*, *Bỏ qua*).

---

## Phân hệ 6: Quản trị Admin, Import Excel, Báo cáo & Đóng gói Electron V2 (FE-3B)
- [ ] **Quản trị Admin (`role === 'ADMIN'`):**
  - `/dashboard`: hiển thị `AdminDashboardPage`.
  - `/admin/users`: Tìm kiếm, lọc vai trò/trạng thái/lớp hành chính, tạo người dùng mới (`POST /users`), sửa thông tin (`PUT /users/{id}`), đặt lại mật khẩu (`PUT /users/{id}/password`), đổi vai trò & khóa/mở khóa tài khoản có hộp thoại xác nhận; **Import Excel SV/GV 2 bước** (`UserExcelImportModal`, template từ `GET /admin/imports/{students|teachers}/template` hoặc `docs/sample-imports/`).
  - `/admin/classes`: Quản lý danh sách lớp toàn hệ thống, tạo lớp, xem chi tiết (`AdminClassDetailModal`), sửa lớp, chuyển chủ nhiệm (`PUT /owner`), thêm đồng giảng dạy, gỡ thành viên, khóa/mở/lưu trữ lớp (`PUT /status`); **Import Excel Thời khóa biểu 2 bước** (`TimetableImportModal` kiểm tra trùng giờ GV/SV với `mau_thoi_khoa_bieu.xlsx` & `mau_thoi_khoa_bieu_trung_gio.xlsx`).
  - `/admin/reports`, `/admin/settings`, `/admin/audit-logs`: Lọc & xử lý báo cáo (`OPEN` $\rightarrow$ `RESOLVED`); cấu hình `AI_DAILY_QUOTA_PER_USER`, `MAX_UPLOAD_FILE_SIZE_MB` *(lưu ý: giá trị hiện lưu & validate trong DB nhưng `FileStorageServiceImpl` đang áp cố định 20MB)*, công tắc `GOOGLE_ALLOW_PERSONAL_ACCOUNTS`; tra cứu `audit-logs`.
- [ ] **Gửi báo cáo / góp ý (`POST /api/v1/reports`):** Mở được từ menu tài khoản Header hoặc footer Sidebar trên mọi vai trò.
- [ ] **Bảo mật & Đóng gói Electron V2:**
  - `electron/main.ts` bật `contextIsolation: true`, `nodeIntegration: false`, `sandbox: true`; kiểm tra `assertTrustedSender` cho IPC `savedAccounts`; chỉ mở `http://` & `https://` qua `shell.openExternal`.
  - `vite.config.ts` cấu hình `base: './'` và dùng `HashRouter` không lỗi đường dẫn khi mở bằng `file://`.
  - Các file `desktop/.env`, `desktop/.env.example`, `desktop/.env.production` khai báo đủ `VITE_API_BASE_URL` và `VITE_WS_URL`.
  - Kiểm tra build production & đóng gói:
    - `npm --prefix desktop run build` (pass `tsc && vite build`).
    - `npm --prefix desktop run electron:build:win` (tạo bộ cài `.exe` NSIS trên Windows).
    - `npm --prefix desktop run electron:build:linux` (tạo `.AppImage` trên Linux).
    - `npm --prefix desktop run electron:build:mac` (tạo `.dmg` trên macOS).
