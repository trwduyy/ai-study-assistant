import React, { useRef, useState } from "react";
import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import {
    Bold,
    Code,
    Eye,
    FileText,
    List,
    ListOrdered,
    Pencil,
    Quote
} from "lucide-react";
import { cn } from "../../lib/utils";

export interface InstructionEditorProps {
    id?: string;
    label: string;
    value: string;
    onChange: (value: string) => void;
    placeholder?: string;
    disabled?: boolean;
    templateText: string;
    helperText?: string;
    className?: string;
}

export const InstructionEditor: React.FC<InstructionEditorProps> = ({
    id,
    label,
    value,
    onChange,
    placeholder,
    disabled = false,
    templateText,
    helperText = "Có thể dùng **in đậm**, danh sách (- / 1.), trích dẫn (>) hoặc `mã ngắn`.",
    className
}) => {
    const textareaRef = useRef<HTMLTextAreaElement | null>(null);
    const [isPreview, setIsPreview] = useState<boolean>(false);

    const focusWithSelection = (nextValue: string, start: number, end: number) => {
        onChange(nextValue);
        window.requestAnimationFrame(() => {
            const el = textareaRef.current;
            if (!el) return;
            el.focus();
            el.setSelectionRange(start, end);
        });
    };

    const wrapSelection = (prefix: string, suffix: string, fallbackText: string) => {
        if (disabled || isPreview) return;
        const el = textareaRef.current;
        if (!el) {
            onChange(`${value}${prefix}${fallbackText}${suffix}`);
            return;
        }
        const start = el.selectionStart ?? value.length;
        const end = el.selectionEnd ?? value.length;
        const selected = value.slice(start, end);
        const content = selected || fallbackText;
        const nextValue = `${value.slice(0, start)}${prefix}${content}${suffix}${value.slice(end)}`;
        const cursorStart = start + prefix.length;
        const cursorEnd = cursorStart + content.length;
        focusWithSelection(nextValue, cursorStart, cursorEnd);
    };

    const prefixLines = (mode: "bullet" | "numbered" | "quote") => {
        if (disabled || isPreview) return;
        const el = textareaRef.current;
        if (!el) return;

        const start = el.selectionStart ?? value.length;
        const end = el.selectionEnd ?? value.length;
        const lineStart = value.lastIndexOf("\n", Math.max(0, start - 1)) + 1;
        const nextNewline = value.indexOf("\n", end);
        const lineEnd = nextNewline === -1 ? value.length : nextNewline;

        const block = value.slice(lineStart, lineEnd);
        const lines = block ? block.split("\n") : [""];
        const formatted = lines
            .map((line, index) => {
                const trimmed = line.replace(/^(\s*)(?:[-*]\s+|\d+\.\s+|>\s+)?/, "$1");
                if (mode === "bullet") return `- ${trimmed || "Nội dung mục"}`;
                if (mode === "numbered") return `${index + 1}. ${trimmed || "Nội dung mục"}`;
                return `> ${trimmed || "Lưu ý quan trọng"}`;
            })
            .join("\n");

        const nextValue = `${value.slice(0, lineStart)}${formatted}${value.slice(lineEnd)}`;
        focusWithSelection(nextValue, lineStart, lineStart + formatted.length);
    };

    const handleInsertTemplate = () => {
        if (disabled) return;
        if (value.trim().length > 0) {
            const confirmed = window.confirm(
                "Khung soạn thảo đang có nội dung. Bạn có muốn chèn thêm cấu trúc mẫu vào cuối nội dung hiện tại không?"
            );
            if (!confirmed) return;
            const nextValue = `${value.trimEnd()}\n\n${templateText}`;
            onChange(nextValue);
            setIsPreview(false);
            window.requestAnimationFrame(() => {
                textareaRef.current?.focus();
            });
            return;
        }
        onChange(templateText);
        setIsPreview(false);
        window.requestAnimationFrame(() => {
            textareaRef.current?.focus();
        });
    };

    const toolbarButtons: Array<{
        key: string;
        label: string;
        icon: React.ReactNode;
        onClick: () => void;
    }> = [
        {
            key: "bold",
            label: "In đậm",
            icon: <Bold className="h-3.5 w-3.5" />,
            onClick: () => wrapSelection("**", "**", "nội dung in đậm")
        },
        {
            key: "bullet",
            label: "Danh sách gạch đầu dòng",
            icon: <List className="h-3.5 w-3.5" />,
            onClick: () => prefixLines("bullet")
        },
        {
            key: "numbered",
            label: "Danh sách đánh số",
            icon: <ListOrdered className="h-3.5 w-3.5" />,
            onClick: () => prefixLines("numbered")
        },
        {
            key: "quote",
            label: "Khối trích dẫn",
            icon: <Quote className="h-3.5 w-3.5" />,
            onClick: () => prefixLines("quote")
        },
        {
            key: "code",
            label: "Đoạn mã ngắn",
            icon: <Code className="h-3.5 w-3.5" />,
            onClick: () => wrapSelection("`", "`", "mã")
        }
    ];

    return (
        <div className={cn("space-y-1.5", className)}>
            <div className="flex items-center justify-between gap-2">
                <label htmlFor={id} className="text-xs font-semibold text-slate-700">
                    {label}
                </label>
            </div>

            <div className="overflow-hidden rounded-lg border border-[#E2E8F0] bg-white transition-colors focus-within:border-[#2563EB] focus-within:ring-2 focus-within:ring-[#2563EB]/20">
                {/* Compact Formatting Toolbar */}
                <div className="flex flex-wrap items-center justify-between gap-1.5 border-b border-[#E2E8F0] bg-slate-50/80 px-2 py-1.5">
                    <div className="flex items-center gap-0.5">
                        {toolbarButtons.map((btn) => (
                            <button
                                key={btn.key}
                                type="button"
                                onClick={btn.onClick}
                                disabled={disabled || isPreview}
                                title={btn.label}
                                aria-label={btn.label}
                                className="inline-flex h-7 w-7 items-center justify-center rounded-md text-slate-600 transition-colors hover:bg-slate-200/70 hover:text-slate-900 disabled:pointer-events-none disabled:opacity-40"
                            >
                                {btn.icon}
                            </button>
                        ))}
                    </div>

                    <div className="flex items-center gap-1.5">
                        <button
                            type="button"
                            onClick={handleInsertTemplate}
                            disabled={disabled}
                            className="inline-flex h-7 items-center gap-1 rounded-md border border-[#E2E8F0] bg-white px-2 text-[11px] font-medium text-slate-700 transition-colors hover:bg-slate-100 hover:text-slate-900 disabled:pointer-events-none disabled:opacity-50 whitespace-nowrap"
                        >
                            <FileText className="h-3 w-3 text-[#2563EB] shrink-0" />
                            <span>Chèn cấu trúc mẫu</span>
                        </button>

                        <button
                            type="button"
                            onClick={() => setIsPreview((prev) => !prev)}
                            disabled={disabled}
                            aria-pressed={isPreview}
                            className={cn(
                                "inline-flex h-7 items-center gap-1 rounded-md px-2 text-[11px] font-semibold transition-colors disabled:pointer-events-none disabled:opacity-50 whitespace-nowrap",
                                isPreview
                                    ? "bg-[#2563EB] text-white"
                                    : "border border-[#E2E8F0] bg-white text-slate-700 hover:bg-slate-100 hover:text-slate-900"
                            )}
                        >
                            {isPreview ? (
                                <>
                                    <Pencil className="h-3 w-3 shrink-0" />
                                    <span>Soạn thảo</span>
                                </>
                            ) : (
                                <>
                                    <Eye className="h-3 w-3 shrink-0" />
                                    <span>Xem trước</span>
                                </>
                            )}
                        </button>
                    </div>
                </div>

                {/* Editor / Preview Area */}
                {isPreview ? (
                    <div className="min-h-[140px] max-h-[280px] overflow-y-auto p-3 text-sm leading-relaxed text-slate-800 bg-white">
                        {value.trim() ? (
                            <ReactMarkdown
                                remarkPlugins={[remarkGfm]}
                                components={{
                                    p: ({ children }) => <p className="mb-2 last:mb-0">{children}</p>,
                                    ul: ({ children }) => (
                                        <ul className="mb-2 list-disc pl-5 space-y-1 last:mb-0">{children}</ul>
                                    ),
                                    ol: ({ children }) => (
                                        <ol className="mb-2 list-decimal pl-5 space-y-1 last:mb-0">{children}</ol>
                                    ),
                                    blockquote: ({ children }) => (
                                        <blockquote className="mb-2 border-l-2 border-[#2563EB] bg-blue-50/50 pl-3 py-1 text-slate-700 rounded-r last:mb-0">
                                            {children}
                                        </blockquote>
                                    ),
                                    code: ({ children }) => (
                                        <code className="rounded bg-slate-100 px-1.5 py-0.5 font-mono text-xs text-slate-800">
                                            {children}
                                        </code>
                                    ),
                                    strong: ({ children }) => (
                                        <strong className="font-semibold text-slate-900">{children}</strong>
                                    )
                                }}
                            >
                                {value}
                            </ReactMarkdown>
                        ) : (
                            <p className="text-xs italic text-slate-400">
                                Chưa có nội dung để xem trước.
                            </p>
                        )}
                    </div>
                ) : (
                    <textarea
                        ref={textareaRef}
                        id={id}
                        value={value}
                        onChange={(e) => onChange(e.target.value)}
                        placeholder={placeholder}
                        rows={5}
                        disabled={disabled}
                        className="block w-full min-h-[140px] resize-y border-0 bg-white p-3 text-sm leading-relaxed text-slate-900 placeholder:text-slate-400 focus:outline-none disabled:cursor-not-allowed disabled:bg-slate-50 disabled:opacity-50"
                    />
                )}
            </div>

            {/* Footer hint & character counter */}
            <div className="flex items-center justify-between gap-3 px-0.5 text-[11px] text-slate-500">
                <span className="truncate">{helperText}</span>
                <span className="shrink-0 whitespace-nowrap tabular-nums text-slate-400">
                    {value.length.toLocaleString("vi-VN")} ký tự
                </span>
            </div>
        </div>
    );
};

export default InstructionEditor;
