import { useCallback, useEffect, useRef, useState } from "react";
import { AiJobResponse, AiJobStatus, AiJobStreamEvent } from "../types";
import aiService from "../services/aiService";
import wsClient from "../services/wsClient";
import { getFriendlyErrorMessage } from "../utils/errorMessages";

interface UseAiJobOptions {
    onCompleted?: (job: AiJobResponse) => void | Promise<void>;
    onError?: (errorMessage: string) => void;
}

export interface UseAiJobReturn<TItem = unknown> {
    jobId: string | null;
    job: AiJobResponse | null;
    status: AiJobStatus | null;
    isLoading: boolean;
    isCompleted: boolean;
    isFailed: boolean;
    isCancelled: boolean;
    error: string | null;
    progressText: string;
    stageMessage: string | null;
    streamedText: string;
    streamedItems: TItem[];
    completedCount: number;
    totalExpected: number | null;
    startJob: (id: string) => void;
    cancel: () => Promise<void>;
    reset: () => void;
}

function isTerminalStatus(st?: AiJobStatus | null): boolean {
    return st === "SUCCEEDED" || st === "FAILED" || st === "CANCELLED";
}

export function useAiJob<TItem = unknown>(
    initialJobId?: string | null,
    options?: UseAiJobOptions
): UseAiJobReturn<TItem> {
    const [jobId, setJobId] = useState<string | null>(initialJobId ?? null);
    const [job, setJob] = useState<AiJobResponse | null>(null);
    const [error, setError] = useState<string | null>(null);

    const [stageMessage, setStageMessage] = useState<string | null>(null);
    const [streamedText, setStreamedText] = useState<string>("");
    const [streamedItems, setStreamedItems] = useState<TItem[]>([]);
    const [completedCount, setCompletedCount] = useState<number>(0);
    const [totalExpected, setTotalExpected] = useState<number | null>(null);

    const activeJobIdRef = useRef<string | null>(initialJobId ?? null);
    const jobStatusRef = useRef<AiJobStatus | null>(null);
    const terminalHandledForJobRef = useRef<string | null>(null);

    const onCompletedRef = useRef(options?.onCompleted);
    onCompletedRef.current = options?.onCompleted;

    const onErrorRef = useRef(options?.onError);
    onErrorRef.current = options?.onError;

    const clearStreamState = useCallback(() => {
        setStageMessage(null);
        setStreamedText("");
        setStreamedItems([]);
        setCompletedCount(0);
        setTotalExpected(null);
    }, []);

    const handleTerminalJob = useCallback(
        async (payload: AiJobResponse) => {
            if (activeJobIdRef.current !== payload.jobId) {
                return;
            }
            if (terminalHandledForJobRef.current === payload.jobId) {
                return;
            }
            terminalHandledForJobRef.current = payload.jobId;
            jobStatusRef.current = payload.status;
            setJob(payload);

            if (payload.status === "SUCCEEDED") {
                try {
                    await Promise.resolve(onCompletedRef.current?.(payload));
                } finally {
                    if (activeJobIdRef.current === payload.jobId) {
                        clearStreamState();
                    }
                }
            } else if (payload.status === "FAILED") {
                const errMsg = getFriendlyErrorMessage(
                    payload.errorMessage,
                    "AI không thể hoàn thành yêu cầu lúc này. Vui lòng thử lại."
                );
                setError(errMsg);
                clearStreamState();
                onErrorRef.current?.(errMsg);
            } else if (payload.status === "CANCELLED") {
                clearStreamState();
            }
        },
        [clearStreamState]
    );

    const fetchJobStatus = useCallback(
        async (id: string): Promise<AiJobResponse | null> => {
            try {
                const data = await aiService.getJob(id);
                if (activeJobIdRef.current !== id) {
                    return null;
                }
                if (isTerminalStatus(data.status)) {
                    await handleTerminalJob(data);
                } else {
                    jobStatusRef.current = data.status;
                    setJob(data);
                }
                return data;
            } catch (err: unknown) {
                if (activeJobIdRef.current !== id) {
                    return null;
                }
                const msg = getFriendlyErrorMessage(err, "Không thể kiểm tra tiến trình xử lý.");
                setError(msg);
                return null;
            }
        },
        [handleTerminalJob]
    );

    // 1. Subscribe to WebSocket /user/queue/ai-jobs AND /user/queue/ai-job-stream
    useEffect(() => {
        if (!jobId) {
            return;
        }

        const unsubscribeJobs = wsClient.subscribe("/user/queue/ai-jobs", (message) => {
            try {
                const payload = JSON.parse(message.body) as AiJobResponse;
                if (payload.jobId === jobId) {
                    if (isTerminalStatus(payload.status)) {
                        void handleTerminalJob(payload);
                    } else {
                        jobStatusRef.current = payload.status;
                        setJob(payload);
                    }
                }
            } catch {
                // Ignore parsing errors for malformed socket messages
            }
        });

        const unsubscribeStream = wsClient.subscribe("/user/queue/ai-job-stream", (message) => {
            try {
                const event = JSON.parse(message.body) as AiJobStreamEvent<TItem>;
                if (event.jobId !== jobId || activeJobIdRef.current !== jobId) {
                    return;
                }
                if (isTerminalStatus(jobStatusRef.current)) {
                    return;
                }

                switch (event.eventType) {
                    case "STAGE": {
                        if (typeof event.stageMessage === "string" && event.stageMessage.trim()) {
                            setStageMessage(event.stageMessage);
                        }
                        if (typeof event.completedCount === "number") {
                            setCompletedCount(event.completedCount);
                        }
                        if (typeof event.totalExpected === "number") {
                            setTotalExpected(event.totalExpected);
                        }
                        break;
                    }
                    case "TEXT_DELTA": {
                        if (typeof event.textDelta === "string" && event.textDelta.length > 0) {
                            setStreamedText((prev) => prev + event.textDelta);
                        }
                        break;
                    }
                    case "ITEM_READY": {
                        if (event.item !== undefined && event.item !== null) {
                            const nextItem = event.item;
                            setStreamedItems((prev) => [...prev, nextItem]);
                        }
                        if (typeof event.completedCount === "number") {
                            const nextCompleted = event.completedCount;
                            setCompletedCount((prev) => Math.max(prev, nextCompleted));
                        } else if (event.item !== undefined && event.item !== null) {
                            setCompletedCount((prev) => prev + 1);
                        }
                        if (typeof event.totalExpected === "number") {
                            setTotalExpected(event.totalExpected);
                        }
                        break;
                    }
                    case "RESET": {
                        setStreamedText("");
                        setStreamedItems([]);
                        setCompletedCount(0);
                        setStageMessage(
                            typeof event.stageMessage === "string" && event.stageMessage.trim()
                                ? event.stageMessage
                                : "Đang rà soát và hoàn thiện lại cấu trúc..."
                        );
                        if (typeof event.totalExpected === "number") {
                            setTotalExpected(event.totalExpected);
                        }
                        break;
                    }
                    default:
                        break;
                }
            } catch {
                // Ignore parsing errors for malformed stream messages
            }
        });

        return () => {
            unsubscribeJobs();
            unsubscribeStream();
        };
    }, [jobId, handleTerminalJob]);

    // 2. Fallback polling every 2 seconds until terminal
    useEffect(() => {
        if (!jobId) {
            return;
        }

        let isMounted = true;
        void fetchJobStatus(jobId);

        const interval = setInterval(async () => {
            if (!isMounted || activeJobIdRef.current !== jobId) {
                clearInterval(interval);
                return;
            }
            if (isTerminalStatus(jobStatusRef.current)) {
                clearInterval(interval);
                return;
            }
            const updated = await fetchJobStatus(jobId);
            if (updated && isTerminalStatus(updated.status)) {
                clearInterval(interval);
            }
        }, 2000);

        return () => {
            isMounted = false;
            clearInterval(interval);
        };
    }, [jobId, fetchJobStatus]);

    const startJob = useCallback(
        (id: string) => {
            activeJobIdRef.current = id;
            jobStatusRef.current = null;
            terminalHandledForJobRef.current = null;
            setJobId(id);
            setJob(null);
            setError(null);
            clearStreamState();
        },
        [clearStreamState]
    );

    const cancel = useCallback(async () => {
        const currentId = activeJobIdRef.current;
        if (!currentId) return;
        try {
            await aiService.cancelJob(currentId);
            if (activeJobIdRef.current !== currentId) {
                return;
            }
            terminalHandledForJobRef.current = currentId;
            jobStatusRef.current = "CANCELLED";
            setJob((prev) =>
                prev
                    ? { ...prev, status: "CANCELLED" }
                    : {
                          jobId: currentId,
                          type: "SUMMARY",
                          status: "CANCELLED",
                          resultType: null,
                          resultId: null,
                          errorCode: null,
                          errorMessage: null,
                          attempts: 0,
                          createdAt: new Date().toISOString(),
                          finishedAt: new Date().toISOString()
                      }
            );
            clearStreamState();
        } catch (err: unknown) {
            const msg = getFriendlyErrorMessage(err, "Không thể hủy yêu cầu.");
            setError(msg);
        }
    }, [clearStreamState]);

    const reset = useCallback(() => {
        activeJobIdRef.current = null;
        jobStatusRef.current = null;
        terminalHandledForJobRef.current = null;
        setJobId(null);
        setJob(null);
        setError(null);
        clearStreamState();
    }, [clearStreamState]);

    const status = job?.status ?? null;
    const isLoading = !!jobId && (status === "PENDING" || status === "RUNNING" || status === null);
    const isCompleted = status === "SUCCEEDED";
    const isFailed = status === "FAILED";
    const isCancelled = status === "CANCELLED";

    let progressText = "";
    if (isLoading) {
        if (stageMessage) {
            progressText = stageMessage;
        } else if (status === "PENDING") {
            progressText = "AI đang xử lý, vui lòng đợi một lát...";
        } else {
            progressText = "AI đang xử lý nội dung...";
        }
    } else if (status === "SUCCEEDED") {
        progressText = "Xử lý thành công!";
    } else if (status === "FAILED") {
        progressText = error || "AI không thể hoàn thành yêu cầu lúc này. Vui lòng thử lại.";
    } else if (status === "CANCELLED") {
        progressText = "Đã hủy yêu cầu.";
    }

    return {
        jobId,
        job,
        status,
        isLoading,
        isCompleted,
        isFailed,
        isCancelled,
        error,
        progressText,
        stageMessage,
        streamedText,
        streamedItems,
        completedCount,
        totalExpected,
        startJob,
        cancel,
        reset
    };
}

export default useAiJob;
