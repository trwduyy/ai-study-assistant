import React, { useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import {
    ClipboardList,
    Clock,
    Search,
    ArrowRight,
    CheckCircle2,
    AlertCircle,
    FileQuestion,
    SlidersHorizontal,
    BookOpen
} from "lucide-react";
import { classroomService } from "../services/classroomService";
import { assignmentService } from "../services/assignmentService";
import { AssignmentSummary } from "../types";
import { useAuth } from "../contexts/AuthContext";
import { Input } from "../components/ui/input";
import { Badge } from "../components/ui/badge";
import { LoadingState } from "../components/common/LoadingState";
import { ErrorBanner } from "../components/common/ErrorBanner";
import { EmptyState } from "../components/common/EmptyState";
import { PageHeader } from "../components/common/PageHeader";
import { formatDateTime } from "../utils/dateFormat";
import { getFriendlyErrorMessage } from "../utils/errorMessages";
import { cn } from "../lib/utils";

interface EnrichedAssignment extends AssignmentSummary {
    className: string;
}

type StatusFilter = "ALL" | "OPEN" | "OVERDUE" | "SUBMITTED" | "NOT_SUBMITTED";

const CLASS_BADGE_PALETTES = [
    "bg-indigo-50 text-indigo-700 border-indigo-200/80",
    "bg-violet-50 text-violet-700 border-violet-200/80",
    "bg-fuchsia-50 text-fuchsia-700 border-fuchsia-200/80",
    "bg-sky-50 text-sky-700 border-sky-200/80",
    "bg-cyan-50 text-cyan-700 border-cyan-200/80",
    "bg-emerald-50 text-emerald-700 border-emerald-200/80",
    "bg-amber-50 text-amber-700 border-amber-200/80",
    "bg-pink-50 text-pink-700 border-pink-200/80"
];

function getClassBadgeStyle(className: string): string {
    let hash = 0;
    for (let i = 0; i < className.length; i += 1) {
        hash = (hash * 31 + className.charCodeAt(i)) >>> 0;
    }
    return CLASS_BADGE_PALETTES[hash % CLASS_BADGE_PALETTES.length];
}

function isSubmittedOrGraded(status?: AssignmentSummary["mySubmissionStatus"]): boolean {
    return status === "SUBMITTED" || status === "GRADED" || status === "RETURNED";
}

function getSubmissionLabel(status?: AssignmentSummary["mySubmissionStatus"]): {
    label: string;
    variant: "success" | "secondary" | "warning" | "outline";
    className: string;
} {
    switch (status) {
        case "GRADED":
        case "RETURNED":
            return {
                label: "Đã chấm",
                variant: "success",
                className: "bg-emerald-100 text-emerald-800 border-emerald-200"
            };
        case "SUBMITTED":
            return {
                label: "Đã nộp",
                variant: "secondary",
                className: "bg-sky-100 text-sky-800 border-sky-200"
            };
        case "REOPENED":
            return {
                label: "Được mở lại nộp",
                variant: "warning",
                className: "bg-amber-100 text-amber-800 border-amber-200"
            };
        default:
            return {
                label: "Chưa nộp",
                variant: "outline",
                className: "bg-orange-50 text-orange-700 border-orange-200"
            };
    }
}

export const AssignmentsListPage: React.FC = () => {
    const navigate = useNavigate();
    const { user } = useAuth();
    const isTeacher = user?.role === "TEACHER" || user?.role === "ADMIN";

    const [assignments, setAssignments] = useState<EnrichedAssignment[]>([]);
    const [isLoading, setIsLoading] = useState<boolean>(true);
    const [error, setError] = useState<string | null>(null);
    const [searchQuery, setSearchQuery] = useState<string>("");
    const [statusFilter, setStatusFilter] = useState<StatusFilter>("ALL");
    const [classFilter, setClassFilter] = useState<string>("ALL");

    const fetchAllClassAssignments = async () => {
        try {
            setIsLoading(true);
            const classesRes = await classroomService.getMyClassrooms({ page: 0, size: 50 });
            const classes = classesRes.items || [];

            const assignmentPromises = classes.map(async (cls) => {
                try {
                    const res = await assignmentService.getAssignments(cls.id, 0, 50);
                    return res.items.map((a) => ({
                        ...a,
                        className: cls.name
                    }));
                } catch {
                    return [];
                }
            });

            const results = await Promise.all(assignmentPromises);
            const flattened = results.flat();
            flattened.sort((a, b) => new Date(a.dueAt).getTime() - new Date(b.dueAt).getTime());
            setAssignments(flattened);
            setError(null);
        } catch (err: unknown) {
            setError(getFriendlyErrorMessage(err, "Không thể tải danh sách bài tập."));
        } finally {
            setIsLoading(false);
        }
    };

    useEffect(() => {
        void fetchAllClassAssignments();
    }, []);

    const nowMs = Date.now();

    const classOptions = useMemo(() => {
        const names = Array.from(new Set(assignments.map((a) => a.className)));
        names.sort((a, b) => a.localeCompare(b, "vi"));
        return names;
    }, [assignments]);

    const counts = useMemo(() => {
        let open = 0;
        let overdue = 0;
        let submitted = 0;
        let notSubmitted = 0;

        for (const a of assignments) {
            const isOverdue = nowMs > new Date(a.dueAt).getTime();
            if (isOverdue) {
                overdue += 1;
            } else {
                open += 1;
            }
            if (isSubmittedOrGraded(a.mySubmissionStatus)) {
                submitted += 1;
            } else {
                notSubmitted += 1;
            }
        }

        return {
            all: assignments.length,
            open,
            overdue,
            submitted,
            notSubmitted
        };
    }, [assignments, nowMs]);

    const filtered = useMemo(() => {
        const q = searchQuery.trim().toLowerCase();
        return assignments.filter((a) => {
            if (classFilter !== "ALL" && a.className !== classFilter) {
                return false;
            }
            if (q && !a.title.toLowerCase().includes(q) && !a.className.toLowerCase().includes(q)) {
                return false;
            }
            const isOverdue = nowMs > new Date(a.dueAt).getTime();
            switch (statusFilter) {
                case "OPEN":
                    return !isOverdue;
                case "OVERDUE":
                    return isOverdue;
                case "SUBMITTED":
                    return isSubmittedOrGraded(a.mySubmissionStatus);
                case "NOT_SUBMITTED":
                    return !isSubmittedOrGraded(a.mySubmissionStatus);
                default:
                    return true;
            }
        });
    }, [assignments, classFilter, nowMs, searchQuery, statusFilter]);

    const filterTabs: Array<{
        key: StatusFilter;
        label: string;
        count: number;
        activeClass: string;
        idleDot: string;
    }> = isTeacher
        ? [
              {
                  key: "ALL",
                  label: "Tất cả",
                  count: counts.all,
                  activeClass: "bg-gradient-to-r from-teal-500 to-cyan-500 text-white border-transparent shadow-sm shadow-teal-500/20",
                  idleDot: "bg-teal-400"
              },
              {
                  key: "OPEN",
                  label: "Còn hạn",
                  count: counts.open,
                  activeClass: "bg-gradient-to-r from-sky-500 to-blue-500 text-white border-transparent shadow-sm shadow-sky-500/20",
                  idleDot: "bg-sky-400"
              },
              {
                  key: "OVERDUE",
                  label: "Đã quá hạn",
                  count: counts.overdue,
                  activeClass: "bg-gradient-to-r from-rose-500 to-pink-500 text-white border-transparent shadow-sm shadow-rose-500/20",
                  idleDot: "bg-rose-400"
              }
          ]
        : [
              {
                  key: "ALL",
                  label: "Tất cả",
                  count: counts.all,
                  activeClass: "bg-gradient-to-r from-teal-500 to-cyan-500 text-white border-transparent shadow-sm shadow-teal-500/20",
                  idleDot: "bg-teal-400"
              },
              {
                  key: "NOT_SUBMITTED",
                  label: "Chưa nộp",
                  count: counts.notSubmitted,
                  activeClass: "bg-gradient-to-r from-amber-500 to-orange-500 text-white border-transparent shadow-sm shadow-amber-500/20",
                  idleDot: "bg-amber-400"
              },
              {
                  key: "SUBMITTED",
                  label: "Đã nộp",
                  count: counts.submitted,
                  activeClass: "bg-gradient-to-r from-emerald-500 to-teal-500 text-white border-transparent shadow-sm shadow-emerald-500/20",
                  idleDot: "bg-emerald-400"
              },
              {
                  key: "OPEN",
                  label: "Còn hạn",
                  count: counts.open,
                  activeClass: "bg-gradient-to-r from-sky-500 to-blue-500 text-white border-transparent shadow-sm shadow-sky-500/20",
                  idleDot: "bg-sky-400"
              },
              {
                  key: "OVERDUE",
                  label: "Đã quá hạn",
                  count: counts.overdue,
                  activeClass: "bg-gradient-to-r from-rose-500 to-pink-500 text-white border-transparent shadow-sm shadow-rose-500/20",
                  idleDot: "bg-rose-400"
              }
          ];

    return (
        <div className="space-y-5">
            <PageHeader
                title="Bài tập"
                description="Giao bài linh hoạt theo hạn nộp — không đếm giờ làm bài và có thể cho phép nộp muộn."
            />

            {/* Toolbar: Search + Class filter + Status tabs */}
            <div className="space-y-3">
                <div className="flex flex-col sm:flex-row sm:items-center gap-3">
                    <div className="relative w-full sm:w-80">
                        <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-teal-500" />
                        <Input
                            value={searchQuery}
                            onChange={(e) => setSearchQuery(e.target.value)}
                            placeholder="Tìm theo tên bài tập hoặc tên lớp..."
                            className="pl-9 text-sm bg-white border-slate-200 focus-visible:ring-teal-500/30"
                        />
                    </div>

                    {classOptions.length > 1 && (
                        <div className="relative flex items-center w-full sm:w-64">
                            <SlidersHorizontal className="w-4 h-4 absolute left-3 text-indigo-500 pointer-events-none" />
                            <select
                                value={classFilter}
                                onChange={(e) => setClassFilter(e.target.value)}
                                aria-label="Lọc theo lớp học"
                                className="w-full h-10 pl-9 pr-3 text-sm rounded-lg border border-slate-200 bg-white text-slate-700 focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-400 transition-colors"
                            >
                                <option value="ALL">Tất cả lớp học</option>
                                {classOptions.map((name) => (
                                    <option key={name} value={name}>
                                        {name}
                                    </option>
                                ))}
                            </select>
                        </div>
                    )}
                </div>

                {!isLoading && !error && assignments.length > 0 && (
                    <div className="flex flex-wrap items-center gap-2">
                        {filterTabs.map((tab) => {
                            const active = statusFilter === tab.key;
                            return (
                                <button
                                    key={tab.key}
                                    type="button"
                                    onClick={() => setStatusFilter(tab.key)}
                                    className={cn(
                                        "inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-medium border transition-all",
                                        active
                                            ? tab.activeClass
                                            : "bg-white text-slate-600 border-slate-200 hover:bg-slate-50 hover:text-slate-900"
                                    )}
                                >
                                    {!active && (
                                        <span className={cn("w-2 h-2 rounded-full", tab.idleDot)} />
                                    )}
                                    <span>{tab.label}</span>
                                    <span
                                        className={cn(
                                            "px-1.5 py-0.5 rounded-full text-[11px] leading-none font-semibold",
                                            active
                                                ? "bg-white/25 text-white"
                                                : "bg-slate-100 text-slate-600"
                                        )}
                                    >
                                        {tab.count}
                                    </span>
                                </button>
                            );
                        })}
                    </div>
                )}
            </div>

            {/* Horizontal Row List */}
            {isLoading ? (
                <LoadingState label="Đang tổng hợp danh sách bài tập..." />
            ) : error ? (
                <ErrorBanner
                    title="Lỗi tải bài tập"
                    message={error}
                    onRetry={fetchAllClassAssignments}
                />
            ) : filtered.length === 0 ? (
                <EmptyState
                    icon={<ClipboardList className="w-12 h-12 text-teal-300" />}
                    title={
                        searchQuery || statusFilter !== "ALL" || classFilter !== "ALL"
                            ? "Không tìm thấy bài tập nào"
                            : "Chưa có bài tập nào"
                    }
                    description={
                        searchQuery || statusFilter !== "ALL" || classFilter !== "ALL"
                            ? "Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc để xem các bài tập khác."
                            : "Các bài tập được giao trong các lớp học của bạn sẽ hiển thị tại đây."
                    }
                />
            ) : (
                <div className="bg-white rounded-2xl border border-slate-200/90 shadow-sm overflow-hidden">
                    {/* Colorful Gradient Table Header (desktop) */}
                    <div className="hidden lg:grid lg:grid-cols-[minmax(0,2.2fr)_minmax(0,1.25fr)_minmax(170px,1.05fr)_95px_minmax(175px,1.1fr)_130px] gap-4 px-5 py-3.5 bg-gradient-to-r from-teal-50/90 via-sky-50/70 to-indigo-50/80 border-b border-slate-200 text-xs font-bold text-slate-600 uppercase tracking-wide">
                        <span>Bài tập</span>
                        <span>Lớp học</span>
                        <span>Hạn nộp</span>
                        <span className="text-center">Điểm</span>
                        <span>Trạng thái</span>
                        <span className="text-right">Thao tác</span>
                    </div>

                    {/* Rows */}
                    <ul className="divide-y divide-slate-100" role="list">
                        {filtered.map((assign) => {
                            const dueDate = new Date(assign.dueAt);
                            const isOverdue = nowMs > dueDate.getTime();
                            const isQuiz = assign.assignmentType === "QUIZ";
                            const submissionInfo = getSubmissionLabel(assign.mySubmissionStatus);
                            const isGraded =
                                assign.mySubmissionStatus === "GRADED" ||
                                assign.mySubmissionStatus === "RETURNED";
                            const isSubmitted = assign.mySubmissionStatus === "SUBMITTED";
                            const isReopened = assign.mySubmissionStatus === "REOPENED";

                            const rowAccent =
                                isGraded && !isTeacher
                                    ? "border-l-emerald-500 hover:bg-emerald-50/40"
                                    : isSubmitted && !isTeacher
                                    ? "border-l-sky-500 hover:bg-sky-50/40"
                                    : isReopened && !isTeacher
                                    ? "border-l-amber-500 hover:bg-amber-50/40"
                                    : isOverdue
                                    ? "border-l-rose-500 hover:bg-rose-50/40"
                                    : "border-l-teal-500 hover:bg-teal-50/40";

                            const iconBg =
                                isGraded && !isTeacher
                                    ? "from-emerald-400 to-teal-500 shadow-emerald-500/25"
                                    : isSubmitted && !isTeacher
                                    ? "from-sky-400 to-blue-500 shadow-sky-500/25"
                                    : isReopened && !isTeacher
                                    ? "from-amber-400 to-orange-500 shadow-amber-500/25"
                                    : isOverdue
                                    ? "from-rose-400 to-pink-500 shadow-rose-500/25"
                                    : isQuiz
                                    ? "from-violet-500 to-indigo-500 shadow-violet-500/25"
                                    : "from-teal-400 to-cyan-500 shadow-teal-500/25";

                            const classBadgeClass = getClassBadgeStyle(assign.className);

                            return (
                                <li
                                    key={assign.id}
                                    onClick={() => navigate(`/assignments/${assign.id}`)}
                                    className={cn(
                                        "group border-l-4 px-4 sm:px-5 py-3.5 sm:py-4 transition-colors cursor-pointer",
                                        rowAccent
                                    )}
                                >
                                    <div className="flex flex-col gap-3 lg:grid lg:grid-cols-[minmax(0,2.2fr)_minmax(0,1.25fr)_minmax(170px,1.05fr)_95px_minmax(175px,1.1fr)_130px] lg:items-center lg:gap-4">
                                        {/* Title & icon */}
                                        <div className="flex items-start lg:items-center gap-3 min-w-0">
                                            <div
                                                className={cn(
                                                    "w-10 h-10 rounded-xl bg-gradient-to-br text-white flex items-center justify-center shrink-0 shadow-sm",
                                                    iconBg
                                                )}
                                            >
                                                {isGraded && !isTeacher ? (
                                                    <CheckCircle2 className="w-4 h-4" />
                                                ) : isQuiz ? (
                                                    <FileQuestion className="w-4 h-4" />
                                                ) : isOverdue ? (
                                                    <AlertCircle className="w-4 h-4" />
                                                ) : (
                                                    <ClipboardList className="w-4 h-4" />
                                                )}
                                            </div>
                                            <div className="min-w-0 flex-1">
                                                <h3 className="font-semibold text-sm text-slate-900 group-hover:text-teal-700 transition-colors truncate">
                                                    {assign.title}
                                                </h3>
                                                <div className="flex flex-wrap items-center gap-1.5 mt-1 text-xs text-slate-500">
                                                    <span
                                                        className={cn(
                                                            "lg:hidden inline-flex items-center gap-1 px-2 py-0.5 rounded-full border text-[11px] font-medium truncate max-w-[200px]",
                                                            classBadgeClass
                                                        )}
                                                    >
                                                        <BookOpen className="w-3 h-3 shrink-0" />
                                                        <span className="truncate">{assign.className}</span>
                                                    </span>
                                                    {isQuiz ? (
                                                        <span className="inline-flex items-center px-2 py-0.5 rounded-full bg-violet-100 text-violet-700 text-[11px] font-semibold">
                                                            Trắc nghiệm
                                                        </span>
                                                    ) : (
                                                        <span className="inline-flex items-center px-2 py-0.5 rounded-full bg-slate-100 text-slate-600 text-[11px] font-medium">
                                                            Tự luận
                                                        </span>
                                                    )}
                                                </div>
                                            </div>
                                        </div>

                                        {/* Class (desktop) */}
                                        <div className="hidden lg:flex items-center min-w-0">
                                            <span
                                                className={cn(
                                                    "inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full border text-xs font-medium max-w-full truncate",
                                                    classBadgeClass
                                                )}
                                                title={assign.className}
                                            >
                                                <BookOpen className="w-3 h-3 shrink-0 opacity-80" />
                                                <span className="truncate">{assign.className}</span>
                                            </span>
                                        </div>

                                        {/* Due date */}
                                        <div className="flex items-center gap-1.5 text-xs min-w-0">
                                            <span
                                                className={cn(
                                                    "inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg font-medium truncate",
                                                    isOverdue
                                                        ? "bg-rose-50 text-rose-700 border border-rose-200/70"
                                                        : "bg-slate-50 text-slate-700 border border-slate-200/70"
                                                )}
                                            >
                                                <Clock
                                                    className={cn(
                                                        "w-3.5 h-3.5 shrink-0",
                                                        isOverdue ? "text-rose-500" : "text-teal-500"
                                                    )}
                                                />
                                                <span className="truncate">{formatDateTime(dueDate)}</span>
                                            </span>
                                            <span className="lg:hidden inline-flex items-center px-2 py-0.5 rounded-full bg-indigo-50 text-indigo-700 border border-indigo-200/70 text-[11px] font-semibold whitespace-nowrap">
                                                {assign.maxScore} điểm
                                            </span>
                                        </div>

                                        {/* Max score (desktop) */}
                                        <div className="hidden lg:flex items-center justify-center">
                                            <span className="inline-flex items-center px-2.5 py-1 rounded-full bg-indigo-50 text-indigo-700 border border-indigo-200/70 text-xs font-bold whitespace-nowrap">
                                                {assign.maxScore} điểm
                                            </span>
                                        </div>

                                        {/* Status badges */}
                                        <div className="flex flex-wrap items-center gap-1.5">
                                            <Badge
                                                variant={isOverdue ? "danger" : "secondary"}
                                                className={cn(
                                                    "text-[11px] font-semibold shrink-0",
                                                    isOverdue
                                                        ? "bg-rose-100 text-rose-700 border-rose-200"
                                                        : "bg-teal-100 text-teal-800 border-teal-200"
                                                )}
                                            >
                                                {isOverdue ? "Đã quá hạn" : "Còn hạn"}
                                            </Badge>
                                            {!isTeacher && (
                                                <Badge
                                                    variant={submissionInfo.variant}
                                                    className={cn(
                                                        "text-[11px] font-semibold shrink-0",
                                                        submissionInfo.className
                                                    )}
                                                >
                                                    {submissionInfo.label}
                                                </Badge>
                                            )}
                                        </div>

                                        {/* Action */}
                                        <div className="flex items-center justify-end pt-1 lg:pt-0 border-t border-slate-100 lg:border-t-0">
                                            <button
                                                type="button"
                                                onClick={(e) => {
                                                    e.stopPropagation();
                                                    navigate(`/assignments/${assign.id}`);
                                                }}
                                                className="inline-flex items-center gap-1.5 h-8 px-3 rounded-lg text-xs font-semibold bg-teal-50 text-teal-700 border border-teal-200/80 hover:bg-teal-600 hover:text-white hover:border-teal-600 transition-all shrink-0"
                                            >
                                                <span>{isTeacher ? "Xem bài nộp" : "Chi tiết"}</span>
                                                <ArrowRight className="w-3.5 h-3.5 shrink-0 transition-transform group-hover:translate-x-0.5" />
                                            </button>
                                        </div>
                                    </div>
                                </li>
                            );
                        })}
                    </ul>
                </div>
            )}
        </div>
    );
};

export default AssignmentsListPage;
