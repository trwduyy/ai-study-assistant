import type {
    ISavedAccountsAPI,
    SavedAccountPayload,
    SavedAccountProfile,
    SavedAccountTokens
} from "../types/electron";
import type { User } from "../types";

/**
 * Saved-accounts vault.
 * Primary path: Electron safeStorage via IPC (window.electronAPI.savedAccounts).
 * Fallback (browser-only Vite dev mode): plain localStorage. NOT encrypted - dev convenience only.
 */
const FALLBACK_KEY = "asa_saved_accounts";

type FallbackVault = Record<string, SavedAccountPayload & { savedAt: string }>;

function electronVault(): ISavedAccountsAPI | undefined {
    return window.electronAPI?.savedAccounts;
}

function readFallback(): FallbackVault {
    try {
        const raw = localStorage.getItem(FALLBACK_KEY);
        const parsed: unknown = raw ? JSON.parse(raw) : {};
        return parsed && typeof parsed === "object" ? (parsed as FallbackVault) : {};
    } catch {
        return {};
    }
}

function writeFallback(vault: FallbackVault): void {
    localStorage.setItem(FALLBACK_KEY, JSON.stringify(vault));
}

export function toSavedUser(user: User): SavedAccountPayload["user"] {
    return {
        id: user.id,
        email: user.email,
        fullName: user.fullName,
        role: user.role,
        avatarUrl: user.avatarUrl ?? null
    };
}

export const savedAccountsService = {
    async isAvailable(): Promise<boolean> {
        const vault = electronVault();
        if (vault) {
            try {
                return await vault.isAvailable();
            } catch {
                return false;
            }
        }
        return true;
    },

    async list(): Promise<SavedAccountProfile[]> {
        const vault = electronVault();
        if (vault) {
            try {
                return await vault.list();
            } catch {
                return [];
            }
        }
        return Object.values(readFallback())
            .map((entry) => ({ user: entry.user, savedAt: entry.savedAt }))
            .sort((a, b) => b.savedAt.localeCompare(a.savedAt));
    },

    /** Throws when the secure vault is unavailable in Electron. */
    async save(payload: SavedAccountPayload): Promise<void> {
        const vault = electronVault();
        if (vault) {
            await vault.save(payload);
            return;
        }
        const all = readFallback();
        all[String(payload.user.id)] = { ...payload, savedAt: new Date().toISOString() };
        writeFallback(all);
    },

    /** Updates tokens only if the account is already saved. Never throws. */
    async updateTokens(userId: number, accessToken: string, refreshToken: string): Promise<boolean> {
        try {
            const vault = electronVault();
            if (vault) {
                return await vault.updateTokens(userId, accessToken, refreshToken);
            }
            const all = readFallback();
            const entry = all[String(userId)];
            if (!entry) {
                return false;
            }
            entry.accessToken = accessToken;
            entry.refreshToken = refreshToken;
            writeFallback(all);
            return true;
        } catch {
            return false;
        }
    },

    async getTokens(userId: number): Promise<SavedAccountTokens | null> {
        const vault = electronVault();
        if (vault) {
            try {
                return await vault.getTokens(userId);
            } catch {
                return null;
            }
        }
        const entry = readFallback()[String(userId)];
        return entry ? { accessToken: entry.accessToken, refreshToken: entry.refreshToken } : null;
    },

    async remove(userId: number): Promise<void> {
        const vault = electronVault();
        if (vault) {
            await vault.remove(userId);
            return;
        }
        const all = readFallback();
        delete all[String(userId)];
        writeFallback(all);
    },

    async has(userId: number): Promise<boolean> {
        return (await savedAccountsService.list()).some((entry) => entry.user.id === userId);
    }
};

export default savedAccountsService;
