package com.aistudy.assistant.admin.service;

import com.aistudy.assistant.common.exception.AppException;
import com.aistudy.assistant.common.exception.ErrorCode;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Generates standardized {@code .xlsx} template files for Admin student, teacher, and timetable imports.
 */
@Component
public class AdminExcelTemplateGenerator {

    public byte[] generateStudentsTemplate() {
        List<String> headers = List.of("student_code", "full_name", "email", "administrative_class");
        List<List<String>> rows = List.of(
                List.of("CT080201", "Nguyễn Văn An", "ct080201@actvn.edu.vn", "CT8A"),
                List.of("CT080202", "Trần Thị Bình", "ct080202@actvn.edu.vn", "CT8A"),
                List.of("CT080203", "Lê Hoàng Cường", "ct080203@actvn.edu.vn", "CT8A"),
                List.of("CT080204", "Phạm Minh Dung", "ct080204@actvn.edu.vn", "CT8B"),
                List.of("CT080205", "Hoàng Quốc Em", "ct080205@actvn.edu.vn", "CT8B"),
                List.of("CT080206", "Vũ Thị Phương", "ct080206@actvn.edu.vn", "CT8B")
        );
        return buildWorkbook("SinhVien", headers, rows);
    }

    public byte[] generateTeachersTemplate() {
        List<String> headers = List.of("teacher_code", "full_name", "email");
        List<List<String>> rows = List.of(
                List.of("GV001", "TS. Nguyễn Đức Minh", "minh.nd@actvn.edu.vn"),
                List.of("GV002", "ThS. Trần Thu Hà", "ha.tt@actvn.edu.vn"),
                List.of("GV003", "ThS. Lê Quang Vinh", "vinh.lq@actvn.edu.vn")
        );
        return buildWorkbook("GiangVien", headers, rows);
    }

    public byte[] generateTimetableTemplate() {
        List<String> headers = List.of(
                "subject_name",
                "class_name",
                "teacher_email",
                "student_codes",
                "day_of_week",
                "start_time",
                "end_time",
                "start_date",
                "end_date",
                "room"
        );
        List<List<String>> rows = List.of(
                List.of(
                        "Lập trình Mạng",
                        "Lập trình Mạng - N01",
                        "minh.nd@actvn.edu.vn",
                        "CT080201, CT080202, CT080203",
                        "2",
                        "07:00",
                        "09:30",
                        "04/01/2027",
                        "28/02/2027",
                        "TA2-301"
                ),
                List.of(
                        "Lập trình Mạng",
                        "Lập trình Mạng - N01",
                        "minh.nd@actvn.edu.vn",
                        "CT080201, CT080202, CT080203",
                        "5",
                        "13:30",
                        "16:00",
                        "04/01/2027",
                        "28/02/2027",
                        "TA2-302"
                ),
                List.of(
                        "An toàn Cơ sở dữ liệu",
                        "An toàn Cơ sở dữ liệu - N02",
                        "ha.tt@actvn.edu.vn",
                        "",
                        "3",
                        "09:40",
                        "12:10",
                        "04/01/2027",
                        "28/02/2027",
                        "TA1-204"
                ),
                List.of(
                        "Trí tuệ Nhân tạo",
                        "Trí tuệ Nhân tạo - N01",
                        "vinh.lq@actvn.edu.vn",
                        "CT080204, CT080205, CT080206",
                        "4",
                        "13:30",
                        "16:00",
                        "04/01/2027",
                        "28/02/2027",
                        "TA2-405"
                )
        );
        return buildWorkbook("ThoiKhoaBieu", headers, rows);
    }

    public byte[] generateTimetableConflictSample() {
        List<String> headers = List.of(
                "subject_name",
                "class_name",
                "teacher_email",
                "student_codes",
                "day_of_week",
                "start_time",
                "end_time",
                "start_date",
                "end_date",
                "room"
        );
        List<List<String>> rows = List.of(
                List.of(
                        "Lập trình Mạng",
                        "Lập trình Mạng - N01",
                        "minh.nd@actvn.edu.vn",
                        "CT080201, CT080202",
                        "2",
                        "07:00",
                        "09:30",
                        "04/01/2027",
                        "25/01/2027",
                        "TA2-301"
                ),
                // Trùng giờ giảng viên minh.nd@actvn.edu.vn (Thứ 2 08:30-10:30 giao với 07:00-09:30)
                List.of(
                        "Hệ điều hành",
                        "Hệ điều hành - N03",
                        "minh.nd@actvn.edu.vn",
                        "CT080204, CT080205",
                        "2",
                        "08:30",
                        "10:30",
                        "04/01/2027",
                        "25/01/2027",
                        "TA2-305"
                ),
                // Trùng giờ sinh viên CT080201 (Thứ 2 07:30-09:00 giao với lớp Lập trình Mạng - N01)
                List.of(
                        "Cấu trúc dữ liệu",
                        "Cấu trúc dữ liệu - N02",
                        "ha.tt@actvn.edu.vn",
                        "CT080201, CT080203",
                        "2",
                        "07:30",
                        "09:00",
                        "04/01/2027",
                        "25/01/2027",
                        "TA1-102"
                )
        );
        return buildWorkbook("ThoiKhoaBieuTrungGio", headers, rows);
    }

    private byte[] buildWorkbook(String sheetName, List<String> headers, List<List<String>> rows) {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet(sheetName);

            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setBorderBottom(BorderStyle.THIN);
            headerStyle.setBorderTop(BorderStyle.THIN);
            headerStyle.setBorderLeft(BorderStyle.THIN);
            headerStyle.setBorderRight(BorderStyle.THIN);

            CellStyle dataStyle = workbook.createCellStyle();
            dataStyle.setBorderBottom(BorderStyle.THIN);
            dataStyle.setBorderTop(BorderStyle.THIN);
            dataStyle.setBorderLeft(BorderStyle.THIN);
            dataStyle.setBorderRight(BorderStyle.THIN);

            Row headerRow = sheet.createRow(0);
            for (int col = 0; col < headers.size(); col++) {
                Cell cell = headerRow.createCell(col);
                cell.setCellValue(headers.get(col));
                cell.setCellStyle(headerStyle);
            }

            for (int r = 0; r < rows.size(); r++) {
                Row row = sheet.createRow(r + 1);
                List<String> values = rows.get(r);
                for (int col = 0; col < headers.size(); col++) {
                    Cell cell = row.createCell(col);
                    cell.setCellValue(col < values.size() ? values.get(col) : "");
                    cell.setCellStyle(dataStyle);
                }
            }

            for (int col = 0; col < headers.size(); col++) {
                sheet.autoSizeColumn(col);
                int currentWidth = sheet.getColumnWidth(col);
                sheet.setColumnWidth(col, Math.min(currentWidth + 1024, 15000));
            }

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Không thể tạo tệp mẫu Excel.");
        }
    }

    public static void main(String[] args) throws IOException {
        Path outputDir = args.length > 0 ? Path.of(args[0]) : Path.of("docs/sample-imports");
        Files.createDirectories(outputDir);
        AdminExcelTemplateGenerator generator = new AdminExcelTemplateGenerator();
        Files.write(outputDir.resolve("mau_sinh_vien_CT8A_CT8B.xlsx"), generator.generateStudentsTemplate());
        Files.write(outputDir.resolve("mau_giang_vien.xlsx"), generator.generateTeachersTemplate());
        Files.write(outputDir.resolve("mau_thoi_khoa_bieu.xlsx"), generator.generateTimetableTemplate());
        Files.write(outputDir.resolve("mau_thoi_khoa_bieu_trung_gio.xlsx"), generator.generateTimetableConflictSample());
        System.out.println("Generated sample Excel files in: " + outputDir.toAbsolutePath());
    }
}
