import React, { useRef, useState } from "react";
import {
    AlertCircle,
    CheckCircle2,
    Download,
    FileSpreadsheet,
    Upload
} from "lucide-react";
import { toast } from "sonner";
import adminService from "../../services/adminService";
import { extractFriendlyErrorMessage } from "../../services/apiClient";
import {
    StudentImportPreviewResponse,
    TeacherImportPreviewResponse
} from "../../types";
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

interface UserExcelImportModalProps {
    mode: "STUDENTS" | "TEACHERS";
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

export const UserExcelImportModal: React.FC<UserExcelImportModalProps> = ({
    mode,
    open,
    onOpenChange,
    onImported
}) => {
    const isStudents = mode === "STUDENTS";
    const fileInputRef = useRef<HTMLInputElement | null>(null);

    const [isDownloading, setIsDownloading] = useState(false);
    const [isPreviewing, setIsPreviewing] = useState(false);
    const [isConfirming, setIsConfirming] = useState(false);
    const [error, setError] = useState<string | null>(null);

    const [studentPreview, setStudentPreview] = useState<StudentImportPreviewResponse | null>(null);
    const [teacherPreview, setTeacherPreview] = useState<TeacherImportPreviewResponse | null>(null);

    const activePreview = isStudents ? studentPreview : teacherPreview;

    const resetState = () => {
        setError(null);
        setStudentPreview(null);
        setTeacherPreview(null);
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
            const blob = isStudents
                ? await adminService.downloadStudentsTemplate()
                : await adminService.downloadTeachersTemplate();
            triggerBlobDownload(
                blob,
                isStudents ? "mau_sinh_vien_CT8A_CT8B.xlsx" : "mau_giang_vien.xlsx"
            );
            toast.success("Đã tải tệp Excel mẫu.");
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
        setStudentPreview(null);
        setTeacherPreview(null);

        try {
            setIsPreviewing(true);
            if (isStudents) {
                const res = await adminService.previewStudentsImport(file);
                setStudentPreview(res);
            } else {
                const res = await adminService.previewTeachersImport(file);
                setTeacherPreview(res);
            }
        } catch (err: unknown) {
            setError(extractFriendlyErrorMessage(err));
        } finally {
            setIsPreviewing(false);
        }
    };

    const handleConfirm = async () => {
        if (!activePreview || !activePreview.canConfirm) return;
        try {
            setIsConfirming(true);
            setError(null);
            const res = isStudents
                ? await adminService.confirmStudentsImport(activePreview.importId)
                : await adminService.confirmTeachersImport(activePreview.importId);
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

    return (
        <Dialog open={open} onOpenChange={handleClose}>
            <DialogContent className="max-w-4xl max-h-[88vh] flex flex-col">
                <DialogHeader>
                    <DialogTitle className="flex items-center gap-2">
                        <FileSpreadsheet className="h-5 w-5 text-primary shrink-0" />
                        <span className="min-w-0">
                            {isStudents
                                ? "Nhập Excel tài khoản Sinh viên"
                                : "Nhập Excel tài khoản Giảng viên"}
                        </span>
                    </DialogTitle>
                    <DialogDescription>
                        {isStudents
                            ? 'Tải tệp mẫu (cột: Mã sinh viên, Họ và tên, Email, Lớp hành chính). Mật khẩu mặc định: "Test@12345".'
                            : 'Tải tệp mẫu (cột: Mã giảng viên, Họ và tên, Email). Mật khẩu mặc định: "Test@12345".'}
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
                                    ? "Đang kiểm tra tệp..."
                                    : activePreview
                                    ? "Chọn tệp Excel khác"
                                    : "Chọn tệp Excel để xem trước"}
                            </span>
                        </Button>

                        {activePreview && (
                            <span className="text-xs text-muted-foreground ml-auto truncate max-w-xs min-w-0">
                                Tệp: <strong>{activePreview.fileName}</strong>
                            </span>
                        )}
                    </div>

                    {error && <ErrorBanner message={error} />}

                    {activePreview && (
                        <>
                            {/* Summary Stats */}
                            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                                <div className="rounded-lg border border-border bg-white p-3 flex flex-col justify-between space-y-1">
                                    <p className="text-[11px] text-muted-foreground">Tổng số dòng</p>
                                    <p className="text-lg font-bold text-slate-900">
                                        {activePreview.totalRows}
                                    </p>
                                </div>
                                <div className="rounded-lg border border-emerald-200 bg-emerald-50/60 p-3 flex flex-col justify-between space-y-1">
                                    <p className="text-[11px] text-emerald-700">Dòng hợp lệ</p>
                                    <p className="text-lg font-bold text-emerald-700">
                                        {activePreview.validCount}
                                    </p>
                                </div>
                                <div
                                    className={`rounded-lg border p-3 flex flex-col justify-between space-y-1 ${
                                        activePreview.errorCount > 0
                                            ? "border-rose-200 bg-rose-50/70"
                                            : "border-border bg-white"
                                    }`}
                                >
                                    <p
                                        className={`text-[11px] ${
                                            activePreview.errorCount > 0
                                                ? "text-rose-700"
                                                : "text-muted-foreground"
                                        }`}
                                    >
                                        Dòng lỗi
                                    </p>
                                    <p
                                        className={`text-lg font-bold ${
                                            activePreview.errorCount > 0
                                                ? "text-rose-700"
                                                : "text-slate-900"
                                        }`}
                                    >
                                        {activePreview.errorCount}
                                    </p>
                                </div>
                            </div>

                            {activePreview.errorCount > 0 && (
                                <div className="rounded-lg border border-rose-200 bg-rose-50 px-3.5 py-2.5 text-xs text-rose-800 flex items-start gap-2.5">
                                    <AlertCircle className="h-4 w-4 shrink-0 mt-0.5 text-rose-600" />
                                    <span className="min-w-0 flex-1">
                                        Phát hiện <strong>{activePreview.errorCount}</strong> dòng bị
                                        lỗi. Vui lòng chỉnh sửa tệp Excel và tải lên lại trước khi
                                        xác nhận nhập.
                                    </span>
                                </div>
                            )}

                            {/* Preview Table */}
                            <div className="rounded-lg border border-border overflow-hidden">
                                <div className="overflow-x-auto max-h-72">
                                    <table className="w-full text-xs text-left">
                                        <thead className="bg-slate-50 text-slate-700 uppercase font-semibold border-b border-border sticky top-0">
                                            <tr>
                                                <th className="py-2.5 px-3 w-16 whitespace-nowrap">Dòng</th>
                                                <th className="py-2.5 px-3 whitespace-nowrap">
                                                    {isStudents ? "Mã SV" : "Mã GV"}
                                                </th>
                                                <th className="py-2.5 px-3">Họ và tên</th>
                                                <th className="py-2.5 px-3">Email</th>
                                                {isStudents && (
                                                    <th className="py-2.5 px-3 whitespace-nowrap">Lớp hành chính</th>
                                                )}
                                                <th className="py-2.5 px-3 whitespace-nowrap">Trạng thái</th>
                                            </tr>
                                        </thead>
                                        <tbody className="divide-y divide-border bg-white">
                                            {isStudents &&
                                                studentPreview?.rows.map((row) => (
                                                    <tr
                                                        key={row.rowNumber}
                                                        className={
                                                            row.valid ? "" : "bg-rose-50/50"
                                                        }
                                                    >
                                                        <td className="py-2 px-3 font-mono text-muted-foreground whitespace-nowrap">
                                                            {row.rowNumber}
                                                        </td>
                                                        <td className="py-2 px-3 font-mono font-semibold whitespace-nowrap">
                                                            {row.studentCode || "—"}
                                                        </td>
                                                        <td className="py-2 px-3 font-medium">
                                                            {row.fullName || "—"}
                                                        </td>
                                                        <td className="py-2 px-3">
                                                            {row.email || "—"}
                                                        </td>
                                                        <td className="py-2 px-3 whitespace-nowrap">
                                                            {row.administrativeClass || "—"}
                                                        </td>
                                                        <td className="py-2 px-3">
                                                            {row.valid ? (
                                                                <Badge
                                                                    variant="success"
                                                                    icon={
                                                                        <CheckCircle2 className="h-3 w-3" />
                                                                    }
                                                                    className="whitespace-nowrap"
                                                                >
                                                                    Hợp lệ
                                                                </Badge>
                                                            ) : (
                                                                <div className="space-y-0.5 text-rose-700">
                                                                    {row.errors.map((errMsg, i) => (
                                                                        <p key={i}>• {errMsg}</p>
                                                                    ))}
                                                                </div>
                                                            )}
                                                        </td>
                                                    </tr>
                                                ))}

                                            {!isStudents &&
                                                teacherPreview?.rows.map((row) => (
                                                    <tr
                                                        key={row.rowNumber}
                                                        className={
                                                            row.valid ? "" : "bg-rose-50/50"
                                                        }
                                                    >
                                                        <td className="py-2 px-3 font-mono text-muted-foreground whitespace-nowrap">
                                                            {row.rowNumber}
                                                        </td>
                                                        <td className="py-2 px-3 font-mono font-semibold whitespace-nowrap">
                                                            {row.teacherCode || "—"}
                                                        </td>
                                                        <td className="py-2 px-3 font-medium">
                                                            {row.fullName || "—"}
                                                        </td>
                                                        <td className="py-2 px-3">
                                                            {row.email || "—"}
                                                        </td>
                                                        <td className="py-2 px-3">
                                                            {row.valid ? (
                                                                <Badge
                                                                    variant="success"
                                                                    icon={
                                                                        <CheckCircle2 className="h-3 w-3" />
                                                                    }
                                                                    className="whitespace-nowrap"
                                                                >
                                                                    Hợp lệ
                                                                </Badge>
                                                            ) : (
                                                                <div className="space-y-0.5 text-rose-700">
                                                                    {row.errors.map((errMsg, i) => (
                                                                        <p key={i}>• {errMsg}</p>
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
                        disabled={!activePreview || !activePreview.canConfirm || isConfirming}
                    >
                        {isConfirming
                            ? "Đang nhập..."
                            : `Xác nhận nhập (${activePreview?.validCount ?? 0} tài khoản)`}
                    </Button>
                </DialogFooter>
            </DialogContent>
        </Dialog>
    );
};
