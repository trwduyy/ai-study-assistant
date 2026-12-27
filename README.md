# StudyNest — AI Study Assistant (V2 — Modular Monolith)

Ứng dụng Desktop đa nền tảng (**Windows, Linux, macOS**) hỗ trợ học tập và giảng dạy (**Organize → Understand → Practice → Evaluate → Improve**) tích hợp AI bám sát tài liệu (**Hybrid RAG**), lớp học trực tuyến, bài tập & bài kiểm tra (`ESSAY` / `QUIZ`), thời khóa biểu đồng bộ Google Calendar & Google Meet, chat thời gian thực, thông báo đa kênh và quản trị dữ liệu nhà trường.

---

## 1. Tổng quan kiến trúc

- **Mô hình:** **Modular Monolith** — Desktop Client gọi REST API, SSE streaming & WebSocket STOMP tới Backend độc lập (tuyệt đối không nhúng JDK/Spring Boot/MySQL vào bộ cài Electron).
- **Frontend (`/desktop`):** Electron `45.4.1` + React `18.3.1` + TypeScript `5.4.5` + Vite `5.2.11` + Tailwind CSS `3.4.3` + `shadcn/ui` (Radix UI) + Recharts + `@stomp/stompjs` / `sockjs-client` + `react-markdown` + `sonner`.
- **Backend (`/backend`):** Java `17` + Spring Boot `3.2.5` + Spring Security (stateless JWT + Refresh Token xoay vòng + RBAC) + Spring Data JPA + WebSocket STOMP + Apache PDFBox `2.0.31` / Apache POI `5.2.5` / iCal4j `3.2.19` / OpenCSV `5.9` + Springdoc OpenAPI `2.5.0` + MySQL `8.0` + Flyway.
- **Database (`/backend/src/main/resources/db/migration`):** MySQL 8.0 (`utf8mb4_unicode_ci`), **53 bảng** quản lý phiên bản schema hoàn toàn bằng **Flyway** (`V1–V6`, `V10–V16`). *(Lưu ý: tệp `database/schema.sql` ở thư mục gốc chỉ là schema cũ thời Phase 1 MVP, không còn được sử dụng.)*

### Cấu trúc 10 module nghiệp vụ + `common` + `config` trong `/backend` (`com.aistudy.assistant`)

| Module | Trách nhiệm |
| :--- | :--- |
| `common` | Base entities (`id`, `createdAt`, `updatedAt`, `deletedAt`, `version`), `ApiResponse<T>` V2, `ErrorCode`, `AppException`, `GlobalExceptionHandler`, `TraceIdFilter`, `AsyncConfig`, `WebSocketConfig` / `WebSocketAuthChannelInterceptor`, `IdempotencyService`, `TokenEncryptionService` (AES-256-GCM) |
| `config` | Cấu hình tài liệu OpenAPI / Swagger UI (`OpenApiConfig`) |
| `identity` | Đăng nhập JWT, xoay vòng refresh token (chống tái sử dụng), khóa tạm 15 phút sau 5 lần sai mật khẩu, hồ sơ người dùng (`user_code`, `administrative_class`, `must_change_password`), quản trị tài khoản & phân quyền. *(Đăng ký công khai đã vô hiệu hóa: `POST /api/v1/auth/register` trả `403 REGISTRATION_DISABLED`.)* |
| `learning` | Khóa học, chương, chủ đề, tài liệu học tập (≤ 20MB), đồng bộ tài liệu từ lớp học (`classroom-sync`), trích xuất & chia chunk, upload ảnh (≤ 5MB), quiz (import CSV/Excel, xem trước đề, làm bài & lưu nháp), flashcard (`courseId` tùy chọn, lặp lại ngắt quãng SM-2), thống kê & gợi ý ôn tập |
| `ai` | Hàng đợi tác vụ AI (`ai_jobs`), worker bất đồng bộ, tóm tắt (Map-Reduce tài liệu dài `> 80.000` ký tự), giải thích nhanh, hỏi đáp bám sát tài liệu (**Hybrid RAG**: `0.75 * semantic + 0.25 * keyword`, cache LRU/TTL, SSE streaming `/messages/stream`, trích nguồn theo trang), sinh quiz/flashcard/lộ trình (live preview tăng dần), báo cáo câu trả lời sai |
| `classroom` | Lớp học, mã lớp 8 ký tự, yêu cầu tham gia (`PENDING/APPROVED/REJECTED`), thành viên, đồng giảng dạy, bảng tin (đăng/ghim/xóa), tài liệu lớp (tải lên/tải về/xóa), tạo quiz AI trực tiếp từ tài liệu lớp |
| `assignment` | Bài tập (`ESSAY` nộp tệp & `QUIZ` tự chấm), nộp bài (giờ máy chủ, `Idempotency-Key`, chống nộp lặp), chấm điểm/trả bài/mở lại quyền nộp, bài kiểm tra định thời (`QUIZ` & `ESSAY`), tùy chọn ẩn/hiện điểm & đáp án (`showScore`, `showAnswers`), Dashboard giảng viên |
| `schedule` | Thời khóa biểu tổng hợp, import `.ics`/`.csv` xem trước & phát hiện trùng giờ, sự kiện cá nhân, đồng bộ Google Calendar (`mode=read` giữ chỉnh sửa cục bộ `locally_modified` + `reset-google`), mục tiêu & task hằng ngày (`TODO`/`DONE`/`MISSED`), duyệt từng mục kế hoạch AI |
| `meeting` | Sự kiện học tập/kiểm tra/họp lớp, hỗ trợ dán link Meet thủ công **hoặc** tự động tạo/cập nhật/hủy phòng **Google Meet** (khi giảng viên/admin cấp thêm quyền `mode=meet`) |
| `chat` | Chat 1-1 (`DIRECT`), phòng chat lớp học phần (`CLASSROOM`) và phòng chat lớp hành chính (`ADMIN_CLASS`, tự đồng bộ) qua WebSocket STOMP + REST fallback, danh sách thành viên hội thoại, phân trang cursor, trạng thái đã đọc |
| `notification` | Transactional Outbox (`IN_APP`, `EMAIL`), worker quét mỗi 5 giây & retry chống trùng (19 loại sự kiện format, 16 loại cài đặt mặc định), nhắc hạn bài tập (24h), nhắc sự kiện (30 phút), nhắc task đến giờ |
| `admin` | Quản trị lớp học toàn hệ thống (tạo/sửa/chi tiết/chuyển chủ nhiệm/đổi trạng thái/đồng giảng dạy/gỡ thành viên), import Excel 2 bước (sinh viên, giảng viên, thời khóa biểu phát hiện trùng giờ), tiếp nhận & xử lý báo cáo (`POST /api/v1/reports` cho mọi vai trò), cấu hình hệ thống & hạn mức AI, tra cứu nhật ký audit (`audit_logs`) |

---

## 2. Bộ luật cứng Backend (`/backend`)

1. **Quản lý Database bằng Flyway & chuẩn UTC:**
    - Bắt buộc `spring.jpa.hibernate.ddl-auto: validate` và `spring.jpa.open-in-view: false`. Mọi thay đổi schema chỉ thực hiện qua file migration Flyway (`V{n}__{mo_ta}.sql`).
    - Mọi bảng đều có `created_at`, `updated_at` kiểu `TIMESTAMP(3)` lưu chuẩn **UTC** (`TimeZone.setDefault("UTC")`, `hibernate.jdbc.time_zone: UTC`).
    - Các bảng có thể cập nhật đồng thời phải có cột `version` (`@Version` optimistic locking).
    - `courses`, `materials`, `quizzes` sử dụng xóa mềm (`deleted_at`) để bảo toàn lịch sử điểm và truy vết.
2. **Phân lớp nghiêm ngặt:**
    - Tách rõ `Controller → Service → Repository → Entity / DTO / Mapper` (và `integration` cho dịch vụ ngoài).
    - **Tuyệt đối không trả JPA `@Entity` ra REST API**, luôn ánh xạ sang DTO. Controller không chứa logic nghiệp vụ.
3. **Quản trị Transaction:**
    - **Tuyệt đối không giữ `@Transactional` mở** khi gọi AI Provider, Google Calendar API, gửi Email SMTP hoặc đọc/ghi file vật lý. Tác vụ nặng phải chạy ngoài transaction (hoặc qua `ai_jobs` / `notification_outbox`).
4. **Chống N+1 Query:**
    - Dùng DTO Projection cho truy vấn danh sách/thống kê.
    - Dùng `@EntityGraph` hoặc `JOIN FETCH` cho quan hệ to-one khi cần; giữ `hibernate.default_batch_fetch_size: 30`.
    - **Không** dùng `JOIN FETCH` trên collection đi kèm phân trang (`Pageable`). Phân trang luôn thực hiện ở tầng database.
5. **Chống Race Condition:**
    - Ràng buộc duy nhất (`UNIQUE`) ở mức database là chốt chặn cuối (`email`, `idempotency_key`, `class_member`, `submission`, `notification_outbox`...).
    - Dùng `@Version` (trả `409 Conflict` khi xung đột), `Idempotency-Key` cho thao tác gửi lại (nộp quiz, nộp bài, tạo sự kiện, gửi tin nhắn).
    - Giờ máy chủ quyết định hạn nộp, trạng thái muộn (`is_late`) và thời gian làm bài kiểm tra.
6. **Chuẩn phản hồi `ApiResponse<T>` V2 & Bảo mật lỗi:**
    - Mọi phản hồi REST dùng `ApiResponse<T>` gồm 5 trường: `success`, `data`, `meta`, `error`, `traceId`.
    - Mọi lỗi qua `GlobalExceptionHandler` chuẩn hóa theo `ErrorCode`, gắn `traceId` từ `TraceIdFilter` (`X-Trace-Id`), **tuyệt đối không lộ stack trace, tên bảng hay thông báo SQL nội bộ**.
    - API Key AI, Google OAuth Secret, SMTP credentials chỉ tồn tại ở Backend.

---

## 3. Bộ luật cứng Frontend (`/desktop`)

1. **TypeScript nghiêm ngặt:** Cấm dùng `any`. Định nghĩa đầy đủ type/interface khớp với `ApiResponse<T>` V2 và DTO của Backend.
2. **UI & Ngôn ngữ:** Ưu tiên hệ thành phần **`shadcn/ui` + Radix UI + Tailwind CSS**. Sử dụng **tiếng Việt phổ thông** nhất quán, rõ trạng thái tải / rỗng / lỗi / thành công, hỗ trợ bàn phím.
3. **Xác thực & Làm mới Token:** HTTP client tập trung tự động gắn `Authorization: Bearer <accessToken>`, tự động gọi `POST /api/v1/auth/refresh` khi gặp `401` (có hàng đợi chống gọi refresh trùng lặp) và chuyển về đăng nhập nếu refresh thất bại.
4. **Tác vụ AI & Electron Security:** Các thao tác AI bất đồng bộ hiển thị trạng thái chờ, chống bấm gửi trùng lặp, xử lý timeout/lỗi rõ ràng. Luôn giữ `contextIsolation: true`, `nodeIntegration: false`, `sandbox: true`; lưu tài khoản chuyển nhanh qua OS keychain (`safeStorage`).

---

## 4. Quy chuẩn code

- **Thụt lề:** Bắt buộc **4 spaces** trên toàn bộ mã nguồn (Java, TypeScript, JSON, YAML, SQL, CSS).
- **Không placeholder:** Không để `TODO` bỏ ngỏ hay code mẫu rỗng khi triển khai module.
- **Đặt tên:** Java (`PascalCase` / `camelCase`), Database (`snake_case`), REST URI (`kebab-case`, số nhiều cho resource).

---

## 5. Chạy nhanh cục bộ (Docker + Flyway + Maven Wrapper)

### Bước 1: Chuẩn bị biến môi trường
```powershell
Copy-Item .env.example .env
# Cập nhật MYSQL_*, JWT_SECRET, GEMINI_API_KEY trong .env
```

### Bước 2: Khởi động MySQL 8.0 bằng Docker
```powershell
docker compose up -d
docker compose ps
```
*(MySQL chạy ở cổng `3307` mặc định, UTF-8 `utf8mb4_unicode_ci`, múi giờ UTC; schema được Flyway tự động migrate khi Backend khởi động).*

### Bước 3: Biên dịch & chạy Backend với Maven Wrapper
```powershell
cd backend
.\mvnw.cmd test-compile
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```
- **Swagger UI:** `http://localhost:8080/swagger-ui.html`
- **API Base URL:** `http://localhost:8080/api/v1`
- **WebSocket STOMP:** `http://localhost:8080/ws` (SockJS) và `ws://localhost:8080/ws-native`
- **Quy mô kiểm thử tự động hiện tại:** 50 file `*Test.java` trong `backend/src/test/java`.
- **Biến môi trường bổ sung** (trong `.env` / `application.yml`): `GEMINI_MODEL` (mặc định `gemini-4-hydrogen`), `GEMINI_EMBEDDING_MODEL` (`text-embedding-004`), `APP_ENCRYPTION_KEY`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI`, `GOOGLE_ALLOW_PERSONAL_ACCOUNTS`, `MAIL_*`. *(Lưu ý: `MAX_UPLOAD_FILE_SIZE_MB` trong `system_settings` đã được lưu/cấu hình bởi Admin, nhưng `FileStorageServiceImpl` hiện đang áp mức cố định 20MB cho tài liệu và 5MB cho ảnh).*

### Bước 4: Chạy Desktop Client (`/desktop`)
```powershell
cd desktop
npm install
npm run electron:dev
```
*(Chế độ web Vite không cần Electron: `npm run dev`. Đóng gói cài đặt: `npm run electron:build:win` / `:linux` / `:mac`. Hoặc chạy nhanh bản demo đã build bằng `.\start-demo.ps1` ở thư mục gốc. Các tệp Excel/CSV mẫu để import nằm trong `docs/sample-imports/`.)*
