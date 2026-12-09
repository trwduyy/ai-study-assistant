import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import axios from "axios";
import authService from "../services/authService";
import tokenStorage from "../services/tokenStorage";
import wsClient from "../services/wsClient";
import savedAccountsService, { toSavedUser } from "../services/savedAccountsService";
import { AuthResponse, LoginRequest, RegisterRequest, User } from "../types";

export type SavedSessionFailure = "EXPIRED" | "LOCKED" | "NETWORK" | "MISSING" | "UNKNOWN";

export class SavedSessionError extends Error {
    public readonly reason: SavedSessionFailure;

    constructor(reason: SavedSessionFailure, message: string) {
        super(message);
        this.name = "SavedSessionError";
        this.reason = reason;
    }
}

export interface LoginOptions {
    remember?: boolean;
}

function classifySavedSessionError(error: unknown): SavedSessionError {
    if (axios.isAxiosError(error)) {
        const status = error.response?.status;
        if (!error.response) {
            return new SavedSessionError(
                "NETWORK",
                "Không thể kết nối đến máy chủ. Vui lòng kiểm tra mạng và thử lại."
            );
        }
        if (status === 403) {
            return new SavedSessionError(
                "LOCKED",
                "Tài khoản đã bị khóa hoặc vô hiệu hóa. Vui lòng liên hệ quản trị viên."
            );
        }
        if (status === 401 || status === 400) {
            return new SavedSessionError(
                "EXPIRED",
                "Phiên đã hết hạn, vui lòng nhập lại mật khẩu."
            );
        }
    }
    return new SavedSessionError("UNKNOWN", "Không thể đăng nhập nhanh. Vui lòng thử lại.");
}

interface AuthContextValue {
    user: User | null;
    accessToken: string | null;
    isAuthenticated: boolean;
    isLoading: boolean;
    login: (data: LoginRequest, options?: LoginOptions) => Promise<void>;
    loginWithSavedAccount: (userId: number) => Promise<User>;
    removeSavedAccount: (userId: number) => Promise<void>;
    register: (data: RegisterRequest) => Promise<void>;
    logout: () => Promise<void>;
    updateUser: (user: User) => void;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

function saveSession(session: AuthResponse): void {
    tokenStorage.setSession(session.accessToken, session.refreshToken, session.user);
}

export const AuthProvider: React.FC<React.PropsWithChildren> = ({ children }) => {
    const [user, setUser] = useState<User | null>(() => tokenStorage.getUser());
    const [accessToken, setAccessToken] = useState<string | null>(() => tokenStorage.getAccessToken());
    const [isLoading, setIsLoading] = useState(true);

    useEffect(() => tokenStorage.subscribe(() => {
        setAccessToken(tokenStorage.getAccessToken());
        setUser(tokenStorage.getUser());
    }), []);

    useEffect(() => {
        const restoreSession = async (): Promise<void> => {
            if (!tokenStorage.getAccessToken()) {
                setIsLoading(false);
                return;
            }
            try {
                tokenStorage.setUser(await authService.getCurrentUser());
            } catch {
                tokenStorage.clear();
            } finally {
                setIsLoading(false);
            }
        };
        void restoreSession();
    }, []);

    const login = useCallback(async (data: LoginRequest, options?: LoginOptions): Promise<void> => {
        const session = await authService.login(data);
        if (options?.remember) {
            // Throws if the secure vault is unavailable, before the session becomes active.
            await savedAccountsService.save({
                user: toSavedUser(session.user),
                accessToken: session.accessToken,
                refreshToken: session.refreshToken
            });
        } else {
            // Keep an already-saved account in sync with this newer refresh token.
            await savedAccountsService.updateTokens(
                session.user.id,
                session.accessToken,
                session.refreshToken
            );
        }
        saveSession(session);
    }, []);

    const loginWithSavedAccount = useCallback(async (userId: number): Promise<User> => {
        const saved = await savedAccountsService.getTokens(userId);
        if (!saved) {
            throw new SavedSessionError("MISSING", "Không tìm thấy tài khoản đã lưu.");
        }

        // Disconnect STOMP cleanly before touching the session.
        wsClient.disconnect();
        tokenStorage.clear();

        let tokens;
        try {
            tokens = await authService.refresh(saved.refreshToken);
        } catch (error: unknown) {
            throw classifySavedSessionError(error);
        }

        // The old refresh token is revoked now: persist the rotated pair immediately.
        await savedAccountsService.updateTokens(userId, tokens.accessToken, tokens.refreshToken);
        tokenStorage.setTokens(tokens.accessToken, tokens.refreshToken);

        try {
            const freshUser = await authService.getCurrentUser();
            await savedAccountsService.save({
                user: toSavedUser(freshUser),
                accessToken: tokens.accessToken,
                refreshToken: tokens.refreshToken
            });
            tokenStorage.setSession(tokens.accessToken, tokens.refreshToken, freshUser);
            wsClient.connect();
            return freshUser;
        } catch (error: unknown) {
            tokenStorage.clear();
            throw error instanceof SavedSessionError ? error : classifySavedSessionError(error);
        }
    }, []);

    const removeSavedAccount = useCallback(async (userId: number): Promise<void> => {
        const saved = await savedAccountsService.getTokens(userId);
        if (saved) {
            try {
                await authService.logout(saved.refreshToken); // revoke server-side
            } catch {
                // Already expired/revoked or offline: still remove locally.
            }
        }
        await savedAccountsService.remove(userId);
    }, []);

    const register = useCallback(async (data: RegisterRequest): Promise<void> => {
        await authService.register(data);
        await login({ email: data.email, password: data.password });
    }, [login]);

    const logout = useCallback(async (): Promise<void> => {
        const refreshToken = tokenStorage.getRefreshToken();
        const activeUserId = tokenStorage.getUser()?.id;
        wsClient.disconnect();
        try {
            const isSaved =
                activeUserId !== undefined && (await savedAccountsService.has(activeUserId));
            // Saved accounts keep their refresh token valid for one-click re-entry;
            // it is only revoked via "Xóa khỏi danh sách".
            if (refreshToken && !isSaved) {
                await authService.logout(refreshToken);
            }
        } catch {
            // The local session must always be cleared, including offline logout.
        } finally {
            tokenStorage.clear();
        }
    }, []);

    const updateUser = useCallback((updatedUser: User): void => {
        tokenStorage.setUser(updatedUser);
    }, []);

    const value = useMemo<AuthContextValue>(() => ({
        user,
        accessToken,
        isAuthenticated: Boolean(accessToken && user),
        isLoading,
        login,
        loginWithSavedAccount,
        removeSavedAccount,
        register,
        logout,
        updateUser
    }), [accessToken, isLoading, login, loginWithSavedAccount, removeSavedAccount, logout, register, user, updateUser]);

    return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};

export function useAuth(): AuthContextValue {
    const context = useContext(AuthContext);
    if (!context) {
        throw new Error("useAuth phải được sử dụng bên trong AuthProvider.");
    }
    return context;
}

export default AuthContext;
