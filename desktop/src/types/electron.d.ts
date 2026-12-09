export interface SavedAccountUser {
    id: number;
    email: string;
    fullName: string;
    role: "STUDENT" | "TEACHER" | "ADMIN";
    avatarUrl: string | null;
}

export interface SavedAccountProfile {
    user: SavedAccountUser;
    savedAt: string;
}

export interface SavedAccountTokens {
    accessToken: string;
    refreshToken: string;
}

export interface SavedAccountPayload extends SavedAccountTokens {
    user: SavedAccountUser;
}

export interface ISavedAccountsAPI {
    isAvailable: () => Promise<boolean>;
    list: () => Promise<SavedAccountProfile[]>;
    save: (payload: SavedAccountPayload) => Promise<boolean>;
    updateTokens: (userId: number, accessToken: string, refreshToken: string) => Promise<boolean>;
    getTokens: (userId: number) => Promise<SavedAccountTokens | null>;
    remove: (userId: number) => Promise<boolean>;
}

export interface IElectronAPI {
    platform: string;
    getPlatform: () => Promise<string>;
    getAppVersion: () => Promise<string>;
    openExternal: (url: string) => Promise<boolean>;
    openExternalUrl?: (url: string) => Promise<boolean>;
    savedAccounts?: ISavedAccountsAPI;
}

declare global {
    interface Window {
        electronAPI?: IElectronAPI;
    }
}
