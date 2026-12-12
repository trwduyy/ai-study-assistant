import React, { FormEvent, useCallback, useEffect, useState } from "react";
import { LockKeyhole, Mail, Trash2 } from "lucide-react";
import studyNestLogo from "../assets/studynest-logo.png";
import { Navigate, useLocation, useNavigate } from "react-router-dom";
import { SavedSessionError, useAuth } from "../contexts/AuthContext";
import { extractFriendlyErrorMessage } from "../services/apiClient";
import savedAccountsService from "../services/savedAccountsService";
import tokenStorage from "../services/tokenStorage";
import type { SavedAccountProfile } from "../types/electron";
import { Button } from "../components/ui/button";
import { Input } from "../components/ui/input";
import { Avatar, AvatarFallback, AvatarImage } from "../components/ui/avatar";
import { ErrorBanner } from "../components/common/ErrorBanner";
import { getRoleLabel } from "../utils/displayLabels";

interface LocationState {
    from?: { pathname?: string };
    notice?: string;
}

function homePathForRole(role: string | undefined): string {
    return role === "ADMIN" ? "/admin/users" : "/dashboard";
}

function getInitials(fullName: string, email: string): string {
    const parts = fullName.trim().split(/\s+/).filter(Boolean);
    if (parts.length === 0) {
        return email.slice(0, 1).toUpperCase();
    }
    const last = parts[parts.length - 1];
    const first = parts.length > 1 ? parts[0] : "";
    return `${first.slice(0, 1)}${last.slice(0, 1)}`.toUpperCase();
}

const LoginPage: React.FC = () => {
    const { login, loginWithSavedAccount, removeSavedAccount, isAuthenticated, user } = useAuth();
    const navigate = useNavigate();
    const location = useLocation();
    const [email, setEmail] = useState("");
    const [password, setPassword] = useState("");
    const [rememberAccount, setRememberAccount] = useState(false);
    const [vaultAvailable, setVaultAvailable] = useState(true);
    const [savedAccounts, setSavedAccounts] = useState<SavedAccountProfile[]>([]);
    const [switchingId, setSwitchingId] = useState<number | null>(null);
    const [error, setError] = useState<string | null>(null);
    const [isSubmitting, setIsSubmitting] = useState(false);

    const reloadSavedAccounts = useCallback(async (): Promise<void> => {
        setSavedAccounts(await savedAccountsService.list());
    }, []);

    useEffect(() => {
        void reloadSavedAccounts();
        void savedAccountsService.isAvailable().then(setVaultAvailable);
    }, [reloadSavedAccounts]);

    if (isAuthenticated) {
        return <Navigate to={homePathForRole(user?.role)} replace />;
    }

    const busy = isSubmitting || switchingId !== null;

    const handleSubmit = async (event: FormEvent<HTMLFormElement>): Promise<void> => {
        event.preventDefault();
        setError(null);
        try {
            setIsSubmitting(true);
            await login(
                { email: email.trim(), password },
                { remember: rememberAccount && vaultAvailable }
            );
            const state = location.state as LocationState | null;
            navigate(state?.from?.pathname ?? homePathForRole(tokenStorage.getUser()?.role), {
                replace: true
            });
        } catch (requestError: unknown) {
            setError(extractFriendlyErrorMessage(requestError));
        } finally {
            setIsSubmitting(false);
        }
    };

    const handleSelectAccount = async (account: SavedAccountProfile): Promise<void> => {
        if (busy) {
            return;
        }
        setError(null);
        setSwitchingId(account.user.id);
        try {
            const freshUser = await loginWithSavedAccount(account.user.id);
            navigate(homePathForRole(freshUser.role), { replace: true });
        } catch (switchError: unknown) {
            if (switchError instanceof SavedSessionError) {
                setError(switchError.message);
                if (switchError.reason !== "NETWORK") {
                    setEmail(account.user.email);
                    setPassword("");
                }
            } else {
                setError(extractFriendlyErrorMessage(switchError));
            }
            void reloadSavedAccounts();
        } finally {
            setSwitchingId(null);
        }
    };

    const handleRemoveAccount = async (account: SavedAccountProfile): Promise<void> => {
        if (busy) {
            return;
        }
        const confirmed = window.confirm(
            `Xóa "${account.user.fullName || account.user.email}" khỏi danh sách? Phiên đăng nhập đã lưu sẽ bị thu hồi.`
        );
        if (!confirmed) {
            return;
        }
        try {
            await removeSavedAccount(account.user.id);
        } catch {
            setError("Không thể xóa tài khoản khỏi danh sách. Vui lòng thử lại.");
        }
        await reloadSavedAccounts();
    };

    const locationState = location.state as LocationState | null;
    const noticeMessage = locationState?.notice ?? null;

    return (
        <main className="flex min-h-screen items-center justify-center bg-background px-4 py-8">
            <section className="w-full max-w-md rounded-xl border border-border bg-surface p-7 shadow-elevated">
                <div className="mb-7 text-center"><div className="mx-auto mb-3 flex h-20 w-20 items-center justify-center rounded-2xl bg-white ring-1 ring-slate-200/80 p-1.5 shadow-sm overflow-hidden"><img src={studyNestLogo} alt="StudyNest" className="h-full w-full object-contain" /></div><h1 className="text-2xl font-bold text-foreground">Chào mừng trở lại</h1><p className="mt-1 text-sm text-muted-foreground">Đăng nhập StudyNest để tiếp tục học tập và giảng dạy.</p></div>
                {noticeMessage && (
                    <div className="mb-4 rounded-lg border border-amber-200 bg-amber-50 px-3.5 py-2.5 text-xs text-amber-800">
                        {noticeMessage}
                    </div>
                )}
                {error && <div className="mb-4"><ErrorBanner message={error} /></div>}
                {savedAccounts.length > 0 && (
                    <div className="mb-6">
                        <h2 className="mb-2 text-sm font-semibold text-foreground">Tài khoản đã lưu</h2>
                        <ul className="space-y-2">
                            {savedAccounts.map((account) => {
                                const isSwitching = switchingId === account.user.id;
                                return (
                                    <li key={account.user.id} className="flex items-center gap-2">
                                        <button
                                            type="button"
                                            disabled={busy}
                                            onClick={() => void handleSelectAccount(account)}
                                            className="flex min-w-0 flex-1 items-center gap-3 rounded-lg border border-border bg-background p-3 text-left transition-colors hover:border-primary disabled:cursor-not-allowed disabled:opacity-60"
                                        >
                                            <Avatar className="h-10 w-10 shrink-0">
                                                <AvatarImage src={account.user.avatarUrl ?? undefined} alt="" />
                                                <AvatarFallback className="bg-primary text-white">
                                                    {getInitials(account.user.fullName, account.user.email)}
                                                </AvatarFallback>
                                            </Avatar>
                                            <span className="min-w-0 flex-1">
                                                <span className="block truncate text-sm font-medium text-foreground">{account.user.fullName || account.user.email}</span>
                                                <span className="block truncate text-xs text-muted-foreground">{isSwitching ? "Đang đăng nhập..." : account.user.email}</span>
                                            </span>
                                            <span className="shrink-0 rounded-full bg-primary/10 px-2 py-0.5 text-xs font-medium text-primary">
                                                {getRoleLabel(account.user.role)}
                                            </span>
                                        </button>
                                        <button
                                            type="button"
                                            disabled={busy}
                                            onClick={() => void handleRemoveAccount(account)}
                                            title="Xóa khỏi danh sách"
                                            aria-label="Xóa khỏi danh sách"
                                            className="shrink-0 rounded-md p-2 text-muted-foreground transition-colors hover:text-red-600 disabled:opacity-60"
                                        >
                                            <Trash2 className="h-4 w-4 shrink-0" />
                                        </button>
                                    </li>
                                );
                            })}
                        </ul>
                        <div className="my-5 flex items-center gap-3 text-xs text-muted-foreground"><span className="h-px flex-1 bg-border" /><span className="shrink-0">hoặc đăng nhập bằng mật khẩu</span><span className="h-px flex-1 bg-border" /></div>
                    </div>
                )}
                <form onSubmit={handleSubmit} className="space-y-4">
                    <label className="block"><span className="mb-1.5 block text-sm font-medium text-foreground">Email</span><div className="relative"><Mail className="pointer-events-none absolute left-3 top-3 h-4 w-4 text-muted-foreground" /><Input className="pl-9" type="email" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} placeholder="ten.ban@actvn.edu.vn" required /></div></label>
                    <label className="block"><span className="mb-1.5 block text-sm font-medium text-foreground">Mật khẩu</span><div className="relative"><LockKeyhole className="pointer-events-none absolute left-3 top-3 h-4 w-4 text-muted-foreground" /><Input className="pl-9" type="password" autoComplete="current-password" value={password} onChange={(event) => setPassword(event.target.value)} placeholder="Nhập mật khẩu" required /></div></label>
                    <label className="flex items-center gap-2 text-sm text-foreground">
                        <input
                            type="checkbox"
                            checked={rememberAccount && vaultAvailable}
                            disabled={!vaultAvailable}
                            onChange={(event) => setRememberAccount(event.target.checked)}
                            className="h-4 w-4 shrink-0 rounded border-slate-300"
                        />
                        Lưu tài khoản để đăng nhập nhanh
                    </label>
                    {!vaultAvailable && (
                        <p className="text-xs text-muted-foreground">Thiết bị hiện không hỗ trợ lưu tự động thông tin đăng nhập.</p>
                    )}
                    <Button type="submit" className="w-full" isLoading={isSubmitting} disabled={busy}>Đăng nhập</Button>
                </form>
                <p className="mt-6 text-center text-xs text-muted-foreground">
                    Tài khoản do Quản trị viên cấp. Liên hệ Quản trị viên nếu bạn chưa có tài khoản.
                </p>
            </section>
        </main>
    );
};

export default LoginPage;
