# HỒ SƠ TÓM TẮT KỸ THUẬT & NGHIỆP VỤ DỰ ÁN STUDYNEST (AI STUDY ASSISTANT)
> **Mục đích tài liệu:** Tổng hợp đầy đủ, chính xác 100% từ mã nguồn thực tế của dự án **StudyNest** để gửi cho AI hiểu toàn bộ hệ thống và viết **Báo cáo môn học / Báo cáo Đồ án tốt nghiệp** theo đúng chuẩn trình bày của **Học viện Kỹ thuật Mật mã (KMA)** (kết hợp ưu điểm của cả 2 báo cáo mẫu).

---

## 0. HƯỚNG DẪN DÀNH CHO AI KHI SỬ DỤNG FILE NÀY

1. **Nguyên tắc trung thực tuyệt đối:** Chỉ sử dụng các chức năng, công nghệ, phiên bản thư viện, bảng CSDL, cột dữ liệu, endpoint API, thuật toán và số liệu có trong tài liệu này. **Tuyệt đối không tự bịa thêm** bảng CSDL, chức năng chưa triển khai, số liệu khảo sát giả, hoặc tự đánh dấu `"Đạt"` cho các test case kiểm thử tay chưa được người dùng chạy xác nhận.
2. **Nguồn dữ liệu chuẩn:** Toàn bộ thông tin trong tài liệu này được đối chiếu trực tiếp từ mã nguồn Java/TypeScript và schema Flyway hiện tại của dự án — hãy bám sát tuyệt đối tài liệu này.
3. **Văn phong học thuật:** Tiếng Việt chuẩn mực, khách quan, rõ ràng (xưng "em" / "nhóm em" ở Lời cảm ơn, Lời mở đầu, Kết luận; trình bày kỹ thuật khách quan ở các chương nội dung), tuân thủ định dạng đánh số hình/bảng theo chương (`Hình 1.1`, `Hình 2.1`, `Bảng 2.1`...).
4. **Hỗ trợ vẽ sơ đồ:** Với các biểu đồ Use Case, Tuần tự (Sequence), Kiến trúc, ERD trong Chương 2, xuất mã **PlantUML** sạch sẽ (theo đúng tác nhân, controller, service, bảng CSDL được liệt kê dưới đây) để sinh viên có thể kết xuất ảnh chèn trực tiếp vào báo cáo.
5. **Chỗ cần sinh viên tự điền:** Đánh dấu rõ `[TỰ ĐIỀN: ...]` cho thông tin cá nhân (tên sinh viên, MSSV, lớp, giảng viên hướng dẫn, ngày tháng), ảnh chụp màn hình thực tế, kết quả kiểm thử tay và số liệu khảo sát thực tế (nếu có).

---

## 1. THÔNG TIN ĐỊNH DANH & KHUNG BÁO CÁO MẪU (KMA)

### 1.1. Thông tin định danh dự án
- **Tên đề tài đề xuất:** *Xây dựng ứng dụng Desktop hỗ trợ học tập và giảng dạy thông minh tích hợp trí tuệ nhân tạo (StudyNest – AI Study Assistant)*
- **Tên sản phẩm / thương hiệu:** **StudyNest** (`ai-study-assistant-desktop` / `ai-study-assistant-backend`, phiên bản `1.0.0`, kiến trúc **V2 Modular Monolith**)
- **Loại sản phẩm:** Ứng dụng máy tính (Desktop) đa nền tảng (**Windows, Linux, macOS**) kết nối máy chủ trung tâm độc lập (tách biệt hoàn toàn Client – Server, **không** nhúng JDK/Spring Boot/MySQL vào bộ cài Electron).
- **Triết lý & chu trình giá trị cốt lõi:** **Organize → Understand → Practice → Evaluate → Improve** (*Tổ chức học liệu → Hiểu sâu cùng AI bám sát tài liệu → Luyện tập trắc nghiệm & Flashcards → Đánh giá qua bài kiểm tra & thống kê → Cải thiện theo điểm yếu*).

### 1.2. Quy mô mã nguồn thực tế (đã xác minh trực tiếp từ repository)
| Chỉ số | Giá trị thực tế | Ghi chú xác minh |
| :--- | :---: | :--- |
| Module Backend (`com.aistudy.assistant`) | **10 module nghiệp vụ + `common` + `config`** | `admin`, `ai`, `assignment`, `chat`, `classroom`, `identity`, `learning`, `meeting`, `notification`, `schedule` + hạ tầng `common` + `config` |
| File mã nguồn Java (`backend/src/main/java`) | **524 file** | Đã loại trừ file test |
| Số Controller Backend | **26 controller** | 25 REST Controller + 1 WebSocket STOMP Controller (`ChatWebSocketController`) |
| Số Mapping API & WebSocket hoạt động | **196 mapping** | **195** endpoint HTTP REST (194 hoạt động + 1 `POST /auth/register` đã vô hiệu hóa trả `403 REGISTRATION_DISABLED`) + **1** STOMP `@MessageMapping` |
| Số bảng CSDL MySQL (`@Table`) | **53 bảng** | Quản lý bởi Flyway (`V1–V6`, `V10–V16` hiện diện trên repo) + JPA `ddl-auto: validate` |
| File kiểm thử tự động (`backend/src/test`) | **50 file `*Test.java`** | Bao phủ toàn bộ 11 package chính (unit, web/security, repository, service, worker) |
| Trang giao diện Desktop (`desktop/src/pages`) | **32 file `.tsx` (31 màn hình hoạt động + 1 redirect)** | Phục vụ đầy đủ 3 vai trò `STUDENT`, `TEACHER`, `ADMIN` (gồm `DashboardPage` điều phối `TeacherDashboardPage` và `AdminDashboardPage`; `RegisterPage.tsx` chỉ redirect về `/login` kèm thông báo tắt tự đăng ký) |
| Frontend Service client (`desktop/src/services`) | **22 file `.ts`** | Giao tiếp REST (`apiClient.ts` Axios), WebSocket (`wsClient.ts` STOMP/SockJS), lưu token/tài khoản |

### 1.3. Ánh xạ cấu trúc kết hợp từ 2 báo cáo mẫu (Học viện Kỹ thuật Mật mã)
- **Mẫu 1** (*Báo cáo môn học Phát triển phần mềm ứng dụng — Quản lý nhà hàng*, 4 chương): mạnh về mục **1.3 Yêu cầu phi chức năng** (Bảo mật, Hiệu suất, Tính dễ sử dụng), **2.4 Đặc tả Use Case 7 trường**, và **3.2 Kiểm thử ứng dụng dạng bảng Test Case**.
- **Mẫu 2** (*Báo cáo Đồ án tốt nghiệp — Quản lý NCKH & Vượt giờ*, 3 chương + Kết luận): mạnh về **Lời cam đoan**, **Danh mục từ viết tắt**, **Phạm vi và ranh giới hệ thống**, **Phân tích theo nhóm đối tượng**, **2.4 Thiết kế CSDL đầy đủ (ERD + Bảng tổng hợp + Đặc tả từng cột)**, **Chương 3 trình bày chi tiết từng mô-đun** (*Khái quát → Quyền → Chức năng → Quy trình → Giao diện minh họa → Kết quả*), và **Tổng kết cuối mỗi chương**.

| Phần trong báo cáo mới | Nguồn tham chiếu mẫu | Mục cung cấp dữ liệu trong file này |
| :--- | :--- | :--- |
| Trang bìa, Lời cảm ơn, Lời cam đoan | Mẫu 1 + Mẫu 2 | `[TỰ ĐIỀN]` (thông tin SV, GVHD, tên học phần/đồ án) |
| Mục lục, Danh mục hình ảnh, Danh mục bảng | Mẫu 1 + Mẫu 2 | AI tự đánh số theo nội dung viết ra |
| Danh mục từ viết tắt | Mẫu 2 | **Mục 1.4** |
| Lời mở đầu (giới thiệu bài toán + bố cục các chương) | Mẫu 1 + Mẫu 2 | **Mục 2.1, 2.2** |
| **Chương 1: Tổng quan đề tài / Giới thiệu chung** (Thực trạng, Yêu cầu CN & PCN, Phạm vi & Ranh giới, Ý nghĩa, Công nghệ sử dụng, Tổng kết C1) | Mẫu 1 + Mẫu 2 | **Mục 2** |
| **Chương 2: Phân tích và thiết kế hệ thống** (Kiến trúc tổng thể & phân lớp, Tác nhân & RBAC, Use Case tổng quát & chi tiết, Đặc tả Use Case, Biểu đồ tuần tự, Thiết kế CSDL ERD + 53 bảng + chi tiết cột, Giao tiếp API/STOMP/SSE, Tổng kết C2) | Mẫu 1 + Mẫu 2 | **Mục 3** |
| **Chương 3: Xây dựng hệ thống, giao diện và kiểm thử** (Tổ chức mã nguồn, Chi tiết triển khai từng phân hệ + thuật toán, Giao diện 31 màn hình, Worker & Thông báo, Kiểm thử 50 test tự động + bảng Test Case nghiệm thu, Đóng gói & Triển khai, Tổng kết C3) | Mẫu 2 + Mục 3.2 Mẫu 1 | **Mục 4** |
| **Chương 4 / Kết luận** (Kết quả đạt được, Hạn chế, Hướng phát triển) | Mẫu 1 + Mẫu 2 | **Mục 5** |
| Tài liệu tham khảo | Mẫu 1 + Mẫu 2 | **Mục 6** |

### 1.4. Danh mục từ viết tắt
| Từ viết tắt | Giải thích |
| :--- | :--- |
| **ADMIN** | Quản trị viên hệ thống |
| **AES-GCM** | Advanced Encryption Standard – Galois/Counter Mode (mã hóa đối xứng có xác thực) |
| **AI** | Artificial Intelligence (Trí tuệ nhân tạo) |
| **API** | Application Programming Interface (Giao diện lập trình ứng dụng) |
| **BCrypt** | Thuật toán băm mật khẩu thích ứng (Adaptive Cryptographic Hash Function) |
| **CORS** | Cross-Origin Resource Sharing |
| **CRUD** | Create, Read, Update, Delete |
| **CSDL** | Cơ sở dữ liệu |
| **CSV** | Comma-Separated Values |
| **DTO** | Data Transfer Object |
| **ERD** | Entity-Relationship Diagram (Biểu đồ thực thể – liên kết) |
| **HTTP / HTTPS** | HyperText Transfer Protocol (Secure) |
| **ICS** | iCalendar file format (`.ics`) |
| **IPC** | Inter-Process Communication (giao tiếp giữa Main và Renderer process trong Electron) |
| **JPA** | Jakarta Persistence API |
| **JSON** | JavaScript Object Notation |
| **JWT** | JSON Web Token |
| **LLM** | Large Language Model (Mô hình ngôn ngữ lớn) |
| **LRU** | Least Recently Used (chiến lược thay thế bộ nhớ đệm) |
| **NSIS** | Nullsoft Scriptable Install System (trình cài đặt `.exe` trên Windows) |
| **OAuth 2.0** | Khung ủy quyền mở chuẩn công nghiệp |
| **ORM** | Object-Relational Mapping |
| **PDF / DOCX** | Portable Document Format / Office Open XML Word Document |
| **RAG** | Retrieval-Augmented Generation (Sinh văn bản tăng cường truy xuất tài liệu) |
| **RBAC** | Role-Based Access Control (Kiểm soát truy cập theo vai trò) |
| **RDBMS** | Relational Database Management System |
| **REST** | Representational State Transfer |
| **SM-2** | SuperMemo 2 (thuật toán lặp lại ngắt quãng – Spaced Repetition) |
| **SMTP** | Simple Mail Transfer Protocol |
| **SQL** | Structured Query Language |
| **SSE** | Server-Sent Events (luồng dữ liệu một chiều từ server tới client) |
| **STOMP** | Simple Text Oriented Messaging Protocol (giao thức nhắn tin trên WebSocket) |
| **TTL** | Time To Live (thời gian sống của bản ghi trong cache) |
| **UI / UX** | User Interface / User Experience |
| **UML** | Unified Modeling Language |
| **UTC** | Coordinated Universal Time (giờ phối hợp quốc tế) |
| **WS / WSS** | WebSocket (Secure) |
| **XLSX** | Office Open XML Spreadsheet (tệp Excel) |

---

## 2. DỮ LIỆU CHO CHƯƠNG 1: TỔNG QUAN ĐỀ TÀI & CÔNG NGHỆ

### 2.1. Đặt vấn đề & Khảo sát thực trạng
Trong môi trường đại học (ví dụ bối cảnh triển khai theo mô hình nhà trường với mã sinh viên, mã giảng viên và lớp hành chính như `CT8A`, `CT8B`), hoạt động dạy và học gặp nhiều bất cập khi thiếu một nền tảng hợp nhất:
1. **Công cụ phân mảnh:** Sinh viên phải chuyển đổi qua lại giữa kho lưu tài liệu, lịch học/thời khóa biểu, hệ thống giao–nộp bài tập, ứng dụng nhắn tin và các công cụ AI bên ngoài.
2. **AI phổ thông thiếu tính bám sát tài liệu (hallucination):** Hỏi đáp với chatbot LLM bên ngoài không gắn với giáo trình môn học, không chỉ rõ trích dẫn theo số trang/đoạn, dễ trả lời sai lệch hoặc suy diễn ngoài phạm vi bài giảng.
3. **Thiếu vòng lặp học tập khép kín:** Đọc tài liệu, tóm tắt, tự luyện trắc nghiệm, ôn tập flashcard theo chu kỳ trí nhớ và theo dõi điểm yếu chưa được kết nối tự động thành dữ liệu thống kê.
4. **Áp lực vận hành cho giảng viên:** Mất nhiều thời gian soạn câu hỏi trắc nghiệm từ tài liệu bài giảng, duyệt yêu cầu vào lớp, tạo lịch họp trực tuyến, thu/chấm bài, kiểm soát nộp muộn và nhắc hạn thủ công.
5. **Khó khăn quản trị ở cấp trường:** Thiếu công cụ nhập liệu hàng loạt (sinh viên, giảng viên, thời khóa biểu) từ Excel kèm kiểm tra trùng giờ, thiếu kiểm soát hạn mức sử dụng AI theo ngày và thiếu nhật ký kiểm toán (`audit_logs`).

### 2.2. Mục tiêu, Phạm vi & Ý nghĩa đề tài
- **Mục tiêu hệ thống:** Xây dựng một ứng dụng Desktop thống nhất (**StudyNest**) giải quyết trọn vẹn chu trình học tập – giảng dạy – quản trị lớp học – tích hợp trợ lý AI bám sát tài liệu (Hybrid RAG) có trích dẫn nguồn, vận hành ổn định trên kiến trúc Client–Server an toàn, tách biệt.
- **Đối tượng sử dụng (3 vai trò):**
  1. **Sinh viên (`STUDENT`):** Tổ chức khóa học cá nhân, tải tài liệu, học cùng AI (tóm tắt, giải thích, grounded chat, sinh quiz/flashcard/study plan), luyện quiz & SM-2 flashcard, tham gia lớp học, nộp bài tập, làm bài kiểm tra định thời, quản lý lịch học & mục tiêu, chat thời gian thực, nhận thông báo nhắc hạn.
  2. **Giảng viên (`TEACHER`):** Quản lý lớp học (chủ nhiệm `OWNER_TEACHER` & đồng giảng dạy `CO_TEACHER`), duyệt sinh viên vào lớp, đăng bảng tin & tài liệu lớp, tạo quiz từ tài liệu lớp hoặc import Excel/CSV, giao bài tập (tự luận nộp tệp / trắc nghiệm tự chấm), tổ chức bài kiểm tra định thời (trắc nghiệm / tự luận), chấm điểm/trả bài/mở lại quyền nộp, tạo sự kiện lớp tích hợp tự động Google Meet, theo dõi dashboard & thống kê lớp.
  3. **Quản trị viên (`ADMIN`):** Quản lý tài khoản theo mô hình nhà trường (`user_code`, `administrative_class`, tắt đăng ký tự do công khai), import hàng loạt SV/GV/TKB từ Excel (xem trước & phát hiện trùng giờ), quản trị lớp học toàn hệ thống (đổi chủ nhiệm, đổi trạng thái, gỡ/thêm đồng giảng dạy), cấu hình hệ thống & hạn mức AI hằng ngày, xử lý báo cáo phản hồi và tra cứu nhật ký kiểm toán.
- **Hệ thống tích hợp bên ngoài:**
  - **Google Gemini API** (sinh văn bản, streaming SSE, tạo vector embedding).
  - **Google Calendar API v3 & OAuth 2.0** (đồng bộ lịch cá nhân chỉ đọc + tạo sự kiện Google Meet cho lớp học).
  - **Máy chủ Email SMTP** (gửi email thông báo & nhắc hạn tự động qua `notification_outbox`).
  - **Keychain hệ điều hành qua Electron `safeStorage`** (lưu trữ an toàn nhiều tài khoản chuyển đổi nhanh).
- **Trong phạm vi đề tài:**
  - Ứng dụng Desktop đa nền tảng (Windows `.exe`, Linux `.AppImage`, macOS `.dmg`).
  - Hệ thống Backend REST + WebSocket STOMP + SSE streaming + MySQL 8.0/Flyway.
  - 10 phân hệ nghiệp vụ + 1 phân hệ hạ tầng dùng chung (`common`).
- **Ngoài phạm vi đề tài:**
  - Không phát triển ứng dụng di động riêng (iOS/Android) ở giai đoạn hiện tại.
  - Không tự huấn luyện mô hình LLM nội bộ; gọi dịch vụ Gemini qua API.
  - Không nhúng JDK/Spring Boot/MySQL vào bộ cài đặt Desktop.
  - Không tích hợp cổng thanh toán trực tuyến hoặc đồng bộ hai chiều với LMS bên thứ ba (Moodle, Canvas, Blackboard).
  - Không hỗ trợ chế độ ngoại tuyến (offline) toàn phần; yêu cầu kết nối tới Backend trung tâm.
- **Ý nghĩa đề tài:**
  - *Thực tiễn:* Hợp nhất công cụ học tập/giảng dạy, giảm thao tác thủ công, cá nhân hóa việc ôn tập theo dữ liệu thực.
  - *Học thuật:* Áp dụng bài bản kiến trúc Modular Monolith, Hybrid RAG + Citation grounding, thuật toán lặp lại ngắt quãng SM-2, Transactional Outbox, Optimistic Locking, Idempotency Key, AES-256-GCM và WebSocket STOMP.

### 2.3. Xác định yêu cầu chức năng & phi chức năng

#### a) Yêu cầu chức năng (tóm tắt theo 10 phân hệ nghiệp vụ)
1. **Định danh & phân quyền (`identity`):** Đăng nhập JWT + xoay vòng Refresh Token (phát hiện tái sử dụng token), khóa tạm 15 phút khi sai mật khẩu 5 lần, đăng xuất thu hồi token, quản lý hồ sơ/ảnh đại diện, đổi mật khẩu, quản lý người dùng bởi Admin (tắt đăng ký công khai).
2. **Học tập cá nhân & luyện tập (`learning`):** CRUD khóa học → chương → chủ đề; tải lên & trích xuất văn bản bất đồng bộ từ PDF/DOCX/TXT (tối đa 20MB), chia chunk theo trang; đồng bộ tài liệu từ lớp học; quản lý/import quiz từ Excel/CSV; làm bài tự lưu nháp, chấm điểm, xem lịch sử & lời giải; Flashcards + ôn tập lặp lại ngắt quãng SM-2; Dashboard & Analytics điểm số, lỗi sai thường gặp, chủ đề nên ôn tập.
3. **Trợ lý AI bám sát tài liệu (`ai`):** Hàng đợi `ai_jobs` bất đồng bộ (hủy tác vụ, đẩy tiến độ qua STOMP + fallback polling); tóm tắt tài liệu (*Ngắn / Vừa / Chi tiết*, hỗ trợ Map-Reduce tài liệu dài `> 80.000` ký tự); giải thích nhanh khái niệm; hỏi đáp Grounded Chat (streaming SSE, Hybrid RAG, trích dẫn số trang, tách riêng *"Phần giải thích thêm của AI"* khi bật `allowExternalKnowledge`, cảnh báo khi chưa đủ dữ liệu); sinh Quiz & Flashcard AI (có live preview & validator); gợi ý lộ trình học tập AI; báo cáo phản hồi AI sai.
4. **Lớp học trực tuyến (`classroom`):** Tạo lớp (sinh mã lớp), sửa, đổi trạng thái (`OPEN`/`CLOSED`/`ARCHIVED`), gửi/duyệt/từ chối yêu cầu tham gia, quản lý thành viên (sắp xếp theo vai trò ưu tiên), thêm đồng giảng dạy, rời lớp, bảng tin (ghim/bỏ ghim), kho tài liệu lớp, tạo quiz từ tài liệu lớp.
5. **Bài tập, kiểm tra & thống kê giảng viên (`assignment`):** Tạo bài tập (`ESSAY` nộp tệp / `QUIZ` trắc nghiệm tự chấm, tùy chọn `showScore` & `showAnswers`); nộp bài tính hạn & nộp muộn theo giờ máy chủ, chống nộp lặp (`Idempotency-Key`); chấm điểm, trả bài, mở lại quyền nộp; bài kiểm tra định thời (`QUIZ` / `ESSAY`, đồng hồ đếm ngược, giới hạn lượt làm, xáo trộn câu hỏi, tự nộp khi hết giờ); Dashboard giảng viên & thống kê lớp.
6. **Thời khóa biểu, mục tiêu & kế hoạch học tập (`schedule`):** Lịch tổng hợp (Ngày/Tuần/Tháng), sự kiện cá nhân; import `.ics`/`.csv` có xem trước & phát hiện trùng giờ; tích hợp Google Calendar OAuth2 (chỉ đọc, giữ chỉnh sửa cục bộ bằng `locally_modified`, hỗ trợ reset về Google); CRUD mục tiêu học tập & nhiệm vụ hằng ngày; duyệt từng mục kế hoạch học tập AI (*Chấp nhận / Chỉnh sửa / Bỏ qua*).
7. **Sự kiện lớp & họp trực tuyến (`meeting`):** Tạo/cập nhật/hủy sự kiện lớp (`CLASS`, `TEST`, `MEETING`); lưu link họp hoặc tự động tạo phòng **Google Meet** qua Google Calendar API.
8. **Nhắn tin thời gian thực (`chat`):** Chat 1-1 (`DIRECT`), phòng chat lớp học phần (`CLASSROOM`), phòng chat lớp hành chính (`ADMIN_CLASS`, tự đồng bộ thành viên); gửi/nhận tức thời qua WebSocket STOMP + REST fallback; chống trùng bằng `clientMessageId`; đính kèm tệp; phân trang cursor; đồng bộ trạng thái đã đọc.
9. **Thông báo đa kênh & nhắc hạn (`notification`):** Transactional Outbox (`IN_APP`, `EMAIL`), worker quét 5 giây/lần, retry & chống gửi trùng; đẩy realtime `/user/queue/notifications`; tùy chỉnh bật/tắt kênh theo từng loại sự kiện; nhắc hạn tự động (bài tập sắp đến hạn trong 24h, sự kiện trong 30 phút, nhiệm vụ đến giờ).
10. **Quản trị hệ thống (`admin`):** Bảng điều khiển Admin, quản trị lớp học toàn trường, import Excel 2 bước (xem trước → xác nhận) cho danh sách SV, GV và TKB (tự tạo lớp & phát hiện trùng giờ); quản lý báo cáo/góp ý (`POST /api/v1/reports` cho mọi vai trò); cấu hình hệ thống (`AI_DAILY_QUOTA_PER_USER`, `MAX_UPLOAD_FILE_SIZE_MB`, `GOOGLE_ALLOW_PERSONAL_ACCOUNTS`); nhật ký kiểm toán (`audit_logs`).

#### b) Yêu cầu phi chức năng
- **Bảo mật:**
  - Mật khẩu băm bằng **BCrypt**.
  - Xác thực **stateless JWT** (`accessToken` mặc định 15 phút, `refreshToken` 7 ngày, lưu dạng hash trong DB, xoay vòng & phát hiện tái sử dụng).
  - Phân quyền **RBAC** ở cả HTTP (`SecurityConfig`), method security (`@EnableMethodSecurity`), kiểm tra thành viên lớp/hội thoại, và **WebSocket `ChannelInterceptor`** trên `CONNECT`/`SUBSCRIBE`/`SEND`.
  - Mã hóa `refresh_token` Google OAuth bằng **AES-256-GCM** (IV ngẫu nhiên 96-bit, tag 128-bit).
  - Khóa API AI, OAuth secret, SMTP credentials **chỉ lưu ở Backend**, không đặt ở Desktop client.
  - Electron bật `contextIsolation: true`, `nodeIntegration: false`, `sandbox: true`; chặn điều hướng ngoài origin; chỉ mở `http:`/`https:` bằng trình duyệt hệ điều hành; lưu tài khoản chuyển nhanh qua `safeStorage` (OS keychain).
  - Chuẩn hóa lỗi qua `GlobalExceptionHandler` + `traceId` (`X-Trace-Id`), không lộ stack trace, tên bảng hay SQL nội bộ.
- **Hiệu năng & trải nghiệm bất đồng bộ:**
  - Không giữ `@Transactional` mở khi gọi AI Provider, Google API, SMTP hoặc đọc/ghi file.
  - Xử lý tác vụ AI nặng qua `ai_jobs` + worker nền + streaming SSE/STOMP để không treo UI.
  - Bộ nhớ đệm LRU+TTL trong RAM cho query embedding (1.000 mục, TTL 1.800s), material chunk vector (500 mục, TTL 1.800s), giải thích nhanh (500 mục, TTL 3.600s).
  - Chống N+1 query (`open-in-view: false`, `default_batch_fetch_size: 30`, DTO projection / `@EntityGraph` / `JOIN FETCH` hợp lý).
  - Phân trang ở tầng CSDL (`Pageable` cho danh sách, cursor pagination cho chat và thông báo).
- **Toàn vẹn dữ liệu & độ tin cậy:**
  - Toàn bộ thời gian lưu chuẩn **UTC** (`TIMESTAMP(3)`, `TimeZone.setDefault("UTC")`, `hibernate.jdbc.time_zone: UTC`).
  - Giờ máy chủ quyết định hạn nộp, `is_late` và `deadline_at` bài kiểm tra.
  - Chống xung đột đồng thời bằng **Optimistic Locking (`@Version`)** + **ràng buộc `UNIQUE` ở DB** + **`Idempotency-Key`** (nộp quiz, nộp bài, tạo sự kiện, gửi tin nhắn).
  - Xóa mềm (`deleted_at`) cho `courses`, `materials`, `quizzes` để bảo toàn lịch sử điểm và truy vết.
  - Đảm bảo thông báo không thất lạc/gửi trùng qua mẫu **Transactional Outbox** và khóa chống trùng `uk_notification_outbox_dedup`.
- **Tính dễ sử dụng & khả năng bảo trì:**
  - Giao diện hoàn toàn **tiếng Việt phổ thông** nhất quán; có đủ trạng thái loading / empty / error / success, thông báo toast (`sonner`), hỗ trợ phím tắt (`Space` lật thẻ flashcard, `1–4` đánh giá SM-2).
  - Phân tầng rõ ràng, mã hóa kiểu nghiêm ngặt TypeScript, tài liệu hóa OpenAPI/Swagger (`/swagger-ui.html`).

### 2.4. Giới thiệu công nghệ sử dụng (phiên bản chính xác từ `pom.xml`, `package.json`, `application.yml`, `docker-compose.yml`)

| Tầng | Công nghệ / Thư viện | Phiên bản | Vai trò trong dự án |
| :--- | :--- | :---: | :--- |
| **Backend Core** | Java | `17` | Ngôn ngữ chính phía máy chủ |
| | Spring Boot | `3.2.5` | Framework nền (Web, Security, Data JPA, Validation, WebSocket, Mail) |
| | Spring Security + JJWT (`jjwt-api/impl/jackson`) | `0.12.5` | Xác thực stateless JWT, xoay vòng Refresh Token, RBAC, BCrypt |
| | Lombok | `1.18.48` | Giảm mã boilerplate (Builder, Getter/Setter, Logger) |
| | Springdoc OpenAPI (Swagger UI) | `2.5.0` | Tài liệu API tự động tại `/swagger-ui.html` |
| **Xử lý tài liệu & Lịch** | Apache PDFBox | `2.0.31` | Trích xuất văn bản theo trang từ tệp `.pdf` |
| | Apache POI (`poi-ooxml`) | `5.2.5` | Trích xuất `.docx`, đọc/ghi tệp `.xlsx` (import SV/GV/TKB/Quiz, tạo file mẫu) |
| | iCal4j | `3.2.19` | Phân tích tệp lịch `.ics` |
| | OpenCSV | `5.9` | Phân tích tệp lịch và câu hỏi quiz `.csv` |
| **Cơ sở dữ liệu** | MySQL | `8.0` | RDBMS (`InnoDB`, `utf8mb4_unicode_ci`, múi giờ `+00:00`) |
| | Flyway (`flyway-core`, `flyway-mysql`) | theo Boot 3.2.5 | Quản lý phiên bản schema (`ddl-auto: validate`) |
| **Desktop / Frontend** | Electron | `45.4.1` | Vỏ ứng dụng Desktop đa nền tảng, IPC an toàn, `safeStorage` |
| | `electron-builder` | `26.18.0` | Đóng gói `.exe` (NSIS), `.AppImage`, `.dmg` |
| | React / React DOM | `18.3.1` | Thư viện xây dựng giao diện người dùng |
| | TypeScript | `5.4.5` | Kiểm tra kiểu tĩnh nghiêm ngặt |
| | Vite (`@vitejs/plugin-react`) | `5.2.11` | Build tool & dev server (`base: './'` cho `file://`) |
| | Tailwind CSS | `3.4.3` | Utility-first CSS framework |
| | Radix UI (`dialog`, `dropdown-menu`, `select`, `tabs`, `tooltip`) | `1.x–2.x` | Nền tảng UI accessible kiểu `shadcn/ui` |
| | React Router DOM (`HashRouter`) | `6.23.1` | Điều hướng SPA tương thích Electron `file://` |
| | Axios | `1.7.2` | HTTP client tập trung + interceptor refresh token hàng đợi |
| | `@stomp/stompjs` + `sockjs-client` | `7.5.0` / `1.6.1` | Client WebSocket STOMP (chat, thông báo, tiến độ `ai_jobs`) |
| | Recharts | `2.12.7` | Biểu đồ phân tích học tập & thống kê lớp |
| | `react-markdown` + `remark-gfm` | `9.0.1` / `4.0.0` | Render phản hồi Markdown của AI (bảng, danh sách, code) |
| | `lucide-react` / `sonner` | `0.383.0` / `2.0.8` | Hệ thống icon & thông báo toast |
| **AI & Dịch vụ ngoài** | Google Gemini API | `gemini-4-hydrogen` (mặc định cấu hình) | Sinh văn bản, streaming, JSON cấu trúc, hỗ trợ fast/reasoning model riêng |
| | Gemini Embedding Model | `text-embedding-004` | Vector hóa chunk tài liệu & câu hỏi cho Hybrid RAG |
| | Google Calendar API v3 + OAuth 2.0 | REST v3 | Đồng bộ lịch cá nhân chỉ đọc & tự động tạo Google Meet |
| **Hạ tầng & DevOps** | Docker Compose | — | Đóng gói dịch vụ MySQL 8.0 (cổng host `3307`, healthcheck) |
| | Maven Wrapper (`mvnw` / `mvnw.cmd`) | — | Build & chạy test Backend nhất quán |

---

## 3. DỮ LIỆU CHO CHƯƠNG 2: PHÂN TÍCH VÀ THIẾT KẾ HỆ THỐNG

### 3.1. Kiến trúc tổng thể & phân lớp

Hệ thống áp dụng kiến trúc **Client–Server tách biệt**, Backend tổ chức theo **Modular Monolith** (10 module nghiệp vụ + `common` + `config`), tuân thủ phân tầng nghiêm ngặt:
`Controller → Service → Repository → Entity / DTO / Mapper` (kèm `integration` cho dịch vụ ngoài và `worker` cho tác vụ nền).

```plantuml
@startuml
left to right direction
skinparam packageStyle rectangle

package "Desktop Client (/desktop)" {
    component "React 18 + TypeScript + Tailwind/Radix UI\n(31 màn hình, HashRouter)" as UI
    component "Services\n(Axios apiClient + STOMP wsClient)" as SVC
    component "Electron Main Process\n(safeStorage Vault, IPC, shell.openExternal)" as EL
    UI --> SVC
    UI --> EL
}

package "Backend Server (/backend - Spring Boot 3.2.5 Modular Monolith)" {
    component "SecurityFilterChain + TraceIdFilter\n+ WebSocketAuthChannelInterceptor" as SEC
    component "10 Module nghiệp vụ\n(identity, learning, ai, classroom, assignment,\nschedule, meeting, chat, notification, admin)" as MOD
    component "Hạ tầng dùng chung (common)\nApiResponse, ErrorCode, GlobalExceptionHandler,\nIdempotencyService, TokenEncryptionService" as COM
    component "Workers & Schedulers\nAiJobWorker, NotificationWorker,\nDeadline/Event/Task ReminderSchedulers" as WRK
    SEC --> MOD
    MOD --> COM
    MOD --> WRK
}

database "MySQL 8.0 + Flyway\n(53 bảng, UTC, InnoDB)" as DB
folder "Local File Storage\n(/uploads, <= 20MB/tệp)" as FILES
cloud "Google Gemini API\n(LLM + Embedding)" as GEMINI
cloud "Google Calendar & Meet\n(OAuth 2.0 / API v3)" as GCAL
cloud "Email SMTP Server" as SMTP

SVC --> SEC : REST JSON (/api/v1) + SSE Stream
SVC <--> SEC : WebSocket STOMP (/ws, /ws-native)
MOD --> DB
WRK --> DB
MOD --> FILES
MOD --> GEMINI : Ngoài @Transactional
WRK --> GEMINI : Ngoài @Transactional
MOD --> GCAL : Ngoài @Transactional
WRK --> SMTP : Ngoài @Transactional
@enduml
```

**Các mẫu thiết kế & cơ chế chuẩn hóa dùng chung (`common`):**
- **Phản hồi chuẩn `ApiResponse<T>`:** gồm 5 trường `success`, `data`, `meta` (`PageMeta` cho phân trang), `error` (`ErrorDetail`: `code`, `message`, `fields[]`), `traceId`.
- **Truy vết lỗi:** `TraceIdFilter` gắn `X-Trace-Id` vào header và MDC log (`[traceId=%X{traceId:-none}]`).
- **Base Entity phân cấp:** `BaseEntity` (`id`, `createdAt`, `updatedAt`), `BaseVersionedEntity` (thêm `@Version`), `BaseSoftDeleteEntity` (thêm `deletedAt`), `BaseFullEntity` (cả `@Version` và `deletedAt`).
- **Chống xử lý trùng lặp:** `IdempotencyService` + bảng `idempotency_keys` (gắn `Idempotency-Key` UUID từ client).
- **Kênh WebSocket STOMP:** endpoint `/ws` (SockJS) và `/ws-native`, broker `/topic` & `/queue`, app prefix `/app`, user prefix `/user`.
  - `/topic/conversations/{conversationId}`: phát tin nhắn phòng chat realtime.
  - `/app/conversations/{conversationId}/messages`: gửi tin nhắn qua STOMP.
  - `/user/queue/notifications`: đẩy thông báo cá nhân realtime.
  - `/user/queue/ai-jobs`: đẩy tiến độ/kết quả tác vụ `ai_jobs` realtime (kèm polling dự phòng).

### 3.2. Tác nhân & Ma trận phân quyền (RBAC)

Có **3 tác nhân người dùng chính** (trong đó `TEACHER` có thêm vai trò ngữ cảnh trong từng lớp học: `OWNER_TEACHER` – chủ nhiệm lớp, `CO_TEACHER` – đồng giảng dạy) và **1 nhóm tác nhân hệ thống/dịch vụ ngoài** (Google Gemini, Google Calendar/Meet, SMTP, Scheduler/Worker).

| Nhóm chức năng | `STUDENT` | `TEACHER` | `ADMIN` |
| :--- | :---: | :---: | :---: |
| Đăng nhập, xoay vòng token, đăng xuất, sửa hồ sơ, đổi mật khẩu, gửi báo cáo | ✓ | ✓ | ✓ |
| Khóa học cá nhân, tài liệu AI, tóm tắt, grounded chat, giải thích, flashcards SM-2, study plan | ✓ | (Điều hướng `/ai-materials` → `/my-classes`; vẫn dùng quiz/tài liệu lớp) | Quản trị |
| Phân tích học tập cá nhân (`/dashboard` student, `/analytics/*`) | ✓ | — | — |
| Gửi yêu cầu tham gia lớp, rời lớp | ✓ | — | — |
| Tạo lớp, duyệt yêu cầu, thêm đồng giảng dạy, đăng/ghim bảng tin, tải tài liệu lớp, tạo quiz từ tài liệu lớp | Chỉ xem & học | ✓ (trong lớp phụ trách) | ✓ (quản trị toàn hệ thống) |
| Giao bài tập, tạo bài kiểm tra định thời, chấm điểm/trả bài/mở lại, xem kết quả kiểm tra | Nộp/Làm bài | ✓ | ✓ |
| Dashboard giảng viên, quản lý cuộc họp Meet, thống kê lớp | — | ✓ | ✓ |
| Thời khóa biểu cá nhân, import `.ics`/`.csv`, mục tiêu/task, đồng bộ Google Calendar | ✓ | ✓ | ✓ |
| Chat 1-1, phòng lớp học phần, phòng lớp hành chính | ✓ | ✓ | ✓ (khi là thành viên) |
| Thông báo in-app/email & cấu hình kênh nhận | ✓ | ✓ | ✓ |
| Quản trị người dùng, import Excel SV/GV/TKB, quản trị lớp toàn trường, xử lý báo cáo, cấu hình hệ thống, audit logs | — | — | ✓ (`/api/v1/admin/**`) |

### 3.3. Danh sách Use Case tổng quát & chi tiết (để vẽ biểu đồ Use Case)

1. **Quản lý tài khoản & xác thực:** Đăng nhập (khóa tạm 5 lần/15 phút), Làm mới phiên (Refresh Token rotation), Đăng xuất, Xem/cập nhật hồ sơ & ảnh đại diện, Đổi mật khẩu, Chuyển đổi tài khoản đã lưu trên Desktop, Gửi báo cáo/góp ý.
2. **Học tập cá nhân & tài liệu AI:** CRUD Khóa học/Chương/Chủ đề, Tải lên & trích xuất tài liệu (PDF/DOCX/TXT), Đồng bộ tài liệu từ lớp học, Trích xuất lại tài liệu lỗi, Xem nội dung theo trang/chunk, Tải tệp gốc.
3. **Trợ lý AI bám sát tài liệu:** Tạo tóm tắt AI (*Ngắn/Vừa/Chi tiết*), Giải thích nhanh khái niệm, Hỏi đáp Grounded Chat (bật/tắt kiến thức ngoài, streaming SSE, trích dẫn nguồn), Sinh Quiz AI, Sinh Flashcards AI, Sinh Study Plan AI, Hủy tác vụ AI, Báo câu trả lời AI sai.
4. **Luyện tập & phân tích học tập:** Tạo/import Quiz (Excel/CSV), Xem trước/sửa/xóa Quiz, Làm bài & lưu nháp, Nộp bài chống lặp & chấm điểm, Xem lịch sử & lời giải chi tiết, CRUD bộ thẻ Flashcard, Ôn tập lặp lại ngắt quãng SM-2, Xem Dashboard & Analytics điểm yếu.
5. **Quản lý lớp học:** Tạo lớp (sinh mã), Sửa/đổi trạng thái lớp, Gửi yêu cầu tham gia bằng mã, Duyệt/từ chối yêu cầu, Thêm đồng giảng dạy, Gỡ thành viên/rời lớp, Đăng/ghim/xóa bảng tin, Tải/tải xuống/xóa tài liệu lớp, Tạo quiz từ tài liệu lớp.
6. **Bài tập & bài kiểm tra:** Tạo bài tập (Tự luận/Trắc nghiệm, tùy chọn ẩn/hiện điểm & đáp án), Nộp bài (văn bản/tệp hoặc làm quiz), Chấm điểm/nhận xét/trả bài/mở lại quyền nộp, Tạo bài kiểm tra định thời (Trắc nghiệm/Tự luận), Làm bài đếm ngược tự nộp khi hết giờ, Xem bảng điểm lớp, Xem Dashboard giảng viên & thống kê lớp.
7. **Thời khóa biểu, họp & kế hoạch:** Xem lịch Ngày/Tuần/Tháng, CRUD sự kiện cá nhân, Import `.ics`/`.csv` xem trước & cảnh báo trùng giờ, Kết nối/đồng bộ/ngắt Google Calendar, Sửa/xóa cục bộ sự kiện Google & reset về Google, Tạo/sửa/hủy sự kiện lớp (tự tạo link Google Meet), CRUD mục tiêu & task, Duyệt từng mục kế hoạch học tập AI.
8. **Chat & thông báo:** Xem danh sách hội thoại (`DIRECT`/`CLASSROOM`/`ADMIN_CLASS`), Mở chat 1-1, Gửi tin nhắn realtime/REST fallback, Đính kèm tệp, Tải tin nhắn cũ (cursor), Đánh dấu đã đọc, Xem thông báo & lọc chưa đọc, Đánh dấu đã đọc, Cấu hình kênh In-App/Email.
9. **Quản trị hệ thống (`ADMIN`):** Xem Dashboard Admin, CRUD người dùng/đổi vai trò/khóa-mở khóa/reset mật khẩu, Tải template Excel & Import SV/GV/TKB 2 bước, Quản trị lớp (đổi chủ nhiệm, đổi trạng thái, thêm đồng giảng dạy, gỡ thành viên), Xử lý báo cáo, Cập nhật cấu hình hệ thống & hạn mức AI, Tra cứu nhật ký kiểm toán.

### 3.4. Bảng đặc tả Use Case trọng tâm (theo đúng khuôn Mẫu 1 & Mẫu 2)

#### UC-01: Đăng nhập hệ thống & Xoay vòng phiên làm việc
| Thuộc tính | Nội dung |
| :--- | :--- |
| **Tác nhân** | Sinh viên, Giảng viên, Quản trị viên |
| **Mô tả tóm tắt** | Xác thực người dùng bằng email & mật khẩu, cấp cặp JWT `accessToken` + `refreshToken`, hỗ trợ tự động gia hạn phiên khi hết hạn. |
| **Tiền điều kiện** | Tài khoản đã được Admin tạo/import trong CSDL và không ở trạng thái `LOCKED`. |
| **Luồng cơ bản** | 1. Người dùng nhập email, mật khẩu và bấm **Đăng nhập**. <br>2. Client gọi `POST /api/v1/auth/login`. <br>3. Hệ thống kiểm tra tài khoản tồn tại, không bị khóa, đối chiếu mật khẩu bằng BCrypt. <br>4. Reset `failed_login_count`, sinh `accessToken` (15 phút) và `refreshToken` (7 ngày, lưu SHA-256 hash vào `refresh_tokens`). <br>5. Client lưu phiên, kết nối WebSocket STOMP và chuyển về trang `/dashboard` (hiển thị dashboard theo vai trò). |
| **Luồng thay thế / Ngoại lệ** | - Sai mật khẩu: tăng `failed_login_count`; đạt **5 lần** sẽ đặt `locked_until = now + 15 phút` và trả `ACCOUNT_LOCKED`. <br>- `accessToken` hết hạn (`401`): Axios interceptor xếp hàng request, gọi `POST /api/v1/auth/refresh` **duy nhất 1 lần** để xoay vòng token. <br>- Phát hiện dùng lại `refreshToken` đã thu hồi: thu hồi toàn bộ phiên đang hoạt động của user (`revokeAllActiveByUserId`) và bắt đăng nhập lại. |
| **Hậu điều kiện** | Người dùng được xác thực, phiên mới được ghi nhận trong `refresh_tokens`. |
| **Yêu cầu đặc biệt** | Hệ thống không có chức năng tự đăng ký; tài khoản do Quản trị viên cấp/import Excel. Có tùy chọn lưu tài khoản qua Electron `safeStorage`. |

#### UC-02: Tải lên và trích xuất tài liệu học tập
| Thuộc tính | Nội dung |
| :--- | :--- |
| **Tác nhân** | Sinh viên |
| **Mô tả tóm tắt** | Tải tệp `.pdf`, `.docx` hoặc `.txt` vào khóa học để hệ thống trích xuất văn bản, chia chunk theo trang và sẵn sàng cho RAG. |
| **Tiền điều kiện** | Đã đăng nhập, đã tạo khóa học (và tùy chọn chương/chủ đề). |
| **Luồng cơ bản** | 1. Chọn khóa học, tải tệp (≤ 20MB). <br>2. Client gọi `POST /api/v1/courses/{courseId}/materials` (multipart). <br>3. Backend lưu tệp vật lý, ghi bản ghi `materials` (`status = UPLOADED`), phát `MaterialExtractionEvent`. <br>4. Listener chạy bất đồng bộ ngoài transaction: đổi trạng thái `EXTRACTING`, trích xuất nội dung (PDFBox/Apache POI), chia `material_chunks` kèm `page_from`/`page_to`, tạo vector embedding (`material_chunk_embeddings`) nếu Gemini được cấu hình, cập nhật `EXTRACTED`. |
| **Luồng thay thế / Ngoại lệ** | - Quá dung lượng hoặc sai định dạng: trả lỗi validation. <br>- Trích xuất lỗi: đặt `status = FAILED` kèm `error_code`/`error_message`; người dùng có thể bấm **Trích xuất lại** (`POST /api/v1/materials/{id}/reextract`). |
| **Hậu điều kiện** | Văn bản được tách đoạn lưu trong `material_chunks` (và embedding tương ứng) phục vụ AI tóm tắt/chat/quiz/flashcard. |
| **Yêu cầu đặc biệt** | Hỗ trợ đồng bộ tài liệu trực tiếp từ lớp học (`POST /api/v1/materials/classroom-sync`). |

#### UC-03: Hỏi đáp AI bám sát tài liệu (Grounded Chat + SSE Streaming)
| Thuộc tính | Nội dung |
| :--- | :--- |
| **Tác nhân** | Sinh viên |
| **Mô tả tóm tắt** | Đặt câu hỏi về một hoặc nhiều tài liệu trong khóa học, nhận câu trả lời theo luồng SSE có trích dẫn số trang và tùy chọn bổ sung kiến thức ngoài. |
| **Tiền điều kiện** | Đã có tài liệu ở trạng thái `EXTRACTED`, còn hạn mức `AI_DAILY_QUOTA_PER_USER`. |
| **Luồng cơ bản** | 1. Người dùng tạo phiên chat (`POST /api/v1/ai/chats`), chọn bật/tắt `allowExternalKnowledge`, nhập câu hỏi. <br>2. Client gọi `POST /api/v1/ai/chats/{chatId}/messages/stream` (`text/event-stream`). <br>3. Backend lưu câu hỏi người dùng (transaction ngắn), tính/lấy query embedding từ cache, truy xuất top-`k` (mặc định 5) chunk qua **Hybrid RAG** (`0.75 * cosine + 0.25 * keyword`, ngưỡng `minScore = 0.45`). <br>4. Gọi Gemini streaming ngoài transaction, đẩy từng mảnh nội dung qua `SseEmitter` (timeout 120s). <br>5. Lưu câu trả lời AI và danh sách `ai_message_sources` (tài liệu, chunk, trang), tách riêng `ai_added_note` nếu có marker *"Phần giải thích thêm của AI:"*. |
| **Luồng thay thế / Ngoại lệ** | - Không có chunk đạt ngưỡng: trả thông báo *"Tài liệu hiện tại chưa có thông tin để kết luận"* (`grounded = false`). <br>- Không có embedding hoặc Gemini lỗi embedding: tự động fallback sang tìm kiếm từ khóa. <br>- Vượt hạn mức AI trong ngày: từ chối yêu cầu. |
| **Hậu điều kiện** | Tin nhắn và nguồn trích dẫn được lưu trữ; người dùng có thể bấm **Báo câu trả lời sai** (`POST /api/v1/ai/feedback`). |
| **Yêu cầu đặc biệt** | Client hỗ trợ cả endpoint thường (non-stream) và SSE stream; hiển thị Markdown (`react-markdown`). |

#### UC-04: Tạo tác vụ AI bất đồng bộ (Tóm tắt / Giải thích / Quiz / Flashcards / Study Plan)
| Thuộc tính | Nội dung |
| :--- | :--- |
| **Tác nhân** | Sinh viên (và Giảng viên với chức năng tạo quiz từ tài liệu lớp) |
| **Mô tả tóm tắt** | Đưa yêu cầu AI nặng vào hàng đợi `ai_jobs`, xử lý nền và đẩy tiến độ trực tiếp về UI qua WebSocket STOMP. |
| **Tiền điều kiện** | Người dùng còn quota AI; tài liệu đã `EXTRACTED` (hoặc có mục tiêu/lịch đối với Study Plan). |
| **Luồng cơ bản** | 1. Client gửi yêu cầu (`POST /api/v1/ai/summaries`, `.../explanations`, `.../quizzes`, `.../flashcards`, `.../study-plans`). <br>2. Backend kiểm tra quota, tạo `ai_jobs` (`status = PENDING`, UUID), trả ngay `AiJobAcceptedResponse`. <br>3. `AiJobWorker` nhận job, chuyển `RUNNING`, chạy ngoài transaction (riêng tóm tắt dài `> 80.000` ký tự dùng Map-Reduce song song với `parallelism = 4`; quiz/flashcard stream preview qua `IncrementalJsonArrayExtractor`). <br>4. Worker đẩy sự kiện qua `/user/queue/ai-jobs` và lưu kết quả (`ai_summaries`, `quizzes`, `flashcard_decks`, `study_plans`), cập nhật `SUCCEEDED`. |
| **Luồng thay thế / Ngoại lệ** | - Người dùng hủy tác vụ (`DELETE /api/v1/ai/jobs/{jobId}`): chuyển `CANCELLED`. <br>- Lỗi Gemini/timeout: retry có backoff hoặc chuyển `FAILED` kèm thông báo thân thiện. <br>- Mất kết nối STOMP: hook `useAiJob` tự fallback sang polling `GET /api/v1/ai/jobs/{jobId}`. |
| **Hậu điều kiện** | Kết quả lưu vào bảng nghiệp vụ tương ứng kèm `source_job_id`, `model`, `prompt_version`. |
| **Yêu cầu đặc biệt** | Không giữ DB transaction khi chờ phản hồi từ Gemini. |

#### UC-05: Luyện tập Flashcards theo thuật toán lặp lại ngắt quãng SM-2
| Thuộc tính | Nội dung |
| :--- | :--- |
| **Tác nhân** | Sinh viên |
| **Mô tả tóm tắt** | Ôn tập các thẻ ghi nhớ đến hạn và tự động tính ngày ôn tập tiếp theo theo đánh giá trí nhớ. |
| **Tiền điều kiện** | Có bộ thẻ `flashcard_decks` và thẻ `flashcards` (tạo thủ công hoặc do AI sinh). |
| **Luồng cơ bản** | 1. Mở bộ thẻ (`GET /api/v1/flashcard-decks/{id}/review`). <br>2. Lật thẻ 3D (phím `Space`). <br>3. Đánh giá bằng 1 trong 4 mức (`1: FORGOT`, `2: HARD`, `3: OK`, `4: EASY`) → `POST /api/v1/flashcards/{id}/reviews`. <br>4. `SpacedRepetitionCalculator` tính `easeFactor` mới, `intervalDays`, `repetitions`, `nextReviewAt` và lưu vào `flashcard_reviews`. |
| **Luồng thay thế / Ngoại lệ** | - Chọn `FORGOT`: đưa `intervalDays = 0`, `repetitions = 0`, hẹn ôn lại sau **10 phút**, giảm `easeFactor` xuống tối thiểu `1.3`. |
| **Hậu điều kiện** | Lịch sử ôn tập và thời điểm nhắc lại tiếp theo được cập nhật. |
| **Yêu cầu đặc biệt** | Chi tiết công thức SM-2 xem Mục 4.2. |

#### UC-06: Quản lý lớp học & duyệt yêu cầu tham gia
| Thuộc tính | Nội dung |
| :--- | :--- |
| **Tác nhân** | Giảng viên, Sinh viên |
| **Mô tả tóm tắt** | Giảng viên tạo lớp (sinh mã lớp), sinh viên gửi yêu cầu tham gia bằng mã, giảng viên duyệt/từ chối và tự động đồng bộ phòng chat lớp. |
| **Tiền điều kiện** | Đã đăng nhập đúng vai trò; lớp ở trạng thái `OPEN`. |
| **Luồng cơ bản** | 1. Giảng viên gọi `POST /api/v1/classes` → hệ thống sinh mã lớp duy nhất (`ClassroomCodeGenerator`), gắn `OWNER_TEACHER` vào `class_members` và phát sự kiện tạo phòng chat lớp. <br>2. Sinh viên nhập mã lớp (`POST /api/v1/classes/join-requests`) → tạo bản ghi `PENDING`, gửi thông báo `CLASS_JOIN_REQUEST_CREATED`. <br>3. Giảng viên duyệt/từ chối (`PUT /api/v1/classes/{id}/join-requests/{reqId}`). <br>4. Nếu duyệt: thêm vào `class_members` (`ACTIVE`), kích hoạt đồng bộ vào `conversations` lớp (`ClassroomChatSyncService`), gửi thông báo `CLASS_JOIN_REQUEST_APPROVED`. |
| **Luồng thay thế / Ngoại lệ** | - Đã có yêu cầu `PENDING`: chặn trùng bằng cột sinh `pending_flag` + unique key `uk_class_join_requests_pending`. <br>- Từ chối: lưu `rejection_reason` và gửi `CLASS_JOIN_REQUEST_REJECTED`. |
| **Hậu điều kiện** | Sinh viên truy cập được bảng tin, tài liệu, bài tập, bài kiểm tra, lịch sự kiện và phòng chat của lớp. |
| **Yêu cầu đặc biệt** | Danh sách thành viên ưu tiên sắp xếp theo vai trò (`OWNER_TEACHER` → `CO_TEACHER` → `STUDENT`). |

#### UC-07: Giao bài tập, nộp bài & chấm điểm / trả bài
| Thuộc tính | Nội dung |
| :--- | :--- |
| **Tác nhân** | Giảng viên, Sinh viên |
| **Mô tả tóm tắt** | Hỗ trợ 2 loại bài tập: `ESSAY` (văn bản/tệp đính kèm) và `QUIZ` (trắc nghiệm tự chấm), kiểm soát hạn nộp & nộp muộn theo giờ máy chủ. |
| **Tiền điều kiện** | Thuộc lớp học `OPEN`; sinh viên là thành viên `ACTIVE`. |
| **Luồng cơ bản** | 1. Giảng viên tạo bài tập (`POST /api/v1/classes/{id}/assignments`), chọn loại `ESSAY`/`QUIZ`, `openAt`, `dueAt`, `allowLate`, `maxSubmissions`, `showScore`, `showAnswers` → đẩy thông báo `ASSIGNMENT_CREATED`. <br>2. Sinh viên nộp bài (`ESSAY`: `POST /api/v1/assignments/{id}/submissions` kèm `Idempotency-Key`; `QUIZ`: `.../quiz/start` & `.../quiz/attempts/{attemptId}/submit`). <br>3. Server so sánh `now` (UTC) với `dueAt` để gán `is_late`. <br>4. Giảng viên chấm điểm/nhận xét (`PUT /api/v1/submissions/{id}/grade`) → chuyển `GRADED`/`RETURNED`, gửi thông báo `ASSIGNMENT_GRADED`. |
| **Luồng thay thế / Ngoại lệ** | - Hết hạn và `allowLate = false`: từ chối nộp. <br>- Gửi lại khi mất mạng với cùng `Idempotency-Key`: trả lại kết quả cũ, không tạo bài nộp trùng. <br>- Giảng viên mở lại quyền nộp (`PUT /api/v1/submissions/{id}/reopen`) → gửi `ASSIGNMENT_REOPENED`. |
| **Hậu điều kiện** | Điểm và phản hồi hiển thị tuân thủ cờ `showScore`/`showAnswers`. |
| **Yêu cầu đặc biệt** | `submissions` có ràng buộc `UNIQUE(assignment_id, student_id)` và `@Version`. |

#### UC-08: Tổ chức & làm bài kiểm tra định thời (`ClassTest`)
| Thuộc tính | Nội dung |
| :--- | :--- |
| **Tác nhân** | Giảng viên, Sinh viên |
| **Mô tả tóm tắt** | Giao bài kiểm tra có khung thời gian (`startAt` – `endAt`), thời lượng `durationMinutes`, giới hạn lượt làm (`maxAttempts`), hỗ trợ `QUIZ` (có xáo trộn câu hỏi) và `ESSAY`. |
| **Tiền điều kiện** | Giảng viên sở hữu/đồng giảng dạy lớp; với `QUIZ` cần gắn một bộ `quiz_id`. |
| **Luồng cơ bản** | 1. Giảng viên tạo bài kiểm tra (`POST /api/v1/classes/{id}/tests`) → gửi thông báo `CLASS_TEST_CREATED`. <br>2. Trong khung giờ mở, sinh viên bấm bắt đầu (`POST /api/v1/tests/{id}/attempts`) → server tính `deadline_at = min(now + duration, endAt)`. <br>3. Client đếm ngược theo `deadlineAt` (cảnh báo khi `< 2 phút`), tự nộp khi hết giờ (`POST /api/v1/tests/{id}/attempts/{attemptId}/submit` kèm `version`). <br>4. Giảng viên xem bảng điểm lớp (`GET /api/v1/tests/{id}/results`). |
| **Luồng thay thế / Ngoại lệ** | - Vượt `maxAttempts`: khóa nút làm bài trên `/tests`. <br>- Gửi trễ quá thời điểm server cho phép: xử lý trạng thái `EXPIRED` / từ chối chỉnh sửa. |
| **Hậu điều kiện** | Kết quả bài kiểm tra được lưu trong `quiz_attempts` (hoặc `submissions` với `ESSAY`) và thống kê lên lớp. |
| **Yêu cầu đặc biệt** | Hỗ trợ `showScore` và `showAnswers` tương tự bài tập. |

#### UC-09: Nhắn tin thời gian thực (STOMP + REST Fallback)
| Thuộc tính | Nội dung |
| :--- | :--- |
| **Tác nhân** | Sinh viên, Giảng viên, Quản trị viên |
| **Mô tả tóm tắt** | Trao đổi tin nhắn tức thời 1-1 (`DIRECT`), nhóm lớp học phần (`CLASSROOM`) và nhóm lớp hành chính (`ADMIN_CLASS`). |
| **Tiền điều kiện** | Đã đăng nhập; là thành viên đang hoạt động (`left_at IS NULL`) của hội thoại. |
| **Luồng cơ bản** | 1. Client kết nối WebSocket STOMP (`/ws`) kèm JWT Bearer, subscribe `/topic/conversations/{id}`. <br>2. Gửi tin nhắn kèm `clientMessageId` qua `/app/conversations/{id}/messages` (hoặc `POST /api/v1/conversations/{id}/messages` khi mất WS). <br>3. Backend kiểm tra quyền thành viên (`WebSocketAuthChannelInterceptor`), lưu vào `messages` (chống trùng bằng `uk_messages_conv_sender_client_id`), broadcast lại tới `/topic/conversations/{id}`. <br>4. Client cập nhật trạng thái đọc (`PUT /api/v1/conversations/{id}/read`, debounce 500ms). |
| **Luồng thay thế / Ngoại lệ** | - Mất kết nối WS: tự fallback gửi qua REST; khi kết nối lại tự tải bù tin nhắn mới. <br>- Bị gỡ khỏi lớp/rời lớp: `left_at` khác NULL, chặn subscribe/send và trả `403`. |
| **Hậu điều kiện** | Lịch sử tin nhắn phân trang theo cursor mượt mà, không trùng lặp. |
| **Yêu cầu đặc biệt** | Hỗ trợ đính kèm tệp (`message_attachments`). |

#### UC-10: Quản lý lịch học, Import `.ics`/`.csv` & Đồng bộ Google Calendar / Meet
| Thuộc tính | Nội dung |
| :--- | :--- |
| **Tác nhân** | Sinh viên, Giảng viên |
| **Mô tả tóm tắt** | Quản lý thời khóa biểu hợp nhất, nhập lịch từ tệp có phát hiện xung đột, đồng bộ lịch Google cá nhân và tự tạo phòng Google Meet cho lớp. |
| **Tiền điều kiện** | Đã đăng nhập; tính năng Google cần cấu hình `GOOGLE_CLIENT_ID`/`SECRET` và tài khoản OAuth hợp lệ (tuân thủ `GOOGLE_ALLOW_PERSONAL_ACCOUNTS`). |
| **Luồng cơ bản** | 1. *Import:* Tải `.ics`/`.csv` (`POST /api/v1/calendar/imports/preview`) → server parse bằng iCal4j/OpenCSV, kiểm tra trùng giờ (`hasConflict`), lưu `PREVIEW`. Người dùng chọn dòng và gọi `.../confirm`. <br>2. *Google Calendar cá nhân:* `GET /integrations/google/authorize` mở trình duyệt ngoài → callback lưu `refresh_token` mã hóa AES-256-GCM vào `external_accounts` → `POST /integrations/google/sync` đồng bộ chỉ đọc. <br>3. *Google Meet lớp học:* Giảng viên tạo sự kiện lớp (`POST /api/v1/classes/{id}/events`) với chế độ tạo Meet tự động → backend gọi Google Calendar API v3 tạo phòng và lưu `meeting_url`. |
| **Luồng thay thế / Ngoại lệ** | - Sửa/xóa cục bộ sự kiện Google cá nhân: bật `locally_modified = true` để các lần sync sau giữ nguyên thay đổi; có thể khôi phục bằng `POST /personal-events/{id}/reset-google`. |
| **Hậu điều kiện** | Sự kiện hiển thị thống nhất theo Ngày/Tuần/Tháng kèm nhắc lịch trước 30 phút. |
| **Yêu cầu đặc biệt** | Mặc định chỉ cho phép tài khoản Học viện trừ khi Admin bật cho phép tài khoản cá nhân. |

#### UC-11: Đề xuất & duyệt Kế hoạch học tập AI (`StudyPlan`)
| Thuộc tính | Nội dung |
| :--- | :--- |
| **Tác nhân** | Sinh viên |
| **Mô tả tóm tắt** | AI tổng hợp mục tiêu, lịch bận, hạn bài tập và chủ đề yếu để đề xuất lịch học theo khung giờ; sinh viên duyệt từng mục trước khi biến thành nhiệm vụ. |
| **Tiền điều kiện** | Có ít nhất 1 mục tiêu đang hoạt động (`ACTIVE`) hoặc ngữ cảnh học tập. |
| **Luồng cơ bản** | 1. Xem trước ngữ cảnh (`GET /api/v1/ai/study-plans/context-preview`). <br>2. Gửi yêu cầu sinh kế hoạch (`POST /api/v1/ai/study-plans`) chạy nền qua `AiJobWorker`. <br>3. Nhận kế hoạch (`study_plans` trạng thái `PROPOSED` + danh sách `study_plan_items` trạng thái `PENDING`). <br>4. Sinh viên quyết định từng mục (`PUT /api/v1/study-plans/{id}/items/{itemId}`): `ACCEPTED` / `EDITED` / `REJECTED`; mục được chấp nhận/chỉnh sửa tự tạo bản ghi `tasks` liên kết `task_id`. |
| **Luồng thay thế / Ngoại lệ** | - Không đủ quota AI hoặc Gemini lỗi: job chuyển `FAILED` và hiển thị thông báo rõ. |
| **Hậu điều kiện** | Các nhiệm vụ được duyệt xuất hiện trên cả `/study-plan` và lịch `/calendar` kèm nhắc giờ. |
| **Yêu cầu đặc biệt** | Hỗ trợ tự sinh task từ mục tiêu và hiển thị trực quan task quá hạn (`MISSED`). |

#### UC-12: Admin Import Excel hàng loạt (Sinh viên / Giảng viên / Thời khóa biểu)
| Thuộc tính | Nội dung |
| :--- | :--- |
| **Tác nhân** | Quản trị viên (`ADMIN`) |
| **Mô tả tóm tắt** | Nhập hàng loạt dữ liệu nhà trường qua quy trình 2 bước **Preview → Confirm**, kiểm tra định dạng, trùng mã và phát hiện xung đột lịch học. |
| **Tiền điều kiện** | Đăng nhập bằng quyền `ADMIN`. |
| **Luồng cơ bản** | 1. Tải template chuẩn `.xlsx` (`GET /api/v1/admin/imports/{students\|teachers\|timetable}/template`). <br>2. Tải lên tệp Excel (`POST .../preview`) → server đọc bằng Apache POI, chuẩn hóa, validate từng dòng, kiểm tra xung đột giờ (với TKB), lưu phiên vào `admin_imports` (`status = PREVIEW`, `preview_json`). <br>3. Admin rà soát bảng xem trước, xác nhận (`POST .../confirm`) → tạo tài khoản `users` (đặt `must_change_password = true`, đồng bộ phòng chat lớp hành chính `ADMIN_CLASS`), hoặc tạo lớp học + ghi danh + sinh chuỗi `events` theo TKB, ghi `audit_logs`. |
| **Luồng thay thế / Ngoại lệ** | - Dòng lỗi định dạng/trùng mã/trùng email: liệt kê rõ trong `ImportRowErrorDto`. <br>- Trùng giờ trong TKB: đánh dấu trong `TimetableConflictDto` để Admin xử lý trước khi xác nhận. |
| **Hậu điều kiện** | Dữ liệu trường học được khởi tạo đồng bộ và có thể truy vết trong `admin_imports` & `audit_logs`. |
| **Yêu cầu đặc biệt** | Tách biệt rõ 3 luồng import: `students`, `teachers`, `timetable`. |

### 3.5. Danh sách các Biểu đồ tuần tự (Sequence Diagrams) gợi ý đưa vào Chương 2
AI hãy tạo sơ đồ tuần tự bằng **PlantUML** cho các luồng cốt lõi sau (đúng tên lớp thực tế):
1. **Đăng nhập & Refresh Token Rotation:** `User → LoginPage → apiClient → AuthController → AuthServiceImpl → UserRepository/RefreshTokenRepository → MySQL` (thể hiện nhánh `alt` sai mật khẩu đủ 5 lần khóa 15 phút, và nhánh `alt` phát hiện reuse refresh token).
2. **Tải lên & trích xuất tài liệu bất đồng bộ:** `Student → CourseDetailPage → MaterialController → MaterialServiceImpl → FileStorageService → MaterialRepository` + phát `MaterialExtractionEvent` → `MaterialExtractionListener → FileProcessingServiceImpl (PDFBox/POI) → MaterialChunkRepository → EmbeddingServiceImpl (Gemini) → MaterialChunkEmbeddingRepository`.
3. **Grounded Chat AI (Hybrid RAG + SSE Streaming):** `Student → MaterialStudyPage → AiController → AiChatServiceImpl → AiQuotaService → AiChatTxService (save user turn) → HybridChunkRetrieverServiceImpl (cache + embedding + cosine/keyword) → GeminiClientServiceImpl (stream) → SseEmitter → AiChatTxService (save answer & sources)`.
4. **Hàng đợi `ai_jobs` (Tóm tắt / Sinh Quiz / Flashcards / Study Plan):** `Student → useAiJob → AiController → AiJobServiceImpl → AiJobRepository` → `AiJobWorker → AiJobTxService (claim job) → GeminiClientServiceImpl (ngoài TX) → AiJobStreamPublisher (STOMP /user/queue/ai-jobs)`.
5. **Tạo lớp & Duyệt yêu cầu tham gia lớp:** `Student/Teacher → ClassroomController → ClassroomServiceImpl → ClassJoinRequestRepository/ClassMemberRepository → ClassroomChatSyncService → NotificationOutboxService`.
6. **Nộp bài tập & Nhắc hạn / Chấm điểm qua Outbox:** `Student → AssignmentController → SubmissionServiceImpl → IdempotencyService → SubmissionRepository → NotificationOutboxService` + luồng worker `NotificationWorker → NotificationOutboxTxService → SimpMessagingTemplate (/queue/notifications) / EmailService (SMTP)`.
7. **Chat thời gian thực STOMP & REST Fallback:** `User → wsClient → WebSocketAuthChannelInterceptor → ChatWebSocketController → ChatServiceImpl → MessageRepository → SimpMessagingTemplate (/topic/conversations/{id})`.
8. **Google OAuth2 Calendar Sync & Auto Google Meet:** `User → CalendarPage/TeacherMeetingsPage → GoogleIntegrationController/ClassEventController → GoogleIntegrationServiceImpl/ClassEventServiceImpl → TokenEncryptionService (AES-256-GCM) → GoogleCalendarClientImpl → Google Calendar API v3`.
9. **Admin Import Excel TKB (2 bước Preview → Confirm):** `Admin → TimetableImportModal → AdminImportController → AdminImportServiceImpl (Apache POI) → AdminImportRepository → ClassroomRepository/ClassMemberRepository/EventRepository/AuditLogService`.

### 3.6. Thiết kế Cơ sở dữ liệu thực tế (MySQL 8.0 — 53 bảng)

> Schema cơ sở dữ liệu được quản lý hoàn toàn bằng **Flyway** (`backend/src/main/resources/db/migration/`), gồm **53 bảng** JPA/MySQL 8.0 (`InnoDB`, `utf8mb4_unicode_ci`, chuẩn UTC).

#### a) Sơ đồ quan hệ thực thể cốt lõi (PlantUML ERD khái quát)
```plantuml
@startuml
hide circle
skinparam linetype ortho

entity users
entity refresh_tokens
entity courses
entity chapters
entity topics
entity materials
entity material_chunks
entity material_chunk_embeddings
entity ai_jobs
entity ai_summaries
entity ai_chats
entity ai_chat_messages
entity ai_message_sources
entity quizzes
entity quiz_materials
entity questions
entity question_options
entity quiz_attempts
entity attempt_answers
entity flashcard_decks
entity flashcards
entity flashcard_reviews
entity classrooms
entity class_members
entity class_join_requests
entity class_posts
entity class_materials
entity assignments
entity submissions
entity submission_files
entity class_tests
entity conversations
entity conversation_members
entity messages
entity message_attachments
entity notifications
entity notification_outbox
entity events
entity external_accounts
entity goals
entity tasks
entity study_plans
entity study_plan_items
entity admin_imports
entity reports
entity audit_logs

users ||--o{ refresh_tokens : "has"
users ||--o{ courses : "owns"
courses ||--o{ chapters : "contains"
chapters ||--o{ topics : "contains"
courses ||--o{ materials : "stores"
topics ||--o{ materials : "categorizes"
materials ||--o{ material_chunks : "splits into"
material_chunks ||--o| material_chunk_embeddings : "embeds"
users ||--o{ ai_jobs : "queues"
materials ||--o{ ai_summaries : "summarized by"
users ||--o{ ai_chats : "starts"
ai_chats ||--o{ ai_chat_messages : "contains"
ai_chat_messages ||--o{ ai_message_sources : "cites"
courses ||--o{ quizzes : "has"
quizzes ||--o{ quiz_materials : "uses"
quizzes ||--o{ questions : "has"
questions ||--o{ question_options : "offers"
quizzes ||--o{ quiz_attempts : "attempted in"
quiz_attempts ||--o{ attempt_answers : "records"
users ||--o{ flashcard_decks : "owns"
flashcard_decks ||--o{ flashcards : "contains"
flashcards ||--o{ flashcard_reviews : "reviewed by"
users ||--o{ classrooms : "owns"
classrooms ||--o{ class_members : "enrolls"
classrooms ||--o{ class_join_requests : "receives"
classrooms ||--o{ class_posts : "publishes"
classrooms ||--o{ class_materials : "shares"
classrooms ||--o{ assignments : "assigns"
assignments ||--o{ submissions : "collects"
submissions ||--o{ submission_files : "attaches"
classrooms ||--o{ class_tests : "schedules"
class_tests ||--o{ quiz_attempts : "tracks"
classrooms ||--o| conversations : "syncs chat"
conversations ||--o{ conversation_members : "has"
conversations ||--o{ messages : "stores"
messages ||--o{ message_attachments : "attaches"
users ||--o{ notifications : "receives"
users ||--o{ notification_outbox : "queues"
users ||--o{ events : "owns"
users ||--o{ external_accounts : "connects"
users ||--o{ goals : "sets"
goals ||--o{ tasks : "breaks into"
users ||--o{ study_plans : "receives"
study_plans ||--o{ study_plan_items : "contains"
users ||--o{ admin_imports : "runs"
users ||--o{ reports : "submits"
users ||--o{ audit_logs : "triggers"
@enduml
```

#### b) Bảng tổng hợp đầy đủ 53 bảng CSDL
| STT | Tên bảng | Module | Mô tả nghiệp vụ | Ràng buộc nổi bật |
| :---: | :--- | :--- | :--- | :--- |
| 1 | `users` | `identity` | Tài khoản người dùng, vai trò, mã SV/GV, lớp hành chính, khóa tài khoản | `UK(email)`, `UK(user_code)`, `@Version` |
| 2 | `refresh_tokens` | `identity` | Refresh token dạng hash để xoay vòng & thu hồi phiên | `UK(token_hash)`, FK `users` |
| 3 | `courses` | `learning` | Khóa học cá nhân | Soft delete (`deleted_at`), `@Version` |
| 4 | `chapters` | `learning` | Chương học thuộc khóa học | FK `courses`, sắp xếp `position` |
| 5 | `topics` | `learning` | Chủ đề thuộc chương học | FK `chapters`, sắp xếp `position` |
| 6 | `materials` | `learning` | Tài liệu học tập tải lên & trạng thái trích xuất | Soft delete (`deleted_at`), `content_hash` |
| 7 | `material_chunks` | `learning` | Đoạn văn bản đã tách theo trang từ tài liệu | `UK(material_id, chunk_index)` |
| 8 | `material_chunk_embeddings` | `ai` | Vector embedding JSON của từng chunk cho Hybrid RAG | `UK(chunk_id)` |
| 9 | `ai_jobs` | `ai` | Hàng đợi tác vụ AI bất đồng bộ (`SUMMARY`/`EXPLAIN`/`QUIZ`/`FLASHCARD`/`PLAN`) | PK `CHAR(36)` UUID, `@Version` |
| 10 | `ai_summaries` | `ai` | Kết quả tóm tắt tài liệu AI (`SHORT`/`MEDIUM`/`DETAILED`) | FK `materials`, `users`, `ai_jobs` |
| 11 | `ai_chats` | `ai` | Phiên hỏi đáp AI theo người dùng / khóa học | FK `users`, `courses` |
| 12 | `ai_chat_messages` | `ai` | Tin nhắn hỏi đáp AI, cờ `grounded`, `ai_added_note` | FK `ai_chats` |
| 13 | `ai_message_sources` | `ai` | Nguồn trích dẫn (tài liệu, chunk, số trang) cho câu trả lời AI | FK `ai_chat_messages`, `materials`, `material_chunks` |
| 14 | `ai_feedbacks` | `ai` | Báo cáo câu trả lời / tóm tắt / giải thích / quiz AI sai | `target_type` ENUM, `status` ENUM |
| 15 | `quizzes` | `learning` | Bộ đề trắc nghiệm (cá nhân, import, hoặc AI sinh) | Soft delete (`deleted_at`), `@Version` |
| 16 | `quiz_materials` | `learning` | Bảng nối N–N giữa `quizzes` và `materials` | PK `(quiz_id, material_id)` |
| 17 | `questions` | `learning` | Câu hỏi trắc nghiệm (`SINGLE_CHOICE`/`MULTI_CHOICE`) | FK `quizzes`, `topics`, `material_chunks` |
| 18 | `question_options` | `learning` | Phương án trả lời (`A/B/C/D...`) và cờ `is_correct` | `UK(question_id, label)` |
| 19 | `quiz_attempts` | `learning` | Lượt làm bài quiz luyện tập hoặc bài kiểm tra lớp | `UK(idempotency_key)`, `@Version`, FK `class_tests` |
| 20 | `attempt_answers` | `learning` | Câu trả lời của người học theo từng câu hỏi (JSON option IDs) | `UK(attempt_id, question_id)` |
| 21 | `flashcard_decks` | `learning` | Bộ thẻ ghi nhớ (course_id tùy chọn) | FK `users`, `courses` |
| 22 | `flashcards` | `learning` | Thẻ ghi nhớ (`front`, `back`, `source_chunk_id`) | FK `flashcard_decks`, `material_chunks` |
| 23 | `flashcard_reviews` | `learning` | Lịch sử ôn tập SM-2 (`rating`, `ease_factor`, `interval_days`, `next_review_at`) | FK `flashcards`, `users` |
| 24 | `classrooms` | `classroom` | Lớp học trực tuyến, mã lớp, trạng thái `OPEN/CLOSED/ARCHIVED` | `UK(code)`, `@Version` |
| 25 | `class_members` | `classroom` | Thành viên lớp & vai trò (`OWNER_TEACHER`/`CO_TEACHER`/`STUDENT`) | `UK(class_id, user_id)` |
| 26 | `class_join_requests` | `classroom` | Yêu cầu tham gia lớp học (`PENDING/APPROVED/REJECTED/CANCELLED`) | `UK(class_id, student_id, pending_flag)` |
| 27 | `class_posts` | `classroom` | Bài đăng bảng tin lớp học, hỗ trợ ghim (`pinned`) | FK `classrooms`, `users` |
| 28 | `class_materials` | `classroom` | Tài liệu học tập dùng chung của lớp | FK `classrooms`, `users` |
| 29 | `assignments` | `assignment` | Bài tập lớp (`ESSAY`/`QUIZ`), cờ `is_class_test`, `show_score`, `show_answers` | `@Version`, FK `classrooms`, `users`, `quizzes` |
| 30 | `assignment_attachments` | `assignment` | Tệp đề bài đính kèm bài tập | FK `assignments` |
| 31 | `submissions` | `assignment` | Bài nộp của sinh viên, `is_late`, điểm, nhận xét | `UK(assignment_id, student_id)`, `UK(idempotency_key)`, `@Version` |
| 32 | `submission_files` | `assignment` | Các tệp đính kèm trong bài nộp | FK `submissions` |
| 33 | `class_tests` | `assignment` | Bài kiểm tra định thời (`QUIZ`/`ESSAY`), khung giờ, `duration_minutes`, `max_attempts`, `show_score`, `show_answers` | FK `classrooms`, `quizzes`, `assignments` |
| 34 | `conversations` | `chat` | Hội thoại chat (`CLASSROOM`, `DIRECT`, `ADMIN_CLASS`) | `UK(class_id)`, `UK(direct_key)`, `UK(administrative_class_key)` |
| 35 | `conversation_members` | `chat` | Thành viên hội thoại, `left_at` kiểm soát quyền truy cập | `UK(conversation_id, user_id)` |
| 36 | `messages` | `chat` | Tin nhắn chat & chống gửi trùng client | `UK(conversation_id, sender_id, client_message_id)` |
| 37 | `message_read_states` | `chat` | Mốc tin nhắn đã đọc cuối cùng của từng user | `UK(conversation_id, user_id)` |
| 38 | `message_attachments` | `chat` | Tệp đính kèm tin nhắn | FK `messages` |
| 39 | `notifications` | `notification` | Thông báo trong ứng dụng (in-app) | Index `(user_id, read_at, id)` |
| 40 | `notification_outbox` | `notification` | Hàng đợi Transactional Outbox (`IN_APP`/`EMAIL`), retry & dedup | `UK(recipient_id, event_type, object_id, reminder_key, channel)` |
| 41 | `notification_settings` | `notification` | Tùy chọn bật/tắt `in_app_enabled`, `email_enabled` theo loại sự kiện | `UK(user_id, type)` |
| 42 | `calendar_imports` | `schedule` | Phiên import lịch `.ics`/`.csv` (`PREVIEW`/`CONFIRMED`/`CANCELLED`) | FK `users` |
| 43 | `events` | `schedule` | Sự kiện lịch (`CLASS`/`TEST`/`MEETING`/`PERSONAL`), `meeting_url`, `locally_modified` | `UK(owner_id, source, external_id)`, `@Version` |
| 44 | `external_accounts` | `schedule` | Liên kết Google OAuth2 (`external_email`, `refresh_token_encrypted`) | `UK(user_id, provider)` |
| 45 | `goals` | `schedule` | Mục tiêu học tập kèm khung giờ rảnh `free_time` (JSON) | FK `users` |
| 46 | `tasks` | `schedule` | Nhiệm vụ hằng ngày (`TODO`/`DONE`/`MISSED`), nhắc giờ `remind_at` | FK `users`, `goals` |
| 47 | `study_plans` | `schedule` | Kế hoạch học tập AI đề xuất (`PROPOSED`/`PARTIAL`/`CLOSED`) | FK `users`, `ai_jobs` |
| 48 | `study_plan_items` | `schedule` | Từng buổi học trong lộ trình (`PENDING`/`ACCEPTED`/`EDITED`/`REJECTED`) | `UK(task_id)`, FK `study_plans`, `tasks` |
| 49 | `reports` | `admin` | Báo cáo/góp ý của người dùng và trạng thái xử lý của Admin | FK `users` (reporter & handler) |
| 50 | `system_settings` | `admin` | Cấu hình động dạng key-value (`AI_DAILY_QUOTA_PER_USER`, `MAX_UPLOAD_FILE_SIZE_MB`, `GOOGLE_ALLOW_PERSONAL_ACCOUNTS`) | PK `setting_key` |
| 51 | `audit_logs` | `admin` | Nhật ký kiểm toán hành động quản trị (metadata JSON) | FK `users` (`ON DELETE SET NULL`) |
| 52 | `admin_imports` | `admin` | Phiên import Excel SV/GV/TKB (`PREVIEW`/`CONFIRMED`, `preview_json`) | FK `users` |
| 53 | `idempotency_keys` | `common` | Bộ lưu khóa chống xử lý lặp API kèm hash & cached response | `UK(user_id, idempotency_key, endpoint)` |

#### c) Đặc tả cột chi tiết của các bảng trọng tâm (đối chiếu từ Flyway `V1–V6`, `V10–V16` & Entities)

**Bảng `users`**
| STT | Tên cột | Kiểu dữ liệu | Mô tả / Ràng buộc |
| :---: | :--- | :--- | :--- |
| 1 | `id` | `BIGINT` | PK, AUTO_INCREMENT |
| 2 | `email` | `VARCHAR(255)` | NOT NULL, UNIQUE (`uk_users_email`) |
| 3 | `password_hash` | `VARCHAR(255)` | NOT NULL, băm BCrypt |
| 4 | `full_name` | `VARCHAR(150)` | NOT NULL, họ tên người dùng |
| 5 | `user_code` | `VARCHAR(50)` | NULL, UNIQUE (`uk_users_user_code`), mã SV/GV (V12) |
| 6 | `administrative_class` | `VARCHAR(50)` | NULL, lớp hành chính VD `CT8A` (V12) |
| 7 | `role` | `ENUM('STUDENT','TEACHER','ADMIN')` | NOT NULL, mặc định `STUDENT` |
| 8 | `status` | `ENUM('ACTIVE','LOCKED')` | NOT NULL, mặc định `ACTIVE` |
| 9 | `avatar_url` | `VARCHAR(500)` | NULL, đường dẫn ảnh đại diện |
| 10 | `failed_login_count` | `INT` | NOT NULL, mặc định `0` |
| 11 | `locked_until` | `TIMESTAMP(3)` | NULL, mốc hết khóa tạm do sai mật khẩu |
| 12 | `must_change_password` | `BOOLEAN` | NOT NULL, mặc định `FALSE` (V12) |
| 13 | `version` | `INT` | NOT NULL, `@Version` optimistic locking |
| 14 | `created_at` / `updated_at` | `TIMESTAMP(3)` | NOT NULL, chuẩn UTC |

**Bảng `materials`**
| STT | Tên cột | Kiểu dữ liệu | Mô tả / Ràng buộc |
| :---: | :--- | :--- | :--- |
| 1 | `id` | `BIGINT` | PK, AUTO_INCREMENT |
| 2 | `course_id` / `topic_id` / `owner_id` | `BIGINT` | FK tới `courses`, `topics` (NULL), `users` |
| 3 | `file_name` / `stored_path` | `VARCHAR(255)` / `VARCHAR(500)` | Tên gốc & đường dẫn lưu trữ |
| 4 | `mime_type` / `size_bytes` | `VARCHAR(120)` / `BIGINT` | Loại MIME & dung lượng tệp (≤ 20MB) |
| 5 | `category` | `VARCHAR(60)` | NULL, phân loại tài liệu |
| 6 | `status` | `ENUM('UPLOADED','EXTRACTING','EXTRACTED','FAILED')` | Trạng thái trích xuất văn bản |
| 7 | `page_count` | `INT` | NULL, số trang trích xuất được |
| 8 | `content_hash` | `VARCHAR(64)` | NULL, hash nội dung phát hiện trùng |
| 9 | `error_code` / `error_message` | `VARCHAR(64)` / `TEXT` | Chi tiết lỗi khi `FAILED` |
| 10 | `deleted_at` / `created_at` / `updated_at` | `TIMESTAMP(3)` | Soft delete & dấu thời gian UTC |

**Bảng `ai_jobs`**
| STT | Tên cột | Kiểu dữ liệu | Mô tả / Ràng buộc |
| :---: | :--- | :--- | :--- |
| 1 | `id` | `CHAR(36)` | PK, UUID của job |
| 2 | `user_id` | `BIGINT` | FK tới `users` |
| 3 | `type` | `ENUM('SUMMARY','EXPLAIN','QUIZ','FLASHCARD','PLAN')` | Loại tác vụ AI |
| 4 | `status` | `ENUM('PENDING','RUNNING','SUCCEEDED','FAILED','CANCELLED')` | Trạng thái thực thi |
| 5 | `input_json` | `JSON` | NOT NULL, tham số đầu vào |
| 6 | `result_type` / `result_id` | `VARCHAR(50)` / `BIGINT` | Tham chiếu kết quả sinh ra |
| 7 | `error_code` / `error_message` | `VARCHAR(64)` / `TEXT` | Lỗi nếu `FAILED` |
| 8 | `attempts` / `version` | `INT` | Số lần thử & optimistic locking |
| 9 | `finished_at` / `created_at` / `updated_at` | `TIMESTAMP(3)` | Mốc hoàn thành & UTC timestamps |

**Bảng `assignments` & `class_tests` (kết hợp V2, V10, V11, V16 & JPA Entity)**
- `assignments`: `id`, `class_id`, `creator_id`, `title`, `instructions` (`TEXT`), `assignment_type` (`ENUM('ESSAY','QUIZ')`), `quiz_id` (`BIGINT NULL`), `is_class_test` (`BOOLEAN`), `max_score` (`DECIMAL(6,2)`), `open_at`, `due_at` (`TIMESTAMP(3)`), `allow_late` (`BOOLEAN`), `max_submissions` (`INT`), `show_score` (`BOOLEAN`), `show_answers` (`BOOLEAN`), `version`, `created_at`, `updated_at`.
- `class_tests`: `id`, `class_id`, `quiz_id` (`BIGINT NULL`), `test_type` (`ENUM('QUIZ','ESSAY')`), `title`, `instructions`, `max_score` (`DECIMAL(6,2)`), `assignment_id` (`BIGINT NULL`), `start_at`, `end_at`, `duration_minutes`, `max_attempts`, `shuffle_questions`, `show_score`, `show_answers`, `created_at`, `updated_at`.
- `submissions`: `id`, `assignment_id`, `student_id`, `text_answer`, `status` (`SUBMITTED`/`GRADED`/`RETURNED`), `is_late`, `submitted_at`, `score`, `feedback`, `graded_by`, `graded_at`, `idempotency_key`, `version`, `created_at`, `updated_at`.

**Bảng `flashcard_reviews`**
| STT | Tên cột | Kiểu dữ liệu | Mô tả / Ràng buộc |
| :---: | :--- | :--- | :--- |
| 1 | `id` | `BIGINT` | PK, AUTO_INCREMENT |
| 2 | `card_id` / `user_id` | `BIGINT` | FK `flashcards`, `users` |
| 3 | `rating` | `ENUM('FORGOT','HARD','OK','EASY')` | Mức tự đánh giá |
| 4 | `ease_factor` | `DOUBLE` | Hệ số dễ (mặc định `2.5`, tối thiểu `1.3`) |
| 5 | `interval_days` | `INT` | Khoảng cách ngày tới lần ôn kế tiếp |
| 6 | `repetitions` | `INT` | Số lần nhớ liên tiếp |
| 7 | `next_review_at` | `TIMESTAMP(3)` | Thời điểm ôn lại (UTC) |

**Bảng `conversations` & `messages` (kết hợp V3 & V15)**
- `conversations`: `id`, `type` (`ENUM('CLASSROOM','DIRECT','ADMIN_CLASS')`), `class_id` (UNIQUE), `administrative_class`, `administrative_class_key` (UNIQUE), `direct_key` (UNIQUE), `created_at`, `updated_at`.
- `messages`: `id`, `conversation_id`, `sender_id`, `content` (`TEXT`), `status` (`SENT`/`DELIVERED`), `client_message_id` (`VARCHAR(64)`), `created_at`, `updated_at`.

**Bảng `events` & `external_accounts` (kết hợp V4, V13, V14)**
- `events`: `id`, `owner_id`, `class_id`, `import_id`, `type` (`CLASS`/`TEST`/`MEETING`/`PERSONAL`), `title`, `description`, `start_at`, `end_at`, `timezone` (mặc định `Asia/Ho_Chi_Minh`), `status` (`UPCOMING`/`ONGOING`/`ENDED`/`CANCELLED`), `meeting_url`, `source` (`MANUAL`/`ICS`/`CSV`/`GOOGLE`), `external_id`, `locally_modified` (`BOOLEAN`), `version`, `created_at`, `updated_at`.
- `external_accounts`: `id`, `user_id`, `provider`, `external_email`, `scopes`, `refresh_token_encrypted` (`TEXT`, AES-256-GCM), `connected_at`, `last_synced_at`, `created_at`, `updated_at`.

**Bảng `notification_outbox`**
| STT | Tên cột | Kiểu dữ liệu | Mô tả / Ràng buộc |
| :---: | :--- | :--- | :--- |
| 1 | `id` | `BIGINT` | PK, AUTO_INCREMENT |
| 2 | `recipient_id` | `BIGINT` | FK `users` |
| 3 | `event_type` / `object_type` / `object_id` | `VARCHAR(64)` / `VARCHAR(64)` / `BIGINT` | Loại sự kiện & đối tượng nguồn |
| 4 | `reminder_key` | `VARCHAR(64)` | Khóa chống lặp cho nhắc hạn |
| 5 | `channel` | `ENUM('IN_APP','EMAIL')` | Kênh gửi |
| 6 | `payload` | `JSON` | Nội dung dữ liệu tạo thông báo |
| 7 | `status` | `ENUM('PENDING','SENT','FAILED','SKIPPED')` | Trạng thái xử lý outbox |
| 8 | `attempts` / `next_try_at` / `sent_at` / `last_error` | `INT` / `TIMESTAMP(3)` / `TIMESTAMP(3)` / `TEXT` | Cơ chế retry & log lỗi |

**Bảng `system_settings` (dữ liệu khởi tạo mặc định trong V6)**
- `AI_DAILY_QUOTA_PER_USER` = `50` (số lượt gọi AI tối đa/ngày/người dùng theo UTC).
- `GOOGLE_ALLOW_PERSONAL_ACCOUNTS` = `false` (chỉ cho phép tài khoản Học viện trừ khi Admin bật).
- `MAX_UPLOAD_FILE_SIZE_MB` = `20` (dung lượng tối đa cho mỗi tệp tải lên).

### 3.7. Tổng hợp các nhóm API Endpoints & Kênh Realtime (195 REST + 1 STOMP = 196 mapping)
Tất cả endpoint có tiền tố `/api/v1` (Swagger tại `/swagger-ui.html`).

| Controller (số mapping) | Tiền tố / Endpoint tiêu biểu |
| :--- | :--- |
| `AuthController` (4) | `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout` *(và `POST /auth/register` đã vô hiệu hóa, trả `403 REGISTRATION_DISABLED`)* |
| `UserController` (10) | `GET/PUT /users/me`, `PUT /users/me/password`, `GET/POST /users`, `GET /users/administrative-classes`, `PUT /users/{id}`, `.../password`, `.../role`, `.../status` |
| `CourseController` (13) | CRUD `/courses`, `/courses/{courseId}/chapters`, `/chapters/{chapterId}`, `/chapters/{chapterId}/topics`, `/topics/{topicId}` |
| `MaterialController` (10) | `GET /materials/classroom-sync/preview`, `POST /materials/classroom-sync`, upload/list `/courses/{courseId}/materials`, get/content/download/update/delete `/materials/{id}`, `POST /materials/{id}/reextract` |
| `UploadController` (2) | `POST /uploads/image`, `GET /uploads/images/{userId}/{fileName}` |
| `QuizController` (11) | `POST /quizzes/import`, list/get/preview/update/delete `/quizzes`, start/save-draft/submit/list `/quizzes/{id}/attempts`, `GET /attempts/{attemptId}` |
| `FlashcardController` (8) | CRUD `/flashcard-decks`, `POST /flashcard-decks/{id}/cards`, `GET /flashcard-decks/{id}/review`, `POST /flashcards/{id}/reviews` |
| `AnalyticsController` (5) | `GET /analytics/overview`, `/score-trend`, `/frequent-mistakes`, `/review-topics`, `/dashboard/student` |
| `AiController` (18) | `GET/DELETE /ai/jobs/{jobId}`, `POST /ai/summaries`, `GET /materials/{id}/summaries`, `GET/DELETE /ai/summaries/{id}`, `POST /ai/explanations`, `/ai/quizzes`, `/ai/flashcards`, `GET /ai/study-plans/context-preview`, `POST /ai/study-plans`, CRUD `/ai/chats`, `POST /ai/chats/{id}/messages`, `POST .../messages/stream` (SSE), `POST /ai/feedback` |
| `ClassroomController` (23) | CRUD `/classes`, `PUT /classes/{id}/status`, join requests (`/classes/join-requests`, `.../me`, `.../{reqId}`, duyệt/từ chối), members/co-teachers/leave, posts (CRUD + pin), class-materials (upload/download/delete), `POST /classes/{id}/quizzes/from-materials` |
| `AssignmentController` (17) | Tạo (JSON/multipart)/list/get/update/delete `/assignments`, download attachment, quiz start/submit, nộp bài (JSON/multipart), list/me/get/grade/reopen/download `/submissions` |
| `ClassTestController` (8) | Tạo (JSON/multipart)/list/update/delete `/tests`, start/submit attempt, `GET /tests/{id}/results` |
| `TeacherDashboardController` (1) | `GET /dashboard/teacher` |
| `ClassEventController` (4) | `POST/GET /classes/{id}/events`, `PUT/DELETE /events/{id}` |
| `ScheduleController` (6) | `GET /calendar`, CRUD `/personal-events`, `POST /personal-events/{id}/reset-google` |
| `CalendarImportController` (3) | `GET /calendar/import-template`, `POST /calendar/imports/preview`, `POST /calendar/imports/{importId}/confirm` |
| `GoogleIntegrationController` (5) | `GET /integrations/google/authorize`, `/status`, `/callback`, `POST /sync`, `DELETE /integrations/google` |
| `GoalController` (4) | CRUD `/goals` |
| `TaskController` (5) | CRUD `/tasks`, `PUT /tasks/{id}/complete` |
| `StudyPlanController` (2) | `GET /study-plans/{id}`, `PUT /study-plans/{id}/items/{itemId}` |
| `ChatController` (6) + `ChatWebSocketController` (1) | `GET /conversations`, `/members`, `POST /direct`, `GET/POST /{id}/messages`, `PUT /{id}/read`, STOMP `@MessageMapping("/conversations/{id}/messages")` |
| `NotificationController` (6) | `GET /notifications`, `/unread-count`, `PUT /{id}/read`, `PUT /read-all`, `GET/PUT /settings` |
| `AdminController` (14) | Quản trị `/admin/classes` (list/detail/create/update/owner/status/members/co-teachers/remove), `/admin/reports` (list/resolve), `/admin/settings` (get/update), `GET /admin/audit-logs` |
| `AdminImportController` (9) | 3 luồng `students`, `teachers`, `timetable` × (`GET .../template`, `POST .../preview`, `POST .../confirm`) |
| `ReportController` (1) | `POST /reports` (mọi vai trò gửi báo cáo/góp ý) |

---

## 4. DỮ LIỆU CHO CHƯƠNG 3: XÂY DỰNG HỆ THỐNG, GIAO DIỆN & KIỂM THỬ

### 4.1. Tổ chức mã nguồn & công cụ vận hành
- `backend/`: Dự án Maven Spring Boot 3.2.5 (`src/main/java/com/aistudy/assistant/...`, `src/main/resources/db/migration/`, `src/test/java/...`, `mvnw.cmd`).
- `desktop/`: Dự án Electron + React + TypeScript + Vite (`electron/main.ts`, `electron/preload.ts`, `electron-builder.yml`, `src/pages/`, `src/components/`, `src/services/`, `src/contexts/`, `src/hooks/`, `src/types/`, `src/utils/`).
- `docs/`: Tài liệu đặc tả, thiết kế, `API_CONTRACT.md`, `api/*.md`, `E2E_USER_FLOWS_GUIDE.md`, `TESTING_CHECKLIST.md`, `STUDYNEST_PM_AI_CONTEXT.md`, và thư mục **`docs/sample-imports/`** gồm 5 tệp mẫu:
  - `mau_cau_hoi_quiz.csv`
  - `mau_giang_vien.xlsx`
  - `mau_sinh_vien_CT8A_CT8B.xlsx`
  - `mau_thoi_khoa_bieu.xlsx`
  - `mau_thoi_khoa_bieu_trung_gio.xlsx`
- `docker-compose.yml`: Khởi chạy container `ai_study_assistant_mysql` (MySQL 8.0, UTF-8 `utf8mb4_unicode_ci`, UTC `+00:00`, cổng host `3307`).
- `start-demo.ps1` & `.env.example`: Kịch bản khởi chạy nhanh demo và mẫu biến môi trường (`MYSQL_*`, `JWT_SECRET`, `GEMINI_API_KEY`, `GEMINI_MODEL`, `APP_ENCRYPTION_KEY`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI`, `MAIL_*`).

### 4.2. Thuật toán & Kỹ thuật cốt lõi nổi bật (viết điểm nhấn cho Chương 3)

1. **Hybrid RAG & Caching (`HybridChunkRetrieverServiceImpl`, `AiRagCacheService`):**
   - Kết hợp tìm kiếm ngữ nghĩa vector cosine và điểm từ khóa:
     $$score = 0.75 \times semanticScore + 0.25 \times keywordScore$$
   - Ngưỡng lọc mặc định `minScore = 0.45`, chọn `topK = 5`, tối đa `10.000` ký tự context và `4` lượt lịch sử (`1.600` ký tự).
   - Bộ nhớ đệm LRU+TTL (`BoundedTtlCache`): query embedding (1.000 mục, 1.800s), material chunk vectors (500 mục, 1.800s), explanation (500 mục, 3.600s).
   - Cơ chế dự phòng tự động: khi chưa có embedding hoặc Gemini embedding lỗi, fallback về tìm kiếm từ khóa (`ChunkGroundingService`).

2. **Tác vụ AI bất đồng bộ & Map-Reduce (`AiJobWorker`, `IncrementalJsonArrayExtractor`):**
   - Poll hàng đợi mỗi `3.000ms`; không giữ DB transaction khi gọi Gemini.
   - Tóm tắt tài liệu dài vượt `80.000` ký tự được chia song song theo mô hình **Map-Reduce** (`summary-parallelism = 4`).
   - Hỗ trợ tách model nhanh (`thinking-budget-fast = 0`) và model suy luận (`thinking-budget-reasoning = 256`), có retry tự động bỏ `thinkingConfig` nếu API trả HTTP 400 invalid argument.
   - Với `QUIZ`/`FLASHCARD`, sử dụng `IncrementalJsonArrayExtractor` để phát live preview từng câu hỏi/thẻ lên giao diện khi đang sinh.

3. **Thuật toán lặp lại ngắt quãng SM-2 (`SpacedRepetitionCalculator`):**
   - Hệ số dễ mặc định `EF = 2.5`, tối thiểu `1.3`.
   - Công thức cập nhật `EF` (với `q = 3` Khó, `q = 4` Tốt, `q = 5` Dễ):
     $$\Delta EF = 0.1 - (5 - q) \times (0.08 + (5 - q) \times 0.02), \quad EF' = \max(1.3,\; EF + \Delta EF)$$
   - Quy tắc tính khoảng cách ôn (`intervalDays`) và thời điểm kế tiếp:
     - `FORGOT` (`q=1`): `EF' = max(1.3, EF - 0.20)`, `reps = 0`, `interval = 0`, ôn lại sau **10 phút**.
     - `HARD` (`q=3`): lần 1 → `1 ngày`; lần 2 → `3 ngày`; tiếp theo → `max(prev + 1, round(prev * 1.2))`.
     - `OK` (`q=4`): lần 1 → `1 ngày`; lần 2 → `6 ngày`; tiếp theo → `max(prev + 1, round(prev * EF'))`.
     - `EASY` (`q=5`): lần 1 → `4 ngày`; lần 2 → `10 ngày`; tiếp theo → `max(prev + 2, round(prev * EF' * 1.3))`.

4. **Bảo mật đa tầng (`SecurityConfig`, `TokenEncryptionService`, Electron `main.ts`):**
   - `TokenEncryptionService` mã hóa Google refresh token bằng `AES/GCM/NoPadding`, khóa 256-bit, IV ngẫu nhiên 96-bit (12 byte) mỗi lần mã hóa, GCM tag 128-bit.
   - `electron/main.ts` bật `contextIsolation: true`, `nodeIntegration: false`, `sandbox: true`; kiểm tra sender IPC (`assertTrustedSender`); lưu nhiều tài khoản chuyển nhanh trong `saved-accounts.enc` mã hóa qua OS keychain (`safeStorage`), ghi nguyên tử qua tệp `.tmp` + `renameSync`.

5. **Transactional Outbox & các Worker nhắc hạn tự động:**
   - `NotificationWorker`: quét `notification_outbox` mỗi **5 giây** (batch 50), đẩy `IN_APP` qua `/user/queue/notifications`, gửi `EMAIL` ngoài transaction có retry và ghi lỗi.
   - `DeadlineReminderScheduler` (mỗi **15 phút** / `900000ms`): nhắc hạn bài tập trước 24 giờ (`ASSIGNMENT_DUE_SOON`).
   - `EventReminderScheduler` (mỗi **10 phút** / `600000ms`): nhắc lịch sự kiện (`CLASS`/`TEST`/`MEETING`) trước 30 phút (`EVENT_REMINDER_30M`).
   - `TaskReminderScheduler` (mỗi **10 phút** / `600000ms`): nhắc nhiệm vụ đến giờ (`TASK_REMINDER`) và đánh dấu `MISSED` cho task `TODO` quá hạn theo ngày UTC.
   - **19 loại sự kiện thông báo được định dạng trong `NotificationWorker`:** `CLASS_JOIN_REQUEST_CREATED`, `CLASS_JOIN_REQUEST_APPROVED`, `CLASS_JOIN_REQUEST_REJECTED`, `CLASS_CO_TEACHER_ADDED`, `CLASS_OWNER_ASSIGNED`, `CLASS_MEMBER_REMOVED`, `ADMIN_CLASSROOM_STATUS_UPDATED`, `CLASS_POST_CREATED`, `ASSIGNMENT_CREATED`, `ASSIGNMENT_SUBMITTED`, `ASSIGNMENT_GRADED`, `ASSIGNMENT_REOPENED`, `ASSIGNMENT_DUE_SOON`, `CLASS_TEST_CREATED`, `CLASS_EVENT_CREATED`, `CLASS_EVENT_UPDATED`, `CLASS_EVENT_CANCELLED`, `EVENT_REMINDER_30M`, `TASK_REMINDER`. *(Riêng `NotificationServiceImpl.DEFAULT_EVENT_TYPES` khởi tạo **16** loại cài đặt bật/tắt kênh mặc định — chưa liệt kê sẵn 3 loại quản trị `CLASS_OWNER_ASSIGNED`, `CLASS_MEMBER_REMOVED`, `ADMIN_CLASSROOM_STATUS_UPDATED`.)*
   - *Lưu ý nghiệp vụ `reopen`:* `SubmissionServiceImpl.reopenSubmission` đặt `status = RETURNED`, xóa `score`/`gradedAt`/`idempotencyKey`, và trả cờ `reopened = true` trong `SubmissionResponse` để client mở lại form nộp.

### 4.3. Danh sách toàn bộ 31 màn hình giao diện hoạt động (phục vụ chụp ảnh minh họa *Hình 3.x*)
| STT | File trang (`desktop/src/pages/`) | Route | Vai trò | Chức năng chính |
| :---: | :--- | :--- | :---: | :--- |
| 1 | `LoginPage.tsx` | `/login` | Public | Đăng nhập & chọn tài khoản đã lưu (tài khoản do Quản trị viên cấp) |
| 2 | `DashboardPage.tsx` | `/dashboard` | All | Điều phối dashboard theo vai trò (`STUDENT` hiển thị Analytics, biểu đồ xu hướng điểm, lỗi sai, gợi ý ôn tập; `TEACHER` → `TeacherDashboardPage`; `ADMIN` → `AdminDashboardPage`) |
| 3 | `TeacherDashboardPage.tsx` | `/teacher/dashboard` | `TEACHER`/`ADMIN` | KPI giảng dạy, tiến độ thu bài, bài kiểm tra |
| 4 | `CoursesPage.tsx` | `/ai-materials` | `STUDENT` | Danh sách khóa học cá nhân (`TEACHER` tự redirect `/my-classes`) |
| 5 | `CourseDetailPage.tsx` | `/ai-materials/:courseId` | `STUDENT` | Chương, chủ đề, tài liệu, đồng bộ lớp học & tab AI (`CourseAiTabs`: tóm tắt, chat, giải thích nhanh) |
| 6 | `MaterialStudyPage.tsx` | `/materials/:materialId` | `STUDENT` | Không gian đọc tài liệu theo trang + AI Summary + Grounded Chat SSE + Giải thích + Quiz/Flashcard AI |
| 7 | `QuizTakePage.tsx` | `/quizzes/:quizId/take` | `STUDENT` | Làm bài quiz luyện tập, tự lưu nháp |
| 8 | `QuizResultPage.tsx` | `/attempts/:attemptId` | `STUDENT` | Xem điểm, giải thích & trích dẫn từng câu |
| 9 | `QuizHistoryPage.tsx` | `/history` | `STUDENT` | Lịch sử các lượt làm quiz |
| 10 | `FlashcardsPage.tsx` | `/flashcards` | `STUDENT` | Quản lý danh sách bộ thẻ (dạng hàng ngang, chọn khóa học tùy chọn) |
| 11 | `FlashcardReviewPage.tsx` | `/flashcards/:deckId/review` | `STUDENT` | Lật thẻ 3D (`Space`) & đánh giá SM-2 (`1–4`) |
| 12 | `ClassesPage.tsx` | `/classes`, `/my-classes` | All / `TEACHER` | Danh sách lớp học, tạo lớp / nhập mã tham gia |
| 13 | `ClassDetailPage.tsx` | `/classes/:classId` | All | Chi tiết lớp học 5 tab (Bảng tin, Tài liệu lớp, Bài tập, Bài kiểm tra, Thành viên) + QuizEditModal/QuizPreviewModal |
| 14 | `AssignmentsListPage.tsx` | `/assignments` | All | Danh sách bài tập (hàng ngang có lọc) |
| 15 | `AssignmentDetailPage.tsx` | `/assignments/:assignmentId` | All | Chi tiết, nộp bài (`ESSAY`/`QUIZ`), chấm/trả/mở lại, xem lại từng câu quiz |
| 16 | `TestsListPage.tsx` | `/tests` | All | Danh sách bài kiểm tra (hàng ngang, lọc, hiển thị lượt làm & khóa khi hết lượt) |
| 17 | `ClassTestTakePage.tsx` | `/tests/:testId/take` | `STUDENT` | Làm bài kiểm tra đếm ngược, tự nộp khi hết giờ |
| 18 | `ClassTestResultsPage.tsx` | `/tests/:testId/results` | `TEACHER`/`ADMIN` | Bảng điểm bài kiểm tra lớp & xem trước đề (`QuizPreviewModal`) |
| 19 | `TeacherMeetingsPage.tsx` | `/meetings` | `TEACHER`/`ADMIN` | Quản lý sự kiện & phòng họp Google Meet |
| 20 | `ClassStatisticsPage.tsx` | `/class-statistics` | `TEACHER`/`ADMIN` | Biểu đồ thống kê kết quả lớp học (Recharts) |
| 21 | `MessagesPage.tsx` | `/messages`, `/messages/:conversationId` | All | Chat 2 cột (`DIRECT`, `CLASSROOM`, `ADMIN_CLASS`), cursor scroll, đính kèm tệp |
| 22 | `NotificationsPage.tsx` | `/notifications`, `/notifications/settings` | All | Danh sách thông báo, lọc chưa đọc, cài đặt kênh In-App/Email |
| 23 | `CalendarPage.tsx` | `/calendar`, `/schedule` | All | Lịch Ngày/Tuần/Tháng, import `.ics`/`.csv`, đồng bộ Google Calendar, tích hợp task Study Plan |
| 24 | `StudyPlanPage.tsx` | `/study-plan` | `STUDENT` | Mục tiêu, task hằng ngày (tô nền hồng task `MISSED`), context preview & duyệt lộ trình AI |
| 25 | `ProfilePage.tsx` | `/profile` | All | Cập nhật hồ sơ, ảnh đại diện, đổi mật khẩu |
| 26 | `admin/AdminDashboardPage.tsx` | *(render qua `/dashboard`)* | `ADMIN` | Tổng quan vận hành hệ thống cho Admin |
| 27 | `admin/AdminUsersPage.tsx` | `/admin/users` | `ADMIN` | CRUD người dùng, đổi vai trò, khóa/mở khóa, import Excel SV/GV (`UserExcelImportModal`) |
| 28 | `admin/AdminClassesPage.tsx` | `/admin/classes` | `ADMIN` | Quản trị lớp toàn trường, chi tiết lớp (`AdminClassDetailModal`), import Excel TKB (`TimetableImportModal`) |
| 29 | `admin/AdminGovernancePage.tsx` | `/admin/reports`, `/admin/settings`, `/admin/audit-logs` | `ADMIN` | Xử lý báo cáo, cấu hình hạn mức/hệ thống, tra cứu audit logs |
| 30 | `ForbiddenPage.tsx` | `/403` | All | Trang báo lỗi không có quyền truy cập |
| 31 | `NotFoundPage.tsx` | `*` | All | Trang báo lỗi không tìm thấy đường dẫn |

**Thanh điều hướng Sidebar (`Sidebar.tsx`) theo vai trò:**
- `STUDENT`: Tổng quan, Lớp học, Lịch học, Bài tập, Bài kiểm tra, Tin nhắn, Kế hoạch học tập, Tài liệu AI, Flashcards, Hồ sơ.
- `TEACHER`: Tổng quan, Lớp của tôi, Bài tập, Bài kiểm tra, Lịch học, Cuộc họp, Tin nhắn, Thống kê lớp, Hồ sơ.
- `ADMIN`: Tổng quan, Người dùng, Lớp học, Báo cáo & Nhật ký, Cấu hình, Hồ sơ.

### 4.4. Kiểm thử ứng dụng (phục vụ mục 3.2 theo Mẫu 1)

#### a) Kiểm thử tự động Backend (`50` file `*Test.java`)
| Module | Số file test | Các lớp kiểm thử tiêu biểu |
| :--- | :---: | :--- |
| `ai` | **12** | `AiChatServiceTest`, `AiControllerStreamTest`, `AiJobServiceTest`, `AiJobWorkerTest`, `AiRagCacheServiceTest`, `HybridChunkRetrieverServiceTest`, `EmbeddingServiceImplTest`, `GeminiClientServiceImplTest`, `IncrementalJsonArrayExtractorTest`, `AiQuizValidatorTest`, `AiFlashcardValidatorTest`, `AiFeedbackServiceTest` |
| `learning` | **8** | `CourseServiceTest`, `MaterialServiceTest`, `FileProcessingServiceTest`, `FileStorageServiceImageTest`, `QuizServiceTest`, `SpacedRepetitionCalculatorTest`, `AnalyticsServiceTest`, `UploadControllerTest` |
| `schedule` | **8** | `ScheduleServiceTest`, `CalendarImportParserTest`, `CalendarImportServiceTest`, `GoogleIntegrationControllerWebTest`, `GoogleCalendarClientImplTest`, `GoogleIntegrationServiceTest`, `StudyPlanServiceTest`, `EventReminderSchedulerTest` |
| `admin` | **4** | `AdminControllerSecurityTest`, `AdminImportServiceTest`, `AdminServiceTest`, `AiQuotaServiceTest` |
| `classroom` | **4** | `ClassroomControllerSecurityTest`, `ClassMemberRepositoryQueryTest`, `ClassroomAccessServiceTest`, `ClassroomServiceTest` |
| `assignment` | **3** | `AssignmentSubmissionServiceTest`, `ClassTestServiceTest`, `TeacherDashboardServiceTest` |
| `chat` | **3** | `ChatServiceTest`, `ClassroomChatSyncServiceTest`, `AdministrativeClassChatSyncServiceTest` |
| `common` | **3** | `CommonFoundationTest`, `WebSocketAuthChannelInterceptorTest`, `TokenEncryptionServiceTest` |
| `meeting` | **2** | `ClassEventControllerWebTest`, `ClassEventServiceTest` |
| `notification` | **2** | `NotificationOutboxServiceTest`, `NotificationWorkerTest` |
| `identity` | **1** | `AuthServiceTest` |

#### b) Bộ Test Case nghiệm thu gợi ý (tổng hợp từ `docs/TESTING_CHECKLIST.md`)
> *Lưu ý:* Cột **Kết quả thực tế** để `[TỰ ĐIỀN sau khi chạy kiểm thử]` nhằm đảm bảo tính trung thực khoa học — tuyệt đối không tự điền `"Đạt"` khi chưa chạy thực tế.

| ID | Phân hệ / Chức năng | Mô tả Test Case | Các bước thực hiện chính | Kết quả mong đợi | Kết quả thực tế |
| :---: | :--- | :--- | :--- | :--- | :---: |
| TC01 | Xác thực | Đăng nhập theo 3 vai trò | Nhập email/mật khẩu hợp lệ của `STUDENT`/`TEACHER`/`ADMIN`, bấm Đăng nhập | Lưu token, chuyển `/dashboard`, hiển thị đúng menu Sidebar theo vai trò | `[TỰ ĐIỀN]` |
| TC02 | Xác thực | Khóa tạm do nhập sai mật khẩu | Nhập sai mật khẩu 5 lần liên tiếp | Trả lỗi `ACCOUNT_LOCKED`, tạm khóa 15 phút | `[TỰ ĐIỀN]` |
| TC03 | Xác thực | Xoay vòng Refresh Token chống gọi lặp | Gọi song song nhiều API khi `accessToken` hết hạn | Chỉ gọi `POST /auth/refresh` 1 lần, các request còn lại được chạy tiếp thành công | `[TỰ ĐIỀN]` |
| TC04 | Phân quyền | Truy cập trái quyền URL | Dùng `STUDENT` mở `#/admin/users` hoặc `#/tests/1/results` | Chuyển trang `403 Không có quyền truy cập` | `[TỰ ĐIỀN]` |
| TC05 | Tài liệu AI | Tải & trích xuất `.pdf`/`.docx`/`.txt` | Tải tệp ≤ 20MB vào khóa học | Trạng thái chuyển `UPLOADED` → `EXTRACTING` → `EXTRACTED`, xem được nội dung theo trang | `[TỰ ĐIỀN]` |
| TC06 | AI Tóm tắt | Tóm tắt bất đồng bộ & hủy job | Chọn mức *Ngắn/Vừa/Chi tiết*, gửi yêu cầu, thử hủy 1 job đang chạy | Nhận tiến độ qua STOMP (hoặc polling), hiển thị Markdown + model; job hủy chuyển `CANCELLED` | `[TỰ ĐIỀN]` |
| TC07 | Grounded Chat | Hỏi đáp có trích dẫn & báo sai | Đặt câu hỏi trong tài liệu, sau đó hỏi ngoài tài liệu (tắt/bật kiến thức ngoài) | Câu trong tài liệu hiện `sources[]` theo trang; câu ngoài tài liệu cảnh báo `grounded=false` hoặc tách hộp *Phần giải thích thêm* | `[TỰ ĐIỀN]` |
| TC08 | Quiz & Flashcards | Luyện tập quiz + SM-2 | Sinh/import quiz, nộp bài; mở flashcard, nhấn `Space` và phím `1–4` | Chấm điểm đúng, lưu `Idempotency-Key`, tính `nextReviewAt` theo SM-2 | `[TỰ ĐIỀN]` |
| TC09 | Lớp học | Tạo lớp, gửi & duyệt yêu cầu vào lớp | GV tạo lớp lấy mã; SV xin vào; GV duyệt | Thành viên vào lớp, tự động đồng bộ vào phòng chat lớp, nhận thông báo | `[TỰ ĐIỀN]` |
| TC10 | Bài tập | Nộp bài tập & kiểm soát nộp muộn | SV nộp trước/sau `dueAt` (khi `allowLate=true/false`); GV chấm & trả bài | Đánh dấu đúng `is_late`, chặn nộp khi hết hạn không cho muộn, hiển thị điểm theo `showScore` | `[TỰ ĐIỀN]` |
| TC11 | Kiểm tra định thời | Làm bài đếm ngược & tự nộp | SV bắt đầu bài kiểm tra, để hết giờ | Đồng hồ cảnh báo `< 2 phút`, tự động nộp khi hết giờ, khóa khi hết `maxAttempts` | `[TỰ ĐIỀN]` |
| TC12 | Chat Realtime | Gửi/nhận STOMP & fallback | Mở 2 cửa sổ chat cùng phòng, thử ngắt WS rồi gửi tin | Không trùng tin (`clientMessageId`), fallback REST khi mất mạng, đồng bộ đã đọc | `[TỰ ĐIỀN]` |
| TC13 | Lịch học & Google | Import `.ics`/`.csv` trùng giờ & Meet | Tải tệp `mau_thoi_khoa_bieu_trung_gio.xlsx` / CSV trùng giờ; tạo sự kiện Meet | Cảnh báo `hasConflict=true` ở bước xem trước; link Meet mở trình duyệt ngoài | `[TỰ ĐIỀN]` |
| TC14 | Study Plan AI | Sinh & duyệt kế hoạch từng mục | Bấm sinh kế hoạch, chọn *Chấp nhận* / *Chỉnh sửa* / *Bỏ qua* | Chỉ mục chấp nhận/chỉnh sửa tạo `tasks` và xuất hiện trên `/calendar` | `[TỰ ĐIỀN]` |
| TC15 | Admin Import | Import Excel SV/GV/TKB 2 bước | Tải tệp mẫu `docs/sample-imports/`, preview và confirm | Phát hiện dòng lỗi/trùng giờ trước khi ghi DB, tạo tài khoản + lớp hành chính chat + `audit_logs` | `[TỰ ĐIỀN]` |

### 4.5. Đóng gói & Triển khai
- **Cơ sở dữ liệu:** `docker compose up -d` (container `ai_study_assistant_mysql`, MySQL 8.0, port `3307`).
- **Backend:** `./mvnw.cmd test` & `./mvnw.cmd spring-boot:run` (cổng `8080`, Swagger `/swagger-ui.html`, Flyway tự chạy migration khi khởi động).
- **Desktop Client (`desktop/electron-builder.yml`, `appId: com.aistudy.assistant`):**
  - Windows: `NSIS` installer x64 (`${productName}-Setup-${version}.exe`), cho phép chọn thư mục cài, giữ dữ liệu khi gỡ (`deleteAppDataOnUninstall: false`).
  - Linux: `AppImage` x64 (`category: Education`).
  - macOS: `dmg` x64 & arm64 (`category: public.app-category.education`).

---

## 5. DỮ LIỆU CHO PHẦN KẾT LUẬN & HƯỚNG PHÁT TRIỂN

### 5.1. Kết quả đạt được
- Xây dựng hoàn chỉnh hệ thống **StudyNest** theo kiến trúc **Client–Server tách biệt + Modular Monolith** gồm **10 module nghiệp vụ + `common` + `config`**, **524** file Java, **26** controller (**195** REST endpoint gồm 1 endpoint đăng ký đã vô hiệu hóa + **1** STOMP = **196** mapping), **53** bảng CSDL MySQL được chuẩn hóa qua Flyway, **31** màn hình hoạt động (32 file `.tsx` trong `pages/` gồm `RegisterPage.tsx` redirect) và **50** file kiểm thử tự động.
- Triển khai thành công trợ lý AI bám sát tài liệu theo mô hình **Hybrid RAG** (kết hợp semantic cosine + từ khóa + cache LRU/TTL + fallback từ khóa), streaming SSE, xử lý bất đồng bộ qua `ai_jobs` và tóm tắt Map-Reduce cho tài liệu dài.
- Hoàn thiện chu trình học tập – luyện tập – đánh giá khép kín với Quiz (tự tạo AI, import Excel/CSV, tự luận/trắc nghiệm lớp học, bài kiểm tra định thời) và Flashcards theo thuật toán **SM-2**.
- Tích hợp đồng bộ với hệ sinh thái thực tế: **Google Gemini**, **Google Calendar OAuth2 & Google Meet**, **Email SMTP** (qua Transactional Outbox), **WebSocket STOMP** và bảo mật đa tầng (JWT rotation, RBAC, AES-256-GCM, Electron `safeStorage` + sandbox).
- Hỗ trợ vận hành mô hình nhà trường với chức năng **Admin Import Excel 2 bước** (SV, GV, TKB phát hiện trùng giờ), tự động đồng bộ nhóm chat lớp hành chính, hạn mức AI và nhật ký kiểm toán.

### 5.2. Hạn chế (trung thực từ hiện trạng dự án)
1. Chưa có ứng dụng di động riêng cho iOS/Android; chưa hỗ trợ chế độ ngoại tuyến (offline) toàn phần.
2. Phụ thuộc vào dịch vụ bên ngoài (Google Gemini API, Google OAuth2/Calendar, SMTP) — chất lượng và độ trễ AI chịu ảnh hưởng bởi nhà cung cấp.
3. Chưa triển khai xác thực đa yếu tố (2FA/MFA); cấu hình CORS hiện dùng `allowedOriginPatterns("*")` để tiện phát triển Electron/Vite nên cần siết chặt danh sách origin khi triển khai production.
4. Kho lưu trữ tệp đang đặt ở ổ đĩa cục bộ (`/uploads`), chưa tích hợp object storage phân tán (S3/MinIO) khi mở rộng nhiều instance Backend; message broker WebSocket đang dùng `SimpleBroker` trong bộ nhớ.
5. Chưa có bộ kiểm thử E2E giao diện tự động (Playwright/Cypress); phần `docs/TESTING_CHECKLIST.md` hiện cần chạy nghiệm thu thủ công.
6. Tham số `MAX_UPLOAD_FILE_SIZE_MB` trong `system_settings` đã được lưu/validate (`[1, 500]`, cache 30s) nhưng tầng kiểm tra tệp `FileStorageServiceImpl` hiện vẫn áp mức cố định 20MB (tài liệu) và 5MB (ảnh); chưa nối động sang `SystemSettingService`.

### 5.3. Hướng phát triển
- Nâng cấp **chế độ luyện tập tự chọn kiểu Anki** cho bộ Flashcard đã ôn (theo định hướng RFC đã có trong lịch sử commit).
- Triển khai **ứng dụng di động** (Flutter/React Native) kết nối REST/JWT & thông báo đẩy (FCM/APNs) để học mọi lúc mọi nơi.
- Chuyển lưu trữ tệp sang **Object Storage (S3/MinIO)**, dùng **Redis/RabbitMQ** làm WebSocket broker và distributed cache để hỗ trợ mở rộng ngang (horizontal scaling).
- Bổ sung **Vector Database chuyên dụng** (Qdrant/pgvector) thay vì lưu embedding dạng JSON trong MySQL để tăng tốc tìm kiếm RAG khi kho học liệu lớn.
- Tăng cường bảo mật production: bổ sung **2FA/MFA**, siết CORS/CSP, quay vòng khóa mã hóa, quản lý secret qua Vault/Cloud Secret Manager, và tự động hóa kiểm thử E2E (Playwright) + CI/CD.
- Mở rộng tích hợp **LMS** (Moodle, Canvas, Google Classroom), xuất báo cáo thống kê lớp ra Excel/PDF và nghiên cứu mô hình LLM triển khai nội bộ (self-hosted) cho bài toán bảo mật dữ liệu giáo dục.

---

## 6. GỢI Ý TÀI LIỆU THAM KHẢO
1. Spring Team, *Spring Boot 3.2 Reference Documentation*, https://docs.spring.io/spring-boot/docs/3.2.5/reference/html/
2. Spring Security, *Spring Security Reference (JWT & OAuth 2.0)*, https://docs.spring.io/spring-security/reference/
3. Electron, *Security, Context Isolation & `safeStorage` Documentation*, https://www.electronjs.org/docs/latest/tutorial/security
4. React & TypeScript, *React 18 Official Documentation*, https://react.dev/ & https://www.typescriptlang.org/docs/
5. MySQL, *MySQL 8.0 Reference Manual*, https://dev.mysql.com/doc/refman/8.0/en/
6. Redgate Flyway, *Flyway Database Migrations Documentation*, https://documentation.red-gate.com/fd
7. Google AI for Developers, *Gemini API & Embeddings Documentation*, https://ai.google.dev/gemini-api/docs
8. Google Developers, *Google Calendar API v3 Overview*, https://developers.google.com/calendar/api/guides/overview
9. Lewis, P. et al. (2020), *Retrieval-Augmented Generation for Knowledge-Intensive NLP Tasks*, NeurIPS 2020.
10. Wozniak, P. A. (1990), *SuperMemo 2 Algorithm (SM-2)*, https://super-memory.com/english/ol/sm2.htm
11. Chris Richardson, *Pattern: Transactional Outbox*, https://microservices.io/patterns/data/transactional-outbox.html
12. Apache Software Foundation, *Apache PDFBox & Apache POI Documentation*, https://pdfbox.apache.org/ & https://poi.apache.org/

---

## 7. BỘ PROMPT CHIA NHỎ ĐỂ GỬI CHO AI VIẾT BÁO CÁO (VĂN PHONG TỰ NHIÊN)

> **Cách dùng:** Đính kèm file `BAO_CAO_KY_THUAT_AI_CONTEXT.md` (cùng 2 file PDF mẫu nếu AI hỗ trợ) rồi gửi lần lượt từng prompt bên dưới. Khi AI viết xong một phần và bạn thấy ổn thì gửi prompt tiếp theo.

### Quy tắc văn phong dùng chung (dán ở đầu phiên chat)
```text
Tôi đính kèm file tóm tắt dự án StudyNest. Hãy đóng vai người hướng dẫn viết báo cáo đồ án/môn học tại Học viện Kỹ thuật Mật mã (KMA) bằng tiếng Việt.

Quy tắc bắt buộc trong suốt quá trình viết:
1. Bám sát 100% dữ liệu trong file đính kèm. Tuyệt đối không tự bịa thêm bảng, chức năng, số liệu hoặc tự ghi "Đạt" cho các ca kiểm thử thủ công.
2. Viết bằng ngôn ngữ tự nhiên, mạch lạc, dễ đọc, giống sinh viên Việt Nam trình bày báo cáo.
3. Hạn chế tối đa từ ngữ kỹ thuật và từ tiếng Anh chuyên sâu trong phần văn xuôi:
   - Nếu buộc phải nhắc tới tên công nghệ, thuật ngữ hoặc cơ chế (như JWT, RAG, SM-2, Outbox, Optimistic Locking...), hãy diễn đạt ý nghĩa bằng tiếng Việt dễ hiểu trước, chỉ để tên gốc trong ngoặc khi thật sự cần thiết.
   - Không liệt kê dày đặc tên hàm, tên class hoặc mã nguồn trong đoạn văn giải thích; chỉ giữ tên bảng/cột/endpoint trong các bảng thiết kế và sơ đồ.
4. Với thông tin cá nhân, giảng viên hướng dẫn, ảnh chụp màn hình và kết quả chạy kiểm thử tay, hãy đánh dấu rõ bằng [TỰ ĐIỀN: ...].
5. Bắt buộc đánh số liên tục theo từng chương cho TẤT CẢ hình ảnh, sơ đồ và bảng biểu (ví dụ: *Hình 2.1: Kiến trúc tổng thể hệ thống*, *Hình 2.2: Biểu đồ Use Case tổng quát*, *Bảng 2.1: Ma trận phân quyền*...). Đặt tên chú thích ngay dưới mỗi hình/sơ đồ và ngay trên mỗi bảng biểu; giữ đánh số nối tiếp liền mạch giữa các prompt cùng chương.
6. Mỗi lần tôi yêu cầu một phần, hãy viết thật đầy đủ, sâu sắc cho đúng phần đó rồi dừng lại chờ tôi duyệt trước khi sang phần tiếp theo.

Bây giờ hãy đọc toàn bộ file đính kèm và lập cho tôi **Đề cương chi tiết** (tới cấp mục 1.1.1, 2.1.1, 3.1.1...) theo khung kết hợp 2 báo cáo mẫu KMA để tôi duyệt trước.
```

### Prompt 1 — Phần đầu & Chương 1: Tổng quan đề tài
```text
Đề cương ổn rồi. Hãy viết đầy đủ **Phần đầu** và **Chương 1: Tổng quan đề tài**, giữ đúng văn phong tự nhiên, ít thuật ngữ kỹ thuật:
- Trang bìa (để chỗ trống [TỰ ĐIỀN] cho tên sinh viên, MSSV, lớp, giảng viên hướng dẫn, tên môn học/đồ án, ngày tháng).
- Lời cảm ơn và Lời cam đoan (ngắn gọn, chân thành, tự nhiên).
- Mục lục dự kiến, Danh mục hình ảnh dự kiến, Danh mục bảng biểu dự kiến.
- Danh mục từ viết tắt (giải thích ngắn gọn, dễ hiểu bằng tiếng Việt).
- Lời mở đầu (nêu lý do chọn đề tài và giới thiệu tóm tắt bố cục các chương).
- Chương 1: Tổng quan đề tài:
  + 1.1 Đặt vấn đề và thực trạng hiện nay.
  + 1.2 Mục tiêu, phạm vi, ranh giới hệ thống và ý nghĩa đề tài.
  + 1.3 Yêu cầu chức năng (theo 10 phân hệ nghiệp vụ) và yêu cầu phi chức năng (bảo mật, tốc độ/trải nghiệm, độ chính xác dữ liệu, tính dễ sử dụng).
  + 1.4 Giới thiệu các công nghệ được sử dụng (nêu đúng phiên bản từ file đính kèm, giải thích ngắn gọn "dùng để làm gì" bằng lời văn đời thường).
  + 1.5 Tổng kết chương 1.
```

### Prompt 2 — Chương 2 (Phần A): Kiến trúc, Phân quyền & Use Case
```text
Hãy viết tiếp **Chương 2: Phân tích và thiết kế hệ thống (Phần A)**, vẫn ưu tiên ngôn ngữ tự nhiên, dễ hiểu (hạn chế nhắc tên class/hàm trong đoạn văn):
- 2.1 Kiến trúc tổng thể hệ thống (diễn giải cách ứng dụng máy tính giao tiếp với máy chủ và các dịch vụ ngoài bằng lời dễ hiểu, kèm 1 sơ đồ PlantUML tổng thể).
- 2.2 Xác định tác nhân và ma trận phân quyền cho 3 nhóm người dùng (Sinh viên, Giảng viên, Quản trị viên).
- 2.3 Danh sách và biểu đồ Use Case (1 biểu đồ tổng quát + các biểu đồ chi tiết theo từng nhóm chức năng bằng PlantUML).
- 2.4 Bảng đặc tả chi tiết cho 12 Use Case trọng tâm (Tác nhân, Mô tả tóm tắt, Tiền điều kiện, Luồng cơ bản, Luồng thay thế/Ngoại lệ, Hậu điều kiện, Yêu cầu đặc biệt — diễn đạt từng bước như người dùng thao tác thực tế).
- Lưu ý đánh số rõ *Hình 2.1: ...*, *Hình 2.2: ...* ngay dưới mỗi sơ đồ PlantUML và *Bảng 2.1: ...*, *Bảng 2.2: ...* ngay trên mỗi bảng biểu.
```

### Prompt 3 — Chương 2 (Phần B): Biểu đồ tuần tự, CSDL & Giao tiếp hệ thống
```text
Hãy viết tiếp **Chương 2 (Phần B)** theo đúng dữ liệu trong file đính kèm:
- 2.5 Biểu đồ tuần tự cho các luồng cốt lõi (xuất sơ đồ PlantUML sạch sẽ và mỗi sơ đồ có 1 đoạn mô tả ngắn bằng tiếng Việt tự nhiên giải thích từng bước diễn ra).
- 2.6 Thiết kế cơ sở dữ liệu:
  + Sơ đồ quan hệ thực thể (ERD) bằng PlantUML.
  + Bảng tổng hợp đầy đủ 53 bảng dữ liệu (STT, Tên bảng, Phân hệ, Mô tả ngắn gọn bằng tiếng Việt dễ hiểu, Ràng buộc chính).
  + Bảng đặc tả cột chi tiết cho các bảng trọng tâm (STT, Tên cột, Kiểu dữ liệu, Mô tả/Ràng buộc).
- 2.7 Tổng hợp các nhóm giao tiếp giữa ứng dụng máy tính và máy chủ (API & kênh thời gian thực — trình bày gọn theo từng nhóm chức năng).
- 2.8 Tổng kết chương 2.
- Lưu ý đánh số nối tiếp từ Phần A cho tất cả hình và bảng (ví dụ nếu Phần A kết thúc ở Hình 2.x / Bảng 2.y thì Phần B tiếp tục từ Hình 2.(x+1) / Bảng 2.(y+1)).
```

### Prompt 4 — Chương 3 (Phần A): Xây dựng hệ thống & Các cơ chế nổi bật
```text
Hãy viết **Chương 3: Xây dựng hệ thống, giao diện và kiểm thử (Phần A)** bằng văn phong tự nhiên, dễ hiểu:
- 3.1 Tổ chức mã nguồn dự án và môi trường chạy.
- 3.2 Chi tiết triển khai 10 phân hệ nghiệp vụ. Với mỗi phân hệ, trình bày gọn theo 4 ý:
  + Khái quát phân hệ.
  + Người dùng và quyền thao tác.
  + Các chức năng chính.
  + Quy trình hoạt động thực tế (kể mạch lạc theo góc nhìn người dùng, hạn chế nhồi từ kỹ thuật).
- 3.3 Giới thiệu các điểm nổi bật của hệ thống bằng lời giải thích trực quan, dễ hình dung (có thể kèm ví dụ minh họa đơn giản):
  + Trợ lý AI tìm thông tin bám sát tài liệu và trích dẫn số trang.
  + Tóm tắt tài liệu dài theo từng phần rồi tổng hợp lại.
  + Ôn tập thẻ ghi nhớ theo chu kỳ lặp lại ngắt quãng SM-2.
  + Cơ chế bảo vệ dữ liệu và gửi thông báo đáng tin cậy, không bị trùng lặp.
```

### Prompt 5 — Chương 3 (Phần B): Giao diện, Kiểm thử & Đóng gói
```text
Hãy viết tiếp **Chương 3 (Phần B)**:
- 3.4 Thiết kế giao diện ứng dụng: liệt kê đầy đủ 31 màn hình hoạt động theo từng vai trò (Sinh viên, Giảng viên, Quản trị viên), mỗi màn hình mô tả ngắn gọn "dùng để làm gì, người dùng thấy gì và thao tác ra sao", đánh số liên tục chỗ chèn ảnh theo đúng định dạng `[ẢNH CHỤP MÀN HÌNH] — Hình 3.1: ...`, `Hình 3.2: ...` (nối tiếp nếu Phần A đã có Hình 3.x).
- 3.5 Kiểm thử ứng dụng:
  + Tóm tắt 50 file kiểm thử tự động phía máy chủ theo từng phân hệ (diễn giải dễ hiểu là đang kiểm tra những gì).
  + Bảng Test Case nghiệm thu gồm 15 ca kiểm thử (ID, Phân hệ/Chức năng, Mô tả, Các bước thực hiện, Kết quả mong đợi, Kết quả thực tế — để nguyên [TỰ ĐIỀN] ở cột Kết quả thực tế, tuyệt đối không tự ghi "Đạt").
- 3.6 Đóng gói, cài đặt và vận hành hệ thống (Windows/Linux/macOS, Docker cơ sở dữ liệu, Backend — hướng dẫn từng bước ngắn gọn, dễ làm theo).
- 3.7 Tổng kết chương 3.
```

### Prompt 6 — Kết luận, Hướng phát triển, Tài liệu tham khảo & Rà soát
```text
Hãy viết phần cuối báo cáo gồm:
- Chương 4 / Kết luận và hướng phát triển:
  + Kết quả đạt được (đối chiếu mục tiêu ban đầu, diễn đạt tự nhiên, rõ ràng).
  + Hạn chế của hệ thống (trung thực theo đúng file đính kèm).
  + Hướng phát triển trong tương lai.
- Tài liệu tham khảo (trình bày chuẩn đánh số [1], [2]...).
- Cuối cùng, rà soát lại và xuất **Danh mục hình ảnh** và **Danh mục bảng biểu** khớp đúng với những gì đã viết ở các phần trên (đánh dấu [TỰ ĐIỀN: số trang] để tôi cập nhật khi dàn trang Word).
```
