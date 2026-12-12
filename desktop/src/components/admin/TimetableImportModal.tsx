import React, { useRef, useState } from "react";
import {
    AlertCircle,
    AlertTriangle,
    CalendarDays,
    CheckCircle2,
    Download,
    FileSpreadsheet,
    Upload
} from "lucide-react";
import { toast } from "sonner";
import adminService from "../../services/adminService";
import { extractFriendlyErrorMessage } from "../../services/apiClient";
import { TimetableImportPreviewResponse } from "../../types";
import { Badge } from "../ui/badge";
import { Button } from "../ui/button";
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogFooter,
    DialogHeader,
    DialogTitle
} from "../ui/dialog";
import { ErrorBanner } from "../common/ErrorBanner";
import { getImportFieldLabel } from "../../utils/displayLabels";

interface TimetableImportModalProps {
    open: boolean;
    onOpenChange: (open: boolean) => void;
    onImported: () => void;
}

function triggerBlobDownload(blob: Blob, filename: string): void {
    const url = window.URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = filename;
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.URL.revokeObjectURL(url);
}

export const TimetableImportModal: React.FC<TimetableImportModalProps> = ({
    open,
    onOpenChange,
    onImported
}) => {
    const fileInputRef = useRef<HTMLInputElement | null>(null);

    const [isDownloading, setIsDownloading] = useState(false);
    const [isPreviewing, setIsPreviewing] = useState(false);
    const [isConfirming, setIsConfirming] = useState(false);
    const [error, setError] = useState<string | null>(null);
    const [preview, setPreview] = useState<TimetableImportPreviewResponse | null>(null);
    const [ignoreConflicts, setIgnoreConflicts] = useState(false);

    const resetState = () => {
        setError(null);
        setPreview(null);
        setIgnoreConflicts(false);
        if (fileInputRef.current) {
            fileInputRef.current.value = "";
        }
    };

    const handleClose = (nextOpen: boolean) => {
        if (!nextOpen && !isPreviewing && !isConfirming) {
            resetState();
            onOpenChange(false);
        }
    };

    const handleDownloadTemplate = async () => {
        try {
            setIsDownloading(true);
            const blob = await adminService.downloadTimetableTemplate();
            triggerBlobDownload(blob, "mau_thoi_khoa_bieu.xlsx");
            toast.success("Đã tải tệp Excel mẫu thời khóa biểu.");
        } catch (err: unknown) {
            toast.error(extractFriendlyErrorMessage(err));
        } finally {
            setIsDownloading(false);
        }
    };

    const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
        const file = e.target.files?.[0];
        if (!file) return;
        setError(null);
        setPreview(null);
        setIgnoreConflicts(false);

        try {
            setIsPreviewing(true);
            const res = await adminService.previewTimetableImport(file);
            setPreview(res);
        } catch (err: unknown) {
            setError(extractFriendlyErrorMessage(err));
        } finally {
            setIsPreviewing(false);
        }
    };

    const handleConfirm = async () => {
        if (!preview || !preview.canConfirm) return;
        if (preview.hasConflict && !ignoreConflicts) return;

        try {
            setIsConfirming(true);
            setError(null);
            const res = await adminService.confirmTimetableImport(
                preview.importId,
                ignoreConflicts
            );
            toast.success(res.message);
            resetState();
            onOpenChange(false);
            onImported();
        } catch (err: unknown) {
            setError(extractFriendlyErrorMessage(err));
        } finally {
            setIsConfirming(false);
        }
    };

    const totalConflicts =
        (preview?.teacherConflicts.length ?? 0) + (preview?.studentConflicts.length ?? 0);
    const confirmDisabled =
        !preview ||
        !preview.canConfirm ||
        (preview.hasConflict && !ignoreConflicts) ||
        isConfirming;

    return (
        <Dialog open={open} onOpenChange={handleClose}>
            <DialogContent className="max-w-5xl max-h-[90vh] flex flex-col">
                <DialogHeader>
                    <DialogTitle className="flex items-center gap-2">
                        <CalendarDays className="h-5 w-5 text-primary shrink-0" />
                        <span className="min-w-0">Nhập thời khóa biểu &amp; Tạo lớp môn học (Excel)</span>
                    </DialogTitle>
                    <DialogDescription>
                        Tự động gộp nhiều ca học/tuần có cùng tên lớp và email giảng viên thành 1
                        lớp học phần, đồng bộ nhóm trò chuyện lớp và kiểm tra trùng giờ Giảng viên /
                        Sinh viên.
                    </DialogDescription>
                </DialogHeader>

                <div className="space-y-4 overflow-y-auto pr-1 flex-1">
                    {/* Actions bar */}
                    <div className="flex flex-wrap items-center gap-3 rounded-lg border border-border bg-slate-50 p-3">
                        <Button
                            type="button"
                            variant="outline"
                            size="sm"
                            onClick={() => void handleDownloadTemplate()}
                            disabled={isDownloading || isPreviewing || isConfirming}
                            className="gap-1.5 text-xs"
                        >
                            <Download className="h-3.5 w-3.5 shrink-0" />
                            <span>{isDownloading ? "Đang tải..." : "Tải tệp Excel mẫu"}</span>
                        </Button>

                        <input
                            ref={fileInputRef}
                            type="file"
                            accept=".xlsx"
                            onChange={(e) => void handleFileChange(e)}
                            className="hidden"
                        />

                        <Button
                            type="button"
                            size="sm"
                            onClick={() => fileInputRef.current?.click()}
                            disabled={isPreviewing || isConfirming}
                            className="gap-1.5 text-xs"
                        >
                            <Upload className="h-3.5 w-3.5 shrink-0" />
                            <span>
                                {isPreviewing
                                    ? "Đang phân tích & kiểm tra trùng lịch..."
                                    : preview
                                    ? "Chọn tệp Excel khác"
                                    : "Chọn tệp Excel để xem trước"}
                            </span>
                        </Button>

                        {preview && (
                            <span className="text-xs text-muted-foreground ml-auto flex items-center gap-1.5 min-w-0 max-w-xs">
                                <FileSpreadsheet className="h-3.5 w-3.5 text-primary shrink-0" />
                                <strong className="truncate">{preview.fileName}</strong>
                            </span>
                        )}
                    </div>

                    {error && <ErrorBanner message={error} />}

                    {preview && (
                        <>
                            {/* Summary stats */}
                            <div className="grid grid-cols-2 sm:grid-cols-5 gap-2.5">
                                <div className="rounded-lg border border-border bg-white p-3 flex flex-col justify-between space-y-1">
                                    <p className="text-[11px] text-muted-foreground">Số lớp sẽ tạo</p>
                                    <p className="text-lg font-bold text-primary">
                                        {preview.classroomCount}
                                    </p>
                                </div>
                                <div className="rounded-lg border border-border bg-white p-3 flex flex-col justify-between space-y-1">
                                    <p className="text-[11px] text-muted-foreground">Ca học / tuần</p>
                                    <p className="text-lg font-bold text-slate-900">
                                        {preview.validRowCount}/{preview.totalRows}
                                    </p>
                                </div>
                                <div className="rounded-lg border border-border bg-white p-3 flex flex-col justify-between space-y-1">
                                    <p className="text-[11px] text-muted-foreground">Tổng buổi học</p>
                                    <p className="text-lg font-bold text-slate-900">
                                        {preview.totalEventsToCreate}
                                    </p>
                                </div>
                                <div
                                    className={`rounded-lg border p-3 flex flex-col justify-between space-y-1 ${
                                        preview.errorCount > 0
                                            ? "border-rose-200 bg-rose-50/70"
                                            : "border-emerald-200 bg-emerald-50/50"
                                    }`}
                                >
                                    <p
                                        className={`text-[11px] ${
                                            preview.errorCount > 0
                                                ? "text-rose-700"
                                                : "text-emerald-700"
                                        }`}
                                    >
                                        Lỗi dữ liệu
                                    </p>
                                    <p
                                        className={`text-lg font-bold ${
                                            preview.errorCount > 0
                                                ? "text-rose-700"
                                                : "text-emerald-700"
                                        }`}
                                    >
                                        {preview.errorCount}
                                    </p>
                                </div>
                                <div
                                    className={`rounded-lg border p-3 flex flex-col justify-between space-y-1 ${
                                        totalConflicts > 0
                                            ? "border-amber-200 bg-amber-50/70"
                                            : "border-border bg-white"
                                    }`}
                                >
                                    <p
                                        className={`text-[11px] ${
                                            totalConflicts > 0
                                                ? "text-amber-800"
                                                : "text-muted-foreground"
                                        }`}
                                    >
                                        Cảnh báo trùng lịch
                                    </p>
                                    <p
                                        className={`text-lg font-bold ${
                                            totalConflicts > 0
                                                ? "text-amber-700"
                                                : "text-slate-900"
                                        }`}
                                    >
                                        {totalConflicts}
                                    </p>
                                </div>
                            </div>

                            {/* Hard Errors */}
                            {preview.errors.length > 0 && (
                                <div className="rounded-lg border border-rose-200 bg-rose-50 p-3.5 space-y-2">
                                    <div className="flex items-start gap-2.5 text-xs font-semibold text-rose-800">
                                        <AlertCircle className="h-4 w-4 text-rose-600 shrink-0 mt-0.5" />
                                        <span className="min-w-0 flex-1">
                                            Lỗi dữ liệu bắt buộc ({preview.errors.length}) — Không
                                            thể xác nhận nhập cho đến khi sửa tệp:
                                        </span>
                                    </div>
                                    <ul className="space-y-1 text-xs text-rose-700 max-h-40 overflow-y-auto pl-6 list-disc">
                                        {preview.errors.map((errItem, idx) => (
                                            <li key={idx}>
                                                <strong>Dòng {errItem.rowNumber}</strong> (
                                                {getImportFieldLabel(errItem.field)}):{" "}
                                                {errItem.message}
                                            </li>
                                        ))}
                                    </ul>
                                </div>
                            )}

                            {/* Schedule Conflicts */}
                            {preview.hasConflict && (
                                <div className="rounded-lg border border-amber-300 bg-amber-50/80 p-3.5 space-y-3">
                                    <div className="flex items-start gap-2.5 text-xs font-semibold text-amber-900">
                                        <AlertTriangle className="h-4 w-4 text-amber-600 shrink-0 mt-0.5" />
                                        <span className="min-w-0 flex-1">
                                            Cảnh báo trùng lịch ({totalConflicts} lượt trùng:
                                            Giảng viên {preview.teacherConflicts.length}, Sinh viên{" "}
                                            {preview.studentConflicts.length})
                                        </span>
                                    </div>

                                    {preview.teacherConflicts.length > 0 && (
                                        <div className="space-y-1">
                                            <p className="text-[11px] font-semibold text-amber-900 uppercase">
                                                Trùng giờ Giảng viên (
                                                {preview.teacherConflicts.length})
                                            </p>
                                            <div className="max-h-36 overflow-y-auto rounded border border-amber-200 bg-white divide-y divide-amber-100 text-xs">
                                                {preview.teacherConflicts.map((c, idx) => (
                                                    <div key={idx} className="px-3 py-1.5">
                                                        <span className="font-semibold text-slate-900">
                                                            {c.personName}
                                                        </span>{" "}
                                                        ({c.personCode ? `${c.personCode} - ` : ""}
                                                        {c.personEmail}) •{" "}
                                                        <span className="font-mono text-amber-800">
                                                            {c.startTime} - {c.endTime}
                                                        </span>
                                                        <p className="text-[11px] text-muted-foreground">
                                                            Lớp mới: <strong>{c.sourceClassName}</strong>{" "}
                                                            (Dòng {c.sourceRowNumber}) trùng lịch với{" "}
                                                            <strong>{c.conflictingTitle}</strong> (
                                                            {c.conflictSource === "EXISTING_DB"
                                                                ? "Lịch đã có trong hệ thống"
                                                                : "Trùng chéo trong tệp Excel"}
                                                            )
                                                        </p>
                                                    </div>
                                                ))}
                                            </div>
                                        </div>
                                    )}

                                    {preview.studentConflicts.length > 0 && (
                                        <div className="space-y-1">
                                            <p className="text-[11px] font-semibold text-amber-900 uppercase">
                                                Trùng giờ Sinh viên (
                                                {preview.studentConflicts.length})
                                            </p>
                                            <div className="max-h-36 overflow-y-auto rounded border border-amber-200 bg-white divide-y divide-amber-100 text-xs">
                                                {preview.studentConflicts.map((c, idx) => (
                                                    <div key={idx} className="px-3 py-1.5">
                                                        <span className="font-semibold text-slate-900">
                                                            {c.personName}
                                                        </span>{" "}
                                                        ({c.personCode ?? c.personEmail}) •{" "}
                                                        <span className="font-mono text-amber-800">
                                                            {c.startTime} - {c.endTime}
                                                        </span>
                                                        <p className="text-[11px] text-muted-foreground">
                                                            Lớp mới: <strong>{c.sourceClassName}</strong>{" "}
                                                            (Dòng {c.sourceRowNumber}) trùng lịch với{" "}
                                                            <strong>{c.conflictingTitle}</strong> (
                                                            {c.conflictSource === "EXISTING_DB"
                                                                ? "Lịch đã có trong hệ thống"
                                                                : "Trùng chéo trong tệp Excel"}
                                                            )
                                                        </p>
                                                    </div>
                                                ))}
                                            </div>
                                        </div>
                                    )}

                                    {preview.canConfirm && (
                                        <label className="flex items-start gap-2 pt-1 text-xs font-medium text-amber-950 cursor-pointer">
                                            <input
                                                type="checkbox"
                                                checked={ignoreConflicts}
                                                onChange={(e) =>
                                                    setIgnoreConflicts(e.target.checked)
                                                }
                                                className="mt-0.5 shrink-0"
                                            />
                                            <span className="min-w-0 flex-1">
                                                Tôi đã kiểm tra và xác nhận bỏ qua các cảnh báo
                                                trùng lịch để tiếp tục tạo lớp &amp; lịch học.
                                            </span>
                                        </label>
                                    )}
                                </div>
                            )}

                            {/* Grouped Classrooms Summary */}
                            {preview.classGroups.length > 0 && (
                                <div className="space-y-1.5">
                                    <h3 className="text-xs font-semibold text-slate-800">
                                        Danh sách Lớp môn học sẽ được tạo ({preview.classGroups.length} lớp)
                                    </h3>
                                    <div className="rounded-lg border border-border overflow-hidden">
                                        <div className="overflow-x-auto max-h-52">
                                            <table className="w-full text-xs text-left">
                                                <thead className="bg-slate-50 text-slate-700 uppercase font-semibold border-b border-border sticky top-0">
                                                    <tr>
                                                        <th className="py-2 px-3">Lớp &amp; Môn học</th>
                                                        <th className="py-2 px-3">Giảng viên</th>
                                                        <th className="py-2 px-3 text-center whitespace-nowrap">Sinh viên</th>
                                                        <th className="py-2 px-3 text-center whitespace-nowrap">Ca/tuần</th>
                                                        <th className="py-2 px-3 text-center whitespace-nowrap">Số buổi</th>
                                                        <th className="py-2 px-3 whitespace-nowrap">Học kỳ</th>
                                                    </tr>
                                                </thead>
                                                <tbody className="divide-y divide-border bg-white">
                                                    {preview.classGroups.map((group, idx) => (
                                                        <tr key={idx}>
                                                            <td className="py-2 px-3 min-w-0">
                                                                <p className="font-semibold text-slate-900">
                                                                    {group.className}
                                                                </p>
                                                                <p className="text-[11px] text-muted-foreground">
                                                                    {group.subjectName}
                                                                </p>
                                                            </td>
                                                            <td className="py-2 px-3 min-w-0">
                                                                <p className="font-medium text-slate-800">
                                                                    {group.teacherName}
                                                                </p>
                                                                <p className="text-[11px] text-muted-foreground">
                                                                    {group.teacherEmail}
                                                                </p>
                                                            </td>
                                                            <td className="py-2 px-3 text-center font-semibold whitespace-nowrap">
                                                                {group.studentCount}
                                                            </td>
                                                            <td className="py-2 px-3 text-center whitespace-nowrap">
                                                                <Badge variant="secondary" className="whitespace-nowrap">
                                                                    {group.weeklySlotCount} ca/tuần
                                                                </Badge>
                                                            </td>
                                                            <td className="py-2 px-3 text-center font-semibold text-primary whitespace-nowrap">
                                                                {group.totalEventCount}
                                                            </td>
                                                            <td className="py-2 px-3 text-muted-foreground whitespace-nowrap">
                                                                {group.startDate} → {group.endDate}
                                                            </td>
                                                        </tr>
                                                    ))}
                                                </tbody>
                                            </table>
                                        </div>
                                    </div>
                                </div>
                            )}

                            {/* Slot-level details */}
                            <div className="space-y-1.5">
                                <h3 className="text-xs font-semibold text-slate-800">
                                    Chi tiết từng dòng ca học ({preview.slots.length} dòng)
                                </h3>
                                <div className="rounded-lg border border-border overflow-hidden">
                                    <div className="overflow-x-auto max-h-56">
                                        <table className="w-full text-xs text-left">
                                            <thead className="bg-slate-50 text-slate-700 uppercase font-semibold border-b border-border sticky top-0">
                                                <tr>
                                                    <th className="py-2 px-2.5 whitespace-nowrap">Dòng</th>
                                                    <th className="py-2 px-2.5">Lớp môn học</th>
                                                    <th className="py-2 px-2.5 whitespace-nowrap">Thứ &amp; Giờ</th>
                                                    <th className="py-2 px-2.5 whitespace-nowrap">Phòng</th>
                                                    <th className="py-2 px-2.5 whitespace-nowrap">Khoảng ngày</th>
                                                    <th className="py-2 px-2.5 whitespace-nowrap">Trạng thái</th>
                                                </tr>
                                            </thead>
                                            <tbody className="divide-y divide-border bg-white">
                                                {preview.slots.map((slot) => (
                                                    <tr
                                                        key={slot.rowNumber}
                                                        className={
                                                            slot.valid ? "" : "bg-rose-50/60"
                                                        }
                                                    >
                                                        <td className="py-2 px-2.5 font-mono text-muted-foreground whitespace-nowrap">
                                                            {slot.rowNumber}
                                                        </td>
                                                        <td className="py-2 px-2.5 min-w-0">
                                                            <p className="font-medium text-slate-900">
                                                                {slot.className || "—"}
                                                            </p>
                                                            <p className="text-[11px] text-muted-foreground">
                                                                {slot.teacherEmail || "—"}
                                                            </p>
                                                        </td>
                                                        <td className="py-2 px-2.5 whitespace-nowrap">
                                                            {slot.dayOfWeekLabel ||
                                                            slot.startTime ||
                                                            slot.endTime
                                                                ? `${slot.dayOfWeekLabel || "Chưa cập nhật"} • ${
                                                                      slot.startTime && slot.endTime
                                                                          ? `${slot.startTime}-${slot.endTime}`
                                                                          : slot.startTime ||
                                                                            slot.endTime ||
                                                                            "Chưa cập nhật"
                                                                  }`
                                                                : "Chưa cập nhật"}
                                                        </td>
                                                        <td className="py-2 px-2.5 whitespace-nowrap">
                                                            {slot.room || "—"}
                                                        </td>
                                                        <td className="py-2 px-2.5 whitespace-nowrap text-muted-foreground">
                                                            {slot.startDate || slot.endDate
                                                                ? `${slot.startDate || "Chưa cập nhật"} → ${slot.endDate || "Chưa cập nhật"}`
                                                                : "Chưa cập nhật"}
                                                        </td>
                                                        <td className="py-2 px-2.5">
                                                            {slot.valid ? (
                                                                <Badge
                                                                    variant="success"
                                                                    icon={
                                                                        <CheckCircle2 className="h-3 w-3" />
                                                                    }
                                                                    className="whitespace-nowrap"
                                                                >
                                                                    {slot.generatedEventCount} buổi
                                                                </Badge>
                                                            ) : (
                                                                <div className="space-y-0.5 text-rose-700">
                                                                    {slot.errors.map((e, i) => (
                                                                        <p key={i}>• {e}</p>
                                                                    ))}
                                                                </div>
                                                            )}
                                                        </td>
                                                    </tr>
                                                ))}
                                            </tbody>
                                        </table>
                                    </div>
                                </div>
                            </div>
                        </>
                    )}
                </div>

                <DialogFooter className="pt-3 border-t border-border">
                    <Button
                        type="button"
                        variant="outline"
                        onClick={() => handleClose(false)}
                        disabled={isPreviewing || isConfirming}
                    >
                        Đóng
                    </Button>
                    <Button
                        type="button"
                        onClick={() => void handleConfirm()}
                        disabled={confirmDisabled}
                    >
                        {isConfirming
                            ? "Đang tạo lớp & lịch học..."
                            : `Xác nhận tạo ${preview?.classroomCount ?? 0} lớp & ${
                                  preview?.totalEventsToCreate ?? 0
                              } buổi học`}
                    </Button>
                </DialogFooter>
            </DialogContent>
        </Dialog>
    );
};
