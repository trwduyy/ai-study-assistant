import React, { useEffect, useMemo, useRef, useState } from "react";
import { Calendar as CalendarIcon, ChevronLeft, ChevronRight } from "lucide-react";
import { cn } from "../../lib/utils";
import { isoDateToDdMmYyyy, toLocalDateValue, validateDdMmYyyy } from "../../utils/dateFormat";

export interface DateInputProps {
    value: string; // yyyy-MM-dd or ""
    onChange: (isoDate: string) => void;
    required?: boolean;
    disabled?: boolean;
    placeholder?: string;
    className?: string;
    id?: string;
    name?: string;
    min?: string;
    max?: string;
    align?: "left" | "right";
}

function maskDateText(raw: string): string {
    const digits = raw.replace(/\D/g, "").slice(0, 8);
    if (digits.length <= 2) {
        return digits;
    }
    if (digits.length <= 4) {
        return `${digits.slice(0, 2)}/${digits.slice(2)}`;
    }
    return `${digits.slice(0, 2)}/${digits.slice(2, 4)}/${digits.slice(4)}`;
}

function maskTimeText(raw: string): string {
    const digits = raw.replace(/\D/g, "").slice(0, 4);
    if (digits.length <= 2) {
        return digits;
    }
    return `${digits.slice(0, 2)}:${digits.slice(2)}`;
}

function isValidTime(str: string): boolean {
    const match = str.match(/^(\d{2}):(\d{2})$/);
    if (!match) {
        return false;
    }
    const h = Number(match[1]);
    const m = Number(match[2]);
    return h >= 0 && h <= 23 && m >= 0 && m <= 59;
}

const WEEKDAY_HEADERS = ["T2", "T3", "T4", "T5", "T6", "T7", "CN"];

export const DateInput: React.FC<DateInputProps> = ({
    value,
    onChange,
    required,
    disabled,
    placeholder = "dd/mm/yyyy",
    className,
    id,
    name,
    align = "left"
}) => {
    const [text, setText] = useState<string>(() => isoDateToDdMmYyyy(value));
    const [error, setError] = useState<string | null>(null);
    const [isOpen, setIsOpen] = useState(false);
    const containerRef = useRef<HTMLDivElement>(null);
    const inputRef = useRef<HTMLInputElement>(null);

    const [viewDate, setViewDate] = useState<Date>(() => {
        if (value && /^\d{4}-\d{2}-\d{2}$/.test(value)) {
            const [y, m] = value.split("-").map(Number);
            return new Date(y, m - 1, 1);
        }
        const now = new Date();
        return new Date(now.getFullYear(), now.getMonth(), 1);
    });

    useEffect(() => {
        const formatted = isoDateToDdMmYyyy(value);
        if (value && formatted) {
            setText(formatted);
            setError(null);
            inputRef.current?.setCustomValidity("");
            const [y, m] = value.split("-").map(Number);
            setViewDate(new Date(y, m - 1, 1));
        } else if (!value && !text) {
            setError(null);
            inputRef.current?.setCustomValidity("");
        } else if (!value && text.length === 10) {
            // Cleared externally
            const res = validateDdMmYyyy(text);
            if (res.valid) {
                setText("");
                setError(null);
                inputRef.current?.setCustomValidity("");
            }
        }
    }, [value]);

    useEffect(() => {
        if (!isOpen) return;
        const handleClickOutside = (event: MouseEvent) => {
            if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
                setIsOpen(false);
            }
        };
        document.addEventListener("mousedown", handleClickOutside);
        return () => document.removeEventListener("mousedown", handleClickOutside);
    }, [isOpen]);

    const applyValidation = (nextText: string, emitEmptyOnIncomplete = true) => {
        const trimmed = nextText.trim();
        if (!trimmed) {
            setError(null);
            inputRef.current?.setCustomValidity(required ? "Vui lòng nhập ngày." : "");
            onChange("");
            return;
        }
        if (trimmed.length < 10) {
            if (emitEmptyOnIncomplete) {
                onChange("");
            }
            return;
        }
        const result = validateDdMmYyyy(trimmed);
        if (result.valid) {
            setError(null);
            inputRef.current?.setCustomValidity("");
            onChange(result.isoDate);
        } else {
            setError(result.error);
            inputRef.current?.setCustomValidity(result.error);
            onChange("");
        }
    };

    const handleTextChange = (e: React.ChangeEvent<HTMLInputElement>) => {
        const masked = maskDateText(e.target.value);
        setText(masked);
        if (masked.length === 10) {
            applyValidation(masked);
        } else if (masked.length === 0) {
            applyValidation("");
        } else {
            setError(null);
            inputRef.current?.setCustomValidity("Ngày phải theo định dạng dd/mm/yyyy.");
            onChange("");
        }
    };

    const handleBlur = () => {
        const trimmed = text.trim();
        if (trimmed.length > 0 && trimmed.length < 10) {
            const msg = "Ngày phải theo định dạng dd/mm/yyyy (ví dụ: 25/11/2026).";
            setError(msg);
            inputRef.current?.setCustomValidity(msg);
        } else {
            applyValidation(trimmed);
        }
    };

    const calendarDays = useMemo(() => {
        const year = viewDate.getFullYear();
        const month = viewDate.getMonth();
        const firstDay = new Date(year, month, 1);
        const startOffset = (firstDay.getDay() + 6) % 7; // Monday = 0
        const daysInMonth = new Date(year, month + 1, 0).getDate();
        const cells: Array<Date | null> = [];
        for (let i = 0; i < startOffset; i++) {
            cells.push(null);
        }
        for (let d = 1; d <= daysInMonth; d++) {
            cells.push(new Date(year, month, d));
        }
        return cells;
    }, [viewDate]);

    const handleSelectDay = (day: Date) => {
        const iso = toLocalDateValue(day);
        setText(isoDateToDdMmYyyy(iso));
        setError(null);
        inputRef.current?.setCustomValidity("");
        onChange(iso);
        setIsOpen(false);
    };

    const todayIso = toLocalDateValue(new Date());

    return (
        <div ref={containerRef} className="relative">
            <div className="relative">
                <input
                    ref={inputRef}
                    id={id}
                    name={name}
                    type="text"
                    inputMode="numeric"
                    maxLength={10}
                    value={text}
                    onChange={handleTextChange}
                    onBlur={handleBlur}
                    placeholder={placeholder}
                    required={required}
                    disabled={disabled}
                    className={cn(
                        "flex h-10 w-full rounded-md border border-border bg-surface pl-3 pr-9 py-2 text-sm text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary disabled:cursor-not-allowed disabled:opacity-50",
                        error && "border-red-500 focus-visible:ring-red-500",
                        className
                    )}
                />
                <button
                    type="button"
                    disabled={disabled}
                    onClick={() => setIsOpen((prev) => !prev)}
                    aria-label="Chọn ngày từ lịch"
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground disabled:opacity-50"
                >
                    <CalendarIcon className="h-4 w-4" />
                </button>
            </div>

            {error && <p className="mt-1 text-xs text-red-600">{error}</p>}

            {isOpen && !disabled && (
                <div
                    className={cn(
                        "absolute z-50 mt-1.5 w-64 rounded-lg border border-border bg-surface p-3 shadow-elevated",
                        align === "right" ? "right-0" : "left-0"
                    )}
                >
                    <div className="mb-2 flex items-center justify-between">
                        <button
                            type="button"
                            onClick={() =>
                                setViewDate(new Date(viewDate.getFullYear(), viewDate.getMonth() - 1, 1))
                            }
                            className="rounded p-1 hover:bg-slate-100"
                            aria-label="Tháng trước"
                        >
                            <ChevronLeft className="h-4 w-4" />
                        </button>
                        <span className="text-xs font-semibold text-foreground">
                            Tháng {viewDate.getMonth() + 1}/{viewDate.getFullYear()}
                        </span>
                        <button
                            type="button"
                            onClick={() =>
                                setViewDate(new Date(viewDate.getFullYear(), viewDate.getMonth() + 1, 1))
                            }
                            className="rounded p-1 hover:bg-slate-100"
                            aria-label="Tháng sau"
                        >
                            <ChevronRight className="h-4 w-4" />
                        </button>
                    </div>

                    <div className="grid grid-cols-7 gap-1 text-center text-[11px] font-medium text-muted-foreground mb-1">
                        {WEEKDAY_HEADERS.map((w) => (
                            <div key={w}>{w}</div>
                        ))}
                    </div>

                    <div className="grid grid-cols-7 gap-1 text-center text-xs">
                        {calendarDays.map((day, idx) => {
                            if (!day) {
                                return <div key={`empty-${idx}`} />;
                            }
                            const iso = toLocalDateValue(day);
                            const isSelected = value === iso;
                            const isToday = todayIso === iso;
                            return (
                                <button
                                    key={iso}
                                    type="button"
                                    onClick={() => handleSelectDay(day)}
                                    className={cn(
                                        "h-7 w-7 mx-auto rounded-md flex items-center justify-center transition-colors",
                                        isSelected
                                            ? "bg-primary text-white font-semibold"
                                            : isToday
                                            ? "bg-primary/10 text-primary font-semibold hover:bg-primary/20"
                                            : "text-foreground hover:bg-slate-100"
                                    )}
                                >
                                    {day.getDate()}
                                </button>
                            );
                        })}
                    </div>

                    <div className="mt-2 pt-2 border-t border-border flex justify-between">
                        <button
                            type="button"
                            onClick={() => {
                                setText("");
                                setError(null);
                                inputRef.current?.setCustomValidity("");
                                onChange("");
                                setIsOpen(false);
                            }}
                            className="text-[11px] text-muted-foreground hover:text-foreground"
                        >
                            Xóa
                        </button>
                        <button
                            type="button"
                            onClick={() => handleSelectDay(new Date())}
                            className="text-[11px] font-semibold text-primary hover:underline"
                        >
                            Hôm nay
                        </button>
                    </div>
                </div>
            )}
        </div>
    );
};

export interface DateTimeInputProps {
    value: string; // yyyy-MM-ddTHH:mm or ""
    onChange: (localDateTime: string) => void;
    required?: boolean;
    disabled?: boolean;
    className?: string;
}

export const DateTimeInput: React.FC<DateTimeInputProps> = ({
    value,
    onChange,
    required,
    disabled,
    className
}) => {
    const initialDate = value && value.includes("T") ? value.slice(0, 10) : "";
    const initialTime = value && value.includes("T") ? value.slice(11, 16) : "";

    const [dateIso, setDateIso] = useState<string>(initialDate);
    const [timeText, setTimeText] = useState<string>(initialTime);
    const [timeError, setTimeError] = useState<string | null>(null);
    const timeInputRef = useRef<HTMLInputElement>(null);
    const lastEmittedRef = useRef<string>(value);

    const notifyChange = (nextValue: string) => {
        lastEmittedRef.current = nextValue;
        onChange(nextValue);
    };

    useEffect(() => {
        if (value === lastEmittedRef.current) {
            return;
        }
        lastEmittedRef.current = value;
        if (value && value.includes("T")) {
            setDateIso(value.slice(0, 10));
            setTimeText(value.slice(11, 16));
            setTimeError(null);
            timeInputRef.current?.setCustomValidity("");
        } else if (!value) {
            setDateIso("");
            setTimeText("");
            setTimeError(null);
            timeInputRef.current?.setCustomValidity("");
        }
    }, [value]);

    const emitCombined = (nextDateIso: string, nextTimeText: string) => {
        if (!nextDateIso) {
            notifyChange("");
            return;
        }
        const effectiveTime = nextTimeText || "00:00";
        if (!isValidTime(effectiveTime)) {
            notifyChange("");
            return;
        }
        notifyChange(`${nextDateIso}T${effectiveTime}`);
    };

    const handleDateChange = (nextIso: string) => {
        setDateIso(nextIso);
        const nextTime = nextIso && !timeText ? "00:00" : timeText;
        if (nextIso && !timeText) {
            setTimeText("00:00");
        }
        emitCombined(nextIso, nextTime);
    };

    const handleTimeChange = (e: React.ChangeEvent<HTMLInputElement>) => {
        const masked = maskTimeText(e.target.value);
        setTimeText(masked);
        if (masked.length === 5) {
            if (isValidTime(masked)) {
                setTimeError(null);
                timeInputRef.current?.setCustomValidity("");
                emitCombined(dateIso, masked);
            } else {
                const msg = "Giờ không hợp lệ (HH:mm, 00:00 - 23:59).";
                setTimeError(msg);
                timeInputRef.current?.setCustomValidity(msg);
                notifyChange("");
            }
        } else if (masked.length === 0) {
            setTimeError(null);
            timeInputRef.current?.setCustomValidity("");
            if (dateIso) {
                emitCombined(dateIso, "00:00");
            } else {
                notifyChange("");
            }
        } else {
            setTimeError(null);
            timeInputRef.current?.setCustomValidity("Giờ phải theo định dạng HH:mm.");
            notifyChange("");
        }
    };

    const handleTimeBlur = () => {
        if (timeText.length > 0 && timeText.length < 5) {
            const msg = "Giờ phải theo định dạng HH:mm (ví dụ: 14:30).";
            setTimeError(msg);
            timeInputRef.current?.setCustomValidity(msg);
        }
    };

    return (
        <div className={cn("space-y-1", className)}>
            <div className="grid grid-cols-1 sm:grid-cols-[1fr_104px] gap-2">
                <DateInput
                    value={dateIso}
                    onChange={handleDateChange}
                    required={required}
                    disabled={disabled}
                />
                <input
                    ref={timeInputRef}
                    type="text"
                    inputMode="numeric"
                    maxLength={5}
                    value={timeText}
                    onChange={handleTimeChange}
                    onBlur={handleTimeBlur}
                    placeholder="HH:mm"
                    required={required && Boolean(dateIso)}
                    disabled={disabled}
                    aria-label="Giờ (HH:mm)"
                    className={cn(
                        "flex h-10 w-full rounded-md border border-border bg-surface px-3 py-2 text-sm text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary disabled:cursor-not-allowed disabled:opacity-50",
                        timeError && "border-red-500 focus-visible:ring-red-500"
                    )}
                />
            </div>
            {timeError && <p className="text-xs text-red-600">{timeError}</p>}
        </div>
    );
};
