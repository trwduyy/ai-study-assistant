import axios from "axios";
import { ApiResponse } from "../types";

const BUSINESS_ERROR_MESSAGES: Record<string, string> = {
    VERSION_CONFLICT: "Dữ liệu vừa được cập nhật ở nơi khác. Vui lòng tải lại trang rồi thử lại.",
    OPTIMISTIC_LOCK_CONFLICT: "Dữ liệu vừa được cập nhật ở nơi khác. Vui lòng tải lại trang rồi thử lại.",
    RATE_LIMITED: "Bạn thao tác quá nhanh. Vui lòng đợi một lát rồi thử lại.",
    TOO_MANY_REQUESTS: "Bạn thao tác quá nhanh. Vui lòng đợi một lát rồi thử lại.",
    AI_QUOTA_EXCEEDED: "Bạn đã dùng hết lượt AI trong ngày hôm nay. Vui lòng quay lại vào ngày mai.",
    QUOTA_EXCEEDED: "Bạn đã dùng hết hạn mức trong ngày hôm nay. Vui lòng quay lại vào ngày mai.",
    TOKEN_EXPIRED: "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.",
    INVALID_TOKEN: "Phiên đăng nhập không hợp lệ, vui lòng đăng nhập lại.",
    UNAUTHORIZED: "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.",
    INVALID_CREDENTIALS: "Email hoặc mật khẩu chưa chính xác. Vui lòng kiểm tra lại.",
    ACCOUNT_DISABLED: "Tài khoản của bạn hiện đang bị tạm khóa. Vui lòng liên hệ Quản trị viên.",
    ACCOUNT_LOCKED: "Tài khoản của bạn hiện đang bị khóa. Vui lòng liên hệ Quản trị viên.",
    FORBIDDEN: "Bạn không có quyền thực hiện thao tác này.",
    ACCESS_DENIED: "Bạn không có quyền truy cập nội dung này.",
    NOT_CLASS_MEMBER: "Người dùng không phải là thành viên của lớp học này.",
    ALREADY_CLASS_MEMBER: "Người dùng này đã là thành viên của lớp học.",
    CLASS_NOT_FOUND: "Không tìm thấy lớp học.",
    USER_NOT_FOUND: "Không tìm thấy tài khoản người dùng.",
    ASSIGNMENT_CLOSED: "Bài tập này đã đóng, bạn không thể nộp hoặc chỉnh sửa bài nữa.",
    SUBMISSION_CLOSED: "Đã quá thời hạn nộp bài tập này.",
    TEST_CLOSED: "Bài kiểm tra này đã kết thúc.",
    TEST_NOT_OPEN: "Bài kiểm tra này chưa đến giờ mở. Vui lòng quay lại sau.",
    TEST_ALREADY_SUBMITTED: "Bạn đã hoàn thành bài kiểm tra này trước đó.",
    CLASS_CLOSED: "Lớp học này đã đóng và không nhận thêm thành viên mới.",
    CLASS_ARCHIVED: "Lớp học này đã được lưu trữ nên không thể chỉnh sửa.",
    ALREADY_JOINED: "Bạn đã tham gia lớp học này rồi.",
    INVALID_JOIN_CODE: "Mã tham gia lớp không hợp lệ. Vui lòng kiểm tra lại.",
    DUPLICATE_EMAIL: "Địa chỉ email này đã được sử dụng. Vui lòng chọn email khác.",
    EMAIL_ALREADY_EXISTS: "Địa chỉ email này đã được sử dụng. Vui lòng chọn email khác.",
    DUPLICATE_ENTRY: "Dữ liệu này đã tồn tại trong hệ thống. Vui lòng kiểm tra lại.",
    FILE_TOO_LARGE: "Tệp tải lên vượt quá dung lượng cho phép. Vui lòng chọn tệp nhỏ hơn.",
    UNSUPPORTED_FILE_TYPE: "Định dạng tệp chưa được hỗ trợ. Vui lòng chọn tệp PDF, DOCX hoặc văn bản.",
    EXTRACTION_FAILED: "Không thể đọc nội dung tệp này. Vui lòng kiểm tra định dạng tệp và thử lại.",
    AI_SERVICE_UNAVAILABLE: "Trợ lý AI đang tạm bận. Vui lòng thử lại sau ít phút.",
    GOOGLE_AUTH_FAILED: "Không thể kết nối với tài khoản Google. Vui lòng thử lại.",
    GOOGLE_PERSONAL_ACCOUNT_NOT_ALLOWED: "Hệ thống hiện chỉ cho phép liên kết tài khoản email của trường.",
    GOOGLE_MEET_NOT_CONNECTED: "Bạn cần kết nối tài khoản Google để hệ thống tự động tạo link Google Meet.",
    GOOGLE_MEET_PERMISSION_REQUIRED: "Tài khoản Google chưa được cấp quyền tự động tạo Google Meet hoặc quyền đã hết hạn. Vui lòng cấp quyền lại hoặc dán link thủ công.",
    GOOGLE_API_ERROR: "Không thể kết nối tới dịch vụ lịch Google lúc này. Vui lòng thử lại hoặc dán link thủ công.",
    EXTERNAL_API_TIMEOUT: "Kết nối tới dịch vụ lịch Google bị quá thời gian chờ. Vui lòng thử lại sau.",
    RESOURCE_NOT_FOUND: "Không tìm thấy dữ liệu bạn yêu cầu. Có thể nội dung đã bị xóa.",
    NOT_FOUND: "Không tìm thấy dữ liệu bạn yêu cầu.",
    VALIDATION_ERROR: "Thông tin nhập vào chưa hợp lệ. Vui lòng kiểm tra lại các trường bắt buộc.",
    CONFLICT: "Dữ liệu bị trùng lặp hoặc vừa thay đổi. Vui lòng tải lại trang và thử lại."
};

const TECHNICAL_PATTERNS = [
    "exception",
    "sql",
    "stacktrace",
    "java.",
    "org.springframework",
    "request failed with status code",
    "network error",
    "timeout of",
    "econnrefused",
    "econnreset",
    "econnaborted",
    "enotfound",
    "err_network",
    "err_bad_",
    "typeerror",
    "referenceerror",
    "syntaxerror",
    "cannot read propert",
    "failed to fetch",
    "traceid",
    "trace_id",
    "axios",
    "internal server error",
    "bad request",
    "unauthorized",
    "forbidden",
    "not found",
    "unprocessable",
    "too many requests",
    "bad gateway",
    "service unavailable",
    "gateway timeout",
    "nullpointer",
    "unexpected token",
    "cors",
    "http 4",
    "http 5",
    "status 4",
    "status 5"
];

const VIETNAMESE_DIACRITIC_REGEX = /[àáạảãâầấậẩẫăằắặẳẵèéẹẻẽêềếệểễìíịỉĩòóọỏõôồốộổỗơờớợởỡùúụủũưừứựửữỳýỵỷỹđ]/i;
const RAW_ENUM_CODE_REGEX = /^[A-Z0-9_]{3,}$/;

export function isTechnicalMessage(message: string): boolean {
    const trimmed = message.trim();
    if (!trimmed) return true;
    if (RAW_ENUM_CODE_REGEX.test(trimmed)) return true;

    const lower = trimmed.toLowerCase();
    if (TECHNICAL_PATTERNS.some((pattern) => lower.includes(pattern))) {
        return true;
    }

    // Chặn thông báo lỗi hoàn toàn bằng tiếng Anh (không có dấu tiếng Việt)
    if (!VIETNAMESE_DIACRITIC_REGEX.test(trimmed)) {
        const englishErrorHints = [
            "error",
            "failed",
            "invalid",
            "missing",
            "expired",
            "denied",
            "already exists",
            "must not",
            "cannot ",
            "unable to",
            "permission",
            "quota",
            "limit exceeded",
            "conflict",
            "timeout",
            "unknown",
            "required"
        ];
        if (englishErrorHints.some((hint) => lower.includes(hint))) {
            return true;
        }
    }

    return false;
}

export function getHttpStatusMessage(status?: number): string {
    switch (status) {
        case 400:
            return "Thông tin gửi lên chưa hợp lệ. Vui lòng kiểm tra lại và thử lại.";
        case 401:
            return "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.";
        case 403:
            return "Bạn không có quyền thực hiện thao tác này.";
        case 404:
            return "Không tìm thấy dữ liệu bạn yêu cầu.";
        case 409:
            return "Dữ liệu vừa được cập nhật ở nơi khác hoặc bị trùng lặp. Vui lòng tải lại trang rồi thử lại.";
        case 413:
            return "Tệp tải lên vượt quá dung lượng cho phép. Vui lòng chọn tệp nhỏ hơn.";
        case 422:
            return "Không thể xử lý yêu cầu với dữ liệu hiện tại. Vui lòng kiểm tra lại.";
        case 429:
            return "Bạn thao tác quá nhanh hoặc đã dùng hết lượt hôm nay. Vui lòng thử lại sau.";
        case 502:
        case 503:
            return "Hệ thống hoặc dịch vụ liên kết đang tạm gián đoạn. Vui lòng thử lại sau ít phút.";
        case 504:
            return "Hệ thống phản hồi chậm hơn dự kiến. Vui lòng thử lại sau ít phút.";
        default:
            return "Hệ thống đang bận hoặc gặp sự cố tạm thời. Vui lòng thử lại sau.";
    }
}

export function extractFriendlyErrorMessage(
    error: unknown,
    fallback = "Đã có sự cố xảy ra. Vui lòng thử lại sau."
): string {
    if (typeof error === "string") {
        const normalizedCode = error.trim().toUpperCase();
        if (BUSINESS_ERROR_MESSAGES[normalizedCode]) {
            return BUSINESS_ERROR_MESSAGES[normalizedCode];
        }
        return !isTechnicalMessage(error) ? error : fallback;
    }

    if (axios.isAxiosError<ApiResponse<null>>(error)) {
        const status = error.response?.status;
        const apiError = error.response?.data?.error;

        if (apiError?.code) {
            const mappedByCode = BUSINESS_ERROR_MESSAGES[apiError.code.toUpperCase()];
            if (mappedByCode) {
                return mappedByCode;
            }
        }

        if (apiError?.fields && apiError.fields.length > 0) {
            const firstFieldMsg = apiError.fields[0]?.message;
            if (firstFieldMsg && !isTechnicalMessage(firstFieldMsg)) {
                return firstFieldMsg;
            }
        }

        if (apiError?.message && !isTechnicalMessage(apiError.message)) {
            return apiError.message;
        }

        if (error.code === "ERR_NETWORK" || !error.response) {
            return "Không thể kết nối đến máy chủ. Vui lòng kiểm tra lại mạng của bạn.";
        }
        if (error.code === "ECONNABORTED") {
            return "Kết nối mất quá nhiều thời gian để phản hồi. Vui lòng thử lại sau.";
        }

        return getHttpStatusMessage(status);
    }

    if (error && typeof error === "object") {
        const maybeCode = (error as { code?: unknown }).code;
        if (typeof maybeCode === "string") {
            const mappedByCode = BUSINESS_ERROR_MESSAGES[maybeCode.toUpperCase()];
            if (mappedByCode) {
                return mappedByCode;
            }
        }

        const maybeStatus = (error as { status?: unknown }).status;
        if (error instanceof Error && error.message && !isTechnicalMessage(error.message)) {
            return error.message;
        }
        if (typeof maybeStatus === "number") {
            return getHttpStatusMessage(maybeStatus);
        }
    }

    return fallback;
}

export function getFriendlyErrorMessage(
    error: unknown,
    fallback = "Đã có sự cố xảy ra. Vui lòng thử lại sau."
): string {
    return extractFriendlyErrorMessage(error, fallback);
}
