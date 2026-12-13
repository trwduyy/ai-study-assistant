import { UserRole, UserStatus } from "./auth";
import { ClassMember, ClassroomStatus } from "./classroom";

export interface AdminUserItem {
    id: number;
    email: string;
    fullName: string;
    userCode: string | null;
    administrativeClass: string | null;
    role: UserRole;
    status: UserStatus;
    avatarUrl: string | null;
    mustChangePassword?: boolean;
    version: number;
    createdAt: string;
    updatedAt: string;
}

export interface AdminCreateUserRequest {
    fullName: string;
    email: string;
    role: UserRole;
    password?: string;
    userCode?: string;
    administrativeClass?: string;
}

export interface AdminUpdateUserRequest {
    fullName: string;
    email: string;
    userCode?: string | null;
    administrativeClass?: string | null;
    version: number;
}

export interface ImportRowError {
    rowNumber: number;
    field: string;
    message: string;
}

export interface StudentImportRow {
    rowNumber: number;
    studentCode: string;
    fullName: string;
    email: string;
    administrativeClass: string;
    valid: boolean;
    errors: string[];
}

export interface StudentImportPreviewResponse {
    importId: number;
    fileName: string;
    totalRows: number;
    validCount: number;
    errorCount: number;
    canConfirm: boolean;
    rows: StudentImportRow[];
    errors: ImportRowError[];
}

export interface TeacherImportRow {
    rowNumber: number;
    teacherCode: string;
    fullName: string;
    email: string;
    valid: boolean;
    errors: string[];
}

export interface TeacherImportPreviewResponse {
    importId: number;
    fileName: string;
    totalRows: number;
    validCount: number;
    errorCount: number;
    canConfirm: boolean;
    rows: TeacherImportRow[];
    errors: ImportRowError[];
}

export interface TimetableSlotPreview {
    rowNumber: number;
    subjectName: string;
    className: string;
    teacherEmail: string;
    teacherName: string | null;
    studentCodes: string[];
    dayOfWeek: number | null;
    dayOfWeekLabel: string;
    startTime: string;
    endTime: string;
    startDate: string;
    endDate: string;
    room: string;
    generatedEventCount: number;
    valid: boolean;
    errors: string[];
}

export interface TimetableClassGroupPreview {
    className: string;
    subjectName: string;
    teacherEmail: string;
    teacherName: string;
    studentCount: number;
    studentCodes: string[];
    weeklySlotCount: number;
    totalEventCount: number;
    startDate: string;
    endDate: string;
}

export interface TimetableConflictItem {
    conflictType: "TEACHER" | "STUDENT";
    conflictSource: "EXISTING_DB" | "IMPORT_FILE";
    personName: string;
    personCode: string | null;
    personEmail: string;
    sourceRowNumber: number;
    sourceClassName: string;
    conflictingTitle: string;
    conflictingClassName: string | null;
    startTime: string;
    endTime: string;
}

export interface TimetableImportPreviewResponse {
    importId: number;
    fileName: string;
    totalRows: number;
    validRowCount: number;
    errorCount: number;
    classroomCount: number;
    totalEventsToCreate: number;
    hasConflict: boolean;
    canConfirm: boolean;
    classGroups: TimetableClassGroupPreview[];
    slots: TimetableSlotPreview[];
    errors: ImportRowError[];
    teacherConflicts: TimetableConflictItem[];
    studentConflicts: TimetableConflictItem[];
}

export interface AdminImportConfirmResponse {
    importId: number;
    importType: "STUDENTS" | "TEACHERS" | "TIMETABLE";
    createdUsers: number;
    createdClassrooms: number;
    createdEvents: number;
    enrolledStudents: number;
    message: string;
}

export interface AdminResetPasswordRequest {
    newPassword: string;
}

export interface AdminClassItem {
    id: number;
    code: string;
    name: string;
    description: string | null;
    subject: string | null;
    status: ClassroomStatus;
    ownerId: number;
    ownerName: string;
    ownerEmail: string;
    memberCount: number;
    version: number;
    createdAt: string;
    updatedAt: string;
}

export interface AdminClassroomOwner {
    id: number;
    fullName: string;
    email: string;
    userCode: string | null;
    avatarUrl: string | null;
}

export interface AdminClassroomStats {
    totalActiveMembers: number;
    studentCount: number;
    coTeacherCount: number;
    assignmentCount: number;
    testCount: number;
    openReportCount: number;
    totalReportCount: number;
}

export interface AdminClassroomDetail {
    id: number;
    code: string;
    name: string;
    description: string | null;
    subject: string | null;
    avatarUrl: string | null;
    startAt: string | null;
    endAt: string | null;
    status: ClassroomStatus;
    owner: AdminClassroomOwner | null;
    coTeachers: ClassMember[];
    stats: AdminClassroomStats;
    relatedReports: ReportItem[];
    version: number;
    createdAt: string;
    updatedAt: string;
}

export interface AdminUpdateClassroomRequest {
    name: string;
    description?: string;
    subject?: string;
    avatarUrl?: string;
    startAt?: string;
    endAt?: string;
    ownerId?: number;
    version: number;
}

export type ReportType = "AI_INACCURATE" | "CLASS_ABUSE" | "CHAT_ABUSE" | "OTHER" | (string & {});
export type ReportStatus = "OPEN" | "RESOLVED";

export interface ReportItem {
    id: number;
    reporterId: number;
    reporterName: string;
    reporterEmail: string;
    type: ReportType;
    targetType: string;
    targetId: number;
    detail: string;
    status: ReportStatus;
    resolutionNote: string | null;
    handledById: number | null;
    handledByName: string | null;
    handledAt: string | null;
    createdAt: string;
    updatedAt: string;
}

export interface CreateReportRequest {
    type: ReportType;
    targetType: string;
    targetId: number;
    detail: string;
}

export interface ResolveReportRequest {
    status: ReportStatus;
    resolutionNote?: string;
}

export interface SystemSettingItem {
    settingKey: string;
    settingValue: string;
    description: string | null;
    updatedById: number | null;
    updatedByName: string | null;
    updatedAt: string | null;
}

export interface SystemSettingUpdateInput {
    settingKey: string;
    settingValue: string;
}

export interface AuditLogItem {
    id: number;
    userId: number | null;
    userEmail: string | null;
    action: string;
    objectType: string | null;
    objectId: number | null;
    metadataJson: Record<string, unknown> | null;
    createdAt: string;
}
