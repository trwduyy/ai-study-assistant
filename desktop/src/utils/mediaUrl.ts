const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || "http://localhost:8080/api/v1";

function getBackendOrigin(): string {
    try {
        return new URL(API_BASE_URL).origin;
    } catch {
        return "http://localhost:8080";
    }
}

/**
 * Resolves stored relative backend media paths (e.g. `/api/v1/uploads/images/...`)
 * against the configured API origin so `<img>` renders reliably in Electron and browser builds.
 */
export function resolveMediaUrl(url?: string | null): string | undefined {
    if (!url) {
        return undefined;
    }
    const trimmed = url.trim();
    if (!trimmed) {
        return undefined;
    }
    if (
        trimmed.startsWith("http://") ||
        trimmed.startsWith("https://") ||
        trimmed.startsWith("blob:") ||
        trimmed.startsWith("data:")
    ) {
        return trimmed;
    }
    if (trimmed.startsWith("/")) {
        return `${getBackendOrigin()}${trimmed}`;
    }
    return `${getBackendOrigin()}/${trimmed}`;
}
