export const APP_TIMEZONE = "Asia/Ho_Chi_Minh";

type DateInputValue = Date | string | number | null | undefined;

const datePartsFormatter = new Intl.DateTimeFormat("en-GB", {
    timeZone: APP_TIMEZONE,
    year: "numeric",
    month: "2-digit",
    day: "2-digit"
});

const dateTimePartsFormatter = new Intl.DateTimeFormat("en-GB", {
    timeZone: APP_TIMEZONE,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    hour12: false
});

const timePartsFormatter = new Intl.DateTimeFormat("en-GB", {
    timeZone: APP_TIMEZONE,
    hour: "2-digit",
    minute: "2-digit",
    hour12: false
});

const weekdayFormatter = new Intl.DateTimeFormat("vi-VN", {
    timeZone: APP_TIMEZONE,
    weekday: "short"
});

function toValidDate(value: DateInputValue): Date | null {
    if (value === null || value === undefined || value === "") {
        return null;
    }
    if (value instanceof Date) {
        return Number.isNaN(value.getTime()) ? null : value;
    }
    if (typeof value === "number") {
        const d = new Date(value);
        return Number.isNaN(d.getTime()) ? null : d;
    }
    const trimmed = value.trim();
    if (!trimmed) {
        return null;
    }
    // Date-only ISO string (yyyy-MM-dd) -> interpret at noon UTC or local midnight to avoid day shift
    if (/^\d{4}-\d{2}-\d{2}$/.test(trimmed)) {
        const [y, m, d] = trimmed.split("-").map(Number);
        const date = new Date(Date.UTC(y, m - 1, d, 12, 0, 0));
        return Number.isNaN(date.getTime()) ? null : date;
    }
    const parsed = new Date(trimmed);
    return Number.isNaN(parsed.getTime()) ? null : parsed;
}

function extractParts(
    formatter: Intl.DateTimeFormat,
    date: Date
): Record<string, string> {
    const map: Record<string, string> = {};
    for (const part of formatter.formatToParts(date)) {
        if (part.type !== "literal") {
            map[part.type] = part.value;
        }
    }
    // Normalize midnight "24" from some ICU locales to "00"
    if (map.hour === "24") {
        map.hour = "00";
    }
    return map;
}

/**
 * Converts `yyyy-MM-dd` (or ISO string starting with `yyyy-MM-dd`) to `dd/MM/yyyy`.
 */
export function isoDateToDdMmYyyy(isoDate: string | null | undefined): string {
    if (!isoDate) {
        return "";
    }
    const match = isoDate.trim().match(/^(\d{4})-(\d{2})-(\d{2})/);
    if (!match) {
        return "";
    }
    return `${match[3]}/${match[2]}/${match[1]}`;
}

/**
 * Formats a date/timestamp to `dd/MM/yyyy` in `Asia/Ho_Chi_Minh`.
 */
export function formatDate(value: DateInputValue, fallback = "-"): string {
    if (typeof value === "string" && /^\d{4}-\d{2}-\d{2}$/.test(value.trim())) {
        return isoDateToDdMmYyyy(value.trim());
    }
    const date = toValidDate(value);
    if (!date) {
        return fallback;
    }
    const p = extractParts(datePartsFormatter, date);
    return `${p.day}/${p.month}/${p.year}`;
}

/**
 * Formats a timestamp to `dd/MM/yyyy HH:mm` (24h) in `Asia/Ho_Chi_Minh`.
 */
export function formatDateTime(value: DateInputValue, fallback = "-"): string {
    const date = toValidDate(value);
    if (!date) {
        return fallback;
    }
    const p = extractParts(dateTimePartsFormatter, date);
    return `${p.day}/${p.month}/${p.year} ${p.hour}:${p.minute}`;
}

/**
 * Formats a timestamp to `HH:mm` (24h) in `Asia/Ho_Chi_Minh`.
 */
export function formatTime(value: DateInputValue, fallback = "-"): string {
    const date = toValidDate(value);
    if (!date) {
        return fallback;
    }
    const p = extractParts(timePartsFormatter, date);
    return `${p.hour}:${p.minute}`;
}

/**
 * Formats a timestamp to `dd/MM` in `Asia/Ho_Chi_Minh`.
 */
export function formatShortDate(value: DateInputValue, fallback = "-"): string {
    if (typeof value === "string" && /^\d{4}-\d{2}-\d{2}$/.test(value.trim())) {
        const ddMmYyyy = isoDateToDdMmYyyy(value.trim());
        return ddMmYyyy.slice(0, 5);
    }
    const date = toValidDate(value);
    if (!date) {
        return fallback;
    }
    const p = extractParts(datePartsFormatter, date);
    return `${p.day}/${p.month}`;
}

/**
 * Formats a timestamp to `dd/MM HH:mm` in `Asia/Ho_Chi_Minh`.
 */
export function formatShortDateTime(value: DateInputValue, fallback = "-"): string {
    const date = toValidDate(value);
    if (!date) {
        return fallback;
    }
    const p = extractParts(dateTimePartsFormatter, date);
    return `${p.day}/${p.month} ${p.hour}:${p.minute}`;
}

/**
 * Formats a timestamp to e.g. `Th 3, 08/12/2026` in `Asia/Ho_Chi_Minh`.
 */
export function formatWeekdayDate(value: DateInputValue, fallback = "-"): string {
    const date = toValidDate(value);
    if (!date) {
        return fallback;
    }
    const p = extractParts(datePartsFormatter, date);
    const weekday = weekdayFormatter.format(date);
    return `${weekday}, ${p.day}/${p.month}/${p.year}`;
}

/**
 * Formats a date to `Tháng M/yyyy` in `Asia/Ho_Chi_Minh`.
 */
export function formatMonthYear(value: DateInputValue, fallback = "-"): string {
    const date = toValidDate(value);
    if (!date) {
        return fallback;
    }
    const p = extractParts(datePartsFormatter, date);
    return `Tháng ${Number(p.month)}/${p.year}`;
}

export type DateValidationResult =
    | { valid: true; isoDate: string }
    | { valid: false; error: string };

/**
 * Validates a `dd/mm/yyyy` string against real calendar dates and converts to `yyyy-MM-dd`.
 */
export function validateDdMmYyyy(str: string): DateValidationResult {
    const trimmed = str.trim();
    const match = trimmed.match(/^(\d{2})\/(\d{2})\/(\d{4})$/);
    if (!match) {
        return {
            valid: false,
            error: "Ngày phải theo định dạng dd/mm/yyyy (ví dụ: 25/11/2026)."
        };
    }

    const day = Number(match[1]);
    const month = Number(match[2]);
    const year = Number(match[3]);

    if (month < 1 || month > 12) {
        return {
            valid: false,
            error: `Tháng ${match[2]} không hợp lệ (chỉ từ 01 đến 12).`
        };
    }
    if (year < 1900 || year > 2100) {
        return {
            valid: false,
            error: "Năm phải nằm trong khoảng từ 1900 đến 2100."
        };
    }

    const probe = new Date(Date.UTC(year, month - 1, day));
    if (
        probe.getUTCFullYear() !== year ||
        probe.getUTCMonth() !== month - 1 ||
        probe.getUTCDate() !== day
    ) {
        return {
            valid: false,
            error: `Ngày ${trimmed} không tồn tại trong lịch.`
        };
    }

    return {
        valid: true,
        isoDate: `${match[3]}-${match[2]}-${match[1]}`
    };
}

/**
 * Parses `dd/mm/yyyy` to `yyyy-MM-dd`, or returns `null` if invalid.
 */
export function parseDdMmYyyyToIsoDate(str: string): string | null {
    const result = validateDdMmYyyy(str);
    return result.valid ? result.isoDate : null;
}

/**
 * Formats a `Date` as local `yyyy-MM-dd` (for date-only form state).
 */
export function toLocalDateValue(date: Date): string {
    const pad = (n: number) => String(n).padStart(2, "0");
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/**
 * Converts an ISO timestamp (or Date) to `yyyy-MM-ddTHH:mm` in `Asia/Ho_Chi_Minh`.
 */
export function toDateTimeInputValue(value: DateInputValue): string {
    const date = toValidDate(value);
    if (!date) {
        return "";
    }
    const p = extractParts(dateTimePartsFormatter, date);
    return `${p.year}-${p.month}-${p.day}T${p.hour}:${p.minute}`;
}
