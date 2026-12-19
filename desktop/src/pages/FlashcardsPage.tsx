import React, { useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import {
    BookOpen,
    CheckCircle2,
    Clock,
    Eye,
    Layers,
    Play,
    Plus,
    RotateCcw,
    Search,
    SlidersHorizontal,
    Sparkles,
    Trash2,
    X
} from "lucide-react";
import flashcardService from "../services/flashcardService";
import learningService from "../services/learningService";
import {
    Course,
    FlashcardDeckDetail,
    FlashcardDeckSummary,
    FlashcardPreview,
    Material
} from "../types";
import { useAiJob } from "../hooks/useAiJob";
import { FlashcardLivePreview } from "../components/ai/FlashcardLivePreview";
import { Button } from "../components/ui/button";
import { Input } from "../components/ui/input";
import { Badge } from "../components/ui/badge";
import { EmptyState } from "../components/common/EmptyState";
import { LoadingState } from "../components/common/LoadingState";
import { formatDate } from "../utils/dateFormat";
import { ErrorBanner } from "../components/common/ErrorBanner";
import { PageHeader } from "../components/common/PageHeader";
import { getFriendlyErrorMessage } from "../utils/errorMessages";
import { cn } from "../lib/utils";
import { toast } from "sonner";

type DeckStatusFilter = "ALL" | "DUE" | "DONE" | "EMPTY";

const COURSE_BADGE_PALETTES = [
    "bg-indigo-50 text-indigo-700 border-indigo-200/80",
    "bg-violet-50 text-violet-700 border-violet-200/80",
    "bg-fuchsia-50 text-fuchsia-700 border-fuchsia-200/80",
    "bg-sky-50 text-sky-700 border-sky-200/80",
    "bg-cyan-50 text-cyan-700 border-cyan-200/80",
    "bg-emerald-50 text-emerald-700 border-emerald-200/80",
    "bg-amber-50 text-amber-700 border-amber-200/80",
    "bg-pink-50 text-pink-700 border-pink-200/80"
];

function getCourseBadgeStyle(name: string): string {
    let hash = 0;
    for (let i = 0; i < name.length; i += 1) {
        hash = (hash * 31 + name.charCodeAt(i)) >>> 0;
    }
    return COURSE_BADGE_PALETTES[hash % COURSE_BADGE_PALETTES.length];
}

export const FlashcardsPage: React.FC = () => {
    const navigate = useNavigate();

    const [decks, setDecks] = useState<FlashcardDeckSummary[]>([]);
    const [courses, setCourses] = useState<Course[]>([]);
    const [selectedCourseId, setSelectedCourseId] = useState<number | undefined>(undefined);
    const [searchQuery, setSearchQuery] = useState<string>("");
    const [statusFilter, setStatusFilter] = useState<DeckStatusFilter>("ALL");
    const [isLoading, setIsLoading] = useState<boolean>(true);
    const [error, setError] = useState<string | null>(null);

    // Manual Deck Modal
    const [isManualModalOpen, setIsManualModalOpen] = useState<boolean>(false);
    const [manualCourseId, setManualCourseId] = useState<number>(0);
    const [manualDeckTitle, setManualDeckTitle] = useState<string>("");
    const [isManualSubmitting, setIsManualSubmitting] = useState<boolean>(false);

    // AI Flashcard Modal
    const [isAiModalOpen, setIsAiModalOpen] = useState<boolean>(false);
    const [aiCourseId, setAiCourseId] = useState<number>(0);
    const [aiDeckTitle, setAiDeckTitle] = useState<string>("");
    const [aiCardCount, setAiCardCount] = useState<number>(10);
    const [aiMaterials, setAiMaterials] = useState<Material[]>([]);
    const [aiSelectedMaterialIds, setAiSelectedMaterialIds] = useState<number[]>([]);

    // Deck Detail & Add Card Drawer
    const [selectedDeckDetail, setSelectedDeckDetail] = useState<FlashcardDeckDetail | null>(null);
    const [newCardFront, setNewCardFront] = useState<string>("");
    const [newCardBack, setNewCardBack] = useState<string>("");
    const [isAddingCard, setIsAddingCard] = useState<boolean>(false);

    // AI Job Hook
    const {
        isLoading: isAiJobLoading,
        progressText: aiJobProgressText,
        stageMessage: aiJobStageMessage,
        streamedItems: aiJobStreamedItems,
        completedCount: aiJobCompletedCount,
        totalExpected: aiJobTotalExpected,
        startJob: startAiJob,
        cancel: cancelAiJob,
        reset: resetAiJob
    } = useAiJob<FlashcardPreview>(null, {
        onCompleted: async () => {
            toast.success("Tạo bộ Flashcards AI thành công!");
            setIsAiModalOpen(false);
            await fetchDecks(selectedCourseId);
        },
        onError: (err) => toast.error(getFriendlyErrorMessage(err, "Không thể tạo bộ Flashcards. Vui lòng thử lại."))
    });

    const fetchDecks = async (courseId?: number) => {
        try {
            setIsLoading(true);
            const res = await flashcardService.listDecks(courseId);
            setDecks(res.items);
            setError(null);
        } catch (err: unknown) {
            setError(getFriendlyErrorMessage(err, "Không thể tải danh sách bộ thẻ."));
        } finally {
            setIsLoading(false);
        }
    };

    const fetchCourses = async () => {
        try {
            const res = await learningService.getCourses(0, 50);
            setCourses(res.items);
            if (res.items.length > 0) {
                setAiCourseId(res.items[0].id);
            }
        } catch {
            // Ignore background error
        }
    };

    useEffect(() => {
        void fetchDecks(selectedCourseId);
        void fetchCourses();
    }, [selectedCourseId]);

    // Load materials when AI Course changes
    useEffect(() => {
        if (!aiCourseId) return;

        const loadMaterialsForCourse = async () => {
            try {
                const res = await learningService.getMaterials(aiCourseId);
                const extracted = res.items.filter((m) => m.status === "EXTRACTED");
                setAiMaterials(extracted);
                setAiSelectedMaterialIds(extracted.map((m) => m.id));
            } catch {
                setAiMaterials([]);
            }
        };

        void loadMaterialsForCourse();
    }, [aiCourseId]);

    const handleCreateManualDeck = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!manualDeckTitle.trim()) return;

        try {
            setIsManualSubmitting(true);
            const created = await flashcardService.createDeck({
                courseId: manualCourseId || undefined,
                title: manualDeckTitle.trim()
            });
            setDecks((prev) => [created, ...prev]);
            toast.success("Tạo bộ thẻ thành công!");
            setIsManualModalOpen(false);
            setManualDeckTitle("");
            setManualCourseId(0);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Tạo bộ thẻ thất bại."));
        } finally {
            setIsManualSubmitting(false);
        }
    };

    const handleStartAiGeneration = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!aiDeckTitle.trim() || !aiCourseId) {
            toast.error("Vui lòng điền tiêu đề bộ thẻ.");
            return;
        }
        if (aiSelectedMaterialIds.length === 0) {
            toast.error("Vui lòng chọn ít nhất một tài liệu nguồn.");
            return;
        }

        try {
            const accepted = await flashcardService.generateAiFlashcards({
                courseId: aiCourseId,
                materialIds: aiSelectedMaterialIds,
                deckTitle: aiDeckTitle.trim(),
                cardCount: aiCardCount
            });
            startAiJob(accepted.jobId);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Yêu cầu tạo thẻ AI thất bại."));
        }
    };

    const handleDeleteDeck = async (deck: FlashcardDeckSummary) => {
        if (!window.confirm(`Bạn có chắc muốn xóa bộ thẻ "${deck.title}" và toàn bộ thẻ bên trong không?`)) {
            return;
        }

        try {
            await flashcardService.deleteDeck(deck.id);
            setDecks((prev) => prev.filter((d) => d.id !== deck.id));
            toast.success("Đã xóa bộ thẻ.");
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Xóa thất bại."));
        }
    };

    const handleOpenDeckCards = async (deckId: number) => {
        try {
            const detail = await flashcardService.getDeckDetail(deckId);
            setSelectedDeckDetail(detail);
            setNewCardFront("");
            setNewCardBack("");
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể tải danh sách thẻ."));
        }
    };

    const handleAddCard = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!selectedDeckDetail || !newCardFront.trim() || !newCardBack.trim()) return;

        try {
            setIsAddingCard(true);
            const card = await flashcardService.addCard(selectedDeckDetail.id, {
                front: newCardFront.trim(),
                back: newCardBack.trim()
            });

            setSelectedDeckDetail((prev) =>
                prev
                    ? {
                          ...prev,
                          totalCards: prev.totalCards + 1,
                          dueCardsCount: prev.dueCardsCount + 1,
                          cards: [card, ...prev.cards]
                      }
                    : null
            );

            setDecks((prev) =>
                prev.map((d) =>
                    d.id === selectedDeckDetail.id
                        ? { ...d, totalCards: d.totalCards + 1, dueCardsCount: d.dueCardsCount + 1 }
                        : d
                )
            );

            toast.success("Thêm thẻ mới thành công!");
            setNewCardFront("");
            setNewCardBack("");
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Thêm thẻ thất bại."));
        } finally {
            setIsAddingCard(false);
        }
    };

    const counts = useMemo(() => {
        let due = 0;
        let done = 0;
        let empty = 0;
        for (const d of decks) {
            if (d.dueCardsCount > 0) {
                due += 1;
            } else if (d.totalCards > 0) {
                done += 1;
            } else {
                empty += 1;
            }
        }
        return { all: decks.length, due, done, empty };
    }, [decks]);

    const filteredDecks = useMemo(() => {
        const q = searchQuery.trim().toLowerCase();
        return decks.filter((d) => {
            const courseLabel = (d.courseName || "Chung").toLowerCase();
            if (q && !d.title.toLowerCase().includes(q) && !courseLabel.includes(q)) {
                return false;
            }
            switch (statusFilter) {
                case "DUE":
                    return d.dueCardsCount > 0;
                case "DONE":
                    return d.totalCards > 0 && d.dueCardsCount === 0;
                case "EMPTY":
                    return d.totalCards === 0;
                default:
                    return true;
            }
        });
    }, [decks, searchQuery, statusFilter]);

    const filterTabs: Array<{
        key: DeckStatusFilter;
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
            key: "DUE",
            label: "Cần ôn hôm nay",
            count: counts.due,
            activeClass: "bg-gradient-to-r from-amber-500 to-orange-500 text-white border-transparent shadow-sm shadow-amber-500/20",
            idleDot: "bg-amber-400"
        },
        {
            key: "DONE",
            label: "Đã ôn xong",
            count: counts.done,
            activeClass: "bg-gradient-to-r from-emerald-500 to-teal-500 text-white border-transparent shadow-sm shadow-emerald-500/20",
            idleDot: "bg-emerald-400"
        },
        {
            key: "EMPTY",
            label: "Chưa có thẻ",
            count: counts.empty,
            activeClass: "bg-gradient-to-r from-slate-500 to-slate-600 text-white border-transparent shadow-sm",
            idleDot: "bg-slate-400"
        }
    ];

    return (
        <div className="space-y-5 pb-12">
            <PageHeader
                title="Flashcards"
                description="Ghi nhớ lâu hơn với phương pháp lặp lại ngắt quãng."
                actions={
                    <>
                        <Button
                            variant="secondary"
                            size="sm"
                            onClick={() => {
                                resetAiJob();
                                setIsAiModalOpen(true);
                            }}
                            className="gap-2"
                        >
                            <Sparkles className="w-4 h-4 text-emerald-300 shrink-0" />
                            <span>Tạo thẻ bằng AI</span>
                        </Button>
                        <Button
                            size="sm"
                            onClick={() => setIsManualModalOpen(true)}
                            className="gap-2"
                        >
                            <Plus className="w-4 h-4 shrink-0" />
                            <span>Tạo bộ thẻ mới</span>
                        </Button>
                    </>
                }
            />

            {/* Toolbar: Search + Course Filter + Status Tabs */}
            <div className="space-y-3">
                <div className="flex flex-col sm:flex-row sm:items-center gap-3">
                    <div className="relative w-full sm:w-80">
                        <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-teal-500" />
                        <Input
                            value={searchQuery}
                            onChange={(e) => setSearchQuery(e.target.value)}
                            placeholder="Tìm theo tên bộ thẻ hoặc môn học..."
                            className="pl-9 text-sm bg-white border-slate-200 focus-visible:ring-teal-500/30"
                        />
                    </div>

                    <div className="relative flex items-center w-full sm:w-64">
                        <SlidersHorizontal className="w-4 h-4 absolute left-3 text-indigo-500 pointer-events-none" />
                        <select
                            value={selectedCourseId || ""}
                            onChange={(e) => setSelectedCourseId(e.target.value ? Number(e.target.value) : undefined)}
                            aria-label="Lọc theo môn học"
                            className="w-full h-10 pl-9 pr-3 text-sm rounded-lg border border-slate-200 bg-white text-slate-700 focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-400 transition-colors"
                        >
                            <option value="">Tất cả môn học</option>
                            {courses.map((c) => (
                                <option key={c.id} value={c.id}>
                                    {c.name}
                                </option>
                            ))}
                        </select>
                    </div>
                </div>

                {!isLoading && !error && decks.length > 0 && (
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

            {error && (
                <ErrorBanner
                    title="Lỗi tải bộ thẻ"
                    message={error}
                    onRetry={() => fetchDecks(selectedCourseId)}
                />
            )}

            {isLoading ? (
                <LoadingState text="Đang tải danh sách bộ thẻ Flashcards..." />
            ) : filteredDecks.length === 0 ? (
                <EmptyState
                    icon={<Layers className="w-8 h-8 text-teal-400" />}
                    title={
                        searchQuery || statusFilter !== "ALL" || selectedCourseId
                            ? "Không tìm thấy bộ thẻ nào"
                            : "Chưa có bộ thẻ Flashcards nào"
                    }
                    description={
                        searchQuery || statusFilter !== "ALL" || selectedCourseId
                            ? "Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc để xem các bộ thẻ khác."
                            : "Tạo bộ thẻ từ tài liệu bài giảng hoặc tự thêm thẻ để bắt đầu ôn tập thông minh."
                    }
                    action={
                        !(searchQuery || statusFilter !== "ALL") ? (
                            <Button onClick={() => setIsAiModalOpen(true)} className="gap-2">
                                <Sparkles className="w-4 h-4 text-emerald-300 shrink-0" />
                                <span>Tạo bộ thẻ bằng AI</span>
                            </Button>
                        ) : undefined
                    }
                />
            ) : (
                <div className="bg-white rounded-2xl border border-slate-200/90 shadow-sm overflow-hidden">
                    {/* Colorful Gradient Table Header (desktop) */}
                    <div className="hidden lg:grid lg:grid-cols-[minmax(0,2.2fr)_minmax(0,1.25fr)_110px_minmax(150px,1fr)_220px] gap-4 px-5 py-3.5 bg-gradient-to-r from-teal-50/90 via-sky-50/70 to-indigo-50/80 border-b border-slate-200 text-xs font-bold text-slate-600 uppercase tracking-wide">
                        <span>Bộ thẻ</span>
                        <span>Môn học</span>
                        <span className="text-center">Tổng số thẻ</span>
                        <span>Trạng thái ôn tập</span>
                        <span className="text-right">Thao tác</span>
                    </div>

                    {/* Rows */}
                    <ul className="divide-y divide-slate-100" role="list">
                        {filteredDecks.map((deck) => {
                            const hasDueCards = deck.dueCardsCount > 0;
                            const isEmpty = deck.totalCards === 0;
                            const courseLabel = deck.courseName || "Chung";
                            const courseBadgeClass = getCourseBadgeStyle(courseLabel);

                            const rowAccent = hasDueCards
                                ? "border-l-amber-500 hover:bg-amber-50/40"
                                : isEmpty
                                ? "border-l-slate-300 hover:bg-slate-50/80"
                                : "border-l-emerald-500 hover:bg-emerald-50/40";

                            const iconBg = hasDueCards
                                ? "from-amber-400 to-orange-500 shadow-amber-500/25"
                                : isEmpty
                                ? "from-slate-400 to-slate-500 shadow-slate-400/20"
                                : "from-emerald-400 to-teal-500 shadow-emerald-500/25";

                            return (
                                <li
                                    key={deck.id}
                                    onClick={() => {
                                        if (hasDueCards) {
                                            navigate(`/flashcards/${deck.id}/review`);
                                        } else if (!isEmpty) {
                                            navigate(`/flashcards/${deck.id}/review?mode=practice`);
                                        } else {
                                            void handleOpenDeckCards(deck.id);
                                        }
                                    }}
                                    className={cn(
                                        "group border-l-4 px-4 sm:px-5 py-3.5 sm:py-4 transition-colors cursor-pointer",
                                        rowAccent
                                    )}
                                >
                                    <div className="flex flex-col gap-3 lg:grid lg:grid-cols-[minmax(0,2.2fr)_minmax(0,1.25fr)_110px_minmax(150px,1fr)_220px] lg:items-center lg:gap-4">
                                        {/* Deck title & icon */}
                                        <div className="flex items-start lg:items-center gap-3 min-w-0">
                                            <div
                                                className={cn(
                                                    "w-10 h-10 rounded-xl bg-gradient-to-br text-white flex items-center justify-center shrink-0 shadow-sm",
                                                    iconBg
                                                )}
                                            >
                                                {hasDueCards ? (
                                                    <Clock className="w-4 h-4" />
                                                ) : isEmpty ? (
                                                    <Layers className="w-4 h-4" />
                                                ) : (
                                                    <CheckCircle2 className="w-4 h-4" />
                                                )}
                                            </div>
                                            <div className="min-w-0 flex-1">
                                                <h3 className="font-semibold text-sm text-slate-900 group-hover:text-teal-700 transition-colors truncate">
                                                    {deck.title}
                                                </h3>
                                                <div className="flex flex-wrap items-center gap-1.5 mt-1 lg:hidden">
                                                    <span
                                                        className={cn(
                                                            "inline-flex items-center gap-1 px-2 py-0.5 rounded-full border text-[11px] font-medium truncate max-w-[200px]",
                                                            courseBadgeClass
                                                        )}
                                                    >
                                                        <BookOpen className="w-3 h-3 shrink-0" />
                                                        <span className="truncate">{courseLabel}</span>
                                                    </span>
                                                    <span className="inline-flex items-center px-2 py-0.5 rounded-full bg-indigo-50 text-indigo-700 border border-indigo-200/70 text-[11px] font-semibold whitespace-nowrap">
                                                        {deck.totalCards} thẻ
                                                    </span>
                                                </div>
                                            </div>
                                        </div>

                                        {/* Course (desktop) */}
                                        <div className="hidden lg:flex items-center min-w-0">
                                            <span
                                                className={cn(
                                                    "inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full border text-xs font-medium max-w-full truncate",
                                                    courseBadgeClass
                                                )}
                                                title={courseLabel}
                                            >
                                                <BookOpen className="w-3 h-3 shrink-0 opacity-80" />
                                                <span className="truncate">{courseLabel}</span>
                                            </span>
                                        </div>

                                        {/* Total cards (desktop) */}
                                        <div className="hidden lg:flex items-center justify-center">
                                            <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full bg-indigo-50 text-indigo-700 border border-indigo-200/70 text-xs font-bold whitespace-nowrap">
                                                <Layers className="w-3 h-3 shrink-0" />
                                                <span>{deck.totalCards} thẻ</span>
                                            </span>
                                        </div>

                                        {/* Review Status */}
                                        <div className="flex flex-wrap items-center gap-1.5">
                                            {hasDueCards ? (
                                                <Badge
                                                    variant="warning"
                                                    className="text-[11px] font-semibold bg-amber-100 text-amber-800 border-amber-200 shrink-0"
                                                >
                                                    <Clock className="w-3 h-3 mr-1" />
                                                    {deck.dueCardsCount} cần ôn hôm nay
                                                </Badge>
                                            ) : isEmpty ? (
                                                <Badge
                                                    variant="outline"
                                                    className="text-[11px] font-medium bg-slate-50 text-slate-500 border-slate-200 shrink-0"
                                                >
                                                    Chưa có thẻ
                                                </Badge>
                                            ) : (
                                                <Badge
                                                    variant="success"
                                                    className="text-[11px] font-semibold bg-emerald-100 text-emerald-800 border-emerald-200 shrink-0"
                                                >
                                                    <CheckCircle2 className="w-3 h-3 mr-1" />
                                                    Đã ôn xong
                                                </Badge>
                                            )}
                                        </div>

                                        {/* Actions */}
                                        <div className="flex items-center justify-end gap-1.5 pt-1 lg:pt-0 border-t border-slate-100 lg:border-t-0">
                                            {hasDueCards ? (
                                                <button
                                                    type="button"
                                                    onClick={(e) => {
                                                        e.stopPropagation();
                                                        navigate(`/flashcards/${deck.id}/review`);
                                                    }}
                                                    className="inline-flex items-center gap-1.5 h-8 px-3 rounded-lg text-xs font-semibold bg-teal-50 text-teal-700 border border-teal-200/80 hover:bg-teal-600 hover:text-white hover:border-teal-600 transition-all shrink-0"
                                                >
                                                    <Play className="w-3 h-3 fill-current shrink-0" />
                                                    <span>Ôn tập ({deck.dueCardsCount})</span>
                                                </button>
                                            ) : !isEmpty ? (
                                                <button
                                                    type="button"
                                                    onClick={(e) => {
                                                        e.stopPropagation();
                                                        navigate(`/flashcards/${deck.id}/review?mode=practice`);
                                                    }}
                                                    className="inline-flex items-center gap-1.5 h-8 px-3 rounded-lg text-xs font-semibold bg-emerald-50 text-emerald-700 border border-emerald-200/80 hover:bg-emerald-600 hover:text-white hover:border-emerald-600 transition-all shrink-0"
                                                >
                                                    <RotateCcw className="w-3 h-3 shrink-0" />
                                                    <span>Ôn tự do</span>
                                                </button>
                                            ) : (
                                                <span className="inline-flex items-center gap-1.5 h-8 px-3 rounded-lg text-xs font-medium bg-slate-50 text-slate-400 border border-slate-200 shrink-0">
                                                    <Play className="w-3 h-3 fill-current shrink-0" />
                                                    <span>Trống</span>
                                                </span>
                                            )}

                                            <Button
                                                variant="ghost"
                                                size="sm"
                                                onClick={(e) => {
                                                    e.stopPropagation();
                                                    handleOpenDeckCards(deck.id);
                                                }}
                                                className="h-8 w-8 p-0 text-slate-500 hover:text-teal-700 hover:bg-teal-50 shrink-0"
                                                title="Xem danh sách thẻ"
                                            >
                                                <Eye className="w-4 h-4" />
                                            </Button>
                                            <Button
                                                variant="ghost"
                                                size="sm"
                                                onClick={(e) => {
                                                    e.stopPropagation();
                                                    handleDeleteDeck(deck);
                                                }}
                                                className="h-8 w-8 p-0 text-rose-500 hover:text-rose-700 hover:bg-rose-50 shrink-0"
                                                title="Xóa bộ thẻ"
                                            >
                                                <Trash2 className="w-4 h-4" />
                                            </Button>
                                        </div>
                                    </div>
                                </li>
                            );
                        })}
                    </ul>
                </div>
            )}

            {/* Modal: Create Manual Deck */}
            {isManualModalOpen && (
                <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 backdrop-blur-sm p-4 animate-in fade-in">
                    <div className="w-full max-w-sm bg-white rounded-2xl shadow-elevated border border-slate-200 overflow-hidden">
                        <div className="p-5 border-b border-slate-100 flex items-center justify-between">
                            <h2 className="text-base font-bold text-slate-900">Tạo bộ thẻ mới</h2>
                            <Button
                                variant="ghost"
                                size="sm"
                                onClick={() => setIsManualModalOpen(false)}
                                className="h-7 w-7 p-0"
                            >
                                <X className="w-4 h-4" />
                            </Button>
                        </div>
                        <form onSubmit={handleCreateManualDeck} className="p-5 space-y-4">
                            <div>
                                <label className="block text-xs font-semibold uppercase text-slate-600 mb-1.5">
                                    Chọn môn học <span className="text-slate-400 font-normal normal-case">(không bắt buộc)</span>
                                </label>
                                <select
                                    value={manualCourseId}
                                    onChange={(e) => setManualCourseId(Number(e.target.value))}
                                    className="w-full rounded-md border border-slate-200 bg-white px-3 py-2 text-sm text-slate-900 focus:outline-none focus:ring-2 focus:ring-primary"
                                >
                                    <option value={0}>-- Không chọn môn học (Chung) --</option>
                                    {courses.map((c) => (
                                        <option key={c.id} value={c.id}>
                                            {c.name}
                                        </option>
                                    ))}
                                </select>
                            </div>
                            <div>
                                <label className="block text-xs font-semibold uppercase text-slate-600 mb-1.5">
                                    Tiêu đề bộ thẻ <span className="text-rose-500">*</span>
                                </label>
                                <Input
                                    type="text"
                                    placeholder="Ví dụ: Giao thức mạng, Thuật ngữ bảo mật..."
                                    value={manualDeckTitle}
                                    onChange={(e) => setManualDeckTitle(e.target.value)}
                                    required
                                    autoFocus
                                />
                            </div>
                            <div className="flex items-center justify-end gap-2 pt-2">
                                <Button
                                    type="button"
                                    variant="outline"
                                    onClick={() => setIsManualModalOpen(false)}
                                >
                                    Hủy
                                </Button>
                                <Button type="submit" isLoading={isManualSubmitting}>
                                    Tạo bộ thẻ
                                </Button>
                            </div>
                        </form>
                    </div>
                </div>
            )}

            {/* Modal: AI Flashcard Generator */}
            {isAiModalOpen && (
                <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 backdrop-blur-sm p-4 animate-in fade-in">
                    <div
                        className={`w-full ${
                            isAiJobLoading ? "max-w-2xl" : "max-w-lg"
                        } bg-white rounded-2xl shadow-elevated border border-slate-200 overflow-hidden transition-all duration-200`}
                    >
                        <div className="p-5 border-b border-slate-100 flex items-center justify-between gap-3">
                            <h2 className="text-base font-bold text-slate-900 flex items-center gap-2 min-w-0 flex-1">
                                <Sparkles className="w-5 h-5 text-emerald-600 shrink-0" />
                                <span className="truncate">
                                    {isAiJobLoading
                                        ? `Đang tạo bộ thẻ: ${aiDeckTitle}`
                                        : "Sinh bộ thẻ Flashcards bằng AI"}
                                </span>
                            </h2>
                            <Button
                                variant="ghost"
                                size="sm"
                                onClick={() => !isAiJobLoading && setIsAiModalOpen(false)}
                                disabled={isAiJobLoading}
                                className="h-7 w-7 p-0 shrink-0"
                            >
                                <X className="w-4 h-4" />
                            </Button>
                        </div>

                        {isAiJobLoading ? (
                            <div className="p-6">
                                <FlashcardLivePreview
                                    stageMessage={aiJobStageMessage}
                                    progressText={aiJobProgressText}
                                    items={aiJobStreamedItems}
                                    completedCount={aiJobCompletedCount}
                                    totalExpected={aiJobTotalExpected ?? aiCardCount}
                                    onCancel={cancelAiJob}
                                />
                            </div>
                        ) : (
                        <form onSubmit={handleStartAiGeneration} className="p-6 space-y-4">
                            <div>
                                <label className="block text-xs font-semibold uppercase text-slate-600 mb-1.5">
                                    Chọn môn học <span className="text-rose-500">*</span>
                                </label>
                                <select
                                    value={aiCourseId}
                                    onChange={(e) => setAiCourseId(Number(e.target.value))}
                                    className="w-full rounded-md border border-slate-200 bg-white px-3 py-2 text-sm text-slate-900 focus:outline-none focus:ring-2 focus:ring-primary"
                                >
                                    {courses.map((c) => (
                                        <option key={c.id} value={c.id}>
                                            {c.name}
                                        </option>
                                    ))}
                                </select>
                            </div>

                            <div>
                                <label className="block text-xs font-semibold uppercase text-slate-600 mb-1.5">
                                    Tiêu đề bộ thẻ <span className="text-rose-500">*</span>
                                </label>
                                <Input
                                    type="text"
                                    placeholder="Ví dụ: Flashcards Tầng giao vận TCP/UDP..."
                                    value={aiDeckTitle}
                                    onChange={(e) => setAiDeckTitle(e.target.value)}
                                    required
                                />
                            </div>

                            <div>
                                <label className="block text-xs font-semibold uppercase text-slate-600 mb-1.5">
                                    Số lượng thẻ cần sinh
                                </label>
                                <select
                                    value={aiCardCount}
                                    onChange={(e) => setAiCardCount(Number(e.target.value))}
                                    className="w-full rounded-md border border-slate-200 bg-white px-3 py-2 text-sm text-slate-900 focus:outline-none focus:ring-2 focus:ring-primary"
                                >
                                    <option value={5}>5 thẻ</option>
                                    <option value={10}>10 thẻ</option>
                                    <option value={15}>15 thẻ</option>
                                    <option value={20}>20 thẻ</option>
                                </select>
                            </div>

                            <div>
                                <label className="block text-xs font-semibold uppercase text-slate-600 mb-1.5">
                                    Chọn tài liệu nguồn <span className="text-rose-500">*</span>
                                </label>
                                <div className="max-h-36 overflow-y-auto border border-slate-200 rounded-lg p-2 space-y-1.5 bg-slate-50/50">
                                    {aiMaterials.length === 0 ? (
                                        <p className="text-xs text-slate-400 p-2 text-center">
                                            Môn học này chưa có tài liệu nào ở trạng thái "Sẵn sàng".
                                        </p>
                                    ) : (
                                        aiMaterials.map((mat) => {
                                            const checked = aiSelectedMaterialIds.includes(mat.id);
                                            return (
                                                <label
                                                    key={mat.id}
                                                    className="flex items-center gap-2 p-1.5 rounded hover:bg-slate-100 cursor-pointer text-xs text-slate-800"
                                                >
                                                    <input
                                                        type="checkbox"
                                                        checked={checked}
                                                        onChange={(e) => {
                                                            if (e.target.checked) {
                                                                setAiSelectedMaterialIds((prev) => [...prev, mat.id]);
                                                            } else {
                                                                setAiSelectedMaterialIds((prev) =>
                                                                    prev.filter((mid) => mid !== mat.id)
                                                                );
                                                            }
                                                        }}
                                                        className="rounded border-slate-300 text-primary focus:ring-primary shrink-0"
                                                    />
                                                    <span className="truncate min-w-0 flex-1">{mat.fileName}</span>
                                                </label>
                                            );
                                        })
                                    )}
                                </div>
                            </div>

                            <div className="pt-2 flex items-center justify-end gap-2">
                                <Button
                                    type="button"
                                    variant="outline"
                                    onClick={() => setIsAiModalOpen(false)}
                                >
                                    Đóng
                                </Button>
                                <Button type="submit" className="gap-2">
                                    <Sparkles className="w-4 h-4 text-emerald-300 shrink-0" />
                                    <span>Sinh bộ thẻ ngay</span>
                                </Button>
                            </div>
                        </form>
                        )}
                    </div>
                </div>
            )}

            {/* Modal: View & Add Cards in Deck */}
            {selectedDeckDetail && (
                <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 backdrop-blur-sm p-4 animate-in fade-in">
                    <div className="w-full max-w-2xl bg-white rounded-2xl shadow-elevated border border-slate-200 overflow-hidden flex flex-col max-h-[85vh]">
                        <div className="p-5 border-b border-slate-100 flex items-center justify-between gap-3">
                            <div className="min-w-0 flex-1">
                                <h2 className="text-base font-bold text-slate-900 truncate">
                                    {selectedDeckDetail.title}
                                </h2>
                                <p className="text-xs text-slate-500">
                                    Tổng số {selectedDeckDetail.cards.length} thẻ ghi nhớ
                                </p>
                            </div>
                            <Button
                                variant="ghost"
                                size="sm"
                                onClick={() => setSelectedDeckDetail(null)}
                                className="h-7 w-7 p-0 shrink-0"
                            >
                                <X className="w-4 h-4" />
                            </Button>
                        </div>

                        <div className="flex-1 overflow-y-auto p-5 space-y-6">
                            {/* Add Card Form */}
                            <form onSubmit={handleAddCard} className="p-4 rounded-xl bg-slate-50 border border-slate-200 space-y-3">
                                <h4 className="text-xs font-bold uppercase tracking-wider text-slate-700">
                                    Thêm thẻ mới vào bộ
                                </h4>
                                <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                                    <div>
                                        <label className="block text-[11px] font-semibold text-slate-600 mb-1">
                                            Mặt trước (Câu hỏi / Khái niệm)
                                        </label>
                                        <textarea
                                            className="w-full rounded-md border border-slate-200 bg-white p-2 text-xs text-slate-900 focus:outline-none focus:ring-2 focus:ring-primary min-h-[60px]"
                                            placeholder="Ví dụ: TCP viết tắt của từ gì?"
                                            value={newCardFront}
                                            onChange={(e) => setNewCardFront(e.target.value)}
                                            required
                                        />
                                    </div>
                                    <div>
                                        <label className="block text-[11px] font-semibold text-slate-600 mb-1">
                                            Mặt sau (Câu trả lời / Giải thích)
                                        </label>
                                        <textarea
                                            className="w-full rounded-md border border-slate-200 bg-white p-2 text-xs text-slate-900 focus:outline-none focus:ring-2 focus:ring-primary min-h-[60px]"
                                            placeholder="Ví dụ: Giao thức điều khiển truyền vận..."
                                            value={newCardBack}
                                            onChange={(e) => setNewCardBack(e.target.value)}
                                            required
                                        />
                                    </div>
                                </div>
                                <div className="flex justify-end">
                                    <Button type="submit" size="sm" isLoading={isAddingCard} className="gap-1.5 text-xs">
                                        <Plus className="w-3.5 h-3.5 shrink-0" />
                                        <span>Thêm thẻ</span>
                                    </Button>
                                </div>
                            </form>

                            {/* Cards List */}
                            <div className="space-y-3">
                                {selectedDeckDetail.cards.length === 0 ? (
                                    <p className="text-xs text-slate-400 py-6 text-center">
                                        Bộ thẻ chưa có thẻ nào. Hãy thêm thẻ đầu tiên ở trên.
                                    </p>
                                ) : (
                                    selectedDeckDetail.cards.map((card, i) => (
                                        <div
                                            key={card.id}
                                            className="p-3.5 rounded-xl border border-slate-200 bg-white hover:border-slate-300 transition space-y-1.5 text-xs"
                                        >
                                            <div className="flex items-center justify-between text-[11px] text-slate-400">
                                                <span className="font-bold text-slate-500">Thẻ #{i + 1}</span>
                                                {card.nextReviewAt && (
                                                    <span>
                                                        Ôn tiếp: {formatDate(card.nextReviewAt)}
                                                    </span>
                                                )}
                                            </div>
                                            <div className="grid grid-cols-2 gap-4 pt-1">
                                                <div>
                                                    <span className="text-[10px] font-semibold uppercase text-slate-400">
                                                        Mặt trước:
                                                    </span>
                                                    <p className="text-slate-900 font-medium mt-0.5">{card.front}</p>
                                                </div>
                                                <div>
                                                    <span className="text-[10px] font-semibold uppercase text-slate-400">
                                                        Mặt sau:
                                                    </span>
                                                    <p className="text-slate-700 mt-0.5">{card.back}</p>
                                                </div>
                                            </div>
                                        </div>
                                    ))
                                )}
                            </div>
                        </div>
                    </div>
                </div>
            )}
        </div>
    );
};

export default FlashcardsPage;
