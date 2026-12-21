import React, { useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import {
    FileText,
    Clock,
    Search,
    BookOpen,
    ArrowRight,
    BarChart3,
    Calendar,
    SlidersHorizontal,
    FileQuestion,
    Play,
    Lock,
    Timer,
    CheckCircle2,
    Eye
} from "lucide-react";
import { classroomService } from "../services/classroomService";
import { testService } from "../services/testService";
import { ClassTest } from "../types";
import { useAuth } from "../contexts/AuthContext";
import { Input } from "../components/ui/input";
import { Badge } from "../components/ui/badge";
import { LoadingState } from "../components/common/LoadingState";
import { ErrorBanner } from "../components/common/ErrorBanner";
import { EmptyState } from "../components/common/EmptyState";
import { PageHeader } from "../components/common/PageHeader";
import { QuizPreviewModal } from "../components/quiz/QuizPreviewModal";
import { formatDateTime } from "../utils/dateFormat";
import { getFriendlyErrorMessage } from "../utils/errorMessages";
import { cn } from "../lib/utils";

interface EnrichedTest extends ClassTest {
    className: string;
}

type TestStatusFilter = "ALL" | "OPEN" | "UPCOMING" | "ENDED";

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

export const TestsListPage: React.FC = () => {
    const navigate = useNavigate();
    const { user } = useAuth();
    const isTeacher = user?.role === "TEACHER" || user?.role === "ADMIN";

    const [tests, setTests] = useState<EnrichedTest[]>([]);
    const [isLoading, setIsLoading] = useState<boolean>(true);
    const [error, setError] = useState<string | null>(null);
    const [searchQuery, setSearchQuery] = useState<string>("");
    const [statusFilter, setStatusFilter] = useState<TestStatusFilter>("ALL");
    const [classFilter, setClassFilter] = useState<string>("ALL");
    const [previewQuiz, setPreviewQuiz] = useState<{ id: number; title: string } | null>(null);

    const fetchAllClassTests = async () => {
        try {
            setIsLoading(true);
            const classesRes = await classroomService.getMyClassrooms({ page: 0, size: 50 });
            const classes = classesRes.items || [];

            const testPromises = classes.map(async (cls) => {
                try {
                    const res = await testService.getTests(cls.id, 0, 50);
                    return res.items.map((t) => ({
                        ...t,
                        className: cls.name
                    }));
                } catch {
                    return [];
                }
            });

            const results = await Promise.all(testPromises);
            const flattened = results.flat();
            flattened.sort((a, b) => new Date(b.startAt).getTime() - new Date(a.startAt).getTime());
            setTests(flattened);
            setError(null);
        } catch (err: unknown) {
            setError(getFriendlyErrorMessage(err, "Không thể tải danh sách bài kiểm tra."));
        } finally {
            setIsLoading(false);
        }
    };

    useEffect(() => {
        void fetchAllClassTests();
    }, []);

    const nowMs = Date.now();

    const classOptions = useMemo(() => {
        const names = Array.from(new Set(tests.map((t) => t.className)));
        names.sort((a, b) => a.localeCompare(b, "vi"));
        return names;
    }, [tests]);

    const getTestPhase = (t: EnrichedTest): Exclude<TestStatusFilter, "ALL"> => {
        const startMs = new Date(t.startAt).getTime();
        const endMs = new Date(t.endAt).getTime();
        if (nowMs >= startMs && nowMs <= endMs) return "OPEN";
        if (nowMs < startMs) return "UPCOMING";
        return "ENDED";
    };

    const counts = useMemo(() => {
        let open = 0;
        let upcoming = 0;
        let ended = 0;
        for (const t of tests) {
            const phase = getTestPhase(t);
            if (phase === "OPEN") open += 1;
            else if (phase === "UPCOMING") upcoming += 1;
            else ended += 1;
        }
        return { all: tests.length, open, upcoming, ended };
    }, [tests, nowMs]);

    const filtered = useMemo(() => {
        const q = searchQuery.trim().toLowerCase();
        return tests.filter((t) => {
            if (classFilter !== "ALL" && t.className !== classFilter) {
                return false;
            }
            if (q && !t.title.toLowerCase().includes(q) && !t.className.toLowerCase().includes(q)) {
                return false;
            }
            if (statusFilter !== "ALL" && getTestPhase(t) !== statusFilter) {
                return false;
            }
            return true;
        });
    }, [tests, classFilter, searchQuery, statusFilter, nowMs]);

    const filterTabs: Array<{
        key: TestStatusFilter;
        label: string;
        count: number;
        activeClass: string;
        idleDot: string;
    }> = [
        {
            key: "ALL",
            label: "Tất cả",
            count: counts.all,
            activeClass: "bg-gradient-to-r from-teal-500 to-cyan-500 text-white border-transparent shadow-sm shadow-teal-500/20",
            idleDot: "bg-teal-400"
        },
        {
            key: "OPEN",
            label: "Đang mở",
            count: counts.open,
            activeClass: "bg-gradient-to-r from-emerald-500 to-teal-500 text-white border-transparent shadow-sm shadow-emerald-500/20",
            idleDot: "bg-emerald-400"
        },
        {
            key: "UPCOMING",
            label: "Sắp mở",
            count: counts.upcoming,
            activeClass: "bg-gradient-to-r from-amber-500 to-orange-500 text-white border-transparent shadow-sm shadow-amber-500/20",
            idleDot: "bg-amber-400"
        },
        {
            key: "ENDED",
            label: "Đã kết thúc",
            count: counts.ended,
            activeClass: "bg-gradient-to-r from-slate-500 to-slate-600 text-white border-transparent shadow-sm",
            idleDot: "bg-slate-400"
        }
    ];

    const handleRowClick = (
        test: EnrichedTest,
        phase: Exclude<TestStatusFilter, "ALL">,
        isOutOfAttempts: boolean
    ) => {
        if (isTeacher) {
            navigate(`/tests/${test.id}/results`);
            return;
        }
        if (test.testType === "ESSAY" && test.assignmentId) {
            navigate(`/assignments/${test.assignmentId}`);
            return;
        }
        if (isOutOfAttempts) {
            return;
        }
        if (phase === "OPEN") {
            navigate(`/tests/${test.id}/take`);
        }
    };

    return (
        <div className="space-y-5">
            <PageHeader
                title="Bài kiểm tra"
                description="Kiểm tra định thời bắt buộc khung giờ mở/đóng, giới hạn phút làm bài, không nhận nộp muộn và hỗ trợ trộn câu hỏi."
            />

            {/* Toolbar: Search + Class filter + Status tabs */}
            <div className="space-y-3">
                <div className="flex flex-col sm:flex-row sm:items-center gap-3">
                    <div className="relative w-full sm:w-80">
                        <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-teal-500" />
                        <Input
                            value={searchQuery}
                            onChange={(e) => setSearchQuery(e.target.value)}
                            placeholder="Tìm theo tên bài kiểm tra, tên lớp..."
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

                {!isLoading && !error && tests.length > 0 && (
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
                <LoadingState label="Đang tải danh sách bài kiểm tra..." />
            ) : error ? (
                <ErrorBanner
                    title="Lỗi tải bài kiểm tra"
                    message={error}
                    onRetry={fetchAllClassTests}
                />
            ) : filtered.length === 0 ? (
                <EmptyState
                    icon={<FileText className="w-12 h-12 text-teal-300" />}
                    title={
                        searchQuery || statusFilter !== "ALL" || classFilter !== "ALL"
                            ? "Không tìm thấy bài kiểm tra nào"
                            : "Chưa có bài kiểm tra nào"
                    }
                    description={
                        searchQuery || statusFilter !== "ALL" || classFilter !== "ALL"
                            ? "Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc để xem các bài kiểm tra khác."
                            : "Các bài kiểm tra định thời được tạo trong lớp học sẽ xuất hiện tại đây."
                    }
                />
            ) : (
                <div className="bg-white rounded-2xl border border-slate-200/90 shadow-sm overflow-hidden">
                    {/* Colorful Gradient Table Header (desktop) */}
                    <div className="hidden lg:grid lg:grid-cols-[minmax(0,2fr)_minmax(0,1.15fr)_minmax(200px,1.35fr)_110px_115px_150px] gap-4 px-5 py-3.5 bg-gradient-to-r from-teal-50/90 via-sky-50/70 to-indigo-50/80 border-b border-slate-200 text-xs font-bold text-slate-600 uppercase tracking-wide">
                        <span>Bài kiểm tra</span>
                        <span>Lớp học</span>
                        <span>Thời gian mở / đóng</span>
                        <span className="text-center">Thời lượng</span>
                        <span>Trạng thái</span>
                        <span className="text-right">Thao tác</span>
                    </div>

                    {/* Rows */}
                    <ul className="divide-y divide-slate-100" role="list">
                        {filtered.map((test) => {
                            const start = new Date(test.startAt);
                            const end = new Date(test.endAt);
                            const phase = getTestPhase(test);
                            const isOpening = phase === "OPEN";
                            const isUpcoming = phase === "UPCOMING";
                            const isEssay = test.testType === "ESSAY";
                            const attemptsUsed = test.myAttemptsUsed ?? 0;
                            const isOutOfAttempts = !isTeacher && !isEssay && attemptsUsed >= test.maxAttempts;
                            const classBadgeClass = getClassBadgeStyle(test.className);
                            const isClickable =
                                isTeacher || (isEssay && Boolean(test.assignmentId)) || (isOpening && !isOutOfAttempts);

                            const rowAccent = isOutOfAttempts
                                ? "border-l-slate-300 hover:bg-slate-50/70"
                                : isOpening
                                ? "border-l-emerald-500 hover:bg-emerald-50/40"
                                : isUpcoming
                                ? "border-l-amber-500 hover:bg-amber-50/40"
                                : "border-l-slate-300 hover:bg-slate-50/80";

                            const iconBg = isOutOfAttempts
                                ? "from-slate-400 to-slate-500 shadow-slate-400/20"
                                : isOpening
                                ? "from-emerald-400 to-teal-500 shadow-emerald-500/25"
                                : isUpcoming
                                ? "from-amber-400 to-orange-500 shadow-amber-500/25"
                                : "from-slate-400 to-slate-500 shadow-slate-400/20";

                            return (
                                <li
                                    key={test.id}
                                    onClick={() => handleRowClick(test, phase, isOutOfAttempts)}
                                    className={cn(
                                        "group border-l-4 px-4 sm:px-5 py-3.5 sm:py-4 transition-colors",
                                        rowAccent,
                                        isClickable ? "cursor-pointer" : "cursor-default"
                                    )}
                                >
                                    <div className="flex flex-col gap-3 lg:grid lg:grid-cols-[minmax(0,2fr)_minmax(0,1.15fr)_minmax(200px,1.35fr)_110px_115px_150px] lg:items-center lg:gap-4">
                                        {/* Title & icon */}
                                        <div className="flex items-start lg:items-center gap-3 min-w-0">
                                            <div
                                                className={cn(
                                                    "w-10 h-10 rounded-xl bg-gradient-to-br text-white flex items-center justify-center shrink-0 shadow-sm",
                                                    iconBg
                                                )}
                                            >
                                                {isEssay ? (
                                                    <FileText className="w-4 h-4" />
                                                ) : (
                                                    <FileQuestion className="w-4 h-4" />
                                                )}
                                            </div>
                                            <div className="min-w-0 flex-1">
                                                <h3 className="font-semibold text-sm text-slate-900 group-hover:text-teal-700 transition-colors truncate">
                                                    {test.title}
                                                </h3>
                                                <div className="flex flex-wrap items-center gap-1.5 mt-1 text-xs text-slate-500">
                                                    <span
                                                        className={cn(
                                                            "lg:hidden inline-flex items-center gap-1 px-2 py-0.5 rounded-full border text-[11px] font-medium truncate max-w-[200px]",
                                                            classBadgeClass
                                                        )}
                                                    >
                                                        <BookOpen className="w-3 h-3 shrink-0" />
                                                        <span className="truncate">{test.className}</span>
                                                    </span>
                                                    {isEssay ? (
                                                        <span className="inline-flex items-center px-2 py-0.5 rounded-full bg-slate-100 text-slate-600 text-[11px] font-medium">
                                                            Tự luận
                                                        </span>
                                                    ) : (
                                                        <span className="inline-flex items-center px-2 py-0.5 rounded-full bg-violet-100 text-violet-700 text-[11px] font-semibold">
                                                            Trắc nghiệm
                                                        </span>
                                                    )}
                                                    <span
                                                        className={cn(
                                                            "text-[11px] whitespace-nowrap",
                                                            isOutOfAttempts
                                                                ? "text-rose-500 font-semibold"
                                                                : "text-slate-400"
                                                        )}
                                                    >
                                                        {!isTeacher && !isEssay
                                                            ? `• Đã làm ${attemptsUsed}/${test.maxAttempts} lần`
                                                            : `• Tối đa ${test.maxAttempts} lần`}
                                                    </span>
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
                                                title={test.className}
                                            >
                                                <BookOpen className="w-3 h-3 shrink-0 opacity-80" />
                                                <span className="truncate">{test.className}</span>
                                            </span>
                                        </div>

                                        {/* Time window */}
                                        <div className="space-y-1 text-xs min-w-0">
                                            <div className="flex items-center gap-1.5 text-slate-600 min-w-0">
                                                <Clock className="w-3.5 h-3.5 text-emerald-500 shrink-0" />
                                                <span className="truncate">
                                                    Mở: <strong className="text-slate-700">{formatDateTime(start)}</strong>
                                                </span>
                                            </div>
                                            <div className="flex items-center gap-1.5 text-slate-600 min-w-0">
                                                <Calendar className="w-3.5 h-3.5 text-rose-400 shrink-0" />
                                                <span className="truncate">
                                                    Đóng: <strong className="text-slate-700">{formatDateTime(end)}</strong>
                                                </span>
                                            </div>
                                        </div>

                                        {/* Duration */}
                                        <div className="hidden lg:flex items-center justify-center">
                                            <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full bg-indigo-50 text-indigo-700 border border-indigo-200/70 text-xs font-bold whitespace-nowrap">
                                                <Timer className="w-3 h-3 shrink-0" />
                                                <span>{test.durationMinutes} phút</span>
                                            </span>
                                        </div>

                                        {/* Status */}
                                        <div className="flex flex-wrap items-center gap-1.5">
                                            {isOutOfAttempts ? (
                                                <Badge
                                                    variant="danger"
                                                    className="text-[11px] font-semibold bg-rose-100 text-rose-700 border-rose-200 shrink-0"
                                                >
                                                    <CheckCircle2 className="w-3 h-3 mr-1 shrink-0" />
                                                    Hết lượt
                                                </Badge>
                                            ) : (
                                                <Badge
                                                    variant={isOpening ? "success" : isUpcoming ? "warning" : "outline"}
                                                    className={cn(
                                                        "text-[11px] font-semibold shrink-0",
                                                        isOpening
                                                            ? "bg-emerald-100 text-emerald-800 border-emerald-200"
                                                            : isUpcoming
                                                            ? "bg-amber-100 text-amber-800 border-amber-200"
                                                            : "bg-slate-100 text-slate-600 border-slate-200"
                                                    )}
                                                >
                                                    {isOpening ? "Đang mở" : isUpcoming ? "Sắp mở" : "Đã kết thúc"}
                                                </Badge>
                                            )}
                                            <span className="lg:hidden inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-indigo-50 text-indigo-700 border border-indigo-200/70 text-[11px] font-semibold whitespace-nowrap">
                                                <Timer className="w-3 h-3 shrink-0" />
                                                {test.durationMinutes} phút
                                            </span>
                                        </div>

                                        {/* Action */}
                                        <div className="flex items-center justify-end gap-1.5 pt-1 lg:pt-0 border-t border-slate-100 lg:border-t-0">
                                            {isTeacher ? (
                                                <>
                                                    {!isEssay && test.quizId && (
                                                        <button
                                                            type="button"
                                                            onClick={(e) => {
                                                                e.stopPropagation();
                                                                setPreviewQuiz({ id: test.quizId!, title: test.title });
                                                            }}
                                                            title="Xem đề Quiz"
                                                            className="inline-flex items-center justify-center h-8 w-8 rounded-lg text-violet-700 bg-violet-50 border border-violet-200/80 hover:bg-violet-600 hover:text-white hover:border-violet-600 transition-all shrink-0"
                                                        >
                                                            <Eye className="w-3.5 h-3.5 shrink-0" />
                                                        </button>
                                                    )}
                                                    <button
                                                        type="button"
                                                        onClick={(e) => {
                                                            e.stopPropagation();
                                                            navigate(`/tests/${test.id}/results`);
                                                        }}
                                                        className="inline-flex items-center gap-1.5 h-8 px-3 rounded-lg text-xs font-semibold bg-indigo-50 text-indigo-700 border border-indigo-200/80 hover:bg-indigo-600 hover:text-white hover:border-indigo-600 transition-all shrink-0"
                                                    >
                                                        <BarChart3 className="w-3.5 h-3.5 shrink-0" />
                                                        <span>Bảng điểm</span>
                                                    </button>
                                                </>
                                            ) : isEssay && test.assignmentId ? (
                                                <button
                                                    type="button"
                                                    onClick={(e) => {
                                                        e.stopPropagation();
                                                        navigate(`/assignments/${test.assignmentId}`);
                                                    }}
                                                    className="inline-flex items-center gap-1.5 h-8 px-3 rounded-lg text-xs font-semibold bg-teal-50 text-teal-700 border border-teal-200/80 hover:bg-teal-600 hover:text-white hover:border-teal-600 transition-all shrink-0"
                                                >
                                                    <span>Xem đề</span>
                                                    <ArrowRight className="w-3.5 h-3.5 shrink-0 transition-transform group-hover:translate-x-0.5" />
                                                </button>
                                            ) : isOutOfAttempts ? (
                                                <span className="inline-flex items-center gap-1.5 h-8 px-3 rounded-lg text-xs font-medium bg-rose-50 text-rose-600 border border-rose-200 shrink-0">
                                                    <Lock className="w-3 h-3 shrink-0" />
                                                    <span>Hết lượt làm</span>
                                                </span>
                                            ) : isOpening ? (
                                                <button
                                                    type="button"
                                                    onClick={(e) => {
                                                        e.stopPropagation();
                                                        navigate(`/tests/${test.id}/take`);
                                                    }}
                                                    className="inline-flex items-center gap-1.5 h-8 px-3 rounded-lg text-xs font-semibold bg-emerald-50 text-emerald-700 border border-emerald-200/80 hover:bg-emerald-600 hover:text-white hover:border-emerald-600 transition-all shrink-0"
                                                >
                                                    <Play className="w-3 h-3 fill-current shrink-0" />
                                                    <span>Làm bài</span>
                                                </button>
                                            ) : (
                                                <span className="inline-flex items-center gap-1.5 h-8 px-3 rounded-lg text-xs font-medium bg-slate-50 text-slate-400 border border-slate-200 shrink-0">
                                                    <Lock className="w-3 h-3 shrink-0" />
                                                    <span>{isUpcoming ? "Chưa mở" : "Đã đóng"}</span>
                                                </span>
                                            )}
                                        </div>
                                    </div>
                                </li>
                            );
                        })}
                    </ul>
                </div>
            )}
            <QuizPreviewModal
                open={Boolean(previewQuiz)}
                onOpenChange={(open) => {
                    if (!open) setPreviewQuiz(null);
                }}
                quizId={previewQuiz?.id ?? null}
                fallbackTitle={previewQuiz?.title}
            />
        </div>
    );
};

export default TestsListPage;
