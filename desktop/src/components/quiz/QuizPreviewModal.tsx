import React, { useEffect, useState } from "react";
import { CheckCircle2, FileQuestion, AlertCircle } from "lucide-react";
import quizService from "../../services/quizService";
import { QuizDetail } from "../../types";
import {
    Dialog,
    DialogContent,
    DialogHeader,
    DialogTitle,
    DialogFooter
} from "../ui/dialog";
import { Badge } from "../ui/badge";
import { Button } from "../ui/button";
import { LoadingState } from "../common/LoadingState";
import { ErrorBanner } from "../common/ErrorBanner";
import { getQuizDifficultyLabel } from "../../utils/displayLabels";
import { getFriendlyErrorMessage } from "../../utils/errorMessages";

export interface QuizPreviewModalProps {
    open: boolean;
    onOpenChange: (open: boolean) => void;
    quizId: number | null;
    fallbackTitle?: string;
}

export const QuizPreviewModal: React.FC<QuizPreviewModalProps> = ({
    open,
    onOpenChange,
    quizId,
    fallbackTitle
}) => {
    const [detail, setDetail] = useState<QuizDetail | null>(null);
    const [answersAvailable, setAnswersAvailable] = useState<boolean>(true);
    const [isLoading, setIsLoading] = useState<boolean>(false);
    const [error, setError] = useState<string | null>(null);

    const loadPreview = async (id: number) => {
        try {
            setIsLoading(true);
            setError(null);
            const res = await quizService.previewQuiz(id);
            setDetail(res.detail);
            setAnswersAvailable(res.answersAvailable);
        } catch (err: unknown) {
            setError(getFriendlyErrorMessage(err, "Không thể tải nội dung đề Quiz."));
        } finally {
            setIsLoading(false);
        }
    };

    useEffect(() => {
        if (open && quizId) {
            void loadPreview(quizId);
        } else if (!open) {
            setDetail(null);
            setError(null);
        }
    }, [open, quizId]);

    return (
        <Dialog open={open} onOpenChange={onOpenChange}>
            <DialogContent className="max-w-3xl max-h-[85vh] overflow-y-auto">
                <DialogHeader>
                    <DialogTitle className="text-lg font-bold text-slate-900 flex items-center gap-2">
                        <FileQuestion className="w-5 h-5 text-violet-600 shrink-0" />
                        <span className="min-w-0 flex-1 truncate">
                            {detail?.title || fallbackTitle || "Xem trước đề Quiz"}
                        </span>
                    </DialogTitle>
                    {detail && (
                        <div className="flex flex-wrap items-center gap-2 pt-1.5 text-xs">
                            <Badge variant="outline" className="bg-indigo-50 text-indigo-700 border-indigo-200/80 font-semibold">
                                {detail.questions.length} câu hỏi
                            </Badge>
                            <Badge
                                variant={
                                    detail.difficulty === "EASY"
                                        ? "success"
                                        : detail.difficulty === "HARD"
                                        ? "danger"
                                        : "warning"
                                }
                                className="text-[11px] font-semibold"
                            >
                                {getQuizDifficultyLabel(detail.difficulty)}
                            </Badge>
                        </div>
                    )}
                </DialogHeader>

                <div className="py-2 space-y-4">
                    {isLoading ? (
                        <LoadingState label="Đang tải câu hỏi và đáp án Quiz..." />
                    ) : error ? (
                        <ErrorBanner
                            title="Lỗi tải đề Quiz"
                            message={error}
                            onRetry={quizId ? () => void loadPreview(quizId) : undefined}
                        />
                    ) : !detail || detail.questions.length === 0 ? (
                        <p className="text-sm text-slate-500 text-center py-8">
                            Bộ câu hỏi này chưa có câu hỏi nào.
                        </p>
                    ) : (
                        <>
                            {!answersAvailable && (
                                <div className="flex items-start gap-2 p-3 rounded-lg bg-amber-50 border border-amber-200 text-xs text-amber-800">
                                    <AlertCircle className="w-4 h-4 shrink-0 mt-0.5 text-amber-600" />
                                    <span>
                                        Backend hiện chưa trả về cờ đáp án đúng cho API xem trước này. Vui lòng khởi động lại backend mới nhất để xem đầy đủ đáp án.
                                    </span>
                                </div>
                            )}

                            <div className="space-y-3">
                                {detail.questions.map((q, idx) => (
                                    <div
                                        key={q.id}
                                        className="p-4 rounded-xl border border-slate-200 bg-white space-y-2.5"
                                    >
                                        <div className="flex items-start justify-between gap-2">
                                            <p className="text-sm font-semibold text-slate-900 min-w-0 flex-1">
                                                Câu {idx + 1}: {q.content}
                                            </p>
                                            {q.type === "MULTI_CHOICE" && (
                                                <Badge variant="outline" className="text-[10px] shrink-0 bg-violet-50 text-violet-700 border-violet-200">
                                                    Chọn nhiều
                                                </Badge>
                                            )}
                                        </div>

                                        <div className="space-y-1.5">
                                            {q.options.map((opt) => {
                                                const isCorrect = Boolean(opt.correct);
                                                return (
                                                    <div
                                                        key={opt.id}
                                                        className={`flex items-start justify-between gap-2 px-3 py-2 rounded-lg border text-xs ${
                                                            isCorrect
                                                                ? "border-emerald-400 bg-emerald-50 text-emerald-900 font-medium"
                                                                : "border-slate-200 bg-slate-50/50 text-slate-700"
                                                        }`}
                                                    >
                                                        <span className="min-w-0 flex-1">
                                                            <strong className="mr-1.5">{opt.label}.</strong>
                                                            {opt.content}
                                                        </span>
                                                        {isCorrect && (
                                                            <span className="inline-flex items-center gap-1 text-[11px] font-semibold text-emerald-700 shrink-0 whitespace-nowrap">
                                                                <CheckCircle2 className="w-3.5 h-3.5 shrink-0" />
                                                                Đáp án đúng
                                                            </span>
                                                        )}
                                                    </div>
                                                );
                                            })}
                                        </div>

                                        {q.explanation && (
                                            <div className="p-2.5 rounded-lg bg-sky-50 border border-sky-200/70 text-xs text-sky-900">
                                                <strong className="mr-1">Giải thích:</strong>
                                                {q.explanation}
                                            </div>
                                        )}
                                    </div>
                                ))}
                            </div>
                        </>
                    )}
                </div>

                <DialogFooter>
                    <Button type="button" variant="outline" onClick={() => onOpenChange(false)}>
                        Đóng
                    </Button>
                </DialogFooter>
            </DialogContent>
        </Dialog>
    );
};

export default QuizPreviewModal;
