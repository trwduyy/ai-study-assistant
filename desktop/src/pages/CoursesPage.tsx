import React, { useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
    BookOpen,
    Calendar,
    CheckCircle2,
    ChevronRight,
    Edit2,
    FileText,
    Layers,
    Loader2,
    Plus,
    RefreshCw,
    Search,
    Sparkles,
    Trash2,
    Users,
    X
} from "lucide-react";
import learningService from "../services/learningService";
import { ClassroomSyncPreviewResponse, Course } from "../types";
import { Button } from "../components/ui/button";
import { Input } from "../components/ui/input";
import { Card, CardContent } from "../components/ui/card";
import { Badge } from "../components/ui/badge";
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogFooter,
    DialogHeader,
    DialogTitle
} from "../components/ui/dialog";
import { EmptyState } from "../components/common/EmptyState";
import { LoadingState } from "../components/common/LoadingState";
import { ErrorBanner } from "../components/common/ErrorBanner";
import { PageHeader } from "../components/common/PageHeader";
import { Pagination } from "../components/ui/pagination";
import { getFriendlyErrorMessage } from "../utils/errorMessages";
import { toast } from "sonner";

export const CoursesPage: React.FC = () => {
    const navigate = useNavigate();
    const [courses, setCourses] = useState<Course[]>([]);
    const [isLoading, setIsLoading] = useState<boolean>(true);
    const [error, setError] = useState<string | null>(null);

    // Search & Pagination
    const [searchTerm, setSearchTerm] = useState<string>("");
    const [currentPage, setCurrentPage] = useState<number>(0);
    const [totalPages, setTotalPages] = useState<number>(1);
    const pageSize = 12;

    // Modal state
    const [isModalOpen, setIsModalOpen] = useState<boolean>(false);
    const [editingCourse, setEditingCourse] = useState<Course | null>(null);
    const [courseName, setCourseName] = useState<string>("");
    const [description, setDescription] = useState<string>("");
    const [isSubmitting, setIsSubmitting] = useState<boolean>(false);
    const [formError, setFormError] = useState<string | null>(null);

    // Classroom Sync Modal state
    const [isSyncModalOpen, setIsSyncModalOpen] = useState<boolean>(false);
    const [isSyncPreviewLoading, setIsSyncPreviewLoading] = useState<boolean>(false);
    const [syncPreview, setSyncPreview] = useState<ClassroomSyncPreviewResponse | null>(null);
    const [syncError, setSyncError] = useState<string | null>(null);
    const [selectedClassMaterialIds, setSelectedClassMaterialIds] = useState<number[]>([]);
    const [syncTargetCourseId, setSyncTargetCourseId] = useState<string>("");
    const [isSyncing, setIsSyncing] = useState<boolean>(false);

    const fetchCourses = async (page = 0) => {
        try {
            setIsLoading(true);
            const result = await learningService.getCourses(page, pageSize);
            setCourses(result.items);
            if (result.meta?.totalPages) {
                setTotalPages(result.meta.totalPages);
            }
            setCurrentPage(page);
            setError(null);
        } catch (err: unknown) {
            setError(getFriendlyErrorMessage(err, "Không thể tải danh sách khóa học."));
        } finally {
            setIsLoading(false);
        }
    };

    useEffect(() => {
        void fetchCourses(0);
    }, []);

    const handleOpenCreateModal = () => {
        setEditingCourse(null);
        setCourseName("");
        setDescription("");
        setFormError(null);
        setIsModalOpen(true);
    };

    const handleOpenEditModal = (course: Course, e: React.MouseEvent) => {
        e.stopPropagation();
        e.preventDefault();
        setEditingCourse(course);
        setCourseName(course.name);
        setDescription(course.description || "");
        setFormError(null);
        setIsModalOpen(true);
    };

    const handleDeleteCourse = async (course: Course, e: React.MouseEvent) => {
        e.stopPropagation();
        e.preventDefault();
        const confirmed = window.confirm(
            `Bạn có chắc chắn muốn xóa khóa học "${course.name}" và toàn bộ tài liệu bên trong không?`
        );
        if (!confirmed) return;

        try {
            await learningService.deleteCourse(course.id);
            toast.success(`Đã xóa khóa học "${course.name}"`);
            setCourses((prev) => prev.filter((c) => c.id !== course.id));
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Xóa khóa học thất bại."));
        }
    };

    const handleSubmit = async (e: React.FormEvent) => {
        e.preventDefault();
        setFormError(null);

        if (!courseName.trim()) {
            setFormError("Vui lòng nhập tên khóa học.");
            return;
        }

        try {
            setIsSubmitting(true);
            if (editingCourse) {
                const updated = await learningService.updateCourse(editingCourse.id, {
                    name: courseName.trim(),
                    description: description.trim() || undefined,
                    version: editingCourse.version
                });
                setCourses((prev) =>
                    prev.map((c) => (c.id === updated.id ? { ...c, ...updated } : c))
                );
                toast.success("Cập nhật khóa học thành công!");
            } else {
                const created = await learningService.createCourse({
                    name: courseName.trim(),
                    description: description.trim() || undefined
                });
                setCourses((prev) => [created, ...prev]);
                toast.success("Tạo khóa học mới thành công!");
            }
            setIsModalOpen(false);
        } catch (err: unknown) {
            setFormError(getFriendlyErrorMessage(err, "Thao tác thất bại."));
        } finally {
            setIsSubmitting(false);
        }
    };

    const handleOpenSyncModal = async () => {
        setIsSyncModalOpen(true);
        setSyncError(null);
        setSyncTargetCourseId("");
        setSelectedClassMaterialIds([]);
        try {
            setIsSyncPreviewLoading(true);
            const preview = await learningService.previewClassroomSync();
            setSyncPreview(preview);
            const unsyncedIds = preview.classrooms.flatMap((c) =>
                c.materials.filter((m) => !m.alreadySynced).map((m) => m.classMaterialId)
            );
            setSelectedClassMaterialIds(unsyncedIds);
        } catch (err: unknown) {
            setSyncError(getFriendlyErrorMessage(err, "Không thể tải danh sách tài liệu từ lớp học."));
            setSyncPreview(null);
        } finally {
            setIsSyncPreviewLoading(false);
        }
    };

    const toggleSelectClassMaterial = (classMaterialId: number) => {
        setSelectedClassMaterialIds((prev) =>
            prev.includes(classMaterialId)
                ? prev.filter((id) => id !== classMaterialId)
                : [...prev, classMaterialId]
        );
    };

    const toggleSelectClassroomAll = (classId: number) => {
        const group = syncPreview?.classrooms.find((c) => c.classId === classId);
        if (!group) return;
        const unsyncedIds = group.materials
            .filter((m) => !m.alreadySynced)
            .map((m) => m.classMaterialId);
        if (unsyncedIds.length === 0) return;

        const allSelected = unsyncedIds.every((id) => selectedClassMaterialIds.includes(id));
        setSelectedClassMaterialIds((prev) =>
            allSelected
                ? prev.filter((id) => !unsyncedIds.includes(id))
                : Array.from(new Set([...prev, ...unsyncedIds]))
        );
    };

    const runClassroomSync = async (mode: "ALL" | "SELECTED") => {
        if (mode === "SELECTED" && selectedClassMaterialIds.length === 0) {
            toast.error("Vui lòng chọn ít nhất 1 tài liệu chưa đồng bộ.");
            return;
        }
        try {
            setIsSyncing(true);
            const targetCourseId = syncTargetCourseId ? Number(syncTargetCourseId) : undefined;
            const res = await learningService.syncClassroomMaterials(
                mode === "ALL"
                    ? { targetCourseId }
                    : { classMaterialIds: selectedClassMaterialIds, targetCourseId }
            );
            if (res.syncedCount > 0) {
                toast.success(
                    `Đã đồng bộ ${res.syncedCount} tài liệu mới từ ${res.classroomCount} lớp học` +
                        (res.skippedCount > 0 ? ` (bỏ qua ${res.skippedCount} đã có).` : ".")
                );
            } else {
                toast.info("Tất cả tài liệu lớp học đã được đồng bộ trước đó.");
            }
            setIsSyncModalOpen(false);
            void fetchCourses(0);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Đồng bộ tài liệu lớp học thất bại."));
        } finally {
            setIsSyncing(false);
        }
    };

    const formatFileSize = (bytes: number): string => {
        if (bytes < 1024) return `${bytes} B`;
        if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
        return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
    };

    // Filter courses locally by search term
    const filteredCourses = courses.filter((c) =>
        c.name.toLowerCase().includes(searchTerm.toLowerCase()) ||
        (c.description && c.description.toLowerCase().includes(searchTerm.toLowerCase()))
    );

    return (
        <div className="space-y-6">
            <PageHeader
                title="Tài liệu AI"
                description="Quản lý khóa học, cấu trúc chương mục và không gian học tập tích hợp AI."
                actions={
                    <>
                        <Button
                            variant="outline"
                            size="sm"
                            onClick={() => void handleOpenSyncModal()}
                            className="gap-2 whitespace-nowrap"
                        >
                            <RefreshCw className="w-4 h-4 text-primary shrink-0" />
                            <span>Đồng bộ từ lớp học</span>
                        </Button>
                        <Button
                            variant="outline"
                            size="sm"
                            onClick={() => navigate("/flashcards")}
                            className="gap-2"
                        >
                            <Layers className="w-4 h-4 text-emerald-600 shrink-0" />
                            <span>Bộ thẻ Flashcards</span>
                        </Button>
                        <Button
                            size="sm"
                            onClick={handleOpenCreateModal}
                            className="gap-2"
                        >
                            <Plus className="w-4 h-4 shrink-0" />
                            <span>Tạo khóa học mới</span>
                        </Button>
                    </>
                }
            />

            {/* Search Bar */}
            <div className="flex items-center gap-3">
                <div className="relative flex-1 max-w-md">
                    <Search className="w-4 h-4 absolute left-3 top-3 text-slate-400" />
                    <Input
                        type="text"
                        placeholder="Tìm kiếm theo tên khóa học hoặc mô tả..."
                        value={searchTerm}
                        onChange={(e) => setSearchTerm(e.target.value)}
                        className="pl-9"
                    />
                </div>
            </div>

            {/* Error Banner */}
            {error && (
                <ErrorBanner
                    title="Không thể tải khóa học"
                    message={error}
                    onRetry={() => fetchCourses(currentPage)}
                />
            )}

            {/* Loading State */}
            {isLoading ? (
                <LoadingState text="Đang tải danh sách khóa học của bạn..." />
            ) : filteredCourses.length === 0 ? (
                <EmptyState
                    icon={<BookOpen className="w-8 h-8 text-slate-400" />}
                    title={searchTerm ? "Không tìm thấy khóa học" : "Chưa có khóa học nào"}
                    description={
                        searchTerm
                            ? `Không có kết quả nào phù hợp với từ khóa "${searchTerm}".`
                            : "Bắt đầu bằng cách tạo khóa học đầu tiên để tải tài liệu và sinh bài tập AI."
                    }
                    action={
                        !searchTerm ? (
                            <Button onClick={handleOpenCreateModal} className="gap-2">
                                <Plus className="w-4 h-4 shrink-0" />
                                <span>Tạo khóa học ngay</span>
                            </Button>
                        ) : undefined
                    }
                />
            ) : (
                <>
                    <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
                        {filteredCourses.map((course) => (
                            <Card
                                key={course.id}
                                className="group hover:border-primary/40 hover:shadow-elevated transition-all flex flex-col justify-between"
                            >
                                <CardContent className="p-6">
                                    <div className="flex items-start justify-between gap-3 mb-3">
                                        <div className="w-10 h-10 rounded-lg bg-blue-50 text-primary flex items-center justify-center shrink-0 border border-blue-100">
                                            <BookOpen className="w-5 h-5" />
                                        </div>
                                        <div className="flex items-center gap-1 opacity-0 group-hover:opacity-100 transition-opacity shrink-0">
                                            <Button
                                                variant="ghost"
                                                size="sm"
                                                onClick={(e) => handleOpenEditModal(course, e)}
                                                className="h-8 w-8 p-0 text-slate-500 hover:text-slate-800"
                                                title="Chỉnh sửa khóa học"
                                            >
                                                <Edit2 className="w-3.5 h-3.5" />
                                            </Button>
                                            <Button
                                                variant="ghost"
                                                size="sm"
                                                onClick={(e) => handleDeleteCourse(course, e)}
                                                className="h-8 w-8 p-0 text-rose-500 hover:text-rose-700"
                                                title="Xóa khóa học"
                                            >
                                                <Trash2 className="w-3.5 h-3.5" />
                                            </Button>
                                        </div>
                                    </div>

                                    <Link to={`/ai-materials/${course.id}`} className="block min-w-0">
                                        <h3 className="font-semibold text-slate-900 group-hover:text-primary transition-colors text-base line-clamp-1">
                                            {course.name}
                                        </h3>
                                        <p className="text-xs text-slate-500 mt-1 line-clamp-2 min-h-[32px]">
                                            {course.description || "Chưa có mô tả cho khóa học này."}
                                        </p>
                                    </Link>

                                    <div className="mt-4 pt-4 border-t border-slate-100 flex items-center justify-between gap-2 text-xs text-slate-500">
                                        <div className="flex items-center gap-3 min-w-0 flex-wrap">
                                            <span className="inline-flex items-center gap-1 font-medium text-slate-700 whitespace-nowrap">
                                                <Layers className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                                                <span>{course.chapterCount ?? 0} chương</span>
                                            </span>
                                            <span className="inline-flex items-center gap-1 font-medium text-slate-700 whitespace-nowrap">
                                                <FileText className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                                                <span>{course.materialCount ?? 0} tài liệu</span>
                                            </span>
                                        </div>
                                        <Link
                                            to={`/ai-materials/${course.id}`}
                                            className="inline-flex items-center gap-1 font-semibold text-primary hover:text-primary-hover transition whitespace-nowrap shrink-0"
                                        >
                                            <span>Chi tiết</span>
                                            <ChevronRight className="w-3.5 h-3.5 shrink-0" />
                                        </Link>
                                    </div>
                                </CardContent>
                            </Card>
                        ))}
                    </div>

                    {totalPages > 1 && (
                        <div className="pt-4 flex justify-center">
                            <Pagination
                                currentPage={currentPage}
                                totalPages={totalPages}
                                onPageChange={(p) => fetchCourses(p)}
                            />
                        </div>
                    )}
                </>
            )}

            {/* Classroom Sync Modal */}
            <Dialog open={isSyncModalOpen} onOpenChange={setIsSyncModalOpen}>
                <DialogContent className="max-w-2xl">
                    <DialogHeader>
                        <DialogTitle className="flex items-center gap-2">
                            <RefreshCw className="w-5 h-5 text-primary shrink-0" />
                            <span>Đồng bộ tài liệu từ lớp học</span>
                        </DialogTitle>
                        <DialogDescription>
                            Đồng bộ 1 chiều từ các lớp bạn đang tham gia sang kho Tài liệu AI cá nhân để tóm tắt, chat RAG, tạo Quiz và Flashcard. Xóa ở đây sẽ không ảnh hưởng file gốc của lớp.
                        </DialogDescription>
                    </DialogHeader>

                    <div className="space-y-4">
                        {isSyncPreviewLoading ? (
                            <div className="py-10 flex items-center justify-center gap-2 text-sm text-slate-600">
                                <Loader2 className="w-5 h-5 animate-spin text-primary" />
                                <span>Đang quét tài liệu từ các lớp học của bạn...</span>
                            </div>
                        ) : syncError ? (
                            <ErrorBanner
                                title="Không thể tải tài liệu lớp học"
                                message={syncError}
                                onRetry={() => void handleOpenSyncModal()}
                            />
                        ) : !syncPreview || syncPreview.totalClassrooms === 0 ? (
                            <div className="py-8 text-center text-sm text-slate-600">
                                Bạn chưa tham gia lớp học nào đang hoạt động.
                            </div>
                        ) : (
                            <>
                                {/* Quick Sync All bar (Cách 1) */}
                                <div className="p-3.5 rounded-xl bg-blue-50/70 border border-blue-200 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                                    <div className="text-xs text-slate-700 space-y-0.5">
                                        <p className="font-semibold text-slate-900">
                                            Tìm thấy {syncPreview.totalMaterials} tài liệu trong {syncPreview.totalClassrooms} lớp học
                                        </p>
                                        <p>
                                            Còn <strong>{syncPreview.unsyncedCount}</strong> tài liệu chưa đồng bộ sang Tài liệu AI.
                                        </p>
                                    </div>
                                    <Button
                                        size="sm"
                                        disabled={isSyncing || syncPreview.unsyncedCount === 0}
                                        onClick={() => void runClassroomSync("ALL")}
                                        className="gap-1.5 text-xs whitespace-nowrap shrink-0"
                                    >
                                        <RefreshCw className={`w-3.5 h-3.5 ${isSyncing ? "animate-spin" : ""}`} />
                                        <span>Đồng bộ tất cả ({syncPreview.unsyncedCount})</span>
                                    </Button>
                                </div>

                                {/* Target course selector */}
                                <div className="space-y-1.5">
                                    <label className="text-xs font-semibold text-slate-700">
                                        Khóa học đích trong Tài liệu AI
                                    </label>
                                    <select
                                        value={syncTargetCourseId}
                                        onChange={(e) => setSyncTargetCourseId(e.target.value)}
                                        disabled={isSyncing}
                                        className="w-full text-sm rounded-lg border border-border bg-white p-2 focus:outline-none focus:ring-2 focus:ring-primary/20"
                                    >
                                        <option value="">
                                            Tự động tạo / ghép khóa học theo tên lớp học (Khuyên dùng)
                                        </option>
                                        {courses.map((c) => (
                                            <option key={c.id} value={c.id}>
                                                {c.name}
                                            </option>
                                        ))}
                                    </select>
                                </div>

                                {/* Selective checklist by classroom (Cách 2) */}
                                <div className="max-h-72 overflow-y-auto space-y-3 pr-1">
                                    {syncPreview.classrooms.map((group) => {
                                        const unsyncedIds = group.materials
                                            .filter((m) => !m.alreadySynced)
                                            .map((m) => m.classMaterialId);
                                        const allSelected =
                                            unsyncedIds.length > 0 &&
                                            unsyncedIds.every((id) => selectedClassMaterialIds.includes(id));

                                        return (
                                            <div
                                                key={group.classId}
                                                className="rounded-xl border border-border overflow-hidden bg-white"
                                            >
                                                <div className="px-3.5 py-2.5 bg-slate-50 border-b border-border flex items-center justify-between gap-2">
                                                    <div className="flex items-center gap-2 min-w-0">
                                                        <Users className="w-4 h-4 text-primary shrink-0" />
                                                        <span className="text-sm font-semibold text-slate-900 truncate">
                                                            {group.className}
                                                        </span>
                                                        <Badge variant="outline" className="text-[10px] whitespace-nowrap">
                                                            {group.totalCount} tệp
                                                        </Badge>
                                                        {group.unsyncedCount > 0 && (
                                                            <Badge variant="info" className="text-[10px] whitespace-nowrap">
                                                                {group.unsyncedCount} mới
                                                            </Badge>
                                                        )}
                                                    </div>
                                                    {unsyncedIds.length > 0 && (
                                                        <button
                                                            type="button"
                                                            onClick={() => toggleSelectClassroomAll(group.classId)}
                                                            disabled={isSyncing}
                                                            className="text-xs font-medium text-primary hover:underline whitespace-nowrap shrink-0"
                                                        >
                                                            {allSelected ? "Bỏ chọn lớp" : "Chọn tất cả mới"}
                                                        </button>
                                                    )}
                                                </div>

                                                {group.materials.length === 0 ? (
                                                    <p className="px-3.5 py-3 text-xs text-slate-500">
                                                        Lớp này chưa có tài liệu nào.
                                                    </p>
                                                ) : (
                                                    <div className="divide-y divide-slate-100">
                                                        {group.materials.map((item) => {
                                                            const checked = selectedClassMaterialIds.includes(
                                                                item.classMaterialId
                                                            );
                                                            return (
                                                                <label
                                                                    key={item.classMaterialId}
                                                                    className={`px-3.5 py-2.5 flex items-center gap-3 text-xs transition-colors ${
                                                                        item.alreadySynced
                                                                            ? "bg-slate-50/60 text-slate-500 cursor-default"
                                                                            : "hover:bg-slate-50 cursor-pointer"
                                                                    }`}
                                                                >
                                                                    <input
                                                                        type="checkbox"
                                                                        disabled={item.alreadySynced || isSyncing}
                                                                        checked={item.alreadySynced || checked}
                                                                        onChange={() =>
                                                                            toggleSelectClassMaterial(item.classMaterialId)
                                                                        }
                                                                        className="h-4 w-4 rounded border-slate-300 text-primary focus:ring-primary shrink-0"
                                                                    />
                                                                    <FileText className="w-4 h-4 text-slate-400 shrink-0" />
                                                                    <div className="min-w-0 flex-1">
                                                                        <p className="font-medium text-slate-800 truncate">
                                                                            {item.fileName}
                                                                        </p>
                                                                        <p className="text-[11px] text-slate-500">
                                                                            {formatFileSize(item.sizeBytes)}
                                                                            {item.uploaderName
                                                                                ? ` • ${item.uploaderName}`
                                                                                : ""}
                                                                        </p>
                                                                    </div>
                                                                    {item.alreadySynced ? (
                                                                        <Badge
                                                                            variant="success"
                                                                            className="text-[10px] whitespace-nowrap shrink-0"
                                                                            icon={<CheckCircle2 className="w-3 h-3 shrink-0" />}
                                                                        >
                                                                            Đã đồng bộ
                                                                        </Badge>
                                                                    ) : (
                                                                        <Badge
                                                                            variant="info"
                                                                            className="text-[10px] whitespace-nowrap shrink-0"
                                                                        >
                                                                            Mới
                                                                        </Badge>
                                                                    )}
                                                                </label>
                                                            );
                                                        })}
                                                    </div>
                                                )}
                                            </div>
                                        );
                                    })}
                                </div>
                            </>
                        )}
                    </div>

                    <DialogFooter>
                        <Button
                            type="button"
                            variant="outline"
                            onClick={() => setIsSyncModalOpen(false)}
                            disabled={isSyncing}
                        >
                            Đóng
                        </Button>
                        <Button
                            type="button"
                            disabled={isSyncing || selectedClassMaterialIds.length === 0}
                            onClick={() => void runClassroomSync("SELECTED")}
                            className="gap-1.5"
                        >
                            {isSyncing && <Loader2 className="w-4 h-4 animate-spin" />}
                            <span>Đồng bộ đã chọn ({selectedClassMaterialIds.length})</span>
                        </Button>
                    </DialogFooter>
                </DialogContent>
            </Dialog>

            {/* Create / Edit Modal */}
            {isModalOpen && (
                <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 backdrop-blur-sm p-4 animate-in fade-in">
                    <div className="w-full max-w-md bg-white rounded-2xl shadow-elevated border border-slate-200 overflow-hidden">
                        <div className="p-6 border-b border-slate-100 flex items-center justify-between gap-3">
                            <h2 className="text-lg font-bold text-slate-900 min-w-0 flex-1">
                                {editingCourse ? "Cập nhật khóa học" : "Tạo khóa học mới"}
                            </h2>
                            <Button
                                variant="ghost"
                                size="sm"
                                onClick={() => setIsModalOpen(false)}
                                className="h-8 w-8 p-0 shrink-0"
                            >
                                <X className="w-4 h-4" />
                            </Button>
                        </div>

                        <form onSubmit={handleSubmit} className="p-6 space-y-4">
                            {formError && (
                                <div className="p-3 bg-rose-50 border border-rose-200 rounded-lg text-xs text-rose-700">
                                    {formError}
                                </div>
                            )}

                            <div>
                                <label className="block text-xs font-semibold uppercase text-slate-600 mb-1.5">
                                    Tên khóa học <span className="text-rose-500">*</span>
                                </label>
                                <Input
                                    type="text"
                                    placeholder="Ví dụ: Mạng máy tính, An toàn hệ điều hành..."
                                    value={courseName}
                                    onChange={(e) => setCourseName(e.target.value)}
                                    required
                                    autoFocus
                                />
                            </div>

                            <div>
                                <label className="block text-xs font-semibold uppercase text-slate-600 mb-1.5">
                                    Mô tả ngắn gọn
                                </label>
                                <textarea
                                    className="w-full rounded-md border border-slate-200 bg-white px-3 py-2 text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none focus:ring-2 focus:ring-primary focus:border-primary min-h-[90px]"
                                    placeholder="Nội dung chính, mục tiêu hoặc ghi chú của khóa học..."
                                    value={description}
                                    onChange={(e) => setDescription(e.target.value)}
                                />
                            </div>

                            <div className="pt-2 flex items-center justify-end gap-3">
                                <Button
                                    type="button"
                                    variant="outline"
                                    onClick={() => setIsModalOpen(false)}
                                    disabled={isSubmitting}
                                >
                                    Hủy
                                </Button>
                                <Button type="submit" isLoading={isSubmitting}>
                                    {editingCourse ? "Lưu thay đổi" : "Tạo khóa học"}
                                </Button>
                            </div>
                        </form>
                    </div>
                </div>
            )}
        </div>
    );
};

export default CoursesPage;
