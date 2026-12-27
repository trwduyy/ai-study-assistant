import React, { useEffect, useState, useRef } from "react";
import { useParams, useNavigate } from "react-router-dom";
import {
    ClipboardList,
    Clock,
    Paperclip,
    Download,
    CheckCircle2,
    AlertCircle,
    ArrowLeft,
    Send,
    Edit3,
    RotateCcw,
    Award,
    FileText,
    Calendar,
    Users,
    UploadCloud,
    X,
    ChevronDown,
    ChevronUp,
    Eye
} from "lucide-react";
import { toast } from "sonner";
import { assignmentService } from "../services/assignmentService";
import {
    Assignment,
    Submission,
    SubmissionSummary,
    SubmissionStatus,
    GradeSubmissionRequest,
    StartAssignmentQuizResponse
} from "../types";
import { useAuth } from "../contexts/AuthContext";
import { Button } from "../components/ui/button";
import { Input } from "../components/ui/input";
import { Badge } from "../components/ui/badge";
import { Card, CardContent, CardHeader, CardTitle } from "../components/ui/card";
import {
    Dialog,
    DialogContent,
    DialogHeader,
    DialogTitle,
    DialogFooter
} from "../components/ui/dialog";
import { LoadingState } from "../components/common/LoadingState";
import { ErrorBanner } from "../components/common/ErrorBanner";
import { QuizPreviewModal } from "../components/quiz/QuizPreviewModal";
import { formatDateTime, formatShortDateTime } from "../utils/dateFormat";
import { formatFileSize } from "../utils/displayLabels";
import { getFriendlyErrorMessage } from "../utils/errorMessages";
import { EmptyState } from "../components/common/EmptyState";

export const AssignmentDetailPage: React.FC = () => {
    const { assignmentId } = useParams<{ assignmentId: string }>();
    const numericAssignmentId = Number(assignmentId);
    const navigate = useNavigate();
    const { user } = useAuth();
    const isTeacher = user?.role === "TEACHER" || user?.role === "ADMIN";

    const [assignment, setAssignment] = useState<Assignment | null>(null);
    const [isLoading, setIsLoading] = useState<boolean>(true);
    const [error, setError] = useState<string | null>(null);
    const [downloadingAttachmentId, setDownloadingAttachmentId] = useState<number | null>(null);
    const [downloadingSubmissionFileId, setDownloadingSubmissionFileId] = useState<number | null>(null);
    const [isInstructionsCollapsed, setIsInstructionsCollapsed] = useState<boolean>(() => isTeacher);
    const [isQuizPreviewOpen, setIsQuizPreviewOpen] = useState<boolean>(false);

    // Student View State
    const [mySubmission, setMySubmission] = useState<Submission | null>(null);
    const [textAnswer, setTextAnswer] = useState<string>("");
    const [selectedFiles, setSelectedFiles] = useState<File[]>([]);
    const [isSubmitting, setIsSubmitting] = useState<boolean>(false);
    // Keep idempotency key unchanged on network retry
    const idempotencyKeyRef = useRef<string>(crypto.randomUUID());

    // Quiz Assignment Student State
    const [quizAttempt, setQuizAttempt] = useState<StartAssignmentQuizResponse | null>(null);
    const [isStartingQuiz, setIsStartingQuiz] = useState<boolean>(false);
    const [quizAnswers, setQuizAnswers] = useState<Record<number, number[]>>({});
    const quizStartTimeRef = useRef<number | null>(null);

    // Teacher View State (Submissions list)
    const [submissions, setSubmissions] = useState<SubmissionSummary[]>([]);
    const [isSubmissionsLoading, setIsSubmissionsLoading] = useState<boolean>(false);
    const [statusFilter, setStatusFilter] = useState<SubmissionStatus | "ALL">("ALL");
    const [lateFilter, setLateFilter] = useState<boolean | undefined>(undefined);

    // Teacher Submission Detail Modal
    const [selectedSubmissionDetail, setSelectedSubmissionDetail] = useState<Submission | null>(null);
    const [isSubmissionDetailOpen, setIsSubmissionDetailOpen] = useState<boolean>(false);
    const [isLoadingSubmissionDetail, setIsLoadingSubmissionDetail] = useState<boolean>(false);

    // Teacher Grade Modal
    const [selectedSubForGrade, setSelectedSubForGrade] = useState<SubmissionSummary | null>(null);
    const [gradingSubmissionDetail, setGradingSubmissionDetail] = useState<Submission | null>(null);
    const [isLoadingGradingDetail, setIsLoadingGradingDetail] = useState<boolean>(false);
    const [gradeScore, setGradeScore] = useState<number>(0);
    const [gradeFeedback, setGradeFeedback] = useState<string>("");
    const [isGrading, setIsGrading] = useState<boolean>(false);

    // Teacher Reopen Modal
    const [selectedSubForReopen, setSelectedSubForReopen] = useState<SubmissionSummary | null>(null);
    const [reopenReason, setReopenReason] = useState<string>("");
    const [isReopening, setIsReopening] = useState<boolean>(false);

    const fetchAssignmentData = async () => {
        if (!numericAssignmentId) return;
        try {
            setIsLoading(true);
            const data = await assignmentService.getAssignmentDetail(numericAssignmentId);
            setAssignment(data);

            if (!isTeacher) {
                const sub = await assignmentService.getMySubmission(numericAssignmentId);
                setMySubmission(sub);
                if (sub?.textAnswer) {
                    setTextAnswer(sub.textAnswer);
                }
            } else {
                void fetchSubmissionsList();
            }

            setError(null);
        } catch (err: unknown) {
            setError(getFriendlyErrorMessage(err, "Không thể tải thông tin bài tập."));
        } finally {
            setIsLoading(false);
        }
    };

    const fetchSubmissionsList = async () => {
        if (!numericAssignmentId) return;
        try {
            setIsSubmissionsLoading(true);
            const res = await assignmentService.getSubmissions(numericAssignmentId, {
                status:
                    statusFilter === "ALL" || statusFilter === "GRADED"
                        ? undefined
                        : statusFilter,
                late: lateFilter
            });
            const filteredItems =
                statusFilter === "GRADED"
                    ? res.items.filter(
                          (item) =>
                              item.status === "GRADED" ||
                              (item.status === "RETURNED" && typeof item.score === "number")
                      )
                    : res.items;
            setSubmissions(filteredItems);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Lỗi tải danh sách bài nộp."));
        } finally {
            setIsSubmissionsLoading(false);
        }
    };

    useEffect(() => {
        void fetchAssignmentData();
    }, [numericAssignmentId]);

    useEffect(() => {
        if (isTeacher && assignment) {
            void fetchSubmissionsList();
        }
    }, [statusFilter, lateFilter]);

    // Student: Submit Assignment
    const handleDownloadAttachment = async (attachmentId: number, fileName: string) => {
        if (!assignment) return;
        try {
            setDownloadingAttachmentId(attachmentId);
            await assignmentService.downloadAttachment(assignment.id, attachmentId, fileName);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể tải tệp đính kèm đề bài."));
        } finally {
            setDownloadingAttachmentId(null);
        }
    };

    const handleDownloadSubmissionFile = async (
        submissionId: number,
        fileId: number,
        fileName: string
    ) => {
        try {
            setDownloadingSubmissionFileId(fileId);
            await assignmentService.downloadSubmissionFile(submissionId, fileId, fileName);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể tải tệp bài nộp."));
        } finally {
            setDownloadingSubmissionFileId(null);
        }
    };

    const handleOpenSubmissionDetail = async (submissionId: number) => {
        setIsSubmissionDetailOpen(true);
        setSelectedSubmissionDetail(null);
        setIsLoadingSubmissionDetail(true);
        try {
            const detail = await assignmentService.getSubmissionDetail(submissionId);
            setSelectedSubmissionDetail(detail);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể tải chi tiết bài nộp."));
            setIsSubmissionDetailOpen(false);
        } finally {
            setIsLoadingSubmissionDetail(false);
        }
    };

    const handleOpenGradeModal = async (sub: SubmissionSummary) => {
        setSelectedSubForGrade(sub);
        setGradeScore(sub.score ?? 0);
        setGradeFeedback("");
        setGradingSubmissionDetail(null);
        setIsLoadingGradingDetail(true);
        try {
            const detail = await assignmentService.getSubmissionDetail(sub.id);
            setGradingSubmissionDetail(detail);
            if (detail.feedback) {
                setGradeFeedback(detail.feedback);
            }
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể tải nội dung bài nộp."));
        } finally {
            setIsLoadingGradingDetail(false);
        }
    };

    const handleSubmitAssignment = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!textAnswer.trim() && selectedFiles.length === 0) {
            toast.error("Vui lòng nhập câu trả lời hoặc đính kèm tệp bài làm.");
            return;
        }

        try {
            setIsSubmitting(true);
            const sub = await assignmentService.submitAssignment(
                numericAssignmentId,
                textAnswer.trim() || undefined,
                selectedFiles,
                idempotencyKeyRef.current
            );

            // Successfully submitted -> reset key for any future new submission
            idempotencyKeyRef.current = crypto.randomUUID();
            setMySubmission(sub);
            setSelectedFiles([]);
            toast.success("Nộp bài tập thành công!");
        } catch (err: unknown) {
            // Do NOT reset idempotencyKeyRef.current so retry keeps the same key
            toast.error(getFriendlyErrorMessage(err, "Nộp bài thất bại. Bạn có thể nhấn thử lại."));
        } finally {
            setIsSubmitting(false);
        }
    };

    const handleStartQuiz = async () => {
        if (!numericAssignmentId) return;
        try {
            setIsStartingQuiz(true);
            const data = await assignmentService.startQuizAttempt(numericAssignmentId);
            setQuizAttempt(data);
            setQuizAnswers({});
            quizStartTimeRef.current = Date.now();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể bắt đầu làm bài tập Quiz."));
        } finally {
            setIsStartingQuiz(false);
        }
    };

    const handleSelectQuizOption = (questionId: number, optionId: number) => {
        if (isSubmitting) return;
        setQuizAnswers((prev) => ({
            ...prev,
            [questionId]: [optionId]
        }));
    };

    const handleSubmitQuiz = async () => {
        if (!quizAttempt || isSubmitting) return;
        try {
            setIsSubmitting(true);
            const durationSeconds = quizStartTimeRef.current
                ? Math.max(0, Math.floor((Date.now() - quizStartTimeRef.current) / 1000))
                : undefined;
            const formattedAnswers = Object.entries(quizAnswers).map(([qId, optIds]) => ({
                questionId: Number(qId),
                selectedOptionIds: optIds
            }));
            const result = await assignmentService.submitQuizAttempt(
                numericAssignmentId,
                quizAttempt.attemptId,
                {
                    answers: formattedAnswers,
                    durationSeconds,
                    version: quizAttempt.version
                },
                idempotencyKeyRef.current
            );
            idempotencyKeyRef.current = crypto.randomUUID();
            setQuizAttempt(null);
            if (typeof result.score === "number" && typeof result.correctCount === "number") {
                toast.success(`Hoàn thành Quiz! Điểm: ${result.score}/${result.maxScore} (${result.correctCount}/${result.totalQuestions} câu đúng)`);
            } else {
                toast.success("Đã nộp bài Quiz thành công! Giảng viên đang tạm ẩn điểm.");
            }
            await fetchAssignmentData();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Nộp bài Quiz thất bại. Bạn có thể thử lại."));
        } finally {
            setIsSubmitting(false);
        }
    };

    // Teacher: Grade Submission
    const handleGradeSubmit = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!selectedSubForGrade || !assignment) return;

        if (gradeScore < 0 || gradeScore > assignment.maxScore) {
            toast.error(`Điểm số phải nằm trong khoảng từ 0 đến ${assignment.maxScore}.`);
            return;
        }

        try {
            setIsGrading(true);
            await assignmentService.gradeSubmission(selectedSubForGrade.id, {
                score: Number(gradeScore),
                feedback: gradeFeedback.trim() || undefined,
                status: "GRADED"
            });

            toast.success("Đã chấm điểm và cập nhật bài nộp!");
            setSelectedSubForGrade(null);
            void fetchSubmissionsList();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Chấm điểm thất bại."));
        } finally {
            setIsGrading(false);
        }
    };

    // Teacher: Reopen Submission
    const handleReopenSubmit = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!selectedSubForReopen) return;

        try {
            setIsReopening(true);
            await assignmentService.reopenSubmission(selectedSubForReopen.id, {
                reason: reopenReason.trim() || undefined
            });

            toast.success("Đã mở lại quyền nộp bài cho sinh viên!");
            setSelectedSubForReopen(null);
            setReopenReason("");
            void fetchSubmissionsList();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Mở lại nộp bài thất bại."));
        } finally {
            setIsReopening(false);
        }
    };

    if (isLoading) {
        return <LoadingState label="Đang tải chi tiết bài tập..." />;
    }

    if (error || !assignment) {
        return (
            <ErrorBanner
                title="Lỗi tải bài tập"
                message={error || "Không tìm thấy bài tập được yêu cầu."}
                onRetry={fetchAssignmentData}
            />
        );
    }

    const now = new Date();
    const dueDate = new Date(assignment.dueAt);
    const isOverdue = now > dueDate;
    const isCanSubmit = !mySubmission || mySubmission.status === "REOPENED";

    const isReopenedSubmission = Boolean(
        mySubmission &&
            (mySubmission.reopened ||
                mySubmission.status === "REOPENED" ||
                (mySubmission.status === "RETURNED" &&
                    mySubmission.score === null &&
                    !mySubmission.gradedAt))
    );
    const isGradedOrReturnedSubmission = Boolean(
        mySubmission &&
            !isReopenedSubmission &&
            (mySubmission.status === "GRADED" || mySubmission.status === "RETURNED")
    );

    return (
        <div className="space-y-6 max-w-5xl mx-auto">
            {/* Header Navigation */}
            <div className="space-y-3 pb-4 border-b border-border">
                <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => navigate(`/classes/${assignment.classId}`)}
                    className="gap-1.5 text-xs text-slate-500 hover:text-slate-800 -ml-2 h-8"
                >
                    <ArrowLeft className="w-4 h-4 shrink-0" />
                    Quay lại lớp học
                </Button>

                <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-4">
                    <div className="space-y-1">
                        <div className="flex items-center gap-2 flex-wrap">
                            <span className="text-xs font-semibold text-primary uppercase tracking-wider">
                                Bài tập lớp học phần
                            </span>
                            {assignment.assignmentType === "QUIZ" && (
                                <Badge variant="secondary" className="text-xs bg-indigo-50 text-indigo-700 border-indigo-200 whitespace-nowrap shrink-0">
                                    Trắc nghiệm (Quiz)
                                </Badge>
                            )}
                            <Badge
                                variant={isOverdue ? "danger" : "secondary"}
                                className="text-xs whitespace-nowrap shrink-0"
                            >
                                {isOverdue ? "Đã hết hạn" : "Đang mở nộp"}
                            </Badge>
                        </div>
                        <h1 className="text-2xl font-bold tracking-tight text-foreground">
                            {assignment.title}
                        </h1>
                    </div>

                    <div className="flex items-center gap-2 shrink-0">
                        {isTeacher && assignment.assignmentType === "QUIZ" && assignment.quizId && (
                            <Button
                                type="button"
                                variant="outline"
                                size="sm"
                                onClick={() => setIsQuizPreviewOpen(true)}
                                className="gap-1.5 text-xs font-semibold border-violet-200 bg-violet-50 text-violet-700 hover:bg-violet-600 hover:text-white hover:border-violet-600 transition-colors"
                            >
                                <Eye className="w-4 h-4 shrink-0" />
                                <span>Xem đề Quiz</span>
                            </Button>
                        )}
                        <div className="text-right bg-slate-50 border border-slate-200 px-3 py-1.5 rounded-lg">
                            <p className="text-[11px] text-slate-500">Điểm tối đa</p>
                            <p className="text-lg font-bold text-slate-900">{assignment.maxScore}</p>
                        </div>
                    </div>
                </div>
            </div>

            {/* Assignment Info Card */}
            <Card className="border-slate-200 shadow-sm">
                <CardContent className="p-6 space-y-4">
                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-xs text-slate-600 pb-3 border-b border-slate-100">
                        <div className="flex items-center gap-2">
                            <Clock className="w-4 h-4 text-slate-400 shrink-0" />
                            <span className="min-w-0 flex-1">Hạn nộp: <strong>{formatDateTime(dueDate)}</strong></span>
                        </div>
                        <div className="flex items-center gap-2">
                            <Calendar className="w-4 h-4 text-slate-400 shrink-0" />
                            <span className="min-w-0 flex-1">Quy tắc nộp muộn: <strong>{assignment.allowLate ? "Cho phép nộp muộn" : "Khóa khi hết hạn"}</strong></span>
                        </div>
                    </div>

                    {/* Instructions */}
                    <div className="space-y-2">
                        <button
                            type="button"
                            onClick={() => setIsInstructionsCollapsed((prev) => !prev)}
                            className="w-full flex items-center justify-between text-left group"
                            aria-expanded={!isInstructionsCollapsed}
                        >
                            <h3 className="text-xs font-bold uppercase tracking-wider text-slate-500 group-hover:text-slate-700 transition-colors">
                                Yêu cầu & Hướng dẫn làm bài
                            </h3>
                            <span className="inline-flex items-center gap-1 text-xs font-medium text-slate-500 group-hover:text-slate-700 transition-colors whitespace-nowrap shrink-0">
                                {isInstructionsCollapsed ? (
                                    <>
                                        Mở rộng
                                        <ChevronDown className="w-4 h-4 shrink-0" />
                                    </>
                                ) : (
                                    <>
                                        Thu gọn
                                        <ChevronUp className="w-4 h-4 shrink-0" />
                                    </>
                                )}
                            </span>
                        </button>
                        {!isInstructionsCollapsed && (
                            <p className="text-sm text-slate-700 whitespace-pre-line leading-relaxed bg-slate-50 p-4 rounded-xl border border-slate-100">
                                {assignment.instructions || "Không có hướng dẫn bổ sung từ giảng viên."}
                            </p>
                        )}
                    </div>

                    {/* Attachments */}
                    {assignment.attachments && assignment.attachments.length > 0 && (
                        <div className="space-y-2 pt-2">
                            <h3 className="text-xs font-bold uppercase tracking-wider text-slate-500">
                                Tệp đính kèm đề bài
                            </h3>
                            <div className="flex flex-wrap gap-2">
                                {assignment.attachments.map((att) => (
                                    <button
                                        key={att.id}
                                        type="button"
                                        onClick={() => void handleDownloadAttachment(att.id, att.fileName)}
                                        disabled={downloadingAttachmentId === att.id}
                                        className="inline-flex items-center gap-2 px-3 py-2 rounded-lg bg-slate-100 hover:bg-slate-200 text-xs font-medium text-slate-800 whitespace-nowrap transition-colors disabled:opacity-50"
                                    >
                                        <Paperclip className="w-3.5 h-3.5 text-slate-500 shrink-0" />
                                        <span className="truncate max-w-[220px]">{att.fileName}</span>
                                        {typeof att.sizeBytes === "number" && (
                                            <span className="text-[11px] text-slate-400 shrink-0 tabular-nums">
                                                ({formatFileSize(att.sizeBytes)})
                                            </span>
                                        )}
                                        <Download className="w-3.5 h-3.5 text-primary ml-1 shrink-0" />
                                    </button>
                                ))}
                            </div>
                        </div>
                    )}
                </CardContent>
            </Card>

            {/* VIEW 1: STUDENT VIEW (SUBMIT OR VIEW GRADED RESULT) */}
            {!isTeacher && (
                <div className="space-y-6">
                    {/* Reopened for Resubmission Banner */}
                    {isReopenedSubmission && mySubmission && (
                        <Card className="border-amber-200 bg-amber-50/50 shadow-sm">
                            <CardContent className="p-6 space-y-3">
                                <div className="flex items-start sm:items-center justify-between gap-2 flex-wrap">
                                    <h3 className="text-base font-bold text-amber-950 flex items-center gap-2 min-w-0 flex-1">
                                        <RotateCcw className="w-5 h-5 text-amber-600 shrink-0" />
                                        <span>Giảng viên đã mở lại bài nộp — Yêu cầu nộp lại</span>
                                    </h3>
                                    <Badge variant="warning" className="text-xs font-semibold whitespace-nowrap shrink-0">
                                        Được mở lại nộp
                                    </Badge>
                                </div>
                                {mySubmission.feedback && (
                                    <div className="p-3.5 rounded-lg bg-white border border-amber-200 space-y-1">
                                        <p className="text-xs font-semibold text-slate-700">Yêu cầu của Giảng viên:</p>
                                        <p className="text-sm text-slate-800 whitespace-pre-line">
                                            {mySubmission.feedback}
                                        </p>
                                    </div>
                                )}
                            </CardContent>
                        </Card>
                    )}

                    {/* Graded & Returned Feedback Banner */}
                    {isGradedOrReturnedSubmission && mySubmission && (
                        <Card className="border-emerald-200 bg-emerald-50/40 shadow-sm">
                            <CardContent className="p-6 space-y-3">
                                <div className="flex items-start sm:items-center justify-between gap-2 flex-wrap">
                                    <h3 className="text-base font-bold text-emerald-950 flex items-center gap-2 min-w-0 flex-1">
                                        <Award className="w-5 h-5 text-emerald-600 shrink-0" />
                                        <span>Kết quả chấm bài của Giảng viên</span>
                                    </h3>
                                    <Badge variant="success" className="text-sm font-bold px-3 py-1 whitespace-nowrap shrink-0">
                                        {typeof mySubmission.score === "number"
                                            ? `Điểm: ${mySubmission.score} / ${assignment.maxScore}`
                                            : assignment.showScore === false
                                            ? "Giảng viên tạm ẩn điểm"
                                            : "Chưa chấm"}
                                    </Badge>
                                </div>
                                {assignment.showScore !== false && (
                                    <div className="p-3.5 rounded-lg bg-white border border-emerald-200 space-y-1">
                                        <p className="text-xs font-semibold text-slate-700">Lời nhận xét:</p>
                                        <p className="text-sm text-slate-800 whitespace-pre-line">
                                            {mySubmission.feedback || "Không có nhận xét chi tiết."}
                                        </p>
                                    </div>
                                )}
                            </CardContent>
                        </Card>
                    )}

                    {/* Submitted details card */}
                    {mySubmission && !isReopenedSubmission ? (
                        <Card className="border-slate-200 shadow-sm">
                            <CardHeader className="pb-3 border-b border-slate-100 flex flex-row items-center justify-between gap-3">
                                <div className="min-w-0 flex-1">
                                    <CardTitle className="text-base font-bold text-slate-900 flex items-center gap-2">
                                        <CheckCircle2 className="w-5 h-5 text-emerald-600 shrink-0" />
                                        <span>Bài làm của bạn đã được ghi nhận</span>
                                    </CardTitle>
                                    <p className="text-xs text-slate-500 mt-0.5">
                                        Nộp lúc: <strong>{formatDateTime(mySubmission.submittedAt)}</strong>
                                        {mySubmission.late && (
                                            <span className="text-amber-600 font-bold ml-2">(Nộp muộn)</span>
                                        )}
                                    </p>
                                </div>
                                <Badge
                                    variant={mySubmission.late ? "warning" : "success"}
                                    className="text-xs font-semibold whitespace-nowrap shrink-0"
                                >
                                    {mySubmission.late ? "Nộp muộn" : "Đúng hạn"}
                                </Badge>
                            </CardHeader>
                            <CardContent className="p-6 space-y-4">
                                {mySubmission.textAnswer && (
                                    <div className="space-y-1.5">
                                        <h4 className="text-xs font-bold uppercase tracking-wider text-slate-500">
                                            Nội dung câu trả lời
                                        </h4>
                                        <div className="p-4 rounded-xl bg-slate-50 border border-slate-100 text-sm text-slate-800 whitespace-pre-line leading-relaxed">
                                            {mySubmission.textAnswer}
                                        </div>
                                    </div>
                                )}

                                {mySubmission.quizAnswers && mySubmission.quizAnswers.length > 0 && (
                                    <div className="space-y-3 pt-2 border-t border-slate-100">
                                        <h4 className="text-xs font-bold uppercase tracking-wider text-slate-500">
                                            Đáp án & chi tiết bài làm Quiz ({mySubmission.quizAnswers.length} câu)
                                        </h4>
                                        <div className="space-y-3">
                                            {mySubmission.quizAnswers.map((q, idx) => {
                                                const selectedSet = new Set(q.selectedOptionIds || []);
                                                const isUnanswered = selectedSet.size === 0;
                                                return (
                                                    <div
                                                        key={q.questionId}
                                                        className={`p-4 rounded-xl border space-y-2.5 ${
                                                            q.correct
                                                                ? "border-emerald-200 bg-emerald-50/25"
                                                                : isUnanswered
                                                                ? "border-slate-200 bg-slate-50/50"
                                                                : "border-rose-200 bg-rose-50/25"
                                                        }`}
                                                    >
                                                        <div className="flex items-start justify-between gap-3">
                                                            <p className="text-sm font-semibold text-slate-900 min-w-0 flex-1">
                                                                Câu {idx + 1}: {q.content}
                                                            </p>
                                                            <Badge
                                                                variant={q.correct ? "success" : isUnanswered ? "outline" : "danger"}
                                                                className="text-[11px] font-semibold shrink-0 whitespace-nowrap"
                                                            >
                                                                {q.correct ? "Đúng" : isUnanswered ? "Bỏ trống" : "Sai"}
                                                            </Badge>
                                                        </div>
                                                        <div className="space-y-1.5">
                                                            {q.options.map((opt) => {
                                                                const isSelected = selectedSet.has(opt.id);
                                                                const isCorrectOpt = opt.correct;
                                                                let styleClass = "border-slate-200 bg-white text-slate-700";
                                                                let tag: React.ReactNode = null;
                                                                if (isSelected && isCorrectOpt) {
                                                                    styleClass = "border-emerald-400 bg-emerald-50 text-emerald-900 font-medium";
                                                                    tag = <span className="text-[11px] font-semibold text-emerald-700 shrink-0 whitespace-nowrap">✓ Bạn chọn • Đúng</span>;
                                                                } else if (isSelected && !isCorrectOpt) {
                                                                    styleClass = "border-rose-400 bg-rose-50 text-rose-900 font-medium";
                                                                    tag = <span className="text-[11px] font-semibold text-rose-700 shrink-0 whitespace-nowrap">✗ Bạn chọn</span>;
                                                                } else if (!isSelected && isCorrectOpt) {
                                                                    styleClass = "border-emerald-300 bg-emerald-50/60 border-dashed text-emerald-900";
                                                                    tag = <span className="text-[11px] font-semibold text-emerald-700 shrink-0 whitespace-nowrap">Đáp án đúng</span>;
                                                                }
                                                                return (
                                                                    <div
                                                                        key={opt.id}
                                                                        className={`flex items-start justify-between gap-2 px-3 py-2 rounded-lg border text-xs ${styleClass}`}
                                                                    >
                                                                        <span className="min-w-0 flex-1">
                                                                            <strong className="mr-1.5">{opt.label}.</strong>
                                                                            {opt.content}
                                                                        </span>
                                                                        {tag}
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
                                                );
                                            })}
                                        </div>
                                    </div>
                                )}

                                {mySubmission.files && mySubmission.files.length > 0 && (
                                    <div className="space-y-2">
                                        <h4 className="text-xs font-bold uppercase tracking-wider text-slate-500">
                                            Tệp bài làm đã nộp
                                        </h4>
                                        <div className="space-y-2">
                                            {mySubmission.files.map((f) => (
                                                <div
                                                    key={f.id}
                                                    className="flex items-center justify-between gap-3 p-3 rounded-lg border border-slate-200 bg-white"
                                                >
                                                    <div className="flex items-center gap-2 text-sm text-slate-800 min-w-0 flex-1">
                                                        <Paperclip className="w-4 h-4 text-slate-400 shrink-0" />
                                                        <span className="truncate min-w-0">{f.fileName}</span>
                                                        <span className="text-xs text-slate-400 shrink-0 whitespace-nowrap tabular-nums">
                                                            ({formatFileSize(f.sizeBytes)})
                                                        </span>
                                                    </div>
                                                    <button
                                                        type="button"
                                                        onClick={() => void handleDownloadSubmissionFile(mySubmission.id, f.id, f.fileName)}
                                                        disabled={downloadingSubmissionFileId === f.id}
                                                        className="text-xs font-semibold text-primary hover:underline inline-flex items-center gap-1 whitespace-nowrap shrink-0 disabled:opacity-50"
                                                    >
                                                        <Download className="w-3.5 h-3.5 shrink-0" />
                                                        <span>{downloadingSubmissionFileId === f.id ? "Đang tải..." : "Tải tệp"}</span>
                                                    </button>
                                                </div>
                                            ))}
                                        </div>
                                    </div>
                                )}
                            </CardContent>
                        </Card>
                    ) : (
                        /* Submission Form (When not submitted yet OR reopened) */
                        <Card className="border-slate-200 shadow-sm">
                            <CardHeader className="pb-3 border-b border-slate-100">
                                <CardTitle className="text-base font-bold text-slate-900 flex items-center gap-2">
                                    <Send className="w-5 h-5 text-teal-700 shrink-0" />
                                    <span>Nộp bài tập</span>
                                </CardTitle>
                                {isOverdue && (
                                    <p className="text-xs text-rose-600 font-semibold mt-1">
                                        {assignment.allowLate
                                            ? "Bài tập đã quá hạn nộp. Bài làm của bạn sẽ bị đánh dấu nộp muộn."
                                            : "Bài tập đã đóng nộp do đã quá hạn."}
                                    </p>
                                )}
                            </CardHeader>
                            <CardContent className="p-6">
                                {isOverdue && !assignment.allowLate ? (
                                    <div className="p-4 rounded-xl bg-rose-50 border border-rose-200 text-xs text-rose-800 text-center">
                                        Bài tập đã chính thức đóng nộp. Vui lòng liên hệ giảng viên nếu bạn cần mở lại quyền nộp bài.
                                    </div>
                                ) : assignment.assignmentType === "QUIZ" ? (
                                    !quizAttempt ? (
                                        <div className="p-5 rounded-xl bg-indigo-50/60 border border-indigo-200 space-y-3 text-center">
                                            <div className="space-y-1">
                                                <p className="text-sm font-bold text-slate-900">
                                                    Bài tập trắc nghiệm: {assignment.quizTitle || assignment.title}
                                                </p>
                                                <p className="text-xs text-slate-600">
                                                    Hệ thống sẽ tự động chấm điểm ngay sau khi bạn nộp bài.
                                                </p>
                                            </div>
                                            <Button
                                                type="button"
                                                onClick={() => void handleStartQuiz()}
                                                disabled={isStartingQuiz}
                                                className="bg-teal-700 hover:bg-teal-800 gap-2"
                                            >
                                                <Send className="w-4 h-4 shrink-0" />
                                                {isStartingQuiz ? "Đang tải câu hỏi..." : "Bắt đầu làm Quiz"}
                                            </Button>
                                        </div>
                                    ) : (
                                        <div className="space-y-5">
                                            <div className="flex items-center justify-between text-xs text-slate-600 bg-slate-50 p-3 rounded-lg border border-slate-200">
                                                <span>
                                                    Bộ câu hỏi: <strong>{quizAttempt.quizTitle}</strong>
                                                </span>
                                                <span>
                                                    Đã chọn:{" "}
                                                    <strong>
                                                        {Object.keys(quizAnswers).length}/{quizAttempt.questions.length}
                                                    </strong>{" "}
                                                    câu
                                                </span>
                                            </div>

                                            <div className="space-y-4">
                                                {quizAttempt.questions.map((q, idx) => {
                                                    const selected = quizAnswers[q.id] || [];
                                                    return (
                                                        <div
                                                            key={q.id}
                                                            className="p-4 rounded-xl border border-slate-200 bg-white space-y-3"
                                                        >
                                                            <p className="text-sm font-semibold text-slate-900">
                                                                Câu {idx + 1}: {q.content}
                                                            </p>
                                                            <div className="space-y-2">
                                                                {q.options.map((opt) => {
                                                                    const isChecked = selected.includes(opt.id);
                                                                    return (
                                                                        <label
                                                                            key={opt.id}
                                                                            className={`flex items-start gap-2.5 p-2.5 rounded-lg border text-sm cursor-pointer transition-colors ${
                                                                                isChecked
                                                                                    ? "border-teal-600 bg-teal-50/60 text-slate-900"
                                                                                    : "border-slate-200 hover:bg-slate-50 text-slate-700"
                                                                            }`}
                                                                        >
                                                                            <input
                                                                                type="radio"
                                                                                name={`quiz-q-${q.id}`}
                                                                                checked={isChecked}
                                                                                onChange={() =>
                                                                                    handleSelectQuizOption(q.id, opt.id)
                                                                                }
                                                                                disabled={isSubmitting}
                                                                                className="mt-0.5 text-teal-700 focus:ring-teal-700 shrink-0"
                                                                            />
                                                                            <span className="min-w-0 flex-1">
                                                                                <strong className="mr-1.5">{opt.label}.</strong>
                                                                                {opt.content}
                                                                            </span>
                                                                        </label>
                                                                    );
                                                                })}
                                                            </div>
                                                        </div>
                                                    );
                                                })}
                                            </div>

                                            <div className="pt-2 flex justify-end">
                                                <Button
                                                    type="button"
                                                    onClick={() => void handleSubmitQuiz()}
                                                    disabled={isSubmitting}
                                                    className="bg-teal-700 hover:bg-teal-800 gap-2"
                                                >
                                                    <Send className="w-4 h-4 shrink-0" />
                                                    {isSubmitting ? "Đang nộp bài..." : "Nộp bài Quiz"}
                                                </Button>
                                            </div>
                                        </div>
                                    )
                                ) : (
                                    <form onSubmit={handleSubmitAssignment} className="space-y-4">
                                        <div className="space-y-1.5">
                                            <label className="text-xs font-semibold text-slate-700">
                                                Câu trả lời văn bản
                                            </label>
                                            <textarea
                                                value={textAnswer}
                                                onChange={(e) => setTextAnswer(e.target.value)}
                                                placeholder="Nhập câu trả lời, giải thích hoặc ghi chú nộp bài..."
                                                rows={4}
                                                className="w-full text-sm rounded-lg border border-slate-200 p-3 focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary disabled:opacity-50"
                                                disabled={isSubmitting}
                                            />
                                        </div>

                                        <div className="space-y-2">
                                            <label className="text-xs font-semibold text-slate-700">
                                                Tệp đính kèm bài làm
                                            </label>
                                            <div className="p-4 border-2 border-dashed border-slate-200 rounded-xl text-center space-y-2 hover:border-primary/50 transition-colors">
                                                <UploadCloud className="w-8 h-8 text-slate-400 mx-auto" />
                                                <div className="text-xs text-slate-600">
                                                    <label className="font-semibold text-primary cursor-pointer hover:underline">
                                                        Chọn tệp bài làm
                                                        <input
                                                            type="file"
                                                            multiple
                                                            className="hidden"
                                                            onChange={(e) => {
                                                                const incoming = Array.from(e.target.files || []);
                                                                const emptyFiles = incoming.filter((f) => f.size === 0);
                                                                if (emptyFiles.length > 0) {
                                                                    toast.error(
                                                                        `Tệp "${emptyFiles[0].name}" không có nội dung, vui lòng chọn tệp có nội dung.`
                                                                    );
                                                                }
                                                                const validIncoming = incoming.filter((f) => f.size > 0);
                                                                if (validIncoming.length > 0) {
                                                                    setSelectedFiles((prev) => {
                                                                        const existingKeys = new Set(
                                                                            prev.map((f) => `${f.name}-${f.size}-${f.lastModified}`)
                                                                        );
                                                                        const uniqueNew = validIncoming.filter(
                                                                            (f) => !existingKeys.has(`${f.name}-${f.size}-${f.lastModified}`)
                                                                        );
                                                                        return [...prev, ...uniqueNew];
                                                                    });
                                                                }
                                                                e.target.value = "";
                                                            }}
                                                            disabled={isSubmitting}
                                                        />
                                                    </label>
                                                    <p className="text-[11px] text-slate-400 mt-1">
                                                        Hỗ trợ tải lên nhiều tệp (báo cáo, mã nguồn, tài liệu)
                                                    </p>
                                                </div>
                                            </div>

                                            {selectedFiles.length > 0 && (
                                                <div className="space-y-1.5 pt-1">
                                                    {selectedFiles.map((file, idx) => (
                                                        <div
                                                            key={idx}
                                                            className="flex items-center justify-between gap-2 p-2 rounded-lg bg-slate-50 border border-slate-200 text-xs"
                                                        >
                                                            <div className="flex items-center gap-2 min-w-0 flex-1">
                                                                <Paperclip className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                                                                <span className="font-medium text-slate-800 truncate min-w-0">{file.name}</span>
                                                                <span className="text-slate-400 shrink-0 whitespace-nowrap tabular-nums">({formatFileSize(file.size)})</span>
                                                            </div>
                                                            <div className="flex items-center gap-1 shrink-0">
                                                                <button
                                                                    type="button"
                                                                    onClick={() => {
                                                                        const url = window.URL.createObjectURL(file);
                                                                        window.open(url, "_blank", "noopener,noreferrer");
                                                                        setTimeout(() => window.URL.revokeObjectURL(url), 60000);
                                                                    }}
                                                                    className="text-primary hover:underline px-2 py-1 text-xs font-medium whitespace-nowrap"
                                                                    disabled={isSubmitting}
                                                                >
                                                                    Xem
                                                                </button>
                                                                <button
                                                                    type="button"
                                                                    onClick={() => setSelectedFiles(selectedFiles.filter((_, i) => i !== idx))}
                                                                    className="text-slate-400 hover:text-rose-600 p-1"
                                                                    disabled={isSubmitting}
                                                                >
                                                                    <X className="w-3.5 h-3.5" />
                                                                </button>
                                                            </div>
                                                        </div>
                                                    ))}
                                                </div>
                                            )}

                                            {isReopenedSubmission && mySubmission?.files && mySubmission.files.length > 0 && (
                                                <div className="space-y-1.5 pt-2">
                                                    <p className="text-xs font-semibold text-slate-600">
                                                        Tệp đã nộp ở lần trước (lưu ý: tệp mới sẽ thay thế tệp cũ khi nộp lại):
                                                    </p>
                                                    <div className="space-y-1.5">
                                                        {mySubmission.files.map((f) => (
                                                            <div
                                                                key={f.id}
                                                                className="flex items-center justify-between gap-2 p-2 rounded-lg bg-slate-50 border border-slate-200 text-xs"
                                                            >
                                                                <div className="flex items-center gap-2 min-w-0 flex-1">
                                                                    <Paperclip className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                                                                    <span className="font-medium text-slate-800 truncate min-w-0">{f.fileName}</span>
                                                                    <span className="text-slate-400 shrink-0 whitespace-nowrap tabular-nums">
                                                                        ({formatFileSize(f.sizeBytes)})
                                                                    </span>
                                                                </div>
                                                                <button
                                                                    type="button"
                                                                    onClick={() =>
                                                                        void handleDownloadSubmissionFile(
                                                                            mySubmission.id,
                                                                            f.id,
                                                                            f.fileName
                                                                        )
                                                                    }
                                                                    disabled={downloadingSubmissionFileId === f.id}
                                                                    className="text-xs font-semibold text-primary hover:underline inline-flex items-center gap-1 whitespace-nowrap shrink-0 disabled:opacity-50"
                                                                >
                                                                    <Download className="w-3.5 h-3.5 shrink-0" />
                                                                    <span>{downloadingSubmissionFileId === f.id ? "Đang tải..." : "Tải tệp"}</span>
                                                                </button>
                                                            </div>
                                                        ))}
                                                    </div>
                                                </div>
                                            )}
                                        </div>

                                        <div className="pt-2 flex justify-end">
                                            <Button
                                                type="submit"
                                                variant="default"
                                                disabled={isSubmitting || (!textAnswer.trim() && selectedFiles.length === 0)}
                                                className="bg-teal-700 hover:bg-teal-800 gap-2"
                                            >
                                                <Send className="w-4 h-4 shrink-0" />
                                                {isSubmitting ? "Đang gửi bài..." : "Xác nhận nộp bài"}
                                            </Button>
                                        </div>
                                    </form>
                                )}
                            </CardContent>
                        </Card>
                    )}
                </div>
            )}

            {/* VIEW 2: TEACHER VIEW (SUBMISSIONS LIST & GRADING MODAL) */}
            {isTeacher && (
                <div className="space-y-4">
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                        <h2 className="text-lg font-bold text-slate-900 flex items-center gap-2">
                            <Users className="w-5 h-5 text-primary shrink-0" />
                            <span>Danh sách bài nộp của lớp ({submissions.length})</span>
                        </h2>

                        {/* Filter Bar */}
                        <div className="flex items-center gap-2 text-xs">
                            <span className="text-slate-500 font-medium whitespace-nowrap">Lọc:</span>
                            <div className="flex rounded-lg border border-slate-200 p-0.5 bg-slate-50">
                                {(["ALL", "SUBMITTED", "GRADED"] as const).map((st) => (
                                    <button
                                        key={st}
                                        onClick={() => setStatusFilter(st)}
                                        className={`px-2.5 py-1 rounded-md font-medium whitespace-nowrap transition-colors ${
                                            statusFilter === st
                                                ? "bg-white text-slate-900 shadow-sm"
                                                : "text-slate-500 hover:text-slate-900"
                                        }`}
                                    >
                                        {st === "ALL"
                                            ? "Tất cả"
                                            : st === "SUBMITTED"
                                            ? "Chưa chấm"
                                            : "Đã chấm"}
                                    </button>
                                ))}
                            </div>
                        </div>
                    </div>

                    {isSubmissionsLoading ? (
                        <LoadingState label="Đang tải danh sách bài nộp..." />
                    ) : submissions.length === 0 ? (
                        <EmptyState
                            icon={<FileText className="w-10 h-10 text-slate-300" />}
                            title="Chưa có sinh viên nào nộp bài"
                            description="Danh sách bài nộp sẽ hiển thị tại đây khi sinh viên nộp bài làm."
                        />
                    ) : (
                        <Card className="border-slate-200 shadow-sm overflow-hidden">
                            <div className="overflow-x-auto">
                                <table className="w-full text-sm text-left">
                                    <thead className="bg-slate-50 text-slate-700 text-xs uppercase font-semibold border-b border-slate-200">
                                        <tr>
                                            <th className="py-3 px-4">Sinh viên</th>
                                            <th className="py-3 px-4">Thời điểm nộp</th>
                                            <th className="py-3 px-4">Trạng thái</th>
                                            <th className="py-3 px-4 text-center">Điểm số</th>
                                            <th className="py-3 px-4 text-right">Thao tác</th>
                                        </tr>
                                    </thead>
                                    <tbody className="divide-y divide-slate-100">
                                        {submissions.map((sub) => (
                                            <tr key={sub.id} className="hover:bg-slate-50/80 transition-colors">
                                                <td className="py-3.5 px-4 font-semibold text-slate-900">
                                                    {sub.studentName}
                                                </td>
                                                <td className="py-3.5 px-4 text-xs text-slate-600">
                                                    {formatShortDateTime(sub.submittedAt)}
                                                    {sub.late && (
                                                        <span className="text-amber-600 font-bold ml-1.5">(Muộn)</span>
                                                    )}
                                                </td>
                                                <td className="py-3.5 px-4 text-xs">
                                                    <Badge
                                                        variant={
                                                            sub.status === "REOPENED" ||
                                                            (sub.status === "RETURNED" && typeof sub.score !== "number")
                                                                ? "warning"
                                                                : sub.status === "GRADED" || sub.status === "RETURNED"
                                                                ? "success"
                                                                : "secondary"
                                                        }
                                                        className="text-[11px] whitespace-nowrap"
                                                    >
                                                        {sub.status === "REOPENED" ||
                                                        (sub.status === "RETURNED" && typeof sub.score !== "number")
                                                            ? "Được mở lại nộp"
                                                            : sub.status === "GRADED" || sub.status === "RETURNED"
                                                            ? "Đã chấm"
                                                            : "Đã nộp"}
                                                    </Badge>
                                                </td>
                                                <td className="py-3.5 px-4 text-center">
                                                    {typeof sub.score === "number" ? (
                                                        <span className="font-bold text-emerald-700 text-sm">
                                                            {sub.score} / {assignment.maxScore}
                                                        </span>
                                                    ) : (
                                                        <span className="text-slate-400 text-xs">Chưa chấm</span>
                                                    )}
                                                </td>
                                                <td className="py-3.5 px-4 text-right">
                                                    <div className="flex items-center justify-end gap-2">
                                                        <Button
                                                            size="sm"
                                                            variant="outline"
                                                            onClick={() => void handleOpenSubmissionDetail(sub.id)}
                                                            className="text-xs h-8 gap-1"
                                                        >
                                                            <Eye className="w-3.5 h-3.5 shrink-0" />
                                                            Xem bài
                                                        </Button>

                                                        <Button
                                                            size="sm"
                                                            variant="outline"
                                                            onClick={() => {
                                                                setSelectedSubForReopen(sub);
                                                            }}
                                                            className="text-xs h-8 gap-1 text-amber-600 border-amber-200 hover:bg-amber-50"
                                                        >
                                                            <RotateCcw className="w-3.5 h-3.5 shrink-0" />
                                                            Mở lại
                                                        </Button>

                                                        <Button
                                                            size="sm"
                                                            variant="default"
                                                            onClick={() => void handleOpenGradeModal(sub)}
                                                            className="text-xs h-8 gap-1"
                                                        >
                                                            <Edit3 className="w-3.5 h-3.5 shrink-0" />
                                                            {typeof sub.score === "number" ? "Sửa điểm" : "Chấm điểm"}
                                                        </Button>
                                                    </div>
                                                </td>
                                            </tr>
                                        ))}
                                    </tbody>
                                </table>
                            </div>
                        </Card>
                    )}
                </div>
            )}

            {/* MODAL 0: TEACHER VIEW SUBMISSION DETAIL MODAL */}
            <Dialog
                open={isSubmissionDetailOpen}
                onOpenChange={(open) => {
                    setIsSubmissionDetailOpen(open);
                    if (!open) setSelectedSubmissionDetail(null);
                }}
            >
                <DialogContent className="max-w-2xl max-h-[85vh] overflow-y-auto">
                    <DialogHeader>
                        <DialogTitle className="text-lg font-bold text-slate-900 flex items-center gap-2">
                            <FileText className="w-5 h-5 text-primary shrink-0" />
                            <span className="min-w-0 flex-1">Bài nộp của {selectedSubmissionDetail?.studentName || "sinh viên"}</span>
                        </DialogTitle>
                    </DialogHeader>

                    {isLoadingSubmissionDetail ? (
                        <LoadingState label="Đang tải nội dung bài nộp..." />
                    ) : selectedSubmissionDetail ? (
                        <div className="space-y-4 py-2">
                            <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-600 bg-slate-50 p-3 rounded-lg border border-slate-100">
                                <span>
                                    Nộp lúc: <strong>{formatDateTime(selectedSubmissionDetail.submittedAt)}</strong>
                                    {selectedSubmissionDetail.late && (
                                        <span className="text-amber-600 font-bold ml-1.5">(Nộp muộn)</span>
                                    )}
                                </span>
                                {typeof selectedSubmissionDetail.score === "number" && (
                                    <span className="font-bold text-emerald-700">
                                        Điểm: {selectedSubmissionDetail.score} / {assignment.maxScore}
                                    </span>
                                )}
                            </div>

                            <div className="space-y-1.5">
                                <h4 className="text-xs font-bold uppercase tracking-wider text-slate-500">
                                    Nội dung câu trả lời
                                </h4>
                                <div className="p-4 rounded-xl bg-slate-50 border border-slate-100 text-sm text-slate-800 whitespace-pre-line leading-relaxed">
                                    {selectedSubmissionDetail.textAnswer || "Sinh viên không nhập nội dung văn bản."}
                                </div>
                            </div>

                            {selectedSubmissionDetail.quizAnswers && selectedSubmissionDetail.quizAnswers.length > 0 && (
                                <div className="space-y-3">
                                    <div className="flex flex-wrap items-center justify-between gap-2">
                                        <h4 className="text-xs font-bold uppercase tracking-wider text-slate-500">
                                            Chi tiết bài làm Quiz ({selectedSubmissionDetail.quizAnswers.length} câu)
                                        </h4>
                                        <div className="flex items-center gap-2 text-xs">
                                            {typeof selectedSubmissionDetail.quizCorrectCount === "number" &&
                                                typeof selectedSubmissionDetail.quizTotalQuestions === "number" && (
                                                    <Badge variant="success" className="text-[11px] font-semibold">
                                                        Đúng {selectedSubmissionDetail.quizCorrectCount}/{selectedSubmissionDetail.quizTotalQuestions} câu
                                                    </Badge>
                                                )}
                                            {typeof selectedSubmissionDetail.quizDurationSeconds === "number" && (
                                                <Badge variant="outline" className="text-[11px] text-slate-600">
                                                    Thời gian: {Math.floor(selectedSubmissionDetail.quizDurationSeconds / 60)}p {selectedSubmissionDetail.quizDurationSeconds % 60}s
                                                </Badge>
                                            )}
                                        </div>
                                    </div>

                                    <div className="space-y-3">
                                        {selectedSubmissionDetail.quizAnswers.map((q, idx) => {
                                            const selectedSet = new Set(q.selectedOptionIds || []);
                                            const isUnanswered = selectedSet.size === 0;
                                            return (
                                                <div
                                                    key={q.questionId}
                                                    className={`p-4 rounded-xl border space-y-2.5 ${
                                                        q.correct
                                                            ? "border-emerald-200 bg-emerald-50/25"
                                                            : isUnanswered
                                                            ? "border-slate-200 bg-slate-50/50"
                                                            : "border-rose-200 bg-rose-50/25"
                                                    }`}
                                                >
                                                    <div className="flex items-start justify-between gap-3">
                                                        <p className="text-sm font-semibold text-slate-900 min-w-0 flex-1">
                                                            Câu {idx + 1}: {q.content}
                                                        </p>
                                                        <Badge
                                                            variant={q.correct ? "success" : isUnanswered ? "outline" : "danger"}
                                                            className="text-[11px] font-semibold shrink-0 whitespace-nowrap"
                                                        >
                                                            {q.correct ? "Đúng" : isUnanswered ? "Bỏ trống" : "Sai"}
                                                        </Badge>
                                                    </div>

                                                    <div className="space-y-1.5">
                                                        {q.options.map((opt) => {
                                                            const isSelected = selectedSet.has(opt.id);
                                                            const isCorrectOpt = opt.correct;
                                                            let styleClass = "border-slate-200 bg-white text-slate-700";
                                                            let tag: React.ReactNode = null;

                                                            if (isSelected && isCorrectOpt) {
                                                                styleClass = "border-emerald-400 bg-emerald-50 text-emerald-900 font-medium";
                                                                tag = (
                                                                    <span className="text-[11px] font-semibold text-emerald-700 shrink-0 whitespace-nowrap">
                                                                        ✓ Học sinh chọn • Đúng
                                                                    </span>
                                                                );
                                                            } else if (isSelected && !isCorrectOpt) {
                                                                styleClass = "border-rose-400 bg-rose-50 text-rose-900 font-medium";
                                                                tag = (
                                                                    <span className="text-[11px] font-semibold text-rose-700 shrink-0 whitespace-nowrap">
                                                                        ✗ Học sinh chọn
                                                                    </span>
                                                                );
                                                            } else if (!isSelected && isCorrectOpt) {
                                                                styleClass = "border-emerald-300 bg-emerald-50/60 border-dashed text-emerald-900";
                                                                tag = (
                                                                    <span className="text-[11px] font-semibold text-emerald-700 shrink-0 whitespace-nowrap">
                                                                        Đáp án đúng
                                                                    </span>
                                                                );
                                                            }

                                                            return (
                                                                <div
                                                                    key={opt.id}
                                                                    className={`flex items-start justify-between gap-2 px-3 py-2 rounded-lg border text-xs ${styleClass}`}
                                                                >
                                                                    <span className="min-w-0 flex-1">
                                                                        <strong className="mr-1.5">{opt.label}.</strong>
                                                                        {opt.content}
                                                                    </span>
                                                                    {tag}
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
                                            );
                                        })}
                                    </div>
                                </div>
                            )}

                            <div className="space-y-2">
                                <h4 className="text-xs font-bold uppercase tracking-wider text-slate-500">
                                    Tệp đính kèm đã nộp ({selectedSubmissionDetail.files?.length || 0})
                                </h4>
                                {selectedSubmissionDetail.files && selectedSubmissionDetail.files.length > 0 ? (
                                    <div className="space-y-2">
                                        {selectedSubmissionDetail.files.map((f) => (
                                            <div
                                                key={f.id}
                                                className="flex items-center justify-between gap-3 p-3 rounded-lg border border-slate-200 bg-white"
                                            >
                                                <div className="flex items-center gap-2 text-sm text-slate-800 min-w-0 flex-1">
                                                    <Paperclip className="w-4 h-4 text-slate-400 shrink-0" />
                                                    <span className="truncate min-w-0">{f.fileName}</span>
                                                    <span className="text-xs text-slate-400 shrink-0 whitespace-nowrap tabular-nums">
                                                        ({formatFileSize(f.sizeBytes)})
                                                    </span>
                                                </div>
                                                <Button
                                                    type="button"
                                                    size="sm"
                                                    variant="outline"
                                                    onClick={() =>
                                                        void handleDownloadSubmissionFile(
                                                            selectedSubmissionDetail.id,
                                                            f.id,
                                                            f.fileName
                                                        )
                                                    }
                                                    disabled={downloadingSubmissionFileId === f.id}
                                                    className="text-xs h-8 gap-1.5 shrink-0"
                                                >
                                                    <Download className="w-3.5 h-3.5 shrink-0" />
                                                    {downloadingSubmissionFileId === f.id ? "Đang tải..." : "Tải tệp"}
                                                </Button>
                                            </div>
                                        ))}
                                    </div>
                                ) : (
                                    <p className="text-xs text-slate-500 italic">Không có tệp đính kèm.</p>
                                )}
                            </div>
                        </div>
                    ) : null}

                    <DialogFooter>
                        <Button
                            type="button"
                            variant="outline"
                            onClick={() => setIsSubmissionDetailOpen(false)}
                        >
                            Đóng
                        </Button>
                    </DialogFooter>
                </DialogContent>
            </Dialog>

            {/* MODAL 1: TEACHER GRADE MODAL */}
            <Dialog open={!!selectedSubForGrade} onOpenChange={(open) => !open && setSelectedSubForGrade(null)}>
                <DialogContent className="max-w-lg max-h-[85vh] overflow-y-auto">
                    <DialogHeader>
                        <DialogTitle className="text-lg font-bold text-slate-900 flex items-center gap-2">
                            <Award className="w-5 h-5 text-primary shrink-0" />
                            <span className="min-w-0 flex-1">Chấm điểm bài nộp - {selectedSubForGrade?.studentName || "sinh viên"}</span>
                        </DialogTitle>
                    </DialogHeader>

                    {isLoadingGradingDetail ? (
                        <div className="py-3 text-xs text-slate-500">Đang tải nội dung bài làm...</div>
                    ) : gradingSubmissionDetail && (
                        <div className="space-y-3 rounded-xl bg-slate-50 border border-slate-200 p-3.5">
                            <div className="space-y-1">
                                <span className="text-[11px] font-bold uppercase tracking-wider text-slate-500">
                                    Nội dung sinh viên nộp
                                </span>
                                <p className="text-xs text-slate-800 whitespace-pre-line leading-relaxed max-h-40 overflow-y-auto">
                                    {gradingSubmissionDetail.textAnswer || "Sinh viên không nhập nội dung văn bản."}
                                </p>
                            </div>
                            {gradingSubmissionDetail.files && gradingSubmissionDetail.files.length > 0 && (
                                <div className="space-y-1.5 pt-2 border-t border-slate-200">
                                    <span className="text-[11px] font-bold uppercase tracking-wider text-slate-500">
                                        Tệp đã nộp
                                    </span>
                                    <div className="flex flex-wrap gap-2">
                                        {gradingSubmissionDetail.files.map((f) => (
                                            <button
                                                key={f.id}
                                                type="button"
                                                onClick={() =>
                                                    void handleDownloadSubmissionFile(
                                                        gradingSubmissionDetail.id,
                                                        f.id,
                                                        f.fileName
                                                    )
                                                }
                                                disabled={downloadingSubmissionFileId === f.id}
                                                className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-white border border-slate-200 hover:bg-slate-100 text-xs font-medium text-slate-800 whitespace-nowrap transition-colors disabled:opacity-50"
                                            >
                                                <Paperclip className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                                                <span className="truncate max-w-[200px]">{f.fileName}</span>
                                                <Download className="w-3.5 h-3.5 text-primary shrink-0" />
                                            </button>
                                        ))}
                                    </div>
                                </div>
                            )}
                        </div>
                    )}

                    <form onSubmit={handleGradeSubmit} className="space-y-4 py-2">
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Điểm số (Thang điểm 0 - {assignment.maxScore}) <span className="text-rose-500">*</span>
                            </label>
                            <Input
                                type="number"
                                step="0.25"
                                min={0}
                                max={assignment.maxScore}
                                value={gradeScore}
                                onChange={(e) => setGradeScore(Number(e.target.value))}
                                required
                                disabled={isGrading}
                                className="font-bold text-base"
                            />
                        </div>

                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Lời nhận xét & Góp ý
                            </label>
                            <textarea
                                value={gradeFeedback}
                                onChange={(e) => setGradeFeedback(e.target.value)}
                                placeholder="Ghi nhận xét ưu điểm, lỗi sai hoặc hướng dẫn sửa..."
                                rows={4}
                                className="w-full text-sm rounded-lg border border-slate-200 p-2.5 focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary disabled:opacity-50"
                                disabled={isGrading}
                            />
                        </div>

                        <DialogFooter className="pt-2">
                            <Button
                                type="button"
                                variant="outline"
                                onClick={() => setSelectedSubForGrade(null)}
                                disabled={isGrading}
                            >
                                Hủy
                            </Button>
                            <Button
                                type="submit"
                                variant="default"
                                disabled={isGrading}
                            >
                                {isGrading ? "Đang lưu điểm..." : "Xác nhận chấm"}
                            </Button>
                        </DialogFooter>
                    </form>
                </DialogContent>
            </Dialog>

            {/* MODAL 2: TEACHER REOPEN MODAL */}
            <Dialog open={!!selectedSubForReopen} onOpenChange={(open) => !open && setSelectedSubForReopen(null)}>
                <DialogContent className="max-w-md">
                    <DialogHeader>
                        <DialogTitle className="text-lg font-bold text-slate-900 flex items-center gap-2 text-amber-700">
                            <RotateCcw className="w-5 h-5 text-amber-600 shrink-0" />
                            <span>Mở lại quyền nộp bài cho sinh viên</span>
                        </DialogTitle>
                    </DialogHeader>

                    <form onSubmit={handleReopenSubmit} className="space-y-4 py-2">
                        <p className="text-xs text-slate-500">
                            Sinh viên <strong>{selectedSubForReopen?.studentName}</strong> sẽ được phép gửi lại bài làm mới cho bài tập này.
                        </p>

                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Lý do mở lại (tùy chọn)
                            </label>
                            <Input
                                value={reopenReason}
                                onChange={(e) => setReopenReason(e.target.value)}
                                placeholder="Ví dụ: Cho phép nộp bổ sung tệp báo cáo thiếu..."
                                disabled={isReopening}
                            />
                        </div>

                        <DialogFooter className="pt-2">
                            <Button
                                type="button"
                                variant="outline"
                                onClick={() => setSelectedSubForReopen(null)}
                                disabled={isReopening}
                            >
                                Hủy
                            </Button>
                            <Button
                                type="submit"
                                variant="default"
                                className="bg-amber-600 hover:bg-amber-700"
                                disabled={isReopening}
                            >
                                {isReopening ? "Đang mở lại..." : "Xác nhận mở lại nộp"}
                            </Button>
                        </DialogFooter>
                    </form>
                </DialogContent>
            </Dialog>
            <QuizPreviewModal
                open={isQuizPreviewOpen}
                onOpenChange={setIsQuizPreviewOpen}
                quizId={assignment.quizId ?? null}
                fallbackTitle={assignment.quizTitle || assignment.title}
            />
        </div>
    );
};

export default AssignmentDetailPage;
