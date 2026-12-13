import React, { useEffect, useState } from "react";
import { AlertTriangle, Check, Plus, Trash2 } from "lucide-react";
import { toast } from "sonner";
import quizService from "../../services/quizService";
import {
    QuizDifficulty,
    QuizSummary,
    UpdateQuizOptionInput,
    UpdateQuizQuestionInput
} from "../../types";
import { Button } from "../ui/button";
import { Input } from "../ui/input";
import {
    Dialog,
    DialogContent,
    DialogFooter,
    DialogHeader,
    DialogTitle
} from "../ui/dialog";
import { LoadingState } from "../common/LoadingState";
import { ErrorBanner } from "../common/ErrorBanner";
import { getFriendlyErrorMessage } from "../../utils/errorMessages";

interface EditableOption extends UpdateQuizOptionInput {
    localKey: string;
}

interface EditableQuestion {
    localKey: string;
    id?: number;
    content: string;
    explanation: string;
    options: EditableOption[];
}

interface QuizEditModalProps {
    open: boolean;
    onOpenChange: (open: boolean) => void;
    quiz: QuizSummary | null;
    onSaved: (updated: QuizSummary) => void;
}

const OPTION_LABELS = ["A", "B", "C", "D", "E", "F", "G", "H"];

function createDefaultQuestion(): EditableQuestion {
    const uid = `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
    return {
        localKey: uid,
        content: "",
        explanation: "",
        options: [
            { localKey: `${uid}-0`, label: "A", content: "", correct: true },
            { localKey: `${uid}-1`, label: "B", content: "", correct: false },
            { localKey: `${uid}-2`, label: "C", content: "", correct: false },
            { localKey: `${uid}-3`, label: "D", content: "", correct: false }
        ]
    };
}

function normalizeLabels(options: EditableOption[]): EditableOption[] {
    return options.map((opt, idx) => ({
        ...opt,
        label: OPTION_LABELS[idx] ?? String(idx + 1)
    }));
}

export const QuizEditModal: React.FC<QuizEditModalProps> = ({
    open,
    onOpenChange,
    quiz,
    onSaved
}) => {
    const [title, setTitle] = useState<string>("");
    const [difficulty, setDifficulty] = useState<QuizDifficulty>("MEDIUM");
    const [version, setVersion] = useState<number>(0);
    const [questions, setQuestions] = useState<EditableQuestion[]>([]);
    const [isLoading, setIsLoading] = useState<boolean>(false);
    const [isSaving, setIsSaving] = useState<boolean>(false);
    const [loadError, setLoadError] = useState<string | null>(null);
    const [answersAvailable, setAnswersAvailable] = useState<boolean>(true);

    const loadQuizForEdit = async (target: QuizSummary) => {
        setTitle(target.title);
        setDifficulty(target.difficulty);
        setVersion(target.version);
        setLoadError(null);
        setAnswersAvailable(true);
        setIsLoading(true);
        try {
            const { detail, answersAvailable: hasAnswers } = await quizService.previewQuiz(target.id);
            setAnswersAvailable(hasAnswers);
            setTitle(detail.title);
            setDifficulty(detail.difficulty);
            setVersion(detail.version);
            setQuestions(
                detail.questions.map((q) => ({
                    localKey: `q-${q.id}`,
                    id: q.id,
                    content: q.content,
                    explanation: q.explanation ?? "",
                    options: normalizeLabels(
                        q.options.map((opt) => ({
                            localKey: `opt-${opt.id}`,
                            id: opt.id,
                            label: opt.label,
                            content: opt.content,
                            correct: opt.correct === true
                        }))
                    )
                }))
            );
        } catch (err: unknown) {
            setLoadError(
                getFriendlyErrorMessage(err, "Không thể tải dữ liệu bộ câu hỏi để chỉnh sửa.")
            );
        } finally {
            setIsLoading(false);
        }
    };

    useEffect(() => {
        if (open && quiz) {
            void loadQuizForEdit(quiz);
        }
    }, [open, quiz?.id]);

    const handleQuestionChange = (qIdx: number, field: "content" | "explanation", value: string) => {
        setQuestions((prev) =>
            prev.map((q, idx) => (idx === qIdx ? { ...q, [field]: value } : q))
        );
    };

    const handleAddQuestion = () => {
        setQuestions((prev) => [...prev, createDefaultQuestion()]);
    };

    const handleRemoveQuestion = (qIdx: number) => {
        if (questions.length <= 1) return;
        setQuestions((prev) => prev.filter((_, idx) => idx !== qIdx));
    };

    const handleOptionContentChange = (qIdx: number, optIdx: number, content: string) => {
        setQuestions((prev) =>
            prev.map((q, idx) =>
                idx === qIdx
                    ? {
                          ...q,
                          options: q.options.map((opt, oIdx) =>
                              oIdx === optIdx ? { ...opt, content } : opt
                          )
                      }
                    : q
            )
        );
    };

    const handleToggleOptionCorrect = (qIdx: number, optIdx: number) => {
        setQuestions((prev) =>
            prev.map((q, idx) => {
                if (idx !== qIdx) return q;
                return {
                    ...q,
                    options: q.options.map((opt, oIdx) =>
                        oIdx === optIdx ? { ...opt, correct: !opt.correct } : opt
                    )
                };
            })
        );
    };

    const handleAddOption = (qIdx: number) => {
        setQuestions((prev) =>
            prev.map((q, idx) => {
                if (idx !== qIdx || q.options.length >= OPTION_LABELS.length) return q;
                const nextIdx = q.options.length;
                const nextOptions = normalizeLabels([
                    ...q.options,
                    {
                        localKey: `opt-new-${Date.now()}-${nextIdx}`,
                        label: OPTION_LABELS[nextIdx] ?? String(nextIdx + 1),
                        content: "",
                        correct: false
                    }
                ]);
                return { ...q, options: nextOptions };
            })
        );
    };

    const handleRemoveOption = (qIdx: number, optIdx: number) => {
        setQuestions((prev) =>
            prev.map((q, idx) => {
                if (idx !== qIdx || q.options.length <= 2) return q;
                return {
                    ...q,
                    options: normalizeLabels(q.options.filter((_, oIdx) => oIdx !== optIdx))
                };
            })
        );
    };

    const handleSubmit = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!quiz) return;

        if (!title.trim()) {
            toast.error("Tiêu đề bộ câu hỏi Quiz không được để trống.");
            return;
        }

        if (!answersAvailable) {
            try {
                setIsSaving(true);
                const updated = await quizService.updateQuiz(quiz.id, {
                    title: title.trim(),
                    difficulty,
                    version
                });
                toast.success("Đã cập nhật tiêu đề và độ khó Quiz!");
                onSaved(updated);
                onOpenChange(false);
            } catch (err: unknown) {
                toast.error(getFriendlyErrorMessage(err, "Cập nhật bộ câu hỏi Quiz thất bại."));
            } finally {
                setIsSaving(false);
            }
            return;
        }

        if (questions.length === 0) {
            toast.error("Bộ câu hỏi phải có ít nhất 1 câu hỏi.");
            return;
        }

        for (let i = 0; i < questions.length; i++) {
            const q = questions[i];
            if (!q.content.trim()) {
                toast.error(`Câu ${i + 1}: Nội dung câu hỏi không được để trống.`);
                return;
            }
            if (q.options.length < 2) {
                toast.error(`Câu ${i + 1}: Cần ít nhất 2 lựa chọn đáp án.`);
                return;
            }
            for (let j = 0; j < q.options.length; j++) {
                if (!q.options[j].content.trim()) {
                    toast.error(`Câu ${i + 1} - Đáp án ${q.options[j].label}: Nội dung không được để trống.`);
                    return;
                }
            }
            if (!q.options.some((opt) => opt.correct)) {
                toast.error(`Câu ${i + 1}: Vui lòng chọn ít nhất 1 đáp án đúng.`);
                return;
            }
        }

        const payloadQuestions: UpdateQuizQuestionInput[] = questions.map((q) => ({
            id: q.id,
            content: q.content.trim(),
            explanation: q.explanation.trim() || null,
            options: normalizeLabels(q.options).map((opt) => ({
                id: opt.id,
                label: opt.label,
                content: opt.content.trim(),
                correct: opt.correct
            }))
        }));

        try {
            setIsSaving(true);
            const updated = await quizService.updateQuiz(quiz.id, {
                title: title.trim(),
                difficulty,
                version,
                questions: payloadQuestions
            });
            toast.success("Đã cập nhật bộ câu hỏi Quiz!");
            onSaved(updated);
            onOpenChange(false);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Cập nhật bộ câu hỏi Quiz thất bại."));
        } finally {
            setIsSaving(false);
        }
    };

    return (
        <Dialog open={open} onOpenChange={onOpenChange}>
            <DialogContent className="max-w-3xl max-h-[90vh] flex flex-col">
                <DialogHeader className="shrink-0 border-b border-slate-100 pb-3 mb-0">
                    <DialogTitle className="text-lg font-bold text-slate-900 pr-6">
                        Chỉnh sửa bộ câu hỏi Quiz
                    </DialogTitle>
                </DialogHeader>

                <form onSubmit={handleSubmit} className="flex flex-1 flex-col min-h-0">
                    <div className="flex-1 overflow-y-auto py-4 pr-1 space-y-4">
                        {isLoading ? (
                            <LoadingState label="Đang tải dữ liệu bộ câu hỏi..." />
                        ) : loadError ? (
                            <ErrorBanner
                                title="Không thể tải bộ câu hỏi Quiz"
                                message={loadError}
                                onRetry={quiz ? () => void loadQuizForEdit(quiz) : undefined}
                            />
                        ) : (
                            <>
                                {!answersAvailable && (
                                    <div className="flex items-start gap-2.5 rounded-lg border border-amber-200 bg-amber-50 px-3.5 py-2.5 text-xs text-amber-900">
                                        <AlertTriangle className="h-4 w-4 shrink-0 text-amber-600 mt-0.5" />
                                        <div className="space-y-0.5">
                                            <p className="font-semibold">
                                                Backend đang chạy phiên bản cũ nên chưa trả về đáp án đúng và giải thích.
                                            </p>
                                            <p className="text-amber-800">
                                                Vui lòng khởi động lại tiến trình Backend để bật chế độ chỉnh sửa đầy đủ câu hỏi và đáp án. Hiện tại bạn chỉ có thể sửa tiêu đề và độ khó.
                                            </p>
                                        </div>
                                    </div>
                                )}

                                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                                    <div className="sm:col-span-2 space-y-1">
                                        <label className="text-xs font-semibold text-slate-700">
                                            Tiêu đề bộ câu hỏi <span className="text-rose-500">*</span>
                                        </label>
                                        <Input
                                            value={title}
                                            onChange={(e) => setTitle(e.target.value)}
                                            placeholder="Nhập tiêu đề bộ câu hỏi..."
                                            disabled={isSaving}
                                            required
                                        />
                                    </div>
                                    <div className="space-y-1">
                                        <label className="text-xs font-semibold text-slate-700">
                                            Độ khó
                                        </label>
                                        <select
                                            value={difficulty}
                                            onChange={(e) =>
                                                setDifficulty(e.target.value as QuizDifficulty)
                                            }
                                            disabled={isSaving}
                                            className="w-full h-10 text-sm rounded-md border border-[#E2E8F0] px-3 bg-white focus:outline-none focus:ring-2 focus:ring-[#2563EB]"
                                        >
                                            <option value="EASY">Dễ</option>
                                            <option value="MEDIUM">Trung bình</option>
                                            <option value="HARD">Khó</option>
                                        </select>
                                    </div>
                                </div>

                                <div className="space-y-4">
                                    {questions.map((q, qIdx) => (
                                        <fieldset
                                            key={q.localKey}
                                            disabled={!answersAvailable || isSaving}
                                            className="rounded-xl border border-slate-200 bg-slate-50/40 p-4 space-y-3 disabled:opacity-70"
                                        >
                                            <div className="flex items-center justify-between gap-2">
                                                <span className="text-xs font-bold text-primary uppercase tracking-wider">
                                                    Câu {qIdx + 1}
                                                </span>
                                                {questions.length > 1 && (
                                                    <button
                                                        type="button"
                                                        onClick={() => handleRemoveQuestion(qIdx)}
                                                        disabled={isSaving}
                                                        className="inline-flex items-center gap-1 text-xs font-medium text-rose-600 hover:underline disabled:opacity-50"
                                                    >
                                                        <Trash2 className="w-3.5 h-3.5 shrink-0" />
                                                        <span>Xóa câu hỏi</span>
                                                    </button>
                                                )}
                                            </div>

                                            <div className="space-y-1">
                                                <label className="text-xs font-medium text-slate-700">
                                                    Nội dung câu hỏi <span className="text-rose-500">*</span>
                                                </label>
                                                <textarea
                                                    value={q.content}
                                                    onChange={(e) =>
                                                        handleQuestionChange(qIdx, "content", e.target.value)
                                                    }
                                                    rows={2}
                                                    disabled={isSaving}
                                                    placeholder="Nhập nội dung câu hỏi..."
                                                    className="w-full rounded-md border border-[#E2E8F0] bg-white p-2.5 text-sm text-slate-900 focus:outline-none focus:ring-2 focus:ring-[#2563EB] resize-y"
                                                />
                                            </div>

                                            <div className="space-y-2">
                                                <div className="flex items-center justify-between">
                                                    <span className="text-xs font-medium text-slate-700">
                                                        Các lựa chọn (bấm nút tròn để chọn đáp án đúng)
                                                    </span>
                                                    {q.options.length < OPTION_LABELS.length && (
                                                        <button
                                                            type="button"
                                                            onClick={() => handleAddOption(qIdx)}
                                                            disabled={isSaving}
                                                            className="inline-flex items-center gap-1 text-[11px] font-semibold text-primary hover:underline disabled:opacity-50"
                                                        >
                                                            <Plus className="w-3 h-3 shrink-0" />
                                                            <span>Thêm đáp án</span>
                                                        </button>
                                                    )}
                                                </div>

                                                <div className="space-y-2">
                                                    {q.options.map((opt, optIdx) => (
                                                        <div
                                                            key={opt.localKey}
                                                            className="flex items-center gap-2"
                                                        >
                                                            <button
                                                                type="button"
                                                                onClick={() =>
                                                                    handleToggleOptionCorrect(qIdx, optIdx)
                                                                }
                                                                disabled={isSaving}
                                                                title={
                                                                    opt.correct
                                                                        ? "Đang là đáp án đúng (bấm để bỏ)"
                                                                        : "Đánh dấu là đáp án đúng"
                                                                }
                                                                aria-label={`Đánh dấu đáp án ${opt.label} là đúng`}
                                                                className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-full border text-xs font-bold transition-colors ${
                                                                    opt.correct
                                                                        ? "border-emerald-600 bg-emerald-600 text-white"
                                                                        : "border-slate-300 bg-white text-slate-600 hover:border-emerald-500"
                                                                }`}
                                                            >
                                                                {opt.correct ? (
                                                                    <Check className="h-3.5 w-3.5" />
                                                                ) : (
                                                                    opt.label
                                                                )}
                                                            </button>

                                                            <span className="w-5 text-xs font-bold text-slate-600 shrink-0">
                                                                {opt.label}.
                                                            </span>

                                                            <Input
                                                                value={opt.content}
                                                                onChange={(e) =>
                                                                    handleOptionContentChange(
                                                                        qIdx,
                                                                        optIdx,
                                                                        e.target.value
                                                                    )
                                                                }
                                                                placeholder={`Nội dung đáp án ${opt.label}...`}
                                                                disabled={isSaving}
                                                                className={`h-9 text-xs flex-1 ${
                                                                    opt.correct
                                                                        ? "border-emerald-300 bg-emerald-50/40"
                                                                        : "bg-white"
                                                                }`}
                                                            />

                                                            {q.options.length > 2 && (
                                                                <button
                                                                    type="button"
                                                                    onClick={() =>
                                                                        handleRemoveOption(qIdx, optIdx)
                                                                    }
                                                                    disabled={isSaving}
                                                                    title="Xóa đáp án"
                                                                    className="p-1.5 text-slate-400 hover:text-rose-600 disabled:opacity-50"
                                                                >
                                                                    <Trash2 className="h-3.5 w-3.5" />
                                                                </button>
                                                            )}
                                                        </div>
                                                    ))}
                                                </div>
                                            </div>

                                            <div className="space-y-1">
                                                <label className="text-xs font-medium text-slate-700">
                                                    Giải thích đáp án (tùy chọn)
                                                </label>
                                                <Input
                                                    value={q.explanation}
                                                    onChange={(e) =>
                                                        handleQuestionChange(
                                                            qIdx,
                                                            "explanation",
                                                            e.target.value
                                                        )
                                                    }
                                                    placeholder="Nhập giải thích ngắn gọn vì sao đáp án này đúng..."
                                                    disabled={isSaving}
                                                    className="h-9 text-xs bg-white"
                                                />
                                            </div>
                                        </fieldset>
                                    ))}
                                </div>

                                <Button
                                    type="button"
                                    variant="outline"
                                    size="sm"
                                    onClick={handleAddQuestion}
                                    disabled={isSaving || !answersAvailable}
                                    className="w-full gap-1.5 border-dashed"
                                >
                                    <Plus className="w-4 h-4 shrink-0" />
                                    <span>Thêm câu hỏi mới</span>
                                </Button>
                            </>
                        )}
                    </div>

                    <DialogFooter className="shrink-0 border-t border-slate-100 pt-3">
                        <Button
                            type="button"
                            variant="outline"
                            onClick={() => onOpenChange(false)}
                            disabled={isSaving}
                        >
                            Hủy
                        </Button>
                        <Button
                            type="submit"
                            isLoading={isSaving}
                            disabled={isLoading || Boolean(loadError)}
                        >
                            Lưu thay đổi
                        </Button>
                    </DialogFooter>
                </form>
            </DialogContent>
        </Dialog>
    );
};

export default QuizEditModal;
