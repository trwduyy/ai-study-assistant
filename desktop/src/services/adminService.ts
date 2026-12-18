import apiClient from "./apiClient";
import {
    AdminClassItem,
    AdminClassroomDetail,
    AdminCreateUserRequest,
    AdminImportConfirmResponse,
    AdminResetPasswordRequest,
    AdminUpdateClassroomRequest,
    AdminUpdateUserRequest,
    AdminUserItem,
    ApiResponse,
    AuditLogItem,
    ClassMember,
    ClassRole,
    ClassroomStatus,
    CreateClassroomRequest,
    CreateReportRequest,
    PageMeta,
    ReportItem,
    ReportStatus,
    ResolveReportRequest,
    StudentImportPreviewResponse,
    SystemSettingItem,
    SystemSettingUpdateInput,
    TeacherImportPreviewResponse,
    TimetableImportPreviewResponse,
    User,
    UserRole,
    UserStatus
} from "../types";

export const adminService = {
    // -------------------------------------------------------------
    // Users Governance (Admin)
    // -------------------------------------------------------------
    async listUsers(params?: {
        role?: UserRole;
        status?: UserStatus;
        administrativeClass?: string;
        keyword?: string;
        page?: number;
        size?: number;
    }): Promise<{ items: AdminUserItem[]; meta?: PageMeta | null }> {
        const response = await apiClient.get<ApiResponse<AdminUserItem[]>>("/users", {
            params: {
                role: params?.role,
                status: params?.status,
                administrativeClass: params?.administrativeClass || undefined,
                keyword: params?.keyword || undefined,
                page: params?.page ?? 0,
                size: params?.size ?? 20
            }
        });
        return {
            items: response.data.data ?? [],
            meta: response.data.meta
        };
    },

    async listAdministrativeClasses(): Promise<string[]> {
        const response = await apiClient.get<ApiResponse<string[]>>("/users/administrative-classes");
        return response.data.data ?? [];
    },

    async createUser(data: AdminCreateUserRequest): Promise<User> {
        const response = await apiClient.post<ApiResponse<User>>("/users", data);
        return response.data.data;
    },

    async updateUserRole(userId: number, role: UserRole, version: number): Promise<User> {
        const response = await apiClient.put<ApiResponse<User>>(
            `/users/${userId}/role`,
            { role, version },
            {
                headers: {
                    "If-Match": `"${version}"`
                }
            }
        );
        return response.data.data;
    },

    async updateUserInfo(userId: number, data: AdminUpdateUserRequest): Promise<User> {
        const response = await apiClient.put<ApiResponse<User>>(
            `/users/${userId}`,
            data,
            {
                headers: {
                    "If-Match": `"${data.version}"`
                }
            }
        );
        return response.data.data;
    },

    async resetUserPassword(userId: number, data: AdminResetPasswordRequest): Promise<void> {
        await apiClient.put<ApiResponse<null>>(`/users/${userId}/password`, data);
    },

    async updateUserStatus(userId: number, status: UserStatus, version: number): Promise<User> {
        const response = await apiClient.put<ApiResponse<User>>(
            `/users/${userId}/status`,
            { status, version },
            {
                headers: {
                    "If-Match": `"${version}"`
                }
            }
        );
        return response.data.data;
    },

    // -------------------------------------------------------------
    // Classrooms Governance (Admin)
    // -------------------------------------------------------------
    async listClasses(params?: {
        status?: ClassroomStatus;
        keyword?: string;
        subject?: string;
        ownerId?: number;
        page?: number;
        size?: number;
    }): Promise<{ items: AdminClassItem[]; meta?: PageMeta | null }> {
        const response = await apiClient.get<ApiResponse<AdminClassItem[]>>("/admin/classes", {
            params: {
                status: params?.status,
                keyword: params?.keyword || undefined,
                subject: params?.subject || undefined,
                ownerId: params?.ownerId || undefined,
                page: params?.page ?? 0,
                size: params?.size ?? 20
            }
        });
        return {
            items: response.data.data ?? [],
            meta: response.data.meta
        };
    },

    async getClassroomDetail(classId: number): Promise<AdminClassroomDetail> {
        const response = await apiClient.get<ApiResponse<AdminClassroomDetail>>(
            `/admin/classes/${classId}`
        );
        return response.data.data;
    },

    async createClassroom(data: CreateClassroomRequest): Promise<AdminClassItem> {
        const response = await apiClient.post<ApiResponse<AdminClassItem>>(
            "/admin/classes",
            data
        );
        return response.data.data;
    },

    async updateClassroom(
        classId: number,
        data: AdminUpdateClassroomRequest
    ): Promise<AdminClassItem> {
        const response = await apiClient.put<ApiResponse<AdminClassItem>>(
            `/admin/classes/${classId}`,
            data,
            {
                headers: {
                    "If-Match": `"${data.version}"`
                }
            }
        );
        return response.data.data;
    },

    async transferClassroomOwner(
        classId: number,
        ownerId: number,
        version: number
    ): Promise<AdminClassroomDetail> {
        const response = await apiClient.put<ApiResponse<AdminClassroomDetail>>(
            `/admin/classes/${classId}/owner`,
            { ownerId, version },
            {
                headers: {
                    "If-Match": `"${version}"`
                }
            }
        );
        return response.data.data;
    },

    async updateClassroomStatus(
        classId: number,
        status: ClassroomStatus,
        version: number
    ): Promise<AdminClassItem> {
        const response = await apiClient.put<ApiResponse<AdminClassItem>>(
            `/admin/classes/${classId}/status`,
            { status, version },
            {
                headers: {
                    "If-Match": `"${version}"`
                }
            }
        );
        return response.data.data;
    },

    async getClassroomMembers(
        classId: number,
        params?: {
            role?: ClassRole;
            page?: number;
            size?: number;
        }
    ): Promise<{ items: ClassMember[]; meta?: PageMeta | null }> {
        const response = await apiClient.get<ApiResponse<ClassMember[]>>(
            `/admin/classes/${classId}/members`,
            {
                params: {
                    role: params?.role || undefined,
                    page: params?.page ?? 0,
                    size: params?.size ?? 20
                }
            }
        );
        return {
            items: response.data.data ?? [],
            meta: response.data.meta
        };
    },

    async addClassroomCoTeacher(classId: number, userId: number): Promise<ClassMember> {
        const response = await apiClient.post<ApiResponse<ClassMember>>(
            `/admin/classes/${classId}/co-teachers`,
            { userId }
        );
        return response.data.data;
    },

    async removeClassroomMember(classId: number, userId: number): Promise<void> {
        await apiClient.delete<ApiResponse<null>>(`/admin/classes/${classId}/members/${userId}`);
    },

    // -------------------------------------------------------------
    // Reports (Admin + All users createReport)
    // -------------------------------------------------------------
    async createReport(data: CreateReportRequest): Promise<ReportItem> {
        const response = await apiClient.post<ApiResponse<ReportItem>>("/reports", data);
        return response.data.data;
    },

    async listReports(params?: {
        status?: ReportStatus;
        type?: string;
        page?: number;
        size?: number;
    }): Promise<{ items: ReportItem[]; meta?: PageMeta | null }> {
        const response = await apiClient.get<ApiResponse<ReportItem[]>>("/admin/reports", {
            params: {
                status: params?.status,
                type: params?.type || undefined,
                page: params?.page ?? 0,
                size: params?.size ?? 20
            }
        });
        return {
            items: response.data.data ?? [],
            meta: response.data.meta
        };
    },

    async resolveReport(reportId: number, data: ResolveReportRequest): Promise<ReportItem> {
        const response = await apiClient.put<ApiResponse<ReportItem>>(
            `/admin/reports/${reportId}`,
            data
        );
        return response.data.data;
    },

    // -------------------------------------------------------------
    // System Settings (Admin)
    // -------------------------------------------------------------
    async getSettings(): Promise<SystemSettingItem[]> {
        const response = await apiClient.get<ApiResponse<SystemSettingItem[]>>("/admin/settings");
        return response.data.data ?? [];
    },

    async updateSettings(settings: SystemSettingUpdateInput[]): Promise<SystemSettingItem[]> {
        const response = await apiClient.put<ApiResponse<SystemSettingItem[]>>("/admin/settings", {
            settings
        });
        return response.data.data ?? [];
    },

    // -------------------------------------------------------------
    // Audit Logs (Admin)
    // -------------------------------------------------------------
    async listAuditLogs(params?: {
        userId?: number;
        action?: string;
        page?: number;
        size?: number;
    }): Promise<{ items: AuditLogItem[]; meta?: PageMeta | null }> {
        const response = await apiClient.get<ApiResponse<AuditLogItem[]>>("/admin/audit-logs", {
            params: {
                userId: params?.userId,
                action: params?.action || undefined,
                page: params?.page ?? 0,
                size: params?.size ?? 30
            }
        });
        return {
            items: response.data.data ?? [],
            meta: response.data.meta
        };
    },

    // -------------------------------------------------------------
    // Excel Imports (Students, Teachers, Timetable)
    // -------------------------------------------------------------
    async downloadStudentsTemplate(): Promise<Blob> {
        const response = await apiClient.get<Blob>("/admin/imports/students/template", {
            responseType: "blob"
        });
        return response.data;
    },

    async previewStudentsImport(file: File): Promise<StudentImportPreviewResponse> {
        const formData = new FormData();
        formData.append("file", file);
        const response = await apiClient.post<ApiResponse<StudentImportPreviewResponse>>(
            "/admin/imports/students/preview",
            formData,
            { headers: { "Content-Type": "multipart/form-data" } }
        );
        return response.data.data;
    },

    async confirmStudentsImport(importId: number): Promise<AdminImportConfirmResponse> {
        const response = await apiClient.post<ApiResponse<AdminImportConfirmResponse>>(
            "/admin/imports/students/confirm",
            { importId, ignoreConflicts: false }
        );
        return response.data.data;
    },

    async downloadTeachersTemplate(): Promise<Blob> {
        const response = await apiClient.get<Blob>("/admin/imports/teachers/template", {
            responseType: "blob"
        });
        return response.data;
    },

    async previewTeachersImport(file: File): Promise<TeacherImportPreviewResponse> {
        const formData = new FormData();
        formData.append("file", file);
        const response = await apiClient.post<ApiResponse<TeacherImportPreviewResponse>>(
            "/admin/imports/teachers/preview",
            formData,
            { headers: { "Content-Type": "multipart/form-data" } }
        );
        return response.data.data;
    },

    async confirmTeachersImport(importId: number): Promise<AdminImportConfirmResponse> {
        const response = await apiClient.post<ApiResponse<AdminImportConfirmResponse>>(
            "/admin/imports/teachers/confirm",
            { importId, ignoreConflicts: false }
        );
        return response.data.data;
    },

    async downloadTimetableTemplate(): Promise<Blob> {
        const response = await apiClient.get<Blob>("/admin/imports/timetable/template", {
            responseType: "blob"
        });
        return response.data;
    },

    async previewTimetableImport(file: File): Promise<TimetableImportPreviewResponse> {
        const formData = new FormData();
        formData.append("file", file);
        const response = await apiClient.post<ApiResponse<TimetableImportPreviewResponse>>(
            "/admin/imports/timetable/preview",
            formData,
            { headers: { "Content-Type": "multipart/form-data" } }
        );
        return response.data.data;
    },

    async confirmTimetableImport(
        importId: number,
        ignoreConflicts: boolean
    ): Promise<AdminImportConfirmResponse> {
        const response = await apiClient.post<ApiResponse<AdminImportConfirmResponse>>(
            "/admin/imports/timetable/confirm",
            { importId, ignoreConflicts }
        );
        return response.data.data;
    }
};

export default adminService;
