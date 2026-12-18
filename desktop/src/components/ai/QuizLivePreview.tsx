import React from "react";
import { Sparkles, X } from "lucide-react";
import { QuizQuestionPreview } from "../../types";
import { Button } from "../ui/button";
import { Badge } from "../ui/badge";

interface QuizLivePreviewProps {
    stageMessage?: string | null;
    progressText?: string;
    items: QuizQuestionPreview[];
    completedCount: number;
    totalExpected: number | null;
    onCancel: () => void | Promise<void>;
    compact?: boolean;
}

export const QuizLivePreview: React.FC<QuizLivePreviewProps> = ({
    stageMessage,
    progressText,
    items,
    completedCount,
    totalExpected,
    onCancel,
    compact = false
}) => {
    const resolvedTotal = totalExpected && totalExpected > 0 ? totalExpected : null;
    const effectiveCompleted = resolvedTotal
        ? Math.min(Math.max(completedCount, items.length), resolvedTotal)
        : Math.max(completedCount, items.length);

    const progressPercent = resolvedTotal
        ? Math.min(100, Math.max(effectiveCompleted > 0 ? Math.round((effectiveCompleted / resolvedTotal) * 100) : 8, 8))
        : 35;

    const headlineText =
        effectiveCompleted > 0 && resolvedTotal
            ? `Đang tạo câu hỏi ${effectiveCompleted}/${resolvedTotal}...`
            : stageMessage || progressText || "AI đang soạn câu hỏi trắc nghiệm...";

    const remainingCount = resolvedTotal ? Math.max(0, resolvedTotal - items.length) : 1;
    const skeletonCount = Math.min(remainingCount, compact ? 1 : 2);

    return (
        <div className="space-y-3">
            {/* Progress Header */}
            <div className="p-3.5 rounded-xl bg-blue-50/80 border border-blue-200/80 space-y-2.5">
                <div className="flex items-center justify-between gap-3">
                    <div className="flex items-center gap-2 min-w-0 flex-1">
                        <Sparkles className="w-4 h-4 text-primary animate-spin shrink-0" />
                        <div className="min-w-0 flex-1">
                            <p className="text-xs font-bold text-slate-900 truncate">
                                {headlineText}
                            </p>
                            {effectiveCompleted > 0 && stageMessage && stageMessage !== headlineText && (
                                <p className="text-[11px] text-slate-500 truncate">
                                    {stageMessage}
                                </p>
                            )}
                        </div>
                    </div>
                    <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        onClick={() => void onCancel()}
                        className="h-7 px-2.5 text-xs text-rose-600 border-rose-200 hover:bg-rose-50 gap-1 shrink-0"
                    >
                        <X className="w-3 h-3 shrink-0" />
                        <span>Hủy</span>
                    </Button>
                </div>

                {/* Smooth Progress Bar */}
                <div className="space-y-1">
                    <div className="w-full h-2 rounded-full bg-blue-100 overflow-hidden">
                        <div
                            className="h-full bg-primary rounded-full transition-all duration-500 ease-out"
                            style={{ width: `${progressPercent}%` }}
                        />
                    </div>
                    <div className="flex items-center justify-between text-[11px] text-slate-500">
                        <span>Xem trước trực tiếp</span>
                        {resolvedTotal && (
                            <span className="font-semibold text-primary tabular-nums">
                                {effectiveCompleted}/{resolvedTotal} câu
                            </span>
                        )}
                    </div>
                </div>
            </div>

            {/* Live Question Cards + Remaining Skeletons */}
            <div
                className={`${
                    compact ? "max-h-56" : "max-h-[340px]"
                } overflow-y-auto space-y-2.5 pr-1`}
            >
                {items.map((question, idx) => (
                    <div
                        key={`preview-q-${idx}-${question.position}`}
                        className="animate-live-item p-3.5 rounded-xl border border-slate-200 bg-white shadow-sm space-y-2.5"
                    >
                        <div className="flex items-start gap-2">
                            <Badge
                                variant="info"
                                className="text-[10px] px-1.5 py-0.5 whitespace-nowrap shrink-0 mt-0.5"
                            >
                                Câu {idx + 1}
                            </Badge>
                            <p className="text-xs font-semibold text-slate-900 leading-relaxed min-w-0 flex-1">
                                {question.content}
                            </p>
                        </div>

                        {question.options && question.options.length > 0 && (
                            <div className={`grid ${compact ? "grid-cols-1" : "grid-cols-1 sm:grid-cols-2"} gap-1.5`}>
                                {question.options.map((opt, optIdx) => (
                                    <div
                                        key={`${idx}-opt-${opt.label}-${optIdx}`}
                                        className="flex items-start gap-2 rounded-lg border border-slate-100 bg-slate-50/70 px-2.5 py-1.5 text-xs text-slate-700"
                                    >
                                        <span className="font-bold text-slate-500 shrink-0">
                                            {opt.label}.
                                        </span>
                                        <span className="min-w-0 flex-1 leading-snug">
                                            {opt.content}
                                        </span>
                                    </div>
                                ))}
                            </div>
                        )}
                    </div>
                ))}

                {Array.from({ length: skeletonCount }).map((_, skIdx) => (
                    <div
                        key={`quiz-skeleton-${skIdx}`}
                        className="p-3.5 rounded-xl border border-dashed border-slate-200 bg-slate-50/60 space-y-2.5 animate-pulse"
                    >
                        <div className="flex items-center gap-2">
                            <div className="h-4 w-12 rounded bg-slate-200" />
                            <div className="h-3.5 w-3/4 rounded bg-slate-200" />
                        </div>
                        <div className={`grid ${compact ? "grid-cols-1" : "grid-cols-2"} gap-1.5`}>
                            <div className="h-6 rounded-lg bg-slate-200/70" />
                            <div className="h-6 rounded-lg bg-slate-200/70" />
                            {!compact && (
                                <>
                                    <div className="h-6 rounded-lg bg-slate-200/70" />
                                    <div className="h-6 rounded-lg bg-slate-200/70" />
                                </>
                            )}
                        </div>
                    </div>
                ))}
            </div>
        </div>
    );
};

export default QuizLivePreview;
