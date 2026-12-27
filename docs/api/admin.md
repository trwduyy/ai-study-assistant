# AI Study Assistant (StudyNest) — API Contract Đợt 6: Quản trị hệ thống, Import Excel, Báo cáo & Audit Log (V2)

Tài liệu hợp đồng API chi tiết cho module `admin` (`AdminController` — 14 endpoint, `AdminImportController` — 9 endpoint, `ReportController` — 1 endpoint). *(Các endpoint quản trị người dùng `/api/v1/users/**` thuộc `UserController` được mô tả tại [API_CONTRACT.md](../API_CONTRACT.md).)*

---

## 1. Quy ước chung

- **Base URL:** `http://localhost:8080/api/v1` (Production: `https://{host}/api/v1`)
- **Xác thực:** `Authorization: Bearer <accessToken>` cho toàn bộ endpoint.
- **Định dạng:** JSON UTF-8, thụt lề **4 spaces**, thời gian lưu và trao đổi chuẩn **ISO-8601 UTC** (`yyyy-MM-dd'T'HH:mm:ss'Z'`).
- **Chuẩn phản hồi:** Mọi endpoint trả về `ApiResponse<T>` V2 gồm `success`, `data`, `meta` (khi phân trang), `error` (khi lỗi), `traceId`.
- **Phân quyền cứng:**
    - `All`: Mọi người dùng đã đăng nhập (`POST /reports`).
    - `ADMIN`: Toàn bộ endpoint `/api/v1/admin/**` yêu cầu `ROLE_ADMIN` (`@PreAuthorize("hasRole('ADMIN')")`); tài khoản `STUDENT` hoặc `TEACHER` gọi sẽ bị chặn với `403 FORBIDDEN`.
- **Hạn mức AI hàng ngày (`AI_QUOTA_EXCEEDED`):**
    - Khi tổng số lượt `ai_jobs` và tin nhắn Chat (`USER`) trong ngày UTC hiện tại đạt ngưỡng `AI_DAILY_QUOTA_PER_USER`, các API `/ai/**` trả `429 Too Many Requests` (`code = AI_QUOTA_EXCEEDED`) kèm header `Retry-After` (số giây tới `00:00:00Z` ngày tiếp theo).

---

## 2. Báo cáo từ người dùng (`All`)

### 2.1 `POST /api/v1/reports` — Gửi báo cáo sự cố / vi phạm (`All`)
Cho phép người dùng gửi báo cáo (`AI_INACCURATE`, `CLASS_ABUSE`, `CHAT_ABUSE`, `OTHER`). Ngoài ra, khi người dùng gọi `POST /api/v1/ai/feedback`, hệ thống tự động tạo thêm 1 bản ghi tương ứng trong `reports` với `type = "AI_INACCURATE"`.

- **Request:**
```json
{
    "type": "CLASS_ABUSE",
    "targetType": "CLASSROOM",
    "targetId": 10,
    "detail": "Nội dung bài đăng trong lớp chứa liên kết quảng cáo không phù hợp."
}
```
- **Response `201 Created`:**
```json
{
    "success": true,
    "data": {
        "id": 301,
        "reporterId": 11,
        "reporterName": "Nguyễn Văn A",
        "reporterEmail": "sv01@actvn.edu.vn",
        "type": "CLASS_ABUSE",
        "targetType": "CLASSROOM",
        "targetId": 10,
        "detail": "Nội dung bài đăng trong lớp chứa liên kết quảng cáo không phù hợp.",
        "status": "OPEN",
        "resolutionNote": null,
        "handledById": null,
        "handledByName": null,
        "handledAt": null,
        "createdAt": "2026-11-25T14:40:00Z",
        "updatedAt": "2026-11-25T14:40:00Z"
    },
    "traceId": "r6a1b2c3d4f50001"
}
```

---

## 3. Quản trị lớp học (`/api/v1/admin/classes`, `ADMIN`)

### 3.1 `GET /api/v1/admin/classes?status=&keyword=&subject=&ownerId=&page=0&size=20` — Danh sách lớp toàn hệ thống (`ADMIN`)
Trả về toàn bộ lớp học dùng DTO projection kèm số thành viên `ACTIVE`, tránh N+1 query.

- **Response `200 OK`:**
```json
{
    "success": true,
    "data": [
        {
            "id": 10,
            "code": "K19MANG1",
            "name": "Lập trình Mạng - K19A",
            "description": "Lớp học phần Lập trình Mạng kỳ 1",
            "subject": "Mạng máy tính",
            "status": "OPEN",
            "ownerId": 2,
            "ownerName": "TS. Trần Văn B",
            "ownerEmail": "gv01@actvn.edu.vn",
            "memberCount": 42,
            "version": 1,
            "createdAt": "2026-11-01T08:00:00Z",
            "updatedAt": "2026-11-20T09:15:00Z"
        }
    ],
    "meta": {
        "page": 0,
        "size": 20,
        "totalElements": 1,
        "totalPages": 1
    },
    "traceId": "a6a1b2c3d4f50001"
}
```

### 3.2 `PUT /api/v1/admin/classes/{id}/status` — Khóa / mở / lưu trữ lớp học (`ADMIN`)
Kiểm tra `version` (nếu truyền qua body hoặc header `If-Match`) và ghi `audit_logs` (`ADMIN_CLASSROOM_STATUS_UPDATED`).

- **Request:**
```json
{
    "status": "CLOSED",
    "version": 1
}
```
*(Giá trị `status` hợp lệ: `OPEN`, `CLOSED`, `ARCHIVED`).*
- **Response `200 OK`:** Trả về `AdminClassroomResponse` sau cập nhật với `version` mới.

### 3.3 `GET /api/v1/admin/classes/{id}` — Chi tiết lớp học toàn hệ thống (`ADMIN`)
Trả về `AdminClassroomDetailResponse` gồm thông tin lớp, chủ nhiệm (`owner`), danh sách đồng giảng dạy (`coTeachers`), thống kê (`stats`: `totalActiveMembers`, `studentCount`, `coTeacherCount`, `assignmentCount`, `testCount`, `openReportCount`, `totalReportCount`) và các báo cáo liên quan (`relatedReports`).

### 3.4 `POST /api/v1/admin/classes` — Tạo lớp học mới (`ADMIN`)
Sử dụng `CreateClassroomRequest` (`name`, `description`, `subject`, `avatarUrl`, `startAt`, `endAt`) và gán giảng viên chủ nhiệm (`OWNER_TEACHER`). Trả về `AdminClassroomResponse`.

### 3.5 `PUT /api/v1/admin/classes/{id}` — Cập nhật lớp học & tùy chọn chuyển chủ nhiệm (`ADMIN`)
Hỗ trợ header `If-Match` hoặc `version` trong body:
```json
{
    "name": "Lập trình Mạng - K19A",
    "description": "Cập nhật mô tả",
    "subject": "Mạng máy tính",
    "avatarUrl": null,
    "startAt": "2026-11-01T00:00:00Z",
    "endAt": "2027-03-15T23:59:59Z",
    "ownerId": 2,
    "version": 1
}
```
Trả về `AdminClassroomResponse`.

### 3.6 `PUT /api/v1/admin/classes/{id}/owner` — Gán hoặc chuyển giảng viên chủ nhiệm (`ADMIN`)
Hỗ trợ header `If-Match` hoặc `version` trong body:
```json
{
    "ownerId": 5,
    "version": 1
}
```
Trả về `AdminClassroomDetailResponse` và gửi thông báo `CLASS_OWNER_ASSIGNED`.

### 3.7 `GET /api/v1/admin/classes/{id}/members?role=` — Danh sách thành viên `ACTIVE` (`ADMIN`)
Lọc tùy chọn theo `role` (`OWNER_TEACHER`, `CO_TEACHER`, `STUDENT`), trả về danh sách `ClassMemberResponse` kèm `meta` phân trang.

### 3.8 `POST /api/v1/admin/classes/{id}/co-teachers` — Thêm giảng viên đồng giảng dạy (`ADMIN`)
Request `{ "userId": 5 }`; trả về `ClassMemberResponse` (`CO_TEACHER`).

### 3.9 `DELETE /api/v1/admin/classes/{id}/members/{userId}` — Gỡ thành viên khỏi lớp (`ADMIN`)
Gỡ thành viên khỏi lớp học, thu hồi quyền phòng chat lớp và gửi thông báo `CLASS_MEMBER_REMOVED`. Trả về `200 OK` (`data: null`).

---

## 3A. Import dữ liệu hàng loạt từ Excel (`/api/v1/admin/imports`, `ADMIN`)

Quy trình **2 bước Preview → Confirm** dùng Apache POI đọc tệp `.xlsx`, lưu phiên xem trước vào bảng `admin_imports` (`status = PREVIEW`), kiểm tra lỗi từng dòng (`ImportRowErrorDto`) và cảnh báo trùng giờ đối với thời khóa biểu (`TimetableConflictDto`). Khi xác nhận tạo tài khoản mới sẽ đặt `must_change_password = true` và tự đồng bộ phòng chat lớp hành chính (`ADMIN_CLASS`).

### 3A.1 Import Sinh viên
- `GET /api/v1/admin/imports/students/template` — Tải tệp mẫu Excel `.xlsx` (`byte[]`).
- `POST /api/v1/admin/imports/students/preview` (`multipart/form-data`, part `file`) — Trả về `StudentImportPreviewResponse`:
  `importId`, `fileName`, `totalRows`, `validCount`, `errorCount`, `canConfirm`, `rows[]` (`rowNumber`, `studentCode`, `fullName`, `email`, `administrativeClass`, `valid`, `errors`), `errors[]` (`rowNumber`, `field`, `message`).
- `POST /api/v1/admin/imports/students/confirm` — Body `ConfirmAdminImportRequest`:
```json
{
    "importId": 101,
    "ignoreConflicts": false
}
```
  Trả về `AdminImportConfirmResponse` (`importId`, `importType`, `createdUsers`, `createdClassrooms`, `createdEvents`, `enrolledStudents`, `message`).

### 3A.2 Import Giảng viên
- `GET /api/v1/admin/imports/teachers/template` — Tải tệp mẫu Excel `.xlsx` (`byte[]`).
- `POST /api/v1/admin/imports/teachers/preview` (`multipart/form-data`, part `file`) — Trả về `TeacherImportPreviewResponse`:
  `importId`, `fileName`, `totalRows`, `validCount`, `errorCount`, `canConfirm`, `rows[]` (`rowNumber`, `teacherCode`, `fullName`, `email`, `valid`, `errors`), `errors[]`.
- `POST /api/v1/admin/imports/teachers/confirm` — Body `ConfirmAdminImportRequest`; trả về `AdminImportConfirmResponse`.

### 3A.3 Import Thời khóa biểu & Lớp học
- `GET /api/v1/admin/imports/timetable/template` — Tải tệp mẫu Excel `.xlsx` (`byte[]`).
- `POST /api/v1/admin/imports/timetable/preview` (`multipart/form-data`, part `file`) — Phân tích, gộp lớp học và phát hiện trùng giờ giảng viên/sinh viên (giữa các dòng trong file `IMPORT_FILE` và với lịch hiện có `EXISTING_DB`). Trả về `TimetableImportPreviewResponse`:
  `importId`, `fileName`, `totalRows`, `validRowCount`, `errorCount`, `classroomCount`, `totalEventsToCreate`, `hasConflict`, `canConfirm`, `classGroups[]`, `slots[]`, `errors[]`, `teacherConflicts[]`, `studentConflicts[]`.
- `POST /api/v1/admin/imports/timetable/confirm` — Body `ConfirmAdminImportRequest` (có thể đặt `ignoreConflicts: true` nếu muốn xác nhận dù có cảnh báo trùng giờ). Tạo lớp học, thêm thành viên và sinh chuỗi sự kiện `events`; trả về `AdminImportConfirmResponse`.

*(Các tệp mẫu thực tế để kiểm thử có sẵn tại `docs/sample-imports/`: `mau_sinh_vien_CT8A_CT8B.xlsx`, `mau_giang_vien.xlsx`, `mau_thoi_khoa_bieu.xlsx`, `mau_thoi_khoa_bieu_trung_gio.xlsx`.)*

---

## 4. Quản lý báo cáo (`/api/v1/admin/reports`, `ADMIN`)

### 4.1 `GET /api/v1/admin/reports?status=&type=&page=0&size=20` — Danh sách báo cáo (`ADMIN`)
Hỗ trợ lọc theo `status` (`OPEN`, `RESOLVED`) và `type` (`AI_INACCURATE`, `CLASS_ABUSE`, `CHAT_ABUSE`, `OTHER`).

- **Response `200 OK`:**
```json
{
    "success": true,
    "data": [
        {
            "id": 301,
            "reporterId": 11,
            "reporterName": "Nguyễn Văn A",
            "reporterEmail": "sv01@actvn.edu.vn",
            "type": "AI_INACCURATE",
            "targetType": "AI_CHAT_MESSAGE",
            "targetId": 812,
            "detail": "Câu trả lời trích dẫn sai số trang tài liệu.",
            "status": "OPEN",
            "resolutionNote": null,
            "handledById": null,
            "handledByName": null,
            "handledAt": null,
            "createdAt": "2026-11-25T14:40:00Z",
            "updatedAt": "2026-11-25T14:40:00Z"
        }
    ],
    "meta": {
        "page": 0,
        "size": 20,
        "totalElements": 1,
        "totalPages": 1
    },
    "traceId": "a6a1b2c3d4f50002"
}
```

### 4.2 `PUT /api/v1/admin/reports/{id}` — Xử lý báo cáo (`ADMIN`)
Cập nhật `status` (mặc định `RESOLVED`), `resolutionNote`, `handledBy`, `handledAt` và ghi `audit_logs` (`REPORT_RESOLVED`).

- **Request:**
```json
{
    "status": "RESOLVED",
    "resolutionNote": "Đã kiểm tra nội dung và nhắc nhở giảng viên phụ trách."
}
```
- **Response `200 OK`:** Trả về `ReportResponse` đã cập nhật.

---

## 5. Cấu hình hệ thống (`/api/v1/admin/settings`, `ADMIN`)

### 5.1 `GET /api/v1/admin/settings` — Xem cấu hình hệ thống (`ADMIN`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": [
        {
            "settingKey": "AI_DAILY_QUOTA_PER_USER",
            "settingValue": "50",
            "description": "Số lượt gọi AI tối đa/ngày/người dùng (UTC)",
            "updatedById": null,
            "updatedByName": null,
            "updatedAt": "2026-11-25T00:00:00Z"
        },
        {
            "settingKey": "GOOGLE_ALLOW_PERSONAL_ACCOUNTS",
            "settingValue": "false",
            "description": "Chỉ cho phép tài khoản Học viện trừ khi Admin bật",
            "updatedById": null,
            "updatedByName": null,
            "updatedAt": "2026-11-25T00:00:00Z"
        },
        {
            "settingKey": "MAX_UPLOAD_FILE_SIZE_MB",
            "settingValue": "20",
            "description": "Dung lượng tối đa (MB) cho mỗi tệp tải lên hệ thống",
            "updatedById": null,
            "updatedByName": null,
            "updatedAt": "2026-11-25T00:00:00Z"
        }
    ],
    "traceId": "a6a1b2c3d4f50003"
}
```

### 5.2 `PUT /api/v1/admin/settings` — Cập nhật cấu hình hệ thống (`ADMIN`)
Kiểm tra giá trị hợp lệ theo từng khóa (`AI_DAILY_QUOTA_PER_USER` trong `[1, 100000]`, `MAX_UPLOAD_FILE_SIZE_MB` trong `[1, 500]`; `GOOGLE_ALLOW_PERSONAL_ACCOUNTS` là `true`/`false`), làm mới bộ nhớ đệm cấu hình (TTL 30 giây) và ghi `audit_logs` (`SYSTEM_SETTINGS_UPDATED`).
*(Lưu ý hiện trạng mã nguồn: `MAX_UPLOAD_FILE_SIZE_MB` đã được lưu và validate trong `system_settings`, nhưng tầng lưu tệp `FileStorageServiceImpl` hiện vẫn áp mức cố định 20MB cho tài liệu và 5MB cho ảnh.)*

- **Request:**
```json
{
    "settings": [
        {
            "settingKey": "AI_DAILY_QUOTA_PER_USER",
            "settingValue": "80"
        },
        {
            "settingKey": "GOOGLE_ALLOW_PERSONAL_ACCOUNTS",
            "settingValue": "true"
        }
    ]
}
```
- **Response `200 OK`:** Trả về danh sách `SystemSettingResponse` đầy đủ sau khi cập nhật.

---

## 6. Nhật ký kiểm toán (`/api/v1/admin/audit-logs`, `ADMIN`)

### 6.1 `GET /api/v1/admin/audit-logs?userId=&action=&page=0&size=30` — Tra cứu Audit Log (`ADMIN`)
- **Response `200 OK`:**
```json
{
    "success": true,
    "data": [
        {
            "id": 901,
            "userId": 1,
            "userEmail": "admin@actvn.edu.vn",
            "action": "SYSTEM_SETTINGS_UPDATED",
            "objectType": "SYSTEM_SETTING",
            "objectId": null,
            "metadataJson": {
                "updatedKeys": ["AI_DAILY_QUOTA_PER_USER", "GOOGLE_ALLOW_PERSONAL_ACCOUNTS"]
            },
            "createdAt": "2026-11-25T14:45:00Z"
        }
    ],
    "meta": {
        "page": 0,
        "size": 30,
        "totalElements": 1,
        "totalPages": 1
    },
    "traceId": "a6a1b2c3d4f50004"
}
```
