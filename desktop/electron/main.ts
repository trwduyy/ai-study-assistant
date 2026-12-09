import { app, BrowserWindow, shell, ipcMain, safeStorage } from "electron";
import path from "node:path";
import fs from "node:fs";
import { fileURLToPath } from "node:url";

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

let mainWindow: BrowserWindow | null = null;

const isDev = process.env.NODE_ENV === "development" || !app.isPackaged;

function isSafeHttpUrl(url: unknown): url is string {
    if (typeof url !== "string" || !url.trim()) {
        return false;
    }
    try {
        const parsed = new URL(url);
        return parsed.protocol === "http:" || parsed.protocol === "https:";
    } catch {
        return false;
    }
}

function resolvePreloadPath(): string {
    const candidateCjs = path.join(__dirname, "preload.cjs");
    if (fs.existsSync(candidateCjs)) {
        return candidateCjs;
    }
    return path.join(__dirname, "preload.js");
}

function createWindow(): void {
    mainWindow = new BrowserWindow({
        width: 1280,
        height: 800,
        minWidth: 1024,
        minHeight: 680,
        autoHideMenuBar: true,
        show: false,
        webPreferences: {
            preload: resolvePreloadPath(),
            contextIsolation: true,
            nodeIntegration: false,
            sandbox: true
        }
    });

    mainWindow.once("ready-to-show", () => {
        if (mainWindow) {
            mainWindow.show();
        }
    });

    // Security: Open target="_blank" and external http/https links in OS default browser
    mainWindow.webContents.setWindowOpenHandler(({ url }) => {
        if (isSafeHttpUrl(url)) {
            void shell.openExternal(url);
        }
        return { action: "deny" };
    });

    // Security: Prevent in-app navigation to external origins; open http/https externally
    mainWindow.webContents.on("will-navigate", (event, navigationUrl) => {
        try {
            const parsedUrl = new URL(navigationUrl);
            if (isDev && parsedUrl.host === "localhost:5173") {
                return;
            }
            if (!isDev && navigationUrl.startsWith("file://")) {
                return;
            }
        } catch {
            // Invalid URL format; block navigation
        }
        event.preventDefault();
        if (isSafeHttpUrl(navigationUrl)) {
            void shell.openExternal(navigationUrl);
        }
    });

    if (isDev) {
        void mainWindow.loadURL("http://localhost:5173");
        mainWindow.webContents.openDevTools();
    } else {
        const indexPath = path.join(__dirname, "../dist/index.html");
        void mainWindow.loadFile(indexPath);
    }

    mainWindow.on("closed", () => {
        mainWindow = null;
    });
}

// IPC Handlers
ipcMain.handle("electron:getPlatform", () => process.platform);
ipcMain.handle("electron:getAppVersion", () => app.getVersion());

async function handleOpenExternal(_event: Electron.IpcMainInvokeEvent, url: unknown): Promise<boolean> {
    if (isSafeHttpUrl(url)) {
        await shell.openExternal(url);
        return true;
    }
    return false;
}

ipcMain.handle("electron:openExternal", handleOpenExternal);
ipcMain.handle("electron:openExternalUrl", handleOpenExternal);

// ---------------------------------------------------------------------------
// Saved accounts vault (encrypted with Electron safeStorage / OS keychain)
// ---------------------------------------------------------------------------
interface SavedAccountUser {
    id: number;
    email: string;
    fullName: string;
    role: string;
    avatarUrl: string | null;
}

interface VaultEntry {
    user: SavedAccountUser;
    accessToken: string;
    refreshToken: string;
    savedAt: string;
}

type Vault = Record<string, VaultEntry>;

const VAULT_FILE_NAME = "saved-accounts.enc";
let vaultQueue: Promise<unknown> = Promise.resolve();

function vaultPath(): string {
    return path.join(app.getPath("userData"), VAULT_FILE_NAME);
}

function isEncryptionAvailable(): boolean {
    try {
        return safeStorage.isEncryptionAvailable();
    } catch {
        return false;
    }
}

function isNonEmptyString(value: unknown): value is string {
    return typeof value === "string" && value.length > 0;
}

function parseUser(value: unknown): SavedAccountUser | null {
    if (!value || typeof value !== "object") {
        return null;
    }
    const v = value as Record<string, unknown>;
    if (
        typeof v.id !== "number" ||
        !Number.isFinite(v.id) ||
        !isNonEmptyString(v.email) ||
        typeof v.fullName !== "string" ||
        !isNonEmptyString(v.role)
    ) {
        return null;
    }
    return {
        id: v.id,
        email: v.email,
        fullName: v.fullName,
        role: v.role,
        avatarUrl: typeof v.avatarUrl === "string" ? v.avatarUrl : null
    };
}

function readVault(): Vault {
    const file = vaultPath();
    if (!isEncryptionAvailable() || !fs.existsSync(file)) {
        return {};
    }
    try {
        const parsed: unknown = JSON.parse(safeStorage.decryptString(fs.readFileSync(file)));
        return parsed && typeof parsed === "object" ? (parsed as Vault) : {};
    } catch {
        // Corrupted or undecryptable (e.g. OS user changed): treat as empty.
        return {};
    }
}

function writeVault(vault: Vault): void {
    const file = vaultPath();
    const tmp = `${file}.tmp`;
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(tmp, safeStorage.encryptString(JSON.stringify(vault)));
    fs.renameSync(tmp, file);
}

// Serialize read-modify-write operations so concurrent IPC calls cannot clobber each other.
function withVault<T>(task: () => T): Promise<T> {
    const run = vaultQueue.then(task, task);
    vaultQueue = run.catch(() => undefined);
    return run;
}

function assertTrustedSender(event: Electron.IpcMainInvokeEvent): void {
    if (!mainWindow || event.sender !== mainWindow.webContents) {
        throw new Error("Untrusted IPC sender");
    }
}

function toProfile(entry: VaultEntry): { user: SavedAccountUser; savedAt: string } {
    return { user: entry.user, savedAt: entry.savedAt };
}

ipcMain.handle("savedAccounts:isAvailable", (event) => {
    assertTrustedSender(event);
    return isEncryptionAvailable();
});

ipcMain.handle("savedAccounts:list", (event) =>
    withVault(() => {
        assertTrustedSender(event);
        return Object.values(readVault())
            .map(toProfile)
            .sort((a, b) => b.savedAt.localeCompare(a.savedAt));
    })
);

ipcMain.handle("savedAccounts:save", (event, payload: unknown) =>
    withVault(() => {
        assertTrustedSender(event);
        if (!isEncryptionAvailable()) {
            throw new Error("ENCRYPTION_UNAVAILABLE");
        }
        const p = (payload ?? {}) as Record<string, unknown>;
        const user = parseUser(p.user);
        if (!user || !isNonEmptyString(p.accessToken) || !isNonEmptyString(p.refreshToken)) {
            throw new Error("INVALID_PAYLOAD");
        }
        const vault = readVault();
        vault[String(user.id)] = {
            user,
            accessToken: p.accessToken,
            refreshToken: p.refreshToken,
            savedAt: new Date().toISOString()
        };
        writeVault(vault);
        return true;
    })
);

ipcMain.handle(
    "savedAccounts:updateTokens",
    (event, userId: unknown, accessToken: unknown, refreshToken: unknown) =>
        withVault(() => {
            assertTrustedSender(event);
            if (typeof userId !== "number" || !isNonEmptyString(accessToken) || !isNonEmptyString(refreshToken)) {
                return false;
            }
            if (!isEncryptionAvailable()) {
                return false;
            }
            const vault = readVault();
            const entry = vault[String(userId)];
            if (!entry) {
                return false;
            }
            entry.accessToken = accessToken;
            entry.refreshToken = refreshToken;
            writeVault(vault);
            return true;
        })
);

ipcMain.handle("savedAccounts:getTokens", (event, userId: unknown) =>
    withVault(() => {
        assertTrustedSender(event);
        if (typeof userId !== "number") {
            return null;
        }
        const entry = readVault()[String(userId)];
        return entry ? { accessToken: entry.accessToken, refreshToken: entry.refreshToken } : null;
    })
);

ipcMain.handle("savedAccounts:remove", (event, userId: unknown) =>
    withVault(() => {
        assertTrustedSender(event);
        if (typeof userId !== "number") {
            return false;
        }
        const vault = readVault();
        if (!vault[String(userId)]) {
            return false;
        }
        delete vault[String(userId)];
        if (Object.keys(vault).length === 0) {
            fs.rmSync(vaultPath(), { force: true });
        } else if (isEncryptionAvailable()) {
            writeVault(vault);
        }
        return true;
    })
);

// Standard lifecycle for Windows, Linux, and macOS
app.whenReady().then(() => {
    createWindow();

    app.on("activate", () => {
        if (BrowserWindow.getAllWindows().length === 0) {
            createWindow();
        }
    });
});

app.on("window-all-closed", () => {
    if (process.platform !== "darwin") {
        app.quit();
    }
});
