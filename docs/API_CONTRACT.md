# StudyNest — AI Study Assistant API Contract (V2)

Tài liệu hợp đồng API chính thức cho kiến trúc **Modular Monolith V2** — bao phủ đầy đủ **10 module nghiệp vụ + `common` + `config`**, **26 controller** (**195** endpoint REST — gồm 1 endpoint đăng ký công khai đã vô hiệu hóa — và **1** STOMP `@MessageMapping` = **196 mapping**) cùng **53 bảng MySQL/Flyway** (`V1–V6`, `V10–V16`).
Chi tiết JSON request/response cho từng phân hệ mở rộng nằm tại [`docs/api/`](api/): `classroom_assignment.md`, `chat_notification.md`, `schedule_meeting.md`, `rag_flashcards_plan.md`, `admin.md`.

---

## Phần 1: Quy ước chung V2

- **REST Base URL:** `http://localhost:8080/api/v1` (Production: `https://{host}/api/v1`)
- **WebSocket STOMP Endpoint:**
    - SockJS: `http://localhost:8080/ws` (`ws://localhost:8080/ws/websocket`)
    - Native WebSocket: `ws://localhost:8080/ws-native`
    - Kênh gửi (`SEND`): `/app/conversations/{id}/messages`
    - Kênh nhận (`SUBSCRIBE`): `/user/queue/ai-jobs`, `/user/queue/notifications`, `/topic/conversations/{id}`
    - Xác thực kết nối STOMP bằng header `Authorization: Bearer <accessToken>` trong `CONNECT` frame.
- **Định dạng dữ liệu:**
    - JSON UTF-8, thụt lề chuẩn **4 spaces**.
    - Thời gian chuẩn **ISO-8601 UTC**: `yyyy-MM-dd'T'HH:mm:ss'Z'` hoặc có mili-giây `yyyy-MM-dd'T'HH:mm:ss.SSS'Z'` (ví dụ: `2026-11-25T08:30:00Z`).
    - Khóa chính dạng số 64-bit (`Long`) cho hầu hết tài nguyên; UUID v4 (`String`, 36 ký tự) cho `ai_jobs.id` và `Idempotency-Key`.
- **Xác thực (JWT + Refresh Token xoay vòng):**
    - Header: `Authorization: Bearer <accessToken>`
    - `accessToken`: thời hạn ngắn **15 phút** (`900` giây).
    - `refreshToken`: thời hạn **7 ngày** (`604800` giây), xoay vòng khi làm mới (`POST /auth/refresh`) — token cũ bị thu hồi ngay sau khi cấp cặp mới.
- **Phân trang:**
    - **Offset-based** (danh sách khóa học, tài liệu, quiz, lịch sử làm bài, người dùng):
      `?page=0&size=20&sort=createdAt,desc`
      Trả về `meta`: `page`, `size`, `totalElements`, `totalPages`, `nextCursor: null`.
    - **Cursor-based** (tin nhắn chat, thông báo, lịch sử chat AI):
      `?cursor=<id>&limit=30`
      Trả về `meta`: `size`, `nextCursor` (null nếu đã hết dữ liệu).
- **Chống xử lý lặp (`Idempotency-Key`):**
    - Header: `Idempotency-Key: <uuid>` bắt buộc với thao tác nhạy cảm gửi lại: nộp bài quiz (`POST /quizzes/{id}/attempts/{attemptId}/submit`), nộp bài tập, tạo sự kiện, gửi tin nhắn REST.
    - Nếu gửi lại cùng `Idempotency-Key`, cùng `userId` và `endpoint`, hệ thống trả về kết quả đã xử lý trước đó mà không tạo bản ghi trùng.
- **Khóa đồng thời lạc quan (`version` / `If-Match`):**
    - Các tài nguyên có `version` (user profile, course, quiz, quiz attempt, assignment, event) khi `PUT`/`PATCH` gửi `version` trong body hoặc header `If-Match: "<version>"`.
    - Nếu `version` không khớp với DB, Backend trả `409 Conflict` (`VERSION_CONFLICT`).
- **Tác vụ AI bất đồng bộ & Streaming:**
    - Các endpoint sinh nội dung AI nặng (`POST /ai/summaries`, `POST /ai/explanations`, `POST /ai/quizzes`, `POST /ai/flashcards`, `POST /ai/study-plans`, `POST /classes/{id}/quizzes/from-materials`) trả `202 Accepted` kèm `jobId` và `status: "PENDING"`.
    - Client theo dõi bằng polling `GET /ai/jobs/{jobId}` hoặc lắng nghe sự kiện WebSocket `/user/queue/ai-jobs`.
    - Hỏi đáp Grounded Chat hỗ trợ thêm streaming **SSE** (`text/event-stream`) tại `POST /ai/chats/{chatId}/messages/stream`.
- **Upload file:** `multipart/form-data`, kiểm tra extension (`PDF`, `DOCX`, `TXT` tối đa 20MB cho tài liệu; `PNG`, `JPG`, `JPEG`, `WEBP` tối đa 5MB cho ảnh qua `/uploads/image`), MIME type thực tế và làm sạch tên file ở Backend.

### 1.1 Cấu trúc phản hồi chuẩn `ApiResponse<T>` V2

#### Thành công (có hoặc không có `meta`)
```json
{
    "success": true,
    "data": {
        "id": 12
    },
    "meta": {
        "page": 0,
        "size": 20,
        "totalElements": 135,
        "totalPages": 7,
        "nextCursor": null
    },
    "traceId": "b7c14a9e82f04d31"
}
```
*(Trường `meta` chỉ xuất hiện ở các endpoint có phân trang; trường `error` được lược bỏ khi thành công).*

#### Lỗi (chuẩn hóa từ `GlobalExceptionHandler`, tuyệt đối không lộ stack trace hay SQL nội bộ)
```json
{
    "success": false,
    "error": {
        "code": "VALIDATION_ERROR",
        "message": "Dữ liệu đầu vào không hợp lệ.",
        "fields": [
            {
                "field": "email",
                "message": "Email không đúng định dạng"
            }
        ]
    },
    "traceId": "b7c14a9e82f04d31"
}
```

### 1.2 Bảng mã HTTP & Mã lỗi nghiệp vụ

| HTTP | Ý nghĩa | Mã lỗi nghiệp vụ (`error.code`) |
| :--- | :--- | :--- |
| `200` | Thành công | — |
| `201` | Tạo mới thành công | — |
| `202` | Đã tiếp nhận tác vụ bất đồng bộ | — |
| `400` | Dữ liệu không hợp lệ / file sai định dạng | `VALIDATION_ERROR`, `BAD_REQUEST`, `FILE_TYPE_NOT_ALLOWED`, `FILE_TOO_LARGE`, `INVALID_FILE_NAME`, `INVALID_FORMAT` |
| `401` | Chưa đăng nhập / token sai hoặc hết hạn | `UNAUTHENTICATED`, `TOKEN_EXPIRED`, `TOKEN_INVALID`, `REFRESH_TOKEN_INVALID`, `BAD_CREDENTIALS` |
| `403` | Không đủ quyền / tài khoản bị khóa / đăng ký tắt | `FORBIDDEN`, `NOT_RESOURCE_OWNER`, `NOT_CLASS_MEMBER`, `NOT_CONVERSATION_MEMBER`, `ACCOUNT_LOCKED`, `ACCOUNT_DISABLED`, `REGISTRATION_DISABLED` |
| `404` | Không tìm thấy tài nguyên | `NOT_FOUND`, `USER_NOT_FOUND`, `COURSE_NOT_FOUND`, `CHAPTER_NOT_FOUND`, `TOPIC_NOT_FOUND`, `MATERIAL_NOT_FOUND`, `QUIZ_NOT_FOUND`, `FLASHCARD_DECK_NOT_FOUND`, `FLASHCARD_NOT_FOUND`, `ATTEMPT_NOT_FOUND`, `AI_JOB_NOT_FOUND`, `AI_SUMMARY_NOT_FOUND`, `AI_CHAT_NOT_FOUND`, `QUESTION_NOT_FOUND`, `CLASS_NOT_FOUND`, `CLASS_CODE_INVALID`, `JOIN_REQUEST_NOT_FOUND`, `CLASS_POST_NOT_FOUND`, `CLASS_MATERIAL_NOT_FOUND`, `ASSIGNMENT_NOT_FOUND`, `ASSIGNMENT_ATTACHMENT_NOT_FOUND`, `SUBMISSION_NOT_FOUND`, `SUBMISSION_FILE_NOT_FOUND`, `CLASS_TEST_NOT_FOUND`, `EVENT_NOT_FOUND`, `CALENDAR_IMPORT_NOT_FOUND`, `EXTERNAL_ACCOUNT_NOT_FOUND`, `GOAL_NOT_FOUND`, `TASK_NOT_FOUND`, `STUDY_PLAN_NOT_FOUND`, `STUDY_PLAN_ITEM_NOT_FOUND`, `NOTIFICATION_NOT_FOUND`, `CONVERSATION_NOT_FOUND`, `MESSAGE_NOT_FOUND`, `REPORT_NOT_FOUND`, `SETTING_NOT_FOUND`, `ENDPOINT_NOT_FOUND` |
| `405` | Phương thức HTTP không hỗ trợ | `METHOD_NOT_ALLOWED` |
| `409` | Xung đột dữ liệu / phiên bản / trùng lặp | `CONFLICT`, `EMAIL_EXISTS`, `USER_CODE_EXISTS`, `ASSIGNMENT_ALREADY_SUBMITTED`, `QUIZ_ALREADY_SUBMITTED`, `VERSION_CONFLICT`, `JOIN_REQUEST_EXISTS`, `ALREADY_CLASS_MEMBER`, `SCHEDULE_CONFLICT`, `IDEMPOTENCY_CONFLICT` |
| `422` | Không thể xử lý theo quy tắc nghiệp vụ | `UNPROCESSABLE_ENTITY`, `ASSIGNMENT_CLOSED`, `TEXT_NOT_EXTRACTED`, `SCANNED_DOCUMENT_UNSUPPORTED`, `AI_OUTPUT_INVALID`, `ATTEMPT_EXPIRED`, `MAX_ATTEMPTS_REACHED`, `TEST_WINDOW_CLOSED`, `GOOGLE_MEET_NOT_CONNECTED`, `GOOGLE_MEET_PERMISSION_REQUIRED` |
| `429` | Vượt giới hạn tần suất / hạn mức AI (kèm `Retry-After`) | `RATE_LIMITED`, `AI_QUOTA_EXCEEDED` |
| `502` | Dịch vụ ngoài (AI Provider, Google, SMTP) lỗi | `AI_PROVIDER_ERROR`, `GOOGLE_API_ERROR`, `EMAIL_DELIVERY_ERROR` |
| `504` | Dịch vụ ngoài quá thời gian chờ | `AI_TIMEOUT`, `EXTERNAL_API_TIMEOUT` |
| `500` | Lỗi hệ thống không mong muốn | `INTERNAL_ERROR` |

---

## Phần 2: Chi tiết API các module Đợt 1

### 2.1 Identity & Auth (`/auth`, `/users`)

#### `POST /auth/register` — Đăng ký tài khoản công khai (**Đã vô hiệu hóa**)
Endpoint vẫn tồn tại để trả lỗi chuẩn cho client cũ nhưng **luôn từ chối** với `403 Forbidden` (`error.code = "REGISTRATION_DISABLED"`, thông điệp: *"Hệ thống không cho phép tự đăng ký. Vui lòng liên hệ Quản trị viên."*). Tài khoản người dùng do Quản trị viên tạo qua `POST /users` hoặc import Excel qua `/admin/imports/{students|teachers}/*`.

#### `POST /auth/login` — Đăng nhập (`Pub`)
- **Request:**
```json
{
    "email": "sv01@actvn.edu.vn",
    "password": "StrongPassword@123"
}
```
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
        "refreshToken": "d41f9b7e-6c2a-4f3b-9a1e-8c7d2f1b4e5a",
        "tokenType": "Bearer",
        "expiresIn": 900,
        "user": {
            "id": 12,
            "email": "sv01@actvn.edu.vn",
            "fullName": "Nguyễn Văn A",
            "role": "STUDENT",
            "status": "ACTIVE",
            "avatarUrl": null,
            "version": 0
        }
    },
    "traceId": "9f12c0a17b8e4c12"
}
```

#### `POST /auth/refresh` — Làm mới & xoay vòng Refresh Token (`Pub`)
- **Request:**
```json
{
    "refreshToken": "d41f9b7e-6c2a-4f3b-9a1e-8c7d2f1b4e5a"
}
```
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "accessToken": "eyJhbGciOiJIUzI1NiJ9.new...",
        "refreshToken": "7a31e0c4-2d88-4b71-8e1f-9b0d12a34c56",
        "tokenType": "Bearer",
        "expiresIn": 900
    },
    "traceId": "9f12c0a17b8e4c13"
}
```

#### `POST /auth/logout` — Đăng xuất & thu hồi Refresh Token (`All`)
- **Request:**
```json
{
    "refreshToken": "7a31e0c4-2d88-4b71-8e1f-9b0d12a34c56"
}
```
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": null,
    "traceId": "9f12c0a17b8e4c14"
}
```

#### `GET /users/me` — Xem hồ sơ cá nhân (`All`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "id": 12,
        "email": "sv01@actvn.edu.vn",
        "fullName": "Nguyễn Văn A",
        "userCode": "CT080101",
        "administrativeClass": "CT8A",
        "role": "STUDENT",
        "status": "ACTIVE",
        "avatarUrl": "https://cdn.example.com/avatars/12.png",
        "mustChangePassword": false,
        "version": 1,
        "createdAt": "2026-11-25T08:30:00Z",
        "updatedAt": "2026-11-25T09:00:00Z"
    },
    "traceId": "9f12c0a17b8e4c15"
}
```

#### `PUT /users/me` — Cập nhật hồ sơ cá nhân (`All`)
- **Request:**
```json
{
    "fullName": "Nguyễn Văn An",
    "avatarUrl": "https://cdn.example.com/avatars/12-v2.png",
    "version": 1
}
```
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "id": 12,
        "email": "sv01@actvn.edu.vn",
        "fullName": "Nguyễn Văn An",
        "role": "STUDENT",
        "status": "ACTIVE",
        "avatarUrl": "https://cdn.example.com/avatars/12-v2.png",
        "version": 2,
        "createdAt": "2026-11-25T08:30:00Z",
        "updatedAt": "2026-11-25T09:15:00Z"
    },
    "traceId": "9f12c0a17b8e4c16"
}
```

#### `PUT /users/me/password` — Đổi mật khẩu (`All`)
- **Request:**
```json
{
    "currentPassword": "StrongPassword@123",
    "newPassword": "NewStrongPassword@456"
}
```
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": null,
    "traceId": "9f12c0a17b8e4c17"
}
```

---

### 2.2 Course, Chapter & Topic (`/courses`, `/chapters`, `/topics`)

#### `GET /courses?page=0&size=20&sort=createdAt,desc` — Danh sách khóa học (`S`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": [
        {
            "id": 101,
            "name": "Mạng máy tính",
            "description": "Kiến trúc tầng giao vận, định tuyến và an toàn mạng",
            "chapterCount": 5,
            "materialCount": 14,
            "version": 0,
            "createdAt": "2026-11-25T08:35:00Z",
            "updatedAt": "2026-11-25T08:35:00Z"
        }
    ],
    "meta": {
        "page": 0,
        "size": 20,
        "totalElements": 1,
        "totalPages": 1,
        "nextCursor": null
    },
    "traceId": "a1b2c3d4e5f60001"
}
```

#### `POST /courses` — Tạo khóa học mới (`S`)
- **Request:**
```json
{
    "name": "Mạng máy tính",
    "description": "Kiến trúc tầng giao vận, định tuyến và an toàn mạng"
}
```
- **Response `201 Created`:**
```json
{
    "success": true,
    "data": {
        "id": 101,
        "name": "Mạng máy tính",
        "description": "Kiến trúc tầng giao vận, định tuyến và an toàn mạng",
        "chapterCount": 0,
        "materialCount": 0,
        "version": 0,
        "createdAt": "2026-11-25T08:35:00Z",
        "updatedAt": "2026-11-25T08:35:00Z"
    },
    "traceId": "a1b2c3d4e5f60002"
}
```

#### `GET /courses/{courseId}` — Chi tiết khóa học kèm danh sách chương & chủ đề (`S`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "id": 101,
        "name": "Mạng máy tính",
        "description": "Kiến trúc tầng giao vận, định tuyến và an toàn mạng",
        "version": 0,
        "createdAt": "2026-11-25T08:35:00Z",
        "updatedAt": "2026-11-25T08:35:00Z",
        "chapters": [
            {
                "id": 201,
                "courseId": 101,
                "title": "Chương 3: Tầng giao vận",
                "position": 1,
                "topics": [
                    {
                        "id": 301,
                        "chapterId": 201,
                        "title": "Giao thức TCP và kiểm soát tắc nghẽn",
                        "position": 1
                    }
                ]
            }
        ]
    },
    "traceId": "a1b2c3d4e5f60003"
}
```

#### `PUT /courses/{courseId}` — Cập nhật khóa học (`S`, kiểm tra `version` hoặc `If-Match`)
- **Request:**
```json
{
    "name": "Mạng máy tính nâng cao",
    "description": "Cập nhật nội dung TCP/UDP và bảo mật tầng giao vận",
    "version": 0
}
```
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "id": 101,
        "name": "Mạng máy tính nâng cao",
        "description": "Cập nhật nội dung TCP/UDP và bảo mật tầng giao vận",
        "chapterCount": 1,
        "materialCount": 2,
        "version": 1,
        "createdAt": "2026-11-25T08:35:00Z",
        "updatedAt": "2026-11-25T09:10:00Z"
    },
    "traceId": "a1b2c3d4e5f60004"
}
```

#### `DELETE /courses/{courseId}` — Xóa mềm khóa học (`S`, gán `deleted_at`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": null,
    "traceId": "a1b2c3d4e5f60005"
}
```

#### `GET /courses/{courseId}/chapters` & `POST /courses/{courseId}/chapters` (`S`)
- **Request (`POST`):**
```json
{
    "title": "Chương 3: Tầng giao vận",
    "position": 1
}
```
- **Response `201 Created`:**
```json
{
    "success": true,
    "data": {
        "id": 201,
        "courseId": 101,
        "title": "Chương 3: Tầng giao vận",
        "position": 1,
        "createdAt": "2026-11-25T08:40:00Z",
        "updatedAt": "2026-11-25T08:40:00Z"
    },
    "traceId": "a1b2c3d4e5f60006"
}
```

#### `PUT /chapters/{chapterId}` & `DELETE /chapters/{chapterId}` (`S`)
- **Request (`PUT`):**
```json
{
    "title": "Chương 3: Tầng giao vận (Transport Layer)",
    "position": 1
}
```
- **Response `200 OK`:** Trả về đối tượng `Chapter` (cho `PUT`) hoặc `data: null` (cho `DELETE`).

#### `GET /chapters/{chapterId}/topics` & `POST /chapters/{chapterId}/topics` (`S`)
- **Request (`POST`):**
```json
{
    "title": "Giao thức TCP và kiểm soát tắc nghẽn",
    "position": 1
}
```
- **Response `201 Created`:**
```json
{
    "success": true,
    "data": {
        "id": 301,
        "chapterId": 201,
        "title": "Giao thức TCP và kiểm soát tắc nghẽn",
        "position": 1,
        "createdAt": "2026-11-25T08:45:00Z",
        "updatedAt": "2026-11-25T08:45:00Z"
    },
    "traceId": "a1b2c3d4e5f60007"
}
```

#### `PUT /topics/{topicId}` & `DELETE /topics/{topicId}` (`S`)
- **Request (`PUT`):**
```json
{
    "title": "So sánh TCP và UDP",
    "position": 2
}
```
- **Response `200 OK`:** Trả về đối tượng `Topic` (cho `PUT`) hoặc `data: null` (cho `DELETE`).

---

### 2.3 Material & Async Extraction (`/courses/{courseId}/materials`, `/materials`)

#### `POST /courses/{courseId}/materials` — Tải tài liệu lên & kích hoạt trích xuất bất đồng bộ (`S`)
- **Content-Type:** `multipart/form-data`
- **Form Fields:**
    - `file`: Binary (`PDF`, `DOCX`, `TXT`, tối đa 20MB)
    - `topicId` (Long, optional)
    - `category` (String, optional: `SLIDE` | `LECTURE_NOTE` | `TEXTBOOK` | `EXERCISE` | `OTHER`)
- **Response `201 Created`:**
```json
{
    "success": true,
    "data": {
        "id": 401,
        "courseId": 101,
        "topicId": 301,
        "fileName": "Mang-may-tinh-chuong-3.pdf",
        "mimeType": "application/pdf",
        "sizeBytes": 2481920,
        "category": "SLIDE",
        "status": "EXTRACTING",
        "pageCount": null,
        "contentHash": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
        "createdAt": "2026-11-25T09:00:00Z",
        "updatedAt": "2026-11-25T09:00:00Z"
    },
    "traceId": "b1c2d3e4f5a60001"
}
```

#### `GET /courses/{courseId}/materials?topicId=&category=&status=&page=0&size=20` — Danh sách tài liệu trong khóa học (`S`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": [
        {
            "id": 401,
            "courseId": 101,
            "topicId": 301,
            "fileName": "Mang-may-tinh-chuong-3.pdf",
            "mimeType": "application/pdf",
            "sizeBytes": 2481920,
            "category": "SLIDE",
            "status": "EXTRACTED",
            "pageCount": 42,
            "createdAt": "2026-11-25T09:00:00Z",
            "updatedAt": "2026-11-25T09:00:05Z"
        }
    ],
    "meta": {
        "page": 0,
        "size": 20,
        "totalElements": 1,
        "totalPages": 1,
        "nextCursor": null
    },
    "traceId": "b1c2d3e4f5a60002"
}
```

#### `GET /materials/{id}` — Chi tiết tài liệu & trạng thái trích xuất (`S`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "id": 401,
        "courseId": 101,
        "topicId": 301,
        "fileName": "Mang-may-tinh-chuong-3.pdf",
        "mimeType": "application/pdf",
        "sizeBytes": 2481920,
        "category": "SLIDE",
        "status": "EXTRACTED",
        "pageCount": 42,
        "chunkCount": 18,
        "contentHash": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
        "errorCode": null,
        "errorMessage": null,
        "createdAt": "2026-11-25T09:00:00Z",
        "updatedAt": "2026-11-25T09:00:05Z"
    },
    "traceId": "b1c2d3e4f5a60003"
}
```

#### `GET /materials/{id}/content?page=0&size=10` — Xem văn bản đã trích xuất theo chunk/trang (`S`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": [
        {
            "chunkId": 880,
            "chunkIndex": 0,
            "pageFrom": 1,
            "pageTo": 3,
            "content": "Chương 3: Tầng giao vận cung cấp dịch vụ truyền thông logic giữa các tiến trình ứng dụng...",
            "tokenCount": 312
        }
    ],
    "meta": {
        "page": 0,
        "size": 10,
        "totalElements": 18,
        "totalPages": 2,
        "nextCursor": null
    },
    "traceId": "b1c2d3e4f5a60004"
}
```

#### `GET /materials/{id}/download` — Tải file gốc (`S`)
- **Response `200 OK`:** Binary Stream với header `Content-Disposition: attachment; filename="Mang-may-tinh-chuong-3.pdf"`.

#### `PUT /materials/{id}` — Cập nhật tên, phân loại hoặc chuyển chủ đề (`S`)
- **Request:**
```json
{
    "fileName": "Slide-Tang-Giao-Van.pdf",
    "topicId": 301,
    "category": "SLIDE"
}
```
- **Response `200 OK`:** Trả về thông tin tài liệu sau cập nhật.

#### `DELETE /materials/{id}` — Xóa mềm tài liệu (`S`, gán `deleted_at`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": null,
    "traceId": "b1c2d3e4f5a60005"
}
```

#### `POST /materials/{id}/reextract` — Trích xuất lại văn bản (`S`)
- **Response `202 Accepted`:**
```json
{
    "success": true,
    "data": {
        "id": 401,
        "status": "EXTRACTING",
        "updatedAt": "2026-11-25T09:20:00Z"
    },
    "traceId": "b1c2d3e4f5a60006"
}
```

#### `GET /materials/classroom-sync/preview` — Xem trước tài liệu lớp có thể đồng bộ (`All`)
Trả về `ClassroomSyncPreviewResponse` gồm `totalClassrooms`, `totalMaterials`, `unsyncedCount` và danh sách `classrooms[]` kèm trạng thái `alreadySynced` / `syncedMaterialId` cho từng tài liệu lớp.

#### `POST /materials/classroom-sync` — Đồng bộ một chiều tài liệu từ lớp học sang kho Tài liệu AI cá nhân (`All`)
- **Request (`SyncClassMaterialsRequest`):** `{ "classIds": [10], "classMaterialIds": [301], "targetCourseId": 101 }`
- **Response `200 OK` (`SyncClassMaterialsResponse`):** `{ "classroomCount", "syncedCount", "skippedCount", "extractionQueuedCount", "materialIds" }`

#### `POST /uploads/image` & `GET /uploads/images/{userId}/{fileName}` — Tải lên & hiển thị ảnh (`All` / `Pub GET`)
- `POST /uploads/image` (`multipart/form-data`, part `file`): Hỗ trợ `PNG`, `JPG`, `JPEG`, `WEBP`, tối đa **5MB**; trả về `ImageUploadResponse` (`url`, `fileName`, `mimeType`, `sizeBytes`).
- `GET /uploads/images/{userId}/{fileName}`: Public GET phục vụ ảnh đại diện / ảnh nội dung.

---

### 2.4 AI Jobs, Summarization, Explanations, Grounded Chat & Feedback (`/ai`)

#### `GET /ai/jobs/{jobId}` — Kiểm tra trạng thái & kết quả tác vụ AI (`Chủ job`)
- **Response `200 OK` (đang chạy):**
```json
{
    "success": true,
    "data": {
        "jobId": "8f21b3a0-4c1d-4e92-8b77-112233445566",
        "type": "SUMMARY",
        "status": "RUNNING",
        "resultType": null,
        "resultId": null,
        "errorCode": null,
        "errorMessage": null,
        "attempts": 1,
        "createdAt": "2026-11-25T09:30:00Z",
        "finishedAt": null
    },
    "traceId": "c1d2e3f4a5b60001"
}
```
- **Response `200 OK` (hoàn thành):**
```json
{
    "success": true,
    "data": {
        "jobId": "8f21b3a0-4c1d-4e92-8b77-112233445566",
        "type": "SUMMARY",
        "status": "SUCCEEDED",
        "resultType": "SUMMARY",
        "resultId": 77,
        "errorCode": null,
        "errorMessage": null,
        "attempts": 1,
        "createdAt": "2026-11-25T09:30:00Z",
        "finishedAt": "2026-11-25T09:30:06Z"
    },
    "traceId": "c1d2e3f4a5b60002"
}
```

#### `DELETE /ai/jobs/{jobId}` — Hủy tác vụ AI đang chờ/chạy (`Chủ job`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "jobId": "8f21b3a0-4c1d-4e92-8b77-112233445566",
        "status": "CANCELLED"
    },
    "traceId": "c1d2e3f4a5b60003"
}
```

#### `POST /ai/summaries` — Tạo bản tóm tắt tài liệu bất đồng bộ (`S`)
- **Request:**
```json
{
    "materialId": 401,
    "length": "MEDIUM"
}
```
*(Giá trị `length`: `SHORT` | `MEDIUM` | `DETAILED`).*
- **Response `202 Accepted`:**
```json
{
    "success": true,
    "data": {
        "jobId": "8f21b3a0-4c1d-4e92-8b77-112233445566",
        "status": "PENDING"
    },
    "traceId": "c1d2e3f4a5b60004"
}
```

#### `GET /materials/{id}/summaries` & `GET /ai/summaries/{id}` & `DELETE /ai/summaries/{id}` (`S`)
- **Response `200 OK` (`GET /ai/summaries/{id}`):**
```json
{
    "success": true,
    "data": {
        "id": 77,
        "materialId": 401,
        "length": "MEDIUM",
        "content": "### Khái niệm cốt lõi\n- TCP là giao thức hướng kết nối, đảm bảo truyền tin cậy...",
        "model": "gemini-4-hydrogen",
        "promptVersion": "summary-v2.0",
        "createdAt": "2026-11-25T09:30:06Z",
        "updatedAt": "2026-11-25T09:30:06Z"
    },
    "traceId": "c1d2e3f4a5b60005"
}
```

#### `POST /ai/explanations` — Giải thích khái niệm bám sát tài liệu bất đồng bộ (`S`)
- **Request:**
```json
{
    "materialId": 401,
    "concept": "Cơ chế bắt tay ba bước (Three-way Handshake)",
    "contextSnippet": "SYN, SYN-ACK, ACK",
    "allowExternalKnowledge": false
}
```
- **Response `202 Accepted`:**
```json
{
    "success": true,
    "data": {
        "jobId": "7d12e4b0-1122-4455-99aa-bcdef0123456",
        "status": "PENDING"
    },
    "traceId": "c1d2e3f4a5b60006"
}
```

#### `POST /ai/chats` & `GET /ai/chats?courseId=&page=0&size=20` — Tạo & liệt kê phiên chat AI (`S`)
- **Request (`POST`):**
```json
{
    "title": "Hỏi đáp Tầng giao vận",
    "courseId": 101
}
```
- **Response `201 Created`:**
```json
{
    "success": true,
    "data": {
        "id": 501,
        "courseId": 101,
        "title": "Hỏi đáp Tầng giao vận",
        "createdAt": "2026-11-25T09:35:00Z",
        "updatedAt": "2026-11-25T09:35:00Z"
    },
    "traceId": "c1d2e3f4a5b60007"
}
```

#### `GET /ai/chats/{chatId}?cursor=&limit=30` & `DELETE /ai/chats/{chatId}` (`S`)
- **Response `200 OK` (`GET`):**
```json
{
    "success": true,
    "data": {
        "id": 501,
        "courseId": 101,
        "title": "Hỏi đáp Tầng giao vận",
        "messages": [
            {
                "id": 5520,
                "role": "USER",
                "content": "TCP khác UDP ở điểm nào?",
                "grounded": true,
                "sources": [],
                "aiAddedNote": null,
                "createdAt": "2026-11-25T09:36:00Z"
            },
            {
                "id": 5521,
                "role": "ASSISTANT",
                "content": "Theo tài liệu, TCP là giao thức hướng kết nối, đảm bảo thứ tự và kiểm soát tắc nghẽn...",
                "grounded": true,
                "sources": [
                    {
                        "materialId": 401,
                        "fileName": "Mang-may-tinh-chuong-3.pdf",
                        "page": 14,
                        "chunkId": 884
                    }
                ],
                "aiAddedNote": "Phần giải thích thêm của AI: Trong thực tế, UDP thường dùng cho video call do độ trễ thấp.",
                "model": "gemini-4-hydrogen",
                "promptVersion": "grounded-chat-v2.0",
                "createdAt": "2026-11-25T09:36:03Z"
            }
        ]
    },
    "meta": {
        "size": 30,
        "nextCursor": null
    },
    "traceId": "c1d2e3f4a5b60008"
}
```

#### `POST /ai/chats/{chatId}/messages` — Gửi câu hỏi & nhận câu trả lời có trích nguồn (`S`)
- **Request:**
```json
{
    "content": "TCP khác UDP ở điểm nào?",
    "materialIds": [401],
    "allowExternalKnowledge": false
}
```
- **Response `200 OK` (khi tìm thấy căn cứ trong tài liệu):**
```json
{
    "success": true,
    "data": {
        "messageId": 5521,
        "answer": "Theo tài liệu, TCP thiết lập kết nối trước khi truyền, kiểm soát lỗi và luồng; trong khi UDP truyền không kết nối và không đảm bảo thứ tự.",
        "grounded": true,
        "sources": [
            {
                "materialId": 401,
                "fileName": "Mang-may-tinh-chuong-3.pdf",
                "page": 14,
                "chunkId": 884
            }
        ],
        "aiAddedNote": "Phần giải thích thêm của AI: Bạn có thể nhớ TCP = tin cậy, UDP = tốc độ.",
        "model": "gemini-4-hydrogen",
        "promptVersion": "grounded-chat-v2.0",
        "createdAt": "2026-11-25T09:36:03Z"
    },
    "traceId": "c1d2e3f4a5b60009"
}
```
- **Response `200 OK` (khi tài liệu không có thông tin và `allowExternalKnowledge = false`):**
```json
{
    "success": true,
    "data": {
        "messageId": 5523,
        "answer": "Tài liệu hiện tại chưa có thông tin để kết luận",
        "grounded": false,
        "sources": [],
        "aiAddedNote": "Bạn có thể bật tùy chọn tham khảo kiến thức ngoài để AI giải thích mở rộng.",
        "model": "gemini-4-hydrogen",
        "promptVersion": "grounded-chat-v2.0",
        "createdAt": "2026-11-25T09:37:00Z"
    },
    "traceId": "c1d2e3f4a5b60010"
}
```

#### `POST /ai/chats/{chatId}/messages/stream` — Hỏi đáp Grounded Chat theo luồng SSE (`All`)
- **Response `200 OK` (`text/event-stream`):** Trả `SseEmitter` phát từng đoạn nội dung câu trả lời theo luồng từ Gemini (Hybrid RAG: `0.75 * semanticCosine + 0.25 * keywordScore`), kèm nguồn trích dẫn và metadata cuối luồng.

#### `POST /ai/feedback` — Báo câu trả lời AI sai / không bám tài liệu (`S`)
- **Request:**
```json
{
    "targetType": "AI_CHAT_MESSAGE",
    "targetId": 5521,
    "reason": "Trích dẫn nhầm trang 14 thay vì trang 18 và giải thích sai cờ FIN."
}
```
- **Response `201 Created`:**
```json
{
    "success": true,
    "data": {
        "id": 91,
        "targetType": "AI_CHAT_MESSAGE",
        "targetId": 5521,
        "reason": "Trích dẫn nhầm trang 14 thay vì trang 18 và giải thích sai cờ FIN.",
        "status": "OPEN",
        "createdAt": "2026-11-25T09:40:00Z"
    },
    "traceId": "c1d2e3f4a5b60011"
}
```

---

### 2.5 Quiz & Evaluation (`/ai/quizzes`, `/quizzes`, `/attempts`)

#### `POST /ai/quizzes` — Sinh quiz bằng AI bất đồng bộ (`S`, `T`)
- **Request:**
```json
{
    "courseId": 101,
    "materialIds": [401],
    "topicId": 301,
    "title": "Quiz Chương 3: Tầng giao vận",
    "topic": "Tầng giao vận",
    "questionCount": 10,
    "difficulty": "MEDIUM",
    "type": "SINGLE_CHOICE"
}
```
- **Response `202 Accepted`:**
```json
{
    "success": true,
    "data": {
        "jobId": "6a99c1d2-3344-4555-88bb-9900aabbccdd",
        "status": "PENDING"
    },
    "traceId": "d1e2f3a4b5c60001"
}
```

#### `GET /quizzes?courseId=&page=0&size=20` — Danh sách quiz của tôi (`S`, `T`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": [
        {
            "id": 601,
            "courseId": 101,
            "title": "Quiz Chương 3: Tầng giao vận",
            "difficulty": "MEDIUM",
            "questionCount": 10,
            "model": "gemini-4-hydrogen",
            "promptVersion": "quiz-v2.0",
            "version": 0,
            "createdAt": "2026-11-25T09:45:00Z",
            "updatedAt": "2026-11-25T09:45:00Z"
        }
    ],
    "meta": {
        "page": 0,
        "size": 20,
        "totalElements": 1,
        "totalPages": 1,
        "nextCursor": null
    },
    "traceId": "d1e2f3a4b5c60002"
}
```

#### `GET /quizzes/{id}` — Chi tiết quiz chế độ làm bài (ẩn đáp án & giải thích) (`Chủ sở hữu`)
- **Quy tắc bảo mật:** Không bao giờ trả `isCorrect` hoặc `explanation` trước khi nộp bài.
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "id": 601,
        "courseId": 101,
        "title": "Quiz Chương 3: Tầng giao vận",
        "difficulty": "MEDIUM",
        "questionCount": 2,
        "version": 0,
        "questions": [
            {
                "id": 7001,
                "topicId": 301,
                "position": 1,
                "content": "Cơ chế nào giúp TCP điều chỉnh tốc độ gửi theo khả năng nhận của bên đích?",
                "type": "SINGLE_CHOICE",
                "options": [
                    {
                        "id": 8001,
                        "label": "A",
                        "content": "Flow Control (Sliding Window)"
                    },
                    {
                        "id": 8002,
                        "label": "B",
                        "content": "ARP Resolution"
                    },
                    {
                        "id": 8003,
                        "label": "C",
                        "content": "DNS Caching"
                    },
                    {
                        "id": 8004,
                        "label": "D",
                        "content": "ICMP Echo"
                    }
                ]
            }
        ]
    },
    "traceId": "d1e2f3a4b5c60003"
}
```

#### `POST /quizzes/import` — Import câu hỏi Quiz từ CSV/Excel (`TEACHER`, `ADMIN`)
- **Content-Type:** `multipart/form-data` (`file`: `.csv` hoặc `.xlsx`, tùy chọn `title`, `courseId`). Mẫu tham chiếu: `docs/sample-imports/mau_cau_hoi_quiz.csv`.
- **Response `201 Created`:** Trả về `QuizSummaryResponse`.

#### `GET /quizzes/{id}/preview` — Xem trước đầy đủ câu hỏi, đáp án & giải thích (`TEACHER`, `ADMIN`)
- **Response `200 OK`:** Trả về `QuizPreviewResponse` (`id`, `courseId`, `title`, `difficulty`, `questionCount`, `version`, `questions[]`).

#### `PUT /quizzes/{id}` & `DELETE /quizzes/{id}` — Sửa & xóa mềm quiz (`Chủ sở hữu`)
- **Request (`PUT`, kèm `version`):**
```json
{
    "title": "Quiz Chương 3: Tầng giao vận (Cập nhật)",
    "difficulty": "HARD",
    "version": 0
}
```
- **Response `200 OK`:** Trả về thông tin quiz mới (tăng `version`) hoặc `data: null` khi `DELETE` (gán `deleted_at`).

#### `POST /quizzes/{id}/attempts` — Bắt đầu lượt làm bài (`S`)
- **Response `201 Created`:**
```json
{
    "success": true,
    "data": {
        "attemptId": 901,
        "quizId": 601,
        "status": "IN_PROGRESS",
        "startedAt": "2026-11-25T10:00:00Z",
        "deadlineAt": null,
        "maxScore": 10.0,
        "version": 0,
        "answers": []
    },
    "traceId": "d1e2f3a4b5c60004"
}
```

#### `PUT /quizzes/{id}/attempts/{attemptId}` — Lưu nháp đáp án (`S`)
- **Request:**
```json
{
    "version": 0,
    "answers": [
        {
            "questionId": 7001,
            "selectedOptionIds": [8001]
        }
    ]
}
```
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "attemptId": 901,
        "status": "IN_PROGRESS",
        "version": 1,
        "updatedAt": "2026-11-25T10:03:00Z"
    },
    "traceId": "d1e2f3a4b5c60005"
}
```

#### `POST /quizzes/{id}/attempts/{attemptId}/submit` — Nộp bài & tự động chấm điểm (`S`)
- **Headers:** `Idempotency-Key: 3f7e81d0-2c4a-4b11-9e8a-001122334455`
- **Request:**
```json
{
    "version": 1,
    "durationSeconds": 540,
    "answers": [
        {
            "questionId": 7001,
            "selectedOptionIds": [8001]
        }
    ]
}
```
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "attemptId": 901,
        "quizId": 601,
        "status": "SUBMITTED",
        "score": 8.0,
        "maxScore": 10.0,
        "correctCount": 8,
        "totalQuestions": 10,
        "durationSeconds": 540,
        "submittedAt": "2026-11-25T10:09:00Z",
        "details": [
            {
                "questionId": 7001,
                "selectedOptionIds": [8001],
                "correctOptionIds": [8001],
                "correct": true,
                "explanation": "Sliding Window giúp bên nhận thông báo kích thước cửa sổ rwnd để điều tiết lưu lượng."
            }
        ]
    },
    "traceId": "d1e2f3a4b5c60006"
}
```

#### `GET /quizzes/{id}/attempts?page=0&size=20` — Lịch sử các lượt làm bài của quiz (`S`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": [
        {
            "attemptId": 901,
            "status": "SUBMITTED",
            "score": 8.0,
            "maxScore": 10.0,
            "correctCount": 8,
            "totalQuestions": 10,
            "durationSeconds": 540,
            "startedAt": "2026-11-25T10:00:00Z",
            "submittedAt": "2026-11-25T10:09:00Z"
        }
    ],
    "meta": {
        "page": 0,
        "size": 20,
        "totalElements": 1,
        "totalPages": 1,
        "nextCursor": null
    },
    "traceId": "d1e2f3a4b5c60007"
}
```

#### `GET /attempts/{attemptId}` — Xem lại chi tiết lượt làm & giải thích (`S`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "attemptId": 901,
        "quizId": 601,
        "quizTitle": "Quiz Chương 3: Tầng giao vận",
        "status": "SUBMITTED",
        "score": 8.0,
        "maxScore": 10.0,
        "correctCount": 8,
        "totalQuestions": 10,
        "durationSeconds": 540,
        "submittedAt": "2026-11-25T10:09:00Z",
        "questions": [
            {
                "questionId": 7001,
                "position": 1,
                "content": "Cơ chế nào giúp TCP điều chỉnh tốc độ gửi theo khả năng nhận của bên đích?",
                "type": "SINGLE_CHOICE",
                "options": [
                    {
                        "id": 8001,
                        "label": "A",
                        "content": "Flow Control (Sliding Window)",
                        "correct": true
                    },
                    {
                        "id": 8002,
                        "label": "B",
                        "content": "ARP Resolution",
                        "correct": false
                    }
                ],
                "selectedOptionIds": [8001],
                "correct": true,
                "explanation": "Sliding Window giúp bên nhận thông báo kích thước cửa sổ rwnd để điều tiết lưu lượng.",
                "sourceChunkId": 884
            }
        ]
    },
    "traceId": "d1e2f3a4b5c60008"
}
```

---

### 2.6 Learning Analytics & Student Dashboard (`/analytics`, `/dashboard`)

#### `GET /analytics/overview` — Thống kê tổng quan học tập (`S`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "totalCourses": 4,
        "totalMaterials": 18,
        "totalAttempts": 12,
        "averageScore": 7.85,
        "maxScoreScale": 10.0,
        "totalQuestionsAttempted": 120,
        "totalCorrectAnswers": 94,
        "accuracyRate": 78.33
    },
    "traceId": "e1f2a3b4c5d60001"
}
```

#### `GET /analytics/score-trend?from=2026-11-01T00:00:00Z&to=2026-11-25T23:59:59Z&courseId=` — Xu hướng điểm theo thời gian (`S`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": [
        {
            "attemptId": 890,
            "quizId": 601,
            "quizTitle": "Quiz Chương 3: Tầng giao vận",
            "courseId": 101,
            "score": 7.5,
            "maxScore": 10.0,
            "submittedAt": "2026-11-22T14:20:00Z"
        },
        {
            "attemptId": 901,
            "quizId": 601,
            "quizTitle": "Quiz Chương 3: Tầng giao vận",
            "courseId": 101,
            "score": 8.0,
            "maxScore": 10.0,
            "submittedAt": "2026-11-25T10:09:00Z"
        }
    ],
    "traceId": "e1f2a3b4c5d60002"
}
```

#### `GET /analytics/frequent-mistakes?courseId=&limit=10` — Câu sai thường gặp (`S`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": [
        {
            "questionId": 7005,
            "courseId": 101,
            "courseName": "Mạng máy tính",
            "topicId": 301,
            "topicTitle": "Giao thức TCP và kiểm soát tắc nghẽn",
            "questionContent": "Trong TCP Congestion Control, sự kiện Triple Duplicate ACK kích hoạt pha nào?",
            "totalAttempts": 4,
            "wrongCount": 3,
            "accuracyRate": 25.0
        }
    ],
    "traceId": "e1f2a3b4c5d60003"
}
```

#### `GET /analytics/review-topics` — Chủ đề nên ôn tập kèm lý do & mức chắc chắn (`S`)
*(Lưu ý chất lượng AI: nêu lý do và mức chắc chắn dữ liệu, không gán nhãn năng lực người học).*
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": [
        {
            "courseId": 101,
            "courseName": "Mạng máy tính",
            "topicId": 301,
            "topicTitle": "Giao thức TCP và kiểm soát tắc nghẽn",
            "accuracyRate": 45.0,
            "sampleSize": 11,
            "confidence": "HIGH",
            "reason": "Độ chính xác 45.0% qua 11 câu hỏi thuộc chủ đề này trong 3 lượt làm gần nhất.",
            "suggestedMaterialId": 401,
            "suggestedAction": "Ôn lại mục Kiểm soát tắc nghẽn TCP trong tài liệu Mang-may-tinh-chuong-3.pdf."
        }
    ],
    "traceId": "e1f2a3b4c5d60004"
}
```

#### `GET /dashboard/student` — Bảng điều khiển tổng hợp sinh viên (`S`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": {
        "overview": {
            "totalCourses": 4,
            "totalMaterials": 18,
            "averageScore": 7.85,
            "accuracyRate": 78.33
        },
        "recentAttempts": [
            {
                "attemptId": 901,
                "quizId": 601,
                "quizTitle": "Quiz Chương 3: Tầng giao vận",
                "score": 8.0,
                "maxScore": 10.0,
                "submittedAt": "2026-11-25T10:09:00Z"
            }
        ],
        "reviewTopics": [
            {
                "topicId": 301,
                "topicTitle": "Giao thức TCP và kiểm soát tắc nghẽn",
                "confidence": "HIGH",
                "reason": "Độ chính xác 45.0% qua 11 câu hỏi thuộc chủ đề này."
            }
        ],
        "upcomingEvents": [],
        "dueAssignments": [],
        "unreadNotificationCount": 0,
        "todayTasks": []
    },
    "traceId": "e1f2a3b4c5d60005"
}
```
*(Ghi chú: `upcomingEvents`, `dueAssignments`, `unreadNotificationCount`, `todayTasks` mở rộng dữ liệu tương ứng ở Đợt 2, 3, 4, 5).*

---

## Phần 3: Danh mục Endpoint đã triển khai (Đợt 2–6)

Ký hiệu vai trò: `S` = Student, `T` = Teacher, `A` = Admin, `All` = Đã đăng nhập, `TV` = Thành viên lớp/hội thoại.

### 3.1 Classroom — Lớp học (23 endpoints — FR-12)
Chi tiết payload tại [`docs/api/classroom_assignment.md`](api/classroom_assignment.md).

| Method | Endpoint | Vai trò | Mô tả |
| :--- | :--- | :--- | :--- |
| `POST` | `/classes` | `T, A` | Tạo lớp mới (tự sinh mã lớp 8 ký tự duy nhất) |
| `GET` | `/classes` | `All` | Danh sách lớp đang tham gia `ACTIVE` |
| `GET, PUT` | `/classes/{id}` | `TV / T` | Xem chi tiết, cập nhật lớp (có `version`) |
| `PUT` | `/classes/{id}/status` | `T` | Đổi trạng thái lớp (`OPEN`, `CLOSED`, `ARCHIVED`) |
| `POST` | `/classes/join-requests` | `All` | Gửi yêu cầu vào lớp bằng `{ "code": "..." }` |
| `GET` | `/classes/join-requests/me` | `All` | Danh sách yêu cầu tham gia của bản thân |
| `GET` | `/classes/join-requests/{reqId}` | `All` | Chi tiết yêu cầu tham gia lớp |
| `GET` | `/classes/{id}/join-requests` | `T` | Danh sách yêu cầu đang chờ (`PENDING`) |
| `PUT` | `/classes/{id}/join-requests/{reqId}` | `T` | Duyệt (`APPROVED`) hoặc từ chối (`REJECTED`) |
| `GET` | `/classes/{id}/members` | `TV` | Danh sách thành viên lớp (sắp xếp theo vai trò ưu tiên) |
| `POST` | `/classes/{id}/co-teachers` | `T (Chủ nhiệm)` | Thêm giảng viên đồng giảng dạy |
| `DELETE` | `/classes/{id}/members/{userId}` | `T` | Gỡ thành viên khỏi lớp |
| `POST` | `/classes/{id}/leave` | `S, CO_TEACHER` | Tự rời lớp |
| `GET, POST` | `/classes/{id}/posts` | `TV / T` | Bảng tin lớp: xem, đăng bài |
| `PUT` | `/classes/{id}/posts/{postId}/pin` | `T` | Ghim / bỏ ghim thông báo |
| `DELETE` | `/classes/{id}/posts/{postId}` | `T` | Xóa bài đăng bảng tin |
| `GET, POST` | `/classes/{id}/materials` | `TV / T` | Tài liệu lớp (xem, tải lên) |
| `GET` | `/class-materials/{id}/download` | `TV` | Tải tài liệu lớp |
| `DELETE` | `/class-materials/{id}` | `T` | Xóa tài liệu lớp |
| `POST` | `/classes/{id}/quizzes/from-materials` | `T` | Sinh bộ Quiz AI trực tiếp từ tài liệu lớp (`202`) |

### 3.2 Assignment, Test & Teacher Dashboard (26 endpoints — FR-13, FR-14, FR-20)
| Method | Endpoint | Vai trò | Mô tả |
| :--- | :--- | :--- | :--- |
| `POST` | `/classes/{id}/assignments` | `T` | Tạo bài tập (JSON hoặc multipart kèm tệp; `ESSAY`/`QUIZ`; `showScore`/`showAnswers`) |
| `GET` | `/classes/{id}/assignments` | `TV` | Danh sách bài tập của lớp |
| `GET, PUT, DELETE` | `/assignments/{id}` | `TV / T` | Chi tiết, sửa, xóa bài tập |
| `GET` | `/assignments/{id}/attachments/{attachmentId}/download` | `TV` | Tải tệp đính kèm đề bài |
| `POST` | `/assignments/{id}/quiz/start` | `S` | Bắt đầu làm bài tập dạng `QUIZ` |
| `POST` | `/assignments/{id}/quiz/attempts/{attemptId}/submit` | `S` | Nộp & tự chấm bài tập dạng `QUIZ` |
| `POST` | `/assignments/{id}/submissions` | `S` | Nộp bài (JSON hoặc multipart; `Idempotency-Key`; giờ máy chủ quyết định `is_late`) |
| `GET` | `/assignments/{id}/submissions` | `T` | Danh sách bài nộp của sinh viên |
| `GET` | `/assignments/{id}/submissions/me` | `S` | Xem bài nộp & trạng thái của bản thân |
| `GET` | `/submissions/{id}` | `S (chủ), T` | Xem chi tiết bài nộp (kèm `quizAnswers` nếu `QUIZ`) |
| `PUT` | `/submissions/{id}/grade` | `T` | Chấm điểm, nhận xét, trả bài |
| `PUT` | `/submissions/{id}/reopen` | `T` | Mở lại quyền nộp bài (`status=RETURNED`, `reopened=true`) |
| `GET` | `/submissions/{id}/download` | `S (chủ), T` | Tải file bài nộp |
| `POST` | `/classes/{id}/tests` | `T` | Tạo bài kiểm tra định thời (JSON hoặc multipart; `QUIZ`/`ESSAY`; `showScore`/`showAnswers`) |
| `GET` | `/classes/{id}/tests` | `TV` | Danh sách bài kiểm tra |
| `PUT, DELETE` | `/tests/{id}` | `T` | Sửa, xóa bài kiểm tra |
| `POST` | `/tests/{id}/attempts` | `S` | Bắt đầu làm bài kiểm tra (kiểm tra cửa sổ thời gian & số lần) |
| `POST` | `/tests/{id}/attempts/{attemptId}/submit` | `S` | Nộp bài kiểm tra (`Idempotency-Key`, `version`) |
| `GET` | `/tests/{id}/results` | `T, A` | Thống kê kết quả bài kiểm tra cả lớp |
| `GET` | `/dashboard/teacher` | `T, A` | Dashboard giảng viên (lớp, bài sắp đến hạn, tiến độ nộp/chấm) |

### 3.3 Schedule, Meeting & Google Calendar/Meet (18 endpoints — FR-15, FR-16, D-06 kiểm soát)
Chi tiết payload tại [`docs/api/schedule_meeting.md`](api/schedule_meeting.md).

| Method | Endpoint | Vai trò | Mô tả |
| :--- | :--- | :--- | :--- |
| `POST, GET` | `/classes/{id}/events` | `T / TV` | Tạo (hỗ trợ `autoCreateGoogleMeet` & `Idempotency-Key`) / liệt kê sự kiện lớp |
| `PUT, DELETE` | `/events/{id}` | `T` | Đổi lịch, hủy sự kiện (đồng bộ Google Meet nếu có + thông báo outbox) |
| `GET` | `/calendar?from=&to=&view=` | `All` | Lịch tổng hợp (cá nhân, lớp, kiểm tra, họp, Google sync) |
| `POST` | `/calendar/imports/preview` | `All` | Tải `.ics` / `.csv`, xem trước & cảnh báo trùng giờ |
| `POST` | `/calendar/imports/{importId}/confirm` | `All` | Xác nhận nhập lịch |
| `GET` | `/calendar/import-template` | `All` | Tải file CSV mẫu |
| `GET, POST` | `/personal-events` | `All` | Xem, tạo sự kiện cá nhân |
| `PUT, DELETE` | `/personal-events/{id}` | `Chủ` | Sửa, xóa cục bộ (đặt `locallyModified=true` nếu nguồn `GOOGLE`) |
| `POST` | `/personal-events/{id}/reset-google` | `Chủ` | Bỏ cờ chỉnh sửa cục bộ để đồng bộ lại từ Google |
| `GET` | `/integrations/google/authorize?mode=&includeMeetWrite=` | `All` | Khởi tạo OAuth Google (`mode=read` mặc định; `mode=meet` cho `TEACHER`/`ADMIN`) |
| `GET` | `/integrations/google/status` | `All` | Trạng thái kết nối Google, email, quyền tạo Meet, scopes |
| `GET` | `/integrations/google/callback` | `Pub` | Callback OAuth (trả HTML cho trình duyệt hoặc JSON cho API client) |
| `POST` | `/integrations/google/sync` | `All` | Đồng bộ đọc sự kiện từ Google Calendar (giữ `locally_modified`) |
| `DELETE` | `/integrations/google` | `All` | Ngắt kết nối & xóa token Google |

### 3.4 Chat & Notification — Chat thời gian thực & Thông báo (12 REST + 1 STOMP — FR-18, FR-19)
Chi tiết payload tại [`docs/api/chat_notification.md`](api/chat_notification.md).

| Method / Destination | Endpoint | Vai trò | Mô tả |
| :--- | :--- | :--- | :--- |
| `GET` | `/conversations` | `All` | Danh sách phòng chat `DIRECT`, `CLASSROOM`, `ADMIN_CLASS` |
| `GET` | `/conversations/{id}/members` | `TV` | Danh sách thành viên đang hoạt động trong cuộc trò chuyện |
| `POST` | `/conversations/direct` | `All` | Mở hoặc lấy hội thoại 1-1 (`{ "userId": ... }`) |
| `GET` | `/conversations/{id}/messages?cursor=&limit=` | `TV` | Lịch sử tin nhắn (phân trang cursor, tải bù khi reconnect) |
| `POST` | `/conversations/{id}/messages` | `TV` | Gửi tin nhắn qua REST dự phòng (`clientMessageId`) |
| `PUT` | `/conversations/{id}/read` | `TV` | Đánh dấu đã đọc đến `lastReadMessageId` |
| `STOMP SEND` | `/app/conversations/{id}/messages` | `TV` | Gửi tin nhắn thời gian thực (`{ "clientMessageId", "content" }`) |
| `STOMP SUB` | `/topic/conversations/{id}` | `TV` | Nhận tin nhắn mới trong phòng chat |
| `GET` | `/notifications?cursor=&unread=` | `All` | Danh sách thông báo (cursor) |
| `GET` | `/notifications/unread-count` | `All` | Đếm số thông báo chưa đọc |
| `PUT` | `/notifications/{id}/read` | `All` | Đánh dấu đã đọc 1 thông báo |
| `PUT` | `/notifications/read-all` | `All` | Đánh dấu đã đọc tất cả |
| `GET, PUT` | `/notifications/settings` | `All` | Cấu hình bật/tắt kênh `IN_APP` và `EMAIL` (16 loại mặc định) |
| `STOMP SUB` | `/user/queue/notifications` | `All` | Nhận thông báo đẩy thời gian thực |

### 3.5 Flashcard, Goals, Tasks & AI Study Plan (22 endpoints — FR-05, FR-08, FR-17)
Chi tiết payload tại [`docs/api/rag_flashcards_plan.md`](api/rag_flashcards_plan.md).

| Method | Endpoint | Vai trò | Mô tả |
| :--- | :--- | :--- | :--- |
| `POST` | `/ai/flashcards` | `S, T, A` | AI sinh bộ flashcard bất đồng bộ (`202`, live preview) |
| `GET, POST` | `/flashcard-decks` | `All` | Danh sách, tạo bộ flashcard (`courseId` tùy chọn) |
| `GET, PUT, DELETE` | `/flashcard-decks/{id}` | `Chủ` | Xem, sửa, xóa bộ thẻ |
| `POST` | `/flashcard-decks/{id}/cards` | `Chủ` | Thêm flashcard thủ công |
| `GET` | `/flashcard-decks/{id}/review` | `Chủ` | Lấy thẻ đến hạn ôn hôm nay |
| `POST` | `/flashcards/{id}/reviews` | `Chủ` | Ghi mức nhớ (`FORGOT`, `HARD`, `OK`, `EASY`) theo SM-2 |
| `GET, POST` | `/goals` | `All` | Danh sách, tạo mục tiêu học tập |
| `PUT, DELETE` | `/goals/{id}` | `Chủ` | Sửa, xóa mục tiêu |
| `GET, POST` | `/tasks` | `All` | Task theo ngày: xem, tạo |
| `PUT, DELETE` | `/tasks/{id}` | `Chủ` | Sửa, xóa task |
| `PUT` | `/tasks/{id}/complete` | `Chủ` | Đánh dấu hoàn thành / hoàn tác (`DONE`/`TODO`) |
| `GET` | `/ai/study-plans/context-preview` | `S, T, A` | Xem trước ngữ cảnh lập lộ trình (lịch bận, hạn bài tập, chủ đề yếu) |
| `POST` | `/ai/study-plans` | `S, T, A` | AI đề xuất lộ trình học tập (`202`, hỗ trợ `includeAllGoals`) |
| `GET` | `/study-plans/{id}` | `Chủ` | Xem chi tiết đề xuất lộ trình |
| `PUT` | `/study-plans/{id}/items/{itemId}` | `Chủ` | Chấp nhận, chỉnh sửa hoặc từ chối từng mục đề xuất |

### 3.6 Admin, User Admin, Imports & Reports (31 endpoints — FR-11)
Chi tiết payload lớp học, import Excel, báo cáo, cài đặt và audit log tại [`docs/api/admin.md`](api/admin.md).

| Method | Endpoint | Vai trò | Mô tả |
| :--- | :--- | :--- | :--- |
| `GET` | `/users?role=&status=&keyword=&page=0&size=20` | `A` | Quản lý danh sách người dùng |
| `GET` | `/users/administrative-classes` | `A` | Danh sách lớp hành chính hiện có |
| `POST` | `/users` | `A` | Tạo tài khoản người dùng mới (`userCode`, `administrativeClass`) |
| `PUT` | `/users/{id}` | `A` | Cập nhật thông tin người dùng |
| `PUT` | `/users/{id}/password` | `A` | Đặt lại mật khẩu người dùng |
| `PUT` | `/users/{id}/role` | `A` | Phân quyền vai trò (`STUDENT`, `TEACHER`, `ADMIN`) |
| `PUT` | `/users/{id}/status` | `A` | Khóa / mở khóa tài khoản |
| `GET, POST` | `/admin/classes` | `A` | Danh sách / tạo lớp học toàn hệ thống |
| `GET, PUT` | `/admin/classes/{id}` | `A` | Chi tiết / cập nhật thông tin lớp học |
| `PUT` | `/admin/classes/{id}/owner` | `A` | Gán hoặc chuyển giảng viên chủ nhiệm `OWNER_TEACHER` |
| `PUT` | `/admin/classes/{id}/status` | `A` | Khóa / mở / lưu trữ lớp học |
| `GET` | `/admin/classes/{id}/members` | `A` | Danh sách thành viên `ACTIVE` trong lớp |
| `POST` | `/admin/classes/{id}/co-teachers` | `A` | Thêm giảng viên đồng giảng dạy |
| `DELETE` | `/admin/classes/{id}/members/{userId}` | `A` | Gỡ thành viên khỏi lớp & thu hồi phòng chat |
| `GET` | `/admin/imports/{students\|teachers\|timetable}/template` | `A` | Tải tệp mẫu Excel `.xlsx` |
| `POST` | `/admin/imports/{students\|teachers\|timetable}/preview` | `A` | Xem trước & validate Excel (TKB có phát hiện trùng giờ) |
| `POST` | `/admin/imports/{students\|teachers\|timetable}/confirm` | `A` | Xác nhận import vào DB |
| `POST` | `/reports` | `All` | Gửi báo cáo vi phạm / góp ý |
| `GET` | `/admin/reports` | `A` | Danh sách báo cáo vi phạm / báo cáo AI sai |
| `PUT` | `/admin/reports/{id}` | `A` | Xử lý & đóng báo cáo |
| `GET, PUT` | `/admin/settings` | `A` | Cấu hình hệ thống, hạn mức AI, chính sách Google cá nhân |
| `GET` | `/admin/audit-logs` | `A` | Tra cứu nhật ký audit hệ thống |
