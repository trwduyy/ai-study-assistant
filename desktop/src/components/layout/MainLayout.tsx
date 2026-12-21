import React, { useEffect } from "react";
import { Outlet, useLocation } from "react-router-dom";
import Header from "./Header";
import Sidebar from "./Sidebar";

function getPageTitle(path: string): string {
    if (path === "/" || path === "/dashboard" || path === "/teacher/dashboard") return "Tổng quan";
    if (path.startsWith("/ai-materials/") || path.startsWith("/courses/")) return "Chi tiết khóa học";
    if (path === "/courses" || path === "/ai-materials") return "Tài liệu AI";
    if (path.startsWith("/materials/")) return "Không gian học tập AI";
    if (path.startsWith("/flashcards/") && path.includes("/review")) return "Ôn tập Flashcards";
    if (path === "/flashcards") return "Flashcards";
    if (path.startsWith("/tests/") && path.includes("/take")) return "Làm bài kiểm tra định thời";
    if (path.startsWith("/tests/") && path.includes("/results")) return "Kết quả bài kiểm tra";
    if (path === "/tests") return "Bài kiểm tra";
    if (path.includes("/take")) return "Làm bài thi trắc nghiệm";
    if (path.startsWith("/attempts/")) return "Kết quả bài thi";
    if (path === "/history") return "Lịch sử luyện tập";
    if (path.startsWith("/assignments/") && path.length > 13) return "Chi tiết bài tập";
    if (path === "/assignments") return "Bài tập";
    if (path.startsWith("/classes/") && path.length > 9) return "Chi tiết lớp học";
    if (path === "/classes") return "Lớp học";
    if (path === "/my-classes") return "Lớp của tôi";
    if (path === "/profile") return "Hồ sơ cá nhân";
    if (path.startsWith("/notifications/settings")) return "Cài đặt thông báo";
    if (path.startsWith("/notifications")) return "Thông báo";
    if (path.startsWith("/messages")) return "Tin nhắn";
    if (path.startsWith("/study-plan")) return "Kế hoạch học tập";
    if (path.startsWith("/meetings")) return "Cuộc họp";
    if (path.startsWith("/class-statistics")) return "Thống kê lớp";
    if (path.startsWith("/admin/users")) return "Quản lý người dùng";
    if (path.startsWith("/admin/classes")) return "Quản lý lớp học";
    if (path.startsWith("/admin/reports")) return "Báo cáo & Cấu hình";
    if (path.startsWith("/admin/settings")) return "Cấu hình hệ thống";
    if (path.startsWith("/admin/audit-logs")) return "Nhật ký hệ thống";
    if (path.includes("schedule") || path.includes("calendar")) return "Lịch học";
    if (path.includes("report") || path.includes("statistic")) return "Báo cáo và thống kê";
    return "StudyNest";
}

export const MainLayout: React.FC = () => {
    const location = useLocation();

    useEffect(() => {
        const pageTitle = getPageTitle(location.pathname);
        document.title = pageTitle === "StudyNest" ? "StudyNest" : `${pageTitle} - StudyNest`;
    }, [location.pathname]);

    return (
        <div className="flex min-h-screen bg-slate-50">
            {/* Left navigation sidebar */}
            <Sidebar />

            {/* Main content area */}
            <div className="flex-1 flex flex-col min-w-0 overflow-hidden">
                <Header />

                <main className="flex-1 overflow-y-auto p-6 md:p-8">
                    <div className="max-w-7xl mx-auto">
                        <Outlet />
                    </div>
                </main>
            </div>
        </div>
    );
};

export default MainLayout;
