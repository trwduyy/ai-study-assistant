import React from "react";
import { Layers, Sparkles, X } from "lucide-react";
import { FlashcardPreview } from "../../types";
import { Button } from "../ui/button";
import { Badge } from "../ui/badge";

interface FlashcardLivePreviewProps {
    stageMessage?: string | null;
    progressText?: string;
    items: FlashcardPreview[];
    completedCount: number;
    totalExpected: number | null;
    onCancel: () => void | Promise<void>;
}

export const FlashcardLivePreview: React.FC<FlashcardLivePreviewProps> = ({
    stageMessage,
    progressText,
    items,
    completedCount,
    totalExpected,
    onCancel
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
            ? `Đang tạo thẻ ${effectiveCompleted}/${resolvedTotal}...`
            : stageMessage || progressText || "AI đang tạo thẻ ghi nhớ...";

    const remainingCount = resolvedTotal ? Math.max(0, resolvedTotal - items.length) : 1;
    const skeletonCount = Math.min(remainingCount, 2);

    return (
        <div className="space-y-3">
            {/* Progress Header */}
            <div className="p-3.5 rounded-xl bg-emerald-50/70 border border-emerald-200/80 space-y-2.5">
                <div className="flex items-center justify-between gap-3">
                    <div className="flex items-center gap-2 min-w-0 flex-1">
                        <Sparkles className="w-4 h-4 text-emerald-600 animate-spin shrink-0" />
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
                    <div className="w-full h-2 rounded-full bg-emerald-100 overflow-hidden">
                        <div
                            className="h-full bg-emerald-600 rounded-full transition-all duration-500 ease-out"
                            style={{ width: `${progressPercent}%` }}
                        />
                    </div>
                    <div className="flex items-center justify-between text-[11px] text-slate-500">
                        <span className="inline-flex items-center gap-1">
                            <Layers className="w-3 h-3 text-emerald-600 shrink-0" />
                            <span>Xem trước thẻ trực tiếp</span>
                        </span>
                        {resolvedTotal && (
                            <span className="font-semibold text-emerald-700 tabular-nums">
                                {effectiveCompleted}/{resolvedTotal} thẻ
                            </span>
                        )}
                    </div>
                </div>
            </div>

            {/* Live Flashcard Previews + Skeletons */}
            <div className="max-h-[320px] overflow-y-auto space-y-2.5 pr-1">
                {items.map((card, idx) => (
                    <div
                        key={`preview-fc-${idx}`}
                        className="animate-live-item p-3.5 rounded-xl border border-slate-200 bg-white shadow-sm space-y-2 text-xs"
                    >
                        <div className="flex items-center justify-between">
                            <Badge variant="success" className="text-[10px] px-1.5 py-0.5">
                                Thẻ #{idx + 1}
                            </Badge>
                        </div>
                        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                            <div className="p-2.5 rounded-lg bg-slate-50 border border-slate-100 space-y-1">
                                <span className="text-[10px] font-semibold uppercase text-slate-400 block">
                                    Mặt trước
                                </span>
                                <p className="text-slate-900 font-medium leading-relaxed">
                                    {card.front}
                                </p>
                            </div>
                            <div className="p-2.5 rounded-lg bg-emerald-50/40 border border-emerald-100/80 space-y-1">
                                <span className="text-[10px] font-semibold uppercase text-emerald-600 block">
                                    Mặt sau
                                </span>
                                <p className="text-slate-700 leading-relaxed">
                                    {card.back}
                                </p>
                            </div>
                        </div>
                    </div>
                ))}

                {Array.from({ length: skeletonCount }).map((_, skIdx) => (
                    <div
                        key={`fc-skeleton-${skIdx}`}
                        className="p-3.5 rounded-xl border border-dashed border-slate-200 bg-slate-50/60 space-y-2 animate-pulse"
                    >
                        <div className="h-4 w-14 rounded bg-slate-200" />
                        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                            <div className="h-14 rounded-lg bg-slate-200/70" />
                            <div className="h-14 rounded-lg bg-slate-200/70" />
                        </div>
                    </div>
                ))}
            </div>
        </div>
    );
};

export default FlashcardLivePreview;
