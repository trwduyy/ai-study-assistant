import React, { useEffect, useMemo, useRef, useState } from "react";
import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import {
    Bot,
    CheckCircle2,
    FileText,
    Lightbulb,
    Loader2,
    MessageSquare,
    Plus,
    Send,
    Sparkles,
    StopCircle,
    Trash2
} from "lucide-react";
import { toast } from "sonner";
import aiService, { isAbortError, shouldFallbackStreamError } from "../../services/aiService";
import { useAiJob } from "../../hooks/useAiJob";
import {
    AiChatMessage,
    AiChatSession,
    AiSourceCitation,
    AiSummary,
    Material,
    SummaryLength
} from "../../types";
import { Button } from "../ui/button";
import { Input } from "../ui/input";
import { Card, CardContent } from "../ui/card";
import { Badge } from "../ui/badge";
import { EmptyState } from "../common/EmptyState";
import { getFriendlyErrorMessage } from "../../utils/errorMessages";
import { formatDateTime } from "../../utils/dateFormat";

interface CourseAiTabBaseProps {
    courseId: number;
    materials: Material[];
    onGoToMaterials: () => void;
}

const SUMMARY_LENGTH_OPTIONS: Array<{ value: SummaryLength; label: string; desc: string }> = [
    { value: "SHORT", label: "Ngắn gọn", desc: "Ý chính nhanh" },
    { value: "MEDIUM", label: "Vừa phải", desc: "Cân bằng chi tiết" },
    { value: "DETAILED", label: "Chi tiết", desc: "Đầy đủ khái niệm" }
];

// =============================================================================
// 1. TAB: AI TÓM TẮT
// =============================================================================
export const CourseSummaryTab: React.FC<CourseAiTabBaseProps> = ({
    materials,
    onGoToMaterials
}) => {
    const extractedMaterials = useMemo(
        () => materials.filter((m) => m.status === "EXTRACTED"),
        [materials]
    );

    const [selectedMaterialId, setSelectedMaterialId] = useState<number | "">("");
    const [summaryLength, setSummaryLength] = useState<SummaryLength>("MEDIUM");
    const [summaries, setSummaries] = useState<AiSummary[]>([]);
    const [activeSummary, setActiveSummary] = useState<AiSummary | null>(null);
    const [isLoadingList, setIsLoadingList] = useState<boolean>(false);

    useEffect(() => {
        if (extractedMaterials.length === 0) {
            setSelectedMaterialId("");
            return;
        }
        const exists = extractedMaterials.some((m) => m.id === selectedMaterialId);
        if (!exists) {
            setSelectedMaterialId(extractedMaterials[0].id);
        }
    }, [extractedMaterials, selectedMaterialId]);

    const loadSummaries = async (materialId: number) => {
        try {
            setIsLoadingList(true);
            const list = await aiService.listMaterialSummaries(materialId);
            setSummaries(list);
            setActiveSummary((prev) =>
                prev && list.some((s) => s.id === prev.id)
                    ? list.find((s) => s.id === prev.id) ?? list[0] ?? null
                    : list[0] ?? null
            );
        } catch {
            setSummaries([]);
            setActiveSummary(null);
        } finally {
            setIsLoadingList(false);
        }
    };

    useEffect(() => {
        if (typeof selectedMaterialId === "number") {
            void loadSummaries(selectedMaterialId);
        } else {
            setSummaries([]);
            setActiveSummary(null);
        }
    }, [selectedMaterialId]);

    const {
        isLoading: isGenerating,
        progressText,
        stageMessage,
        streamedText,
        startJob,
        cancel
    } = useAiJob(null, {
        onCompleted: async () => {
            toast.success("Đã tạo bản tóm tắt AI thành công!");
            if (typeof selectedMaterialId === "number") {
                await loadSummaries(selectedMaterialId);
            }
        },
        onError: (err) => {
            toast.error(getFriendlyErrorMessage(err, "Không thể tạo bản tóm tắt. Vui lòng thử lại."));
        }
    });

    const handleGenerate = async () => {
        if (typeof selectedMaterialId !== "number") return;
        try {
            const accepted = await aiService.requestSummary({
                materialId: selectedMaterialId,
                length: summaryLength
            });
            startJob(accepted.jobId);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Yêu cầu tóm tắt thất bại."));
        }
    };

    const handleDelete = async (summaryId: number) => {
        if (!window.confirm("Bạn có chắc muốn xóa bản tóm tắt này không?")) return;
        try {
            await aiService.deleteSummary(summaryId);
            const nextList = summaries.filter((s) => s.id !== summaryId);
            setSummaries(nextList);
            if (activeSummary?.id === summaryId) {
                setActiveSummary(nextList[0] ?? null);
            }
            toast.success("Đã xóa bản tóm tắt.");
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Xóa bản tóm tắt thất bại."));
        }
    };

    if (extractedMaterials.length === 0) {
        return (
            <EmptyState
                icon={<Sparkles className="w-8 h-8 text-slate-400" />}
                title="Chưa có tài liệu sẵn sàng để tóm tắt"
                description="Hãy tải lên tài liệu PDF, DOCX hoặc TXT và đợi hệ thống đọc nội dung xong trước khi dùng AI tóm tắt."
                action={
                    <Button size="sm" onClick={onGoToMaterials} className="gap-2">
                        <FileText className="w-4 h-4" />
                        <span>Đi tới Tài liệu môn học</span>
                    </Button>
                }
            />
        );
    }

    return (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
            {/* Left controls & history */}
            <div className="lg:col-span-4 space-y-4">
                <Card>
                    <CardContent className="p-4 space-y-4">
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Chọn tài liệu môn học
                            </label>
                            <select
                                value={selectedMaterialId}
                                onChange={(e) => setSelectedMaterialId(Number(e.target.value))}
                                disabled={isGenerating}
                                className="w-full text-sm rounded-lg border border-border bg-white p-2.5 focus:outline-none focus:ring-2 focus:ring-primary/20"
                            >
                                {extractedMaterials.map((m) => (
                                    <option key={m.id} value={m.id}>
                                        {m.fileName}
                                    </option>
                                ))}
                            </select>
                        </div>

                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Độ dài bản tóm tắt
                            </label>
                            <div className="grid grid-cols-3 gap-1.5">
                                {SUMMARY_LENGTH_OPTIONS.map((opt) => (
                                    <button
                                        key={opt.value}
                                        type="button"
                                        disabled={isGenerating}
                                        onClick={() => setSummaryLength(opt.value)}
                                        className={`p-2 rounded-lg border text-center transition-colors ${
                                            summaryLength === opt.value
                                                ? "border-primary bg-blue-50 text-primary font-semibold"
                                                : "border-border bg-white text-slate-600 hover:bg-slate-50"
                                        }`}
                                    >
                                        <p className="text-xs">{opt.label}</p>
                                    </button>
                                ))}
                            </div>
                        </div>

                        {isGenerating ? (
                            <Button
                                variant="outline"
                                size="sm"
                                onClick={() => void cancel()}
                                className="w-full gap-2 text-rose-600 border-rose-200 hover:bg-rose-50"
                            >
                                <StopCircle className="w-4 h-4" />
                                <span>Dừng tạo tóm tắt</span>
                            </Button>
                        ) : (
                            <Button
                                size="sm"
                                onClick={() => void handleGenerate()}
                                className="w-full gap-2"
                            >
                                <Sparkles className="w-4 h-4" />
                                <span>Tạo bản tóm tắt AI</span>
                            </Button>
                        )}
                    </CardContent>
                </Card>

                <Card>
                    <CardContent className="p-4 space-y-2.5">
                        <div className="flex items-center justify-between pb-2 border-b border-slate-100">
                            <h3 className="text-xs font-bold uppercase tracking-wide text-slate-600">
                                Lịch sử tóm tắt ({summaries.length})
                            </h3>
                        </div>

                        {isLoadingList ? (
                            <div className="py-6 flex items-center justify-center gap-2 text-xs text-slate-500">
                                <Loader2 className="w-4 h-4 animate-spin" />
                                <span>Đang tải...</span>
                            </div>
                        ) : summaries.length === 0 ? (
                            <p className="py-4 text-center text-xs text-slate-400">
                                Chưa có bản tóm tắt nào cho tài liệu này.
                            </p>
                        ) : (
                            <div className="space-y-2 max-h-80 overflow-y-auto pr-1">
                                {summaries.map((sum) => (
                                    <div
                                        key={sum.id}
                                        onClick={() => setActiveSummary(sum)}
                                        className={`p-2.5 rounded-lg border cursor-pointer flex items-center justify-between gap-2 transition ${
                                            activeSummary?.id === sum.id
                                                ? "border-primary bg-blue-50/70"
                                                : "border-slate-200 bg-white hover:bg-slate-50"
                                        }`}
                                    >
                                        <div className="min-w-0 flex-1 space-y-1">
                                            <div className="flex items-center gap-1.5">
                                                <Badge variant="outline" className="text-[10px]">
                                                    {sum.length === "SHORT"
                                                        ? "Ngắn gọn"
                                                        : sum.length === "DETAILED"
                                                        ? "Chi tiết"
                                                        : "Vừa phải"}
                                                </Badge>
                                            </div>
                                            <p className="text-[11px] text-slate-500 truncate">
                                                {formatDateTime(sum.createdAt)}
                                            </p>
                                        </div>
                                        <Button
                                            variant="ghost"
                                            size="sm"
                                            onClick={(e) => {
                                                e.stopPropagation();
                                                void handleDelete(sum.id);
                                            }}
                                            className="h-7 w-7 p-0 text-slate-400 hover:text-rose-600 shrink-0"
                                            title="Xóa bản tóm tắt"
                                        >
                                            <Trash2 className="w-3.5 h-3.5" />
                                        </Button>
                                    </div>
                                ))}
                            </div>
                        )}
                    </CardContent>
                </Card>
            </div>

            {/* Right summary viewer */}
            <div className="lg:col-span-8">
                <Card>
                    <CardContent className="p-6 min-h-[380px]">
                        {isGenerating ? (
                            <div className="space-y-4">
                                <div className="flex items-center gap-2 text-sm font-semibold text-primary">
                                    <Loader2 className="w-4 h-4 animate-spin" />
                                    <span>{stageMessage || progressText || "AI đang tổng hợp nội dung tài liệu..."}</span>
                                </div>
                                {streamedText ? (
                                    <div className="prose prose-sm max-w-none text-slate-800">
                                        <ReactMarkdown remarkPlugins={[remarkGfm]}>
                                            {streamedText}
                                        </ReactMarkdown>
                                    </div>
                                ) : (
                                    <div className="space-y-2.5 animate-pulse pt-2">
                                        <div className="h-4 w-2/3 bg-slate-200 rounded" />
                                        <div className="h-3.5 w-full bg-slate-100 rounded" />
                                        <div className="h-3.5 w-5/6 bg-slate-100 rounded" />
                                        <div className="h-3.5 w-3/4 bg-slate-100 rounded" />
                                    </div>
                                )}
                            </div>
                        ) : activeSummary ? (
                            <div className="space-y-4">
                                <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-100">
                                    <div className="flex items-center gap-2">
                                        <Badge variant="success" className="gap-1 text-xs">
                                            <CheckCircle2 className="w-3.5 h-3.5" />
                                            <span>
                                                {activeSummary.length === "SHORT"
                                                    ? "Tóm tắt ngắn gọn"
                                                    : activeSummary.length === "DETAILED"
                                                    ? "Tóm tắt chi tiết"
                                                    : "Tóm tắt vừa phải"}
                                            </span>
                                        </Badge>
                                        <span className="text-xs text-slate-500">
                                            {formatDateTime(activeSummary.createdAt)}
                                        </span>
                                    </div>
                                </div>
                                <div className="prose prose-sm max-w-none text-slate-800 leading-relaxed">
                                    <ReactMarkdown remarkPlugins={[remarkGfm]}>
                                        {activeSummary.content}
                                    </ReactMarkdown>
                                </div>
                            </div>
                        ) : (
                            <div className="h-80 flex flex-col items-center justify-center text-center space-y-3">
                                <Sparkles className="w-10 h-10 text-slate-300" />
                                <p className="text-sm font-semibold text-slate-700">
                                    Chọn tài liệu và bấm "Tạo bản tóm tắt AI"
                                </p>
                                <p className="text-xs text-slate-500 max-w-md">
                                    AI sẽ đọc toàn bộ nội dung tài liệu bạn chọn và tổng hợp thành các ý chính dễ ôn tập.
                                </p>
                            </div>
                        )}
                    </CardContent>
                </Card>
            </div>
        </div>
    );
};

// =============================================================================
// 2. TAB: HỎI ĐÁP (RAG CHAT)
// =============================================================================
export const CourseChatTab: React.FC<CourseAiTabBaseProps> = ({
    courseId,
    materials,
    onGoToMaterials
}) => {
    const extractedMaterials = useMemo(
        () => materials.filter((m) => m.status === "EXTRACTED"),
        [materials]
    );

    const [sessions, setSessions] = useState<AiChatSession[]>([]);
    const [activeSessionId, setActiveSessionId] = useState<number | null>(null);
    const [messages, setMessages] = useState<AiChatMessage[]>([]);
    const [chatInput, setChatInput] = useState<string>("");
    const [newSessionTitle, setNewSessionTitle] = useState<string>("");
    const [selectedMaterialIds, setSelectedMaterialIds] = useState<number[]>([]);
    const [allowExternal, setAllowExternal] = useState<boolean>(false);
    const [isSending, setIsSending] = useState<boolean>(false);
    const [isLoadingSessions, setIsLoadingSessions] = useState<boolean>(false);
    const [isCreatingSession, setIsCreatingSession] = useState<boolean>(false);
    const abortRef = useRef<AbortController | null>(null);
    const endRef = useRef<HTMLDivElement>(null);

    useEffect(() => {
        setSelectedMaterialIds(extractedMaterials.map((m) => m.id));
    }, [extractedMaterials]);

    const loadSessions = async () => {
        try {
            setIsLoadingSessions(true);
            const res = await aiService.listChats(courseId, 0, 30);
            setSessions(res.items);
            setActiveSessionId((prev) =>
                prev && res.items.some((s) => s.id === prev) ? prev : res.items[0]?.id ?? null
            );
        } catch {
            setSessions([]);
        } finally {
            setIsLoadingSessions(false);
        }
    };

    useEffect(() => {
        void loadSessions();
        return () => {
            abortRef.current?.abort();
        };
    }, [courseId]);

    useEffect(() => {
        if (!activeSessionId) {
            setMessages([]);
            return;
        }
        const loadMessages = async () => {
            try {
                const res = await aiService.getChatDetail(activeSessionId);
                setMessages(res.detail.messages);
            } catch {
                setMessages([]);
            }
        };
        void loadMessages();
    }, [activeSessionId]);

    useEffect(() => {
        endRef.current?.scrollIntoView({ behavior: "smooth" });
    }, [messages, isSending]);

    const handleCreateSession = async (e?: React.FormEvent) => {
        e?.preventDefault();
        const title = newSessionTitle.trim() || `Hỏi đáp môn học (${new Date().toLocaleDateString("vi-VN")})`;
        try {
            setIsCreatingSession(true);
            const session = await aiService.createChat({ title, courseId });
            setSessions((prev) => [session, ...prev]);
            setActiveSessionId(session.id);
            setMessages([]);
            setNewSessionTitle("");
            toast.success("Đã tạo phiên hỏi đáp mới.");
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Tạo phiên hỏi đáp thất bại."));
        } finally {
            setIsCreatingSession(false);
        }
    };

    const handleDeleteSession = async (sessionId: number) => {
        if (!window.confirm("Bạn có chắc muốn xóa phiên hỏi đáp này không?")) return;
        try {
            await aiService.deleteChat(sessionId);
            const remaining = sessions.filter((s) => s.id !== sessionId);
            setSessions(remaining);
            if (activeSessionId === sessionId) {
                setActiveSessionId(remaining[0]?.id ?? null);
            }
            toast.success("Đã xóa phiên hỏi đáp.");
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Xóa phiên hỏi đáp thất bại."));
        }
    };

    const toggleMaterial = (matId: number) => {
        setSelectedMaterialIds((prev) =>
            prev.includes(matId) ? prev.filter((id) => id !== matId) : [...prev, matId]
        );
    };

    const handleSend = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!chatInput.trim() || isSending) return;
        if (selectedMaterialIds.length === 0) {
            toast.error("Vui lòng chọn ít nhất 1 tài liệu làm ngữ cảnh hỏi đáp.");
            return;
        }

        let sessionId = activeSessionId;
        if (!sessionId) {
            try {
                const created = await aiService.createChat({
                    title: chatInput.trim().slice(0, 60),
                    courseId
                });
                setSessions((prev) => [created, ...prev]);
                setActiveSessionId(created.id);
                sessionId = created.id;
            } catch (err: unknown) {
                toast.error(getFriendlyErrorMessage(err, "Không thể tạo phiên hỏi đáp."));
                return;
            }
        }

        const content = chatInput.trim();
        setChatInput("");
        const userTempId = Date.now();
        const assistantTempId = userTempId + 1;

        setMessages((prev) => [
            ...prev,
            {
                id: userTempId,
                role: "USER",
                content,
                grounded: true,
                sources: [],
                aiAddedNote: null,
                createdAt: new Date().toISOString()
            },
            {
                id: assistantTempId,
                role: "ASSISTANT",
                content: "",
                grounded: true,
                sources: [],
                aiAddedNote: null,
                createdAt: new Date().toISOString()
            }
        ]);
        setIsSending(true);

        const controller = new AbortController();
        abortRef.current = controller;

        const applyFinal = (answer: Awaited<ReturnType<typeof aiService.sendMessage>>) => {
            const finalMsg: AiChatMessage = {
                id: answer.messageId,
                role: "ASSISTANT",
                content: answer.answer,
                grounded: answer.grounded,
                sources: answer.sources,
                aiAddedNote: answer.aiAddedNote,
                model: answer.model,
                promptVersion: answer.promptVersion,
                createdAt: answer.createdAt
            };
            setMessages((prev) =>
                prev.map((m) => (m.id === assistantTempId || m.id === answer.messageId ? finalMsg : m))
            );
        };

        try {
            const finalAnswer = await aiService.streamMessage(
                sessionId,
                {
                    content,
                    materialIds: selectedMaterialIds,
                    allowExternalKnowledge: allowExternal
                },
                {
                    onSources: ({ grounded, sources }) => {
                        setMessages((prev) =>
                            prev.map((m) =>
                                m.id === assistantTempId ? { ...m, grounded, sources } : m
                            )
                        );
                    },
                    onDelta: (delta) => {
                        setMessages((prev) =>
                            prev.map((m) =>
                                m.id === assistantTempId ? { ...m, content: m.content + delta } : m
                            )
                        );
                    },
                    onDone: applyFinal
                },
                controller.signal
            );
            applyFinal(finalAnswer);
        } catch (err: unknown) {
            if (isAbortError(err) || controller.signal.aborted) {
                setMessages((prev) =>
                    prev.filter((m) => !(m.id === assistantTempId && !m.content.trim()))
                );
                return;
            }
            if (shouldFallbackStreamError(err)) {
                try {
                    const fallback = await aiService.sendMessage(sessionId, {
                        content,
                        materialIds: selectedMaterialIds,
                        allowExternalKnowledge: allowExternal
                    });
                    applyFinal(fallback);
                    return;
                } catch (fbErr: unknown) {
                    setMessages((prev) => prev.filter((m) => m.id !== assistantTempId));
                    toast.error(getFriendlyErrorMessage(fbErr, "Không nhận được phản hồi từ AI."));
                    return;
                }
            }
            setMessages((prev) => prev.filter((m) => m.id !== assistantTempId));
            toast.error(getFriendlyErrorMessage(err, "Không nhận được phản hồi từ AI."));
        } finally {
            if (abortRef.current === controller) abortRef.current = null;
            setIsSending(false);
        }
    };

    if (extractedMaterials.length === 0) {
        return (
            <EmptyState
                icon={<MessageSquare className="w-8 h-8 text-slate-400" />}
                title="Chưa có tài liệu sẵn sàng để hỏi đáp"
                description="Tải lên tài liệu PDF, DOCX hoặc TXT và đợi trích xuất xong để bắt đầu hỏi đáp bám sát nội dung môn học."
                action={
                    <Button size="sm" onClick={onGoToMaterials} className="gap-2">
                        <FileText className="w-4 h-4" />
                        <span>Đi tới Tài liệu môn học</span>
                    </Button>
                }
            />
        );
    }

    return (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
            {/* Left: sessions + material scope */}
            <div className="lg:col-span-4 space-y-4">
                <Card>
                    <CardContent className="p-4 space-y-3">
                        <form onSubmit={(e) => void handleCreateSession(e)} className="flex gap-2">
                            <Input
                                value={newSessionTitle}
                                onChange={(e) => setNewSessionTitle(e.target.value)}
                                placeholder="Tên phiên hỏi đáp mới..."
                                className="h-9 text-xs"
                                disabled={isCreatingSession}
                            />
                            <Button
                                type="submit"
                                size="sm"
                                disabled={isCreatingSession}
                                className="h-9 px-3 shrink-0 gap-1"
                            >
                                <Plus className="w-3.5 h-3.5" />
                                <span>Mới</span>
                            </Button>
                        </form>

                        <div className="space-y-1.5 max-h-56 overflow-y-auto pr-1">
                            {isLoadingSessions ? (
                                <p className="py-4 text-center text-xs text-slate-400">Đang tải phiên chat...</p>
                            ) : sessions.length === 0 ? (
                                <p className="py-4 text-center text-xs text-slate-400">
                                    Chưa có phiên nào. Gõ câu hỏi bên phải để bắt đầu ngay!
                                </p>
                            ) : (
                                sessions.map((s) => (
                                    <div
                                        key={s.id}
                                        onClick={() => setActiveSessionId(s.id)}
                                        className={`p-2.5 rounded-lg border cursor-pointer flex items-center justify-between gap-2 transition ${
                                            activeSessionId === s.id
                                                ? "border-primary bg-blue-50/70 text-primary font-medium"
                                                : "border-slate-200 bg-white hover:bg-slate-50 text-slate-700"
                                        }`}
                                    >
                                        <span className="text-xs truncate flex-1">{s.title}</span>
                                        <Button
                                            variant="ghost"
                                            size="sm"
                                            onClick={(e) => {
                                                e.stopPropagation();
                                                void handleDeleteSession(s.id);
                                            }}
                                            className="h-6 w-6 p-0 text-slate-400 hover:text-rose-600 shrink-0"
                                        >
                                            <Trash2 className="w-3 h-3" />
                                        </Button>
                                    </div>
                                ))
                            )}
                        </div>
                    </CardContent>
                </Card>

                <Card>
                    <CardContent className="p-4 space-y-2.5">
                        <h3 className="text-xs font-bold uppercase tracking-wide text-slate-600">
                            Nguồn tài liệu ({selectedMaterialIds.length}/{extractedMaterials.length})
                        </h3>
                        <div className="space-y-1.5 max-h-48 overflow-y-auto pr-1">
                            {extractedMaterials.map((m) => (
                                <label
                                    key={m.id}
                                    className="flex items-center gap-2 text-xs text-slate-700 cursor-pointer p-1.5 rounded hover:bg-slate-50"
                                >
                                    <input
                                        type="checkbox"
                                        checked={selectedMaterialIds.includes(m.id)}
                                        onChange={() => toggleMaterial(m.id)}
                                        className="h-3.5 w-3.5 rounded border-slate-300 text-primary shrink-0"
                                    />
                                    <span className="truncate">{m.fileName}</span>
                                </label>
                            ))}
                        </div>
                        <label className="pt-2 border-t border-slate-100 flex items-center gap-2 text-xs text-slate-600 cursor-pointer">
                            <input
                                type="checkbox"
                                checked={allowExternal}
                                onChange={(e) => setAllowExternal(e.target.checked)}
                                className="h-3.5 w-3.5 rounded border-slate-300 text-primary shrink-0"
                            />
                            <span>Cho phép bổ sung kiến thức ngoài tài liệu</span>
                        </label>
                    </CardContent>
                </Card>
            </div>

            {/* Right: Chat window */}
            <div className="lg:col-span-8">
                <Card className="overflow-hidden">
                    <div className="h-[460px] overflow-y-auto p-4 space-y-4 bg-slate-50/40">
                        {messages.length === 0 ? (
                            <div className="h-full flex flex-col items-center justify-center text-center space-y-2">
                                <Bot className="w-10 h-10 text-primary/50" />
                                <p className="text-sm font-semibold text-slate-700">
                                    Hỏi đáp trực tiếp trên tài liệu môn học
                                </p>
                                <p className="text-xs text-slate-500 max-w-md">
                                    Đặt câu hỏi về bất kỳ khái niệm, bài tập hay slide nào trong các tài liệu đã chọn.
                                </p>
                            </div>
                        ) : (
                            messages.map((msg) => (
                                <div
                                    key={msg.id}
                                    className={`flex ${msg.role === "USER" ? "justify-end" : "justify-start"}`}
                                >
                                    <div
                                        className={`max-w-[85%] rounded-2xl px-4 py-3 text-sm shadow-sm ${
                                            msg.role === "USER"
                                                ? "bg-primary text-white"
                                                : "bg-white border border-slate-200 text-slate-800"
                                        }`}
                                    >
                                        {msg.role === "ASSISTANT" ? (
                                            msg.content ? (
                                                <div className="prose prose-sm max-w-none text-slate-800">
                                                    <ReactMarkdown remarkPlugins={[remarkGfm]}>
                                                        {msg.content}
                                                    </ReactMarkdown>
                                                </div>
                                            ) : (
                                                <div className="flex items-center gap-2 text-xs text-slate-500">
                                                    <Loader2 className="w-3.5 h-3.5 animate-spin" />
                                                    <span>Đang tìm kiếm trong tài liệu...</span>
                                                </div>
                                            )
                                        ) : (
                                            <p className="whitespace-pre-wrap">{msg.content}</p>
                                        )}

                                        {msg.role === "ASSISTANT" && msg.sources && msg.sources.length > 0 && (
                                            <div className="mt-2 pt-2 border-t border-slate-100 flex flex-wrap gap-1">
                                                {msg.sources.slice(0, 3).map((src, idx) => (
                                                    <Badge
                                                        key={`${msg.id}-src-${idx}`}
                                                        variant="outline"
                                                        className="text-[10px]"
                                                    >
                                                        {src.fileName || `Nguồn ${idx + 1}`}
                                                        {src.page ? ` • tr.${src.page}` : ""}
                                                    </Badge>
                                                ))}
                                            </div>
                                        )}
                                    </div>
                                </div>
                            ))
                        )}
                        <div ref={endRef} />
                    </div>

                    <form
                        onSubmit={(e) => void handleSend(e)}
                        className="p-3 bg-white border-t border-border flex items-center gap-2"
                    >
                        <Input
                            value={chatInput}
                            onChange={(e) => setChatInput(e.target.value)}
                            placeholder="Nhập câu hỏi về nội dung môn học..."
                            disabled={isSending}
                            className="flex-1"
                        />
                        {isSending ? (
                            <Button
                                type="button"
                                variant="outline"
                                size="sm"
                                onClick={() => abortRef.current?.abort()}
                                className="gap-1.5 text-rose-600 border-rose-200 hover:bg-rose-50 h-10 shrink-0"
                            >
                                <StopCircle className="w-4 h-4" />
                                <span>Dừng</span>
                            </Button>
                        ) : (
                            <Button
                                type="submit"
                                size="sm"
                                disabled={!chatInput.trim()}
                                className="gap-1.5 h-10 shrink-0"
                            >
                                <Send className="w-4 h-4" />
                                <span>Gửi</span>
                            </Button>
                        )}
                    </form>
                </Card>
            </div>
        </div>
    );
};

// =============================================================================
// 3. TAB: GIẢI THÍCH NHANH
// =============================================================================
export const CourseExplainTab: React.FC<CourseAiTabBaseProps> = ({
    materials,
    onGoToMaterials
}) => {
    const extractedMaterials = useMemo(
        () => materials.filter((m) => m.status === "EXTRACTED"),
        [materials]
    );

    const [selectedMaterialId, setSelectedMaterialId] = useState<number | "">("");
    const [concept, setConcept] = useState<string>("");
    const [contextSnippet, setContextSnippet] = useState<string>("");
    const [allowExternal, setAllowExternal] = useState<boolean>(true);
    const [result, setResult] = useState<{
        concept: string;
        explanation: string;
        grounded: boolean;
        sources: AiSourceCitation[];
        aiAddedNote: string | null;
    } | null>(null);

    useEffect(() => {
        if (extractedMaterials.length === 0) {
            setSelectedMaterialId("");
            return;
        }
        const exists = extractedMaterials.some((m) => m.id === selectedMaterialId);
        if (!exists) {
            setSelectedMaterialId(extractedMaterials[0].id);
        }
    }, [extractedMaterials, selectedMaterialId]);

    const {
        isLoading,
        progressText,
        stageMessage,
        streamedText,
        startJob,
        cancel
    } = useAiJob(null, {
        onCompleted: (job) => {
            toast.success("Đã giải thích khái niệm xong!");
            if (job.resultPayload) {
                setResult(
                    job.resultPayload as unknown as {
                        concept: string;
                        explanation: string;
                        grounded: boolean;
                        sources: AiSourceCitation[];
                        aiAddedNote: string | null;
                    }
                );
            }
        },
        onError: (err) => {
            toast.error(getFriendlyErrorMessage(err, "Không thể giải thích khái niệm."));
        }
    });

    const handleSubmit = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!concept.trim() || typeof selectedMaterialId !== "number") return;
        try {
            setResult(null);
            const accepted = await aiService.requestExplanation({
                materialId: selectedMaterialId,
                concept: concept.trim(),
                contextSnippet: contextSnippet.trim() || undefined,
                allowExternalKnowledge: allowExternal
            });
            startJob(accepted.jobId);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Yêu cầu giải thích thất bại."));
        }
    };

    if (extractedMaterials.length === 0) {
        return (
            <EmptyState
                icon={<Lightbulb className="w-8 h-8 text-slate-400" />}
                title="Chưa có tài liệu sẵn sàng để giải thích nhanh"
                description="Tải lên tài liệu PDF, DOCX hoặc TXT để AI giải thích khái niệm bám sát ngữ cảnh môn học."
                action={
                    <Button size="sm" onClick={onGoToMaterials} className="gap-2">
                        <FileText className="w-4 h-4" />
                        <span>Đi tới Tài liệu môn học</span>
                    </Button>
                }
            />
        );
    }

    return (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
            <div className="lg:col-span-5">
                <Card>
                    <CardContent className="p-5">
                        <form onSubmit={(e) => void handleSubmit(e)} className="space-y-4">
                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Tài liệu tham chiếu
                                </label>
                                <select
                                    value={selectedMaterialId}
                                    onChange={(e) => setSelectedMaterialId(Number(e.target.value))}
                                    disabled={isLoading}
                                    className="w-full text-sm rounded-lg border border-border bg-white p-2.5 focus:outline-none focus:ring-2 focus:ring-primary/20"
                                >
                                    {extractedMaterials.map((m) => (
                                        <option key={m.id} value={m.id}>
                                            {m.fileName}
                                        </option>
                                    ))}
                                </select>
                            </div>

                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Khái niệm cần giải thích <span className="text-rose-500">*</span>
                                </label>
                                <Input
                                    value={concept}
                                    onChange={(e) => setConcept(e.target.value)}
                                    placeholder="Ví dụ: Kiểm soát tắc nghẽn TCP, Chuẩn hóa 3NF..."
                                    required
                                    disabled={isLoading}
                                />
                            </div>

                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Đoạn ngữ cảnh (tùy chọn)
                                </label>
                                <textarea
                                    value={contextSnippet}
                                    onChange={(e) => setContextSnippet(e.target.value)}
                                    placeholder="Dán đoạn câu hoặc công thức bạn chưa hiểu rõ..."
                                    disabled={isLoading}
                                    className="w-full min-h-[90px] rounded-lg border border-border bg-white p-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
                                />
                            </div>

                            <label className="flex items-center gap-2 text-xs text-slate-600 cursor-pointer">
                                <input
                                    type="checkbox"
                                    checked={allowExternal}
                                    onChange={(e) => setAllowExternal(e.target.checked)}
                                    disabled={isLoading}
                                    className="h-3.5 w-3.5 rounded border-slate-300 text-primary"
                                />
                                <span>Cho phép AI thêm ví dụ mở rộng ngoài tài liệu</span>
                            </label>

                            {isLoading ? (
                                <Button
                                    type="button"
                                    variant="outline"
                                    onClick={() => void cancel()}
                                    className="w-full gap-2 text-rose-600 border-rose-200 hover:bg-rose-50"
                                >
                                    <StopCircle className="w-4 h-4" />
                                    <span>Hủy yêu cầu</span>
                                </Button>
                            ) : (
                                <Button type="submit" disabled={!concept.trim()} className="w-full gap-2">
                                    <Lightbulb className="w-4 h-4" />
                                    <span>Giải thích nhanh</span>
                                </Button>
                            )}
                        </form>
                    </CardContent>
                </Card>
            </div>

            <div className="lg:col-span-7">
                <Card>
                    <CardContent className="p-6 min-h-[340px]">
                        {isLoading ? (
                            <div className="space-y-4">
                                <div className="flex items-center gap-2 text-sm font-semibold text-primary">
                                    <Loader2 className="w-4 h-4 animate-spin" />
                                    <span>{stageMessage || progressText || "AI đang phân tích khái niệm..."}</span>
                                </div>
                                {streamedText && (
                                    <div className="prose prose-sm max-w-none text-slate-800">
                                        <ReactMarkdown remarkPlugins={[remarkGfm]}>
                                            {streamedText}
                                        </ReactMarkdown>
                                    </div>
                                )}
                            </div>
                        ) : result ? (
                            <div className="space-y-3">
                                <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-100">
                                    <h3 className="text-base font-bold text-slate-900">
                                        {result.concept}
                                    </h3>
                                    <Badge variant={result.grounded ? "success" : "warning"} className="text-[11px]">
                                        {result.grounded ? "Bám sát tài liệu" : "Có kiến thức mở rộng"}
                                    </Badge>
                                </div>
                                <div className="prose prose-sm max-w-none text-slate-800 leading-relaxed">
                                    <ReactMarkdown remarkPlugins={[remarkGfm]}>
                                        {result.explanation}
                                    </ReactMarkdown>
                                </div>
                                {result.aiAddedNote && (
                                    <div className="p-3 rounded-lg bg-amber-50 border border-amber-200 text-xs text-amber-900">
                                        {result.aiAddedNote}
                                    </div>
                                )}
                            </div>
                        ) : (
                            <div className="h-72 flex flex-col items-center justify-center text-center space-y-2">
                                <Lightbulb className="w-10 h-10 text-amber-300" />
                                <p className="text-sm font-semibold text-slate-700">
                                    Nhập khái niệm khó để AI giải thích dễ hiểu
                                </p>
                                <p className="text-xs text-slate-500 max-w-md">
                                    Bạn có thể dán thêm đoạn văn hoặc công thức để AI giải thích đúng theo ngữ cảnh trong tài liệu môn học.
                                </p>
                            </div>
                        )}
                    </CardContent>
                </Card>
            </div>
        </div>
    );
};
