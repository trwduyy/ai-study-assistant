import React, { useCallback, useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import axios from "axios";
import {
    Calendar,
    CheckCircle2,
    Clock,
    Copy,
    ExternalLink,
    Pencil,
    Plus,
    Trash2,
    Video
} from "lucide-react";
import { toast } from "sonner";
import { useAuth } from "../contexts/AuthContext";
import classroomService from "../services/classroomService";
import scheduleService, { openExternalBrowserUrl } from "../services/scheduleService";
import {
    GeneratedMeetSummaryCard,
    MeetingLinkModeSelector,
    copyMeetingLinkToClipboard
} from "../components/schedule/MeetingLinkModeSelector";
import { useGoogleConnectionStatus } from "../hooks/useGoogleConnectionStatus";
import { CalendarEvent, Classroom } from "../types";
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
import { ErrorBanner } from "../components/common/ErrorBanner";
import { LoadingState } from "../components/common/LoadingState";
import { PageHeader } from "../components/common/PageHeader";
import { DateTimeInput } from "../components/ui/date-input";
import { formatTime, formatWeekdayDate } from "../utils/dateFormat";
import { getFriendlyErrorMessage } from "../utils/errorMessages";

function toDateTimeLocalValue(date: Date): string {
    const year = date.getFullYear();
    const month = String(date.getMonth() + 1).padStart(2, "0");
    const day = String(date.getDate()).padStart(2, "0");
    const hours = String(date.getHours()).padStart(2, "0");
    const mins = String(date.getMinutes()).padStart(2, "0");
    return `${year}-${month}-${day}T${hours}:${mins}`;
}

export const TeacherMeetingsPage: React.FC = () => {
    const navigate = useNavigate();
    const { user } = useAuth();
    const [taughtClasses, setTaughtClasses] = useState<Classroom[]>([]);
    const [meetings, setMeetings] = useState<CalendarEvent[]>([]);
    const [isLoading, setIsLoading] = useState<boolean>(true);
    const [error, setError] = useState<string | null>(null);

    // Google Meet authorization status (auto-sync on focus/visibility return)
    const {
        googleStatus,
        isLoadingGoogleStatus,
        isAuthorizingGoogle,
        isWaitingOAuthConsent,
        refreshGoogleStatus,
        authorizeGoogle
    } = useGoogleConnectionStatus(user?.id);

    // Create / Edit Meeting Modal
    const [isFormOpen, setIsFormOpen] = useState<boolean>(false);
    const [editingMeeting, setEditingMeeting] = useState<CalendarEvent | null>(null);
    const [createdResult, setCreatedResult] = useState<CalendarEvent | null>(null);
    const [classId, setClassId] = useState<number | "">("");
    const [title, setTitle] = useState<string>("");
    const [description, setDescription] = useState<string>("");
    const [startAt, setStartAt] = useState<string>("");
    const [endAt, setEndAt] = useState<string>("");
    const [meetingUrl, setMeetingUrl] = useState<string>("");
    const [autoCreateGoogleMeet, setAutoCreateGoogleMeet] = useState<boolean>(false);
    const [isSaving, setIsSaving] = useState<boolean>(false);

    const fetchMeetings = useCallback(async (): Promise<void> => {
        try {
            setIsLoading(true);
            const classesRes = await classroomService.getMyClassrooms({ page: 0, size: 50 });
            const myTaught = classesRes.items.filter(
                (c) => c.myClassRole === "OWNER_TEACHER" || c.myClassRole === "CO_TEACHER"
            );
            setTaughtClasses(myTaught);

            const eventsList = await Promise.all(
                myTaught.map(async (cls) => {
                    try {
                        const res = await scheduleService.getClassEvents(cls.id, undefined, undefined, 0, 50);
                        return res.items;
                    } catch {
                        return [] as CalendarEvent[];
                    }
                })
            );

            const onlyMeetings = eventsList
                .flat()
                .filter((ev) => ev.type === "MEETING" || Boolean(ev.meetingUrl))
                .sort((a, b) => new Date(a.startAt).getTime() - new Date(b.startAt).getTime());

            setMeetings(onlyMeetings);
            setError(null);
        } catch (err: unknown) {
            setError(getFriendlyErrorMessage(err, "Không thể tải danh sách cuộc họp lớp."));
        } finally {
            setIsLoading(false);
        }
    }, []);

    useEffect(() => {
        void fetchMeetings();
    }, [fetchMeetings]);

    const handleAuthorizeGoogleMeet = async () => {
        await authorizeGoogle("meet");
    };

    const openCreateModal = () => {
        const now = new Date();
        now.setMinutes(0, 0, 0);
        const start = new Date(now.getTime() + 60 * 60 * 1000);
        const end = new Date(start.getTime() + 90 * 60 * 1000);

        setEditingMeeting(null);
        setCreatedResult(null);
        setClassId(taughtClasses[0]?.id ?? "");
        setTitle("");
        setDescription("");
        setStartAt(toDateTimeLocalValue(start));
        setEndAt(toDateTimeLocalValue(end));
        setMeetingUrl("");
        setAutoCreateGoogleMeet(Boolean(googleStatus.connected && googleStatus.canCreateGoogleMeet));
        setIsFormOpen(true);
        void refreshGoogleStatus(false);
    };

    const openEditModal = (ev: CalendarEvent) => {
        setEditingMeeting(ev);
        setCreatedResult(null);
        setClassId(ev.classId ?? "");
        setTitle(ev.title);
        setDescription(ev.description || "");
        setStartAt(toDateTimeLocalValue(new Date(ev.startAt)));
        setEndAt(toDateTimeLocalValue(new Date(ev.endAt)));
        setMeetingUrl(ev.meetingUrl || "");
        setAutoCreateGoogleMeet(false);
        setIsFormOpen(true);
    };

    const handleSaveMeeting = async (e: React.FormEvent) => {
        e.preventDefault();
        if ((!editingMeeting && !classId) || !title.trim() || !startAt || !endAt) {
            toast.error("Vui lòng điền đầy đủ lớp học, tiêu đề và thời gian.");
            return;
        }
        const s = new Date(startAt);
        const en = new Date(endAt);
        if (en <= s) {
            toast.error("Giờ kết thúc phải sau giờ bắt đầu.");
            return;
        }

        const tz = Intl.DateTimeFormat().resolvedOptions().timeZone || "Asia/Ho_Chi_Minh";

        try {
            setIsSaving(true);
            if (editingMeeting) {
                await scheduleService.updateClassEvent(editingMeeting.id, {
                    type:
                        editingMeeting.type === "CLASS" ||
                        editingMeeting.type === "TEST" ||
                        editingMeeting.type === "MEETING"
                            ? editingMeeting.type
                            : "MEETING",
                    title: title.trim(),
                    description: description.trim() || null,
                    startAt: s.toISOString(),
                    endAt: en.toISOString(),
                    timezone: tz,
                    meetingUrl: meetingUrl.trim() || null,
                    version: editingMeeting.version
                });
                toast.success(
                    editingMeeting.googleMeetGenerated
                        ? "Đã cập nhật cuộc họp và đồng bộ sang lịch Google liên kết!"
                        : "Đã cập nhật cuộc họp!"
                );
                setIsFormOpen(false);
                void fetchMeetings();
            } else {
                if (autoCreateGoogleMeet && (!googleStatus.connected || !googleStatus.canCreateGoogleMeet)) {
                    const latest = await refreshGoogleStatus(false);
                    if (!latest?.connected || !latest?.canCreateGoogleMeet) {
                        toast.error(
                            !latest?.connected
                                ? "Vui lòng kết nối tài khoản Google hoặc chuyển sang dán link thủ công."
                                : "Tài khoản Google chưa được cấp quyền tạo Google Meet. Vui lòng cấp quyền hoặc dán link thủ công."
                        );
                        return;
                    }
                }

                const created = await scheduleService.createClassEvent(Number(classId), {
                    type: "MEETING",
                    title: title.trim(),
                    description: description.trim() || null,
                    startAt: s.toISOString(),
                    endAt: en.toISOString(),
                    timezone: tz,
                    meetingUrl: autoCreateGoogleMeet ? null : meetingUrl.trim() || null,
                    autoCreateGoogleMeet
                });
                toast.success(
                    created.googleMeetGenerated
                        ? "Đã tạo cuộc họp kèm link Google Meet tự động và gửi thông báo tới sinh viên!"
                        : "Đã tạo cuộc họp trực tuyến và gửi thông báo tới sinh viên!"
                );
                if (created.meetingUrl) {
                    setCreatedResult(created);
                } else {
                    setIsFormOpen(false);
                }
                void fetchMeetings();
            }
        } catch (err: unknown) {
            const errorCode = axios.isAxiosError(err) ? err.response?.data?.error?.code : undefined;
            if (
                errorCode === "GOOGLE_MEET_NOT_CONNECTED" ||
                errorCode === "GOOGLE_MEET_PERMISSION_REQUIRED"
            ) {
                void refreshGoogleStatus(false);
            }
            toast.error(getFriendlyErrorMessage(err, "Lưu cuộc họp thất bại."));
        } finally {
            setIsSaving(false);
        }
    };

    const handleCancelMeeting = async (ev: CalendarEvent) => {
        const confirmMsg = ev.googleMeetGenerated
            ? `Bạn có chắc muốn hủy cuộc họp "${ev.title}" không? Hệ thống sẽ gửi thông báo hủy lịch cho sinh viên và đồng bộ hủy trên lịch Google liên kết.`
            : `Bạn có chắc muốn hủy cuộc họp "${ev.title}" không?`;
        if (!window.confirm(confirmMsg)) return;
        try {
            await scheduleService.cancelClassEvent(ev.id);
            toast.success("Đã hủy cuộc họp.");
            void fetchMeetings();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Hủy cuộc họp thất bại."));
        }
    };

    return (
        <div className="space-y-6">
            <PageHeader
                title="Cuộc họp"
                description="Quản lý lịch họp Google Meet của các lớp học phần bạn đang phụ trách."
                actions={
                    <Button
                        size="sm"
                        onClick={openCreateModal}
                        disabled={taughtClasses.length === 0}
                        className="gap-2"
                    >
                        <Plus className="h-4 w-4 shrink-0" />
                        <span>Tạo cuộc họp Google Meet mới</span>
                    </Button>
                }
            />

            {isLoading ? (
                <LoadingState label="Đang tải danh sách cuộc họp..." />
            ) : error ? (
                <ErrorBanner
                    title="Lỗi tải cuộc họp"
                    message={error}
                    onRetry={() => void fetchMeetings()}
                />
            ) : meetings.length === 0 ? (
                <EmptyState
                    icon={<Video className="h-12 w-12 text-slate-300" />}
                    title="Chưa có cuộc họp lớp nào"
                    description="Tạo cuộc họp mới để tự động tạo link Google Meet (hoặc dán link sẵn) và gửi thông báo ngay cho sinh viên."
                    action={
                        taughtClasses.length > 0 ? (
                            <Button onClick={openCreateModal} className="gap-2 text-xs">
                                <Plus className="h-4 w-4 shrink-0" />
                                <span>Tạo cuộc họp đầu tiên</span>
                            </Button>
                        ) : undefined
                    }
                />
            ) : (
                <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3">
                    {meetings.map((ev) => (
                        <Card key={ev.id} className="border-border shadow-sm hover:border-slate-300 transition-colors">
                            <CardContent className="p-3.5 space-y-2.5">
                                <div className="flex items-start justify-between gap-2">
                                    <div className="space-y-1 min-w-0 flex-1">
                                        <div className="flex flex-wrap items-center gap-1">
                                            {ev.className && (
                                                <Badge variant="outline" className="text-[10px] px-1.5 py-0 whitespace-nowrap max-w-full">
                                                    {ev.className}
                                                </Badge>
                                            )}
                                            {ev.googleMeetGenerated && (
                                                <Badge variant="secondary" className="text-[10px] px-1.5 py-0 whitespace-nowrap">
                                                    Google Meet tự động
                                                </Badge>
                                            )}
                                        </div>
                                        <h3 className="font-semibold text-sm text-slate-900 truncate pt-0.5" title={ev.title}>
                                            {ev.title}
                                        </h3>
                                    </div>
                                    <Badge
                                        variant={
                                            ev.status === "ONGOING"
                                                ? "success"
                                                : ev.status === "CANCELLED"
                                                ? "danger"
                                                : ev.status === "ENDED"
                                                ? "outline"
                                                : "info"
                                        }
                                        className="text-[10px] px-1.5 py-0 shrink-0 whitespace-nowrap"
                                    >
                                        {ev.status === "ONGOING"
                                            ? "Đang diễn ra"
                                            : ev.status === "CANCELLED"
                                            ? "Đã hủy"
                                            : ev.status === "ENDED"
                                            ? "Đã kết thúc"
                                            : "Sắp diễn ra"}
                                    </Badge>
                                </div>

                                {ev.description && (
                                    <p className="text-[11px] text-slate-600 line-clamp-1" title={ev.description}>
                                        {ev.description}
                                    </p>
                                )}

                                <div className="px-2.5 py-1.5 rounded-md bg-slate-50 border border-border text-[11px] text-slate-700 flex flex-wrap items-center gap-x-3 gap-y-1">
                                    <span className="inline-flex items-center gap-1">
                                        <Calendar className="h-3 w-3 text-primary shrink-0" />
                                        {formatWeekdayDate(ev.startAt)}
                                    </span>
                                    <span className="inline-flex items-center gap-1 tabular-nums">
                                        <Clock className="h-3 w-3 text-slate-400 shrink-0" />
                                        {formatTime(ev.startAt)} - {formatTime(ev.endAt)}
                                    </span>
                                </div>

                                <div className="flex items-center justify-between gap-1.5 pt-2 border-t border-border">
                                    <div className="flex items-center gap-0.5 min-w-0">
                                        {ev.status !== "CANCELLED" && (
                                            <>
                                                <Button
                                                    size="sm"
                                                    variant="ghost"
                                                    onClick={() => openEditModal(ev)}
                                                    className="h-7 px-2 text-[11px] gap-1"
                                                >
                                                    <Pencil className="h-3 w-3 shrink-0" />
                                                    <span>Sửa</span>
                                                </Button>
                                                <Button
                                                    size="sm"
                                                    variant="ghost"
                                                    title="Hủy lịch"
                                                    onClick={() => void handleCancelMeeting(ev)}
                                                    className="h-7 px-2 text-[11px] gap-1 text-rose-600 hover:bg-rose-50"
                                                >
                                                    <Trash2 className="h-3 w-3 shrink-0" />
                                                    <span>Hủy</span>
                                                </Button>
                                            </>
                                        )}
                                        {ev.classId && (
                                            <Button
                                                size="sm"
                                                variant="ghost"
                                                onClick={() => navigate(`/classes/${ev.classId}`)}
                                                className="h-7 px-2 text-[11px]"
                                            >
                                                Vào lớp
                                            </Button>
                                        )}
                                    </div>

                                    {ev.meetingUrl && (
                                        <div className="flex items-center gap-1 shrink-0">
                                            <Button
                                                size="sm"
                                                variant="outline"
                                                title="Sao chép link cuộc họp"
                                                aria-label="Sao chép link cuộc họp"
                                                onClick={() => void copyMeetingLinkToClipboard(ev.meetingUrl!)}
                                                className="h-7 w-7 p-0"
                                            >
                                                <Copy className="h-3 w-3 shrink-0" />
                                            </Button>
                                            <Button
                                                size="sm"
                                                variant="secondary"
                                                onClick={() => openExternalBrowserUrl(ev.meetingUrl!)}
                                                className="h-7 px-2.5 text-[11px] gap-1 shrink-0"
                                            >
                                                <ExternalLink className="h-3 w-3 shrink-0" />
                                                <span>Mở Meet</span>
                                            </Button>
                                        </div>
                                    )}
                                </div>
                            </CardContent>
                        </Card>
                    ))}
                </div>
            )}

            <Dialog
                open={isFormOpen}
                onOpenChange={(open) => {
                    setIsFormOpen(open);
                    if (!open) {
                        setCreatedResult(null);
                    }
                }}
            >
                <DialogContent className="max-w-lg">
                    {createdResult ? (
                        <>
                            <DialogHeader>
                                <DialogTitle className="flex items-center gap-2 text-emerald-700">
                                    <CheckCircle2 className="h-5 w-5 shrink-0" />
                                    <span>Đã tạo cuộc họp thành công</span>
                                </DialogTitle>
                                <DialogDescription>
                                    Cuộc họp <strong>{createdResult.title}</strong> đã được lên lịch và thông báo tới toàn bộ sinh viên trong lớp.
                                </DialogDescription>
                            </DialogHeader>

                            <div className="space-y-4 py-2">
                                {createdResult.meetingUrl && (
                                    <GeneratedMeetSummaryCard
                                        meetingUrl={createdResult.meetingUrl}
                                        googleMeetGenerated={Boolean(createdResult.googleMeetGenerated)}
                                    />
                                )}
                                <div className="p-3 rounded-lg bg-slate-50 border border-border text-xs text-slate-700 space-y-1">
                                    <p>
                                        <strong>Thời gian:</strong> {formatWeekdayDate(createdResult.startAt)} ({formatTime(createdResult.startAt)} - {formatTime(createdResult.endAt)})
                                    </p>
                                    {createdResult.className && (
                                        <p>
                                            <strong>Lớp học phần:</strong> {createdResult.className}
                                        </p>
                                    )}
                                </div>
                            </div>

                            <DialogFooter>
                                <Button
                                    type="button"
                                    onClick={() => {
                                        setCreatedResult(null);
                                        setIsFormOpen(false);
                                    }}
                                >
                                    Hoàn tất
                                </Button>
                            </DialogFooter>
                        </>
                    ) : (
                        <>
                            <DialogHeader>
                                <DialogTitle>
                                    {editingMeeting ? "Cập nhật cuộc họp lớp trực tuyến" : "Tạo cuộc họp lớp trực tuyến"}
                                </DialogTitle>
                                <DialogDescription>
                                    {editingMeeting
                                        ? "Chỉnh sửa thông tin cuộc họp để cập nhật lại lịch cho sinh viên."
                                        : "Hệ thống hỗ trợ tự tạo phòng họp Google Meet hoặc dán sẵn đường dẫn thủ công."}
                                </DialogDescription>
                            </DialogHeader>

                            <form onSubmit={(e) => void handleSaveMeeting(e)} className="space-y-4">
                                {!editingMeeting && (
                                    <div className="space-y-1.5">
                                        <label className="text-xs font-semibold text-slate-700">
                                            Lớp học phần <span className="text-rose-500">*</span>
                                        </label>
                                        <select
                                            value={classId}
                                            onChange={(e) => setClassId(Number(e.target.value))}
                                            required
                                            disabled={isSaving}
                                            className="w-full text-sm rounded-lg border border-border p-2.5"
                                        >
                                            {taughtClasses.map((cls) => (
                                                <option key={cls.id} value={cls.id}>
                                                    {cls.name} ({cls.subject})
                                                </option>
                                            ))}
                                        </select>
                                    </div>
                                )}

                                <div className="space-y-1.5">
                                    <label className="text-xs font-semibold text-slate-700">
                                        Tiêu đề cuộc họp <span className="text-rose-500">*</span>
                                    </label>
                                    <Input
                                        value={title}
                                        onChange={(e) => setTitle(e.target.value)}
                                        placeholder="Ví dụ: Giải đáp thắc mắc đồ án môn học"
                                        required
                                        disabled={isSaving}
                                    />
                                </div>

                                <div className="grid grid-cols-1 gap-3">
                                    <div className="space-y-1">
                                        <label className="text-xs font-semibold text-slate-700">Bắt đầu</label>
                                        <DateTimeInput
                                            value={startAt}
                                            onChange={setStartAt}
                                            required
                                            disabled={isSaving}
                                        />
                                    </div>
                                    <div className="space-y-1">
                                        <label className="text-xs font-semibold text-slate-700">Kết thúc</label>
                                        <DateTimeInput
                                            value={endAt}
                                            onChange={setEndAt}
                                            required
                                            disabled={isSaving}
                                        />
                                    </div>
                                </div>

                                {!editingMeeting ? (
                                    <MeetingLinkModeSelector
                                        autoCreateGoogleMeet={autoCreateGoogleMeet}
                                        onChangeAutoCreate={setAutoCreateGoogleMeet}
                                        meetingUrl={meetingUrl}
                                        onChangeMeetingUrl={setMeetingUrl}
                                        googleStatus={googleStatus}
                                        isLoadingGoogleStatus={isLoadingGoogleStatus}
                                        isAuthorizingGoogle={isAuthorizingGoogle}
                                        isWaitingOAuthConsent={isWaitingOAuthConsent}
                                        onAuthorizeGoogleMeet={() => void handleAuthorizeGoogleMeet()}
                                        onRefreshGoogleStatus={() => void refreshGoogleStatus(true)}
                                        disabled={isSaving}
                                    />
                                ) : editingMeeting.googleMeetGenerated ? (
                                    <div className="space-y-2">
                                        {editingMeeting.meetingUrl && (
                                            <GeneratedMeetSummaryCard
                                                meetingUrl={editingMeeting.meetingUrl}
                                                googleMeetGenerated
                                                compact
                                            />
                                        )}
                                        <p className="text-[11px] text-slate-600 bg-slate-50 border border-slate-200 rounded-lg px-3 py-2">
                                            Cuộc họp này được tạo tự động qua Google Meet. Khi bạn đổi giờ hoặc sửa nội dung, thay đổi sẽ tự động đồng bộ sang lịch Google liên kết.
                                        </p>
                                    </div>
                                ) : (
                                    <div className="space-y-1.5">
                                        <label className="text-xs font-semibold text-slate-700">
                                            Dán đường dẫn Google Meet
                                        </label>
                                        <Input
                                            type="url"
                                            value={meetingUrl}
                                            onChange={(e) => setMeetingUrl(e.target.value)}
                                            placeholder="https://meet.google.com/abc-defg-hij"
                                            disabled={isSaving}
                                        />
                                    </div>
                                )}

                                <div className="space-y-1.5">
                                    <label className="text-xs font-semibold text-slate-700">Nội dung</label>
                                    <textarea
                                        value={description}
                                        onChange={(e) => setDescription(e.target.value)}
                                        placeholder="Nhập nội dung hoặc lưu ý cho buổi học trực tuyến..."
                                        rows={3}
                                        disabled={isSaving}
                                        className="w-full text-sm rounded-lg border border-border p-2.5"
                                    />
                                </div>

                                <DialogFooter>
                                    <Button
                                        type="button"
                                        variant="outline"
                                        onClick={() => setIsFormOpen(false)}
                                        disabled={isSaving}
                                    >
                                        Hủy
                                    </Button>
                                    <Button type="submit" disabled={isSaving}>
                                        {isSaving
                                            ? editingMeeting
                                                ? "Đang cập nhật..."
                                                : "Đang tạo..."
                                            : editingMeeting
                                            ? "Lưu thay đổi"
                                            : "Tạo cuộc họp"}
                                    </Button>
                                </DialogFooter>
                            </form>
                        </>
                    )}
                </DialogContent>
            </Dialog>
        </div>
    );
};

export default TeacherMeetingsPage;
