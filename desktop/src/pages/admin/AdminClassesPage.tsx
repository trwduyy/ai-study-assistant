import React, { useCallback, useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import {
    Archive,
    BookOpen,
    Check,
    Copy,
    DoorOpen,
    Eye,
    FileSpreadsheet,
    Lock,
    Plus,
    RotateCcw,
    Search,
    Settings2,
    Users
} from "lucide-react";
import { toast } from "sonner";
import adminService from "../../services/adminService";
import uploadService from "../../services/uploadService";
import { AdminClassItem, AdminUserItem, ClassroomStatus } from "../../types";
import { Badge } from "../../components/ui/badge";
import { Button } from "../../components/ui/button";
import { Card } from "../../components/ui/card";
import { DateInput } from "../../components/ui/date-input";
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogFooter,
    DialogHeader,
    DialogTitle
} from "../../components/ui/dialog";
import { Input } from "../../components/ui/input";
import { Pagination } from "../../components/ui/pagination";
import { EmptyState } from "../../components/common/EmptyState";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { ImagePickerField } from "../../components/common/ImagePickerField";
import { LoadingState } from "../../components/common/LoadingState";
import { AdminClassDetailModal } from "../../components/admin/AdminClassDetailModal";
import { TimetableImportModal } from "../../components/admin/TimetableImportModal";
import { getFriendlyErrorMessage } from "../../utils/errorMessages";

interface StatusTargetClass {
    id: number;
    name: string;
    code: string;
    status: ClassroomStatus;
    version: number;
}

function getClassStatusBadge(status: ClassroomStatus): React.ReactNode {
    switch (status) {
        case "OPEN":
            return (
                <Badge variant="success" icon={<DoorOpen className="h-3 w-3" />} className="whitespace-nowrap">
                    Đang mở
                </Badge>
            );
        case "CLOSED":
            return (
                <Badge variant="warning" icon={<Lock className="h-3 w-3" />} className="whitespace-nowrap">
                    Đã đóng
                </Badge>
            );
        case "ARCHIVED":
        default:
            return (
                <Badge variant="outline" icon={<Archive className="h-3 w-3" />} className="whitespace-nowrap">
                    Lưu trữ
                </Badge>
            );
    }
}

export const AdminClassesPage: React.FC = () => {
    const [searchParams, setSearchParams] = useSearchParams();

    const [classes, setClasses] = useState<AdminClassItem[]>([]);
    const [isLoading, setIsLoading] = useState<boolean>(true);
    const [error, setError] = useState<string | null>(null);

    // Filters
    const [keyword, setKeyword] = useState<string>("");
    const [appliedKeyword, setAppliedKeyword] = useState<string>("");
    const [subjectFilter, setSubjectFilter] = useState<string>("");
    const [appliedSubject, setAppliedSubject] = useState<string>("");
    const [ownerFilter, setOwnerFilter] = useState<string>("");
    const [statusFilter, setStatusFilter] = useState<"ALL" | ClassroomStatus>("ALL");
    const [page, setPage] = useState<number>(0);
    const [totalPages, setTotalPages] = useState<number>(1);
    const [totalElements, setTotalElements] = useState<number>(0);

    // Copy code helper
    const [copiedClassId, setCopiedClassId] = useState<number | null>(null);

    // Active teachers list (shared across filter, create modal & detail modal)
    const [teachers, setTeachers] = useState<AdminUserItem[]>([]);
    const [isLoadingTeachers, setIsLoadingTeachers] = useState<boolean>(false);

    // Detail Modal
    const [detailClassId, setDetailClassId] = useState<number | null>(() => {
        const param = searchParams.get("classId");
        const parsed = param ? Number(param) : NaN;
        return Number.isInteger(parsed) && parsed > 0 ? parsed : null;
    });
    const [detailRefreshSignal, setDetailRefreshSignal] = useState<number>(0);

    // Status Confirmation Modal
    const [selectedClass, setSelectedClass] = useState<StatusTargetClass | null>(null);
    const [targetStatus, setTargetStatus] = useState<ClassroomStatus>("CLOSED");
    const [isUpdating, setIsUpdating] = useState<boolean>(false);

    // Timetable Excel Import Modal
    const [timetableModalOpen, setTimetableModalOpen] = useState<boolean>(false);

    // Create Classroom Modal (Admin)
    const [createModalOpen, setCreateModalOpen] = useState<boolean>(false);
    const [className, setClassName] = useState<string>("");
    const [subject, setSubject] = useState<string>("");
    const [description, setDescription] = useState<string>("");
    const [selectedOwnerId, setSelectedOwnerId] = useState<string>("");
    const [startDate, setStartDate] = useState<string>("");
    const [endDate, setEndDate] = useState<string>("");
    const [pendingAvatarFile, setPendingAvatarFile] = useState<File | null>(null);
    const [isCreating, setIsCreating] = useState<boolean>(false);
    const [createdClass, setCreatedClass] = useState<AdminClassItem | null>(null);
    const [hasCopiedCode, setHasCopiedCode] = useState<boolean>(false);

    const loadActiveTeachers = useCallback(async () => {
        try {
            setIsLoadingTeachers(true);
            const res = await adminService.listUsers({
                role: "TEACHER",
                status: "ACTIVE",
                page: 0,
                size: 100
            });
            setTeachers(res.items);
        } catch {
            // Non-blocking for main table; create modal warns if empty
        } finally {
            setIsLoadingTeachers(false);
        }
    }, []);

    useEffect(() => {
        void loadActiveTeachers();
    }, [loadActiveTeachers]);

    useEffect(() => {
        const param = searchParams.get("classId");
        const parsed = param ? Number(param) : NaN;
        if (Number.isInteger(parsed) && parsed > 0) {
            setDetailClassId(parsed);
        }
    }, [searchParams]);

    const fetchClasses = useCallback(async (): Promise<void> => {
        try {
            setIsLoading(true);
            const res = await adminService.listClasses({
                keyword: appliedKeyword || undefined,
                subject: appliedSubject || undefined,
                ownerId: ownerFilter ? Number(ownerFilter) : undefined,
                status: statusFilter === "ALL" ? undefined : statusFilter,
                page,
                size: 15
            });
            setClasses(res.items);
            setTotalPages(res.meta?.totalPages ?? 1);
            setTotalElements(res.meta?.totalElements ?? res.items.length);
            setError(null);
        } catch (err: unknown) {
            setError(getFriendlyErrorMessage(err, "Không thể tải danh sách lớp học."));
        } finally {
            setIsLoading(false);
        }
    }, [appliedKeyword, appliedSubject, ownerFilter, page, statusFilter]);

    useEffect(() => {
        void fetchClasses();
    }, [fetchClasses]);

    const handleSearchSubmit = (e: React.FormEvent) => {
        e.preventDefault();
        const nextKeyword = keyword.trim();
        const nextSubject = subjectFilter.trim();
        const unchanged = nextKeyword === appliedKeyword && nextSubject === appliedSubject && page === 0;
        setAppliedKeyword(nextKeyword);
        setAppliedSubject(nextSubject);
        setPage(0);
        if (unchanged) {
            void fetchClasses();
        }
    };

    const hasActiveFilters =
        Boolean(appliedKeyword) ||
        Boolean(appliedSubject) ||
        Boolean(ownerFilter) ||
        statusFilter !== "ALL";

    const resetAllFilters = () => {
        setKeyword("");
        setAppliedKeyword("");
        setSubjectFilter("");
        setAppliedSubject("");
        setOwnerFilter("");
        setStatusFilter("ALL");
        setPage(0);
    };

    const openDetailModal = (classId: number) => {
        setDetailClassId(classId);
    };

    const closeDetailModal = () => {
        setDetailClassId(null);
        if (searchParams.has("classId")) {
            const next = new URLSearchParams(searchParams);
            next.delete("classId");
            setSearchParams(next, { replace: true });
        }
    };

    const openStatusModal = (cls: StatusTargetClass) => {
        setSelectedClass(cls);
        setTargetStatus(cls.status === "OPEN" ? "CLOSED" : "OPEN");
    };

    const handleConfirmStatus = async () => {
        if (!selectedClass) return;
        try {
            setIsUpdating(true);
            const updated = await adminService.updateClassroomStatus(
                selectedClass.id,
                targetStatus,
                selectedClass.version
            );
            setClasses((prev) => prev.map((c) => (c.id === updated.id ? updated : c)));
            toast.success(`Đã cập nhật trạng thái lớp "${selectedClass.name}".`);
            setSelectedClass(null);
            if (detailClassId === updated.id) {
                setDetailRefreshSignal((n) => n + 1);
            }
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể đổi trạng thái lớp học."));
            void fetchClasses();
            if (detailClassId === selectedClass.id) {
                setDetailRefreshSignal((n) => n + 1);
            }
        } finally {
            setIsUpdating(false);
        }
    };

    const openCreateModal = () => {
        setCreatedClass(null);
        setClassName("");
        setSubject("");
        setDescription("");
        setSelectedOwnerId("");
        setStartDate("");
        setEndDate("");
        setPendingAvatarFile(null);
        setHasCopiedCode(false);
        setCreateModalOpen(true);
        if (teachers.length === 0) {
            void loadActiveTeachers();
        }
    };

    const closeCreateModal = () => {
        setCreateModalOpen(false);
        setCreatedClass(null);
        setPendingAvatarFile(null);
        setHasCopiedCode(false);
    };

    const handleCopyCode = async (code: string, classId?: number) => {
        try {
            await navigator.clipboard.writeText(code);
            if (classId) {
                setCopiedClassId(classId);
                setTimeout(() => setCopiedClassId(null), 2000);
            } else {
                setHasCopiedCode(true);
                setTimeout(() => setHasCopiedCode(false), 2000);
            }
            toast.success("Đã sao chép mã lớp vào bộ nhớ tạm!");
        } catch {
            toast.error("Không thể sao chép mã lớp.");
        }
    };

    const handleCreateClass = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!className.trim()) {
            toast.error("Vui lòng nhập tên lớp học.");
            return;
        }
        if (!selectedOwnerId) {
            toast.error("Vui lòng chọn giảng viên phụ trách.");
            return;
        }
        if (startDate && endDate && endDate < startDate) {
            toast.error("Ngày kết thúc không được trước ngày bắt đầu.");
            return;
        }

        try {
            setIsCreating(true);
            let uploadedAvatarUrl: string | undefined;
            if (pendingAvatarFile) {
                const uploaded = await uploadService.uploadImage(pendingAvatarFile);
                uploadedAvatarUrl = uploaded.url;
            }
            const created = await adminService.createClassroom({
                name: className.trim(),
                subject: subject.trim() || undefined,
                description: description.trim() || undefined,
                avatarUrl: uploadedAvatarUrl,
                ownerId: Number(selectedOwnerId),
                startAt: startDate ? new Date(`${startDate}T00:00:00`).toISOString() : undefined,
                endAt: endDate ? new Date(`${endDate}T23:59:59`).toISOString() : undefined
            });

            setCreatedClass(created);
            toast.success(`Đã tạo lớp "${created.name}" thành công!`);

            const needsStatusReset = statusFilter === "CLOSED" || statusFilter === "ARCHIVED";
            if (needsStatusReset) {
                setStatusFilter("ALL");
            }
            if (page !== 0) {
                setPage(0);
            }
            if (!needsStatusReset && page === 0) {
                void fetchClasses();
            }
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể tạo lớp học mới."));
        } finally {
            setIsCreating(false);
        }
    };

    return (
        <div className="space-y-6">
            {/* Header */}
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-border">
                <div className="min-w-0">
                    <h1 className="text-2xl font-bold text-slate-900 tracking-tight flex items-center gap-2.5">
                        <BookOpen className="h-6 w-6 text-primary shrink-0" />
                        <span className="min-w-0">Quản lý Lớp học toàn hệ thống</span>
                    </h1>
                    <p className="text-sm text-muted-foreground mt-1">
                        Tạo lớp, gán giảng viên phụ trách hoặc hỗ trợ, quản lý thành viên và trạng thái lớp ({totalElements} lớp).
                    </p>
                </div>

                <div className="flex flex-wrap items-center gap-2 shrink-0">
                    <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        onClick={() => setTimetableModalOpen(true)}
                        className="h-9 text-xs gap-1.5"
                    >
                        <FileSpreadsheet className="h-3.5 w-3.5 shrink-0" />
                        <span>Nhập thời khóa biểu (Excel)</span>
                    </Button>
                    <Button
                        type="button"
                        size="sm"
                        onClick={openCreateModal}
                        className="h-9 text-xs gap-1.5"
                    >
                        <Plus className="h-3.5 w-3.5 shrink-0" />
                        <span>Tạo lớp học mới</span>
                    </Button>
                </div>
            </div>

            {/* Filters */}
            <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3">
                <form
                    onSubmit={handleSearchSubmit}
                    className="flex flex-wrap items-center gap-2 flex-1"
                >
                    <div className="relative w-full sm:w-72">
                        <Search className="h-4 w-4 absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground pointer-events-none" />
                        <Input
                            value={keyword}
                            onChange={(e) => setKeyword(e.target.value)}
                            placeholder="Tìm tên lớp, mã lớp hoặc giảng viên..."
                            className="pl-9 h-9 text-xs"
                        />
                    </div>
                    <Input
                        value={subjectFilter}
                        onChange={(e) => setSubjectFilter(e.target.value)}
                        placeholder="Lọc theo môn học..."
                        className="h-9 text-xs w-full sm:w-44"
                    />
                    <Button type="submit" variant="outline" size="sm" className="h-9 text-xs shrink-0">
                        Tìm kiếm
                    </Button>
                </form>

                <div className="flex flex-wrap items-center gap-2 text-xs">
                    <select
                        value={ownerFilter}
                        onChange={(e) => {
                            setOwnerFilter(e.target.value);
                            setPage(0);
                        }}
                        aria-label="Lọc theo giảng viên phụ trách"
                        className="h-9 rounded-lg border border-border bg-surface px-2.5 text-xs font-medium max-w-[220px]"
                    >
                        <option value="">Tất cả giảng viên</option>
                        {teachers.map((t) => (
                            <option key={t.id} value={String(t.id)}>
                                {t.fullName}
                            </option>
                        ))}
                    </select>

                    <select
                        value={statusFilter}
                        onChange={(e) => {
                            setStatusFilter(e.target.value as "ALL" | ClassroomStatus);
                            setPage(0);
                        }}
                        aria-label="Lọc theo trạng thái lớp"
                        className="h-9 rounded-lg border border-border bg-surface px-2.5 text-xs font-medium"
                    >
                        <option value="ALL">Tất cả trạng thái</option>
                        <option value="OPEN">Đang mở</option>
                        <option value="CLOSED">Đã đóng</option>
                        <option value="ARCHIVED">Lưu trữ</option>
                    </select>

                    {hasActiveFilters && (
                        <Button
                            type="button"
                            size="sm"
                            variant="ghost"
                            onClick={resetAllFilters}
                            className="h-9 text-xs gap-1 text-slate-600"
                        >
                            <RotateCcw className="h-3.5 w-3.5 shrink-0" />
                            <span>Xóa lọc</span>
                        </Button>
                    )}
                </div>
            </div>

            {/* Table */}
            {isLoading ? (
                <LoadingState label="Đang tải danh sách lớp học..." />
            ) : error ? (
                <ErrorBanner
                    title="Lỗi tải danh sách lớp học"
                    message={error}
                    onRetry={() => void fetchClasses()}
                />
            ) : classes.length === 0 ? (
                <EmptyState
                    icon={<BookOpen className="h-12 w-12 text-slate-300" />}
                    title="Chưa có lớp học nào phù hợp"
                    description="Không tìm thấy lớp học nào khớp với từ khóa hoặc bộ lọc hiện tại."
                />
            ) : (
                <div className="space-y-4">
                    <Card className="border-border shadow-sm overflow-hidden">
                        <div className="overflow-x-auto">
                            <table className="w-full text-sm text-left">
                                <thead className="bg-slate-50 text-slate-700 text-xs uppercase font-semibold border-b border-border">
                                    <tr>
                                        <th className="py-3.5 px-4">Tên lớp &amp; Môn học</th>
                                        <th className="py-3.5 px-4 whitespace-nowrap">Mã lớp</th>
                                        <th className="py-3.5 px-4">Giảng viên phụ trách</th>
                                        <th className="py-3.5 px-4 text-center whitespace-nowrap">Thành viên</th>
                                        <th className="py-3.5 px-4 whitespace-nowrap">Trạng thái</th>
                                        <th className="py-3.5 px-4 text-right whitespace-nowrap">Thao tác</th>
                                    </tr>
                                </thead>
                                <tbody className="divide-y divide-border">
                                    {classes.map((cls) => (
                                        <tr
                                            key={cls.id}
                                            onClick={() => openDetailModal(cls.id)}
                                            className="hover:bg-slate-50/70 transition-colors cursor-pointer"
                                        >
                                            <td className="py-3.5 px-4 min-w-0">
                                                <p className="font-semibold text-slate-900">{cls.name}</p>
                                                <p className="text-xs text-muted-foreground">
                                                    {cls.subject || "Chưa gắn môn học"}
                                                </p>
                                            </td>
                                            <td className="py-3.5 px-4 whitespace-nowrap">
                                                <button
                                                    type="button"
                                                    onClick={(e) => {
                                                        e.stopPropagation();
                                                        void handleCopyCode(cls.code, cls.id);
                                                    }}
                                                    className="inline-flex items-center gap-1.5 font-mono text-xs font-bold bg-slate-100 hover:bg-slate-200 px-2 py-1 rounded text-slate-800 whitespace-nowrap transition-colors"
                                                    title="Sao chép mã lớp"
                                                >
                                                    <span>{cls.code}</span>
                                                    {copiedClassId === cls.id ? (
                                                        <Check className="h-3 w-3 text-emerald-600" />
                                                    ) : (
                                                        <Copy className="h-3 w-3 text-slate-500" />
                                                    )}
                                                </button>
                                            </td>
                                            <td className="py-3.5 px-4 min-w-0">
                                                <p className="text-xs font-semibold text-slate-800">
                                                    {cls.ownerName}
                                                </p>
                                                <p className="text-[11px] text-muted-foreground">
                                                    {cls.ownerEmail}
                                                </p>
                                            </td>
                                            <td className="py-3.5 px-4 text-center whitespace-nowrap">
                                                <span className="inline-flex items-center gap-1 text-xs font-semibold text-slate-700 whitespace-nowrap">
                                                    <Users className="h-3.5 w-3.5 text-slate-400 shrink-0" />
                                                    <span>{cls.memberCount}</span>
                                                </span>
                                            </td>
                                            <td className="py-3.5 px-4">{getClassStatusBadge(cls.status)}</td>
                                            <td className="py-3.5 px-4 text-right whitespace-nowrap">
                                                <div className="inline-flex items-center gap-1.5">
                                                    <Button
                                                        type="button"
                                                        size="sm"
                                                        variant="ghost"
                                                        onClick={(e) => {
                                                            e.stopPropagation();
                                                            openDetailModal(cls.id);
                                                        }}
                                                        className="h-8 text-xs gap-1 text-primary"
                                                    >
                                                        <Eye className="h-3.5 w-3.5 shrink-0" />
                                                        <span>Chi tiết</span>
                                                    </Button>
                                                    <Button
                                                        type="button"
                                                        size="sm"
                                                        variant="outline"
                                                        onClick={(e) => {
                                                            e.stopPropagation();
                                                            openStatusModal(cls);
                                                        }}
                                                        className="h-8 text-xs gap-1.5"
                                                    >
                                                        <Settings2 className="h-3.5 w-3.5 shrink-0" />
                                                        <span>Đổi trạng thái</span>
                                                    </Button>
                                                </div>
                                            </td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>
                    </Card>

                    {totalPages > 1 && (
                        <div className="flex justify-center pt-2">
                            <Pagination page={page} totalPages={totalPages} onPageChange={setPage} />
                        </div>
                    )}
                </div>
            )}

            {/* Class Detail, Members & Owner Management Modal */}
            <AdminClassDetailModal
                classId={detailClassId}
                teachers={teachers}
                isLoadingTeachers={isLoadingTeachers}
                refreshSignal={detailRefreshSignal}
                onClose={closeDetailModal}
                onClassUpdated={() => void fetchClasses()}
                onRequestStatusChange={openStatusModal}
            />

            {/* Confirm Status Dialog */}
            <Dialog open={!!selectedClass} onOpenChange={(open) => !open && !isUpdating && setSelectedClass(null)}>
                <DialogContent className="max-w-md">
                    <DialogHeader>
                        <DialogTitle>Xác nhận đổi trạng thái lớp</DialogTitle>
                        <DialogDescription>
                            Chọn trạng thái hoạt động mới cho lớp{" "}
                            <strong>{selectedClass?.name}</strong> (Mã lớp: {selectedClass?.code}).
                        </DialogDescription>
                    </DialogHeader>

                    <div className="space-y-3 py-2">
                        <label className="text-xs font-semibold text-slate-700">Trạng thái mới</label>
                        <select
                            value={targetStatus}
                            onChange={(e) => setTargetStatus(e.target.value as ClassroomStatus)}
                            disabled={isUpdating}
                            className="w-full text-sm rounded-lg border border-border p-2.5 focus:outline-none focus:ring-2 focus:ring-primary/20"
                        >
                            <option value="OPEN">Đang mở — Cho phép tham gia và hoạt động bình thường</option>
                            <option value="CLOSED">Đã đóng — Tạm khóa nhận thành viên mới</option>
                            <option value="ARCHIVED">Lưu trữ — Kết thúc học phần, chỉ lưu để tra cứu</option>
                        </select>
                    </div>

                    <DialogFooter>
                        <Button
                            type="button"
                            variant="outline"
                            onClick={() => setSelectedClass(null)}
                            disabled={isUpdating}
                        >
                            Hủy
                        </Button>
                        <Button
                            type="button"
                            onClick={() => void handleConfirmStatus()}
                            disabled={isUpdating || targetStatus === selectedClass?.status}
                        >
                            {isUpdating ? "Đang cập nhật..." : "Xác nhận thay đổi"}
                        </Button>
                    </DialogFooter>
                </DialogContent>
            </Dialog>

            {/* Create Classroom Modal */}
            <Dialog
                open={createModalOpen}
                onOpenChange={(open) => {
                    if (!open && !isCreating) {
                        closeCreateModal();
                    }
                }}
            >
                <DialogContent className="max-w-md">
                    <DialogHeader>
                        <DialogTitle>
                            {createdClass ? "Tạo lớp học thành công" : "Tạo lớp học mới"}
                        </DialogTitle>
                        <DialogDescription>
                            {createdClass
                                ? "Lớp học mới đã được tạo, sẵn sàng hoạt động và đã ghi nhận vào nhật ký hệ thống."
                                : "Chọn giảng viên phụ trách để khởi tạo lớp học mới và cấp mã tham gia."}
                        </DialogDescription>
                    </DialogHeader>

                    {createdClass ? (
                        <div className="space-y-4 py-2 text-center">
                            <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-emerald-100 text-emerald-600">
                                <Check className="h-6 w-6" />
                            </div>
                            <div className="space-y-1">
                                <h3 className="text-base font-bold text-slate-900">{createdClass.name}</h3>
                                {createdClass.subject && (
                                    <p className="text-xs text-slate-500">{createdClass.subject}</p>
                                )}
                                <div className="flex items-center justify-center gap-2 pt-1">
                                    {getClassStatusBadge(createdClass.status)}
                                    <span className="text-xs text-slate-600">
                                        Phụ trách: <strong>{createdClass.ownerName}</strong>
                                    </span>
                                </div>
                            </div>
                            <div className="flex items-center justify-center gap-3 rounded-xl border border-slate-200 bg-slate-100 p-4">
                                <span className="font-mono text-2xl font-extrabold tracking-widest text-primary">
                                    {createdClass.code}
                                </span>
                                <Button
                                    type="button"
                                    size="sm"
                                    variant="outline"
                                    onClick={() => void handleCopyCode(createdClass.code)}
                                    className="gap-1.5 text-xs"
                                >
                                    {hasCopiedCode ? (
                                        <>
                                            <Check className="h-3.5 w-3.5 text-emerald-600 shrink-0" />
                                            <span>Đã sao chép</span>
                                        </>
                                    ) : (
                                        <>
                                            <Copy className="h-3.5 w-3.5 shrink-0" />
                                            <span>Sao chép mã</span>
                                        </>
                                    )}
                                </Button>
                            </div>
                            <DialogFooter className="pt-2">
                                <Button type="button" onClick={closeCreateModal} className="w-full">
                                    Hoàn tất
                                </Button>
                            </DialogFooter>
                        </div>
                    ) : (
                        <form onSubmit={(e) => void handleCreateClass(e)} className="space-y-4 py-1">
                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Tên lớp học <span className="text-rose-500">*</span>
                                </label>
                                <Input
                                    value={className}
                                    onChange={(e) => setClassName(e.target.value)}
                                    placeholder="Ví dụ: Lập trình Web - K20A"
                                    maxLength={200}
                                    required
                                    disabled={isCreating}
                                />
                            </div>

                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Môn học
                                </label>
                                <Input
                                    value={subject}
                                    onChange={(e) => setSubject(e.target.value)}
                                    placeholder="Ví dụ: Phát triển ứng dụng Web"
                                    maxLength={150}
                                    disabled={isCreating}
                                />
                            </div>

                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Giảng viên phụ trách <span className="text-rose-500">*</span>
                                </label>
                                <select
                                    value={selectedOwnerId}
                                    onChange={(e) => setSelectedOwnerId(e.target.value)}
                                    required
                                    disabled={isCreating || isLoadingTeachers}
                                    className="w-full text-sm rounded-lg border border-border bg-surface p-2.5 focus:outline-none focus:ring-2 focus:ring-primary/20 disabled:opacity-60"
                                >
                                    <option value="" disabled>
                                        {isLoadingTeachers
                                            ? "Đang tải danh sách giảng viên..."
                                            : "-- Chọn giảng viên phụ trách --"}
                                    </option>
                                    {teachers.map((teacher) => (
                                        <option key={teacher.id} value={String(teacher.id)}>
                                            {teacher.fullName} ({teacher.email})
                                        </option>
                                    ))}
                                </select>
                                {!isLoadingTeachers && teachers.length === 0 && (
                                    <p className="text-[11px] text-amber-600">
                                        Hiện chưa có tài khoản giảng viên nào đang hoạt động.
                                    </p>
                                )}
                            </div>

                            <div className="grid grid-cols-2 gap-3">
                                <div className="space-y-1">
                                    <label className="text-xs font-semibold text-slate-700">
                                        Ngày bắt đầu
                                    </label>
                                    <DateInput
                                        value={startDate}
                                        onChange={setStartDate}
                                        disabled={isCreating}
                                        className="text-xs"
                                    />
                                </div>
                                <div className="space-y-1">
                                    <label className="text-xs font-semibold text-slate-700">
                                        Ngày kết thúc
                                    </label>
                                    <DateInput
                                        value={endDate}
                                        onChange={setEndDate}
                                        disabled={isCreating}
                                        className="text-xs"
                                    />
                                </div>
                            </div>

                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Mô tả lớp học
                                </label>
                                <textarea
                                    value={description}
                                    onChange={(e) => setDescription(e.target.value)}
                                    rows={3}
                                    maxLength={5000}
                                    placeholder="Giới thiệu nội dung, lịch học hoặc yêu cầu của lớp..."
                                    disabled={isCreating}
                                    className="w-full text-sm rounded-lg border border-border p-2.5 focus:outline-none focus:ring-2 focus:ring-primary/20 disabled:opacity-50"
                                />
                            </div>

                            <ImagePickerField
                                label="Ảnh lớp học (tùy chọn)"
                                selectedFile={pendingAvatarFile}
                                onFileChange={setPendingAvatarFile}
                                shape="rounded"
                                disabled={isCreating}
                            />

                            <DialogFooter className="pt-2">
                                <Button
                                    type="button"
                                    variant="outline"
                                    onClick={closeCreateModal}
                                    disabled={isCreating}
                                >
                                    Hủy
                                </Button>
                                <Button
                                    type="submit"
                                    disabled={isCreating || !className.trim() || !selectedOwnerId}
                                >
                                    {isCreating ? "Đang tạo..." : "Xác nhận tạo lớp"}
                                </Button>
                            </DialogFooter>
                        </form>
                    )}
                </DialogContent>
            </Dialog>

            {/* Timetable Excel Import Modal */}
            <TimetableImportModal
                open={timetableModalOpen}
                onOpenChange={setTimetableModalOpen}
                onImported={() => {
                    setPage(0);
                    void fetchClasses();
                }}
            />
        </div>
    );
};

export default AdminClassesPage;
