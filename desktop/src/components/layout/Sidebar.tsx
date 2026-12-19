import React, { useState } from "react";
import { Link, useLocation } from "react-router-dom";
import {
    BookOpen,
    CalendarDays,
    ChevronLeft,
    ChevronRight,
    ClipboardCheck,
    FileText,
    Flag,
    Layers,
    LayoutDashboard,
    MessageSquare,
    Presentation,
    Settings,
    Users,
    UserCircle,
    BarChart3,
    ClipboardList,
    BrainCircuit
} from "lucide-react";
import { useAuth } from "../../contexts/AuthContext";
import { cn } from "../../lib/utils";
import { UserRole } from "../../types";
import { getRoleLabel } from "../../utils/displayLabels";
import studyNestIcon from "../../assets/studynest-icon.png";
import { Avatar, AvatarFallback, AvatarImage } from "../ui/avatar";
import {
    Tooltip,
    TooltipContent,
    TooltipProvider,
    TooltipTrigger
} from "../ui/tooltip";

interface MenuItem {
    path: string;
    label: string;
    icon: React.ComponentType<{ className?: string }>;
}

const SIDEBAR_COLLAPSE_KEY = "ai_study_sidebar_collapsed";

const menuByRole: Record<UserRole, MenuItem[]> = {
    STUDENT: [
        { path: "/dashboard", label: "Tổng quan", icon: LayoutDashboard },
        { path: "/classes", label: "Lớp học", icon: Users },
        { path: "/calendar", label: "Lịch học", icon: CalendarDays },
        { path: "/assignments", label: "Bài tập", icon: ClipboardList },
        { path: "/tests", label: "Bài kiểm tra", icon: FileText },
        { path: "/messages", label: "Tin nhắn", icon: MessageSquare },
        { path: "/study-plan", label: "Kế hoạch học tập", icon: ClipboardCheck },
        { path: "/ai-materials", label: "Tài liệu AI", icon: BrainCircuit },
        { path: "/flashcards", label: "Flashcards", icon: Layers },
        { path: "/profile", label: "Hồ sơ", icon: UserCircle }
    ],
    TEACHER: [
        { path: "/dashboard", label: "Tổng quan", icon: LayoutDashboard },
        { path: "/my-classes", label: "Lớp của tôi", icon: Users },
        { path: "/assignments", label: "Bài tập", icon: ClipboardList },
        { path: "/tests", label: "Bài kiểm tra", icon: FileText },
        { path: "/calendar", label: "Lịch học", icon: CalendarDays },
        { path: "/meetings", label: "Cuộc họp", icon: Presentation },
        { path: "/messages", label: "Tin nhắn", icon: MessageSquare },
        { path: "/class-statistics", label: "Thống kê lớp", icon: BarChart3 },
        { path: "/profile", label: "Hồ sơ", icon: UserCircle }
    ],
    ADMIN: [
        { path: "/dashboard", label: "Tổng quan", icon: LayoutDashboard },
        { path: "/admin/users", label: "Người dùng", icon: Users },
        { path: "/admin/classes", label: "Lớp học", icon: BookOpen },
        { path: "/admin/reports", label: "Báo cáo & Nhật ký", icon: Flag },
        { path: "/admin/settings", label: "Cấu hình", icon: Settings },
        { path: "/profile", label: "Hồ sơ", icon: UserCircle }
    ]
};

interface SidebarTooltipProps {
    label: string;
    enabled: boolean;
    children: React.ReactElement;
}

const SidebarTooltip: React.FC<SidebarTooltipProps> = ({ label, enabled, children }) => {
    if (!enabled) {
        return children;
    }

    return (
        <Tooltip>
            <TooltipTrigger asChild>{children}</TooltipTrigger>
            <TooltipContent side="right" sideOffset={10} className="font-medium">
                {label}
            </TooltipContent>
        </Tooltip>
    );
};

export const Sidebar: React.FC = () => {
    const location = useLocation();
    const { user } = useAuth();
    const [isCollapsed, setIsCollapsed] = useState<boolean>(() => {
        try {
            return window.localStorage.getItem(SIDEBAR_COLLAPSE_KEY) === "true";
        } catch {
            return false;
        }
    });

    const role: UserRole = user?.role ?? "STUDENT";
    const menuItems = menuByRole[role];
    const roleLabel = getRoleLabel(role);
    const displayName = user?.fullName || user?.email || "Người dùng";

    const initials =
        displayName
            .split(" ")
            .filter(Boolean)
            .slice(-2)
            .map((part) => part[0])
            .join("")
            .toUpperCase() || "ND";

    const sectionTitle =
        role === "TEACHER"
            ? "KHÔNG GIAN GIẢNG DẠY"
            : role === "ADMIN"
            ? "QUẢN TRỊ HỆ THỐNG"
            : "KHÔNG GIAN HỌC TẬP";

    const roleDotClass =
        role === "ADMIN"
            ? "bg-blue-600"
            : role === "TEACHER"
            ? "bg-teal-600"
            : "bg-emerald-600";

    const toggleCollapse = () => {
        setIsCollapsed((prev) => {
            const next = !prev;
            try {
                window.localStorage.setItem(SIDEBAR_COLLAPSE_KEY, String(next));
            } catch {
                // Ignore storage errors in restricted environments
            }
            return next;
        });
    };

    const isActive = (path: string) => {
        if (path === "/dashboard") {
            return (
                location.pathname === "/dashboard" ||
                location.pathname === "/teacher/dashboard" ||
                location.pathname === "/"
            );
        }
        if (path === "/calendar") {
            return location.pathname.startsWith("/calendar") || location.pathname.startsWith("/schedule");
        }
        if (path === "/admin/reports") {
            return (
                location.pathname.startsWith("/admin/reports") ||
                location.pathname.startsWith("/admin/audit-logs")
            );
        }
        return location.pathname.startsWith(path);
    };

    return (
        <TooltipProvider delayDuration={150}>
            <aside
                className={cn(
                    "relative z-30 bg-[#F1F5F9] border-r border-slate-200/90 flex flex-col shrink-0 h-screen sticky top-0 transition-all duration-200",
                    isCollapsed ? "w-[72px]" : "w-64"
                )}
            >
                {/* Collapse / Expand toggle button */}
                <Tooltip>
                    <TooltipTrigger asChild>
                        <button
                            type="button"
                            onClick={toggleCollapse}
                            aria-label={isCollapsed ? "Mở rộng thanh điều hướng" : "Thu gọn thanh điều hướng"}
                            aria-expanded={!isCollapsed}
                            className="absolute -right-3 top-5 z-40 flex h-6 w-6 items-center justify-center rounded-full border border-slate-200/90 bg-white text-slate-500 shadow-sm transition-colors hover:bg-slate-50 hover:text-slate-900"
                        >
                            {isCollapsed ? (
                                <ChevronRight className="h-3.5 w-3.5 shrink-0" />
                            ) : (
                                <ChevronLeft className="h-3.5 w-3.5 shrink-0" />
                            )}
                        </button>
                    </TooltipTrigger>
                    <TooltipContent side="right" sideOffset={8}>
                        {isCollapsed ? "Mở rộng menu" : "Thu gọn menu"}
                    </TooltipContent>
                </Tooltip>

                {/* Logo / Brand Header */}
                <div
                    className={cn(
                        "flex items-center h-16 border-b border-slate-200/80 shrink-0 transition-all duration-200",
                        isCollapsed ? "justify-center px-2" : "gap-3 px-4"
                    )}
                >
                    <SidebarTooltip label="StudyNest" enabled={isCollapsed}>
                        <div className="w-10 h-10 flex items-center justify-center rounded-xl bg-white ring-1 ring-slate-200/90 shadow-sm overflow-hidden p-0.5 shrink-0">
                            <img
                                src={studyNestIcon}
                                alt="StudyNest"
                                className="w-full h-full object-contain"
                            />
                        </div>
                    </SidebarTooltip>
                    {!isCollapsed && (
                        <div className="min-w-0 flex-1">
                            <h1 className="text-sm font-bold tracking-tight text-slate-900 truncate">
                                StudyNest
                            </h1>
                        </div>
                    )}
                </div>

                {/* Navigation Menu */}
                <nav className="flex-1 py-4 px-3 overflow-y-auto">
                    {!isCollapsed ? (
                        <div className="text-[11px] font-semibold uppercase tracking-wider text-slate-400 px-3 mb-2">
                            {sectionTitle}
                        </div>
                    ) : (
                        <div className="mx-2 mb-2 h-px bg-slate-200/80" aria-hidden="true" />
                    )}

                    <div className="space-y-1">
                        {menuItems.map((item) => {
                            const Icon = item.icon;
                            const active = isActive(item.path);

                            return (
                                <SidebarTooltip key={item.path} label={item.label} enabled={isCollapsed}>
                                    <Link
                                        to={item.path}
                                        aria-current={active ? "page" : undefined}
                                        className={cn(
                                            "group relative flex items-center rounded-xl text-sm font-medium transition-all",
                                            isCollapsed ? "justify-center px-2 py-2.5" : "gap-3 px-3 py-2.5",
                                            active
                                                ? "bg-white text-blue-600 font-semibold shadow-sm ring-1 ring-slate-200/80"
                                                : "text-slate-600 hover:bg-slate-200/60 hover:text-slate-900"
                                        )}
                                    >
                                        {active && (
                                            <span
                                                className="absolute left-0 top-1/2 -translate-y-1/2 h-4 w-1 rounded-r-full bg-[#2563EB]"
                                                aria-hidden="true"
                                            />
                                        )}
                                        <Icon
                                            className={cn(
                                                "w-4 h-4 shrink-0 transition-colors",
                                                active
                                                    ? "text-blue-600"
                                                    : "text-slate-500 group-hover:text-slate-900"
                                            )}
                                        />
                                        {!isCollapsed && <span className="truncate">{item.label}</span>}
                                    </Link>
                                </SidebarTooltip>
                            );
                        })}
                    </div>
                </nav>

                {/* Sidebar Footer */}
                <div className="mt-auto p-3 border-t border-slate-200/80 bg-slate-100/80">
                    <SidebarTooltip label={`${displayName} • ${roleLabel}`} enabled={isCollapsed}>
                        <div
                            className={cn(
                                "flex items-center rounded-xl bg-white/80 ring-1 ring-slate-200/80 shadow-sm transition-all",
                                isCollapsed ? "justify-center p-1.5" : "gap-2.5 px-2.5 py-2"
                            )}
                        >
                            <Avatar className="h-8 w-8 shrink-0">
                                <AvatarImage src={user?.avatarUrl ?? undefined} alt={displayName} />
                                <AvatarFallback className="bg-blue-50 text-xs font-semibold text-blue-600">
                                    {initials}
                                </AvatarFallback>
                            </Avatar>
                            {!isCollapsed && (
                                <div className="min-w-0 flex-1">
                                    <p className="truncate text-xs font-semibold text-slate-800">
                                        {displayName}
                                    </p>
                                    <div className="flex items-center gap-1.5 mt-0.5">
                                        <span
                                            className={cn("h-1.5 w-1.5 rounded-full shrink-0", roleDotClass)}
                                            aria-hidden="true"
                                        />
                                        <span className="truncate text-[11px] font-medium text-slate-500">
                                            {roleLabel}
                                        </span>
                                    </div>
                                </div>
                            )}
                        </div>
                    </SidebarTooltip>
                </div>
            </aside>
        </TooltipProvider>
    );
};

export default Sidebar;
