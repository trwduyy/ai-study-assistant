export interface SettingDisplayMeta {
    label: string;
    description: string;
}

export const SYSTEM_SETTING_META: Record<string, SettingDisplayMeta> = {
    AI_DAILY_QUOTA_PER_USER: {
        label: "Giới hạn lượt hỏi/tạo nội dung AI mỗi ngày (trên mỗi tài khoản)",
        description: "Tổng số lượt hỏi đáp và tạo nội dung bằng AI tối đa mỗi tài khoản được dùng trong ngày."
    },
    MAX_UPLOAD_FILE_SIZE_MB: {
        label: "Dung lượng tệp tải lên tối đa (MB)",
        description: "Giới hạn dung lượng tối đa cho mỗi tệp bài giảng, bài tập hoặc tài liệu lớp học."
    },
    GOOGLE_ALLOW_PERSONAL_ACCOUNTS: {
        label: "Cho phép liên kết tài khoản Gmail cá nhân",
        description: "Khi tắt, chỉ tài khoản email của trường mới được phép liên kết Google Calendar."
    }
};

export function getSystemSettingMeta(key: string): SettingDisplayMeta {
    return (
        SYSTEM_SETTING_META[key] ?? {
            label: "Cấu hình hệ thống bổ sung",
            description: "Thiết lập vận hành nội bộ của hệ thống."
        }
    );
}

export const ROLE_LABELS: Record<string, string> = {
    STUDENT: "Sinh viên",
    TEACHER: "Giảng viên",
    ADMIN: "Quản trị viên"
};

export function getRoleLabel(role?: string | null): string {
    if (!role) return "Chưa cập nhật";
    return ROLE_LABELS[role] ?? "Người dùng";
}

export const CLASS_ROLE_LABELS: Record<string, string> = {
    OWNER_TEACHER: "Giảng viên phụ trách",
    CO_TEACHER: "Giảng viên hỗ trợ",
    STUDENT: "Sinh viên"
};

export function getClassRoleLabel(role?: string | null): string {
    if (!role) return "Thành viên";
    return CLASS_ROLE_LABELS[role] ?? "Thành viên";
}

export const CLASS_ROLE_PRIORITY: Record<string, number> = {
    OWNER_TEACHER: 0,
    CO_TEACHER: 1,
    STUDENT: 2
};

/**
 * Sorts classroom members by role priority ({@code OWNER_TEACHER -> CO_TEACHER -> STUDENT}),
 * preserving existing relative ordering within each role group.
 */
export function sortClassMembersByRole<T extends { classRole?: string | null }>(members: readonly T[]): T[] {
    return [...members].sort((a, b) => {
        const rankA = a.classRole ? (CLASS_ROLE_PRIORITY[a.classRole] ?? 3) : 3;
        const rankB = b.classRole ? (CLASS_ROLE_PRIORITY[b.classRole] ?? 3) : 3;
        return rankA - rankB;
    });
}

export const CLASS_STATUS_LABELS: Record<string, string> = {
    OPEN: "Đang mở",
    CLOSED: "Đã đóng",
    ARCHIVED: "Lưu trữ"
};

export function getClassStatusLabel(status?: string | null): string {
    if (!status) return "Chưa cập nhật";
    return CLASS_STATUS_LABELS[status] ?? "Không xác định";
}

export const REPORT_TYPE_LABELS: Record<string, string> = {
    AI_INACCURATE: "Câu trả lời AI chưa chính xác",
    CLASS_ABUSE: "Nội dung lớp học không phù hợp",
    CHAT_ABUSE: "Tin nhắn vi phạm quy tắc",
    OTHER: "Vấn đề khác"
};

export function getReportTypeLabel(type?: string | null): string {
    if (!type) return "Vấn đề khác";
    return REPORT_TYPE_LABELS[type] ?? "Vấn đề khác";
}

export const AUDIT_ACTION_LABELS: Record<string, string> = {
    USER_CREATED: "Tạo tài khoản mới",
    USER_INFO_UPDATED: "Cập nhật thông tin tài khoản",
    USER_PASSWORD_RESET: "Đặt lại mật khẩu tài khoản",
    USER_ROLE_UPDATED: "Đổi vai trò tài khoản",
    USER_STATUS_UPDATED: "Cập nhật trạng thái tài khoản",
    USERS_IMPORTED: "Nhập danh sách tài khoản từ Excel",
    CLASSROOM_STATUS_UPDATED: "Cập nhật trạng thái lớp học",
    ADMIN_CLASSROOM_CREATED: "Quản trị viên tạo lớp học mới",
    ADMIN_CLASSROOM_UPDATED: "Quản trị viên cập nhật lớp học",
    ADMIN_CLASSROOM_OWNER_UPDATED: "Quản trị viên đổi giảng viên phụ trách",
    ADMIN_CLASSROOM_STATUS_UPDATED: "Cập nhật trạng thái lớp học",
    ADMIN_CLASSROOM_CO_TEACHER_ADDED: "Quản trị viên thêm giảng viên hỗ trợ",
    ADMIN_CLASSROOM_MEMBER_REMOVED: "Quản trị viên gỡ thành viên khỏi lớp",
    TIMETABLE_IMPORTED: "Nhập thời khóa biểu từ Excel",
    REPORT_CREATED: "Gửi báo cáo vi phạm",
    REPORT_RESOLVED: "Đã xử lý báo cáo vi phạm",
    SYSTEM_SETTINGS_UPDATED: "Cập nhật cấu hình hệ thống"
};

export function getAuditActionLabel(action?: string | null): string {
    if (!action) return "Hoạt động hệ thống";
    return AUDIT_ACTION_LABELS[action] ?? "Thao tác quản trị hệ thống";
}

export const OBJECT_TYPE_LABELS: Record<string, string> = {
    SYSTEM_SETTING: "Cấu hình hệ thống",
    CLASSROOM: "Lớp học",
    USER: "Tài khoản",
    REPORT: "Báo cáo vi phạm",
    AI_FEATURE: "Tính năng AI",
    AI_CHAT_MESSAGE: "Tin nhắn hỏi đáp AI",
    CONVERSATION: "Cuộc trò chuyện",
    SYSTEM: "Hệ thống",
    ASSIGNMENT: "Bài tập",
    TEST: "Bài kiểm tra",
    MATERIAL: "Tài liệu"
};

export function getObjectTypeLabel(type?: string | null): string {
    if (!type) return "Không có";
    return OBJECT_TYPE_LABELS[type] ?? "Dữ liệu hệ thống";
}

const METADATA_KEY_LABELS: Record<string, string> = {
    role: "Vai trò",
    oldRole: "Vai trò cũ",
    newRole: "Vai trò mới",
    status: "Trạng thái",
    oldStatus: "Trạng thái cũ",
    newStatus: "Trạng thái mới",
    email: "Email",
    fullName: "Họ và tên",
    className: "Tên lớp",
    classCode: "Mã lớp",
    ownerId: "Mã số giảng viên phụ trách",
    ownerEmail: "Email giảng viên phụ trách",
    oldOwnerId: "Mã số giảng viên phụ trách cũ",
    oldOwnerEmail: "Email giảng viên phụ trách cũ",
    newOwnerId: "Mã số giảng viên phụ trách mới",
    newOwnerEmail: "Email giảng viên phụ trách mới",
    targetUserId: "Mã số giảng viên hỗ trợ",
    targetEmail: "Email giảng viên hỗ trợ",
    removedUserId: "Mã số thành viên bị gỡ",
    removedUserEmail: "Email thành viên bị gỡ",
    removedClassRole: "Vai trò trước khi gỡ",
    reason: "Lý do",
    resolutionNote: "Ghi chú xử lý",
    note: "Ghi chú",
    count: "Số lượng",
    updatedCount: "Số mục đã cập nhật",
    AI_DAILY_QUOTA_PER_USER: "Giới hạn lượt AI/ngày",
    MAX_UPLOAD_FILE_SIZE_MB: "Dung lượng tệp tối đa (MB)",
    GOOGLE_ALLOW_PERSONAL_ACCOUNTS: "Cho phép Gmail cá nhân"
};

function formatMetadataValue(value: unknown): string {
    if (value === null || value === undefined || value === "") return "Chưa cập nhật";
    if (typeof value === "boolean") return value ? "Bật" : "Tắt";
    if (typeof value === "string") {
        if (value === "true") return "Bật";
        if (value === "false") return "Tắt";
        if (ROLE_LABELS[value]) return ROLE_LABELS[value];
        if (CLASS_ROLE_LABELS[value]) return CLASS_ROLE_LABELS[value];
        if (CLASS_STATUS_LABELS[value]) return CLASS_STATUS_LABELS[value];
        if (REPORT_TYPE_LABELS[value]) return REPORT_TYPE_LABELS[value];
        if (value === "ACTIVE") return "Đang hoạt động";
        if (value === "INACTIVE" || value === "DISABLED" || value === "LOCKED") return "Đang bị khóa";
        if (value === "OPEN") return "Chưa xử lý";
        if (value === "RESOLVED") return "Đã xử lý";
        return value;
    }
    if (typeof value === "number") return String(value);
    if (Array.isArray(value)) {
        return value.map((item) => formatMetadataValue(item)).join(", ") || "Không có";
    }
    return "Đã cập nhật";
}

export function formatAuditMetadata(metadata?: Record<string, unknown> | null): string {
    if (!metadata || typeof metadata !== "object") return "Không có chi tiết bổ sung";
    const entries = Object.entries(metadata).filter(
        ([, val]) => val !== null && val !== undefined && val !== ""
    );
    if (entries.length === 0) return "Không có chi tiết bổ sung";

    return entries
        .map(([key, val]) => {
            const label = METADATA_KEY_LABELS[key] ?? "Thông tin";
            return `${label}: ${formatMetadataValue(val)}`;
        })
        .join(" • ");
}

export const MATERIAL_CATEGORY_LABELS: Record<string, string> = {
    SLIDE: "Bài giảng",
    LECTURE_NOTE: "Ghi chú bài học",
    TEXTBOOK: "Giáo trình / Sách",
    EXERCISE: "Bài tập & Đáp án",
    OTHER: "Tài liệu khác"
};

export function getMaterialCategoryLabel(category?: string | null): string {
    if (!category) return "Tài liệu khác";
    return MATERIAL_CATEGORY_LABELS[category] ?? "Tài liệu khác";
}

export const QUIZ_DIFFICULTY_LABELS: Record<string, string> = {
    EASY: "Dễ",
    MEDIUM: "Trung bình",
    HARD: "Khó"
};

export function getQuizDifficultyLabel(difficulty?: string | null): string {
    if (!difficulty) return "Trung bình";
    return QUIZ_DIFFICULTY_LABELS[difficulty] ?? "Trung bình";
}

export const IMPORT_FIELD_LABELS: Record<string, string> = {
    class_name: "Tên lớp học phần",
    teacher_email: "Email giảng viên",
    teacher_code: "Mã giảng viên",
    student_code: "Mã sinh viên",
    full_name: "Họ và tên",
    email: "Email",
    administrative_class: "Lớp hành chính",
    day_of_week: "Thứ trong tuần",
    start_time: "Giờ bắt đầu",
    end_time: "Giờ kết thúc",
    start_date: "Ngày bắt đầu",
    end_date: "Ngày kết thúc",
    room: "Phòng học",
    semester: "Học kỳ",
    subject_name: "Tên môn học"
};

export function getImportFieldLabel(field?: string | null): string {
    if (!field) return "Dữ liệu";
    return IMPORT_FIELD_LABELS[field] ?? "Dữ liệu";
}

export function formatMimeTypeLabel(mimeType?: string | null): string {
    if (!mimeType) return "Tệp đính kèm";
    const lower = mimeType.toLowerCase();
    if (lower.includes("pdf")) return "PDF";
    if (lower.includes("wordprocessingml") || lower.includes("msword")) return "DOCX";
    if (lower.includes("spreadsheetml") || lower.includes("excel")) return "Excel";
    if (lower.includes("presentationml") || lower.includes("powerpoint")) return "PowerPoint";
    if (lower.startsWith("text/")) return "Văn bản";
    if (lower.startsWith("image/")) return "Hình ảnh";
    return "Tệp đính kèm";
}

export function formatTimezoneLabel(timezone?: string | null): string {
    if (!timezone) return "Giờ Việt Nam (GMT+7)";
    if (timezone === "Asia/Ho_Chi_Minh" || timezone === "Asia/Saigon") {
        return "Giờ Việt Nam (GMT+7)";
    }
    if (timezone === "UTC" || timezone === "Etc/UTC") {
        return "Giờ quốc tế (GMT+0)";
    }
    return timezone;
}

export function formatScore(score?: number | null, maxScore = 10): string {
    if (score === null || score === undefined || Number.isNaN(score)) {
        return "Chưa có điểm";
    }
    const safeMax = maxScore && !Number.isNaN(maxScore) ? maxScore : 10;
    return `${Number(score).toFixed(1)} / ${safeMax}`;
}

export function formatPercentage(part?: number | null, total?: number | null): number {
    if (
        part === null ||
        part === undefined ||
        total === null ||
        total === undefined ||
        total <= 0 ||
        Number.isNaN(part) ||
        Number.isNaN(total)
    ) {
        return 0;
    }
    return Math.round((part / total) * 100);
}

const BYTES_PER_KB = 1024;
const BYTES_PER_MB = 1024 * 1024;
const BYTES_PER_GB = 1024 * 1024 * 1024;

/**
 * Formats byte counts using B (< 1 KB), integer KB (< 1 MB), and compact MB/GB (>= 1 MB).
 */
export function formatFileSize(bytes?: number | null): string {
    if (bytes === null || bytes === undefined || Number.isNaN(bytes) || bytes <= 0) {
        return "0 B";
    }
    if (bytes < BYTES_PER_KB) {
        return `${Math.round(bytes)} B`;
    }
    if (bytes < BYTES_PER_MB) {
        return `${Math.round(bytes / BYTES_PER_KB)} KB`;
    }
    if (bytes < BYTES_PER_GB) {
        const mb = bytes / BYTES_PER_MB;
        return `${Number(mb.toFixed(mb >= 10 ? 1 : 2))} MB`;
    }
    const gb = bytes / BYTES_PER_GB;
    return `${Number(gb.toFixed(2))} GB`;
}
