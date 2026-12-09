import React, { useCallback, useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
    ArrowRight,
    BookOpen,
    Flag,
    Settings,
    ShieldCheck,
    Users
} from "lucide-react";
import adminService from "../../services/adminService";
import { AdminClassItem, AdminUserItem, ReportItem } from "../../types";
import { Badge } from "../../components/ui/badge";
import { Button } from "../../components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "../../components/ui/card";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { LoadingState } from "../../components/common/LoadingState";

const ROLE_LABELS: Record<string, string> = {
    STUDENT: "Sinh viên",
    TEACHER: "Giảng viên",
    ADMIN: "Quản trị viên"
};

const REPORT_TYPE_LABELS: Record<string, string> = {
    AI_INACCURATE: "AI trả lời sai",
    CLASS_ABUSE: "Vi phạm lớp học",
    CHAT_ABUSE: "Tin nhắn vi phạm",
    OTHER: "Khác"
};

interface AdminOverviewState {
    totalUsers: number;
    totalClasses: number;
    openReportsCount: number;
    recentUsers: AdminUserItem[];
    recentClasses: AdminClassItem[];
    openReports: ReportItem[];
}

export const AdminDashboardPage: React.FC = () => {
    const navigate = useNavigate();
    const [overview, setOverview] = useState<AdminOverviewState | null>(null);
    const [isLoading, setIsLoading] = useState<boolean>(true);
    const [error, setError] = useState<string | null>(null);

    const fetchAdminOverview = useCallback(async () => {
        try {
            setIsLoading(true);
            const [usersRes, classesRes, reportsRes] = await Promise.all([
                adminService.listUsers({ page: 0, size: 5 }),
                adminService.listClasses({ page: 0, size: 5 }),
                adminService.listReports({ status: "OPEN", page: 0, size: 5 })
            ]);

            setOverview({
                totalUsers: usersRes.meta?.totalElements ?? usersRes.items.length,
                totalClasses: classesRes.meta?.totalElements ?? classesRes.items.length,
                openReportsCount: reportsRes.meta?.totalElements ?? reportsRes.items.length,
                recentUsers: usersRes.items,
                recentClasses: classesRes.items,
                openReports: reportsRes.items
            });
            setError(null);
        } catch (err: unknown) {
            setError(
                err instanceof Error
                    ? err.message
                    : "Không thể tải dữ liệu tổng quan quản trị."
            );
        } finally {
            setIsLoading(false);
        }
    }, []);

    useEffect(() => {
        void fetchAdminOverview();
    }, [fetchAdminOverview]);

    if (isLoading) {
        return <LoadingState text="Đang tải tổng quan quản trị hệ thống..." />;
    }

    if (error || !overview) {
        return (
            <ErrorBanner
                title="Lỗi tải tổng quan quản trị"
                message={error || "Không thể đồng bộ dữ liệu hệ thống."}
                onRetry={fetchAdminOverview}
            />
        );
    }

    return (
        <div className="space-y-8 pb-12">
            {/* Header */}
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-slate-200">
                <div>
                    <h1 className="text-2xl font-bold text-slate-900 tracking-tight flex items-center gap-2">
                        <ShieldCheck className="w-7 h-7 text-primary" />
                        <span>Tổng quan quản trị hệ thống</span>
                    </h1>
                    <p className="text-sm text-slate-500 mt-1">
                        Theo dõi nhanh người dùng, lớp học, báo cáo vi phạm và truy cập cấu hình hệ thống.
                    </p>
                </div>
                <div className="flex items-center gap-3">
                    <Button variant="outline" onClick={() => navigate("/admin/settings")} className="gap-2">
                        <Settings className="w-4 h-4" />
                        <span>Cấu hình hệ thống</span>
                    </Button>
                    <Button onClick={() => navigate("/admin/users")} className="gap-2">
                        <Users className="w-4 h-4" />
                        <span>Quản lý người dùng</span>
                    </Button>
                </div>
            </div>

            {/* Summary KPI Cards & Quick Shortcuts */}
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
                <Card
                    className="border-slate-200 shadow-sm hover:border-primary/40 transition-colors cursor-pointer"
                    onClick={() => navigate("/admin/users")}
                >
                    <CardContent className="p-5 flex items-center justify-between">
                        <div className="space-y-1">
                            <p className="text-xs font-semibold text-slate-500 uppercase tracking-wider">
                                Người dùng
                            </p>
                            <p className="text-2xl font-bold text-slate-900">{overview.totalUsers}</p>
                            <p className="text-xs text-primary font-medium flex items-center gap-1 pt-1">
                                <span>Xem danh sách</span>
                                <ArrowRight className="w-3 h-3" />
                            </p>
                        </div>
                        <div className="w-11 h-11 rounded-xl bg-blue-50 text-primary flex items-center justify-center">
                            <Users className="w-5 h-5" />
                        </div>
                    </CardContent>
                </Card>

                <Card
                    className="border-slate-200 shadow-sm hover:border-primary/40 transition-colors cursor-pointer"
                    onClick={() => navigate("/admin/classes")}
                >
                    <CardContent className="p-5 flex items-center justify-between">
                        <div className="space-y-1">
                            <p className="text-xs font-semibold text-slate-500 uppercase tracking-wider">
                                Lớp học
                            </p>
                            <p className="text-2xl font-bold text-slate-900">{overview.totalClasses}</p>
                            <p className="text-xs text-primary font-medium flex items-center gap-1 pt-1">
                                <span>Quản lý lớp học</span>
                                <ArrowRight className="w-3 h-3" />
                            </p>
                        </div>
                        <div className="w-11 h-11 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center">
                            <BookOpen className="w-5 h-5" />
                        </div>
                    </CardContent>
                </Card>

                <Card
                    className="border-slate-200 shadow-sm hover:border-primary/40 transition-colors cursor-pointer"
                    onClick={() => navigate("/admin/reports")}
                >
                    <CardContent className="p-5 flex items-center justify-between">
                        <div className="space-y-1">
                            <p className="text-xs font-semibold text-slate-500 uppercase tracking-wider">
                                Báo cáo chờ xử lý
                            </p>
                            <p className="text-2xl font-bold text-slate-900">{overview.openReportsCount}</p>
                            <p className="text-xs text-primary font-medium flex items-center gap-1 pt-1">
                                <span>Xử lý báo cáo</span>
                                <ArrowRight className="w-3 h-3" />
                            </p>
                        </div>
                        <div className="w-11 h-11 rounded-xl bg-amber-50 text-amber-600 flex items-center justify-center">
                            <Flag className="w-5 h-5" />
                        </div>
                    </CardContent>
                </Card>

                <Card
                    className="border-slate-200 shadow-sm hover:border-primary/40 transition-colors cursor-pointer"
                    onClick={() => navigate("/admin/settings")}
                >
                    <CardContent className="p-5 flex items-center justify-between">
                        <div className="space-y-1">
                            <p className="text-xs font-semibold text-slate-500 uppercase tracking-wider">
                                Cấu hình & Nhật ký
                            </p>
                            <p className="text-base font-bold text-slate-900 pt-1">Hệ thống</p>
                            <p className="text-xs text-primary font-medium flex items-center gap-1 pt-1">
                                <span>Mở cài đặt</span>
                                <ArrowRight className="w-3 h-3" />
                            </p>
                        </div>
                        <div className="w-11 h-11 rounded-xl bg-slate-100 text-slate-700 flex items-center justify-center">
                            <Settings className="w-5 h-5" />
                        </div>
                    </CardContent>
                </Card>
            </div>

            {/* Recent Activity Previews */}
            <div className="grid grid-cols-1 lg:grid-cols-3 gap-6 items-start">
                {/* Recent Users */}
                <Card className="border-slate-200 shadow-sm">
                    <CardHeader className="pb-3 border-b border-slate-100 flex flex-row items-center justify-between">
                        <CardTitle className="text-base font-bold text-slate-900 flex items-center gap-2">
                            <Users className="w-4 h-4 text-primary" />
                            <span>Người dùng gần đây</span>
                        </CardTitle>
                        <Link
                            to="/admin/users"
                            className="text-xs font-semibold text-primary hover:underline flex items-center gap-1"
                        >
                            <span>Tất cả</span>
                            <ArrowRight className="w-3 h-3" />
                        </Link>
                    </CardHeader>
                    <CardContent className="p-4 space-y-2.5">
                        {overview.recentUsers.length === 0 ? (
                            <p className="text-xs text-slate-400 py-6 text-center">Chưa có người dùng nào.</p>
                        ) : (
                            overview.recentUsers.map((u) => (
                                <div
                                    key={u.id}
                                    className="p-3 rounded-lg border border-slate-200 bg-white flex items-center justify-between gap-2"
                                >
                                    <div className="min-w-0">
                                        <p className="text-xs font-semibold text-slate-900 truncate">
                                            {u.fullName || u.email}
                                        </p>
                                        <p className="text-[11px] text-slate-500 truncate">{u.email}</p>
                                    </div>
                                    <Badge variant="outline" className="text-[10px] shrink-0">
                                        {ROLE_LABELS[u.role] ?? u.role}
                                    </Badge>
                                </div>
                            ))
                        )}
                    </CardContent>
                </Card>

                {/* Recent Classes */}
                <Card className="border-slate-200 shadow-sm">
                    <CardHeader className="pb-3 border-b border-slate-100 flex flex-row items-center justify-between">
                        <CardTitle className="text-base font-bold text-slate-900 flex items-center gap-2">
                            <BookOpen className="w-4 h-4 text-emerald-600" />
                            <span>Lớp học gần đây</span>
                        </CardTitle>
                        <Link
                            to="/admin/classes"
                            className="text-xs font-semibold text-primary hover:underline flex items-center gap-1"
                        >
                            <span>Tất cả</span>
                            <ArrowRight className="w-3 h-3" />
                        </Link>
                    </CardHeader>
                    <CardContent className="p-4 space-y-2.5">
                        {overview.recentClasses.length === 0 ? (
                            <p className="text-xs text-slate-400 py-6 text-center">Chưa có lớp học nào.</p>
                        ) : (
                            overview.recentClasses.map((cls) => (
                                <div
                                    key={cls.id}
                                    className="p-3 rounded-lg border border-slate-200 bg-white flex items-center justify-between gap-2"
                                >
                                    <div className="min-w-0">
                                        <p className="text-xs font-semibold text-slate-900 truncate">
                                            {cls.name}
                                        </p>
                                        <p className="text-[11px] text-slate-500 truncate">
                                            {cls.subject} • {cls.memberCount} thành viên
                                        </p>
                                    </div>
                                    <Badge
                                        variant={cls.status === "OPEN" ? "success" : "secondary"}
                                        className="text-[10px] shrink-0"
                                    >
                                        {cls.status === "OPEN"
                                            ? "Đang mở"
                                            : cls.status === "CLOSED"
                                            ? "Đã đóng"
                                            : "Lưu trữ"}
                                    </Badge>
                                </div>
                            ))
                        )}
                    </CardContent>
                </Card>

                {/* Open Reports */}
                <Card className="border-slate-200 shadow-sm">
                    <CardHeader className="pb-3 border-b border-slate-100 flex flex-row items-center justify-between">
                        <CardTitle className="text-base font-bold text-slate-900 flex items-center gap-2">
                            <Flag className="w-4 h-4 text-amber-600" />
                            <span>Báo cáo đang mở</span>
                        </CardTitle>
                        <Link
                            to="/admin/reports"
                            className="text-xs font-semibold text-primary hover:underline flex items-center gap-1"
                        >
                            <span>Xử lý</span>
                            <ArrowRight className="w-3 h-3" />
                        </Link>
                    </CardHeader>
                    <CardContent className="p-4 space-y-2.5">
                        {overview.openReports.length === 0 ? (
                            <p className="text-xs text-slate-400 py-6 text-center">
                                Không có báo cáo nào đang chờ xử lý.
                            </p>
                        ) : (
                            overview.openReports.map((rep) => (
                                <div
                                    key={rep.id}
                                    className="p-3 rounded-lg border border-slate-200 bg-white space-y-1"
                                >
                                    <div className="flex items-center justify-between gap-2">
                                        <Badge variant="warning" className="text-[10px]">
                                            {REPORT_TYPE_LABELS[rep.type] ?? rep.type}
                                        </Badge>
                                        <span className="text-[10px] text-slate-400">#{rep.id}</span>
                                    </div>
                                    <p className="text-xs text-slate-700 line-clamp-2">{rep.detail}</p>
                                </div>
                            ))
                        )}
                    </CardContent>
                </Card>
            </div>
        </div>
    );
};

export default AdminDashboardPage;
