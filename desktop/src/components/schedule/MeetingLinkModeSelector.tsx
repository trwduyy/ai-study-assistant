import React from "react";
import {
    AlertTriangle,
    CheckCircle2,
    Copy,
    ExternalLink,
    Link2,
    RefreshCw,
    Sparkles,
    Video
} from "lucide-react";
import { toast } from "sonner";
import { GoogleIntegrationStatus } from "../../types";
import { openExternalBrowserUrl } from "../../services/scheduleService";
import { Button } from "../ui/button";
import { Input } from "../ui/input";
import { Badge } from "../ui/badge";

interface MeetingLinkModeSelectorProps {
    autoCreateGoogleMeet: boolean;
    onChangeAutoCreate: (next: boolean) => void;
    meetingUrl: string;
    onChangeMeetingUrl: (value: string) => void;
    googleStatus: GoogleIntegrationStatus;
    isLoadingGoogleStatus?: boolean;
    isAuthorizingGoogle?: boolean;
    isWaitingOAuthConsent?: boolean;
    onAuthorizeGoogleMeet: () => void;
    onRefreshGoogleStatus: () => void;
    disabled?: boolean;
}

export async function copyMeetingLinkToClipboard(meetingUrl: string): Promise<void> {
    try {
        await navigator.clipboard.writeText(meetingUrl);
        toast.success("Đã sao chép đường dẫn Google Meet!");
    } catch {
        toast.error("Không thể sao chép tự động. Vui lòng chọn và sao chép trực tiếp.");
    }
}

export const MeetingLinkModeSelector: React.FC<MeetingLinkModeSelectorProps> = ({
    autoCreateGoogleMeet,
    onChangeAutoCreate,
    meetingUrl,
    onChangeMeetingUrl,
    googleStatus,
    isLoadingGoogleStatus = false,
    isAuthorizingGoogle = false,
    isWaitingOAuthConsent = false,
    onAuthorizeGoogleMeet,
    onRefreshGoogleStatus,
    disabled = false
}) => {
    const isGoogleMeetReady = Boolean(googleStatus.connected && googleStatus.canCreateGoogleMeet);

    return (
        <div className="space-y-2.5">
            <label className="text-xs font-semibold text-slate-700 block">
                Phòng họp trực tuyến (Google Meet)
            </label>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                <button
                    type="button"
                    disabled={disabled}
                    onClick={() => onChangeAutoCreate(true)}
                    className={`text-left p-2.5 rounded-xl border transition-all flex items-start gap-2.5 ${
                        autoCreateGoogleMeet
                            ? "border-[#2563EB] bg-blue-50/70 ring-1 ring-[#2563EB]/20"
                            : "border-slate-200 bg-white hover:border-slate-300"
                    } disabled:opacity-50`}
                >
                    <Sparkles
                        className={`w-4 h-4 mt-0.5 shrink-0 ${
                            autoCreateGoogleMeet ? "text-[#2563EB]" : "text-slate-400"
                        }`}
                    />
                    <div className="min-w-0">
                        <p className="text-xs font-semibold text-slate-900">
                            Tự động tạo link Google Meet
                        </p>
                        <p className="text-[11px] text-slate-500 mt-0.5">
                            Sinh phòng họp mới và gắn vào lịch lớp
                        </p>
                    </div>
                </button>

                <button
                    type="button"
                    disabled={disabled}
                    onClick={() => onChangeAutoCreate(false)}
                    className={`text-left p-2.5 rounded-xl border transition-all flex items-start gap-2.5 ${
                        !autoCreateGoogleMeet
                            ? "border-[#2563EB] bg-blue-50/70 ring-1 ring-[#2563EB]/20"
                            : "border-slate-200 bg-white hover:border-slate-300"
                    } disabled:opacity-50`}
                >
                    <Link2
                        className={`w-4 h-4 mt-0.5 shrink-0 ${
                            !autoCreateGoogleMeet ? "text-[#2563EB]" : "text-slate-400"
                        }`}
                    />
                    <div className="min-w-0">
                        <p className="text-xs font-semibold text-slate-900">
                            Dán link cuộc họp thủ công
                        </p>
                        <p className="text-[11px] text-slate-500 mt-0.5">
                            Tự nhập sẵn đường dẫn https://...
                        </p>
                    </div>
                </button>
            </div>

            {autoCreateGoogleMeet ? (
                isGoogleMeetReady ? (
                    <div className="p-3 rounded-xl bg-emerald-50/70 border border-emerald-200 text-xs text-emerald-950 flex items-start gap-2.5">
                        <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0 mt-0.5" />
                        <div className="min-w-0 flex-1 space-y-0.5">
                            <p className="font-semibold">Đã sẵn sàng tạo Google Meet tự động</p>
                            <p className="text-[11px] text-emerald-800">
                                {googleStatus.googleEmail
                                    ? `Link phòng họp sẽ được tạo tự động từ tài khoản Google ${googleStatus.googleEmail} ngay khi bạn lưu.`
                                    : "Link phòng họp sẽ được hệ thống tạo tự động ngay khi bạn lưu sự kiện."}
                            </p>
                        </div>
                    </div>
                ) : (
                    <div className="p-3 rounded-xl bg-amber-50/80 border border-amber-200 text-xs text-amber-950 space-y-2.5">
                        <div className="flex items-start gap-2">
                            <AlertTriangle className="w-4 h-4 text-amber-600 shrink-0 mt-0.5" />
                            <div className="min-w-0 flex-1 space-y-1">
                                <p className="font-semibold">
                                    {!googleStatus.connected
                                        ? "Chưa kết nối tài khoản Google"
                                        : "Tài khoản Google mới bật chế độ chỉ xem lịch"}
                                </p>
                                <p className="text-[11px] text-amber-900 leading-relaxed">
                                    {!googleStatus.connected
                                        ? "Hãy kết nối tài khoản Google để hệ thống tự động tạo link Google Meet khi tạo sự kiện lớp, hoặc chuyển sang dán link thủ công."
                                        : "Bạn cần cấp thêm quyền tạo phòng họp Google Meet trên tài khoản Google đang liên kết, hoặc chuyển sang dán link thủ công."}
                                </p>
                            </div>
                        </div>

                        <div className="flex flex-wrap items-center gap-2">
                            <Button
                                type="button"
                                size="sm"
                                variant="default"
                                disabled={disabled || isAuthorizingGoogle}
                                onClick={onAuthorizeGoogleMeet}
                                className="h-8 px-3 text-xs rounded-lg gap-1.5"
                            >
                                <ExternalLink className="w-3.5 h-3.5 shrink-0" />
                                <span>
                                    {isAuthorizingGoogle
                                        ? "Đang mở trình duyệt..."
                                        : !googleStatus.connected
                                        ? "Kết nối Google để tạo Meet"
                                        : "Cấp quyền tạo Google Meet"}
                                </span>
                            </Button>

                            {isWaitingOAuthConsent && (
                                <Button
                                    type="button"
                                    size="sm"
                                    variant="outline"
                                    disabled={disabled || isLoadingGoogleStatus}
                                    onClick={onRefreshGoogleStatus}
                                    className="h-8 px-2.5 text-xs rounded-lg gap-1 bg-white"
                                >
                                    <RefreshCw
                                        className={`w-3.5 h-3.5 shrink-0 ${
                                            isLoadingGoogleStatus ? "animate-spin" : ""
                                        }`}
                                    />
                                    <span>Kiểm tra kết nối</span>
                                </Button>
                            )}

                            <Button
                                type="button"
                                size="sm"
                                variant="ghost"
                                disabled={disabled}
                                onClick={() => onChangeAutoCreate(false)}
                                className="h-8 px-2.5 text-xs rounded-lg text-slate-700 hover:bg-amber-100/70"
                            >
                                Chuyển sang dán link thủ công
                            </Button>
                        </div>
                    </div>
                )
            ) : (
                <div className="space-y-1">
                    <Input
                        type="url"
                        value={meetingUrl}
                        onChange={(e) => onChangeMeetingUrl(e.target.value)}
                        placeholder="https://meet.google.com/abc-defg-hij"
                        disabled={disabled}
                    />
                    <p className="text-[11px] text-slate-500">
                        Không bắt buộc. Bạn có thể bỏ trống hoặc dán đường dẫn cuộc họp đã chuẩn bị sẵn.
                    </p>
                </div>
            )}
        </div>
    );
};

interface GeneratedMeetSummaryCardProps {
    meetingUrl: string;
    googleMeetGenerated?: boolean;
    compact?: boolean;
}

export const GeneratedMeetSummaryCard: React.FC<GeneratedMeetSummaryCardProps> = ({
    meetingUrl,
    googleMeetGenerated = false,
    compact = false
}) => {
    return (
        <div
            className={`${
                compact ? "p-3" : "p-3.5"
            } rounded-xl border border-teal-200 bg-teal-50/70 space-y-2.5`}
        >
            <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2 min-w-0">
                    <Video className="h-4 w-4 text-teal-700 shrink-0" />
                    <span className="text-xs font-bold text-teal-950">
                        Phòng họp trực tuyến
                    </span>
                </div>
                {googleMeetGenerated && (
                    <Badge variant="secondary" className="text-[11px] whitespace-nowrap">
                        Tạo tự động qua Google Meet
                    </Badge>
                )}
            </div>

            <p className="text-xs text-teal-900 break-all bg-white/80 rounded-lg border border-teal-100 px-2.5 py-1.5 select-all">
                {meetingUrl}
            </p>

            <div className="flex flex-wrap items-center gap-2">
                <Button
                    type="button"
                    size="sm"
                    variant="outline"
                    onClick={() => void copyMeetingLinkToClipboard(meetingUrl)}
                    className="h-8 px-2.5 text-xs rounded-lg gap-1.5 bg-white border-teal-200 text-teal-900 hover:bg-teal-50"
                >
                    <Copy className="h-3.5 w-3.5 shrink-0" />
                    <span>Sao chép link</span>
                </Button>
                <Button
                    type="button"
                    size="sm"
                    variant="secondary"
                    onClick={() => openExternalBrowserUrl(meetingUrl)}
                    className="h-8 px-3 text-xs rounded-lg gap-1.5"
                >
                    <ExternalLink className="h-3.5 w-3.5 shrink-0" />
                    <span>Mở Google Meet</span>
                </Button>
            </div>
        </div>
    );
};
