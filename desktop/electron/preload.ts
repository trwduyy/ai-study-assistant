import { contextBridge, ipcRenderer } from "electron";

const electronAPI = {
    platform: process.platform,
    getPlatform: (): Promise<string> => ipcRenderer.invoke("electron:getPlatform"),
    getAppVersion: (): Promise<string> => ipcRenderer.invoke("electron:getAppVersion"),
    openExternal: (url: string): Promise<boolean> =>
        ipcRenderer.invoke("electron:openExternal", url),
    openExternalUrl: (url: string): Promise<boolean> =>
        ipcRenderer.invoke("electron:openExternalUrl", url),
    savedAccounts: {
        isAvailable: (): Promise<boolean> => ipcRenderer.invoke("savedAccounts:isAvailable"),
        list: (): Promise<unknown[]> => ipcRenderer.invoke("savedAccounts:list"),
        save: (payload: unknown): Promise<boolean> =>
            ipcRenderer.invoke("savedAccounts:save", payload),
        updateTokens: (
            userId: number,
            accessToken: string,
            refreshToken: string
        ): Promise<boolean> =>
            ipcRenderer.invoke("savedAccounts:updateTokens", userId, accessToken, refreshToken),
        getTokens: (userId: number): Promise<unknown> =>
            ipcRenderer.invoke("savedAccounts:getTokens", userId),
        remove: (userId: number): Promise<boolean> =>
            ipcRenderer.invoke("savedAccounts:remove", userId)
    }
};

contextBridge.exposeInMainWorld("electronAPI", electronAPI);
