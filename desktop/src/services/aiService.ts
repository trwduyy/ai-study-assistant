import apiClient, { API_BASE_URL, ApiRequestError, refreshSessionAccessToken } from "./apiClient";
import tokenStorage from "./tokenStorage";
import { getFriendlyErrorMessage } from "../utils/errorMessages";
import {
    AiChatAnswerResponse,
    AiChatDetail,
    AiChatSession,
    AiFeedbackResponse,
    AiJobAcceptedResponse,
    AiJobCancelResponse,
    AiJobResponse,
    AiSourceCitation,
    AiSummary,
    ApiResponse,
    CreateAiChatRequest,
    CreateAiFeedbackRequest,
    CreateExplanationRequest,
    CreateSummaryRequest,
    GenerateAiFlashcardsRequest,
    GenerateAiQuizRequest,
    PageMeta,
    SendAiChatMessageRequest
} from "../types";

export interface PaginatedAiChats {
    items: AiChatSession[];
    meta?: PageMeta | null;
}

export interface ChatDetailWithCursor {
    detail: AiChatDetail;
    nextCursor: string | null;
}

export interface AiChatStreamSourcesEvent {
    grounded: boolean;
    sources: AiSourceCitation[];
}

export interface AiChatStreamCallbacks {
    onSources?: (payload: AiChatStreamSourcesEvent) => void;
    onDelta?: (delta: string) => void;
    onDone?: (answer: AiChatAnswerResponse) => void;
}

export class AiStreamError extends ApiRequestError {
    public readonly fallbackEligible: boolean;

    constructor(message: string, fallbackEligible: boolean, status?: number, code?: string) {
        super(message, status, code);
        this.name = "AiStreamError";
        this.fallbackEligible = fallbackEligible;
    }
}

export function isAbortError(error: unknown): boolean {
    if (!error || typeof error !== "object") {
        return false;
    }
    return (error as { name?: string }).name === "AbortError";
}

export function shouldFallbackStreamError(error: unknown): boolean {
    if (isAbortError(error)) {
        return false;
    }
    if (error instanceof AiStreamError) {
        return error.fallbackEligible;
    }
    return true;
}

async function parseErrorResponse(response: Response): Promise<{ code?: string; message?: string }> {
    try {
        const text = await response.text();
        if (!text) {
            return {};
        }
        const parsed = JSON.parse(text) as ApiResponse<null>;
        return {
            code: parsed?.error?.code,
            message: parsed?.error?.message
        };
    } catch {
        return {};
    }
}

function redirectToLoginHash(): void {
    const currentHash = window.location.hash;
    if (!currentHash.startsWith("#/login") && !currentHash.startsWith("#/register")) {
        window.location.hash = "#/login";
    }
}

function dispatchSseEventBlock(
    rawBlock: string,
    callbacks: AiChatStreamCallbacks
): { doneResponse: AiChatAnswerResponse | null } {
    const lines = rawBlock.split("\n");
    let eventName = "message";
    const dataLines: string[] = [];

    for (const line of lines) {
        if (!line || line.startsWith(":")) {
            continue;
        }
        if (line.startsWith("event:")) {
            eventName = line.slice(6).trim();
            continue;
        }
        if (line.startsWith("data:")) {
            let payloadLine = line.slice(5);
            if (payloadLine.startsWith(" ")) {
                payloadLine = payloadLine.slice(1);
            }
            dataLines.push(payloadLine);
        }
    }

    if (dataLines.length === 0) {
        return { doneResponse: null };
    }

    const rawData = dataLines.join("\n").trim();
    if (!rawData || rawData === "[DONE]") {
        return { doneResponse: null };
    }

    const parsed = JSON.parse(rawData) as Record<string, unknown>;
    if (eventName === "sources") {
        callbacks.onSources?.({
            grounded: Boolean(parsed.grounded),
            sources: Array.isArray(parsed.sources) ? (parsed.sources as AiSourceCitation[]) : []
        });
        return { doneResponse: null };
    }
    if (eventName === "delta") {
        if (typeof parsed.text === "string" && parsed.text.length > 0) {
            callbacks.onDelta?.(parsed.text);
        }
        return { doneResponse: null };
    }
    if (eventName === "done") {
        const answer = parsed as unknown as AiChatAnswerResponse;
        callbacks.onDone?.(answer);
        return { doneResponse: answer };
    }
    if (eventName === "error") {
        const code = typeof parsed.code === "string" ? parsed.code : undefined;
        const status = typeof parsed.status === "number" ? parsed.status : undefined;
        const rawMsg = typeof parsed.message === "string" ? parsed.message : "Không nhận được phản hồi từ AI.";
        const nonFallbackCodes = new Set(["AI_QUOTA_EXCEEDED", "RATE_LIMITED", "VALIDATION_ERROR", "NOT_RESOURCE_OWNER"]);
        const fallbackEligible = !code || !nonFallbackCodes.has(code);
        throw new AiStreamError(
            getFriendlyErrorMessage({ message: rawMsg, code }, "Không nhận được phản hồi từ AI."),
            fallbackEligible,
            status,
            code
        );
    }
    return { doneResponse: null };
}

export const aiService = {
    // -------------------------------------------------------------
    // AI Jobs Polling & Cancellation
    // -------------------------------------------------------------
    async getJob(jobId: string): Promise<AiJobResponse> {
        const response = await apiClient.get<ApiResponse<AiJobResponse>>(`/ai/jobs/${jobId}`);
        return response.data.data;
    },

    async cancelJob(jobId: string): Promise<AiJobCancelResponse> {
        const response = await apiClient.delete<ApiResponse<AiJobCancelResponse>>(`/ai/jobs/${jobId}`);
        return response.data.data;
    },

    // -------------------------------------------------------------
    // Summaries
    // -------------------------------------------------------------
    async requestSummary(data: CreateSummaryRequest): Promise<AiJobAcceptedResponse> {
        const response = await apiClient.post<ApiResponse<AiJobAcceptedResponse>>("/ai/summaries", data);
        return response.data.data;
    },

    async listMaterialSummaries(materialId: number): Promise<AiSummary[]> {
        const response = await apiClient.get<ApiResponse<AiSummary[]>>(`/materials/${materialId}/summaries`);
        return response.data.data;
    },

    async getSummary(id: number): Promise<AiSummary> {
        const response = await apiClient.get<ApiResponse<AiSummary>>(`/ai/summaries/${id}`);
        return response.data.data;
    },

    async deleteSummary(id: number): Promise<void> {
        await apiClient.delete<ApiResponse<null>>(`/ai/summaries/${id}`);
    },

    // -------------------------------------------------------------
    // Explanations
    // -------------------------------------------------------------
    async requestExplanation(data: CreateExplanationRequest): Promise<AiJobAcceptedResponse> {
        const response = await apiClient.post<ApiResponse<AiJobAcceptedResponse>>("/ai/explanations", data);
        return response.data.data;
    },

    // -------------------------------------------------------------
    // Quiz & Flashcard Generation requests
    // -------------------------------------------------------------
    async requestQuiz(data: GenerateAiQuizRequest): Promise<AiJobAcceptedResponse> {
        const response = await apiClient.post<ApiResponse<AiJobAcceptedResponse>>("/ai/quizzes", data);
        return response.data.data;
    },

    async requestFlashcards(data: GenerateAiFlashcardsRequest): Promise<AiJobAcceptedResponse> {
        const response = await apiClient.post<ApiResponse<AiJobAcceptedResponse>>("/ai/flashcards", data);
        return response.data.data;
    },

    // -------------------------------------------------------------
    // Grounded Q&A Chat Sessions & Messages
    // -------------------------------------------------------------
    async createChat(data: CreateAiChatRequest): Promise<AiChatSession> {
        const response = await apiClient.post<ApiResponse<AiChatSession>>("/ai/chats", data);
        return response.data.data;
    },

    async listChats(courseId?: number, page = 0, size = 20): Promise<PaginatedAiChats> {
        const params: Record<string, number> = { page, size };
        if (courseId) params.courseId = courseId;
        const response = await apiClient.get<ApiResponse<AiChatSession[]>>("/ai/chats", { params });
        return {
            items: response.data.data,
            meta: response.data.meta
        };
    },

    async getChatDetail(chatId: number, cursor?: number, limit = 30): Promise<ChatDetailWithCursor> {
        const params: Record<string, number> = { limit };
        if (cursor) params.cursor = cursor;
        const response = await apiClient.get<ApiResponse<AiChatDetail>>(`/ai/chats/${chatId}`, { params });
        return {
            detail: response.data.data,
            nextCursor: response.data.meta?.nextCursor ?? null
        };
    },

    async deleteChat(chatId: number): Promise<void> {
        await apiClient.delete<ApiResponse<null>>(`/ai/chats/${chatId}`);
    },

    async sendMessage(chatId: number, data: SendAiChatMessageRequest): Promise<AiChatAnswerResponse> {
        const response = await apiClient.post<ApiResponse<AiChatAnswerResponse>>(
            `/ai/chats/${chatId}/messages`,
            data
        );
        return response.data.data;
    },

    async streamMessage(
        chatId: number,
        data: SendAiChatMessageRequest,
        callbacks: AiChatStreamCallbacks,
        signal?: AbortSignal
    ): Promise<AiChatAnswerResponse> {
        const executeFetch = async (token: string | null): Promise<Response> => {
            const headers: Record<string, string> = {
                "Content-Type": "application/json",
                "Accept": "text/event-stream"
            };
            if (token) {
                headers.Authorization = `Bearer ${token}`;
            }
            return fetch(`${API_BASE_URL}/ai/chats/${chatId}/messages/stream`, {
                method: "POST",
                headers,
                body: JSON.stringify(data),
                signal
            });
        };

        let response: Response;
        try {
            response = await executeFetch(tokenStorage.getAccessToken());
        } catch (err) {
            if (isAbortError(err)) {
                throw err;
            }
            throw new AiStreamError("Không thể kết nối luồng phản hồi AI.", true);
        }

        if (response.status === 401) {
            const errInfo = await parseErrorResponse(response);
            if (errInfo.code === "TOKEN_EXPIRED" && tokenStorage.getRefreshToken()) {
                const newToken = await refreshSessionAccessToken();
                try {
                    response = await executeFetch(newToken);
                } catch (err) {
                    if (isAbortError(err)) {
                        throw err;
                    }
                    throw new AiStreamError("Không thể kết nối luồng phản hồi AI.", true);
                }
            } else {
                tokenStorage.clear();
                redirectToLoginHash();
                throw new AiStreamError("Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.", false, 401, errInfo.code);
            }
        }

        if (!response.ok) {
            const errInfo = await parseErrorResponse(response);
            if (response.status === 401) {
                tokenStorage.clear();
                redirectToLoginHash();
                throw new AiStreamError("Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.", false, 401, errInfo.code);
            }
            const friendlyMsg = getFriendlyErrorMessage(
                { status: response.status, code: errInfo.code, message: errInfo.message },
                "Không nhận được phản hồi từ AI."
            );
            const isDomainClientError =
                response.status === 400 ||
                response.status === 403 ||
                response.status === 422 ||
                response.status === 429 ||
                (response.status === 404 && errInfo.code !== "ENDPOINT_NOT_FOUND");
            throw new AiStreamError(friendlyMsg, !isDomainClientError, response.status, errInfo.code);
        }

        const contentType = response.headers.get("content-type") || "";
        if (!response.body || !contentType.toLowerCase().includes("text/event-stream")) {
            throw new AiStreamError("Máy chủ không trả về luồng SSE hợp lệ.", true, response.status);
        }

        const reader = response.body.getReader();
        const decoder = new TextDecoder("utf-8");
        let buffer = "";
        let doneAnswer: AiChatAnswerResponse | null = null;

        try {
            while (true) {
                const { value, done } = await reader.read();
                if (done) {
                    break;
                }
                buffer += decoder.decode(value, { stream: true });
                buffer = buffer.replace(/\r\n/g, "\n").replace(/\r/g, "\n");

                let separatorIdx: number;
                while ((separatorIdx = buffer.indexOf("\n\n")) >= 0) {
                    const rawBlock = buffer.slice(0, separatorIdx);
                    buffer = buffer.slice(separatorIdx + 2);
                    const result = dispatchSseEventBlock(rawBlock, callbacks);
                    if (result.doneResponse) {
                        doneAnswer = result.doneResponse;
                    }
                }
            }

            buffer += decoder.decode();
            buffer = buffer.replace(/\r\n/g, "\n").replace(/\r/g, "\n");
            if (buffer.trim()) {
                const result = dispatchSseEventBlock(buffer, callbacks);
                if (result.doneResponse) {
                    doneAnswer = result.doneResponse;
                }
            }
        } catch (err) {
            if (isAbortError(err) || signal?.aborted) {
                throw err;
            }
            if (err instanceof AiStreamError) {
                throw err;
            }
            throw new AiStreamError("Luồng phản hồi AI bị gián đoạn.", true);
        } finally {
            try {
                await reader.cancel();
            } catch {
                // Ignore reader cleanup failures
            }
        }

        if (!doneAnswer) {
            throw new AiStreamError("Luồng phản hồi AI kết thúc trước khi hoàn tất.", true);
        }
        return doneAnswer;
    },

    // -------------------------------------------------------------
    // AI Feedback
    // -------------------------------------------------------------
    async submitFeedback(data: CreateAiFeedbackRequest): Promise<AiFeedbackResponse> {
        const response = await apiClient.post<ApiResponse<AiFeedbackResponse>>("/ai/feedback", data);
        return response.data.data;
    }
};

export default aiService;
