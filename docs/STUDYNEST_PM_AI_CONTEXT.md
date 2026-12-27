# TÀI LIỆU MÔ TẢ TỔNG QUAN DỰ ÁN STUDYNEST
> **Mục đích tài liệu:** Cung cấp thông tin tổng quan về sản phẩm, đối tượng sử dụng, phạm vi chức năng, công nghệ nền tảng và quy mô của dự án **StudyNest** bằng ngôn ngữ nghiệp vụ để phục vụ công tác lập kế hoạch và viết báo cáo môn Quản trị dự án phần mềm.

---

## 1. THÔNG TIN ĐỊNH DANH & TỔNG QUAN DỰ ÁN

- **Tên đề tài:** Xây dựng và triển khai ứng dụng Desktop hỗ trợ giảng dạy và học tập thông minh tích hợp trí tuệ nhân tạo (AI).
- **Tên sản phẩm / Thương hiệu:** **StudyNest**.
- **Loại sản phẩm:** Ứng dụng máy tính (Desktop) đa nền tảng (Windows, Linux, macOS) kết nối hệ thống máy chủ tập trung.
- **Triết lý & Chu trình giá trị cốt lõi:**
  Tổ chức học liệu → Hiểu sâu cùng trợ lý AI bám sát tài liệu → Luyện tập (Trắc nghiệm & Thẻ ghi nhớ) → Kiểm tra & Đánh giá tự động → Phân tích điểm yếu và Cải thiện kết quả học tập.
- **Bài toán thực tế cần giải quyết:**
  - Sinh viên và giảng viên hiện phải sử dụng rời rạc nhiều công cụ khác nhau (lưu tài liệu một nơi, xem thời khóa biểu một nơi, giao nộp bài tập một nơi, nhắn tin trao đổi một nơi và dùng công cụ AI bên ngoài không gắn với giáo trình môn học).
  - Các công cụ hỏi đáp AI phổ thông dễ đưa ra thông tin thiếu chính xác do không bám sát tài liệu môn học cụ thể, không có trích dẫn nguồn theo trang và không liên kết với kết quả luyện tập của người học.
  - Giảng viên tốn nhiều thời gian để biên soạn câu hỏi trắc nghiệm từ bài giảng, duyệt danh sách lớp, nhắc hạn nộp bài và theo dõi tiến độ học tập của từng sinh viên.
  - Quản trị viên nhà trường thiếu công cụ tập trung để nhập dữ liệu sinh viên, giảng viên, thời khóa biểu hàng loạt, kiểm soát hạn mức sử dụng AI và theo dõi lịch sử vận hành hệ thống.
- **Giải pháp StudyNest:** Xây dựng một ứng dụng máy tính thống nhất tích hợp quản lý học tập cá nhân, lớp học trực tuyến, giao nộp bài tập và bài kiểm tra định thời, thời khóa biểu đồng bộ lịch trực tuyến và phòng họp trực tuyến, nhắn tin thời gian thực, thông báo đa kênh cùng trợ lý AI bám sát tài liệu học tập.

---

## 2. ĐỐI TƯỢNG SỬ DỤNG & CÁC HỆ THỐNG LIÊN QUAN

### 2.1. Người dùng trực tiếp (3 nhóm vai trò chính)
1. **Sinh viên:**
   - Quản lý khóa học cá nhân, chương, chủ đề; tải lên và đọc tài liệu học tập (PDF, DOCX, TXT) hoặc đồng bộ trực tiếp tài liệu từ các lớp học đang tham gia.
   - Sử dụng trợ lý AI bám sát tài liệu: tóm tắt tài liệu theo nhiều mức độ, giải thích khái niệm, hỏi đáp trực tiếp hiển thị theo luồng (streaming) có trích dẫn nguồn theo trang, tạo câu hỏi trắc nghiệm, tạo thẻ ghi nhớ và gợi ý lộ trình học tập.
   - Luyện tập trắc nghiệm tự chấm điểm, ôn tập thẻ ghi nhớ theo phương pháp lặp lại ngắt quãng (có thể tạo bộ thẻ không gắn khóa học), xem biểu đồ phân tích năng lực và chủ đề còn yếu.
   - Tham gia lớp học bằng mã lớp, theo dõi bảng tin và tài liệu lớp, nộp bài tập (nộp tệp hoặc làm trắc nghiệm), làm bài kiểm tra có tính giờ (trắc nghiệm và tự luận), theo dõi lượt làm còn lại.
   - Quản lý thời khóa biểu cá nhân (nhập lịch từ tệp lịch chuẩn, bảng tính hoặc đồng bộ Google Calendar), quản lý mục tiêu và nhiệm vụ học tập (tích hợp trên lịch học), nhắn tin cá nhân và nhóm lớp, nhận thông báo nhắc hạn.
2. **Giảng viên:**
   - Tạo và quản lý lớp học, duyệt yêu cầu tham gia lớp, phân công đồng giảng dạy, đăng thông báo trên bảng tin và chia sẻ tài liệu học tập cho lớp.
   - Sử dụng AI tạo nhanh ngân hàng câu hỏi trắc nghiệm từ tài liệu của lớp hoặc nhập câu hỏi từ tệp Excel/CSV (có chế độ xem trước đề trước khi phát hành).
   - Tạo và giao bài tập (hỗ trợ soạn thảo văn bản định dạng có mẫu sẵn, hỗ trợ cả bài tập nộp tệp và bài tập trắc nghiệm tự chấm, tùy chọn ẩn/hiện điểm và đáp án), tổ chức bài kiểm tra định thời (trắc nghiệm và tự luận, kiểm soát hiển thị điểm và đáp án), chấm điểm và trả bài cho sinh viên.
   - Tạo lịch học, lịch kiểm tra, lịch họp lớp kèm tính năng tự động tạo liên kết phòng họp Google Meet và đồng bộ lên lịch lớp.
   - Theo dõi tình hình học tập của lớp qua bảng điều khiển giảng viên và báo cáo thống kê lớp học.
3. **Quản trị viên hệ thống:**
   - Quản lý tài khoản người dùng theo mô hình nhà trường (tắt đăng ký tự do công khai, quản lý theo mã sinh viên, mã giảng viên và lớp hành chính).
   - Nhập dữ liệu hàng loạt từ tệp Excel (danh sách sinh viên theo lớp hành chính, danh sách giảng viên, thời khóa biểu) có kiểm tra dữ liệu và cảnh báo trùng giờ.
   - Quản trị danh sách lớp học, cấu hình tham số hệ thống, thiết lập hạn mức sử dụng AI, tiếp nhận và xử lý báo cáo phản hồi của người dùng, tra cứu nhật ký hoạt động hệ thống.

### 2.2. Hệ thống tích hợp bên ngoài
- **Dịch vụ trí tuệ nhân tạo (Google Gemini):** Hỗ trợ tóm tắt, giải thích, hỏi đáp bám sát tài liệu, tạo câu hỏi trắc nghiệm, thẻ ghi nhớ và kế hoạch học tập.
- **Google Calendar và Google Meet:** Đồng bộ lịch học cá nhân chỉ đọc (giữ chỉnh sửa cục bộ của người dùng); hỗ trợ giảng viên/quản trị viên cấp thêm quyền để tự động khởi tạo, cập nhật và hủy phòng họp Google Meet cho sự kiện lớp học.
- **Hệ thống gửi thư điện tử (Email SMTP):** Gửi email thông báo và nhắc hạn tự động.
- **Hệ điều hành máy tính (Windows, Linux, macOS):** Môi trường cài đặt và vận hành ứng dụng Desktop.

---

## 3. PHẠM VI SẢN PHẨM & DANH MỤC CHỨC NĂNG

### 3.1. Các phân hệ trong phạm vi dự án (10 phân hệ nghiệp vụ + nền tảng dùng chung)

| STT | Phân hệ chức năng | Nội dung nghiệp vụ chính |
| :--- | :--- | :--- |
| 1 | **Quản lý tài khoản & Phân quyền (`identity`)** | Đăng nhập bảo mật (tắt tự đăng ký công khai), tự động gia hạn phiên làm việc, khóa tạm tài khoản khi đăng nhập sai 5 lần (15 phút), quản lý hồ sơ cá nhân và ảnh đại diện, đổi mật khẩu, phân quyền chặt chẽ theo 3 vai trò (Sinh viên, Giảng viên, Quản trị viên), lưu tài khoản chuyển đổi nhanh trên máy tính. |
| 2 | **Quản lý học tập cá nhân & Luyện tập (`learning`)** | Quản lý khóa học, chương, chủ đề; tải lên và trích xuất nội dung tài liệu PDF, DOCX, TXT (tối đa 20MB); đồng bộ tài liệu từ lớp học; tạo/nhập câu hỏi trắc nghiệm từ tệp Excel/CSV và làm bài tự chấm điểm, xem lịch sử làm bài và lời giải; ôn tập thẻ ghi nhớ theo phương pháp lặp lại ngắt quãng (gắn khóa học tùy chọn); thống kê tiến độ và phân tích chủ đề cần ôn tập. |
| 3 | **Trợ lý AI bám sát tài liệu (`ai`)** | Xử lý tác vụ AI nền không gây treo giao diện; tìm kiếm ngữ nghĩa kết hợp từ khóa trên tài liệu; hỏi đáp trực tiếp hiển thị phản hồi theo luồng kèm trích dẫn số trang tài liệu; tóm tắt tài liệu dài theo nhiều mức độ; tự động tạo bộ câu hỏi trắc nghiệm, thẻ ghi nhớ (xem trước theo từng mục) và lộ trình học tập; tiếp nhận báo cáo phản hồi khi câu trả lời AI chưa chính xác. |
| 4 | **Quản lý lớp học trực tuyến (`classroom`)** | Tạo lớp học, cấp mã tham gia lớp, gửi và phê duyệt yêu cầu vào lớp, quản lý danh sách thành viên (ưu tiên sắp xếp theo vai trò), hỗ trợ đồng giảng dạy, bảng tin lớp học (đăng/ghim/xóa), kho tài liệu dùng chung của lớp và xem trước đề trắc nghiệm cho giảng viên. |
| 5 | **Quản lý bài tập, kiểm tra & Bảng điều khiển giảng viên (`assignment`)** | Giao bài tập nộp tệp hoặc bài tập trắc nghiệm tự chấm; tùy chọn ẩn/hiện điểm và đáp án (`showScore`/`showAnswers`); tính hạn nộp và trạng thái nộp muộn theo giờ máy chủ, chống nộp trùng lặp; chấm điểm, phản hồi và mở lại quyền nộp; tổ chức bài kiểm tra có tính giờ (trắc nghiệm và tự luận), khóa khi hết lượt làm; bảng điều khiển tổng hợp chỉ số giảng dạy cho giảng viên. |
| 6 | **Quản lý thời khóa biểu & Kế hoạch học tập (`schedule`)** | Quản lý thời khóa biểu cá nhân và lớp học; nhập lịch từ tệp lịch chuẩn `.ics`, tệp CSV có xem trước và phát hiện trùng giờ; đồng bộ lịch Google cá nhân chỉ đọc (cho phép chỉnh sửa/xóa cục bộ hoặc đặt lại về Google); quản lý mục tiêu, danh sách nhiệm vụ (hiển thị trên lịch, tự đánh dấu quá hạn) và kế hoạch học tập AI. |
| 7 | **Quản lý sự kiện & Họp trực tuyến (`meeting`)** | Tạo và quản lý lịch học, lịch kiểm tra, lịch họp lớp; hỗ trợ dán đường dẫn thủ công hoặc tự động tạo/cập nhật/hủy đường dẫn Google Meet (khi giảng viên cấp quyền OAuth tương ứng) và đồng bộ lịch cho thành viên lớp. |
| 8 | **Nhắn tin thời gian thực (`chat`)** | Trao đổi tin nhắn tức thời 1-1, phòng chat lớp học phần và tự động đồng bộ nhóm chat theo lớp hành chính; hỗ trợ xem danh sách thành viên hội thoại, gửi tệp đính kèm, hiển thị trạng thái đã đọc và tải lịch sử tin nhắn mượt mà. |
| 9 | **Trung tâm thông báo & Nhắc hạn (`notification`)** | Gửi thông báo đa kênh (trong ứng dụng và qua email) có cơ chế chống gửi trùng và tự động thử lại khi gặp sự cố; tự động nhắc hạn nộp bài tập (24 giờ), sự kiện sắp diễn ra (30 phút) và nhiệm vụ đến giờ; cho phép người dùng tùy chỉnh nhận thông báo. |
| 10 | **Quản trị hệ thống & Dữ liệu nhà trường (`admin`)** | Bảng điều khiển quản trị tổng thể; quản lý người dùng và lớp học toàn trường (tạo, sửa, đổi chủ nhiệm, thêm đồng giảng dạy, gỡ thành viên, đổi trạng thái); nhập hàng loạt danh sách sinh viên, giảng viên và thời khóa biểu từ tệp Excel; thiết lập hạn mức sử dụng AI; cấu hình hệ thống; quản lý báo cáo phản hồi và nhật ký kiểm toán hoạt động. |
| 11 | **Nền tảng dùng chung & Tích hợp (`common`, `config`)** | Chuẩn hóa phản hồi dữ liệu và xử lý lỗi tập trung, truy vết yêu cầu, chống xử lý lặp, bảo vệ thông tin nhạy cảm, mã hóa dữ liệu kết nối bên thứ ba (AES-256-GCM) và tài liệu hóa giao diện lập trình (OpenAPI/Swagger) phục vụ bảo trì, mở rộng. |

### 3.2. Ngoài phạm vi dự án
- Không phát triển ứng dụng di động riêng cho iOS và Android trong giai đoạn hiện tại.
- Không tự huấn luyện mô hình ngôn ngữ lớn riêng; sử dụng dịch vụ AI nền tảng thông qua giao diện kết nối (API).
- Không nhúng máy chủ ứng dụng hay cơ sở dữ liệu vào bộ cài đặt máy tính (kiến trúc máy khách – máy chủ tách biệt hoàn toàn nhằm tối ưu dung lượng cài đặt và đảm bảo an toàn dữ liệu).
- Không tích hợp cổng thanh toán trực tuyến hoặc đồng bộ hai chiều với các hệ thống quản lý học tập bên thứ ba (Moodle, Canvas, Blackboard) trong giai đoạn hiện tại.
- Không vận hành chế độ ngoại tuyến (offline) toàn phần; ứng dụng cần kết nối mạng tới máy chủ trung tâm.

---

## 4. KIẾN TRÚC, CÔNG NGHỆ & YÊU CẦU PHI CHỨC NĂNG

### 4.1. Kiến trúc tổng thể
- **Mô hình kiến trúc:** Kiến trúc máy khách – máy chủ tách biệt, trong đó máy chủ được tổ chức theo mô hình nguyên khối phân mảnh theo nghiệp vụ (Modular Monolith) gồm 10 phân hệ nghiệp vụ cùng nền tảng dùng chung (`common`, `config`), giao tiếp với ứng dụng Desktop qua REST API, SSE streaming và WebSocket thời gian thực.

### 4.2. Công nghệ và nền tảng sử dụng
- **Ứng dụng Desktop & Giao diện người dùng:** Electron (đóng gói đa nền tảng Windows, Linux, macOS), React, TypeScript, Tailwind CSS, thư viện biểu đồ thống kê và kết nối thời gian thực.
- **Máy chủ ứng dụng (Backend):** Java 17, Spring Boot, Spring Security (xác thực bảo mật JWT), WebSocket (nhắn tin và thông báo thời gian thực), thư viện xử lý tài liệu PDF/Word/Excel và tệp lịch.
- **Cơ sở dữ liệu & Hạ tầng:** MySQL 8.0 (quản lý phiên bản cấu trúc dữ liệu tự động bằng Flyway, chuẩn hóa múi giờ quốc tế UTC), triển khai môi trường bằng Docker và quản lý mã nguồn bằng Git/GitHub.
- **Dịch vụ tích hợp:** Google Gemini API, Google Calendar & Meet OAuth2, Email SMTP.

### 4.3. Yêu cầu phi chức năng
1. **Hiệu năng & Trải nghiệm mượt mà:** Các thao tác quản lý dữ liệu phản hồi nhanh; tác vụ AI nặng xử lý bất đồng bộ hoặc hiển thị kết quả theo luồng để không làm treo ứng dụng; có cơ chế bộ nhớ đệm nhằm rút ngắn thời gian phản hồi cho các truy vấn lặp lại.
2. **Toàn vẹn dữ liệu & Độ tin cậy:** Toàn bộ mốc thời gian lưu theo chuẩn giờ máy chủ để đảm bảo công bằng khi nộp bài và làm bài kiểm tra; chống xung đột khi nhiều người dùng thao tác đồng thời; bảo toàn lịch sử điểm số khi xóa khóa học hoặc tài liệu; đảm bảo thông báo không bị thất lạc hoặc gửi trùng.
3. **Bảo mật thông tin:** Toàn bộ khóa kết nối AI, thông tin xác thực Google và cấu hình email chỉ lưu trữ tập trung tại máy chủ, không lưu trên máy người dùng; mật khẩu được mã hóa an toàn; ứng dụng Desktop tách biệt quyền truy cập hệ thống để phòng chống tấn công; thông báo lỗi thân thiện, không làm lộ thông tin kỹ thuật nội bộ.
4. **Tính dễ sử dụng & Đa nền tảng:** Giao diện tiếng Việt thống nhất, trực quan, thể hiện rõ các trạng thái đang tải, dữ liệu trống, lỗi và thành công; đóng gói thành tệp cài đặt độc lập dễ triển khai trên máy tính người dùng.

---

## 5. QUY MÔ SẢN PHẨM & TÀI LIỆU BÀN GIAO

- **Phạm vi xây dựng hệ thống:** Gồm 10 phân hệ nghiệp vụ phía máy chủ (cùng `common`, `config`), 26 bộ điều khiển (195 endpoint REST — trong đó 1 endpoint đăng ký công khai đã vô hiệu hóa — và 1 kênh STOMP), 31 màn hình giao diện hoạt động trên ứng dụng máy tính (cộng 1 route chuyển hướng `/register`), phục vụ đầy đủ 3 vai trò Sinh viên, Giảng viên và Quản trị viên, cùng 53 bảng dữ liệu được chuẩn hóa qua Flyway.
- **Đảm bảo chất lượng:** Có bộ kiểm thử tự động gồm 50 tệp kiểm thử bao phủ toàn bộ các phân hệ nghiệp vụ (kiểm thử đơn vị, kiểm thử tích hợp và kiểm thử phân quyền bảo mật) cùng danh mục kiểm thử đầu cuối theo luồng người dùng.
- **Sản phẩm đóng gói và bàn giao:**
  - Bộ cài đặt ứng dụng Desktop (hỗ trợ đóng gói cho Windows, Linux và macOS).
  - Mã nguồn máy chủ ứng dụng, mã nguồn ứng dụng Desktop và bộ kịch bản khởi tạo cơ sở dữ liệu.
  - Bộ tài liệu kỹ thuật (đặc tả dự án, phân tích và thiết kế hệ thống, tài liệu giao tiếp hệ thống, hướng dẫn luồng người dùng, danh mục kiểm thử) và các tệp Excel mẫu phục vụ nhập dữ liệu nhà trường.
