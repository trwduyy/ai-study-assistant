# Bộ dữ liệu & Kịch bản Test Luồng — Môn "Công nghệ phần mềm" (CT8B)

Thư mục này chứa trọn bộ tệp mẫu (Excel, CSV, ICS, PDF, DOCX, TXT) đồng bộ theo đúng parser/validator thực tế của **StudyNest** để kiểm thử đầu-cuối toàn bộ luồng `ADMIN` → `TEACHER` → `STUDENT`.

> **Mật khẩu mặc định** cho mọi tài khoản tạo qua Admin Import Excel (`AdminImportServiceImpl`): **`Test@12345`** (đánh dấu `must_change_password = true`).

---

## 1. Danh sách tệp trong bộ test

### A. Import Admin (`/admin/users`, `/admin/classes`)
| Tệp | Mục đích test |
| :--- | :--- |
| `01_danh_sach_sinh_vien_CNPM.xlsx` | Import **8 sinh viên** hợp lệ: **`CT080212` Nguyễn Trung Duy (`CT8B`)**, **`CT080219` Vũ Đình Hiếu (`CT8B`)**, 4 SV khác lớp `CT8B` và 2 SV lớp `CT8A` (`CT080231`, `CT080235`) để test cách ly dữ liệu & phòng chat lớp hành chính riêng. |
| `02_danh_sach_giang_vien_CNPM.xlsx` | Import **3 giảng viên** hợp lệ: **`GV101` TS. Lê Đức Thuận** (`thuan.ld@actvn.edu.vn`), `GV102` ThS. Nguyễn Thị Lan Anh (`lananh.nt@actvn.edu.vn` — test đồng giảng dạy / chuyển chủ nhiệm), `GV103` ThS. Phạm Quốc Bảo (`bao.pq@actvn.edu.vn`). |
| `03_thoi_khoa_bieu_CNPM_hop_le.xlsx` | Tạo **3 lớp học phần** hợp lệ từ `21/12/2026` → `28/02/2027` (hiển thị ngay tuần hiện tại!):<br>• **Công nghệ phần mềm - L01 (CT8B)** (GV Lê Đức Thuận, T2 `07:00–09:30` `TA2-301` & T5 `13:30–16:00` `TA2-402`, gồm 6 SV `CT8B` — chừa 2 SV `CT8A` bên ngoài).<br>• **Kiểm thử phần mềm - N02** (GV Lan Anh, T3 `09:40–12:10` `TA1-205`).<br>• **Phân tích thiết kế HTTT - N01** (GV Quốc Bảo, T4 `07:00–09:30` `TA2-203`). |
| `04_thoi_khoa_bieu_CNPM_trung_gio.xlsx` | Test **cảnh báo trùng giờ** cả giảng viên (`thuan.ld@actvn.edu.vn`) lẫn sinh viên (`CT080212`, `CT080219`) và trùng nội bộ trong file. |
| `05_danh_sach_sinh_vien_co_loi.xlsx` | Test **validate lỗi dòng** (thiếu mã SV, sai email, trùng mã SV trong tệp, thiếu lớp hành chính) — nút xác nhận phải bị khóa (`canConfirm = false`). |

### B. Tài liệu lớp & Tài liệu AI RAG (`tai-lieu-lop/`)
- `CNPM_Chuong1_Tong_Quan_Quy_Trinh.pdf` — **PDF 4 trang** tiếng Việt Unicode (Waterfall, V-Model, Incremental, Spiral, Agile/Scrum, bảng so sánh). Dùng test trích xuất theo trang, tóm tắt Map-Reduce/ngắn-vừa-chi tiết, Grounded Chat có trích dẫn `Trang 1..4`.
- `CNPM_Chuong2_Phan_Tich_Yeu_Cau_UML.docx` — **DOCX** (FR vs NFR, Use Case include/extend, đặc tả 7 trường, Class/Sequence/Activity Diagram, SMART/INVEST).
- `CNPM_Chuong3_Kien_Truc_Thiet_Ke_SOLID.txt` — **TXT** UTF-8 (Layered, MVC, Modular Monolith, Microservices, Cohesion/Coupling, SOLID, Design Patterns, Outbox/Idempotency/Optimistic Locking).
- `CNPM_Chuong4_Kiem_Thu_Phan_Mem.pdf` — **PDF 3 trang** (Unit/Integration/System/Acceptance, Hộp đen vs Hộp trắng, BVA/EP, Bug Life Cycle, TDD/CI).
- `CNPM_De_Cuong_Mon_Hoc_CT8B.docx` — **DOCX** Đề cương chi tiết môn học của TS. Lê Đức Thuận (trọng số 30/20/50, quy định nộp bài).

### C. Bài tập, Bài nộp & Kiểm tra tự luận (`bai-tap/`)
- `BT01_De_Bai_Phan_Tich_UseCase_StudyNest.docx` — Tệp đề bài GV đính kèm khi tạo bài tập `ESSAY`.
- `BT01_Bai_Nop_CT080212_NguyenTrungDuy.docx` — Bài nộp mẫu của **Nguyễn Trung Duy (`CT080212`)**.
- `BT01_Bai_Nop_CT080219_VuDinhHieu.pdf` — Bài nộp mẫu của **Vũ Đình Hiếu (`CT080219`)** (test chấm điểm / nộp muộn).
- `KT01_De_Bai_Tu_Luan_Thiet_Ke_He_Thong.pdf` — Tệp đề bài GV đính kèm khi tạo **Bài kiểm tra định thời tự luận (`ESSAY`)**.

### D. Ngân hàng câu hỏi Quiz (`quiz/`)
- `CNPM_Cau_Hoi_Quiz_Chuong1_2.csv` — **12 câu** (gồm câu chọn 1 `SINGLE_CHOICE` và chọn nhiều `MULTI_CHOICE`, có `explanation`).
- `CNPM_Cau_Hoi_Quiz_Chuong3_4.xlsx` — **10 câu** định dạng Excel (kiểm thử nhánh import `.xlsx` của `QuizImportService`).

### E. Import Lịch cá nhân (`lich-ca-nhan/`)
- `Lich_Ca_Nhan_CT080212.csv` — 5 sự kiện cá nhân (dòng 1 cố tình **trùng giờ Thứ 2 `28/12/2026 08:00–09:00`** với lớp CNPM `07:00–09:30`).
- `Lich_On_Thi_CNPM.ics` — 4 `VEVENT` chuẩn iCalendar `Asia/Ho_Chi_Minh` (sự kiện đầu cố tình **trùng giờ Thứ 5 `24/12/2026 14:00–15:30`** với lớp CNPM `13:30–16:00`).

### F. Kiểm thử lỗi biên (`test-loi/`)
- `Tai_Lieu_Qua_It_Chu_Test_Failed.pdf` — PDF có `< 50` ký tự để kiểm tra trạng thái `FAILED` (`SCANNED_DOCUMENT_UNSUPPORTED`) và nút **Trích xuất lại**.

---

## 2. Thứ tự chạy test luồng nhanh (end-to-end)

1. **`ADMIN` (`/admin/users` → Import Excel):**
   - Thử upload `05_danh_sach_sinh_vien_co_loi.xlsx` trước → xác nhận hiện lỗi từng dòng và không cho bấm Xác nhận.
   - Upload & xác nhận `01_danh_sach_sinh_vien_CNPM.xlsx` (8 SV) và `02_danh_sach_giang_vien_CNPM.xlsx` (3 GV).
   - Kiểm tra hệ thống đã tự tạo nhóm chat lớp hành chính **`CT8B`** (6 SV) và **`CT8A`** (2 SV).
2. **`ADMIN` (`/admin/classes` → Import TKB):**
   - Upload & xác nhận `03_thoi_khoa_bieu_CNPM_hop_le.xlsx` → sinh 3 lớp học phần và toàn bộ buổi học từ `21/12/2026` đến `28/02/2027`.
   - Thử upload `04_thoi_khoa_bieu_CNPM_trung_gio.xlsx` → xác nhận hệ thống cảnh báo trùng giờ cả giảng viên `thuan.ld@actvn.edu.vn` và sinh viên `CT080212`, `CT080219`.
   - Thử mở chi tiết lớp **`Công nghệ phần mềm - L01 (CT8B)`**, thêm `ThS. Nguyễn Thị Lan Anh` làm `CO_TEACHER`.
3. **`TEACHER` (`thuan.ld@actvn.edu.vn` / `Test@12345`):**
   - Mở lớp **Công nghệ phần mềm - L01 (CT8B)**:
     - Tab **Bảng tin:** đăng & ghim thông báo chào mừng lớp `CT8B`.
     - Tab **Tài liệu lớp:** upload cả 5 file trong `tai-lieu-lop/` + thử tạo Quiz AI trực tiếp từ tài liệu lớp.
     - Import Quiz: vào luồng Import Quiz → upload `quiz/CNPM_Cau_Hoi_Quiz_Chuong1_2.csv` và `quiz/CNPM_Cau_Hoi_Quiz_Chuong3_4.xlsx`, mở `QuizPreviewModal` kiểm tra đáp án & giải thích.
     - Tab **Bài tập:** tạo BT01 (`ESSAY`, đính kèm `BT01_De_Bai_Phan_Tich_UseCase_StudyNest.docx`) và BT02 (`QUIZ`, gắn bộ quiz vừa import, thử tắt `showAnswers`).
     - Tab **Bài kiểm tra:** tạo KT01 (`QUIZ`, `maxAttempts = 1`, `durationMinutes = 15`) và KT02 (`ESSAY`, đính kèm `KT01_De_Bai_Tu_Luan_Thiet_Ke_He_Thong.pdf`).
     - Tab **Cuộc họp (`/meetings`):** tạo 1 buổi seminar CNPM (dán link Meet thủ công hoặc bật tự tạo Meet nếu đã nối Google `mode=meet`).
4. **`STUDENT 1` — Nguyễn Trung Duy (`ct080212@actvn.edu.vn` / `Test@12345`):**
   - Kiểm tra `/calendar` thấy lịch `Công nghệ phần mềm - L01` ngay tuần `21/12/2026`.
   - Test **Import lịch cá nhân** với `Lich_Ca_Nhan_CT080212.csv` và `Lich_On_Thi_CNPM.ics` → kiểm tra badge **Trùng giờ** hoạt động.
   - Vào `/assignments`: nộp `BT01_Bai_Nop_CT080212_NguyenTrungDuy.docx`, làm BT02 (`QUIZ`).
   - Vào `/tests`: làm KT01 (`QUIZ`) → xác nhận sau khi nộp hết lượt thì thẻ bị **khóa trên `/tests`**.
   - Vào `/ai-materials`: tạo khóa học `"Công nghệ phần mềm"`, **đồng bộ tài liệu từ lớp học** (`classroom-sync`), hoặc upload trực tiếp 5 file trong `tai-lieu-lop/` + `test-loi/Tai_Lieu_Qua_It_Chu_Test_Failed.pdf` (xác nhận file lỗi chuyển `FAILED`).
   - Test **AI Tóm tắt** (*Ngắn / Vừa / Chi tiết*) và **Grounded Chat SSE**:
     - Câu hỏi trong tài liệu: *"Sự khác nhau chính giữa mô hình Waterfall và Agile/Scrum là gì?"*, *"Quan hệ `<<include>>` và `<<extend>>` trong Use Case khác nhau thế nào?"*, *"Phân tích giá trị biên (BVA) là gì?"* → phải có `sources[]` trích dẫn đúng tài liệu & trang.
     - Câu hỏi ngoài tài liệu (tắt *Kiến thức ngoài*): *"Giá Bitcoin hôm nay là bao nhiêu?"* → phải trả `grounded = false` với câu *"Tài liệu hiện tại chưa có thông tin để kết luận"*.
   - Test **Flashcards (SM-2)** (thử tạo bộ thẻ không gắn khóa học) và **Study Plan AI** (`context-preview` → duyệt từng mục → thấy task hiện trên `/calendar` & `/dashboard`).
   - Test **Chat** (`/messages`): nhắn trong phòng `Công nghệ phần mềm - L01 (CT8B)`, phòng lớp hành chính `CT8B`, và chat 1-1 với `Vũ Đình Hiếu` / `TS. Lê Đức Thuận`.
5. **`STUDENT 2` — Vũ Đình Hiếu (`ct080219@actvn.edu.vn` / `Test@12345`):**
   - Nộp `BT01_Bai_Nop_CT080219_VuDinhHieu.pdf` (có thể chỉnh hạn nộp để test `is_late` / mở lại quyền nộp `reopen`).
   - Nhắn tin realtime chéo với Nguyễn Trung Duy trong phòng `CT8B` và phòng lớp CNPM.
6. **`STUDENT 3` (Ngoài lớp) — Bùi Ngọc Linh (`ct080231@actvn.edu.vn` / `Test@12345`, lớp `CT8A`):**
   - Xác nhận **KHÔNG** thấy lớp `Công nghệ phần mềm - L01 (CT8B)` và **KHÔNG** thấy phòng chat `CT8B` (chỉ thấy `CT8A`).
   - Thử xin vào lớp `Công nghệ phần mềm - L01 (CT8B)` bằng mã lớp 8 ký tự → `TS. Lê Đức Thuận` duyệt (`APPROVED`) → xác nhận nhận thông báo chuông realtime và vào được phòng chat lớp.
