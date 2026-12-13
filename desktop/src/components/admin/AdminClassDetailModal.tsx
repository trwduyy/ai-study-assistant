import React, { useCallback, useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import {
    AlertTriangle,
    BookOpen,
    Check,
    ClipboardList,
    Copy,
    ExternalLink,
    FileClock,
    Flag,
    GraduationCap,
    Save,
    Settings2,
    UserCheck,
    UserMinus,
    UserPlus,
    Users
} from "lucide-react";
import { toast } from "sonner";
import adminService from "../../services/adminService";
import {
    AdminClassroomDetail,
    AdminUserItem,
    ClassMember,
    ClassRole,
    ClassroomStatus
} from "../../types";
import { Avatar, AvatarFallback, AvatarImage } from "../ui/avatar";
import { Badge } from "../ui/badge";
import { Button } from "../ui/button";
import { DateInput } from "../ui/date-input";
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogFooter,
    DialogHeader,
    DialogTitle
} from "../ui/dialog";
import { Input } from "../ui/input";
import { Pagination } from "../ui/pagination";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "../ui/tabs";
import { ErrorBanner } from "../common/ErrorBanner";
import { LoadingState } from "../common/LoadingState";
import { formatDate, formatDateTime, toDateTimeInputValue } from "../../utils/dateFormat";
import { getClassRoleLabel, getClassStatusLabel, getReportTypeLabel } from "../../utils/displayLabels";
import { getFriendlyErrorMessage } from "../../utils/errorMessages";

interface AdminClassDetailModalProps {
    classId: number | null;
    teachers: AdminUserItem[];
    isLoadingTeachers: boolean;
    refreshSignal?: number;
    onClose: () => void;
    onClassUpdated: () => void;
    onRequestStatusChange: (cls: {
        id: number;
        name: string;
        code: string;
        status: ClassroomStatus;
        version: number;
    }) => void;
}

function getInitials(name?: string | null, email?: string | null): string {
    const source = name || email || "ND";
    return (
        source
            .split(" ")
            .filter(Boolean)
            .slice(-2)
            .map((p) => p[0])
            .join("")
            .toUpperCase() || "ND"
    );
}

function renderStatusBadge(status: ClassroomStatus): React.ReactNode {
    const variant = status === "OPEN" ? "success" : status === "CLOSED" ? "warning" : "outline";
    return (
        <Badge variant={variant} className="whitespace-nowrap">
            {getClassStatusLabel(status)}
        </Badge>
    );
}

export const AdminClassDetailModal: React.FC<AdminClassDetailModalProps> = ({
    classId,
    teachers,
    isLoadingTeachers,
    refreshSignal = 0,
    onClose,
    onClassUpdated,
    onRequestStatusChange
}) => {
    const navigate = useNavigate();

    const [detail, setDetail] = useState<AdminClassroomDetail | null>(null);
    const [isLoadingDetail, setIsLoadingDetail] = useState<boolean>(false);
    const [detailError, setDetailError] = useState<string | null>(null);
    const [activeTab, setActiveTab] = useState<string>("overview");
    const [hasCopiedCode, setHasCopiedCode] = useState<boolean>(false);

    // Edit info form state
    const [editName, setEditName] = useState<string>("");
    const [editSubject, setEditSubject] = useState<string>("");
    const [editDescription, setEditDescription] = useState<string>("");
    const [editStartDate, setEditStartDate] = useState<string>("");
    const [editEndDate, setEditEndDate] = useState<string>("");
    const [isSavingInfo, setIsSavingInfo] = useState<boolean>(false);

    // Transfer owner state
    const [transferOwnerId, setTransferOwnerId] = useState<string>("");
    const [confirmTransferOpen, setConfirmTransferOpen] = useState<boolean>(false);
    const [isTransferring, setIsTransferring] = useState<boolean>(false);

    // Members tab state
    const [members, setMembers] = useState<ClassMember[]>([]);
    const [memberRoleFilter, setMemberRoleFilter] = useState<"ALL" | ClassRole>("ALL");
    const [membersPage, setMembersPage] = useState<number>(0);
    const [membersTotalPages, setMembersTotalPages] = useState<number>(1);
    const [isLoadingMembers, setIsLoadingMembers] = useState<boolean>(false);
    const [membersError, setMembersError] = useState<string | null>(null);

    // Add co-teacher state
    const [selectedCoTeacherId, setSelectedCoTeacherId] = useState<string>("");
    const [isAddingCoTeacher, setIsAddingCoTeacher] = useState<boolean>(false);

    // Remove member confirmation
    const [memberToRemove, setMemberToRemove] = useState<ClassMember | null>(null);
    const [isRemovingMember, setIsRemovingMember] = useState<boolean>(false);

    const syncEditForm = (data: AdminClassroomDetail) => {
        setEditName(data.name);
        setEditSubject(data.subject ?? "");
        setEditDescription(data.description ?? "");
        setEditStartDate(toDateTimeInputValue(data.startAt).slice(0, 10));
        setEditEndDate(toDateTimeInputValue(data.endAt).slice(0, 10));
        setTransferOwnerId(data.owner ? String(data.owner.id) : "");
    };

    const fetchDetail = useCallback(async () => {
        if (!classId) return;
        try {
            setIsLoadingDetail(true);
            const data = await adminService.getClassroomDetail(classId);
            setDetail(data);
            syncEditForm(data);
            setDetailError(null);
        } catch (err: unknown) {
            setDetailError(getFriendlyErrorMessage(err, "Không thể tải thông tin chi tiết lớp học."));
        } finally {
            setIsLoadingDetail(false);
        }
    }, [classId]);

    const fetchMembers = useCallback(async () => {
        if (!classId) return;
        try {
            setIsLoadingMembers(true);
            const res = await adminService.getClassroomMembers(classId, {
                role: memberRoleFilter === "ALL" ? undefined : memberRoleFilter,
                page: membersPage,
                size: 10
            });
            setMembers(res.items);
            setMembersTotalPages(res.meta?.totalPages ?? 1);
            setMembersError(null);
        } catch (err: unknown) {
            setMembersError(getFriendlyErrorMessage(err, "Không thể tải danh sách thành viên."));
        } finally {
            setIsLoadingMembers(false);
        }
    }, [classId, memberRoleFilter, membersPage]);

    useEffect(() => {
        if (classId) {
            setActiveTab("overview");
            setMembersPage(0);
            setMemberRoleFilter("ALL");
            setSelectedCoTeacherId("");
            void fetchDetail();
        } else {
            setDetail(null);
            setDetailError(null);
        }
    }, [classId, fetchDetail]);

    useEffect(() => {
        if (classId && refreshSignal > 0) {
            void fetchDetail();
        }
    }, [classId, refreshSignal, fetchDetail]);

    useEffect(() => {
        if (classId && activeTab === "members") {
            void fetchMembers();
        }
    }, [classId, activeTab, fetchMembers]);

    const handleCopyCode = async (code: string) => {
        try {
            await navigator.clipboard.writeText(code);
            setHasCopiedCode(true);
            setTimeout(() => setHasCopiedCode(false), 2000);
            toast.success("Đã sao chép mã lớp!");
        } catch {
            toast.error("Không thể sao chép mã lớp.");
        }
    };

    const handleSaveInfo = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!detail) return;
        if (!editName.trim()) {
            toast.error("Tên lớp học không được để trống.");
            return;
        }
        if (editStartDate && editEndDate && editEndDate < editStartDate) {
            toast.error("Ngày kết thúc không được trước ngày bắt đầu.");
            return;
        }

        try {
            setIsSavingInfo(true);
            await adminService.updateClassroom(detail.id, {
                name: editName.trim(),
                subject: editSubject.trim() || undefined,
                description: editDescription.trim() || undefined,
                startAt: editStartDate ? new Date(`${editStartDate}T00:00:00`).toISOString() : undefined,
                endAt: editEndDate ? new Date(`${editEndDate}T23:59:59`).toISOString() : undefined,
                version: detail.version
            });
            toast.success("Đã lưu thông tin lớp học!");
            await fetchDetail();
            onClassUpdated();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể cập nhật thông tin lớp học."));
            void fetchDetail();
        } finally {
            setIsSavingInfo(false);
        }
    };

    const handleConfirmTransferOwner = async () => {
        if (!detail || !transferOwnerId) return;
        try {
            setIsTransferring(true);
            const updated = await adminService.transferClassroomOwner(
                detail.id,
                Number(transferOwnerId),
                detail.version
            );
            setDetail(updated);
            syncEditForm(updated);
            setConfirmTransferOpen(false);
            toast.success("Đã cập nhật giảng viên phụ trách lớp!");
            onClassUpdated();
            if (activeTab === "members") {
                void fetchMembers();
            }
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể đổi giảng viên phụ trách."));
            void fetchDetail();
        } finally {
            setIsTransferring(false);
        }
    };

    const handleAddCoTeacher = async () => {
        if (!detail || !selectedCoTeacherId) return;
        try {
            setIsAddingCoTeacher(true);
            await adminService.addClassroomCoTeacher(detail.id, Number(selectedCoTeacherId));
            toast.success("Đã thêm giảng viên hỗ trợ và cập nhật quyền phòng trò chuyện lớp.");
            setSelectedCoTeacherId("");
            await Promise.all([fetchDetail(), fetchMembers()]);
            onClassUpdated();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể thêm giảng viên hỗ trợ."));
        } finally {
            setIsAddingCoTeacher(false);
        }
    };

    const handleConfirmRemoveMember = async () => {
        if (!detail || !memberToRemove) return;
        try {
            setIsRemovingMember(true);
            await adminService.removeClassroomMember(detail.id, memberToRemove.userId);
            toast.success(`Đã gỡ ${memberToRemove.fullName} khỏi lớp và thu hồi quyền phòng trò chuyện.`);
            setMemberToRemove(null);
            await Promise.all([fetchDetail(), fetchMembers()]);
            onClassUpdated();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể gỡ thành viên khỏi lớp."));
        } finally {
            setIsRemovingMember(false);
        }
    };

    const existingTeacherIds = new Set<number>([
        ...(detail?.owner ? [detail.owner.id] : []),
        ...(detail?.coTeachers.map((ct) => ct.userId) ?? [])
    ]);
    const availableCoTeachers = teachers.filter((t) => !existingTeacherIds.has(t.id));
    const selectedNewOwner = teachers.find((t) => String(t.id) === transferOwnerId);
    const isOwnerChanged =
        Boolean(detail?.owner) && Boolean(transferOwnerId) && Number(transferOwnerId) !== detail?.owner?.id;

    return (
        <>
            <Dialog open={classId !== null} onOpenChange={(open) => !open && onClose()}>
                <DialogContent className="max-w-3xl max-h-[90vh] overflow-y-auto">
                    {isLoadingDetail && !detail ? (
                        <div className="py-10">
                            <LoadingState label="Đang tải chi tiết lớp học..." />
                        </div>
                    ) : detailError && !detail ? (
                        <div className="py-4">
                            <ErrorBanner
                                title="Không thể tải chi tiết lớp"
                                message={detailError}
                                onRetry={() => void fetchDetail()}
                            />
                        </div>
                    ) : detail ? (
                        <div className="space-y-5">
                            <DialogHeader>
                                <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-3 pr-6">
                                    <div className="min-w-0 space-y-1">
                                        <DialogTitle className="text-lg font-bold text-slate-900 flex items-center gap-2 flex-wrap">
                                            <BookOpen className="h-5 w-5 text-primary shrink-0" />
                                            <span className="truncate">{detail.name}</span>
                                            {renderStatusBadge(detail.status)}
                                        </DialogTitle>
                                        <DialogDescription className="flex flex-wrap items-center gap-2 text-xs">
                                            <span>Môn: <strong>{detail.subject || "Chưa cập nhật"}</strong></span>
                                            <span>•</span>
                                            <button
                                                type="button"
                                                onClick={() => void handleCopyCode(detail.code)}
                                                className="inline-flex items-center gap-1 font-mono font-bold text-slate-800 bg-slate-100 hover:bg-slate-200 px-2 py-0.5 rounded transition-colors"
                                                title="Sao chép mã lớp"
                                            >
                                                <span>{detail.code}</span>
                                                {hasCopiedCode ? (
                                                    <Check className="h-3 w-3 text-emerald-600" />
                                                ) : (
                                                    <Copy className="h-3 w-3 text-slate-500" />
                                                )}
                                            </button>
                                            <span>•</span>
                                            <span>
                                                {detail.version === 0
                                                    ? "Mới tạo"
                                                    : `Cập nhật lúc ${formatDateTime(detail.updatedAt)}`}
                                            </span>
                                        </DialogDescription>
                                    </div>

                                    <div className="flex flex-wrap items-center gap-2 shrink-0">
                                        <Button
                                            type="button"
                                            size="sm"
                                            variant="outline"
                                            onClick={() => {
                                                onClose();
                                                navigate("/admin/audit-logs");
                                            }}
                                            className="h-8 text-xs gap-1.5"
                                        >
                                            <FileClock className="h-3.5 w-3.5 shrink-0" />
                                            <span>Nhật ký</span>
                                        </Button>
                                        <Button
                                            type="button"
                                            size="sm"
                                            variant="outline"
                                            onClick={() =>
                                                onRequestStatusChange({
                                                    id: detail.id,
                                                    name: detail.name,
                                                    code: detail.code,
                                                    status: detail.status,
                                                    version: detail.version
                                                })
                                            }
                                            className="h-8 text-xs gap-1.5"
                                        >
                                            <Settings2 className="h-3.5 w-3.5 shrink-0" />
                                            <span>Đổi trạng thái</span>
                                        </Button>
                                    </div>
                                </div>
                            </DialogHeader>

                            <Tabs value={activeTab} onValueChange={setActiveTab}>
                                <TabsList className="w-full justify-start flex-wrap h-auto">
                                    <TabsTrigger value="overview" className="text-xs gap-1.5">
                                        <BookOpen className="h-3.5 w-3.5" />
                                        <span>Tổng quan &amp; Phụ trách</span>
                                    </TabsTrigger>
                                    <TabsTrigger value="members" className="text-xs gap-1.5">
                                        <Users className="h-3.5 w-3.5" />
                                        <span>Thành viên ({detail.stats.totalActiveMembers})</span>
                                    </TabsTrigger>
                                    <TabsTrigger value="reports" className="text-xs gap-1.5">
                                        <Flag className="h-3.5 w-3.5" />
                                        <span>
                                            Báo cáo liên quan ({detail.stats.totalReportCount})
                                        </span>
                                    </TabsTrigger>
                                </TabsList>

                                {/* TAB 1: OVERVIEW & OWNER */}
                                <TabsContent value="overview" className="space-y-5 pt-2">
                                    {/* Stats Grid */}
                                    <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                                        <div className="rounded-xl border border-border bg-slate-50/70 p-3">
                                            <p className="text-[11px] font-medium text-muted-foreground flex items-center gap-1">
                                                <Users className="h-3.5 w-3.5 text-primary" />
                                                <span>Thành viên</span>
                                            </p>
                                            <p className="mt-1 text-lg font-bold text-slate-900">
                                                {detail.stats.totalActiveMembers}
                                            </p>
                                            <p className="text-[11px] text-slate-500">
                                                {detail.stats.studentCount} sinh viên
                                            </p>
                                        </div>
                                        <div className="rounded-xl border border-border bg-slate-50/70 p-3">
                                            <p className="text-[11px] font-medium text-muted-foreground flex items-center gap-1">
                                                <GraduationCap className="h-3.5 w-3.5 text-teal-600" />
                                                <span>Giảng viên hỗ trợ</span>
                                            </p>
                                            <p className="mt-1 text-lg font-bold text-slate-900">
                                                {detail.stats.coTeacherCount}
                                            </p>
                                            <p className="text-[11px] text-slate-500">Cùng giảng dạy</p>
                                        </div>
                                        <div className="rounded-xl border border-border bg-slate-50/70 p-3">
                                            <p className="text-[11px] font-medium text-muted-foreground flex items-center gap-1">
                                                <ClipboardList className="h-3.5 w-3.5 text-indigo-600" />
                                                <span>Học liệu &amp; Kiểm tra</span>
                                            </p>
                                            <p className="mt-1 text-lg font-bold text-slate-900">
                                                {detail.stats.assignmentCount + detail.stats.testCount}
                                            </p>
                                            <p className="text-[11px] text-slate-500">
                                                {detail.stats.assignmentCount} bài tập • {detail.stats.testCount} kiểm tra
                                            </p>
                                        </div>
                                        <div className="rounded-xl border border-border bg-slate-50/70 p-3">
                                            <p className="text-[11px] font-medium text-muted-foreground flex items-center gap-1">
                                                <Flag className="h-3.5 w-3.5 text-amber-600" />
                                                <span>Báo cáo chờ xử lý</span>
                                            </p>
                                            <p className="mt-1 text-lg font-bold text-slate-900">
                                                {detail.stats.openReportCount}
                                            </p>
                                            <p className="text-[11px] text-slate-500">
                                                Tổng {detail.stats.totalReportCount} báo cáo
                                            </p>
                                        </div>
                                    </div>

                                    {/* Owner Transfer Card */}
                                    <div className="rounded-xl border border-border bg-surface p-4 space-y-3">
                                        <div className="flex items-center justify-between gap-2">
                                            <h4 className="text-xs font-bold uppercase tracking-wider text-slate-600 flex items-center gap-1.5">
                                                <UserCheck className="h-4 w-4 text-primary" />
                                                <span>Giảng viên phụ trách</span>
                                            </h4>
                                        </div>

                                        {detail.owner && (
                                            <div className="flex items-center gap-3 rounded-lg bg-slate-50 p-3 border border-slate-200/80">
                                                <Avatar className="h-9 w-9 shrink-0">
                                                    <AvatarImage src={detail.owner.avatarUrl ?? undefined} alt="" />
                                                    <AvatarFallback className="bg-blue-50 text-blue-600 text-xs font-semibold">
                                                        {getInitials(detail.owner.fullName, detail.owner.email)}
                                                    </AvatarFallback>
                                                </Avatar>
                                                <div className="min-w-0 flex-1">
                                                    <p className="text-sm font-semibold text-slate-900 truncate">
                                                        {detail.owner.fullName}
                                                    </p>
                                                    <p className="text-xs text-slate-500 truncate">
                                                        {detail.owner.email}
                                                        {detail.owner.userCode ? ` • Mã: ${detail.owner.userCode}` : ""}
                                                    </p>
                                                </div>
                                            </div>
                                        )}

                                        <div className="flex flex-col sm:flex-row sm:items-center gap-2">
                                            <select
                                                value={transferOwnerId}
                                                onChange={(e) => setTransferOwnerId(e.target.value)}
                                                disabled={isLoadingTeachers || isTransferring}
                                                className="flex-1 h-9 rounded-lg border border-border bg-surface px-2.5 text-xs font-medium"
                                            >
                                                <option value="" disabled>
                                                    -- Chọn giảng viên phụ trách --
                                                </option>
                                                {detail.owner &&
                                                    !teachers.some((t) => t.id === detail.owner?.id) && (
                                                        <option value={String(detail.owner.id)}>
                                                            {detail.owner.fullName} ({detail.owner.email})
                                                        </option>
                                                    )}
                                                {teachers.map((t) => (
                                                    <option key={t.id} value={String(t.id)}>
                                                        {t.fullName} ({t.email})
                                                    </option>
                                                ))}
                                            </select>
                                            <Button
                                                type="button"
                                                size="sm"
                                                variant="outline"
                                                disabled={!isOwnerChanged || isTransferring}
                                                onClick={() => setConfirmTransferOpen(true)}
                                                className="h-9 text-xs gap-1.5 shrink-0"
                                            >
                                                <UserCheck className="h-3.5 w-3.5 shrink-0" />
                                                <span>Gán giảng viên phụ trách</span>
                                            </Button>
                                        </div>
                                    </div>

                                    {/* Edit Classroom Metadata Form */}
                                    <form
                                        onSubmit={(e) => void handleSaveInfo(e)}
                                        className="rounded-xl border border-border bg-surface p-4 space-y-3"
                                    >
                                        <h4 className="text-xs font-bold uppercase tracking-wider text-slate-600">
                                            Thông tin lớp học
                                        </h4>

                                        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                                            <div className="space-y-1">
                                                <label className="text-xs font-semibold text-slate-700">
                                                    Tên lớp học <span className="text-rose-500">*</span>
                                                </label>
                                                <Input
                                                    value={editName}
                                                    onChange={(e) => setEditName(e.target.value)}
                                                    maxLength={200}
                                                    required
                                                    disabled={isSavingInfo}
                                                    className="h-9 text-sm"
                                                />
                                            </div>
                                            <div className="space-y-1">
                                                <label className="text-xs font-semibold text-slate-700">
                                                    Môn học
                                                </label>
                                                <Input
                                                    value={editSubject}
                                                    onChange={(e) => setEditSubject(e.target.value)}
                                                    maxLength={150}
                                                    disabled={isSavingInfo}
                                                    className="h-9 text-sm"
                                                />
                                            </div>
                                        </div>

                                        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                                            <div className="space-y-1">
                                                <label className="text-xs font-semibold text-slate-700">
                                                    Ngày bắt đầu
                                                </label>
                                                <DateInput
                                                    value={editStartDate}
                                                    onChange={setEditStartDate}
                                                    disabled={isSavingInfo}
                                                    className="h-9 text-xs"
                                                />
                                            </div>
                                            <div className="space-y-1">
                                                <label className="text-xs font-semibold text-slate-700">
                                                    Ngày kết thúc
                                                </label>
                                                <DateInput
                                                    value={editEndDate}
                                                    onChange={setEditEndDate}
                                                    disabled={isSavingInfo}
                                                    className="h-9 text-xs"
                                                />
                                            </div>
                                        </div>

                                        <div className="space-y-1">
                                            <label className="text-xs font-semibold text-slate-700">
                                                Mô tả lớp học
                                            </label>
                                            <textarea
                                                value={editDescription}
                                                onChange={(e) => setEditDescription(e.target.value)}
                                                rows={3}
                                                maxLength={5000}
                                                disabled={isSavingInfo}
                                                className="w-full text-sm rounded-lg border border-border p-2.5 focus:outline-none focus:ring-2 focus:ring-primary/20 disabled:opacity-60"
                                            />
                                        </div>

                                        <div className="flex items-center justify-between pt-1 text-[11px] text-muted-foreground">
                                            <span>
                                                Tạo lúc {formatDateTime(detail.createdAt)} • Cập nhật{" "}
                                                {formatDateTime(detail.updatedAt)}
                                            </span>
                                            <Button
                                                type="submit"
                                                size="sm"
                                                disabled={isSavingInfo || !editName.trim()}
                                                className="h-8 text-xs gap-1.5"
                                            >
                                                <Save className="h-3.5 w-3.5 shrink-0" />
                                                <span>{isSavingInfo ? "Đang lưu..." : "Lưu thay đổi"}</span>
                                            </Button>
                                        </div>
                                    </form>
                                </TabsContent>

                                {/* TAB 2: MEMBERS & CO-TEACHERS */}
                                <TabsContent value="members" className="space-y-4 pt-2">
                                    {/* Add Co-Teacher Bar */}
                                    <div className="rounded-xl border border-border bg-slate-50/70 p-3.5 space-y-2">
                                        <label className="text-xs font-semibold text-slate-700 flex items-center gap-1.5">
                                            <UserPlus className="h-3.5 w-3.5 text-primary" />
                                            <span>Thêm giảng viên hỗ trợ</span>
                                        </label>
                                        <div className="flex flex-col sm:flex-row gap-2">
                                            <select
                                                value={selectedCoTeacherId}
                                                onChange={(e) => setSelectedCoTeacherId(e.target.value)}
                                                disabled={isAddingCoTeacher || isLoadingTeachers}
                                                className="flex-1 h-9 rounded-lg border border-border bg-surface px-2.5 text-xs font-medium"
                                            >
                                                <option value="">
                                                    {availableCoTeachers.length === 0
                                                        ? "Hiện không còn giảng viên nào để thêm"
                                                        : "-- Chọn giảng viên hỗ trợ --"}
                                                </option>
                                                {availableCoTeachers.map((t) => (
                                                    <option key={t.id} value={String(t.id)}>
                                                        {t.fullName} ({t.email})
                                                    </option>
                                                ))}
                                            </select>
                                            <Button
                                                type="button"
                                                size="sm"
                                                disabled={!selectedCoTeacherId || isAddingCoTeacher}
                                                onClick={() => void handleAddCoTeacher()}
                                                className="h-9 text-xs gap-1.5 shrink-0"
                                            >
                                                <UserPlus className="h-3.5 w-3.5 shrink-0" />
                                                <span>{isAddingCoTeacher ? "Đang thêm..." : "Thêm giảng viên hỗ trợ"}</span>
                                            </Button>
                                        </div>
                                    </div>

                                    {/* Role Filter */}
                                    <div className="flex items-center justify-between gap-2">
                                        <span className="text-xs font-semibold text-slate-700">
                                            Danh sách thành viên đang hoạt động
                                        </span>
                                        <select
                                            value={memberRoleFilter}
                                            onChange={(e) => {
                                                setMemberRoleFilter(e.target.value as "ALL" | ClassRole);
                                                setMembersPage(0);
                                            }}
                                            className="h-8 rounded-lg border border-border bg-surface px-2.5 text-xs font-medium"
                                        >
                                            <option value="ALL">Tất cả vai trò</option>
                                            <option value="OWNER_TEACHER">Giảng viên phụ trách</option>
                                            <option value="CO_TEACHER">Giảng viên hỗ trợ</option>
                                            <option value="STUDENT">Sinh viên</option>
                                        </select>
                                    </div>

                                    {isLoadingMembers ? (
                                        <LoadingState label="Đang tải thành viên..." />
                                    ) : membersError ? (
                                        <ErrorBanner
                                            title="Lỗi tải danh sách thành viên"
                                            message={membersError}
                                            onRetry={() => void fetchMembers()}
                                        />
                                    ) : members.length === 0 ? (
                                        <p className="py-8 text-center text-xs text-muted-foreground border border-dashed border-border rounded-xl">
                                            Chưa có thành viên nào khớp với bộ lọc đã chọn.
                                        </p>
                                    ) : (
                                        <div className="space-y-3">
                                            <div className="overflow-x-auto rounded-xl border border-border">
                                                <table className="w-full text-xs text-left">
                                                    <thead className="bg-slate-50 text-slate-700 uppercase font-semibold border-b border-border">
                                                        <tr>
                                                            <th className="py-2.5 px-3">Thành viên</th>
                                                            <th className="py-2.5 px-3 whitespace-nowrap">Vai trò lớp</th>
                                                            <th className="py-2.5 px-3 whitespace-nowrap">Ngày tham gia</th>
                                                            <th className="py-2.5 px-3 text-right whitespace-nowrap">Thao tác</th>
                                                        </tr>
                                                    </thead>
                                                    <tbody className="divide-y divide-border bg-white">
                                                        {members.map((m) => (
                                                            <tr key={m.id} className="hover:bg-slate-50/70">
                                                                <td className="py-2.5 px-3">
                                                                    <div className="flex items-center gap-2.5">
                                                                        <Avatar className="h-7 w-7 shrink-0">
                                                                            <AvatarImage src={m.avatarUrl ?? undefined} alt="" />
                                                                            <AvatarFallback className="text-[10px]">
                                                                                {getInitials(m.fullName, m.email)}
                                                                            </AvatarFallback>
                                                                        </Avatar>
                                                                        <div className="min-w-0">
                                                                            <p className="font-semibold text-slate-900 truncate">
                                                                                {m.fullName}
                                                                            </p>
                                                                            <p className="text-[11px] text-muted-foreground truncate">
                                                                                {m.email}
                                                                            </p>
                                                                        </div>
                                                                    </div>
                                                                </td>
                                                                <td className="py-2.5 px-3 whitespace-nowrap">
                                                                    <Badge
                                                                        variant={
                                                                            m.classRole === "OWNER_TEACHER"
                                                                                ? "default"
                                                                                : m.classRole === "CO_TEACHER"
                                                                                ? "secondary"
                                                                                : "outline"
                                                                        }
                                                                        className="text-[11px]"
                                                                    >
                                                                        {getClassRoleLabel(m.classRole)}
                                                                    </Badge>
                                                                </td>
                                                                <td className="py-2.5 px-3 text-muted-foreground whitespace-nowrap">
                                                                    {formatDate(m.joinedAt)}
                                                                </td>
                                                                <td className="py-2.5 px-3 text-right whitespace-nowrap">
                                                                    {m.classRole === "OWNER_TEACHER" ? (
                                                                        <span className="text-[11px] text-slate-400">
                                                                            Phụ trách
                                                                        </span>
                                                                    ) : (
                                                                        <Button
                                                                            type="button"
                                                                            size="sm"
                                                                            variant="ghost"
                                                                            onClick={() => setMemberToRemove(m)}
                                                                            className="h-7 px-2 text-xs text-rose-600 hover:bg-rose-50 hover:text-rose-700 gap-1"
                                                                        >
                                                                            <UserMinus className="h-3.5 w-3.5 shrink-0" />
                                                                            <span>Gỡ</span>
                                                                        </Button>
                                                                    )}
                                                                </td>
                                                            </tr>
                                                        ))}
                                                    </tbody>
                                                </table>
                                            </div>

                                            {membersTotalPages > 1 && (
                                                <div className="flex justify-center">
                                                    <Pagination
                                                        page={membersPage}
                                                        totalPages={membersTotalPages}
                                                        onPageChange={setMembersPage}
                                                    />
                                                </div>
                                            )}
                                        </div>
                                    )}
                                </TabsContent>

                                {/* TAB 3: RELATED REPORTS */}
                                <TabsContent value="reports" className="space-y-3 pt-2">
                                    <div className="flex items-center justify-between gap-2">
                                        <span className="text-xs font-semibold text-slate-700">
                                            Báo cáo liên quan đến lớp học này
                                        </span>
                                        <Button
                                            type="button"
                                            size="sm"
                                            variant="outline"
                                            onClick={() => {
                                                onClose();
                                                navigate("/admin/reports");
                                            }}
                                            className="h-8 text-xs gap-1.5"
                                        >
                                            <ExternalLink className="h-3.5 w-3.5 shrink-0" />
                                            <span>Mở trang Báo cáo</span>
                                        </Button>
                                    </div>

                                    {detail.relatedReports.length === 0 ? (
                                        <p className="py-8 text-center text-xs text-muted-foreground border border-dashed border-border rounded-xl">
                                            Chưa có báo cáo vi phạm nào gắn với lớp học này.
                                        </p>
                                    ) : (
                                        <div className="space-y-2.5">
                                            {detail.relatedReports.map((rep) => (
                                                <div
                                                    key={rep.id}
                                                    className="rounded-xl border border-border bg-white p-3 space-y-1.5"
                                                >
                                                    <div className="flex flex-wrap items-center justify-between gap-2">
                                                        <div className="flex items-center gap-2">
                                                            <Badge variant="outline" className="text-[11px]">
                                                                {getReportTypeLabel(rep.type)}
                                                            </Badge>
                                                            <Badge
                                                                variant={rep.status === "RESOLVED" ? "success" : "warning"}
                                                                className="text-[11px]"
                                                            >
                                                                {rep.status === "RESOLVED" ? "Đã xử lý" : "Chờ xử lý"}
                                                            </Badge>
                                                        </div>
                                                        <span className="text-[11px] text-muted-foreground">
                                                            {formatDateTime(rep.createdAt)}
                                                        </span>
                                                    </div>
                                                    <p className="text-xs text-slate-800 whitespace-pre-line">
                                                        {rep.detail}
                                                    </p>
                                                    <p className="text-[11px] text-muted-foreground">
                                                        Người gửi: {rep.reporterName} ({rep.reporterEmail})
                                                    </p>
                                                </div>
                                            ))}
                                        </div>
                                    )}
                                </TabsContent>
                            </Tabs>
                        </div>
                    ) : null}
                </DialogContent>
            </Dialog>

            {/* Confirm Owner Transfer Dialog */}
            <Dialog
                open={confirmTransferOpen}
                onOpenChange={(open) => !open && !isTransferring && setConfirmTransferOpen(false)}
            >
                <DialogContent className="max-w-md">
                    <DialogHeader>
                        <DialogTitle className="flex items-center gap-2">
                            <AlertTriangle className="h-5 w-5 text-amber-600 shrink-0" />
                            <span>Xác nhận đổi giảng viên phụ trách</span>
                        </DialogTitle>
                        <DialogDescription>
                            Lớp <strong>{detail?.name}</strong> sẽ được gán cho{" "}
                            <strong>{selectedNewOwner?.fullName}</strong> ({selectedNewOwner?.email}) phụ
                            trách chính. Giảng viên phụ trách trước đó sẽ chuyển sang vai trò giảng viên hỗ trợ
                            và quyền phòng trò chuyện của lớp sẽ được cập nhật tự động.
                        </DialogDescription>
                    </DialogHeader>
                    <DialogFooter>
                        <Button
                            type="button"
                            variant="outline"
                            onClick={() => setConfirmTransferOpen(false)}
                            disabled={isTransferring}
                        >
                            Hủy
                        </Button>
                        <Button
                            type="button"
                            onClick={() => void handleConfirmTransferOwner()}
                            disabled={isTransferring}
                        >
                            {isTransferring ? "Đang cập nhật..." : "Xác nhận thay đổi"}
                        </Button>
                    </DialogFooter>
                </DialogContent>
            </Dialog>

            {/* Confirm Remove Member Dialog */}
            <Dialog
                open={!!memberToRemove}
                onOpenChange={(open) => !open && !isRemovingMember && setMemberToRemove(null)}
            >
                <DialogContent className="max-w-md">
                    <DialogHeader>
                        <DialogTitle className="flex items-center gap-2">
                            <UserMinus className="h-5 w-5 text-rose-600 shrink-0" />
                            <span>Xác nhận gỡ thành viên khỏi lớp</span>
                        </DialogTitle>
                        <DialogDescription>
                            Bạn có chắc chắn muốn gỡ <strong>{memberToRemove?.fullName}</strong> (
                            {memberToRemove ? getClassRoleLabel(memberToRemove.classRole) : ""}) khỏi lớp{" "}
                            <strong>{detail?.name}</strong>? Quyền truy cập lớp học và phòng trò chuyện lớp sẽ
                            được thu hồi ngay sau khi xác nhận.
                        </DialogDescription>
                    </DialogHeader>
                    <DialogFooter>
                        <Button
                            type="button"
                            variant="outline"
                            onClick={() => setMemberToRemove(null)}
                            disabled={isRemovingMember}
                        >
                            Hủy
                        </Button>
                        <Button
                            type="button"
                            variant="danger"
                            onClick={() => void handleConfirmRemoveMember()}
                            disabled={isRemovingMember}
                        >
                            {isRemovingMember ? "Đang gỡ..." : "Xác nhận gỡ thành viên"}
                        </Button>
                    </DialogFooter>
                </DialogContent>
            </Dialog>
        </>
    );
};

export default AdminClassDetailModal;
