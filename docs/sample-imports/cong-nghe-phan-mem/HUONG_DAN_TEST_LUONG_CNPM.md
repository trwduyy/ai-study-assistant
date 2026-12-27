# Bộ dữ liệu & Kịch bản Test Luồng — Lớp học phần "Công nghệ phần mềm - L01"

Thư mục này chứa trọn bộ tệp mẫu (Excel, CSV, ICS, PDF, DOCX, TXT) đồng bộ theo đúng parser/validator thực tế của **StudyNest** để kiểm thử đầu-cuối toàn bộ luồng `ADMIN` → `TEACHER` → `STUDENT`.

> **Mật khẩu mặc định** cho mọi tài khoản tạo qua Admin Import Excel (`AdminImportServiceImpl`): **`Test@12345`** (đánh dấu `must_change_password = true`).
>
> **Đã đồng bộ tránh trùng với `ai-study-assistant-21-12.sql`:**
> - Các mã/email đã có sẵn trong DB (nên **đã loại khỏi** `01_danh_sach_sinh_vien_CNPM.xlsx` và `02_danh_sach_giang_vien_CNPM.xlsx`):
>   - Sinh viên: `CT080201`–`CT080206`, **`CT080212` (Nguyễn Trung Duy, `CT8B`)**, **`CT080219` (Vũ Đình Hiếu, `CT8B`)**, **`CT080235` (Đinh Đức Mạnh, `CT8B`)**.
>   - Giảng viên: `GV001`–`GV003` và **`GV004` (Nguyễn Đức Hiếu — `hieu.nd@actvn.edu.vn`)**.
> - Hai sinh viên **`CT080212`**, **`CT080219`** và giảng viên **`GV004` Nguyễn Đức Hiếu** đã có sẵn trong DB, nên được **gán trực tiếp vào lớp học phần `Công nghệ phần mềm - L01`** trong `03_thoi_khoa_bieu_CNPM_hop_le.xlsx`.
> - Toàn bộ khung giờ và phòng học trong `03_thoi_khoa_bieu_CNPM_hop_le.xlsx` đã được dời sang khung giờ trống, **không trùng** với 4 lớp hiện có trong DB (`Lập trình Mạng - N01`, `An toàn Cơ sở dữ liệu - N02`, `Trí tuệ Nhân tạo - N01`, `Quản trị dự án phần mềm - N01` của thầy Nguyễn Đức Hiếu).

---

## 1. Danh sách tệp trong bộ test

### A. Import Admin (`/admin/users`, `/admin/classes`)
| Tệp | Mục đích test |
| :--- | :--- |
| `01_danh_sach_sinh_vien_CNPM.xlsx` | Import **8 sinh viên MỚI** (không trùng DB dump): 6 SV `CT8B` (`CT080215` Trần Quang Huy, `CT080223` Lê Thị Thu Trang, `CT080228` Đỗ Hoàng Nam, `CT080241` Phạm Minh Anh, `CT080242` Ngô Gia Bảo, `CT080243` Đặng Thảo Vy) và 2 SV `CT8A` (`CT080231` Bùi Ngọc Linh, `CT080244` Hoàng Tuấn Kiệt) để test đồng bộ vào phòng chat lớp hành chính `CT8B`/`CT8A` sẵn có và cách ly dữ liệu. |
| `02_danh_sach_giang_vien_CNPM.xlsx` | Import **2 giảng viên MỚI** hợp lệ: `GV102` ThS. Nguyễn Thị Lan Anh (`lananh.nt@actvn.edu.vn` — test đồng giảng dạy / chuyển chủ nhiệm), `GV103` ThS. Phạm Quốc Bảo (`bao.pq@actvn.edu.vn`). (**GV Nguyễn Đức Hiếu `GV004` / `hieu.nd@actvn.edu.vn` đã có sẵn trong DB nên không đưa vào tệp này.**) |
| `03_thoi_khoa_bieu_CNPM_hop_le.xlsx` | Tạo **3 lớp học phần MỚI** hợp lệ từ `21/12/2026` → `28/02/2027` (không trùng giờ/phòng với bất kỳ lớp nào trong DB):<br>• **Công nghệ phần mềm - L01** (GV có sẵn **Nguyễn Đức Hiếu** `hieu.nd@actvn.edu.vn`, T2 `13:30–16:00` `TA2-304` & T6 `07:00–09:30` `TA2-406`, gồm **2 SV có sẵn** `CT080212`, `CT080219` + **6 SV mới** lớp hành chính `CT8B` `CT080215`, `CT080223`, `CT080228`, `CT080241`, `CT080242`, `CT080243`).<br>• **Kiểm thử phần mềm - N02** (GV Lan Anh, T3 `13:30–16:00` `TA1-305`, gồm `CT080212`, `CT080219`, `CT080231`, `CT080244`).<br>• **Phân tích thiết kế HTTT - N01** (GV Quốc Bảo, T4 `07:00–09:30` `TA2-203`, gồm `CT080231`, `CT080244`). |
| `04_thoi_khoa_bieu_CNPM_trung_gio.xlsx` | Test **cảnh báo trùng giờ** với ca CNPM - L01 Thứ 2 (`13:30–16:00`): trùng giảng viên (`hieu.nd@actvn.edu.vn`), trùng sinh viên (`CT080212`, `CT080219`, `CT080215`, `CT080241`, `CT080223`) và trùng nội bộ trong file (`CT080241`). |
| `05_danh_sach_sinh_vien_co_loi.xlsx` | Test **validate lỗi dòng** (thiếu mã SV, sai email, trùng mã SV trong tệp, thiếu lớp hành chính) — nút xác nhận phải bị khóa (`canConfirm = false`). |

### B. Tài liệu lớp & Tài liệu AI RAG (`tai-lieu-lop/`)
- `CNPM_Chuong1_Tong_Quan_Quy_Trinh.pdf` — **PDF 4 trang** tiếng Việt Unicode (Waterfall, V-Model, Incremental, Spiral, Agile/Scrum, bảng so sánh). Dùng test trích xuất theo trang, tóm tắt Map-Reduce/ngắn-vừa-chi tiết, Grounded Chat có trích dẫn `Trang 1..4`.
- `CNPM_Chuong2_Phan_Tich_Yeu_Cau_UML.docx` — **DOCX** (FR vs NFR, Use Case include/extend, đặc tả 7 trường, Class/Sequence/Activity Diagram, SMART/INVEST).
- `CNPM_Chuong3_Kien_Truc_Thiet_Ke_SOLID.txt` — **TXT** UTF-8 (Layered, MVC, Modular Monolith, Microservices, Cohesion/Coupling, SOLID, Design Patterns, Outbox/Idempotency/Optimistic Locking).
- `CNPM_Chuong4_Kiem_Thu_Phan_Mem.pdf` — **PDF 3 trang** (Unit/Integration/System/Acceptance, Hộp đen vs Hộp trắng, BVA/EP, Bug Life Cycle, TDD/CI).
- `CNPM_De_Cuong_Mon_Hoc_L01.docx` — **DOCX** Đề cương chi tiết học phần `Công nghệ phần mềm - L01` của GV Nguyễn Đức Hiếu (trọng số 30/20/50, quy định nộp bài).

### C. Bài tập, Bài nộp & Kiểm tra tự luận (`bai-tap/`)
- `BT01_De_Bai_Phan_Tich_UseCase_StudyNest.docx` — Tệp đề bài GV đính kèm khi tạo bài tập `ESSAY`.
- `BT01_Bai_Nop_CT080212_NguyenTrungDuy.docx` — Bài nộp mẫu của **Nguyễn Trung Duy (`CT080212`)**.
- `BT01_Bai_Nop_CT080219_VuDinhHieu.pdf` — Bài nộp mẫu của **Vũ Đình Hiếu (`CT080219`)** (test chấm điểm / nộp muộn).
- `KT01_De_Bai_Tu_Luan_Thiet_Ke_He_Thong.pdf` — Tệp đề bài GV đính kèm khi tạo **Bài kiểm tra định thời tự luận (`ESSAY`)**.

### D. Ngân hàng câu hỏi Quiz (`quiz/`)
- `CNPM_Cau_Hoi_Quiz_Chuong1_2.csv` — **12 câu** (gồm câu chọn 1 `SINGLE_CHOICE` và chọn nhiều `MULTI_CHOICE`, có `explanation`).
- `CNPM_Cau_Hoi_Quiz_Chuong3_4.xlsx` — **10 câu** định dạng Excel (kiểm thử nhánh import `.xlsx` của `QuizImportService`).

### E. Import Lịch cá nhân (`lich-ca-nhan/`)
- `Lich_Ca_Nhan_CT080212.csv` — 5 sự kiện cá nhân (dòng 1 cố tình **trùng giờ Thứ 2 `28/12/2026 14:00–15:00`** với lớp CNPM `13:30–16:00`; các dòng còn lại không trùng lịch DB lẫn lớp mới).
- `Lich_On_Thi_CNPM.ics` — 4 `VEVENT` chuẩn iCalendar `Asia/Ho_Chi_Minh` (sự kiện đầu cố tình **trùng giờ Thứ 6 `25/12/2026 07:30–09:00`** với lớp CNPM `07:00–09:30`; các sự kiện còn lại không trùng lịch DB lẫn lớp mới).

### F. Kiểm thử lỗi biên (`test-loi/`)
- `Tai_Lieu_Qua_It_Chu_Test_Failed.pdf` — PDF có `< 50` ký tự để kiểm tra trạng thái `FAILED` (`SCANNED_DOCUMENT_UNSUPPORTED`) và nút **Trích xuất lại**.

---

## 2. Thứ tự chạy test luồng nhanh (end-to-end)

1. **`ADMIN` (`/admin/users` → Import Excel):**
   - Thử upload `05_danh_sach_sinh_vien_co_loi.xlsx` trước → xác nhận hiện lỗi từng dòng và không cho bấm Xác nhận.
   - Upload & xác nhận `01_danh_sach_sinh_vien_CNPM.xlsx` (8 SV mới — không đụng `CT080212`, `CT080219`, `CT080205`, `CT080235` đã có sẵn) và `02_danh_sach_giang_vien_CNPM.xlsx` (2 GV mới — không đụng `GV004` Nguyễn Đức Hiếu đã có sẵn).
   - Kiểm tra các SV mới được tự đồng bộ vào nhóm chat lớp hành chính **`CT8B`** và **`CT8A`** đã có sẵn trong DB.
2. **`ADMIN` (`/admin/classes` → Import TKB):**
   - Upload & xác nhận `03_thoi_khoa_bieu_CNPM_hop_le.xlsx` → sinh 3 lớp học phần mới và toàn bộ buổi học từ `21/12/2026` đến `28/02/2027` (**0 cảnh báo trùng giờ** với các lớp có sẵn trong DB).
   - Thử upload `04_thoi_khoa_bieu_CNPM_trung_gio.xlsx` → xác nhận hệ thống cảnh báo trùng giờ với ca Thứ 2 `13:30–16:00` cho cả GV `hieu.nd@actvn.edu.vn` và SV `CT080212`, `CT080219`, `CT080215`, `CT080223`, `CT080241`.
   - Thử mở chi tiết lớp **`Công nghệ phần mềm - L01`**, thêm `ThS. Nguyễn Thị Lan Anh` làm `CO_TEACHER`.
3. **`TEACHER` (`hieu.nd@actvn.edu.vn` — GV Nguyễn Đức Hiếu sẵn có trong DB):**
   - Mở lớp **Công nghệ phần mềm - L01**:
     - Tab **Bảng tin:** đăng & ghim thông báo chào mừng lớp học phần `L01`.
     - Tab **Tài liệu lớp:** upload cả 5 file trong `tai-lieu-lop/` + thử tạo Quiz AI trực tiếp từ tài liệu lớp.
     - Import Quiz: vào luồng Import Quiz → upload `quiz/CNPM_Cau_Hoi_Quiz_Chuong1_2.csv` và `quiz/CNPM_Cau_Hoi_Quiz_Chuong3_4.xlsx`, mở `QuizPreviewModal` kiểm tra đáp án & giải thích.
     - Tab **Bài tập:** tạo BT01 (`ESSAY`, đính kèm `BT01_De_Bai_Phan_Tich_UseCase_StudyNest.docx`) và BT02 (`QUIZ`, gắn bộ quiz vừa import, thử tắt `showAnswers`).
     - Tab **Bài kiểm tra:** tạo KT01 (`QUIZ`, `maxAttempts = 1`, `durationMinutes = 15`) và KT02 (`ESSAY`, đính kèm `KT01_De_Bai_Tu_Luan_Thiet_Ke_He_Thong.pdf`).
     - Tab **Cuộc họp (`/meetings`):** tạo 1 buổi seminar CNPM (dán link Meet thủ công hoặc bật tự tạo Meet nếu đã nối Google `mode=meet`).
4. **`STUDENT 1` — Nguyễn Trung Duy (`ct080212@actvn.edu.vn` — tài khoản sẵn có trong DB):**
   - Kiểm tra `/calendar` thấy lịch `Công nghệ phần mềm - L01` ngay tuần `21/12/2026`.
   - Test **Import lịch cá nhân** với `Lich_Ca_Nhan_CT080212.csv` và `Lich_On_Thi_CNPM.ics` → kiểm tra badge **Trùng giờ** hoạt động.
   - Vào `/assignments`: nộp `BT01_Bai_Nop_CT080212_NguyenTrungDuy.docx`, làm BT02 (`QUIZ`).
   - Vào `/tests`: làm KT01 (`QUIZ`) → xác nhận sau khi nộp hết lượt thì thẻ bị **khóa trên `/tests`**.
   - Vào `/ai-materials`: tạo khóa học `"Công nghệ phần mềm"`, **đồng bộ tài liệu từ lớp học** (`classroom-sync`), hoặc upload trực tiếp 5 file trong `tai-lieu-lop/` + `test-loi/Tai_Lieu_Qua_It_Chu_Test_Failed.pdf` (xác nhận file lỗi chuyển `FAILED`).
   - Test **AI Tóm tắt** (*Ngắn / Vừa / Chi tiết*) và **Grounded Chat SSE**:
     - Câu hỏi trong tài liệu: *"Sự khác nhau chính giữa mô hình Waterfall và Agile/Scrum là gì?"*, *"Quan hệ `<<include>>` và `<<extend>>` trong Use Case khác nhau thế nào?"*, *"Phân tích giá trị biên (BVA) là gì?"* → phải có `sources[]` trích dẫn đúng tài liệu & trang.
     - Câu hỏi ngoài tài liệu (tắt *Kiến thức ngoài*): *"Giá Bitcoin hôm nay là bao nhiêu?"* → phải trả `grounded = false` với câu *"Tài liệu hiện tại chưa có thông tin để kết luận"*.
   - Test **Flashcards (SM-2)** (thử tạo bộ thẻ không gắn khóa học) và **Study Plan AI** (`context-preview` → duyệt từng mục → thấy task hiện trên `/calendar` & `/dashboard`).
   - Test **Chat** (`/messages`): nhắn trong phòng `Công nghệ phần mềm - L01`, phòng lớp hành chính `CT8B`, và chat 1-1 với `Vũ Đình Hiếu` / `Nguyễn Đức Hiếu`.
5. **`STUDENT 2` — Vũ Đình Hiếu (`ct080219@actvn.edu.vn` — tài khoản sẵn có trong DB):**
   - Nộp `BT01_Bai_Nop_CT080219_VuDinhHieu.pdf` (có thể chỉnh hạn nộp để test `is_late` / mở lại quyền nộp `reopen`).
   - Nhắn tin realtime chéo với Nguyễn Trung Duy trong phòng `CT8B` và phòng lớp `Công nghệ phần mềm - L01`.
6. **`STUDENT 3` (Ngoài lớp) — Bùi Ngọc Linh (`ct080231@actvn.edu.vn` / `Test@12345`, lớp `CT8A`):**
   - Xác nhận **KHÔNG** thấy lớp `Công nghệ phần mềm - L01` và **KHÔNG** thấy phòng chat `CT8B` (chỉ thấy `CT8A`).
   - Thử xin vào lớp `Công nghệ phần mềm - L01` bằng mã lớp 8 ký tự → `Nguyễn Đức Hiếu` duyệt (`APPROVED`) → xác nhận nhận thông báo chuông realtime và vào được phòng chat lớp.
