import { useCallback, useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import scheduleService, { openExternalBrowserUrl } from "../services/scheduleService";
import { GoogleAuthorizeMode, GoogleIntegrationStatus } from "../types";
import { getFriendlyErrorMessage } from "../utils/errorMessages";

const AUTO_REFRESH_DEBOUNCE_MS = 1200;

interface RefreshOptions {
    showFeedback?: boolean;
    notifyOnUpgrade?: boolean;
}

export function useGoogleConnectionStatus(userId?: number | null) {
    const [googleStatus, setGoogleStatusState] = useState<GoogleIntegrationStatus>(() =>
        scheduleService.getStoredGoogleStatus(userId)
    );
    const [isLoadingGoogleStatus, setIsLoadingGoogleStatus] = useState<boolean>(false);
    const [isAuthorizingGoogle, setIsAuthorizingGoogle] = useState<boolean>(false);
    const [isWaitingOAuthConsent, setIsWaitingOAuthConsent] = useState<boolean>(false);

    const prevStatusRef = useRef<GoogleIntegrationStatus>(googleStatus);
    const awaitingModeRef = useRef<GoogleAuthorizeMode | null>(null);
    const lastAutoTriggerRef = useRef<number>(0);
    const inFlightRef = useRef<Promise<GoogleIntegrationStatus | null> | null>(null);

    const setGoogleStatus = useCallback(
        (
            updater:
                | GoogleIntegrationStatus
                | ((prev: GoogleIntegrationStatus) => GoogleIntegrationStatus)
        ) => {
            setGoogleStatusState((prev) => {
                const next = typeof updater === "function" ? updater(prev) : updater;
                prevStatusRef.current = next;
                scheduleService.saveStoredGoogleStatus(userId, next);
                return next;
            });
        },
        [userId]
    );

    const refreshGoogleStatus = useCallback(
        async (
            arg: boolean | RefreshOptions = false
        ): Promise<GoogleIntegrationStatus | null> => {
            const options: RefreshOptions =
                typeof arg === "boolean" ? { showFeedback: arg } : arg;
            const showFeedback = Boolean(options.showFeedback);
            const notifyOnUpgrade = Boolean(options.notifyOnUpgrade);

            if (inFlightRef.current) {
                return inFlightRef.current;
            }

            const run = (async () => {
                try {
                    setIsLoadingGoogleStatus(true);
                    const previous = prevStatusRef.current;
                    const status = await scheduleService.getGoogleStatus();

                    const wasConnected = Boolean(previous.connected);
                    const hadMeetPermission = Boolean(
                        previous.connected && previous.canCreateGoogleMeet
                    );
                    const becameConnected = !wasConnected && Boolean(status.connected);
                    const becameMeetCapable =
                        !hadMeetPermission &&
                        Boolean(status.connected && status.canCreateGoogleMeet);

                    setGoogleStatus(status);

                    const awaitedMode = awaitingModeRef.current;
                    const satisfiesAwaitedMode =
                        awaitedMode === "meet"
                            ? Boolean(status.connected && status.canCreateGoogleMeet)
                            : Boolean(status.connected);

                    if (status.connected && (!awaitedMode || satisfiesAwaitedMode)) {
                        setIsWaitingOAuthConsent(false);
                        awaitingModeRef.current = null;
                    }

                    if ((notifyOnUpgrade || showFeedback) && (becameConnected || becameMeetCapable)) {
                        toast.success("Đã kết nối tài khoản Google thành công");
                        setIsWaitingOAuthConsent(false);
                        awaitingModeRef.current = null;
                    } else if (showFeedback) {
                        if (!status.connected) {
                            toast.info(
                                "Chưa thấy tài khoản Google được liên kết. Vui lòng hoàn tất xác nhận trên trình duyệt rồi kiểm tra lại."
                            );
                        } else if (status.canCreateGoogleMeet) {
                            toast.success("Đã kết nối tài khoản Google thành công");
                        } else {
                            toast.info("Tài khoản Google đang kết nối ở chế độ chỉ xem lịch.");
                        }
                    }

                    return status;
                } catch {
                    if (showFeedback) {
                        toast.error("Không thể kiểm tra trạng thái kết nối Google lúc này.");
                    }
                    return null;
                } finally {
                    setIsLoadingGoogleStatus(false);
                    inFlightRef.current = null;
                }
            })();

            inFlightRef.current = run;
            return run;
        },
        [setGoogleStatus]
    );

    const authorizeGoogle = useCallback(
        async (mode: GoogleAuthorizeMode): Promise<void> => {
            try {
                setIsAuthorizingGoogle(true);
                const res = await scheduleService.authorizeGoogle(mode);
                openExternalBrowserUrl(res.authorizeUrl);
                awaitingModeRef.current = mode;
                lastAutoTriggerRef.current = 0;
                setIsWaitingOAuthConsent(true);
                toast.info(
                    mode === "meet"
                        ? "Đã mở trình duyệt để bạn xác nhận kết nối Google và bật tạo Google Meet. Trạng thái sẽ tự động cập nhật khi bạn quay lại ứng dụng."
                        : "Đã mở trình duyệt để bạn cấp quyền xem lịch Google Calendar. Trạng thái sẽ tự động cập nhật khi bạn quay lại ứng dụng."
                );
            } catch (err: unknown) {
                toast.error(
                    getFriendlyErrorMessage(err, "Không thể khởi tạo kết nối Google Calendar.")
                );
            } finally {
                setIsAuthorizingGoogle(false);
            }
        },
        []
    );

    // Load stored status and fetch current status when user changes
    useEffect(() => {
        const stored = scheduleService.getStoredGoogleStatus(userId);
        prevStatusRef.current = stored;
        setGoogleStatusState(stored);
        setIsWaitingOAuthConsent(false);
        awaitingModeRef.current = null;
        if (userId) {
            void refreshGoogleStatus({ notifyOnUpgrade: false });
        }
    }, [userId, refreshGoogleStatus]);

    // Auto refresh on window focus / visibility return right after opening Google OAuth in browser
    useEffect(() => {
        if (!userId || !isWaitingOAuthConsent) {
            return;
        }

        const handleReturnFromBrowser = () => {
            if (document.visibilityState && document.visibilityState !== "visible") {
                return;
            }
            const now = Date.now();
            if (now - lastAutoTriggerRef.current < AUTO_REFRESH_DEBOUNCE_MS) {
                return;
            }
            lastAutoTriggerRef.current = now;
            void refreshGoogleStatus({ notifyOnUpgrade: true });
        };

        window.addEventListener("focus", handleReturnFromBrowser);
        document.addEventListener("visibilitychange", handleReturnFromBrowser);

        return () => {
            window.removeEventListener("focus", handleReturnFromBrowser);
            document.removeEventListener("visibilitychange", handleReturnFromBrowser);
        };
    }, [userId, isWaitingOAuthConsent, refreshGoogleStatus]);

    const resetDisconnectedStatus = useCallback(() => {
        const empty = scheduleService.getStoredGoogleStatus(null);
        setGoogleStatus(empty);
        setIsWaitingOAuthConsent(false);
        awaitingModeRef.current = null;
    }, [setGoogleStatus]);

    return {
        googleStatus,
        setGoogleStatus,
        isLoadingGoogleStatus,
        isAuthorizingGoogle,
        isWaitingOAuthConsent,
        setIsWaitingOAuthConsent,
        refreshGoogleStatus,
        authorizeGoogle,
        resetDisconnectedStatus
    };
}
