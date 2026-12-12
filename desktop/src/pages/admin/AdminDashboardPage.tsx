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
import { getReportTypeLabel, getRoleLabel } from "../../utils/displayLabels";
import { getFriendlyErrorMessage } from "../../utils/errorMessages";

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
                getFriendlyErrorMessage(err, "Không thể tải dữ liệu tổng quan quản trị.")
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
                <div className="min-w-0">
                    <h1 className="text-2xl font-bold text-slate-900 tracking-tight flex items-center gap-2">
                        <ShieldCheck className="w-7 h-7 text-primary shrink-0" />
                        <span className="min-w-0">Tổng quan quản trị hệ thống</span>
                    </h1>
                    <p className="text-sm text-slate-500 mt-1">
                        Theo dõi nhanh người dùng, lớp học, báo cáo vi phạm và truy cập cấu hình hệ thống.
                    </p>
                </div>
                <div className="flex flex-wrap items-center gap-3 shrink-0">
                    <Button variant="outline" onClick={() => navigate("/admin/settings")} className="gap-2">
                        <Settings className="w-4 h-4 shrink-0" />
                        <span>Cấu hình hệ thống</span>
                    </Button>
                    <Button onClick={() => navigate("/admin/users")} className="gap-2">
                        <Users className="w-4 h-4 shrink-0" />
                        <span>Quản lý người dùng</span>
                    </Button>
                </div>
            </div>

            {/* Summary KPI Cards & Quick Shortcuts */}
            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
                <Card
                    className="h-full border-slate-200 shadow-sm hover:border-primary/40 transition-colors cursor-pointer"
                    onClick={() => navigate("/admin/users")}
                >
                    <CardContent className="p-5 h-full flex flex-col justify-between gap-3">
                        <div className="flex items-center gap-2.5">
                            <div className="w-10 h-10 rounded-xl bg-blue-50 text-primary flex items-center justify-center shrink-0">
                                <Users className="w-5 h-5" />
                            </div>
                            <p className="min-w-0 flex-1 text-xs font-semibold text-slate-500 uppercase tracking-wider">
                                Người dùng
                            </p>
                        </div>
                        <div className="space-y-1">
                            <p className="text-2xl font-bold text-slate-900">{overview.totalUsers}</p>
                            <p className="text-xs text-primary font-medium flex items-center gap-1 whitespace-nowrap">
                                <span>Xem danh sách</span>
                                <ArrowRight className="w-3 h-3 shrink-0" />
                            </p>
                        </div>
                    </CardContent>
                </Card>

                <Card
                    className="h-full border-slate-200 shadow-sm hover:border-primary/40 transition-colors cursor-pointer"
                    onClick={() => navigate("/admin/classes")}
                >
                    <CardContent className="p-5 h-full flex flex-col justify-between gap-3">
                        <div className="flex items-center gap-2.5">
                            <div className="w-10 h-10 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center shrink-0">
                                <BookOpen className="w-5 h-5" />
                            </div>
                            <p className="min-w-0 flex-1 text-xs font-semibold text-slate-500 uppercase tracking-wider">
                                Lớp học
                            </p>
                        </div>
                        <div className="space-y-1">
                            <p className="text-2xl font-bold text-slate-900">{overview.totalClasses}</p>
                            <p className="text-xs text-primary font-medium flex items-center gap-1 whitespace-nowrap">
                                <span>Quản lý lớp học</span>
                                <ArrowRight className="w-3 h-3 shrink-0" />
                            </p>
                        </div>
                    </CardContent>
                </Card>

                <Card
                    className="h-full border-slate-200 shadow-sm hover:border-primary/40 transition-colors cursor-pointer"
                    onClick={() => navigate("/admin/reports")}
                >
                    <CardContent className="p-5 h-full flex flex-col justify-between gap-3">
                        <div className="flex items-center gap-2.5">
                            <div className="w-10 h-10 rounded-xl bg-amber-50 text-amber-600 flex items-center justify-center shrink-0">
                                <Flag className="w-5 h-5" />
                            </div>
                            <p className="min-w-0 flex-1 text-xs font-semibold text-slate-500 uppercase tracking-wider">
                                Báo cáo chờ xử lý
                            </p>
                        </div>
                        <div className="space-y-1">
                            <p className="text-2xl font-bold text-slate-900">{overview.openReportsCount}</p>
                            <p className="text-xs text-primary font-medium flex items-center gap-1 whitespace-nowrap">
                                <span>Xử lý báo cáo</span>
                                <ArrowRight className="w-3 h-3 shrink-0" />
                            </p>
                        </div>
                    </CardContent>
                </Card>
            </div>

            {/* Recent Activity Previews */}
            <div className="grid grid-cols-1 lg:grid-cols-3 gap-6 items-start">
                {/* Recent Users */}
                <Card className="border-slate-200 shadow-sm">
                    <CardHeader className="pb-3 border-b border-slate-100 flex flex-row items-center justify-between gap-2">
                        <CardTitle className="text-base font-bold text-slate-900 flex items-center gap-2 min-w-0">
                            <Users className="w-4 h-4 text-primary shrink-0" />
                            <span className="truncate">Người dùng gần đây</span>
                        </CardTitle>
                        <Link
                            to="/admin/users"
                            className="text-xs font-semibold text-primary hover:underline flex items-center gap-1 whitespace-nowrap shrink-0"
                        >
                            <span>Tất cả</span>
                            <ArrowRight className="w-3 h-3 shrink-0" />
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
                                    <div className="min-w-0 flex-1">
                                        <p className="text-xs font-semibold text-slate-900 truncate">
                                            {u.fullName || u.email}
                                        </p>
                                        <p className="text-[11px] text-slate-500 truncate">{u.email}</p>
                                    </div>
                                    <Badge variant="outline" className="text-[10px] shrink-0 whitespace-nowrap">
                                        {getRoleLabel(u.role)}
                                    </Badge>
                                </div>
                            ))
                        )}
                    </CardContent>
                </Card>

                {/* Recent Classes */}
                <Card className="border-slate-200 shadow-sm">
                    <CardHeader className="pb-3 border-b border-slate-100 flex flex-row items-center justify-between gap-2">
                        <CardTitle className="text-base font-bold text-slate-900 flex items-center gap-2 min-w-0">
                            <BookOpen className="w-4 h-4 text-emerald-600 shrink-0" />
                            <span className="truncate">Lớp học gần đây</span>
                        </CardTitle>
                        <Link
                            to="/admin/classes"
                            className="text-xs font-semibold text-primary hover:underline flex items-center gap-1 whitespace-nowrap shrink-0"
                        >
                            <span>Tất cả</span>
                            <ArrowRight className="w-3 h-3 shrink-0" />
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
                                    <div className="min-w-0 flex-1">
                                        <p className="text-xs font-semibold text-slate-900 truncate">
                                            {cls.name}
                                        </p>
                                        <p className="text-[11px] text-slate-500 truncate">
                                            {cls.subject} • {cls.memberCount} thành viên
                                        </p>
                                    </div>
                                    <Badge
                                        variant={cls.status === "OPEN" ? "success" : "secondary"}
                                        className="text-[10px] shrink-0 whitespace-nowrap"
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
                    <CardHeader className="pb-3 border-b border-slate-100 flex flex-row items-center justify-between gap-2">
                        <CardTitle className="text-base font-bold text-slate-900 flex items-center gap-2 min-w-0">
                            <Flag className="w-4 h-4 text-amber-600 shrink-0" />
                            <span className="truncate">Báo cáo đang mở</span>
                        </CardTitle>
                        <Link
                            to="/admin/reports"
                            className="text-xs font-semibold text-primary hover:underline flex items-center gap-1 whitespace-nowrap shrink-0"
                        >
                            <span>Xử lý</span>
                            <ArrowRight className="w-3 h-3 shrink-0" />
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
                                    className="p-3 rounded-lg border border-slate-200 bg-white space-y-1.5 min-w-0"
                                >
                                    <div className="flex items-center justify-between gap-2">
                                        <Badge variant="warning" className="text-[10px] whitespace-nowrap">
                                            {getReportTypeLabel(rep.type)}
                                        </Badge>
                                    </div>
                                    <p className="text-xs text-slate-700 line-clamp-2 min-w-0">{rep.detail}</p>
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
