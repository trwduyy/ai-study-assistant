import axios, {
    AxiosError,
    AxiosHeaders,
    AxiosRequestConfig,
    InternalAxiosRequestConfig
} from "axios";
import { ApiResponse, TokenRefreshResponse } from "../types";
import { extractFriendlyErrorMessage } from "../utils/errorMessages";
import tokenStorage from "./tokenStorage";
import savedAccountsService from "./savedAccountsService";

export { extractFriendlyErrorMessage };

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || "http://localhost:8080/api/v1";

interface RetryableRequestConfig extends InternalAxiosRequestConfig {
    _retry?: boolean;
}

interface FailedQueueItem {
    resolve: (token: string) => void;
    reject: (error: Error) => void;
}

export const apiClient = axios.create({
    baseURL: API_BASE_URL,
    timeout: 30000,
    headers: {
        "Content-Type": "application/json"
    }
});

let isRefreshing = false;
let failedQueue: FailedQueueItem[] = [];

function processQueue(error: Error | null, newAccessToken: string | null): void {
    failedQueue.forEach((item) => {
        if (error) {
            item.reject(error);
        } else if (newAccessToken) {
            item.resolve(newAccessToken);
        } else {
            item.reject(new Error("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."));
        }
    });
    failedQueue = [];
}

function redirectToLogin(): void {
    const currentHash = window.location.hash;
    if (!currentHash.startsWith("#/login") && !currentHash.startsWith("#/register")) {
        window.location.hash = "#/login";
    }
}

export class ApiRequestError extends Error {
    public readonly status?: number;
    public readonly code?: string;

    constructor(message: string, status?: number, code?: string) {
        super(message);
        this.name = "ApiRequestError";
        this.status = status;
        this.code = code;
    }
}

export function buildApiRequestError(error: unknown): ApiRequestError {
    const message = extractFriendlyErrorMessage(error);
    if (axios.isAxiosError<ApiResponse<null>>(error)) {
        return new ApiRequestError(
            message,
            error.response?.status,
            error.response?.data?.error?.code
        );
    }
    return new ApiRequestError(message);
}

export function withIdempotencyKey(config: AxiosRequestConfig = {}): AxiosRequestConfig {
    const headers = AxiosHeaders.from(config.headers as Record<string, string> | undefined);
    if (!headers.has("Idempotency-Key")) {
        headers.set("Idempotency-Key", crypto.randomUUID());
    }
    return {
        ...config,
        headers
    };
}

export function createIdempotencyHeaders(): Record<string, string> {
    return {
        "Idempotency-Key": crypto.randomUUID()
    };
}

// Request interceptor: Attach Bearer accessToken
apiClient.interceptors.request.use(
    (config: InternalAxiosRequestConfig) => {
        config.headers = AxiosHeaders.from(config.headers);
        if (config.data instanceof FormData) {
            config.headers.delete("Content-Type");
        }
        const accessToken = tokenStorage.getAccessToken();
        if (accessToken) {
            config.headers.set("Authorization", `Bearer ${accessToken}`);
        }
        return config;
    },
    (error: AxiosError) => Promise.reject(new Error(extractFriendlyErrorMessage(error)))
);

function isAuthEndpoint(url?: string): boolean {
    if (!url) {
        return false;
    }
    return (
        url.includes("/auth/login") ||
        url.includes("/auth/register") ||
        url.includes("/auth/refresh") ||
        url.includes("/auth/logout")
    );
}

// Response interceptor: Single-flight Auto-Refresh Token & normalized Vietnamese errors
apiClient.interceptors.response.use(
    (response) => response,
    async (error: AxiosError<ApiResponse<null>>) => {
        const originalRequest = error.config as RetryableRequestConfig | undefined;
        const status = error.response?.status;
        const errorCode = error.response?.data?.error?.code;

        const shouldAttemptRefresh =
            status === 401 &&
            originalRequest &&
            !originalRequest._retry &&
            !isAuthEndpoint(originalRequest.url) &&
            errorCode === "TOKEN_EXPIRED";

        if (shouldAttemptRefresh) {
            const refreshToken = tokenStorage.getRefreshToken();
            if (!refreshToken) {
                tokenStorage.clear();
                redirectToLogin();
                return Promise.reject(buildApiRequestError(error));
            }

            if (isRefreshing) {
                return new Promise<string>((resolve, reject) => {
                    failedQueue.push({ resolve, reject });
                }).then((newAccessToken) => {
                    originalRequest._retry = true;
                    originalRequest.headers = AxiosHeaders.from(originalRequest.headers);
                    originalRequest.headers.set("Authorization", `Bearer ${newAccessToken}`);
                    return apiClient(originalRequest);
                });
            }

            originalRequest._retry = true;
            isRefreshing = true;

            try {
                const refreshResponse = await axios.post<ApiResponse<TokenRefreshResponse>>(
                    `${API_BASE_URL}/auth/refresh`,
                    { refreshToken },
                    {
                        headers: {
                            "Content-Type": "application/json"
                        },
                        timeout: 15000
                    }
                );

                const tokenPayload = refreshResponse.data?.data;
                if (!tokenPayload?.accessToken || !tokenPayload?.refreshToken) {
                    throw new Error("Không nhận được phiên làm việc mới.");
                }

                const activeUserId = tokenStorage.getUser()?.id;
                tokenStorage.setTokens(tokenPayload.accessToken, tokenPayload.refreshToken);
                if (activeUserId !== undefined) {
                    // Keep the vault in sync with refresh-token rotation (no-op if not saved).
                    await savedAccountsService.updateTokens(
                        activeUserId,
                        tokenPayload.accessToken,
                        tokenPayload.refreshToken
                    );
                }
                processQueue(null, tokenPayload.accessToken);

                originalRequest.headers = AxiosHeaders.from(originalRequest.headers);
                originalRequest.headers.set("Authorization", `Bearer ${tokenPayload.accessToken}`);
                return apiClient(originalRequest);
            } catch {
                const sessionExpiredError = new Error(
                    "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                );
                processQueue(sessionExpiredError, null);
                tokenStorage.clear();
                redirectToLogin();
                return Promise.reject(sessionExpiredError);
            } finally {
                isRefreshing = false;
            }
        }

        if (status === 401 && !isAuthEndpoint(originalRequest?.url)) {
            tokenStorage.clear();
            redirectToLogin();
        }

        return Promise.reject(buildApiRequestError(error));
    }
);

export default apiClient;
