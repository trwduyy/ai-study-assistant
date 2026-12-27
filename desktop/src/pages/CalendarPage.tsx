import React, { useCallback, useEffect, useMemo, useState } from "react";
import {
    AlertTriangle,
    BookOpen,
    Calendar as CalendarIcon,
    CheckCircle2,
    CheckSquare,
    ChevronLeft,
    ChevronRight,
    Circle,
    Clock,
    Download,
    ExternalLink,
    FileCheck,
    FileSpreadsheet,
    Globe,
    Lock,
    Pencil,
    Plus,
    RefreshCw,
    Sparkles,
    Trash2,
    Unlink,
    UploadCloud,
    UserRound,
    Video
} from "lucide-react";
import axios from "axios";
import { toast } from "sonner";
import { useAuth } from "../contexts/AuthContext";
import classroomService from "../services/classroomService";
import planService from "../services/planService";
import scheduleService, { openExternalBrowserUrl } from "../services/scheduleService";
import {
    GeneratedMeetSummaryCard,
    MeetingLinkModeSelector
} from "../components/schedule/MeetingLinkModeSelector";
import { useGoogleConnectionStatus } from "../hooks/useGoogleConnectionStatus";
import {
    CalendarEvent,
    CalendarImportPreview,
    CalendarViewMode,
    Classroom,
    EventSource,
    EventStatus,
    EventType,
    GoogleAuthorizeMode,
    GoogleIntegrationStatus,
    Task
} from "../types";
import { Badge } from "../components/ui/badge";
import { Button } from "../components/ui/button";
import { Card, CardContent } from "../components/ui/card";
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogFooter,
    DialogHeader,
    DialogTitle
} from "../components/ui/dialog";
import { Input } from "../components/ui/input";
import { EmptyState } from "../components/common/EmptyState";
import { DateTimeInput } from "../components/ui/date-input";
import {
    formatDate,
    formatDateTime,
    formatMonthYear,
    formatShortDate,
    formatShortDateTime,
    formatTime,
    formatWeekdayDate
} from "../utils/dateFormat";
import { ErrorBanner } from "../components/common/ErrorBanner";
import { LoadingState } from "../components/common/LoadingState";
import { PageHeader } from "../components/common/PageHeader";
import { getFriendlyErrorMessage } from "../utils/errorMessages";
import { formatFileSize, formatTimezoneLabel } from "../utils/displayLabels";

const WEEKDAY_LABELS = ["Thứ 2", "Thứ 3", "Thứ 4", "Thứ 5", "Thứ 6", "Thứ 7", "CN"];

function getLocalTimezone(): string {
    try {
        return Intl.DateTimeFormat().resolvedOptions().timeZone || "Asia/Ho_Chi_Minh";
    } catch {
        return "Asia/Ho_Chi_Minh";
    }
}

function startOfLocalDay(date: Date): Date {
    return new Date(date.getFullYear(), date.getMonth(), date.getDate(), 0, 0, 0, 0);
}

function endOfLocalDay(date: Date): Date {
    return new Date(date.getFullYear(), date.getMonth(), date.getDate(), 23, 59, 59, 999);
}

function getMondayOfWeek(date: Date): Date {
    const d = startOfLocalDay(date);
    const day = d.getDay(); // 0=Sun, 1=Mon
    const diff = day === 0 ? -6 : 1 - day;
    d.setDate(d.getDate() + diff);
    return d;
}

function addDays(date: Date, days: number): Date {
    const d = new Date(date);
    d.setDate(d.getDate() + days);
    return d;
}

function toLocalDateKey(date: Date): string {
    const year = date.getFullYear();
    const month = String(date.getMonth() + 1).padStart(2, "0");
    const day = String(date.getDate()).padStart(2, "0");
    return `${year}-${month}-${day}`;
}

function toDateTimeLocalValue(iso?: string | null): string {
    if (!iso) return "";
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return "";
    const year = d.getFullYear();
    const month = String(d.getMonth() + 1).padStart(2, "0");
    const day = String(d.getDate()).padStart(2, "0");
    const hours = String(d.getHours()).padStart(2, "0");
    const mins = String(d.getMinutes()).padStart(2, "0");
    return `${year}-${month}-${day}T${hours}:${mins}`;
}

function formatTimeRange(startIso: string, endIso: string): string {
    const startTime = formatTime(startIso, "");
    const endTime = formatTime(endIso, "");
    if (!startTime || !endTime) return "";
    return `${startTime} - ${endTime}`;
}

function formatFullLocalDateTime(iso: string): string {
    const dayStr = formatWeekdayDate(iso, "");
    const timeStr = formatTime(iso, "");
    return dayStr && timeStr ? `${dayStr} ${timeStr}` : "";
}

function getEventTypeMeta(type: EventType): {
    label: string;
    icon: React.ReactNode;
    badgeVariant: "default" | "warning" | "secondary" | "info";
    cardClasses: string;
} {
    switch (type) {
        case "CLASS":
            return {
                label: "Lịch lớp",
                icon: <BookOpen className="h-3.5 w-3.5" />,
                badgeVariant: "default",
                cardClasses: "border-l-4 border-l-primary bg-blue-50/70 hover:bg-blue-50"
            };
        case "TEST":
            return {
                label: "Kiểm tra",
                icon: <FileCheck className="h-3.5 w-3.5" />,
                badgeVariant: "warning",
                cardClasses: "border-l-4 border-l-amber-600 bg-amber-50/70 hover:bg-amber-50"
            };
        case "MEETING":
            return {
                label: "Cuộc họp",
                icon: <Video className="h-3.5 w-3.5" />,
                badgeVariant: "secondary",
                cardClasses: "border-l-4 border-l-teal-700 bg-teal-50/70 hover:bg-teal-50"
            };
        case "PERSONAL":
        default:
            return {
                label: "Cá nhân",
                icon: <UserRound className="h-3.5 w-3.5" />,
                badgeVariant: "info",
                cardClasses: "border-l-4 border-l-sky-700 bg-sky-50/70 hover:bg-sky-50"
            };
    }
}

function getSourceBadge(source: EventSource): React.ReactNode {
    if (source === "GOOGLE") {
        return (
            <Badge variant="outline" icon={<Globe className="h-3 w-3 text-emerald-600" />} className="text-[10px] whitespace-nowrap">
                Google
            </Badge>
        );
    }
    if (source === "ICS" || source === "CSV") {
        return (
            <Badge variant="outline" icon={<FileSpreadsheet className="h-3 w-3 text-slate-600" />} className="text-[10px] whitespace-nowrap">
                Lịch đã nhập
            </Badge>
        );
    }
    return null;
}

function getStatusBadge(status: EventStatus): React.ReactNode {
    switch (status) {
        case "ONGOING":
            return <Badge variant="success" className="whitespace-nowrap">Đang diễn ra</Badge>;
        case "ENDED":
            return <Badge variant="outline" className="whitespace-nowrap">Đã kết thúc</Badge>;
        case "CANCELLED":
            return <Badge variant="danger" className="whitespace-nowrap">Đã hủy</Badge>;
        case "UPCOMING":
        default:
            return <Badge variant="info" className="whitespace-nowrap">Sắp diễn ra</Badge>;
    }
}

export const CalendarPage: React.FC = () => {
    const { user } = useAuth();
    const isTeacherOrAdmin = user?.role === "TEACHER" || user?.role === "ADMIN";
    const defaultTimezone = useMemo(() => getLocalTimezone(), []);

    const [viewMode, setViewMode] = useState<CalendarViewMode>("WEEK");
    const [anchorDate, setAnchorDate] = useState<Date>(() => new Date());
    const [events, setEvents] = useState<CalendarEvent[]>([]);
    const [tasks, setTasks] = useState<Task[]>([]);
    const [showTasks, setShowTasks] = useState<boolean>(true);
    const [togglingTaskId, setTogglingTaskId] = useState<number | null>(null);
    const [isLoading, setIsLoading] = useState<boolean>(true);
    const [error, setError] = useState<string | null>(null);

    // Teacher's taught classes for creating class events
    const [taughtClasses, setTaughtClasses] = useState<Classroom[]>([]);

    // Detail drawer/dialog
    const [selectedEvent, setSelectedEvent] = useState<CalendarEvent | null>(null);
    const [isDeletingEvent, setIsDeletingEvent] = useState<boolean>(false);

    // Personal Event Form Modal
    const [isPersonalModalOpen, setIsPersonalModalOpen] = useState<boolean>(false);
    const [editingPersonalEvent, setEditingPersonalEvent] = useState<CalendarEvent | null>(null);
    const [personalTitle, setPersonalTitle] = useState<string>("");
    const [personalDesc, setPersonalDesc] = useState<string>("");
    const [personalStart, setPersonalStart] = useState<string>("");
    const [personalEnd, setPersonalEnd] = useState<string>("");
    const [personalMeetUrl, setPersonalMeetUrl] = useState<string>("");
    const [isSavingPersonal, setIsSavingPersonal] = useState<boolean>(false);

    // Class Event Form Modal (Teacher)
    const [isClassEventModalOpen, setIsClassEventModalOpen] = useState<boolean>(false);
    const [editingClassEvent, setEditingClassEvent] = useState<CalendarEvent | null>(null);
    const [classEventClassId, setClassEventClassId] = useState<number | "">("");
    const [classEventType, setClassEventType] = useState<"CLASS" | "TEST" | "MEETING">("MEETING");
    const [classEventTitle, setClassEventTitle] = useState<string>("");
    const [classEventDesc, setClassEventDesc] = useState<string>("");
    const [classEventStart, setClassEventStart] = useState<string>("");
    const [classEventEnd, setClassEventEnd] = useState<string>("");
    const [classEventMeetUrl, setClassEventMeetUrl] = useState<string>("");
    const [classEventAutoCreateMeet, setClassEventAutoCreateMeet] = useState<boolean>(false);
    const [isSavingClassEvent, setIsSavingClassEvent] = useState<boolean>(false);

    // Import (.ics / .csv) Modal
    const [isImportModalOpen, setIsImportModalOpen] = useState<boolean>(false);
    const [importFile, setImportFile] = useState<File | null>(null);
    const [importTimezone, setImportTimezone] = useState<string>("Asia/Ho_Chi_Minh");
    const [isPreviewingImport, setIsPreviewingImport] = useState<boolean>(false);
    const [importPreview, setImportPreview] = useState<CalendarImportPreview | null>(null);
    const [acceptedIndices, setAcceptedIndices] = useState<number[]>([]);
    const [isConfirmingImport, setIsConfirmingImport] = useState<boolean>(false);

    // Google Calendar Integration Modal & Status (auto-sync on focus/visibility return)
    const {
        googleStatus,
        setGoogleStatus,
        isLoadingGoogleStatus,
        isAuthorizingGoogle,
        isWaitingOAuthConsent,
        setIsWaitingOAuthConsent,
        refreshGoogleStatus,
        authorizeGoogle,
        resetDisconnectedStatus
    } = useGoogleConnectionStatus(user?.id);
    const [isGoogleModalOpen, setIsGoogleModalOpen] = useState<boolean>(false);
    const [isSyncingGoogle, setIsSyncingGoogle] = useState<boolean>(false);
    const [isDisconnectingGoogle, setIsDisconnectingGoogle] = useState<boolean>(false);

    // Compute visible date range [from, to]
    const visibleRange = useMemo(() => {
        if (viewMode === "DAY") {
            const from = startOfLocalDay(anchorDate);
            const to = endOfLocalDay(anchorDate);
            return { from, to, days: [startOfLocalDay(anchorDate)] };
        }
        if (viewMode === "WEEK") {
            const monday = getMondayOfWeek(anchorDate);
            const sunday = endOfLocalDay(addDays(monday, 6));
            const days = Array.from({ length: 7 }, (_, i) => addDays(monday, i));
            return { from: monday, to: sunday, days };
        }
        // MONTH
        const firstOfMonth = new Date(anchorDate.getFullYear(), anchorDate.getMonth(), 1);
        const lastOfMonth = new Date(anchorDate.getFullYear(), anchorDate.getMonth() + 1, 0);
        const gridStart = getMondayOfWeek(firstOfMonth);
        const lastWeekMonday = getMondayOfWeek(lastOfMonth);
        const gridEnd = endOfLocalDay(addDays(lastWeekMonday, 6));
        const totalDays =
            Math.round((startOfLocalDay(gridEnd).getTime() - gridStart.getTime()) / 86400000) + 1;
        const days = Array.from({ length: totalDays }, (_, i) => addDays(gridStart, i));
        return { from: gridStart, to: gridEnd, days };
    }, [anchorDate, viewMode]);

    const fetchCalendarEvents = useCallback(async (): Promise<void> => {
        try {
            setIsLoading(true);
            const [data, taskRes] = await Promise.all([
                scheduleService.getCalendar(
                    visibleRange.from.toISOString(),
                    visibleRange.to.toISOString(),
                    viewMode
                ),
                isTeacherOrAdmin
                    ? Promise.resolve({ items: [] as Task[], meta: null })
                    : planService
                          .listTasks({
                              from: toLocalDateKey(visibleRange.from),
                              to: toLocalDateKey(visibleRange.to),
                              size: 200
                          })
                          .catch(() => ({ items: [] as Task[], meta: null }))
            ]);
            setEvents(data);
            setTasks(taskRes.items);
            setError(null);

            if (data.some((ev) => ev.source === "GOOGLE")) {
                setGoogleStatus((prev) => {
                    if (prev.connected) return prev;
                    const updated: GoogleIntegrationStatus = {
                        ...prev,
                        provider: "GOOGLE",
                        connected: true,
                        connectedAt: prev.connectedAt || new Date().toISOString(),
                        lastSyncedAt: prev.lastSyncedAt
                    };
                    scheduleService.saveStoredGoogleStatus(user?.id, updated);
                    return updated;
                });
            }
        } catch (err: unknown) {
            setError(getFriendlyErrorMessage(err, "Không thể tải lịch học tổng hợp."));
        } finally {
            setIsLoading(false);
        }
    }, [user?.id, isTeacherOrAdmin, viewMode, visibleRange.from, visibleRange.to]);

    useEffect(() => {
        void fetchCalendarEvents();
    }, [fetchCalendarEvents]);

    // Fetch taught classes for Teachers
    useEffect(() => {
        if (!isTeacherOrAdmin) return;
        const loadTaughtClasses = async () => {
            try {
                const res = await classroomService.getMyClassrooms({ status: "OPEN", page: 0, size: 50 });
                const teacherClasses = res.items.filter(
                    (c) => c.myClassRole === "OWNER_TEACHER" || c.myClassRole === "CO_TEACHER"
                );
                setTaughtClasses(teacherClasses);
            } catch {
                // Non-blocking
            }
        };
        void loadTaughtClasses();
    }, [isTeacherOrAdmin]);

    // Group tasks by local yyyy-MM-dd key
    const tasksByDateKey = useMemo(() => {
        const map = new Map<string, Task[]>();
        for (const task of tasks) {
            if (!task.taskDate) continue;
            const list = map.get(task.taskDate) ?? [];
            list.push(task);
            map.set(task.taskDate, list);
        }
        return map;
    }, [tasks]);

    const handleToggleTask = useCallback(async (task: Task, e: React.MouseEvent) => {
        e.stopPropagation();
        if (togglingTaskId === task.id) return;
        try {
            setTogglingTaskId(task.id);
            const updated = await planService.toggleTaskComplete(task.id, task.status !== "DONE");
            setTasks((prev) => prev.map((t) => (t.id === updated.id ? updated : t)));
            toast.success(
                updated.status === "DONE"
                    ? `Đã hoàn thành "${updated.title}"`
                    : `Đã chuyển "${updated.title}" về Cần làm`
            );
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể cập nhật trạng thái nhiệm vụ."));
        } finally {
            setTogglingTaskId(null);
        }
    }, [togglingTaskId]);

    const renderTaskPill = (task: Task, size: "sm" | "md" = "sm") => {
        const isDone = task.status === "DONE";
        const isMissed = task.status === "MISSED";
        const tooltipParts = [task.title];
        if (task.goalTitle) tooltipParts.push(`Mục tiêu: ${task.goalTitle}`);
        if (task.remindAt) tooltipParts.push(`Nhắc lúc: ${formatTime(task.remindAt)}`);

        return (
            <button
                key={`task-${task.id}`}
                type="button"
                disabled={togglingTaskId === task.id}
                onClick={(e) => void handleToggleTask(task, e)}
                title={tooltipParts.join(" • ")}
                className={`w-full text-left rounded-md flex items-center gap-1.5 transition-all cursor-pointer ${
                    size === "md" ? "px-3 py-1.5 text-xs font-medium" : "px-1.5 py-0.5 text-[11px] font-medium"
                } ${
                    isDone
                        ? "bg-emerald-50 text-emerald-700 border border-emerald-200/80 line-through opacity-80 hover:opacity-100"
                        : isMissed
                        ? "bg-rose-50 text-rose-700 border border-rose-200 hover:bg-rose-100"
                        : "bg-rose-500 text-white hover:bg-rose-600 shadow-sm"
                }`}
            >
                {isDone ? (
                    <CheckCircle2 className={`${size === "md" ? "h-3.5 w-3.5" : "h-3 w-3"} shrink-0`} />
                ) : (
                    <Circle className={`${size === "md" ? "h-3.5 w-3.5" : "h-3 w-3"} shrink-0`} />
                )}
                <span className="truncate min-w-0 flex-1">{task.title}</span>
                {size === "md" && task.remindAt && (
                    <span className="text-[11px] opacity-85 whitespace-nowrap shrink-0">
                        {formatTime(task.remindAt)}
                    </span>
                )}
            </button>
        );
    };

    // Group events by local date key
    const eventsByDateKey = useMemo(() => {
        const map = new Map<string, CalendarEvent[]>();
        for (const ev of events) {
            const start = new Date(ev.startAt);
            const end = new Date(ev.endAt);
            if (Number.isNaN(start.getTime())) continue;

            const startDay = startOfLocalDay(start);
            const endDay = Number.isNaN(end.getTime()) ? startDay : startOfLocalDay(end);
            let cursor = new Date(startDay);
            let guard = 0;

            while (cursor.getTime() <= endDay.getTime() && guard < 31) {
                const key = toLocalDateKey(cursor);
                const list = map.get(key) ?? [];
                list.push(ev);
                map.set(key, list);
                cursor = addDays(cursor, 1);
                guard++;
            }
        }
        return map;
    }, [events]);

    // Navigation handlers
    const handleNavigatePrev = () => {
        if (viewMode === "DAY") {
            setAnchorDate((d) => addDays(d, -1));
        } else if (viewMode === "WEEK") {
            setAnchorDate((d) => addDays(d, -7));
        } else {
            setAnchorDate((d) => new Date(d.getFullYear(), d.getMonth() - 1, 1));
        }
    };

    const handleNavigateNext = () => {
        if (viewMode === "DAY") {
            setAnchorDate((d) => addDays(d, 1));
        } else if (viewMode === "WEEK") {
            setAnchorDate((d) => addDays(d, 7));
        } else {
            setAnchorDate((d) => new Date(d.getFullYear(), d.getMonth() + 1, 1));
        }
    };

    const handleToday = () => {
        setAnchorDate(new Date());
    };

    const rangeLabel = useMemo(() => {
        if (viewMode === "DAY") {
            return formatWeekdayDate(anchorDate);
        }
        if (viewMode === "WEEK") {
            const startStr = formatShortDate(visibleRange.from);
            const endStr = formatDate(visibleRange.to);
            return `Tuần ${startStr} - ${endStr}`;
        }
        return formatMonthYear(anchorDate);
    }, [anchorDate, viewMode, visibleRange.from, visibleRange.to]);

    // -------------------------------------------------------------------------
    // Personal Event CRUD
    // -------------------------------------------------------------------------
    const openCreatePersonalModal = () => {
        const now = new Date();
        now.setMinutes(0, 0, 0);
        const start = addDays(now, 0);
        start.setHours(now.getHours() + 1);
        const end = new Date(start.getTime() + 60 * 60 * 1000);

        setEditingPersonalEvent(null);
        setPersonalTitle("");
        setPersonalDesc("");
        setPersonalStart(toDateTimeLocalValue(start.toISOString()));
        setPersonalEnd(toDateTimeLocalValue(end.toISOString()));
        setPersonalMeetUrl("");
        setIsPersonalModalOpen(true);
    };

    const openEditPersonalModal = (ev: CalendarEvent) => {
        setSelectedEvent(null);
        setEditingPersonalEvent(ev);
        setPersonalTitle(ev.title);
        setPersonalDesc(ev.description || "");
        setPersonalStart(toDateTimeLocalValue(ev.startAt));
        setPersonalEnd(toDateTimeLocalValue(ev.endAt));
        setPersonalMeetUrl(ev.meetingUrl || "");
        setIsPersonalModalOpen(true);
    };

    const handleSavePersonalEvent = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!personalTitle.trim() || !personalStart || !personalEnd) {
            toast.error("Vui lòng điền tiêu đề và thời gian bắt đầu/kết thúc.");
            return;
        }
        const startDate = new Date(personalStart);
        const endDate = new Date(personalEnd);
        if (endDate <= startDate) {
            toast.error("Thời gian kết thúc phải sau thời gian bắt đầu.");
            return;
        }

        try {
            setIsSavingPersonal(true);
            if (editingPersonalEvent) {
                await scheduleService.updatePersonalEvent(editingPersonalEvent.id, {
                    title: personalTitle.trim(),
                    description: personalDesc.trim() || null,
                    startAt: startDate.toISOString(),
                    endAt: endDate.toISOString(),
                    timezone: defaultTimezone,
                    meetingUrl: personalMeetUrl.trim() || null,
                    version: editingPersonalEvent.version
                });
                toast.success(
                    editingPersonalEvent.source === "GOOGLE"
                        ? "Đã lưu chỉnh sửa trên StudyNest (không làm thay đổi Google Calendar)!"
                        : "Đã cập nhật sự kiện cá nhân!"
                );
            } else {
                await scheduleService.createPersonalEvent({
                    title: personalTitle.trim(),
                    description: personalDesc.trim() || null,
                    startAt: startDate.toISOString(),
                    endAt: endDate.toISOString(),
                    timezone: defaultTimezone,
                    meetingUrl: personalMeetUrl.trim() || null
                });
                toast.success("Đã thêm sự kiện cá nhân!");
            }
            setIsPersonalModalOpen(false);
            void fetchCalendarEvents();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Lưu sự kiện cá nhân thất bại."));
        } finally {
            setIsSavingPersonal(false);
        }
    };

    // -------------------------------------------------------------------------
    // Class Event CRUD (Teacher)
    // -------------------------------------------------------------------------
    const openCreateClassEventModal = () => {
        const now = new Date();
        now.setMinutes(0, 0, 0);
        const start = new Date(now.getTime() + 60 * 60 * 1000);
        const end = new Date(start.getTime() + 90 * 60 * 1000);

        setEditingClassEvent(null);
        setClassEventClassId(taughtClasses[0]?.id ?? "");
        setClassEventType("MEETING");
        setClassEventTitle("");
        setClassEventDesc("");
        setClassEventStart(toDateTimeLocalValue(start.toISOString()));
        setClassEventEnd(toDateTimeLocalValue(end.toISOString()));
        setClassEventMeetUrl("");
        setClassEventAutoCreateMeet(Boolean(googleStatus.connected && googleStatus.canCreateGoogleMeet));
        setIsClassEventModalOpen(true);
        void refreshGoogleStatus(false);
    };

    const openEditClassEventModal = (ev: CalendarEvent) => {
        setSelectedEvent(null);
        setEditingClassEvent(ev);
        setClassEventClassId(ev.classId ?? "");
        setClassEventType(
            ev.type === "CLASS" || ev.type === "TEST" || ev.type === "MEETING"
                ? ev.type
                : "MEETING"
        );
        setClassEventTitle(ev.title);
        setClassEventDesc(ev.description || "");
        setClassEventStart(toDateTimeLocalValue(ev.startAt));
        setClassEventEnd(toDateTimeLocalValue(ev.endAt));
        setClassEventMeetUrl(ev.meetingUrl || "");
        setClassEventAutoCreateMeet(false);
        setIsClassEventModalOpen(true);
    };

    const handleSaveClassEvent = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!classEventTitle.trim() || !classEventStart || !classEventEnd) {
            toast.error("Vui lòng điền tiêu đề và thời gian sự kiện lớp.");
            return;
        }
        const startDate = new Date(classEventStart);
        const endDate = new Date(classEventEnd);
        if (endDate <= startDate) {
            toast.error("Thời gian kết thúc phải sau thời gian bắt đầu.");
            return;
        }

        try {
            setIsSavingClassEvent(true);
            if (editingClassEvent) {
                await scheduleService.updateClassEvent(editingClassEvent.id, {
                    type: classEventType,
                    title: classEventTitle.trim(),
                    description: classEventDesc.trim() || null,
                    startAt: startDate.toISOString(),
                    endAt: endDate.toISOString(),
                    timezone: defaultTimezone,
                    meetingUrl: classEventMeetUrl.trim() || null,
                    version: editingClassEvent.version
                });
                toast.success(
                    editingClassEvent.googleMeetGenerated
                        ? "Đã cập nhật sự kiện lớp và đồng bộ sang lịch Google liên kết!"
                        : "Đã cập nhật sự kiện lớp học!"
                );
                setIsClassEventModalOpen(false);
                void fetchCalendarEvents();
            } else {
                if (!classEventClassId) {
                    toast.error("Vui lòng chọn lớp học phần.");
                    return;
                }

                if (classEventAutoCreateMeet && (!googleStatus.connected || !googleStatus.canCreateGoogleMeet)) {
                    const latest = await refreshGoogleStatus(false);
                    if (!latest?.connected || !latest?.canCreateGoogleMeet) {
                        toast.error(
                            !latest?.connected
                                ? "Vui lòng kết nối tài khoản Google trước khi tạo Google Meet tự động, hoặc chuyển sang dán link thủ công."
                                : "Tài khoản Google chưa được cấp quyền tạo phòng họp Google Meet. Vui lòng cấp quyền hoặc dán link thủ công."
                        );
                        return;
                    }
                }

                const created = await scheduleService.createClassEvent(Number(classEventClassId), {
                    type: classEventType,
                    title: classEventTitle.trim(),
                    description: classEventDesc.trim() || null,
                    startAt: startDate.toISOString(),
                    endAt: endDate.toISOString(),
                    timezone: defaultTimezone,
                    meetingUrl: classEventAutoCreateMeet ? null : classEventMeetUrl.trim() || null,
                    autoCreateGoogleMeet: classEventAutoCreateMeet
                });
                toast.success(
                    created.googleMeetGenerated
                        ? "Đã tạo sự kiện kèm link Google Meet tự động và thông báo tới sinh viên!"
                        : "Đã tạo sự kiện lớp học và thông báo cho sinh viên!"
                );
                setIsClassEventModalOpen(false);
                if (created.googleMeetGenerated && created.meetingUrl) {
                    setSelectedEvent(created);
                }
                void fetchCalendarEvents();
            }
        } catch (err: unknown) {
            const errorCode = axios.isAxiosError(err) ? err.response?.data?.error?.code : undefined;
            if (
                errorCode === "GOOGLE_MEET_NOT_CONNECTED" ||
                errorCode === "GOOGLE_MEET_PERMISSION_REQUIRED"
            ) {
                void refreshGoogleStatus(false);
            }
            toast.error(getFriendlyErrorMessage(err, "Lưu sự kiện lớp học thất bại."));
        } finally {
            setIsSavingClassEvent(false);
        }
    };

    const handleDeleteOrCancelEvent = async (ev: CalendarEvent) => {
        const isClass = ev.classId !== null;
        const isGooglePersonal = !isClass && ev.source === "GOOGLE";
        const confirmMsg = isClass
            ? ev.googleMeetGenerated
                ? `Bạn có chắc muốn hủy sự kiện lớp "${ev.title}"? Hệ thống sẽ gửi thông báo hủy lịch tới sinh viên và đồng bộ hủy sự kiện trên lịch Google liên kết.`
                : `Bạn có chắc muốn hủy sự kiện lớp "${ev.title}"? Hệ thống sẽ gửi thông báo hủy lịch đến sinh viên.`
            : isGooglePersonal
            ? `Bạn có chắc muốn xóa sự kiện "${ev.title}"? Sự kiện chỉ bị ẩn/xóa trên ứng dụng này và không ảnh hưởng đến Google Calendar của bạn.`
            : `Bạn có chắc muốn xóa sự kiện cá nhân "${ev.title}" không?`;
        if (!window.confirm(confirmMsg)) return;

        try {
            setIsDeletingEvent(true);
            if (isClass) {
                await scheduleService.cancelClassEvent(ev.id);
                toast.success("Đã hủy sự kiện lớp học.");
            } else {
                await scheduleService.deletePersonalEvent(ev.id);
                toast.success(
                    isGooglePersonal
                        ? "Đã xóa sự kiện khỏi StudyNest (lịch trên Google Calendar vẫn được giữ nguyên)."
                        : "Đã xóa sự kiện cá nhân."
                );
            }
            setSelectedEvent(null);
            void fetchCalendarEvents();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể xóa/hủy sự kiện."));
        } finally {
            setIsDeletingEvent(false);
        }
    };

    const handleResetGoogleLocalOverride = async (ev: CalendarEvent) => {
        try {
            setIsSavingPersonal(true);
            await scheduleService.resetGoogleLocalOverride(ev.id);
            setIsPersonalModalOpen(false);
            toast.success(
                "Đã bỏ đánh dấu chỉnh sửa cục bộ. Bạn có thể bấm 'Đồng bộ ngay' để cập nhật lại từ Google Calendar."
            );
            void fetchCalendarEvents();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể khôi phục trạng thái đồng bộ."));
        } finally {
            setIsSavingPersonal(false);
        }
    };

    // -------------------------------------------------------------------------
    // Import .ics / .csv
    // -------------------------------------------------------------------------
    const resetImportModal = () => {
        setIsImportModalOpen(false);
        setImportFile(null);
        setImportPreview(null);
        setAcceptedIndices([]);
        setImportTimezone("Asia/Ho_Chi_Minh");
    };

    const handlePreviewImport = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!importFile) {
            toast.error("Vui lòng chọn tệp .ics hoặc .csv.");
            return;
        }
        if (importFile.size > 5 * 1024 * 1024) {
            toast.error("Dung lượng tệp vượt quá giới hạn 5MB.");
            return;
        }

        try {
            setIsPreviewingImport(true);
            const preview = await scheduleService.previewImport(importFile, importTimezone);
            setImportPreview(preview);
            // Default select non-conflicting items (user can toggle any)
            const initialIndices = preview.items
                .filter((item) => !item.hasConflict)
                .map((item) => item.itemIndex);
            setAcceptedIndices(
                initialIndices.length > 0
                    ? initialIndices
                    : preview.items.map((item) => item.itemIndex)
            );
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể đọc tệp lịch."));
        } finally {
            setIsPreviewingImport(false);
        }
    };

    const toggleImportItem = (itemIndex: number) => {
        setAcceptedIndices((prev) =>
            prev.includes(itemIndex) ? prev.filter((i) => i !== itemIndex) : [...prev, itemIndex]
        );
    };

    const handleConfirmImport = async () => {
        if (!importPreview || acceptedIndices.length === 0) {
            toast.error("Vui lòng chọn ít nhất 1 sự kiện để nhập.");
            return;
        }

        try {
            setIsConfirmingImport(true);
            const res = await scheduleService.confirmImport(
                importPreview.importId,
                acceptedIndices
            );
            toast.success(
                `Đã nhập thành công ${res.importedCount} sự kiện vào lịch của bạn!`
            );
            resetImportModal();
            void fetchCalendarEvents();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Xác nhận nhập lịch thất bại."));
        } finally {
            setIsConfirmingImport(false);
        }
    };

    // -------------------------------------------------------------------------
    // Google Calendar & Google Meet Integration
    // -------------------------------------------------------------------------
    const handleAuthorizeGoogle = async (requestedMode?: GoogleAuthorizeMode) => {
        const mode: GoogleAuthorizeMode = requestedMode ?? (isTeacherOrAdmin ? "meet" : "read");
        await authorizeGoogle(mode);
    };

    const handleSyncGoogle = async () => {
        try {
            setIsSyncingGoogle(true);
            const res = await scheduleService.syncGoogle({
                from: visibleRange.from.toISOString(),
                to: visibleRange.to.toISOString()
            });
            const latestStatus = await refreshGoogleStatus(false);
            if (!latestStatus) {
                setGoogleStatus((prev) => ({
                    ...prev,
                    provider: "GOOGLE",
                    connected: true,
                    connectedAt: prev.connectedAt || res.lastSyncedAt,
                    lastSyncedAt: res.lastSyncedAt
                }));
            }
            setIsWaitingOAuthConsent(false);
            toast.success(
                `Đồng bộ thành công ${res.syncedCount} sự kiện (mới: ${res.createdCount}, cập nhật: ${res.updatedCount}).`
            );
            void fetchCalendarEvents();
        } catch (err: unknown) {
            toast.error(
                getFriendlyErrorMessage(
                    err,
                    "Đồng bộ Google Calendar thất bại. Hãy kiểm tra lại bước cấp quyền."
                )
            );
        } finally {
            setIsSyncingGoogle(false);
        }
    };

    const handleDisconnectGoogle = async () => {
        if (
            !window.confirm(
                "Bạn có chắc chắn muốn ngắt kết nối Google Calendar? Các sự kiện đã đồng bộ từ Google sẽ bị xóa khỏi lịch ứng dụng."
            )
        ) {
            return;
        }

        try {
            setIsDisconnectingGoogle(true);
            await scheduleService.disconnectGoogle();
            resetDisconnectedStatus();
            toast.success("Đã ngắt kết nối Google Calendar.");
            void fetchCalendarEvents();
        } catch (err: unknown) {
            toast.error(
                getFriendlyErrorMessage(err, "Không thể ngắt kết nối Google Calendar.")
            );
        } finally {
            setIsDisconnectingGoogle(false);
        }
    };

    const todayKey = toLocalDateKey(new Date());

    return (
        <div className="space-y-6">
            <PageHeader
                title="Lịch học"
                description={`Hợp nhất lịch lớp, bài kiểm tra, cuộc họp và sự kiện cá nhân (${formatTimezoneLabel(defaultTimezone)}).`}
                actions={
                    <>
                        <Button
                            variant="outline"
                            size="sm"
                            onClick={() => setIsGoogleModalOpen(true)}
                            title={googleStatus.connected ? "Google Calendar (Đã kết nối)" : "Kết nối Google Calendar"}
                            className="gap-1.5 whitespace-nowrap"
                        >
                            <Globe className="h-3.5 w-3.5 text-emerald-600 shrink-0" />
                            <span>Google Calendar</span>
                            {googleStatus.connected && (
                                <span
                                    className="h-2 w-2 rounded-full bg-emerald-500 shrink-0"
                                    aria-label="Đã kết nối"
                                />
                            )}
                        </Button>

                        <Button
                            variant="outline"
                            size="sm"
                            onClick={() => setIsImportModalOpen(true)}
                            className="gap-1.5 whitespace-nowrap"
                        >
                            <UploadCloud className="h-3.5 w-3.5 text-primary shrink-0" />
                            <span>Nhập lịch</span>
                        </Button>

                        {isTeacherOrAdmin && (
                            <Button
                                size="sm"
                                variant="secondary"
                                onClick={openCreateClassEventModal}
                                className="gap-1.5 whitespace-nowrap"
                            >
                                <Video className="h-3.5 w-3.5 shrink-0" />
                                <span>Tạo sự kiện lớp</span>
                            </Button>
                        )}

                        <Button
                            size="sm"
                            onClick={openCreatePersonalModal}
                            className="gap-1.5 whitespace-nowrap"
                        >
                            <Plus className="h-3.5 w-3.5 shrink-0" />
                            <span>Thêm sự kiện</span>
                        </Button>
                    </>
                }
            />

            {/* Google Calendar Status Bar */}
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 rounded-xl border border-emerald-200 bg-emerald-50/50 px-4 py-2.5 text-xs">
                <div className="flex items-start sm:items-center gap-2.5 text-emerald-950 min-w-0 flex-1">
                    <Globe className="h-4 w-4 text-emerald-700 shrink-0 mt-0.5 sm:mt-0" />
                    <span className="min-w-0 flex-1">
                        {googleStatus.connected ? (
                            googleStatus.canCreateGoogleMeet ? (
                                <>
                                    <strong>Google Calendar &amp; Meet:</strong> Đã kết nối
                                    {googleStatus.googleEmail ? ` (${googleStatus.googleEmail})` : ""} — Đã bật tạo Google Meet tự động cho sự kiện lớp.
                                </>
                            ) : (
                                <>
                                    <strong>Google Calendar:</strong> Đã kết nối
                                    {googleStatus.googleEmail ? ` (${googleStatus.googleEmail})` : ""} — Chế độ chỉ xem lịch
                                    {isTeacherOrAdmin ? " (có thể cấp thêm quyền tạo Google Meet)." : "."}
                                </>
                            )
                        ) : (
                            <>
                                <strong>Google Calendar:</strong>{" "}
                                {isTeacherOrAdmin
                                    ? "Kết nối tài khoản Google để xem lịch tổng hợp và tự động tạo phòng họp Google Meet khi lập lịch lớp."
                                    : "Chỉ đọc lịch từ Google về ứng dụng, không thay đổi dữ liệu trên Google Calendar của bạn."}
                            </>
                        )}
                    </span>
                </div>
                <div className="flex flex-wrap items-center gap-2 shrink-0">
                    {googleStatus.connected ? (
                        <>
                            {googleStatus.lastSyncedAt && (
                                <span className="text-[11px] text-emerald-800 whitespace-nowrap">
                                    Đồng bộ lần cuối:{" "}
                                    {formatShortDateTime(googleStatus.lastSyncedAt)}
                                </span>
                            )}
                            {isTeacherOrAdmin && !googleStatus.canCreateGoogleMeet && (
                                <Button
                                    size="sm"
                                    variant="outline"
                                    onClick={() => void handleAuthorizeGoogle("meet")}
                                    disabled={isAuthorizingGoogle}
                                    className="h-7 text-xs gap-1 border-amber-300 bg-white text-amber-800 hover:bg-amber-50"
                                >
                                    <Sparkles className="h-3 w-3 shrink-0" />
                                    <span>Cấp quyền tạo Google Meet</span>
                                </Button>
                            )}
                            <Button
                                size="sm"
                                variant="outline"
                                onClick={() => void handleSyncGoogle()}
                                disabled={isSyncingGoogle}
                                className="h-7 text-xs gap-1 border-emerald-300 bg-white hover:bg-emerald-50"
                            >
                                <RefreshCw className={`h-3 w-3 shrink-0 ${isSyncingGoogle ? "animate-spin" : ""}`} />
                                <span>{isSyncingGoogle ? "Đang đồng bộ..." : "Đồng bộ ngay"}</span>
                            </Button>
                        </>
                    ) : (
                        <Button
                            size="sm"
                            variant="outline"
                            onClick={() => {
                                setIsGoogleModalOpen(true);
                                void refreshGoogleStatus(false);
                            }}
                            className="h-7 text-xs border-emerald-300 bg-white text-emerald-800 hover:bg-emerald-50"
                        >
                            Kết nối ngay
                        </Button>
                    )}
                </div>
            </div>

            {/* Calendar Toolbar: Navigation + View Switcher + Legend */}
            <Card className="border-border shadow-sm">
                <CardContent className="p-4 flex flex-col md:flex-row md:items-center justify-between gap-4">
                    <div className="flex items-center gap-2">
                        <Button
                            variant="outline"
                            size="sm"
                            onClick={handleToday}
                            className="h-8 text-xs font-semibold shrink-0"
                        >
                            Hôm nay
                        </Button>
                        <div className="flex items-center rounded-lg border border-border bg-surface shrink-0">
                            <button
                                type="button"
                                onClick={handleNavigatePrev}
                                className="p-1.5 hover:bg-muted rounded-l-lg text-slate-600"
                                aria-label="Khoảng thời gian trước"
                            >
                                <ChevronLeft className="h-4 w-4" />
                            </button>
                            <button
                                type="button"
                                onClick={handleNavigateNext}
                                className="p-1.5 hover:bg-muted rounded-r-lg text-slate-600 border-l border-border"
                                aria-label="Khoảng thời gian tiếp theo"
                            >
                                <ChevronRight className="h-4 w-4" />
                            </button>
                        </div>
                        <h2 className="text-sm sm:text-base font-bold text-slate-900 ml-2 capitalize">
                            {rangeLabel}
                        </h2>
                    </div>

                    <div className="flex flex-wrap items-center gap-3">
                        {/* Legend with text + icon */}
                        <div className="hidden xl:flex items-center gap-2 text-[11px]">
                            <Badge variant="default" icon={<BookOpen className="h-3 w-3" />} className="whitespace-nowrap">
                                Lịch lớp
                            </Badge>
                            <Badge variant="warning" icon={<FileCheck className="h-3 w-3" />} className="whitespace-nowrap">
                                Kiểm tra
                            </Badge>
                            <Badge variant="secondary" icon={<Video className="h-3 w-3" />} className="whitespace-nowrap">
                                Cuộc họp
                            </Badge>
                            <Badge variant="info" icon={<UserRound className="h-3 w-3" />} className="whitespace-nowrap">
                                Cá nhân
                            </Badge>
                            <Badge variant="outline" icon={<Globe className="h-3 w-3 text-emerald-600" />} className="whitespace-nowrap">
                                Google
                            </Badge>
                            {!isTeacherOrAdmin && (
                                <button
                                    type="button"
                                    onClick={() => setShowTasks((prev) => !prev)}
                                    className={`inline-flex items-center gap-1.5 px-2 py-0.5 rounded-full text-[11px] font-medium border transition-colors whitespace-nowrap ${
                                        showTasks
                                            ? "bg-rose-500 text-white border-rose-500"
                                            : "bg-white text-slate-500 border-border hover:text-slate-800"
                                    }`}
                                >
                                    <Circle className="h-3 w-3 shrink-0" />
                                    <span>Nhiệm vụ ({tasks.length})</span>
                                </button>
                            )}
                        </div>

                        {/* View Switcher */}
                        <div className="inline-flex rounded-lg bg-muted p-1 text-xs font-semibold">
                            {(
                                [
                                    { key: "DAY", label: "Ngày" },
                                    { key: "WEEK", label: "Tuần" },
                                    { key: "MONTH", label: "Tháng" }
                                ] as const
                            ).map((mode) => (
                                <button
                                    key={mode.key}
                                    type="button"
                                    onClick={() => setViewMode(mode.key)}
                                    className={`px-3 py-1 rounded-md whitespace-nowrap transition-colors ${
                                        viewMode === mode.key
                                            ? "bg-surface text-slate-900 shadow-sm"
                                            : "text-slate-500 hover:text-slate-900"
                                    }`}
                                >
                                    {mode.label}
                                </button>
                            ))}
                        </div>
                    </div>
                </CardContent>
            </Card>

            {/* Calendar Body */}
            {isLoading ? (
                <LoadingState label="Đang tải dữ liệu lịch học..." />
            ) : error ? (
                <ErrorBanner
                    title="Lỗi tải lịch học"
                    message={error}
                    onRetry={() => void fetchCalendarEvents()}
                />
            ) : viewMode === "DAY" ? (
                /* DAY VIEW */
                <Card className="border-border shadow-sm">
                    <CardContent className="p-5 space-y-4">
                        {(() => {
                            const key = toLocalDateKey(anchorDate);
                            const dayEvents = eventsByDateKey.get(key) ?? [];
                            const dayTasks = !isTeacherOrAdmin && showTasks ? tasksByDateKey.get(key) ?? [] : [];

                            if (dayEvents.length === 0 && dayTasks.length === 0) {
                                return (
                                    <EmptyState
                                        icon={<CalendarIcon className="h-10 w-10 text-slate-300" />}
                                        title={
                                            isTeacherOrAdmin
                                                ? "Không có sự kiện nào trong ngày này"
                                                : "Không có sự kiện hoặc nhiệm vụ nào trong ngày này"
                                        }
                                        description={
                                            isTeacherOrAdmin
                                                ? "Bạn có thể thêm sự kiện lớp, sự kiện cá nhân, nhập lịch hoặc đồng bộ Google Calendar."
                                                : "Bạn có thể thêm sự kiện cá nhân, nhiệm vụ học tập, nhập lịch hoặc đồng bộ Google Calendar."
                                        }
                                    />
                                );
                            }

                            return (
                                <>
                                    {dayTasks.length > 0 && (
                                        <div className="space-y-1.5 pb-3 border-b border-border">
                                            <p className="text-[11px] font-semibold uppercase tracking-wide text-slate-500">
                                                Nhiệm vụ trong ngày ({dayTasks.length})
                                            </p>
                                            <div className="space-y-1.5">
                                                {dayTasks.map((task) => renderTaskPill(task, "md"))}
                                            </div>
                                        </div>
                                    )}
                                    {dayEvents.map((ev) => {
                                const typeMeta = getEventTypeMeta(ev.type);
                                return (
                                    <div
                                        key={ev.id}
                                        onClick={() => setSelectedEvent(ev)}
                                        className={`p-4 rounded-xl border border-border cursor-pointer transition-all flex flex-col sm:flex-row sm:items-center justify-between gap-3 ${typeMeta.cardClasses}`}
                                    >
                                        <div className="space-y-1.5 min-w-0 flex-1">
                                            <div className="flex flex-wrap items-center gap-2">
                                                <Badge variant={typeMeta.badgeVariant} icon={typeMeta.icon} className="whitespace-nowrap">
                                                    {typeMeta.label}
                                                </Badge>
                                                {getSourceBadge(ev.source)}
                                                {getStatusBadge(ev.status)}
                                                {ev.className && (
                                                    <Badge variant="outline" className="text-[11px] whitespace-nowrap">
                                                        {ev.className}
                                                    </Badge>
                                                )}
                                            </div>
                                            <h3 className="font-bold text-base text-slate-900">
                                                {ev.title}
                                            </h3>
                                            <p className="text-xs text-slate-600 flex items-center gap-1.5">
                                                <Clock className="h-3.5 w-3.5 shrink-0" />
                                                <span>{formatTimeRange(ev.startAt, ev.endAt)}</span>
                                            </p>
                                        </div>

                                        {ev.meetingUrl && (
                                            <Button
                                                size="sm"
                                                variant="secondary"
                                                onClick={(e) => {
                                                    e.stopPropagation();
                                                    openExternalBrowserUrl(ev.meetingUrl!);
                                                }}
                                                className="gap-1.5 text-xs shrink-0"
                                            >
                                                <Video className="h-3.5 w-3.5 shrink-0" />
                                                <span>Mở Google Meet</span>
                                            </Button>
                                        )}
                                    </div>
                                );
                            })}
                                </>
                            );
                        })()}
                    </CardContent>
                </Card>
            ) : viewMode === "WEEK" ? (
                /* WEEK VIEW */
                (() => {
                    const maxWeekTasks = !isTeacherOrAdmin && showTasks
                        ? Math.max(
                              0,
                              ...visibleRange.days.map(
                                  (d) => (tasksByDateKey.get(toLocalDateKey(d)) ?? []).length
                              )
                          )
                        : 0;
                    const taskBandMinHeight = maxWeekTasks > 0 ? maxWeekTasks * 26 + 12 : 0;

                    return (
                <div className="grid grid-cols-1 md:grid-cols-7 gap-3">
                    {visibleRange.days.map((day, idx) => {
                        const key = toLocalDateKey(day);
                        const dayEvents = eventsByDateKey.get(key) ?? [];
                        const dayTasks = !isTeacherOrAdmin && showTasks ? tasksByDateKey.get(key) ?? [] : [];
                        const isToday = key === todayKey;

                        return (
                            <Card
                                key={key}
                                className={`border-border shadow-sm flex flex-col min-h-[300px] ${
                                    isToday ? "ring-2 ring-primary/40 border-primary/50" : ""
                                }`}
                            >
                                <div
                                    className={`p-3 border-b border-border text-center ${
                                        isToday ? "bg-blue-50/80" : "bg-slate-50/70"
                                    }`}
                                >
                                    <p className="text-[11px] font-semibold uppercase text-slate-500">
                                        {WEEKDAY_LABELS[idx]}
                                    </p>
                                    <p
                                        className={`text-sm font-bold mt-0.5 ${
                                            isToday ? "text-primary" : "text-slate-900"
                                        }`}
                                    >
                                        {formatShortDate(day)}
                                    </p>
                                </div>

                                {maxWeekTasks > 0 && (
                                    <div
                                        style={{ minHeight: `${taskBandMinHeight}px` }}
                                        className="p-1.5 space-y-1 border-b border-border bg-slate-50/40"
                                    >
                                        {dayTasks.map((task) => renderTaskPill(task, "sm"))}
                                    </div>
                                )}

                                <div className="p-2 space-y-2 flex-1">
                                    {dayEvents.length === 0 && dayTasks.length === 0 ? (
                                        <p className="text-[11px] text-slate-400 text-center py-8">
                                            Trống
                                        </p>
                                    ) : dayEvents.length === 0 ? (
                                        <p className="text-[11px] text-slate-400 text-center py-4">
                                            Không có sự kiện
                                        </p>
                                    ) : (
                                        dayEvents.map((ev) => {
                                            const typeMeta = getEventTypeMeta(ev.type);
                                            return (
                                                <button
                                                    key={ev.id}
                                                    type="button"
                                                    onClick={() => setSelectedEvent(ev)}
                                                    className={`w-full text-left p-2.5 rounded-lg border border-border/80 transition-all space-y-1 ${typeMeta.cardClasses}`}
                                                >
                                                    <div className="flex items-center justify-between gap-1">
                                                        <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-slate-700 whitespace-nowrap">
                                                            <span className="inline-flex shrink-0">{typeMeta.icon}</span>
                                                            <span>{typeMeta.label}</span>
                                                        </span>
                                                        {ev.source === "GOOGLE" && (
                                                            <Globe className="h-3 w-3 text-emerald-600 shrink-0" />
                                                        )}
                                                    </div>
                                                    <p className="text-xs font-bold text-slate-900 line-clamp-2 leading-snug">
                                                        {ev.title}
                                                    </p>
                                                    <p className="text-[10px] text-slate-600 flex items-center gap-1">
                                                        <Clock className="h-2.5 w-2.5 shrink-0" />
                                                        <span className="truncate">{formatTimeRange(ev.startAt, ev.endAt)}</span>
                                                    </p>
                                                </button>
                                            );
                                        })
                                    )}
                                </div>
                            </Card>
                        );
                    })}
                </div>
                    );
                })()
            ) : (
                /* MONTH VIEW */
                <Card className="border-border shadow-sm overflow-hidden">
                    <div className="grid grid-cols-7 bg-slate-50 border-b border-border text-center text-xs font-semibold text-slate-600">
                        {WEEKDAY_LABELS.map((label) => (
                            <div key={label} className="py-2.5 border-r last:border-r-0 border-border">
                                {label}
                            </div>
                        ))}
                    </div>
                    <div className="grid grid-cols-7 divide-x divide-y divide-border">
                        {visibleRange.days.map((day) => {
                            const key = toLocalDateKey(day);
                            const dayEvents = eventsByDateKey.get(key) ?? [];
                            const dayTasks = !isTeacherOrAdmin && showTasks ? tasksByDateKey.get(key) ?? [] : [];
                            const totalItems = dayTasks.length + dayEvents.length;
                            const isCurrentMonth = day.getMonth() === anchorDate.getMonth();
                            const isToday = key === todayKey;
                            const MAX_MONTH_ITEMS = 4;
                            const shownTasks = dayTasks.slice(0, MAX_MONTH_ITEMS);
                            const remainingSlots = Math.max(0, MAX_MONTH_ITEMS - shownTasks.length);
                            const shownEvents = dayEvents.slice(0, remainingSlots);
                            const hiddenCount = totalItems - shownTasks.length - shownEvents.length;

                            return (
                                <div
                                    key={key}
                                    className={`min-h-[115px] p-2 space-y-1.5 ${
                                        isCurrentMonth ? "bg-surface" : "bg-slate-50/70"
                                    }`}
                                >
                                    <div className="flex items-center justify-between">
                                        <button
                                            type="button"
                                            onClick={() => {
                                                setAnchorDate(day);
                                                setViewMode("DAY");
                                            }}
                                            className={`h-6 w-6 rounded-full text-xs font-bold flex items-center justify-center transition-colors ${
                                                isToday
                                                    ? "bg-primary text-white"
                                                    : isCurrentMonth
                                                    ? "text-slate-800 hover:bg-muted"
                                                    : "text-slate-400 hover:bg-muted"
                                            }`}
                                        >
                                            {day.getDate()}
                                        </button>
                                        {totalItems > 0 && (
                                            <span className="text-[10px] text-slate-400">
                                                {totalItems} mục
                                            </span>
                                        )}
                                    </div>

                                    <div className="space-y-1">
                                        {shownTasks.map((task) => renderTaskPill(task, "sm"))}
                                        {shownEvents.map((ev) => {
                                            const typeMeta = getEventTypeMeta(ev.type);
                                            return (
                                                <button
                                                    key={ev.id}
                                                    type="button"
                                                    onClick={() => setSelectedEvent(ev)}
                                                    className={`w-full text-left px-1.5 py-1 rounded text-[11px] truncate flex items-center gap-1 border border-border/60 ${typeMeta.cardClasses}`}
                                                    title={`${ev.title} (${formatTimeRange(ev.startAt, ev.endAt)})`}
                                                >
                                                    <span className="shrink-0">{typeMeta.icon}</span>
                                                    <span className="truncate min-w-0 flex-1 font-medium text-slate-900">
                                                        {ev.title}
                                                    </span>
                                                </button>
                                            );
                                        })}
                                        {hiddenCount > 0 && (
                                            <button
                                                type="button"
                                                onClick={() => {
                                                    setAnchorDate(day);
                                                    setViewMode("DAY");
                                                }}
                                                className="text-[10px] font-semibold text-primary hover:underline pl-1"
                                            >
                                                +{hiddenCount} mục khác
                                            </button>
                                        )}
                                    </div>
                                </div>
                            );
                        })}
                    </div>
                </Card>
            )}

            {/* EVENT DETAIL DIALOG */}
            <Dialog open={!!selectedEvent} onOpenChange={(open) => !open && setSelectedEvent(null)}>
                <DialogContent className="max-w-lg">
                    {selectedEvent && (
                        <>
                            <DialogHeader>
                                <div className="flex flex-wrap items-center gap-2 mb-1">
                                    {(() => {
                                        const meta = getEventTypeMeta(selectedEvent.type);
                                        return (
                                            <Badge variant={meta.badgeVariant} icon={meta.icon} className="whitespace-nowrap">
                                                {meta.label}
                                            </Badge>
                                        );
                                    })()}
                                    {getSourceBadge(selectedEvent.source)}
                                    {getStatusBadge(selectedEvent.status)}
                                    {selectedEvent.source === "GOOGLE" &&
                                        !selectedEvent.readOnly &&
                                        selectedEvent.locallyModified && (
                                            <Badge variant="warning" className="text-[11px] whitespace-nowrap">
                                                Đã chỉnh sửa tại app
                                            </Badge>
                                        )}
                                    {selectedEvent.readOnly && (
                                        <Badge variant="outline" icon={<Lock className="h-3 w-3" />} className="text-[11px] whitespace-nowrap">
                                            Chỉ xem
                                        </Badge>
                                    )}
                                </div>
                                <DialogTitle className="text-lg font-bold text-slate-900">
                                    {selectedEvent.title}
                                </DialogTitle>
                                {selectedEvent.className && (
                                    <DialogDescription>
                                        Lớp học phần: <strong>{selectedEvent.className}</strong>
                                    </DialogDescription>
                                )}
                            </DialogHeader>

                            <div className="space-y-4 py-2 text-sm">
                                <div className="p-3.5 rounded-xl bg-slate-50 border border-border space-y-1.5 text-xs text-slate-700">
                                    <p className="flex items-center gap-2">
                                        <Clock className="h-4 w-4 text-primary shrink-0" />
                                        <span className="min-w-0 flex-1">
                                            <strong>Bắt đầu:</strong>{" "}
                                            {formatFullLocalDateTime(selectedEvent.startAt)}
                                        </span>
                                    </p>
                                    <p className="flex items-center gap-2">
                                        <Clock className="h-4 w-4 text-slate-400 shrink-0" />
                                        <span className="min-w-0 flex-1">
                                            <strong>Kết thúc:</strong>{" "}
                                            {formatFullLocalDateTime(selectedEvent.endAt)}
                                        </span>
                                    </p>
                                    <p className="text-[11px] text-slate-500 pl-6">
                                        Múi giờ: {formatTimezoneLabel(selectedEvent.timezone)}
                                    </p>
                                </div>

                                {selectedEvent.description && (
                                    <div className="space-y-1">
                                        <p className="text-xs font-semibold text-slate-500 uppercase">
                                            Mô tả
                                        </p>
                                        <p className="text-sm text-slate-700 whitespace-pre-line bg-slate-50 p-3 rounded-lg border border-border">
                                            {selectedEvent.description}
                                        </p>
                                    </div>
                                )}

                                {selectedEvent.meetingUrl && (
                                    <GeneratedMeetSummaryCard
                                        meetingUrl={selectedEvent.meetingUrl}
                                        googleMeetGenerated={Boolean(selectedEvent.googleMeetGenerated)}
                                    />
                                )}

                                {selectedEvent.googleMeetGenerated &&
                                    !selectedEvent.readOnly &&
                                    selectedEvent.classId !== null && (
                                        <div className="p-3 rounded-lg bg-blue-50/70 border border-blue-200 text-xs text-blue-900 flex items-start gap-2">
                                            <Globe className="h-4 w-4 shrink-0 text-[#2563EB] mt-0.5" />
                                            <span className="min-w-0 flex-1">
                                                Lịch này được đồng bộ với Google Calendar của bạn; khi đổi giờ, sửa nội dung hoặc hủy lịch, thay đổi sẽ tự động cập nhật sang lịch Google liên kết.
                                            </span>
                                        </div>
                                    )}

                                {selectedEvent.source === "GOOGLE" && !selectedEvent.readOnly && (
                                    <div className="p-3 rounded-lg bg-slate-50 border border-slate-200 text-xs text-slate-600 flex items-start gap-2">
                                        <Globe className="h-4 w-4 shrink-0 text-emerald-600 mt-0.5" />
                                        <span className="min-w-0 flex-1">
                                            Chỉnh sửa tại đây chỉ lưu trên StudyNest, không làm thay đổi lịch gốc trên Google Calendar.
                                        </span>
                                    </div>
                                )}

                                {selectedEvent.readOnly && (
                                    <div className="p-3 rounded-lg bg-slate-100 border border-slate-200 text-xs text-slate-600 flex items-start gap-2">
                                        <Lock className="h-4 w-4 shrink-0 text-slate-500 mt-0.5" />
                                        <span className="min-w-0 flex-1">
                                            <strong>Chỉ xem:</strong>{" "}
                                            {selectedEvent.classId !== null
                                                ? "Lịch do giảng viên tạo, bạn không thể chỉnh sửa."
                                                : "Sự kiện này hiện chỉ hỗ trợ xem."}
                                        </span>
                                    </div>
                                )}
                            </div>

                            <DialogFooter className="gap-2">
                                {!selectedEvent.readOnly &&
                                    (selectedEvent.classId === null || isTeacherOrAdmin) && (
                                        <>
                                            <Button
                                                variant="outline"
                                                size="sm"
                                                disabled={isDeletingEvent}
                                                onClick={() => void handleDeleteOrCancelEvent(selectedEvent)}
                                                className="text-rose-600 border-rose-200 hover:bg-rose-50 gap-1.5"
                                            >
                                                <Trash2 className="h-3.5 w-3.5 shrink-0" />
                                                <span>
                                                    {selectedEvent.classId !== null
                                                        ? "Hủy sự kiện lớp"
                                                        : "Xóa sự kiện"}
                                                </span>
                                            </Button>

                                            <Button
                                                variant="outline"
                                                size="sm"
                                                disabled={isDeletingEvent}
                                                onClick={() => {
                                                    if (selectedEvent.classId !== null) {
                                                        openEditClassEventModal(selectedEvent);
                                                    } else {
                                                        openEditPersonalModal(selectedEvent);
                                                    }
                                                }}
                                                className="gap-1.5"
                                            >
                                                <Pencil className="h-3.5 w-3.5 shrink-0" />
                                                <span>Chỉnh sửa</span>
                                            </Button>
                                        </>
                                    )}
                                <Button variant="default" size="sm" onClick={() => setSelectedEvent(null)}>
                                    Đóng
                                </Button>
                            </DialogFooter>
                        </>
                    )}
                </DialogContent>
            </Dialog>

            {/* PERSONAL EVENT MODAL */}
            <Dialog open={isPersonalModalOpen} onOpenChange={setIsPersonalModalOpen}>
                <DialogContent className="max-w-md">
                    <DialogHeader>
                        <DialogTitle>
                            {editingPersonalEvent ? "Cập nhật sự kiện cá nhân" : "Thêm sự kiện cá nhân"}
                        </DialogTitle>
                    </DialogHeader>

                    <form onSubmit={(e) => void handleSavePersonalEvent(e)} className="space-y-4">
                        {editingPersonalEvent?.source === "GOOGLE" && (
                            <div className="p-3 rounded-lg bg-slate-50 border border-slate-200 text-xs text-slate-600 space-y-1.5">
                                <p className="flex items-start gap-2">
                                    <Globe className="h-4 w-4 shrink-0 text-emerald-600 mt-0.5" />
                                    <span className="min-w-0 flex-1">
                                        Chỉnh sửa tại đây chỉ lưu trên StudyNest, không làm thay đổi lịch gốc trên Google Calendar.
                                    </span>
                                </p>
                                {editingPersonalEvent.locallyModified && (
                                    <button
                                        type="button"
                                        disabled={isSavingPersonal}
                                        onClick={() => void handleResetGoogleLocalOverride(editingPersonalEvent)}
                                        className="text-[11px] font-semibold text-primary hover:underline pl-6 disabled:opacity-50"
                                    >
                                        Cho phép đồng bộ lại theo Google Calendar ở lần tới
                                    </button>
                                )}
                            </div>
                        )}

                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Tiêu đề sự kiện <span className="text-rose-500">*</span>
                            </label>
                            <Input
                                value={personalTitle}
                                onChange={(e) => setPersonalTitle(e.target.value)}
                                placeholder="Ví dụ: Tự ôn tập chương 3 TCP"
                                required
                                disabled={isSavingPersonal}
                            />
                        </div>

                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">Mô tả</label>
                            <textarea
                                value={personalDesc}
                                onChange={(e) => setPersonalDesc(e.target.value)}
                                rows={3}
                                placeholder="Ghi chú nội dung cần chuẩn bị..."
                                disabled={isSavingPersonal}
                                className="w-full text-sm rounded-lg border border-border p-2.5 focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary disabled:opacity-50"
                            />
                        </div>

                        <div className="grid grid-cols-1 gap-3">
                            <div className="space-y-1">
                                <label className="text-xs font-semibold text-slate-700">
                                    Bắt đầu <span className="text-rose-500">*</span>
                                </label>
                                <DateTimeInput
                                    value={personalStart}
                                    onChange={setPersonalStart}
                                    required
                                    disabled={isSavingPersonal}
                                />
                            </div>
                            <div className="space-y-1">
                                <label className="text-xs font-semibold text-slate-700">
                                    Kết thúc <span className="text-rose-500">*</span>
                                </label>
                                <DateTimeInput
                                    value={personalEnd}
                                    onChange={setPersonalEnd}
                                    required
                                    disabled={isSavingPersonal}
                                />
                            </div>
                        </div>

                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Đường dẫn họp trực tuyến (tùy chọn)
                            </label>
                            <Input
                                type="url"
                                value={personalMeetUrl}
                                onChange={(e) => setPersonalMeetUrl(e.target.value)}
                                placeholder="https://meet.google.com/..."
                                disabled={isSavingPersonal}
                            />
                        </div>

                        <DialogFooter>
                            <Button
                                type="button"
                                variant="outline"
                                onClick={() => setIsPersonalModalOpen(false)}
                                disabled={isSavingPersonal}
                            >
                                Hủy
                            </Button>
                            <Button type="submit" disabled={isSavingPersonal}>
                                {isSavingPersonal ? "Đang lưu..." : "Lưu sự kiện"}
                            </Button>
                        </DialogFooter>
                    </form>
                </DialogContent>
            </Dialog>

            {/* CLASS EVENT MODAL (TEACHER) */}
            <Dialog open={isClassEventModalOpen} onOpenChange={setIsClassEventModalOpen}>
                <DialogContent className="max-w-lg max-h-[90vh] flex flex-col">
                    <DialogHeader className="shrink-0 mb-0 pb-3 border-b border-slate-100">
                        <DialogTitle>
                            {editingClassEvent ? "Cập nhật sự kiện lớp học" : "Tạo sự kiện lớp học / Cuộc họp"}
                        </DialogTitle>
                        <DialogDescription>
                            Sự kiện tạo mới sẽ tự động gửi thông báo tới toàn bộ sinh viên trong lớp.
                        </DialogDescription>
                    </DialogHeader>

                    <form onSubmit={(e) => void handleSaveClassEvent(e)} className="flex flex-1 flex-col min-h-0">
                        <div className="flex-1 overflow-y-auto py-4 pr-1 space-y-3.5">
                        {!editingClassEvent && (
                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Lớp học phần <span className="text-rose-500">*</span>
                                </label>
                                <select
                                    value={classEventClassId}
                                    onChange={(e) => setClassEventClassId(Number(e.target.value))}
                                    required
                                    disabled={isSavingClassEvent}
                                    className="w-full text-sm rounded-lg border border-border p-2.5 focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary disabled:opacity-50"
                                >
                                    {taughtClasses.length === 0 ? (
                                        <option value="">Bạn chưa phụ trách lớp đang mở nào</option>
                                    ) : (
                                        taughtClasses.map((cls) => (
                                            <option key={cls.id} value={cls.id}>
                                                {cls.name} ({cls.subject})
                                            </option>
                                        ))
                                    )}
                                </select>
                            </div>
                        )}

                        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">Loại sự kiện</label>
                                <select
                                    value={classEventType}
                                    onChange={(e) =>
                                        setClassEventType(e.target.value as "CLASS" | "TEST" | "MEETING")
                                    }
                                    disabled={isSavingClassEvent}
                                    className="w-full text-sm rounded-lg border border-border p-2.5 focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary disabled:opacity-50"
                                >
                                    <option value="MEETING">Cuộc họp (Google Meet)</option>
                                    <option value="CLASS">Buổi học lớp</option>
                                    <option value="TEST">Lịch kiểm tra</option>
                                </select>
                            </div>
                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Tiêu đề <span className="text-rose-500">*</span>
                                </label>
                                <Input
                                    value={classEventTitle}
                                    onChange={(e) => setClassEventTitle(e.target.value)}
                                    placeholder="Ví dụ: Họp giải đáp đồ án"
                                    required
                                    disabled={isSavingClassEvent}
                                />
                            </div>
                        </div>

                        <div className="grid grid-cols-1 gap-3">
                            <div className="space-y-1">
                                <label className="text-xs font-semibold text-slate-700">
                                    Bắt đầu <span className="text-rose-500">*</span>
                                </label>
                                <DateTimeInput
                                    value={classEventStart}
                                    onChange={setClassEventStart}
                                    required
                                    disabled={isSavingClassEvent}
                                />
                            </div>
                            <div className="space-y-1">
                                <label className="text-xs font-semibold text-slate-700">
                                    Kết thúc <span className="text-rose-500">*</span>
                                </label>
                                <DateTimeInput
                                    value={classEventEnd}
                                    onChange={setClassEventEnd}
                                    required
                                    disabled={isSavingClassEvent}
                                />
                            </div>
                        </div>

                        {!editingClassEvent ? (
                            <MeetingLinkModeSelector
                                autoCreateGoogleMeet={classEventAutoCreateMeet}
                                onChangeAutoCreate={setClassEventAutoCreateMeet}
                                meetingUrl={classEventMeetUrl}
                                onChangeMeetingUrl={setClassEventMeetUrl}
                                googleStatus={googleStatus}
                                isLoadingGoogleStatus={isLoadingGoogleStatus}
                                isAuthorizingGoogle={isAuthorizingGoogle}
                                isWaitingOAuthConsent={isWaitingOAuthConsent}
                                onAuthorizeGoogleMeet={() => void handleAuthorizeGoogle("meet")}
                                onRefreshGoogleStatus={() => void refreshGoogleStatus(true)}
                                disabled={isSavingClassEvent}
                            />
                        ) : editingClassEvent.googleMeetGenerated ? (
                            <div className="space-y-2">
                                {editingClassEvent.meetingUrl && (
                                    <GeneratedMeetSummaryCard
                                        meetingUrl={editingClassEvent.meetingUrl}
                                        googleMeetGenerated
                                        compact
                                    />
                                )}
                                <p className="text-[11px] text-slate-600 bg-slate-50 border border-slate-200 rounded-lg px-3 py-2">
                                    Sự kiện này đã gắn link Google Meet tạo tự động. Khi bạn đổi giờ hoặc sửa nội dung, thông tin sẽ tự động cập nhật sang lịch Google liên kết.
                                </p>
                            </div>
                        ) : (
                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Dán đường dẫn Google Meet (thủ công)
                                </label>
                                <Input
                                    type="url"
                                    value={classEventMeetUrl}
                                    onChange={(e) => setClassEventMeetUrl(e.target.value)}
                                    placeholder="https://meet.google.com/abc-defg-hij"
                                    disabled={isSavingClassEvent}
                                />
                            </div>
                        )}

                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">Mô tả chi tiết</label>
                            <textarea
                                value={classEventDesc}
                                onChange={(e) => setClassEventDesc(e.target.value)}
                                rows={2}
                                placeholder="Nội dung buổi học hoặc dặn dò trước khi tham gia..."
                                disabled={isSavingClassEvent}
                                className="w-full text-sm rounded-lg border border-border p-2.5 focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary disabled:opacity-50"
                            />
                        </div>
                        </div>

                        <DialogFooter className="shrink-0 border-t border-slate-100 pt-3">
                            <Button
                                type="button"
                                variant="outline"
                                onClick={() => setIsClassEventModalOpen(false)}
                                disabled={isSavingClassEvent}
                            >
                                Hủy
                            </Button>
                            <Button
                                type="submit"
                                disabled={isSavingClassEvent || (!editingClassEvent && !classEventClassId)}
                            >
                                {isSavingClassEvent ? "Đang lưu..." : "Lưu sự kiện lớp"}
                            </Button>
                        </DialogFooter>
                    </form>
                </DialogContent>
            </Dialog>

            {/* IMPORT .ICS / .CSV MODAL */}
            <Dialog open={isImportModalOpen} onOpenChange={(open) => !open && resetImportModal()}>
                <DialogContent className="max-w-2xl">
                    <DialogHeader>
                        <DialogTitle className="flex items-center gap-2">
                            <FileSpreadsheet className="h-5 w-5 text-primary shrink-0" />
                            <span>Nhập lịch từ tệp .ics hoặc .csv</span>
                        </DialogTitle>
                        <DialogDescription>
                            Tải lên thời khóa biểu hoặc lịch cá nhân, xem trước các mục trùng giờ và chọn sự kiện cần lưu.
                        </DialogDescription>
                    </DialogHeader>

                    {!importPreview ? (
                        <form onSubmit={(e) => void handlePreviewImport(e)} className="space-y-4">
                            <div className="flex items-center justify-between gap-3 p-3 rounded-lg bg-slate-50 border border-border">
                                <span className="text-xs text-slate-600 min-w-0 flex-1">
                                    Chưa có mẫu CSV chuẩn? Tải tệp mẫu để điền đúng cột thời gian.
                                </span>
                                <Button
                                    type="button"
                                    size="sm"
                                    variant="outline"
                                    onClick={() => void scheduleService.downloadTemplateCsv()}
                                    className="gap-1.5 text-xs h-8 shrink-0"
                                >
                                    <Download className="h-3.5 w-3.5 shrink-0" />
                                    <span>Tải tệp CSV mẫu</span>
                                </Button>
                            </div>

                            <div className="p-5 border-2 border-dashed border-border rounded-xl text-center space-y-2 hover:border-primary/50 transition-colors">
                                <UploadCloud className="h-9 w-9 text-primary mx-auto" />
                                <label className="block text-xs font-semibold text-primary cursor-pointer hover:underline">
                                    Chọn tệp .ics hoặc .csv (tối đa 5MB)
                                    <input
                                        type="file"
                                        accept=".ics,.csv"
                                        className="hidden"
                                        onChange={(e) => setImportFile(e.target.files?.[0] || null)}
                                        disabled={isPreviewingImport}
                                    />
                                </label>
                                {importFile && (
                                    <p className="text-xs font-semibold text-slate-800 bg-slate-100 p-2 rounded truncate tabular-nums">
                                        {importFile.name} ({formatFileSize(importFile.size)})
                                    </p>
                                )}
                            </div>

                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Múi giờ mặc định của tệp
                                </label>
                                <Input
                                    value={importTimezone}
                                    onChange={(e) => setImportTimezone(e.target.value)}
                                    placeholder="Asia/Ho_Chi_Minh"
                                    disabled={isPreviewingImport}
                                />
                            </div>

                            <DialogFooter>
                                <Button
                                    type="button"
                                    variant="outline"
                                    onClick={resetImportModal}
                                    disabled={isPreviewingImport}
                                >
                                    Hủy
                                </Button>
                                <Button type="submit" disabled={isPreviewingImport || !importFile}>
                                    {isPreviewingImport ? "Đang phân tích..." : "Phân tích & Xem trước"}
                                </Button>
                            </DialogFooter>
                        </form>
                    ) : (
                        <div className="space-y-4">
                            <div className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-lg bg-slate-50 border border-border text-xs">
                                <div className="flex flex-wrap items-center gap-2 min-w-0 flex-1">
                                    <span className="truncate">
                                        Tệp: <strong>{importPreview.fileName}</strong>
                                    </span>
                                    <Badge variant="info" className="whitespace-nowrap">
                                        Đọc được {importPreview.totalParsed} sự kiện
                                    </Badge>
                                    {importPreview.conflictCount > 0 && (
                                        <Badge variant="warning" icon={<AlertTriangle className="h-3 w-3" />} className="whitespace-nowrap">
                                            {importPreview.conflictCount} mục trùng giờ
                                        </Badge>
                                    )}
                                </div>

                                <button
                                    type="button"
                                    onClick={() =>
                                        setAcceptedIndices(
                                            acceptedIndices.length === importPreview.items.length
                                                ? []
                                                : importPreview.items.map((i) => i.itemIndex)
                                        )
                                    }
                                    className="text-primary font-semibold hover:underline whitespace-nowrap shrink-0"
                                >
                                    {acceptedIndices.length === importPreview.items.length
                                        ? "Bỏ chọn tất cả"
                                        : "Chọn tất cả"}
                                </button>
                            </div>

                            <div className="max-h-80 overflow-y-auto divide-y divide-border rounded-xl border border-border">
                                {importPreview.items.map((item) => {
                                    const checked = acceptedIndices.includes(item.itemIndex);
                                    return (
                                        <div
                                            key={item.itemIndex}
                                            className={`p-3.5 flex items-start gap-3 text-xs ${
                                                item.hasConflict ? "bg-amber-50/60" : "bg-surface"
                                            }`}
                                        >
                                            <input
                                                type="checkbox"
                                                checked={checked}
                                                onChange={() => toggleImportItem(item.itemIndex)}
                                                disabled={isConfirmingImport}
                                                className="mt-1 h-4 w-4 rounded text-primary focus:ring-primary"
                                            />
                                            <div className="min-w-0 flex-1 space-y-1">
                                                <div className="flex items-center justify-between gap-2">
                                                    <p className="font-bold text-sm text-slate-900 min-w-0 flex-1">
                                                        {item.title}
                                                    </p>
                                                    {item.hasConflict && (
                                                        <Badge
                                                            variant="warning"
                                                            icon={<AlertTriangle className="h-3 w-3" />}
                                                            className="whitespace-nowrap shrink-0"
                                                        >
                                                            Trùng giờ
                                                        </Badge>
                                                    )}
                                                </div>
                                                <p className="text-slate-600">
                                                    {formatFullLocalDateTime(item.startAt)} →{" "}
                                                    {formatFullLocalDateTime(item.endAt)}
                                                </p>
                                                {item.location && (
                                                    <p className="text-slate-500">Địa điểm: {item.location}</p>
                                                )}
                                                {item.hasConflict && item.conflictingEvents.length > 0 && (
                                                    <div className="mt-1.5 p-2 rounded-lg bg-amber-100/70 border border-amber-200 text-[11px] text-amber-950 space-y-0.5">
                                                        <p className="font-semibold">
                                                            Trùng thời gian với:
                                                        </p>
                                                        {item.conflictingEvents.map((conf) => (
                                                            <p key={conf.eventId}>
                                                                • {conf.title} (
                                                                {formatTimeRange(conf.startAt, conf.endAt)})
                                                            </p>
                                                        ))}
                                                    </div>
                                                )}
                                            </div>
                                        </div>
                                    );
                                })}
                            </div>

                            <DialogFooter>
                                <Button
                                    type="button"
                                    variant="outline"
                                    onClick={() => setImportPreview(null)}
                                    disabled={isConfirmingImport}
                                >
                                    Chọn tệp khác
                                </Button>
                                <Button
                                    type="button"
                                    onClick={() => void handleConfirmImport()}
                                    disabled={isConfirmingImport || acceptedIndices.length === 0}
                                    className="gap-1.5"
                                >
                                    <CheckSquare className="h-4 w-4 shrink-0" />
                                    <span>
                                        {isConfirmingImport
                                            ? "Đang nhập..."
                                            : `Xác nhận nhập (${acceptedIndices.length} sự kiện)`}
                                    </span>
                                </Button>
                            </DialogFooter>
                        </div>
                    )}
                </DialogContent>
            </Dialog>

            {/* GOOGLE CALENDAR MODAL */}
            <Dialog
                open={isGoogleModalOpen}
                onOpenChange={(open) => {
                    setIsGoogleModalOpen(open);
                    if (open) {
                        void refreshGoogleStatus(false);
                    }
                }}
            >
                <DialogContent className="max-w-md">
                    <DialogHeader>
                        <DialogTitle className="flex items-center gap-2">
                            <Globe className="h-5 w-5 text-emerald-600 shrink-0" />
                            <span>Kết nối Google Calendar</span>
                        </DialogTitle>
                        <DialogDescription>
                            {isTeacherOrAdmin
                                ? "Đồng bộ lịch cá nhân về ứng dụng (chỉ xem) và bật tính năng tự động tạo link Google Meet khi tạo lịch lớp."
                                : "Chỉ đọc lịch từ Google về ứng dụng, không thay đổi dữ liệu trên Google Calendar của bạn."}
                        </DialogDescription>
                    </DialogHeader>

                    <div className="space-y-4 py-2 text-sm">
                        <div className="p-3.5 rounded-xl bg-slate-50 border border-border space-y-2.5 text-xs">
                            <div className="flex flex-wrap items-center justify-between gap-2">
                                <span className="font-semibold text-slate-700">Trạng thái:</span>
                                {googleStatus.connected ? (
                                    googleStatus.canCreateGoogleMeet ? (
                                        <Badge variant="success">
                                            Đã kết nối — Đã bật tạo Google Meet tự động
                                        </Badge>
                                    ) : (
                                        <Badge variant="info">Đã kết nối — Chỉ xem lịch</Badge>
                                    )
                                ) : (
                                    <Badge variant="outline">Chưa kết nối</Badge>
                                )}
                            </div>
                            {googleStatus.googleEmail && (
                                <div className="flex items-center justify-between gap-2 text-slate-600">
                                    <span>Tài khoản Google:</span>
                                    <strong className="truncate">{googleStatus.googleEmail}</strong>
                                </div>
                            )}
                            {googleStatus.lastSyncedAt && (
                                <div className="flex items-center justify-between gap-2 text-slate-600">
                                    <span>Đồng bộ gần nhất:</span>
                                    <strong>{formatDateTime(googleStatus.lastSyncedAt)}</strong>
                                </div>
                            )}
                        </div>

                        <div className="p-3.5 rounded-xl bg-emerald-50 border border-emerald-200 text-xs text-emerald-950 space-y-1.5">
                            <p className="font-semibold">Phạm vi hoạt động:</p>
                            <p>
                                • Lịch cá nhân chỉ đồng bộ một chiều từ Google Calendar về StudyNest; chỉnh sửa hoặc xóa tại app không làm thay đổi lịch gốc trên Google.
                            </p>
                            {isTeacherOrAdmin && (
                                <p>
                                    • Khi bật quyền tạo Google Meet, giảng viên có thể sinh link phòng họp tự động và đồng bộ chỉnh sửa/hủy đối với sự kiện lớp.
                                </p>
                            )}
                        </div>

                        {isTeacherOrAdmin &&
                            googleStatus.connected &&
                            !googleStatus.canCreateGoogleMeet && (
                                <div className="p-3.5 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-950 space-y-2">
                                    <p className="font-semibold flex items-center gap-1.5">
                                        <Sparkles className="h-3.5 w-3.5 text-amber-600 shrink-0" />
                                        <span>Nâng cấp để tự động tạo Google Meet</span>
                                    </p>
                                    <p>
                                        Tài khoản của bạn hiện mới bật chế độ chỉ xem. Hãy bấm{" "}
                                        <strong>Cấp quyền tạo Google Meet</strong> bên dưới để tạo phòng họp tự động cho sinh viên.
                                    </p>
                                </div>
                            )}

                        {isWaitingOAuthConsent && (
                            <div className="p-3.5 rounded-xl bg-blue-50 border border-blue-200 text-xs text-blue-950 space-y-1.5">
                                <p className="font-semibold">Đang chờ xác nhận trên trình duyệt:</p>
                                <p>
                                    Sau khi bạn đăng nhập và bấm đồng ý trên trình duyệt mặc định, hãy nhấn{" "}
                                    <strong>Kiểm tra kết nối</strong> hoặc <strong>Đồng bộ ngay</strong> bên dưới.
                                </p>
                            </div>
                        )}
                    </div>

                    <DialogFooter className="flex-wrap gap-2">
                        {googleStatus.connected ? (
                            <>
                                <Button
                                    type="button"
                                    variant="outline"
                                    disabled={isDisconnectingGoogle || isSyncingGoogle || isAuthorizingGoogle}
                                    onClick={() => void handleDisconnectGoogle()}
                                    className="text-rose-600 border-rose-200 hover:bg-rose-50 gap-1.5"
                                >
                                    <Unlink className="h-3.5 w-3.5 shrink-0" />
                                    <span>{isDisconnectingGoogle ? "Đang ngắt..." : "Ngắt kết nối"}</span>
                                </Button>
                                {isTeacherOrAdmin && !googleStatus.canCreateGoogleMeet && (
                                    <Button
                                        type="button"
                                        variant="outline"
                                        disabled={isAuthorizingGoogle || isSyncingGoogle}
                                        onClick={() => void handleAuthorizeGoogle("meet")}
                                        className="gap-1.5 border-amber-300 text-amber-900 hover:bg-amber-50"
                                    >
                                        <Sparkles className="h-3.5 w-3.5 shrink-0" />
                                        <span>
                                            {isAuthorizingGoogle ? "Đang mở..." : "Cấp quyền tạo Google Meet"}
                                        </span>
                                    </Button>
                                )}
                                {isWaitingOAuthConsent && (
                                    <Button
                                        type="button"
                                        variant="outline"
                                        disabled={isLoadingGoogleStatus}
                                        onClick={() => void refreshGoogleStatus(true)}
                                        className="gap-1.5"
                                    >
                                        <CheckCircle2 className="h-3.5 w-3.5 shrink-0" />
                                        <span>Kiểm tra kết nối</span>
                                    </Button>
                                )}
                                <Button
                                    type="button"
                                    disabled={isSyncingGoogle || isDisconnectingGoogle}
                                    onClick={() => void handleSyncGoogle()}
                                    className="gap-1.5"
                                >
                                    <RefreshCw
                                        className={`h-3.5 w-3.5 shrink-0 ${
                                            isSyncingGoogle ? "animate-spin" : ""
                                        }`}
                                    />
                                    <span>{isSyncingGoogle ? "Đang đồng bộ..." : "Đồng bộ ngay"}</span>
                                </Button>
                            </>
                        ) : (
                            <>
                                <Button
                                    type="button"
                                    variant="outline"
                                    onClick={() => void handleAuthorizeGoogle(isTeacherOrAdmin ? "meet" : "read")}
                                    disabled={isAuthorizingGoogle || isSyncingGoogle}
                                    className="gap-1.5"
                                >
                                    <ExternalLink className="h-3.5 w-3.5 shrink-0" />
                                    <span>
                                        {isAuthorizingGoogle
                                            ? "Đang mở..."
                                            : isWaitingOAuthConsent
                                            ? "Mở lại trang cấp quyền"
                                            : isTeacherOrAdmin
                                            ? "Kết nối Google để tạo Meet"
                                            : "Kết nối Google Calendar"}
                                    </span>
                                </Button>
                                {isWaitingOAuthConsent && (
                                    <>
                                        <Button
                                            type="button"
                                            variant="outline"
                                            onClick={() => void refreshGoogleStatus(true)}
                                            disabled={isLoadingGoogleStatus}
                                            className="gap-1.5"
                                        >
                                            <RefreshCw
                                                className={`h-3.5 w-3.5 shrink-0 ${
                                                    isLoadingGoogleStatus ? "animate-spin" : ""
                                                }`}
                                            />
                                            <span>Kiểm tra kết nối</span>
                                        </Button>
                                        <Button
                                            type="button"
                                            onClick={() => void handleSyncGoogle()}
                                            disabled={isSyncingGoogle}
                                            className="gap-1.5"
                                        >
                                            <RefreshCw
                                                className={`h-3.5 w-3.5 shrink-0 ${
                                                    isSyncingGoogle ? "animate-spin" : ""
                                                }`}
                                            />
                                            <span>{isSyncingGoogle ? "Đang đồng bộ..." : "Đồng bộ ngay"}</span>
                                        </Button>
                                    </>
                                )}
                            </>
                        )}
                    </DialogFooter>
                </DialogContent>
            </Dialog>
        </div>
    );
};

export default CalendarPage;
