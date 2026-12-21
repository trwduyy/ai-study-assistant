import React, { useEffect, useRef, useState } from "react";
import { useParams, useNavigate, useSearchParams } from "react-router-dom";
import {
    Users,
    MessageSquare,
    FileText,
    ClipboardList,
    Clock,
    Plus,
    Pin,
    Download,
    Trash2,
    Edit3,
    Check,
    X,
    Lock,
    DoorOpen,
    Archive,
    UserPlus,
    UserMinus,
    LogOut,
    ArrowLeft,
    CheckCircle2,
    AlertCircle,
    Calendar,
    Award,
    Play,
    BarChart3,
    UploadCloud,
    Paperclip,
    Sparkles,
    BrainCircuit,
    Eye,
    RefreshCw
} from "lucide-react";
import { toast } from "sonner";
import { classroomService } from "../services/classroomService";
import { assignmentService } from "../services/assignmentService";
import { testService } from "../services/testService";
import { quizService } from "../services/quizService";
import {
    Classroom,
    ClassRole,
    ClassroomStatus,
    ClassPost,
    ClassMaterial,
    AssignmentSummary,
    ClassTest,
    ClassMember,
    ClassJoinRequest,
    QuizDetail,
    QuizQuestionPreview,
    QuizSummary
} from "../types";
import { useAuth } from "../contexts/AuthContext";
import { useAiJob } from "../hooks/useAiJob";
import { QuizLivePreview } from "../components/ai/QuizLivePreview";
import { Button } from "../components/ui/button";
import { Input } from "../components/ui/input";
import { Badge } from "../components/ui/badge";
import { Card, CardContent, CardHeader, CardTitle } from "../components/ui/card";
import {
    Dialog,
    DialogContent,
    DialogHeader,
    DialogTitle,
    DialogFooter
} from "../components/ui/dialog";
import { LoadingState } from "../components/common/LoadingState";
import { ErrorBanner } from "../components/common/ErrorBanner";
import { EmptyState } from "../components/common/EmptyState";
import { InstructionEditor } from "../components/common/InstructionEditor";
import { QuizEditModal } from "../components/classroom/QuizEditModal";
import { DateTimeInput } from "../components/ui/date-input";
import { formatDate, formatDateTime, formatShortDateTime } from "../utils/dateFormat";
import { getFriendlyErrorMessage } from "../utils/errorMessages";
import {
    formatFileSize,
    formatMimeTypeLabel,
    getClassStatusLabel,
    getQuizDifficultyLabel,
    sortClassMembersByRole
} from "../utils/displayLabels";

type TabKey = "feed" | "materials" | "ai-quiz" | "assignments" | "tests" | "members";

const VALID_TABS: readonly TabKey[] = ["feed", "materials", "ai-quiz", "assignments", "tests", "members"];

const ASSIGNMENT_INSTRUCTION_TEMPLATE = `**1. Yêu cầu nội dung:**
- Trình bày đầy đủ các bước thực hiện và kết quả đạt được.

**2. Quy định nộp bài:**
- Định dạng tệp: PDF hoặc DOCX.
- Đặt tên tệp theo mẫu: \`MSSV_HoTen_BaiTap\`.

**3. Tiêu chí chấm điểm:**
- Nội dung đúng yêu cầu: 70%
- Trình bày rõ ràng, nộp đúng hạn: 30%`;

const ESSAY_TEST_INSTRUCTION_TEMPLATE = `**Câu 1 (5 điểm):**
- Trình bày nội dung trọng tâm và giải thích chi tiết.

**Câu 2 (5 điểm):**
- Phân tích ví dụ minh họa hoặc giải quyết tình huống cụ thể.

> **Lưu ý:** Thí sinh làm bài trong thời gian quy định và kiểm tra kỹ tệp trước khi nộp.`;

function parseTabParam(raw: string | null): TabKey {
    if (raw && (VALID_TABS as readonly string[]).includes(raw)) {
        return raw as TabKey;
    }
    return "feed";
}

export const ClassDetailPage: React.FC = () => {
    const { classId } = useParams<{ classId: string }>();
    const [searchParams] = useSearchParams();
    const numericClassId = Number(classId);
    const navigate = useNavigate();
    const { user } = useAuth();

    const [classroom, setClassroom] = useState<Classroom | null>(null);
    const [activeTab, setActiveTab] = useState<TabKey>(() => parseTabParam(searchParams.get("tab")));

    useEffect(() => {
        const tabFromUrl = searchParams.get("tab");
        if (tabFromUrl && (VALID_TABS as readonly string[]).includes(tabFromUrl)) {
            setActiveTab(tabFromUrl as TabKey);
        }
    }, [searchParams]);
    const [isLoading, setIsLoading] = useState<boolean>(true);
    const [error, setError] = useState<string | null>(null);

    // Permissions
    const isOwner = classroom?.myClassRole === "OWNER_TEACHER";
    const isCoTeacher = classroom?.myClassRole === "CO_TEACHER";
    const isTeacher = isOwner || isCoTeacher || user?.role === "ADMIN";

    // -------------------------------------------------------------------------
    // TAB 1: Bảng tin (Feed)
    // -------------------------------------------------------------------------
    const [posts, setPosts] = useState<ClassPost[]>([]);
    const [isPostsLoading, setIsPostsLoading] = useState<boolean>(false);
    const [isCreatePostOpen, setIsCreatePostOpen] = useState<boolean>(false);
    const [postTitle, setPostTitle] = useState<string>("");
    const [postContent, setPostContent] = useState<string>("");
    const [postPinned, setPostPinned] = useState<boolean>(false);
    const [isPosting, setIsPosting] = useState<boolean>(false);

    // -------------------------------------------------------------------------
    // TAB 2: Tài liệu lớp (Materials)
    // -------------------------------------------------------------------------
    const [materials, setMaterials] = useState<ClassMaterial[]>([]);
    const [isMaterialsLoading, setIsMaterialsLoading] = useState<boolean>(false);
    const [isUploadOpen, setIsUploadOpen] = useState<boolean>(false);
    const [uploadFile, setUploadFile] = useState<File | null>(null);
    const [isUploading, setIsUploading] = useState<boolean>(false);
    const [downloadingMaterialId, setDownloadingMaterialId] = useState<number | null>(null);
    const [deletingMaterialId, setDeletingMaterialId] = useState<number | null>(null);

    // -------------------------------------------------------------------------
    // TAB 3: Bài tập (Assignments)
    // -------------------------------------------------------------------------
    const [assignments, setAssignments] = useState<AssignmentSummary[]>([]);
    const [isAssignmentsLoading, setIsAssignmentsLoading] = useState<boolean>(false);
    const [isCreateAssignmentOpen, setIsCreateAssignmentOpen] = useState<boolean>(false);
    const [assignMode, setAssignMode] = useState<"ESSAY" | "QUIZ">("ESSAY");
    const [selectedAssignQuizId, setSelectedAssignQuizId] = useState<number | "">("");
    const [assignTitle, setAssignTitle] = useState<string>("");
    const [assignInstructions, setAssignInstructions] = useState<string>("");
    const [assignMaxScore, setAssignMaxScore] = useState<number>(10);
    const [assignOpenAt, setAssignOpenAt] = useState<string>("");
    const [assignDueAt, setAssignDueAt] = useState<string>("");
    const [assignAllowLate, setAssignAllowLate] = useState<boolean>(true);
    const [assignShowScore, setAssignShowScore] = useState<boolean>(true);
    const [assignShowAnswers, setAssignShowAnswers] = useState<boolean>(false);
    const [assignFiles, setAssignFiles] = useState<File[]>([]);
    const [isSavingAssignment, setIsSavingAssignment] = useState<boolean>(false);

    // -------------------------------------------------------------------------
    // TAB 4: Bài kiểm tra (Tests)
    // -------------------------------------------------------------------------
    const [tests, setTests] = useState<ClassTest[]>([]);
    const [isTestsLoading, setIsTestsLoading] = useState<boolean>(false);
    const [isCreateTestOpen, setIsCreateTestOpen] = useState<boolean>(false);
    const [testMode, setTestMode] = useState<"QUIZ" | "ESSAY">("QUIZ");
    const [availableQuizzes, setAvailableQuizzes] = useState<QuizSummary[]>([]);
    const [isLoadingQuizzes, setIsLoadingQuizzes] = useState<boolean>(false);
    const [selectedQuizId, setSelectedQuizId] = useState<number | "">("");
    const [testTitle, setTestTitle] = useState<string>("");
    const [testStartAt, setTestStartAt] = useState<string>("");
    const [testEndAt, setTestEndAt] = useState<string>("");
    const [testDuration, setTestDuration] = useState<number>(15);
    const [testMaxAttempts, setTestMaxAttempts] = useState<number>(1);
    const [testShuffle, setTestShuffle] = useState<boolean>(true);
    const [testShowScore, setTestShowScore] = useState<boolean>(true);
    const [testShowAnswers, setTestShowAnswers] = useState<boolean>(false);
    const [essayTestInstructions, setEssayTestInstructions] = useState<string>("");
    const [essayTestMaxScore, setEssayTestMaxScore] = useState<number>(10);
    const [essayTestFiles, setEssayTestFiles] = useState<File[]>([]);
    const [isSavingTest, setIsSavingTest] = useState<boolean>(false);
    const [isImportingQuiz, setIsImportingQuiz] = useState<boolean>(false);
    const [isQuickQuizOpen, setIsQuickQuizOpen] = useState<boolean>(false);
    const [quickQuizTitle, setQuickQuizTitle] = useState<string>("");
    const [quickQuizTopic, setQuickQuizTopic] = useState<string>("");
    const [quickQuizCount, setQuickQuizCount] = useState<number>(10);
    const [quickQuizDifficulty, setQuickQuizDifficulty] = useState<"EASY" | "MEDIUM" | "HARD">("MEDIUM");
    const [quickQuizMaterialIds, setQuickQuizMaterialIds] = useState<number[]>([]);
    const [isSubmittingQuickQuiz, setIsSubmittingQuickQuiz] = useState<boolean>(false);
    const [deletingQuizId, setDeletingQuizId] = useState<number | null>(null);
    const [isPreviewQuizOpen, setIsPreviewQuizOpen] = useState<boolean>(false);
    const [previewQuizSummary, setPreviewQuizSummary] = useState<QuizSummary | null>(null);
    const [previewQuizDetail, setPreviewQuizDetail] = useState<QuizDetail | null>(null);
    const [previewQuizHasAnswers, setPreviewQuizHasAnswers] = useState<boolean>(true);
    const [isLoadingPreviewQuiz, setIsLoadingPreviewQuiz] = useState<boolean>(false);
    const [previewQuizError, setPreviewQuizError] = useState<string | null>(null);
    const [isEditQuizOpen, setIsEditQuizOpen] = useState<boolean>(false);
    const [editingQuizSummary, setEditingQuizSummary] = useState<QuizSummary | null>(null);
    const lastAutoQuickQuizTitleRef = useRef<string>("");
    const quickQuizTitleRef = useRef<string>(quickQuizTitle);
    quickQuizTitleRef.current = quickQuizTitle;
    const pendingQuickQuizTitleRef = useRef<string>("");
    const isCreateAssignmentOpenRef = useRef<boolean>(isCreateAssignmentOpen);
    isCreateAssignmentOpenRef.current = isCreateAssignmentOpen;
    const isCreateTestOpenRef = useRef<boolean>(isCreateTestOpen);
    isCreateTestOpenRef.current = isCreateTestOpen;

    // -------------------------------------------------------------------------
    // TAB 5: Thành viên & Yêu cầu chờ duyệt (Members)
    // -------------------------------------------------------------------------
    const [members, setMembers] = useState<ClassMember[]>([]);
    const [isMembersLoading, setIsMembersLoading] = useState<boolean>(false);
    const [joinRequests, setJoinRequests] = useState<ClassJoinRequest[]>([]);
    const [isAddCoTeacherOpen, setIsAddCoTeacherOpen] = useState<boolean>(false);
    const [coTeacherUserId, setCoTeacherUserId] = useState<string>("");
    const [isAddingCoTeacher, setIsAddingCoTeacher] = useState<boolean>(false);

    // Fetch initial class info
    const fetchClassDetails = async () => {
        if (!numericClassId) return;
        try {
            setIsLoading(true);
            const data = await classroomService.getClassroomDetail(numericClassId);
            setClassroom(data);
            setError(null);
        } catch (err: unknown) {
            setError(getFriendlyErrorMessage(err, "Không thể tải thông tin lớp học."));
        } finally {
            setIsLoading(false);
        }
    };

    useEffect(() => {
        void fetchClassDetails();
    }, [numericClassId]);

    // Tab-specific fetchers
    const fetchPosts = async () => {
        if (!numericClassId) return;
        try {
            setIsPostsLoading(true);
            const res = await classroomService.getPosts(numericClassId);
            setPosts(res.items);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Lỗi tải bảng tin."));
        } finally {
            setIsPostsLoading(false);
        }
    };

    const fetchMaterials = async () => {
        if (!numericClassId) return;
        try {
            setIsMaterialsLoading(true);
            const res = await classroomService.getMaterials(numericClassId);
            setMaterials(res.items);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Lỗi tải tài liệu lớp."));
        } finally {
            setIsMaterialsLoading(false);
        }
    };

    const fetchAssignments = async () => {
        if (!numericClassId) return;
        try {
            setIsAssignmentsLoading(true);
            const res = await assignmentService.getAssignments(numericClassId);
            setAssignments(res.items);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Lỗi tải danh sách bài tập."));
        } finally {
            setIsAssignmentsLoading(false);
        }
    };

    const fetchTests = async () => {
        if (!numericClassId) return;
        try {
            setIsTestsLoading(true);
            const res = await testService.getTests(numericClassId);
            setTests(res.items);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Lỗi tải bài kiểm tra."));
        } finally {
            setIsTestsLoading(false);
        }
    };

    const fetchMembersAndRequests = async () => {
        if (!numericClassId) return;
        try {
            setIsMembersLoading(true);
            const [memsRes, reqsRes] = await Promise.all([
                classroomService.getMembers(numericClassId),
                isTeacher ? classroomService.getJoinRequests(numericClassId, "PENDING") : Promise.resolve({ items: [] })
            ]);
            setMembers(memsRes.items);
            setJoinRequests(reqsRes.items);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Lỗi tải thành viên lớp."));
        } finally {
            setIsMembersLoading(false);
        }
    };

    // Trigger tab fetch on tab change
    useEffect(() => {
        if (!classroom) return;
        if (activeTab === "feed") void fetchPosts();
        if (activeTab === "materials") void fetchMaterials();
        if (activeTab === "ai-quiz") {
            if (!isTeacher) {
                setActiveTab("materials");
                return;
            }
            void fetchMaterials();
            void fetchAvailableQuizzes();
        }
        if (activeTab === "assignments") void fetchAssignments();
        if (activeTab === "tests") void fetchTests();
        if (activeTab === "members") void fetchMembersAndRequests();
    }, [activeTab, classroom]);

    // -------------------------------------------------------------------------
    // Handlers: Posts
    // -------------------------------------------------------------------------
    const handleCreatePost = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!postTitle.trim() || !postContent.trim()) {
            toast.error("Vui lòng nhập tiêu đề và nội dung thông báo.");
            return;
        }

        try {
            setIsPosting(true);
            await classroomService.createPost(numericClassId, {
                title: postTitle.trim(),
                content: postContent.trim(),
                pinned: postPinned
            });
            toast.success("Đã đăng thông báo lên bảng tin!");
            setIsCreatePostOpen(false);
            setPostTitle("");
            setPostContent("");
            setPostPinned(false);
            void fetchPosts();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Đăng bài thất bại."));
        } finally {
            setIsPosting(false);
        }
    };

    const handleTogglePin = async (post: ClassPost) => {
        try {
            await classroomService.pinPost(numericClassId, post.id, {
                pinned: !post.pinned
            });
            toast.success(post.pinned ? "Đã bỏ ghim bài đăng." : "Đã ghim bài đăng lên đầu bảng tin.");
            void fetchPosts();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Thao tác ghim thất bại."));
        }
    };

    const handleDeletePost = async (post: ClassPost) => {
        if (!window.confirm(`Bạn có chắc muốn xóa thông báo "${post.title}" khỏi bảng tin?`)) {
            return;
        }
        try {
            await classroomService.deletePost(numericClassId, post.id);
            setPosts((prev) => prev.filter((item) => item.id !== post.id));
            toast.success("Đã xóa thông báo khỏi bảng tin.");
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể xóa thông báo."));
        }
    };

    // -------------------------------------------------------------------------
    // Handlers: Materials
    // -------------------------------------------------------------------------
    const handleUploadMaterial = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!uploadFile) {
            toast.error("Vui lòng chọn tệp tài liệu cần tải lên.");
            return;
        }

        if (uploadFile.size > 20 * 1024 * 1024) {
            toast.error("Dung lượng tệp vượt quá giới hạn 20MB.");
            return;
        }

        try {
            setIsUploading(true);
            await classroomService.uploadMaterial(numericClassId, uploadFile);
            toast.success("Tải tài liệu lên lớp học thành công!");
            setIsUploadOpen(false);
            setUploadFile(null);
            void fetchMaterials();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Tải tài liệu thất bại."));
        } finally {
            setIsUploading(false);
        }
    };

    const handleDownloadMaterial = async (mat: ClassMaterial) => {
        try {
            setDownloadingMaterialId(mat.id);
            await classroomService.downloadMaterial(mat.id, mat.fileName);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể tải tệp tài liệu."));
        } finally {
            setDownloadingMaterialId(null);
        }
    };

    const handleDeleteMaterial = async (mat: ClassMaterial) => {
        if (!window.confirm(`Bạn có chắc chắn muốn xóa tài liệu "${mat.fileName}"?`)) {
            return;
        }
        try {
            setDeletingMaterialId(mat.id);
            await classroomService.deleteMaterial(mat.id);
            toast.success("Đã xóa tài liệu khỏi lớp học.");
            void fetchMaterials();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể xóa tài liệu."));
        } finally {
            setDeletingMaterialId(null);
        }
    };

    // -------------------------------------------------------------------------
    // Handlers: Assignments
    // -------------------------------------------------------------------------
    const handleOpenCreateAssignment = async () => {
        setIsCreateAssignmentOpen(true);
        setAssignMode("ESSAY");
        setSelectedAssignQuizId("");
        setIsQuickQuizOpen(false);
        if (materials.length === 0) {
            void fetchMaterials();
        }
        if (availableQuizzes.length === 0) {
            await fetchAvailableQuizzes();
        }
    };

    const handleDownloadQuizTemplate = () => {
        const header = "question,option_a,option_b,option_c,option_d,correct,explanation";
        const rows = [
            '"Mô hình thác nước (Waterfall) phù hợp nhất với loại dự án nào?","Yêu cầu thay đổi liên tục","Yêu cầu rõ ràng và ít thay đổi ngay từ đầu","Dự án nghiên cứu chưa rõ mục tiêu","Dự án không có thời hạn","B","Waterfall đi tuần tự từng pha nên phù hợp khi yêu cầu đã rõ ràng."',
            '"WBS là viết tắt của cụm từ nào?","Work Breakdown Structure","Weekly Budget Summary","Web Backend Service","Workflow Build System","A","WBS giúp phân rã phạm vi dự án thành các gói công việc nhỏ."',
            '"Những yếu tố nào nằm trong tam giác ràng buộc dự án? (chọn nhiều)","Phạm vi (Scope)","Thời gian (Time)","Chi phí (Cost)","Màu sắc giao diện","A,B,C","Tam giác quản lý dự án truyền thống gồm Phạm vi, Thời gian và Chi phí."'
        ];
        const csvContent = "\uFEFF" + [header, ...rows].join("\r\n");
        const blob = new Blob([csvContent], { type: "text/csv;charset=utf-8;" });
        const url = window.URL.createObjectURL(blob);
        const link = document.createElement("a");
        link.href = url;
        link.download = "mau_cau_hoi_quiz.csv";
        document.body.appendChild(link);
        link.click();
        link.remove();
        window.URL.revokeObjectURL(url);
    };

    const handleImportQuizFile = async (
        e: React.ChangeEvent<HTMLInputElement>,
        target: "assignment" | "test"
    ) => {
        const file = e.target.files?.[0];
        e.target.value = "";
        if (!file) return;

        try {
            setIsImportingQuiz(true);
            const fallbackTitle = target === "assignment" ? assignTitle : testTitle;
            const imported = await classroomService.importQuizForClass(
                numericClassId,
                file,
                fallbackTitle.trim() || undefined
            );
            setAvailableQuizzes((prev) => [imported, ...prev]);
            if (target === "assignment") {
                setSelectedAssignQuizId(imported.id);
                if (!assignTitle.trim()) setAssignTitle(imported.title);
            } else {
                setSelectedQuizId(imported.id);
                if (!testTitle.trim()) setTestTitle(imported.title);
            }
            toast.success(`Đã import bộ câu hỏi "${imported.title}" (${imported.questionCount} câu)!`);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Import tệp câu hỏi Quiz thất bại."));
        } finally {
            setIsImportingQuiz(false);
        }
    };

    const handleCreateAssignment = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!assignTitle.trim() || !assignDueAt) {
            toast.error("Vui lòng nhập tiêu đề và hạn nộp bài.");
            return;
        }
        if (assignMode === "QUIZ" && !selectedAssignQuizId) {
            toast.error("Vui lòng chọn bộ câu hỏi Quiz.");
            return;
        }

        try {
            setIsSavingAssignment(true);
            const nowIso = new Date().toISOString();
            await assignmentService.createAssignment(
                numericClassId,
                {
                    title: assignTitle.trim(),
                    instructions: assignInstructions.trim(),
                    assignmentType: assignMode,
                    quizId: assignMode === "QUIZ" ? Number(selectedAssignQuizId) : undefined,
                    maxScore: Number(assignMaxScore) || 10,
                    openAt: assignOpenAt ? new Date(assignOpenAt).toISOString() : nowIso,
                    dueAt: new Date(assignDueAt).toISOString(),
                    allowLate: assignAllowLate,
                    maxSubmissions: 1,
                    showScore: assignShowScore,
                    showAnswers: assignShowAnswers
                },
                assignMode === "ESSAY" ? assignFiles : []
            );
            toast.success("Tạo bài tập thành công!");
            setIsCreateAssignmentOpen(false);
            setAssignMode("ESSAY");
            setSelectedAssignQuizId("");
            setAssignTitle("");
            setAssignInstructions("");
            setAssignMaxScore(10);
            setAssignOpenAt("");
            setAssignDueAt("");
            setAssignShowScore(true);
            setAssignShowAnswers(false);
            setAssignFiles([]);
            void fetchAssignments();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Tạo bài tập thất bại."));
        } finally {
            setIsSavingAssignment(false);
        }
    };

    const handleDeleteAssignment = async (assignment: AssignmentSummary, e: React.MouseEvent) => {
        e.stopPropagation();
        if (!window.confirm(`Bạn có chắc chắn muốn xóa bài tập "${assignment.title}" không?`)) return;

        try {
            await assignmentService.deleteAssignment(assignment.id);
            toast.success("Đã xóa bài tập.");
            void fetchAssignments();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Xóa bài tập thất bại."));
        }
    };

    // -------------------------------------------------------------------------
    // Handlers: Tests
    // -------------------------------------------------------------------------
    const fetchAvailableQuizzes = async (): Promise<QuizSummary[]> => {
        if (!numericClassId) return [];
        try {
            setIsLoadingQuizzes(true);
            const res = await classroomService.listClassQuizzes(numericClassId, 0, 50);
            const items = res.items || [];
            setAvailableQuizzes(items);
            return items;
        } catch {
            toast.error("Không thể tải danh sách bộ câu hỏi Quiz.");
            return [];
        } finally {
            setIsLoadingQuizzes(false);
        }
    };

    const handleOpenCreateTestWithQuiz = async (preselectedQuiz?: QuizSummary) => {
        setIsCreateTestOpen(true);
        setTestMode("QUIZ");
        setIsQuickQuizOpen(false);
        if (materials.length === 0) {
            void fetchMaterials();
        }
        if (preselectedQuiz) {
            setSelectedQuizId(preselectedQuiz.id);
            setTestTitle(preselectedQuiz.title);
            if (availableQuizzes.length === 0) {
                void fetchAvailableQuizzes();
            }
            return;
        }
        const items = await fetchAvailableQuizzes();
        if (items.length > 0) {
            setSelectedQuizId(items[0].id);
            setTestTitle(items[0].title);
        } else {
            setSelectedQuizId("");
        }
    };

    const handleOpenCreateTest = async () => {
        await handleOpenCreateTestWithQuiz();
    };

    const handleToggleQuickQuizMaterial = (materialId: number, checked: boolean) => {
        setQuickQuizMaterialIds((prev) =>
            checked ? (prev.includes(materialId) ? prev : [...prev, materialId]) : prev.filter((id) => id !== materialId)
        );
    };

    useEffect(() => {
        const firstSelectedId = quickQuizMaterialIds[0];
        const firstMaterial =
            firstSelectedId !== undefined
                ? materials.find((m) => m.id === firstSelectedId)
                : undefined;
        const nextSuggestedTitle = firstMaterial
            ? `Quiz - ${firstMaterial.fileName.replace(/\.[^.]+$/, "")}`
            : "";

        const currentTitle = quickQuizTitleRef.current;
        const shouldAutoUpdate =
            !currentTitle.trim() || currentTitle === lastAutoQuickQuizTitleRef.current;

        if (shouldAutoUpdate && currentTitle !== nextSuggestedTitle) {
            setQuickQuizTitle(nextSuggestedTitle);
        }
        lastAutoQuickQuizTitleRef.current = nextSuggestedTitle;
    }, [quickQuizMaterialIds, materials]);

    const quickQuizJob = useAiJob<QuizQuestionPreview>(null, {
        onCompleted: async (completedJob) => {
            const createdQuizId = completedJob.resultId ?? null;
            const targetTitle = pendingQuickQuizTitleRef.current;
            const items = await fetchAvailableQuizzes();
            const matched =
                (createdQuizId ? items.find((q) => q.id === createdQuizId) : undefined) ||
                (targetTitle ? items.find((q) => q.title === targetTitle) : undefined) ||
                items[0];
            if (matched) {
                setSelectedQuizId(matched.id);
                setTestTitle(matched.title);
                if (isCreateAssignmentOpenRef.current) {
                    setSelectedAssignQuizId(matched.id);
                    setAssignTitle(matched.title);
                }
            }
            toast.success(
                "Đã tạo bộ câu hỏi Quiz từ tài liệu lớp!",
                matched
                    ? {
                          action: {
                              label: "Xem câu hỏi",
                              onClick: () => void handleOpenPreviewQuiz(matched)
                          }
                      }
                    : undefined
            );
            const shouldAutoPreview =
                Boolean(matched) && !isCreateAssignmentOpenRef.current && !isCreateTestOpenRef.current;
            setIsQuickQuizOpen(false);
            setQuickQuizTitle("");
            setQuickQuizTopic("");
            setQuickQuizMaterialIds([]);
            lastAutoQuickQuizTitleRef.current = "";
            pendingQuickQuizTitleRef.current = "";
            if (shouldAutoPreview && matched) {
                void handleOpenPreviewQuiz(matched);
            }
        },
        onError: (errMsg) => {
            toast.error(getFriendlyErrorMessage(errMsg, "Tạo Quiz từ tài liệu lớp thất bại."));
        }
    });

    const isGeneratingQuickQuiz = isSubmittingQuickQuiz || quickQuizJob.isLoading;

    const handleGenerateQuizFromClassMaterials = async () => {
        if (quickQuizMaterialIds.length === 0) {
            toast.error("Vui lòng chọn ít nhất một tài liệu lớp để tạo Quiz.");
            return;
        }
        if (!quickQuizTitle.trim()) {
            toast.error("Vui lòng nhập tiêu đề cho bộ câu hỏi Quiz.");
            return;
        }

        try {
            setIsSubmittingQuickQuiz(true);
            const trimmedTitle = quickQuizTitle.trim();
            pendingQuickQuizTitleRef.current = trimmedTitle;
            const accepted = await classroomService.generateQuizFromMaterials(numericClassId, {
                classMaterialIds: quickQuizMaterialIds,
                title: trimmedTitle,
                topic: quickQuizTopic.trim() || undefined,
                questionCount: Number(quickQuizCount) || 10,
                difficulty: quickQuizDifficulty
            });
            quickQuizJob.startJob(accepted.jobId);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Tạo Quiz từ tài liệu lớp thất bại."));
        } finally {
            setIsSubmittingQuickQuiz(false);
        }
    };

    const handleOpenPreviewQuiz = async (quiz: QuizSummary) => {
        setPreviewQuizSummary(quiz);
        setPreviewQuizDetail(null);
        setPreviewQuizHasAnswers(true);
        setPreviewQuizError(null);
        setIsPreviewQuizOpen(true);
        try {
            setIsLoadingPreviewQuiz(true);
            const { detail, answersAvailable } = await quizService.previewQuiz(quiz.id);
            setPreviewQuizDetail(detail);
            setPreviewQuizHasAnswers(answersAvailable);
        } catch (err: unknown) {
            setPreviewQuizError(
                getFriendlyErrorMessage(err, "Không thể tải nội dung bộ câu hỏi Quiz.")
            );
        } finally {
            setIsLoadingPreviewQuiz(false);
        }
    };

    const handleOpenEditQuiz = (quiz: QuizSummary) => {
        setEditingQuizSummary(quiz);
        setIsEditQuizOpen(true);
    };

    const handleQuizUpdated = (updated: QuizSummary) => {
        setAvailableQuizzes((prev) =>
            prev.map((q) => (q.id === updated.id ? { ...q, ...updated } : q))
        );
        if (previewQuizSummary?.id === updated.id) {
            setPreviewQuizSummary(updated);
            if (isPreviewQuizOpen) {
                void handleOpenPreviewQuiz(updated);
            }
        }
    };

    const handleDeleteQuiz = async (quiz: QuizSummary) => {
        if (!window.confirm(`Bạn có chắc chắn muốn xóa bộ câu hỏi "${quiz.title}" không?`)) {
            return;
        }
        try {
            setDeletingQuizId(quiz.id);
            await quizService.deleteQuiz(quiz.id);
            setAvailableQuizzes((prev) => prev.filter((q) => q.id !== quiz.id));
            if (selectedQuizId === quiz.id) {
                setSelectedQuizId("");
            }
            toast.success("Đã xóa bộ câu hỏi Quiz.");
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Không thể xóa bộ câu hỏi Quiz."));
        } finally {
            setDeletingQuizId(null);
        }
    };

    const handleCreateTest = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!testTitle.trim() || !testStartAt || !testEndAt) {
            toast.error("Vui lòng điền đầy đủ tiêu đề và khung giờ kiểm tra.");
            return;
        }
        if (testMode === "QUIZ" && !selectedQuizId) {
            toast.error("Vui lòng chọn bộ câu hỏi Quiz.");
            return;
        }
        if (testMode === "ESSAY" && !essayTestInstructions.trim() && essayTestFiles.length === 0) {
            toast.error("Vui lòng nhập đề bài tự luận hoặc đính kèm tệp đề bài.");
            return;
        }

        try {
            setIsSavingTest(true);
            if (testMode === "QUIZ") {
                await testService.createTest(numericClassId, {
                    testType: "QUIZ",
                    quizId: Number(selectedQuizId),
                    title: testTitle.trim(),
                    startAt: new Date(testStartAt).toISOString(),
                    endAt: new Date(testEndAt).toISOString(),
                    durationMinutes: Number(testDuration) || 15,
                    maxAttempts: Number(testMaxAttempts) || 1,
                    shuffleQuestions: testShuffle,
                    showScore: testShowScore,
                    showAnswers: testShowAnswers
                });
                toast.success("Tạo bài kiểm tra trắc nghiệm thành công!");
                setIsCreateTestOpen(false);
                setTestTitle("");
                setTestStartAt("");
                setTestEndAt("");
                setTestShowScore(true);
                setTestShowAnswers(false);
                void fetchTests();
            } else {
                await testService.createTest(
                    numericClassId,
                    {
                        testType: "ESSAY",
                        title: testTitle.trim(),
                        instructions: essayTestInstructions.trim(),
                        maxScore: Number(essayTestMaxScore) || 10,
                        startAt: new Date(testStartAt).toISOString(),
                        endAt: new Date(testEndAt).toISOString(),
                        durationMinutes: Number(testDuration) || 60,
                        maxAttempts: 1,
                        shuffleQuestions: false,
                        showScore: testShowScore,
                        showAnswers: testShowAnswers
                    },
                    essayTestFiles
                );
                toast.success("Tạo bài kiểm tra tự luận thành công!");
                setIsCreateTestOpen(false);
                setTestTitle("");
                setTestStartAt("");
                setTestEndAt("");
                setEssayTestInstructions("");
                setEssayTestMaxScore(10);
                setEssayTestFiles([]);
                setTestShowScore(true);
                setTestShowAnswers(false);
                void fetchTests();
            }
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Tạo bài kiểm tra thất bại."));
        } finally {
            setIsSavingTest(false);
        }
    };

    const handleDeleteTest = async (testId: number, title: string, e: React.MouseEvent) => {
        e.stopPropagation();
        if (!window.confirm(`Bạn có chắc muốn xóa bài kiểm tra "${title}" không?`)) return;

        try {
            await testService.deleteTest(testId);
            toast.success("Đã xóa bài kiểm tra.");
            void fetchTests();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Xóa bài kiểm tra thất bại."));
        }
    };

    // -------------------------------------------------------------------------
    // Handlers: Members & Join Requests
    // -------------------------------------------------------------------------
    const handleDecideRequest = async (reqId: number, decision: "APPROVED" | "REJECTED") => {
        let reason: string | null = null;
        if (decision === "REJECTED") {
            const input = window.prompt("Nhập lý do từ chối (tùy chọn):");
            if (input === null) return;
            reason = input.trim() || null;
        }

        try {
            await classroomService.decideJoinRequest(numericClassId, reqId, {
                decision,
                rejectionReason: reason
            });
            toast.success(decision === "APPROVED" ? "Đã duyệt sinh viên vào lớp!" : "Đã từ chối yêu cầu.");
            void fetchMembersAndRequests();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Thao tác xét duyệt thất bại."));
        }
    };

    const handleAddCoTeacher = async (e: React.FormEvent) => {
        e.preventDefault();
        const uid = Number(coTeacherUserId);
        if (!uid) {
            toast.error("Vui lòng nhập mã giảng viên hợp lệ.");
            return;
        }

        try {
            setIsAddingCoTeacher(true);
            await classroomService.addCoTeacher(numericClassId, { userId: uid });
            toast.success("Đã thêm giảng viên đồng giảng dạy!");
            setIsAddCoTeacherOpen(false);
            setCoTeacherUserId("");
            void fetchMembersAndRequests();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Thêm đồng giảng dạy thất bại."));
        } finally {
            setIsAddingCoTeacher(false);
        }
    };

    const handleRemoveMember = async (member: ClassMember) => {
        if (!window.confirm(`Bạn có chắc chắn muốn gỡ thành viên "${member.fullName}" khỏi lớp không?`)) return;

        try {
            await classroomService.removeMember(numericClassId, member.userId);
            toast.success("Đã gỡ thành viên khỏi lớp.");
            void fetchMembersAndRequests();
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Gỡ thành viên thất bại."));
        }
    };

    const handleLeaveClass = async () => {
        if (!window.confirm("Bạn có chắc muốn rời khỏi lớp học này? Bạn sẽ mất quyền xem tài liệu, bài tập và nhóm trò chuyện của lớp.")) {
            return;
        }

        try {
            await classroomService.leaveClassroom(numericClassId);
            toast.success("Bạn đã rời khỏi lớp học.");
            navigate("/classes");
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Rời lớp thất bại."));
        }
    };

    const handleChangeStatus = async (newStatus: ClassroomStatus) => {
        if (!classroom) return;
        try {
            const updated = await classroomService.updateStatus(classroom.id, {
                status: newStatus,
                version: classroom.version
            });
            setClassroom(updated);
            toast.success(`Đã đổi trạng thái lớp sang "${getClassStatusLabel(newStatus)}".`);
        } catch (err: unknown) {
            toast.error(getFriendlyErrorMessage(err, "Đổi trạng thái lớp thất bại."));
        }
    };

    if (isLoading) {
        return <LoadingState label="Đang tải dữ liệu lớp học..." />;
    }

    if (error || !classroom) {
        return (
            <ErrorBanner
                title="Lỗi tải lớp học"
                message={error || "Không tìm thấy thông tin lớp học."}
                onRetry={fetchClassDetails}
            />
        );
    }

    return (
        <div className="space-y-6">
            {/* Navigation & Header */}
            <div className="space-y-3 pb-4 border-b border-border">
                <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => navigate("/classes")}
                    className="gap-1.5 text-xs text-slate-500 hover:text-slate-800 -ml-2 h-8"
                >
                    <ArrowLeft className="w-4 h-4 shrink-0" />
                    Quay lại danh sách lớp
                </Button>

                <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
                    <div className="space-y-1 min-w-0 flex-1">
                        <div className="flex items-center gap-2 flex-wrap">
                            <span className="text-xs font-bold uppercase tracking-wider text-primary">
                                {classroom.subject}
                            </span>
                            <Badge
                                variant={classroom.status === "OPEN" ? "success" : classroom.status === "CLOSED" ? "warning" : "outline"}
                                className="text-xs whitespace-nowrap shrink-0"
                            >
                                {classroom.status === "OPEN" ? "Đang mở" : classroom.status === "CLOSED" ? "Đã đóng" : "Lưu trữ"}
                            </Badge>
                        </div>
                        <h1 className="text-2xl font-bold tracking-tight text-foreground">
                            {classroom.name}
                        </h1>
                        <p className="text-xs text-slate-500">
                            Giảng viên phụ trách: <strong className="text-slate-700">{classroom.ownerName}</strong> • Mã lớp:{" "}
                            <span className="font-mono font-bold text-slate-800 bg-slate-100 px-1.5 py-0.5 rounded">
                                {classroom.code}
                            </span>
                        </p>
                    </div>

                    {/* Teacher Class Actions / Student Leave */}
                    <div className="flex items-center gap-2 shrink-0">
                        {isOwner && (
                            <div className="flex items-center gap-1.5 bg-slate-50 border border-slate-200 p-1 rounded-lg text-xs">
                                <span className="text-slate-500 px-1 whitespace-nowrap">Trạng thái:</span>
                                <button
                                    onClick={() => handleChangeStatus("OPEN")}
                                    className={`px-2 py-1 rounded font-medium whitespace-nowrap transition-colors ${
                                        classroom.status === "OPEN" ? "bg-emerald-600 text-white" : "text-slate-600 hover:text-slate-900"
                                    }`}
                                >
                                    Mở
                                </button>
                                <button
                                    onClick={() => handleChangeStatus("CLOSED")}
                                    className={`px-2 py-1 rounded font-medium whitespace-nowrap transition-colors ${
                                        classroom.status === "CLOSED" ? "bg-amber-600 text-white" : "text-slate-600 hover:text-slate-900"
                                    }`}
                                >
                                    Đóng
                                </button>
                                <button
                                    onClick={() => handleChangeStatus("ARCHIVED")}
                                    className={`px-2 py-1 rounded font-medium whitespace-nowrap transition-colors ${
                                        classroom.status === "ARCHIVED" ? "bg-slate-700 text-white" : "text-slate-600 hover:text-slate-900"
                                    }`}
                                >
                                    Lưu trữ
                                </button>
                            </div>
                        )}

                        {!isOwner && (
                            <Button
                                variant="outline"
                                size="sm"
                                onClick={handleLeaveClass}
                                className="text-xs text-rose-600 hover:bg-rose-50 border-rose-200 gap-1.5 h-9"
                            >
                                <LogOut className="w-3.5 h-3.5 shrink-0" />
                                Rời lớp
                            </Button>
                        )}
                    </div>
                </div>
            </div>

            {/* 5 Tabs Header */}
            <div className="flex border-b border-slate-200 space-x-1 sm:space-x-4 overflow-x-auto text-sm font-semibold">
                <button
                    onClick={() => setActiveTab("feed")}
                    className={`py-3 px-3.5 border-b-2 inline-flex items-center gap-2 transition-colors whitespace-nowrap shrink-0 ${
                        activeTab === "feed"
                            ? "border-primary text-primary"
                            : "border-transparent text-slate-500 hover:text-slate-800"
                    }`}
                >
                    <MessageSquare className="w-4 h-4 shrink-0" />
                    <span>Bảng tin</span>
                </button>
                <button
                    onClick={() => setActiveTab("materials")}
                    className={`py-3 px-3.5 border-b-2 inline-flex items-center gap-2 transition-colors whitespace-nowrap shrink-0 ${
                        activeTab === "materials"
                            ? "border-primary text-primary"
                            : "border-transparent text-slate-500 hover:text-slate-800"
                    }`}
                >
                    <FileText className="w-4 h-4 shrink-0" />
                    <span>Tài liệu lớp</span>
                </button>
                {isTeacher && (
                    <button
                        onClick={() => setActiveTab("ai-quiz")}
                        className={`py-3 px-3.5 border-b-2 inline-flex items-center gap-2 transition-colors whitespace-nowrap shrink-0 ${
                            activeTab === "ai-quiz"
                                ? "border-primary text-primary"
                                : "border-transparent text-slate-500 hover:text-slate-800"
                        }`}
                    >
                        <BrainCircuit className="w-4 h-4 shrink-0" />
                        <span>Tài liệu AI & Quiz</span>
                    </button>
                )}
                <button
                    onClick={() => setActiveTab("assignments")}
                    className={`py-3 px-3.5 border-b-2 inline-flex items-center gap-2 transition-colors whitespace-nowrap shrink-0 ${
                        activeTab === "assignments"
                            ? "border-primary text-primary"
                            : "border-transparent text-slate-500 hover:text-slate-800"
                    }`}
                >
                    <ClipboardList className="w-4 h-4 shrink-0" />
                    <span>Bài tập</span>
                </button>
                <button
                    onClick={() => setActiveTab("tests")}
                    className={`py-3 px-3.5 border-b-2 inline-flex items-center gap-2 transition-colors whitespace-nowrap shrink-0 ${
                        activeTab === "tests"
                            ? "border-primary text-primary"
                            : "border-transparent text-slate-500 hover:text-slate-800"
                    }`}
                >
                    <Clock className="w-4 h-4 shrink-0" />
                    <span>Bài kiểm tra</span>
                </button>
                <button
                    onClick={() => setActiveTab("members")}
                    className={`py-3 px-3.5 border-b-2 inline-flex items-center gap-2 transition-colors whitespace-nowrap shrink-0 ${
                        activeTab === "members"
                            ? "border-primary text-primary"
                            : "border-transparent text-slate-500 hover:text-slate-800"
                    }`}
                >
                    <Users className="w-4 h-4 shrink-0" />
                    <span>Thành viên</span>
                    {joinRequests.length > 0 && isTeacher && (
                        <span className="w-5 h-5 rounded-full bg-amber-500 text-white text-[10px] flex items-center justify-center font-bold shrink-0">
                            {joinRequests.length}
                        </span>
                    )}
                </button>
            </div>

            {/* TAB CONTENT */}

            {/* 1. BẢNG TIN */}
            {activeTab === "feed" && (
                <div className="space-y-5">
                    {isTeacher && (
                        <div className="flex justify-end">
                            <Button
                                onClick={() => setIsCreatePostOpen(true)}
                                className="gap-2 text-xs"
                            >
                                <Plus className="w-4 h-4 shrink-0" />
                                Đăng thông báo mới
                            </Button>
                        </div>
                    )}

                    {isPostsLoading ? (
                        <LoadingState label="Đang tải thông báo..." />
                    ) : posts.length === 0 ? (
                        <EmptyState
                            icon={<MessageSquare className="w-10 h-10 text-slate-300" />}
                            title="Bảng tin chưa có bài đăng"
                            description="Giảng viên sẽ thông báo lịch học, dặn dò bài tập hoặc tài liệu tại đây."
                        />
                    ) : (
                        <div className="space-y-4">
                            {posts.map((post) => (
                                <Card
                                    key={post.id}
                                    className={`border-slate-200 shadow-sm ${
                                        post.pinned ? "border-l-4 border-l-amber-500 bg-amber-50/20" : ""
                                    }`}
                                >
                                    <CardContent className="p-5 space-y-3">
                                        <div className="flex items-start justify-between gap-3">
                                            <div className="space-y-1 min-w-0 flex-1">
                                                <div className="flex items-center gap-2 flex-wrap">
                                                    {post.pinned && (
                                                        <Badge
                                                            variant="warning"
                                                            icon={<Pin className="w-3 h-3 fill-amber-600" />}
                                                            className="gap-1 text-[11px] font-semibold whitespace-nowrap shrink-0"
                                                        >
                                                            Đã ghim
                                                        </Badge>
                                                    )}
                                                    <h3 className="font-bold text-base text-slate-900">
                                                        {post.title}
                                                    </h3>
                                                </div>
                                                <p className="text-xs text-slate-500">
                                                    Đăng bởi <strong>{post.authorName}</strong> •{" "}
                                                    {formatShortDateTime(post.createdAt)}
                                                </p>
                                            </div>

                                            {isTeacher && (
                                                <div className="flex items-center gap-1 shrink-0">
                                                    <Button
                                                        size="sm"
                                                        variant="ghost"
                                                        onClick={() => handleTogglePin(post)}
                                                        className="text-xs text-slate-500 hover:text-amber-600 gap-1 h-8"
                                                    >
                                                        <Pin className={`w-3.5 h-3.5 shrink-0 ${post.pinned ? "fill-amber-600 text-amber-600" : ""}`} />
                                                        <span>{post.pinned ? "Bỏ ghim" : "Ghim"}</span>
                                                    </Button>
                                                    <Button
                                                        size="sm"
                                                        variant="ghost"
                                                        onClick={() => void handleDeletePost(post)}
                                                        className="text-xs text-slate-500 hover:text-rose-600 gap-1 h-8"
                                                    >
                                                        <Trash2 className="w-3.5 h-3.5 shrink-0" />
                                                        <span>Xóa</span>
                                                    </Button>
                                                </div>
                                            )}
                                        </div>

                                        <p className="text-sm text-slate-700 whitespace-pre-line leading-relaxed">
                                            {post.content}
                                        </p>
                                    </CardContent>
                                </Card>
                            ))}
                        </div>
                    )}
                </div>
            )}

            {/* 2. TÀI LIỆU LỚP */}
            {activeTab === "materials" && (
                <div className="space-y-5">
                    {isTeacher && (
                        <div className="flex flex-wrap items-center justify-end gap-2">
                            {materials.length > 0 && (
                                <Button
                                    variant="outline"
                                    onClick={() => setActiveTab("ai-quiz")}
                                    className="gap-2 text-xs text-primary border-primary/30 hover:bg-primary/5"
                                >
                                    <Sparkles className="w-4 h-4 shrink-0" />
                                    Tạo Quiz AI từ tài liệu
                                </Button>
                            )}
                            <Button
                                onClick={() => setIsUploadOpen(true)}
                                className="gap-2 text-xs"
                            >
                                <UploadCloud className="w-4 h-4 shrink-0" />
                                Tải tài liệu lên lớp
                            </Button>
                        </div>
                    )}

                    {isMaterialsLoading ? (
                        <LoadingState label="Đang tải tài liệu..." />
                    ) : materials.length === 0 ? (
                        <EmptyState
                            icon={<FileText className="w-10 h-10 text-slate-300" />}
                            title="Chưa có tài liệu học tập"
                            description="Tài liệu bài giảng (.pdf, .docx, .txt) do giảng viên tải lên sẽ xuất hiện tại đây."
                        />
                    ) : (
                        <Card className="border-slate-200 shadow-sm overflow-hidden">
                            <div className="overflow-x-auto">
                                <table className="w-full text-sm text-left">
                                    <thead className="bg-slate-50 text-slate-700 text-xs uppercase font-semibold border-b border-slate-200">
                                        <tr>
                                            <th className="py-3 px-4">Tên tệp</th>
                                            <th className="py-3 px-4">Định dạng</th>
                                            <th className="py-3 px-4">Dung lượng</th>
                                            <th className="py-3 px-4">Người tải</th>
                                            <th className="py-3 px-4">Ngày tải</th>
                                            <th className="py-3 px-4 text-right">{isTeacher ? "Thao tác" : "Tải về"}</th>
                                        </tr>
                                    </thead>
                                    <tbody className="divide-y divide-slate-100">
                                        {materials.map((mat) => (
                                            <tr key={mat.id} className="hover:bg-slate-50/80 transition-colors">
                                                <td className="py-3 px-4 font-semibold text-slate-900">
                                                    <div className="flex items-center gap-2 min-w-0">
                                                        <Paperclip className="w-4 h-4 text-slate-400 shrink-0" />
                                                        <span className="truncate max-w-sm min-w-0">{mat.fileName}</span>
                                                    </div>
                                                </td>
                                                <td className="py-3 px-4 text-xs text-slate-500">
                                                    {formatMimeTypeLabel(mat.mimeType)}
                                                </td>
                                                <td className="py-3 px-4 text-xs text-slate-500 whitespace-nowrap tabular-nums">
                                                    {formatFileSize(mat.sizeBytes)}
                                                </td>
                                                <td className="py-3 px-4 text-xs text-slate-600">
                                                    {mat.uploaderName}
                                                </td>
                                                <td className="py-3 px-4 text-xs text-slate-500">
                                                    {formatDate(mat.createdAt)}
                                                </td>
                                                <td className="py-3 px-4 text-right">
                                                    <div className="inline-flex items-center justify-end gap-1">
                                                        <button
                                                            type="button"
                                                            onClick={() => void handleDownloadMaterial(mat)}
                                                            disabled={downloadingMaterialId === mat.id}
                                                            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold text-primary hover:bg-primary/10 whitespace-nowrap transition-colors disabled:opacity-50"
                                                        >
                                                            <Download className="w-3.5 h-3.5 shrink-0" />
                                                            {downloadingMaterialId === mat.id ? "Đang tải..." : "Tải tệp"}
                                                        </button>
                                                        {isTeacher && (
                                                            <button
                                                                type="button"
                                                                onClick={() => void handleDeleteMaterial(mat)}
                                                                disabled={deletingMaterialId === mat.id}
                                                                className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-semibold text-rose-600 hover:bg-rose-50 whitespace-nowrap transition-colors disabled:opacity-50"
                                                            >
                                                                <Trash2 className="w-3.5 h-3.5 shrink-0" />
                                                                {deletingMaterialId === mat.id ? "Đang xóa..." : "Xóa"}
                                                            </button>
                                                        )}
                                                    </div>
                                                </td>
                                            </tr>
                                        ))}
                                    </tbody>
                                </table>
                            </div>
                        </Card>
                    )}
                </div>
            )}

            {/* 2B. TÀI LIỆU AI & QUIZ (Dành cho Giảng viên) */}
            {activeTab === "ai-quiz" && isTeacher && (
                <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
                    {/* Cột trái: Tạo bộ câu hỏi Quiz từ Tài liệu lớp */}
                    <Card className="lg:col-span-5 border-slate-200 shadow-sm h-fit">
                        <CardHeader className="pb-3 border-b border-slate-100">
                            <div className="flex items-center justify-between gap-2">
                                <CardTitle className="text-base font-bold text-slate-900 flex items-center gap-2 min-w-0 flex-1">
                                    <Sparkles className="w-4 h-4 text-primary shrink-0" />
                                    <span>Tạo Quiz AI từ Tài liệu lớp</span>
                                </CardTitle>
                                <Button
                                    type="button"
                                    size="sm"
                                    variant="outline"
                                    onClick={() => setIsUploadOpen(true)}
                                    className="h-7 text-xs gap-1 shrink-0"
                                >
                                    <UploadCloud className="w-3.5 h-3.5 shrink-0" />
                                    Tải tài liệu
                                </Button>
                            </div>
                            <p className="text-xs text-slate-500 mt-1">
                                Chọn trực tiếp tài liệu đã tải lên trong lớp để AI trích xuất và tạo bộ câu hỏi Quiz cho bài kiểm tra.
                            </p>
                        </CardHeader>
                        <CardContent className="pt-4 space-y-4">
                            {quickQuizJob.isLoading ? (
                                <QuizLivePreview
                                    stageMessage={quickQuizJob.stageMessage}
                                    progressText={quickQuizJob.progressText}
                                    items={quickQuizJob.streamedItems}
                                    completedCount={quickQuizJob.completedCount}
                                    totalExpected={quickQuizJob.totalExpected ?? (Number(quickQuizCount) || 10)}
                                    onCancel={quickQuizJob.cancel}
                                />
                            ) : (
                            <>
                            <div className="space-y-1.5">
                                <div className="flex items-center justify-between">
                                    <label className="text-xs font-semibold text-slate-700">
                                        Chọn tài liệu lớp ({quickQuizMaterialIds.length}/{materials.length})
                                    </label>
                                    {materials.length > 0 && (
                                        <button
                                            type="button"
                                            onClick={() =>
                                                setQuickQuizMaterialIds(
                                                    quickQuizMaterialIds.length === materials.length
                                                        ? []
                                                        : materials.map((m) => m.id)
                                                )
                                            }
                                            disabled={isGeneratingQuickQuiz}
                                            className="text-[11px] font-semibold text-primary hover:underline disabled:opacity-50"
                                        >
                                            {quickQuizMaterialIds.length === materials.length
                                                ? "Bỏ chọn tất cả"
                                                : "Chọn tất cả"}
                                        </button>
                                    )}
                                </div>

                                {isMaterialsLoading ? (
                                    <LoadingState label="Đang tải tài liệu lớp..." />
                                ) : materials.length === 0 ? (
                                    <div className="p-4 rounded-xl bg-slate-50 border border-dashed border-slate-200 text-center space-y-2">
                                        <FileText className="w-8 h-8 text-slate-300 mx-auto" />
                                        <p className="text-xs text-slate-500">
                                            Lớp học chưa có tài liệu nào. Hãy tải tài liệu lên để AI tạo Quiz.
                                        </p>
                                        <Button
                                            type="button"
                                            size="sm"
                                            variant="outline"
                                            onClick={() => setIsUploadOpen(true)}
                                            className="text-xs gap-1.5"
                                        >
                                            <UploadCloud className="w-3.5 h-3.5 shrink-0" />
                                            Tải tài liệu lên lớp
                                        </Button>
                                    </div>
                                ) : (
                                    <div className="space-y-1.5 max-h-48 overflow-y-auto pr-1 border border-slate-200 rounded-xl p-2.5 bg-slate-50/60">
                                        {materials.map((mat) => {
                                            const checked = quickQuizMaterialIds.includes(mat.id);
                                            return (
                                                <label
                                                    key={mat.id}
                                                    className={`flex items-center gap-2.5 p-2 rounded-lg text-xs cursor-pointer transition-colors ${
                                                        checked
                                                            ? "bg-primary/10 text-slate-900 font-semibold"
                                                            : "hover:bg-white text-slate-700"
                                                    }`}
                                                >
                                                    <input
                                                        type="checkbox"
                                                        checked={checked}
                                                        onChange={(e) =>
                                                            handleToggleQuickQuizMaterial(
                                                                mat.id,
                                                                e.target.checked
                                                            )
                                                        }
                                                        disabled={isGeneratingQuickQuiz}
                                                        className="rounded text-primary focus:ring-primary h-3.5 w-3.5 shrink-0"
                                                    />
                                                    <Paperclip className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                                                    <span className="truncate min-w-0 flex-1">{mat.fileName}</span>
                                                    <span className="text-[10px] text-slate-400 shrink-0 whitespace-nowrap tabular-nums">
                                                        {formatFileSize(mat.sizeBytes)}
                                                    </span>
                                                </label>
                                            );
                                        })}
                                    </div>
                                )}
                            </div>

                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Tiêu đề bộ câu hỏi Quiz <span className="text-rose-500">*</span>
                                </label>
                                <Input
                                    value={quickQuizTitle}
                                    onChange={(e) => setQuickQuizTitle(e.target.value)}
                                    placeholder="Ví dụ: Kiểm tra giữa kỳ - Chương 1..."
                                    disabled={isGeneratingQuickQuiz}
                                    className="text-sm"
                                />
                            </div>

                            <div className="space-y-1.5">
                                <label className="text-xs font-semibold text-slate-700">
                                    Chủ đề / Trọng tâm (tùy chọn)
                                </label>
                                <Input
                                    value={quickQuizTopic}
                                    onChange={(e) => setQuickQuizTopic(e.target.value)}
                                    placeholder="Ví dụ: Khái niệm cơ bản, thuật toán..."
                                    disabled={isGeneratingQuickQuiz}
                                    className="text-sm"
                                />
                            </div>

                            <div className="grid grid-cols-2 gap-3">
                                <div className="space-y-1.5">
                                    <label className="text-xs font-semibold text-slate-700">Số câu hỏi</label>
                                    <Input
                                        type="number"
                                        min={1}
                                        max={50}
                                        value={quickQuizCount}
                                        onChange={(e) => setQuickQuizCount(Number(e.target.value))}
                                        disabled={isGeneratingQuickQuiz}
                                        className="text-sm"
                                    />
                                </div>
                                <div className="space-y-1.5">
                                    <label className="text-xs font-semibold text-slate-700">Độ khó</label>
                                    <select
                                        value={quickQuizDifficulty}
                                        onChange={(e) =>
                                            setQuickQuizDifficulty(e.target.value as "EASY" | "MEDIUM" | "HARD")
                                        }
                                        disabled={isGeneratingQuickQuiz}
                                        className="w-full h-10 text-sm rounded-lg border border-slate-200 px-3 bg-white focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary"
                                    >
                                        <option value="EASY">Dễ</option>
                                        <option value="MEDIUM">Trung bình</option>
                                        <option value="HARD">Khó</option>
                                    </select>
                                </div>
                            </div>

                            <Button
                                type="button"
                                onClick={() => void handleGenerateQuizFromClassMaterials()}
                                disabled={isGeneratingQuickQuiz || quickQuizMaterialIds.length === 0}
                                className="w-full gap-2 text-xs"
                            >
                                <Sparkles className="w-4 h-4 shrink-0" />
                                {isGeneratingQuickQuiz
                                    ? "Đang chuẩn bị tài liệu lớp..."
                                    : "Tạo bộ câu hỏi Quiz bằng AI"}
                            </Button>
                            </>
                            )}
                        </CardContent>
                    </Card>

                    {/* Cột phải: Ngân hàng Quiz đã tạo để giao bài kiểm tra */}
                    <Card className="lg:col-span-7 border-slate-200 shadow-sm">
                        <CardHeader className="pb-3 border-b border-slate-100">
                            <div className="flex items-start sm:items-center justify-between gap-3">
                                <div className="min-w-0 flex-1">
                                    <CardTitle className="text-base font-bold text-slate-900 flex items-center gap-2">
                                        <BrainCircuit className="w-4 h-4 text-primary shrink-0" />
                                        <span className="truncate">Ngân hàng bộ câu hỏi Quiz</span>
                                    </CardTitle>
                                    <p className="text-xs text-slate-500 mt-1">
                                        Chọn bộ câu hỏi Quiz để tạo bài kiểm tra định thời cho sinh viên trong lớp.
                                    </p>
                                </div>
                                <Button
                                    type="button"
                                    size="sm"
                                    variant="outline"
                                    onClick={() => void fetchAvailableQuizzes()}
                                    disabled={isLoadingQuizzes}
                                    className="h-8 px-3 text-xs font-medium rounded-lg inline-flex items-center gap-1.5 whitespace-nowrap shrink-0"
                                >
                                    <RefreshCw
                                        className={`w-3.5 h-3.5 shrink-0 ${isLoadingQuizzes ? "animate-spin" : ""}`}
                                    />
                                    <span>Làm mới</span>
                                </Button>
                            </div>
                        </CardHeader>
                        <CardContent className="pt-4">
                            {isLoadingQuizzes ? (
                                <LoadingState label="Đang tải danh sách bộ câu hỏi Quiz..." />
                            ) : availableQuizzes.length === 0 ? (
                                <EmptyState
                                    icon={<BrainCircuit className="w-10 h-10 text-slate-300" />}
                                    title="Chưa có bộ câu hỏi Quiz nào"
                                    description="Hãy chọn tài liệu lớp ở khung bên trái để AI tự động tạo bộ câu hỏi Quiz đầu tiên."
                                />
                            ) : (
                                <div className="flex flex-col gap-3">
                                    {availableQuizzes.map((quiz) => (
                                        <div
                                            key={quiz.id}
                                            className="p-4 rounded-xl border border-slate-200 hover:border-primary/40 hover:shadow-sm bg-white transition-all"
                                        >
                                            <div className="flex items-baseline justify-between gap-3">
                                                <h4
                                                    title={quiz.title}
                                                    className="font-bold text-sm text-slate-900 truncate min-w-0 flex-1"
                                                >
                                                    {quiz.title}
                                                </h4>
                                                <span className="text-xs text-slate-500 whitespace-nowrap shrink-0 tabular-nums">
                                                    Tạo ngày {formatDate(quiz.createdAt)}
                                                </span>
                                            </div>
                                            <div className="flex flex-wrap items-center justify-between gap-2 mt-2.5 pt-2.5 border-t border-slate-100">
                                                <div className="flex items-center gap-2 shrink-0">
                                                    <Badge
                                                        variant="outline"
                                                        className="text-[11px] font-semibold whitespace-nowrap shrink-0"
                                                    >
                                                        {quiz.questionCount} câu
                                                    </Badge>
                                                    <Badge
                                                        variant={
                                                            quiz.difficulty === "HARD"
                                                                ? "danger"
                                                                : quiz.difficulty === "MEDIUM"
                                                                ? "warning"
                                                                : "success"
                                                        }
                                                        className="text-[11px] font-semibold whitespace-nowrap shrink-0"
                                                    >
                                                        {quiz.difficulty === "EASY"
                                                            ? "Dễ"
                                                            : quiz.difficulty === "MEDIUM"
                                                            ? "Trung bình"
                                                            : "Khó"}
                                                    </Badge>
                                                </div>
                                                <div className="flex flex-wrap items-center justify-end gap-1.5 ml-auto shrink-0 max-w-full">
                                                    <Button
                                                        type="button"
                                                        size="sm"
                                                        variant="outline"
                                                        title="Xem chi tiết bộ câu hỏi"
                                                        onClick={() => void handleOpenPreviewQuiz(quiz)}
                                                        className="h-8 px-2.5 text-xs font-medium rounded-lg inline-flex items-center gap-1 whitespace-nowrap"
                                                    >
                                                        <Eye className="w-3.5 h-3.5 shrink-0" />
                                                        <span>Xem</span>
                                                    </Button>
                                                    <Button
                                                        type="button"
                                                        size="sm"
                                                        variant="outline"
                                                        title="Chỉnh sửa bộ câu hỏi"
                                                        onClick={() => handleOpenEditQuiz(quiz)}
                                                        className="h-8 px-2.5 text-xs font-medium rounded-lg inline-flex items-center gap-1 whitespace-nowrap"
                                                    >
                                                        <Edit3 className="w-3.5 h-3.5 shrink-0" />
                                                        <span>Sửa</span>
                                                    </Button>
                                                    <Button
                                                        type="button"
                                                        size="sm"
                                                        variant="ghost"
                                                        title="Xóa bộ câu hỏi"
                                                        onClick={() => void handleDeleteQuiz(quiz)}
                                                        disabled={deletingQuizId === quiz.id}
                                                        className="h-8 px-2.5 text-xs font-medium rounded-lg inline-flex items-center gap-1 whitespace-nowrap text-rose-600/90 hover:text-rose-700 hover:bg-rose-50 border border-transparent hover:border-rose-200/70"
                                                    >
                                                        <Trash2 className="w-3.5 h-3.5 shrink-0" />
                                                        <span>
                                                            {deletingQuizId === quiz.id ? "Đang xóa..." : "Xóa"}
                                                        </span>
                                                    </Button>
                                                    <Button
                                                        type="button"
                                                        size="sm"
                                                        title="Tạo bài kiểm tra từ bộ câu hỏi này"
                                                        onClick={() => void handleOpenCreateTestWithQuiz(quiz)}
                                                        className="h-8 px-3 text-xs font-medium rounded-lg inline-flex items-center gap-1.5 whitespace-nowrap shrink-0 bg-[#2563EB] hover:bg-[#1D4ED8] text-white"
                                                    >
                                                        <Clock className="w-3.5 h-3.5 shrink-0" />
                                                        <span>Tạo bài kiểm tra</span>
                                                    </Button>
                                                </div>
                                            </div>
                                        </div>
                                    ))}
                                </div>
                            )}
                        </CardContent>
                    </Card>
                </div>
            )}

            {/* 3. BÀI TẬP */}
            {activeTab === "assignments" && (
                <div className="space-y-5">
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                        <p className="text-xs text-slate-500">
                            Giao bài linh hoạt theo hạn nộp — không đếm giờ làm bài và có thể cho phép nộp muộn.
                        </p>
                        {isTeacher && (
                            <Button
                                onClick={() => void handleOpenCreateAssignment()}
                                className="gap-2 text-xs shrink-0 self-end sm:self-auto"
                            >
                                <Plus className="w-4 h-4 shrink-0" />
                                Giao bài tập mới
                            </Button>
                        )}
                    </div>

                    {isAssignmentsLoading ? (
                        <LoadingState label="Đang tải danh sách bài tập..." />
                    ) : assignments.length === 0 ? (
                        <EmptyState
                            icon={<ClipboardList className="w-10 h-10 text-slate-300" />}
                            title="Lớp học chưa có bài tập nào"
                            description="Các bài tập về nhà và thực hành sẽ được liệt kê tại đây."
                        />
                    ) : (
                        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3">
                            {assignments.map((assign) => {
                                const isOverdue = new Date(assign.dueAt) < new Date();

                                return (
                                    <Card
                                        key={assign.id}
                                        className="border-slate-200 shadow-sm hover:border-slate-300 transition-colors flex flex-col justify-between"
                                    >
                                        <CardContent className="p-3.5 flex-1 flex flex-col justify-between gap-2.5">
                                            <div className="space-y-2">
                                            <div className="flex items-start justify-between gap-2">
                                                <div className="space-y-0.5 min-w-0 flex-1">
                                                    <div className="flex items-center gap-1.5 flex-wrap">
                                                        <h3
                                                            title={assign.title}
                                                            className="font-semibold text-sm text-slate-900 truncate"
                                                        >
                                                            {assign.title}
                                                        </h3>
                                                        {assign.assignmentType === "QUIZ" && (
                                                            <Badge variant="secondary" className="text-[10px] px-1.5 py-0 font-semibold bg-indigo-50 text-indigo-700 border-indigo-200 whitespace-nowrap shrink-0">
                                                                Quiz
                                                            </Badge>
                                                        )}
                                                    </div>
                                                    <p className="text-[11px] text-slate-500 truncate">
                                                        Điểm tối đa: <strong>{assign.maxScore}</strong>
                                                        {assign.assignmentType === "QUIZ" && assign.quizTitle && (
                                                            <span className="ml-1.5 text-indigo-600">• {assign.quizTitle}</span>
                                                        )}
                                                    </p>
                                                </div>

                                                {/* Student Submission Badge */}
                                                {!isTeacher && assign.mySubmissionStatus && (
                                                    <Badge
                                                        variant={
                                                            assign.mySubmissionStatus === "GRADED" || assign.mySubmissionStatus === "RETURNED"
                                                                ? "success"
                                                                : "secondary"
                                                        }
                                                        className="shrink-0 text-[10px] px-1.5 py-0 whitespace-nowrap"
                                                    >
                                                        {assign.mySubmissionStatus === "RETURNED" ||
                                                        assign.mySubmissionStatus === "GRADED"
                                                            ? "Đã chấm"
                                                            : assign.mySubmissionStatus === "SUBMITTED"
                                                            ? "Đã nộp"
                                                            : "Được mở lại nộp"}
                                                    </Badge>
                                                )}
                                            </div>

                                            <div className="space-y-0.5 text-[11px] text-slate-600 bg-slate-50 px-2.5 py-1.5 rounded-md border border-slate-100">
                                                <p className="flex items-center gap-1.5">
                                                    <Clock className="w-3 h-3 text-slate-400 shrink-0" />
                                                    <span className="min-w-0 flex-1 truncate">
                                                        Hạn: <strong>{formatDateTime(assign.dueAt)}</strong>
                                                        {isOverdue && (
                                                            <span className="text-rose-600 font-semibold ml-1">(Quá hạn)</span>
                                                        )}
                                                    </span>
                                                </p>
                                                <div className="flex items-center justify-between gap-2 text-[10px] text-slate-500">
                                                    <span className="truncate">
                                                        {assign.allowLate ? "Cho phép nộp muộn" : "Khóa khi hết hạn"}
                                                    </span>
                                                    {assign.attachmentCount !== undefined && assign.attachmentCount > 0 && (
                                                        <span className="inline-flex items-center gap-1 text-primary font-medium shrink-0">
                                                            <Paperclip className="w-3 h-3 shrink-0" />
                                                            {assign.attachmentCount} tệp
                                                        </span>
                                                    )}
                                                </div>
                                            </div>
                                            </div>

                                            <div className="flex items-center justify-between gap-1.5 pt-2 border-t border-slate-100">
                                                {isTeacher && (
                                                    <Button
                                                        size="sm"
                                                        variant="ghost"
                                                        onClick={(e) => handleDeleteAssignment(assign, e)}
                                                        className="text-[11px] gap-1 text-rose-600 hover:bg-rose-50 h-7 px-2"
                                                    >
                                                        <Trash2 className="w-3 h-3 shrink-0" />
                                                        Xóa
                                                    </Button>
                                                )}

                                                <Button
                                                    size="sm"
                                                    variant="default"
                                                    onClick={() => navigate(`/assignments/${assign.id}`)}
                                                    className="text-[11px] ml-auto h-7 px-2.5 bg-teal-700 hover:bg-teal-800"
                                                >
                                                    {isTeacher ? "Xem bài nộp & Chấm" : "Chi tiết & Nộp bài"}
                                                </Button>
                                            </div>
                                        </CardContent>
                                    </Card>
                                );
                            })}
                        </div>
                    )}
                </div>
            )}

            {/* 4. BÀI KIỂM TRA */}
            {activeTab === "tests" && (
                <div className="space-y-5">
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                        <p className="text-xs text-slate-500">
                            Bắt buộc khung giờ mở/đóng, giới hạn phút làm bài, không nhận nộp muộn và hỗ trợ trộn câu hỏi.
                        </p>
                        {isTeacher && (
                            <Button
                                onClick={handleOpenCreateTest}
                                className="gap-2 text-xs shrink-0 self-end sm:self-auto"
                            >
                                <Plus className="w-4 h-4 shrink-0" />
                                Tạo bài kiểm tra định thời
                            </Button>
                        )}
                    </div>

                    {isTestsLoading ? (
                        <LoadingState label="Đang tải bài kiểm tra..." />
                    ) : tests.length === 0 ? (
                        <EmptyState
                            icon={<Clock className="w-10 h-10 text-slate-300" />}
                            title="Chưa có bài kiểm tra"
                            description="Các bài kiểm tra trắc nghiệm định thời sẽ hiển thị tại đây khi giảng viên lên lịch."
                        />
                    ) : (
                        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3">
                            {tests.map((test) => {
                                const now = new Date();
                                const start = new Date(test.startAt);
                                const end = new Date(test.endAt);
                                const isOpening = now >= start && now <= end;
                                const isUpcoming = now < start;
                                const isClosed = now > end;
                                const attemptsUsed = test.myAttemptsUsed ?? 0;
                                const isOutOfAttempts =
                                    !isTeacher &&
                                    test.testType !== "ESSAY" &&
                                    attemptsUsed >= test.maxAttempts;

                                return (
                                    <Card
                                        key={test.id}
                                        className="border-slate-200 shadow-sm hover:border-slate-300 transition-colors flex flex-col justify-between"
                                    >
                                        <CardContent className="p-3.5 flex-1 flex flex-col justify-between gap-2.5">
                                            <div className="space-y-2">
                                            <div className="flex items-start justify-between gap-2">
                                                <div className="space-y-0.5 min-w-0 flex-1">
                                                    <div className="flex items-center gap-1.5 flex-wrap">
                                                        <h3
                                                            title={test.title}
                                                            className="font-semibold text-sm text-slate-900 truncate"
                                                        >
                                                            {test.title}
                                                        </h3>
                                                        <Badge
                                                            variant="secondary"
                                                            className={`text-[10px] px-1.5 py-0 font-semibold whitespace-nowrap shrink-0 ${
                                                                test.testType === "ESSAY"
                                                                    ? "bg-amber-50 text-amber-700 border-amber-200"
                                                                    : "bg-indigo-50 text-indigo-700 border-indigo-200"
                                                            }`}
                                                        >
                                                            {test.testType === "ESSAY" ? "Tự luận" : "Trắc nghiệm"}
                                                        </Badge>
                                                    </div>
                                                    <p className="text-[11px] text-slate-500 truncate">
                                                        {test.testType === "ESSAY" ? (
                                                            <>
                                                                Thang điểm: <strong>{test.maxScore ?? 10}</strong>
                                                            </>
                                                        ) : (
                                                            <>
                                                                Thời lượng: <strong>{test.durationMinutes}p</strong> •{" "}
                                                                {!isTeacher && attemptsUsed > 0 ? (
                                                                    <>
                                                                        Đã làm:{" "}
                                                                        <strong>
                                                                            {attemptsUsed}/{test.maxAttempts}
                                                                        </strong>
                                                                    </>
                                                                ) : (
                                                                    <>
                                                                        Tối đa: <strong>{test.maxAttempts} lượt</strong>
                                                                    </>
                                                                )}
                                                            </>
                                                        )}
                                                    </p>
                                                </div>

                                                {isOutOfAttempts ? (
                                                    <Badge
                                                        variant="success"
                                                        className="text-[10px] px-1.5 py-0 font-semibold shrink-0 whitespace-nowrap"
                                                    >
                                                        Đã hoàn thành
                                                    </Badge>
                                                ) : (
                                                    <Badge
                                                        variant={isOpening ? "success" : isUpcoming ? "warning" : "outline"}
                                                        className="text-[10px] px-1.5 py-0 font-semibold shrink-0 whitespace-nowrap"
                                                    >
                                                        {isOpening ? "Đang mở" : isUpcoming ? "Sắp mở" : "Đã kết thúc"}
                                                    </Badge>
                                                )}
                                            </div>

                                            <div className="space-y-0.5 text-[11px] text-slate-600 bg-slate-50 px-2.5 py-1.5 rounded-md border border-slate-100">
                                                <p className="truncate">
                                                    Mở: <strong>{formatDateTime(start)}</strong>
                                                </p>
                                                <p className="truncate">
                                                    Đóng: <strong>{formatDateTime(end)}</strong>
                                                </p>
                                            </div>
                                            </div>

                                            <div className="flex items-center justify-between gap-1.5 pt-2 border-t border-slate-100">
                                                {isTeacher ? (
                                                    <div className="flex items-center gap-1.5 w-full justify-between">
                                                        <Button
                                                            size="sm"
                                                            variant="ghost"
                                                            onClick={(e) => handleDeleteTest(test.id, test.title, e)}
                                                            className="text-[11px] gap-1 text-rose-600 hover:bg-rose-50 h-7 px-2"
                                                        >
                                                            <Trash2 className="w-3 h-3 shrink-0" />
                                                            Xóa
                                                        </Button>

                                                        <Button
                                                            size="sm"
                                                            variant="outline"
                                                            onClick={() =>
                                                                navigate(
                                                                    test.testType === "ESSAY" && test.assignmentId
                                                                        ? `/assignments/${test.assignmentId}`
                                                                        : `/tests/${test.id}/results`
                                                                )
                                                            }
                                                            className="text-[11px] gap-1 h-7 px-2.5 text-primary border-primary/20"
                                                        >
                                                            <BarChart3 className="w-3 h-3 shrink-0" />
                                                            {test.testType === "ESSAY"
                                                                ? "Xem & Chấm"
                                                                : "Bảng điểm"}
                                                        </Button>
                                                    </div>
                                                ) : isOutOfAttempts ? (
                                                    <Button
                                                        size="sm"
                                                        variant="outline"
                                                        disabled
                                                        className="w-full text-[11px] gap-1 h-7 text-emerald-700 border-emerald-200 bg-emerald-50 disabled:opacity-100"
                                                    >
                                                        <CheckCircle2 className="w-3 h-3 shrink-0" />
                                                        Đã hoàn thành
                                                    </Button>
                                                ) : (
                                                    <Button
                                                        size="sm"
                                                        variant="default"
                                                        disabled={!isOpening}
                                                        onClick={() =>
                                                            navigate(
                                                                test.testType === "ESSAY" && test.assignmentId
                                                                    ? `/assignments/${test.assignmentId}`
                                                                    : `/tests/${test.id}/take`
                                                            )
                                                        }
                                                        className="w-full text-[11px] gap-1 h-7"
                                                    >
                                                        <Play className="w-3 h-3 shrink-0" />
                                                        {isOpening
                                                            ? test.testType === "ESSAY"
                                                                ? "Làm bài & Nộp bài"
                                                                : attemptsUsed > 0
                                                                ? `Làm lại (${attemptsUsed}/${test.maxAttempts})`
                                                                : "Bắt đầu làm bài"
                                                            : isUpcoming
                                                            ? "Chưa đến giờ mở"
                                                            : "Đã kết thúc"}
                                                    </Button>
                                                )}
                                            </div>
                                        </CardContent>
                                    </Card>
                                );
                            })}
                        </div>
                    )}
                </div>
            )}

            {/* 5. THÀNH VIÊN */}
            {activeTab === "members" && (
                <div className="space-y-6">
                    {/* Teacher: Pending Join Requests */}
                    {isTeacher && joinRequests.length > 0 && (
                        <div className="space-y-3 p-4 rounded-xl border border-amber-200 bg-amber-50/50">
                            <div className="flex items-center justify-between">
                                <h3 className="font-bold text-sm text-amber-900 flex items-center gap-2">
                                    <Clock className="w-4 h-4 text-amber-600 shrink-0" />
                                    <span>Yêu cầu tham gia chờ duyệt ({joinRequests.length})</span>
                                </h3>
                            </div>

                            <div className="divide-y divide-amber-200/60 bg-white rounded-lg border border-amber-200">
                                {joinRequests.map((req) => (
                                    <div
                                        key={req.id}
                                        className="p-3.5 flex flex-col sm:flex-row sm:items-center justify-between gap-3 text-sm"
                                    >
                                        <div className="min-w-0 flex-1">
                                            <p className="font-semibold text-slate-900 truncate">{req.studentName}</p>
                                            <p className="text-xs text-slate-500">{req.studentEmail} • Gửi lúc: {formatDateTime(req.createdAt)}</p>
                                        </div>
                                        <div className="flex items-center gap-2 self-end sm:self-auto shrink-0">
                                            <Button
                                                size="sm"
                                                variant="outline"
                                                onClick={() => handleDecideRequest(req.id, "REJECTED")}
                                                className="text-xs text-rose-600 hover:bg-rose-50 h-8 gap-1"
                                            >
                                                <X className="w-3.5 h-3.5 shrink-0" />
                                                Từ chối
                                            </Button>
                                            <Button
                                                size="sm"
                                                variant="default"
                                                onClick={() => handleDecideRequest(req.id, "APPROVED")}
                                                className="text-xs bg-emerald-600 hover:bg-emerald-700 h-8 gap-1"
                                            >
                                                <Check className="w-3.5 h-3.5 shrink-0" />
                                                Duyệt vào lớp
                                            </Button>
                                        </div>
                                    </div>
                                ))}
                            </div>
                        </div>
                    )}

                    {/* Members List */}
                    <div className="space-y-4">
                        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                            <h3 className="font-bold text-base text-slate-900 flex items-center gap-2">
                                <Users className="w-5 h-5 text-primary shrink-0" />
                                <span>Danh sách thành viên ({members.length})</span>
                            </h3>

                            {isOwner && (
                                <Button
                                    size="sm"
                                    variant="outline"
                                    onClick={() => setIsAddCoTeacherOpen(true)}
                                    className="text-xs gap-1.5 h-8 text-teal-700 border-teal-300 hover:bg-teal-50 shrink-0"
                                >
                                    <UserPlus className="w-3.5 h-3.5 shrink-0" />
                                    Thêm đồng giảng dạy
                                </Button>
                            )}
                        </div>

                        {isMembersLoading ? (
                            <LoadingState label="Đang tải danh sách thành viên..." />
                        ) : members.length === 0 ? (
                            <EmptyState
                                icon={<Users className="w-10 h-10 text-slate-300" />}
                                title="Lớp học chưa có thành viên"
                                description="Chia sẻ mã lớp học để sinh viên gửi yêu cầu tham gia."
                            />
                        ) : (
                            <Card className="border-slate-200 shadow-sm overflow-hidden">
                                <div className="overflow-x-auto">
                                    <table className="w-full text-sm text-left">
                                        <thead className="bg-slate-50 text-slate-700 text-xs uppercase font-semibold border-b border-slate-200">
                                            <tr>
                                                <th className="py-3 px-4">Họ và tên</th>
                                                <th className="py-3 px-4">Email</th>
                                                <th className="py-3 px-4">Vai trò</th>
                                                <th className="py-3 px-4">Ngày tham gia</th>
                                                {isTeacher && <th className="py-3 px-4 text-right">Thao tác</th>}
                                            </tr>
                                        </thead>
                                        <tbody className="divide-y divide-slate-100">
                                            {sortClassMembersByRole(members).map((mem) => {
                                                const isMemOwner = mem.classRole === "OWNER_TEACHER";
                                                const isMemCo = mem.classRole === "CO_TEACHER";

                                                return (
                                                    <tr key={mem.id} className="hover:bg-slate-50/80 transition-colors">
                                                        <td className="py-3 px-4 font-semibold text-slate-900">
                                                            {mem.fullName}
                                                        </td>
                                                        <td className="py-3 px-4 text-xs text-slate-500">
                                                            {mem.email}
                                                        </td>
                                                        <td className="py-3 px-4 text-xs">
                                                            <Badge
                                                                variant={isMemOwner ? "default" : isMemCo ? "secondary" : "outline"}
                                                                className="text-[11px] whitespace-nowrap"
                                                            >
                                                                {isMemOwner
                                                                    ? "Giảng viên phụ trách"
                                                                    : isMemCo
                                                                    ? "Giảng viên đồng giảng dạy"
                                                                    : "Sinh viên"}
                                                            </Badge>
                                                        </td>
                                                        <td className="py-3 px-4 text-xs text-slate-500">
                                                            {formatDate(mem.joinedAt)}
                                                        </td>
                                                        {isTeacher && (
                                                            <td className="py-3 px-4 text-right">
                                                                {/* Only Owner can remove co-teachers; teacher cannot remove owner */}
                                                                {!isMemOwner && (isOwner || !isMemCo) && (
                                                                    <Button
                                                                        size="sm"
                                                                        variant="ghost"
                                                                        onClick={() => handleRemoveMember(mem)}
                                                                        className="text-xs gap-1 text-rose-600 hover:bg-rose-50 h-7 px-2"
                                                                    >
                                                                        <UserMinus className="w-3.5 h-3.5 shrink-0" />
                                                                        Gỡ
                                                                    </Button>
                                                                )}
                                                            </td>
                                                        )}
                                                    </tr>
                                                );
                                            })}
                                        </tbody>
                                    </table>
                                </div>
                            </Card>
                        )}
                    </div>
                </div>
            )}

            {/* MODALS */}

            {/* Create Post Modal */}
            <Dialog open={isCreatePostOpen} onOpenChange={setIsCreatePostOpen}>
                <DialogContent className="max-w-md">
                    <DialogHeader>
                        <DialogTitle className="text-lg font-bold text-slate-900">
                            Đăng thông báo mới lên bảng tin
                        </DialogTitle>
                    </DialogHeader>

                    <form onSubmit={handleCreatePost} className="space-y-4 py-2">
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Tiêu đề thông báo <span className="text-rose-500">*</span>
                            </label>
                            <Input
                                value={postTitle}
                                onChange={(e) => setPostTitle(e.target.value)}
                                placeholder="Ví dụ: Lịch kiểm tra giữa kỳ, dặn dò..."
                                required
                                disabled={isPosting}
                            />
                        </div>

                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Nội dung chi tiết <span className="text-rose-500">*</span>
                            </label>
                            <textarea
                                value={postContent}
                                onChange={(e) => setPostContent(e.target.value)}
                                placeholder="Nhập nội dung dặn dò sinh viên..."
                                rows={4}
                                className="w-full text-sm rounded-lg border border-slate-200 p-2.5 focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary disabled:opacity-50"
                                required
                                disabled={isPosting}
                            />
                        </div>

                        <label className="flex items-center gap-2 text-xs font-medium text-slate-700 cursor-pointer pt-1">
                            <input
                                type="checkbox"
                                checked={postPinned}
                                onChange={(e) => setPostPinned(e.target.checked)}
                                className="rounded text-primary focus:ring-primary h-4 w-4"
                                disabled={isPosting}
                            />
                            <span>Ghim thông báo này lên đầu bảng tin</span>
                        </label>

                        <DialogFooter className="pt-2">
                            <Button
                                type="button"
                                variant="outline"
                                onClick={() => setIsCreatePostOpen(false)}
                                disabled={isPosting}
                            >
                                Hủy
                            </Button>
                            <Button
                                type="submit"
                                variant="default"
                                disabled={isPosting}
                            >
                                {isPosting ? "Đang đăng..." : "Đăng thông báo"}
                            </Button>
                        </DialogFooter>
                    </form>
                </DialogContent>
            </Dialog>

            {/* Upload Material Modal */}
            <Dialog open={isUploadOpen} onOpenChange={setIsUploadOpen}>
                <DialogContent className="max-w-md">
                    <DialogHeader>
                        <DialogTitle className="text-lg font-bold text-slate-900">
                            Tải tài liệu lên lớp học
                        </DialogTitle>
                    </DialogHeader>

                    <form onSubmit={handleUploadMaterial} className="space-y-4 py-2">
                        <div className="p-4 border-2 border-dashed border-slate-200 rounded-xl text-center space-y-2 hover:border-primary/50 transition-colors">
                            <UploadCloud className="w-8 h-8 text-primary mx-auto" />
                            <div className="text-xs text-slate-600">
                                <label className="font-semibold text-primary cursor-pointer hover:underline">
                                    Chọn tệp từ thiết bị
                                    <input
                                        type="file"
                                        accept=".pdf,.docx,.txt"
                                        className="hidden"
                                        onChange={(e) => setUploadFile(e.target.files?.[0] || null)}
                                        disabled={isUploading}
                                    />
                                </label>
                                <p className="text-[11px] text-slate-400 mt-1">
                                    Hỗ trợ định dạng PDF, DOCX, TXT (tối đa 20MB)
                                </p>
                            </div>
                            {uploadFile && (
                                <p className="text-xs font-semibold text-slate-800 bg-slate-100 p-2 rounded truncate tabular-nums">
                                    {uploadFile.name} ({formatFileSize(uploadFile.size)})
                                </p>
                            )}
                        </div>

                        <DialogFooter className="pt-2">
                            <Button
                                type="button"
                                variant="outline"
                                onClick={() => setIsUploadOpen(false)}
                                disabled={isUploading}
                            >
                                Hủy
                            </Button>
                            <Button
                                type="submit"
                                variant="default"
                                disabled={isUploading || !uploadFile}
                            >
                                {isUploading ? "Đang tải lên..." : "Tải lên"}
                            </Button>
                        </DialogFooter>
                    </form>
                </DialogContent>
            </Dialog>

            {/* Create Assignment Modal */}
            <Dialog open={isCreateAssignmentOpen} onOpenChange={setIsCreateAssignmentOpen}>
                <DialogContent className="max-w-xl max-h-[90vh] overflow-y-auto">
                    <DialogHeader>
                        <DialogTitle className="text-lg font-bold text-slate-900">
                            Tạo bài tập mới cho lớp
                        </DialogTitle>
                    </DialogHeader>

                    <form onSubmit={handleCreateAssignment} className="space-y-4 py-2">
                        <div className="grid grid-cols-2 gap-1.5 p-1 rounded-lg bg-slate-100 border border-slate-200">
                            <button
                                type="button"
                                onClick={() => {
                                    setAssignMode("ESSAY");
                                    if (
                                        selectedAssignQuizId &&
                                        availableQuizzes.some(
                                            (q) => q.id === selectedAssignQuizId && q.title === assignTitle
                                        )
                                    ) {
                                        setAssignTitle("");
                                    }
                                }}
                                disabled={isSavingAssignment}
                                className={`py-1.5 px-3 rounded-md text-xs font-semibold transition-colors ${
                                    assignMode === "ESSAY"
                                        ? "bg-white text-slate-900 shadow-sm"
                                        : "text-slate-600 hover:text-slate-900"
                                }`}
                            >
                                Tự luận (Viết / Nộp tệp)
                            </button>
                            <button
                                type="button"
                                onClick={() => setAssignMode("QUIZ")}
                                disabled={isSavingAssignment}
                                className={`py-1.5 px-3 rounded-md text-xs font-semibold transition-colors ${
                                    assignMode === "QUIZ"
                                        ? "bg-white text-slate-900 shadow-sm"
                                        : "text-slate-600 hover:text-slate-900"
                                }`}
                            >
                                Trắc nghiệm (Quiz)
                            </button>
                        </div>

                        {assignMode === "QUIZ" && (
                            <div className="space-y-2">
                                <div className="flex items-center justify-between gap-2">
                                    <label className="text-xs font-semibold text-slate-700">
                                        Chọn bộ câu hỏi Quiz <span className="text-rose-500">*</span>
                                    </label>
                                    <button
                                        type="button"
                                        onClick={() => setIsQuickQuizOpen((prev) => !prev)}
                                        disabled={isSavingAssignment || isGeneratingQuickQuiz}
                                        className="inline-flex items-center gap-1 text-[11px] font-semibold text-primary hover:underline whitespace-nowrap disabled:opacity-50"
                                    >
                                        <Sparkles className="w-3 h-3 shrink-0" />
                                        {isQuickQuizOpen ? "Đóng tạo Quiz" : "+ Tạo Quiz từ Tài liệu lớp"}
                                    </button>
                                </div>
                                <select
                                    value={selectedAssignQuizId}
                                    onChange={(e) => {
                                        const qid = e.target.value ? Number(e.target.value) : "";
                                        setSelectedAssignQuizId(qid);
                                        const matched = availableQuizzes.find((q) => q.id === qid);
                                        if (matched) setAssignTitle(matched.title);
                                    }}
                                    className="w-full text-sm rounded-lg border border-slate-200 p-2.5 bg-white focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary disabled:opacity-50 disabled:bg-slate-50"
                                    required
                                    disabled={isSavingAssignment || isLoadingQuizzes || availableQuizzes.length === 0}
                                >
                                    {isLoadingQuizzes ? (
                                        <option value="">Đang tải danh sách bộ câu hỏi...</option>
                                    ) : availableQuizzes.length === 0 ? (
                                        <option value="">Chưa có bộ câu hỏi Quiz nào</option>
                                    ) : (
                                        <>
                                            <option value="" disabled>
                                                -- Chọn bộ câu hỏi Quiz --
                                            </option>
                                            {availableQuizzes.map((quiz) => (
                                                <option key={quiz.id} value={quiz.id}>
                                                    {quiz.title} ({quiz.questionCount} câu - {getQuizDifficultyLabel(quiz.difficulty)})
                                                </option>
                                            ))}
                                        </>
                                    )}
                                </select>
                                <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-dashed border-teal-200 bg-teal-50/40 px-3 py-2">
                                    <label className="inline-flex items-center gap-1.5 text-xs font-semibold text-teal-700 hover:text-teal-800 cursor-pointer">
                                        <UploadCloud className="w-3.5 h-3.5 shrink-0" />
                                        <span>{isImportingQuiz ? "Đang import tệp..." : "Import câu hỏi từ Excel / CSV"}</span>
                                        <input
                                            type="file"
                                            accept=".xlsx,.xls,.csv"
                                            className="hidden"
                                            disabled={isImportingQuiz || isSavingAssignment}
                                            onChange={(e) => void handleImportQuizFile(e, "assignment")}
                                        />
                                    </label>
                                    <button
                                        type="button"
                                        onClick={handleDownloadQuizTemplate}
                                        className="inline-flex items-center gap-1 text-[11px] font-medium text-slate-600 hover:text-primary hover:underline"
                                    >
                                        <Download className="w-3 h-3 shrink-0" />
                                        <span>Tải file mẫu (.csv)</span>
                                    </button>
                                </div>
                                {!isLoadingQuizzes && availableQuizzes.length === 0 && !isQuickQuizOpen && (
                                    <div className="text-[11px] text-amber-700 bg-amber-50 border border-amber-200 rounded-lg px-2.5 py-2 flex items-center justify-between gap-2">
                                        <span className="min-w-0 flex-1">
                                            Chưa có bộ câu hỏi Quiz nào. Bạn có thể tạo ngay từ <strong>Tài liệu lớp</strong>.
                                        </span>
                                        <button
                                            type="button"
                                            onClick={() => setIsQuickQuizOpen(true)}
                                            className="shrink-0 whitespace-nowrap font-semibold text-primary hover:underline"
                                        >
                                            Tạo Quiz ngay →
                                        </button>
                                    </div>
                                )}

                                {isQuickQuizOpen && (
                                    <div className="p-3 rounded-xl bg-slate-50 border border-slate-200 space-y-2.5">
                                        <p className="text-xs font-bold text-slate-800 flex items-center gap-1.5">
                                            <Sparkles className="w-3.5 h-3.5 text-primary shrink-0" />
                                            <span>Tạo bộ câu hỏi Quiz từ Tài liệu lớp</span>
                                        </p>
                                        {quickQuizJob.isLoading ? (
                                            <QuizLivePreview
                                                compact
                                                stageMessage={quickQuizJob.stageMessage}
                                                progressText={quickQuizJob.progressText}
                                                items={quickQuizJob.streamedItems}
                                                completedCount={quickQuizJob.completedCount}
                                                totalExpected={quickQuizJob.totalExpected ?? (Number(quickQuizCount) || 10)}
                                                onCancel={quickQuizJob.cancel}
                                            />
                                        ) : materials.length === 0 ? (
                                            <p className="text-[11px] text-slate-500">
                                                Lớp học chưa có tài liệu nào. Vui lòng tải tài liệu lên mục{" "}
                                                <strong>Tài liệu lớp</strong> trước.
                                            </p>
                                        ) : (
                                            <>
                                                <div className="space-y-1 max-h-28 overflow-y-auto pr-1">
                                                    {materials.map((mat) => {
                                                        const checked = quickQuizMaterialIds.includes(mat.id);
                                                        return (
                                                            <label
                                                                key={mat.id}
                                                                className="flex items-center gap-2 text-xs text-slate-700 cursor-pointer py-0.5"
                                                            >
                                                                <input
                                                                    type="checkbox"
                                                                    checked={checked}
                                                                    onChange={(e) =>
                                                                        handleToggleQuickQuizMaterial(
                                                                            mat.id,
                                                                            e.target.checked
                                                                        )
                                                                    }
                                                                    disabled={isGeneratingQuickQuiz}
                                                                    className="rounded text-primary focus:ring-primary h-3.5 w-3.5"
                                                                />
                                                                <span className="truncate">{mat.fileName}</span>
                                                            </label>
                                                        );
                                                    })}
                                                </div>
                                                <Input
                                                    value={quickQuizTitle}
                                                    onChange={(e) => setQuickQuizTitle(e.target.value)}
                                                    placeholder="Tiêu đề bộ câu hỏi Quiz..."
                                                    disabled={isGeneratingQuickQuiz}
                                                    className="h-8 text-xs bg-white"
                                                />
                                                <div className="grid grid-cols-2 gap-2">
                                                    <Input
                                                        type="number"
                                                        min={1}
                                                        max={50}
                                                        value={quickQuizCount}
                                                        onChange={(e) => setQuickQuizCount(Number(e.target.value))}
                                                        disabled={isGeneratingQuickQuiz}
                                                        className="h-8 text-xs bg-white"
                                                        placeholder="Số câu"
                                                    />
                                                    <select
                                                        value={quickQuizDifficulty}
                                                        onChange={(e) =>
                                                            setQuickQuizDifficulty(
                                                                e.target.value as "EASY" | "MEDIUM" | "HARD"
                                                            )
                                                        }
                                                        disabled={isGeneratingQuickQuiz}
                                                        className="h-8 text-xs rounded-lg border border-slate-200 px-2 bg-white"
                                                    >
                                                        <option value="EASY">Dễ</option>
                                                        <option value="MEDIUM">Trung bình</option>
                                                        <option value="HARD">Khó</option>
                                                    </select>
                                                </div>
                                                <Button
                                                    type="button"
                                                    size="sm"
                                                    onClick={() => void handleGenerateQuizFromClassMaterials()}
                                                    disabled={isGeneratingQuickQuiz || quickQuizMaterialIds.length === 0}
                                                    className="w-full h-8 text-xs gap-1.5"
                                                >
                                                    <Sparkles className="w-3.5 h-3.5" />
                                                    {isGeneratingQuickQuiz
                                                        ? "Đang chuẩn bị tài liệu lớp..."
                                                        : "Tạo Quiz bằng AI ngay"}
                                                </Button>
                                            </>
                                        )}
                                    </div>
                                )}
                            </div>
                        )}

                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Tiêu đề bài tập <span className="text-rose-500">*</span>
                            </label>
                            <Input
                                value={assignTitle}
                                onChange={(e) => setAssignTitle(e.target.value)}
                                placeholder={
                                    assignMode === "QUIZ"
                                        ? "Ví dụ: Bài tập trắc nghiệm chương 1"
                                        : "Ví dụ: Bài tập tuần 3: Lập trình Socket TCP"
                                }
                                required
                                disabled={isSavingAssignment}
                            />
                        </div>

                        <InstructionEditor
                            id="assignment-instructions-editor"
                            label="Yêu cầu & Hướng dẫn làm bài"
                            value={assignInstructions}
                            onChange={setAssignInstructions}
                            placeholder="Mô tả chi tiết nội dung, định dạng tệp nộp, tiêu chí chấm..."
                            disabled={isSavingAssignment}
                            templateText={ASSIGNMENT_INSTRUCTION_TEMPLATE}
                        />

                        <div className="grid grid-cols-2 gap-3">
                            <div className="space-y-1">
                                <label className="text-xs font-semibold text-slate-700">
                                    Thang điểm tối đa
                                </label>
                                <Input
                                    type="number"
                                    min={1}
                                    max={100}
                                    value={assignMaxScore}
                                    onChange={(e) => setAssignMaxScore(Number(e.target.value))}
                                    disabled={isSavingAssignment}
                                />
                            </div>
                            <div className="space-y-1">
                                <label className="text-xs font-semibold text-slate-700">
                                    Hạn nộp bài <span className="text-rose-500">*</span>
                                </label>
                                <DateTimeInput
                                    value={assignDueAt}
                                    onChange={setAssignDueAt}
                                    required
                                    disabled={isSavingAssignment}
                                />
                            </div>
                        </div>

                        {assignMode === "ESSAY" && (
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Tệp đính kèm đề bài (tùy chọn)
                            </label>
                            <Input
                                type="file"
                                multiple
                                onChange={(e) => setAssignFiles(Array.from(e.target.files || []))}
                                disabled={isSavingAssignment}
                                className="text-xs"
                            />
                            {assignFiles.length > 0 && (
                                <ul className="space-y-1 pt-1">
                                    {assignFiles.map((file, idx) => (
                                        <li
                                            key={`${file.name}-${idx}`}
                                            className="flex items-center gap-1.5 text-[11px] text-slate-600 min-w-0"
                                        >
                                            <Paperclip className="w-3 h-3 text-slate-400 shrink-0" />
                                            <span className="truncate min-w-0 flex-1">{file.name}</span>
                                        </li>
                                    ))}
                                </ul>
                            )}
                        </div>
                        )}

                        <div className="space-y-2 pt-1">
                            <label className="flex items-center gap-2 text-xs font-medium text-slate-700 cursor-pointer">
                                <input
                                    type="checkbox"
                                    checked={assignAllowLate}
                                    onChange={(e) => setAssignAllowLate(e.target.checked)}
                                    className="rounded text-primary focus:ring-primary h-4 w-4"
                                    disabled={isSavingAssignment}
                                />
                                <span>Cho phép sinh viên nộp muộn sau thời hạn</span>
                            </label>
                            <label className="flex items-center gap-2 text-xs font-medium text-slate-700 cursor-pointer">
                                <input
                                    type="checkbox"
                                    checked={assignShowScore}
                                    onChange={(e) => setAssignShowScore(e.target.checked)}
                                    className="rounded text-primary focus:ring-primary h-4 w-4"
                                    disabled={isSavingAssignment}
                                />
                                <span>Hiển thị điểm cho học sinh</span>
                            </label>
                            <label className="flex items-center gap-2 text-xs font-medium text-slate-700 cursor-pointer">
                                <input
                                    type="checkbox"
                                    checked={assignShowAnswers}
                                    onChange={(e) => setAssignShowAnswers(e.target.checked)}
                                    className="rounded text-primary focus:ring-primary h-4 w-4"
                                    disabled={isSavingAssignment}
                                />
                                <span>Hiển thị đáp án & chi tiết đúng/sai cho học sinh sau khi nộp</span>
                            </label>
                        </div>

                        <DialogFooter className="pt-2">
                            <Button
                                type="button"
                                variant="outline"
                                onClick={() => setIsCreateAssignmentOpen(false)}
                                disabled={isSavingAssignment}
                            >
                                Hủy
                            </Button>
                            <Button
                                type="submit"
                                variant="default"
                                disabled={isSavingAssignment}
                            >
                                {isSavingAssignment ? "Đang giao bài..." : "Giao bài tập"}
                            </Button>
                        </DialogFooter>
                    </form>
                </DialogContent>
            </Dialog>

            {/* Create Test Modal */}
            <Dialog open={isCreateTestOpen} onOpenChange={setIsCreateTestOpen}>
                <DialogContent className="max-w-xl max-h-[90vh] overflow-y-auto">
                    <DialogHeader>
                        <DialogTitle className="text-lg font-bold text-slate-900">
                            Tạo bài kiểm tra định thời
                        </DialogTitle>
                    </DialogHeader>

                    <form onSubmit={handleCreateTest} className="space-y-4 py-2">
                        <div className="grid grid-cols-2 gap-1.5 p-1 rounded-lg bg-slate-100 border border-slate-200">
                            <button
                                type="button"
                                onClick={() => setTestMode("QUIZ")}
                                disabled={isSavingTest}
                                className={`py-1.5 px-3 rounded-md text-xs font-semibold transition-colors ${
                                    testMode === "QUIZ"
                                        ? "bg-white text-slate-900 shadow-sm"
                                        : "text-slate-600 hover:text-slate-900"
                                }`}
                            >
                                Trắc nghiệm (Quiz)
                            </button>
                            <button
                                type="button"
                                onClick={() => {
                                    setTestMode("ESSAY");
                                    if (
                                        selectedQuizId &&
                                        availableQuizzes.some((q) => q.id === selectedQuizId && q.title === testTitle)
                                    ) {
                                        setTestTitle("");
                                    }
                                }}
                                disabled={isSavingTest}
                                className={`py-1.5 px-3 rounded-md text-xs font-semibold transition-colors ${
                                    testMode === "ESSAY"
                                        ? "bg-white text-slate-900 shadow-sm"
                                        : "text-slate-600 hover:text-slate-900"
                                }`}
                            >
                                Tự luận (Viết / Nộp tệp)
                            </button>
                        </div>

                        {testMode === "QUIZ" && (
                        <div className="space-y-2">
                            <div className="flex items-center justify-between gap-2">
                                <label className="text-xs font-semibold text-slate-700">
                                    Chọn bộ câu hỏi Quiz <span className="text-rose-500">*</span>
                                </label>
                                <button
                                    type="button"
                                    onClick={() => setIsQuickQuizOpen((prev) => !prev)}
                                    disabled={isSavingTest || isGeneratingQuickQuiz}
                                    className="inline-flex items-center gap-1 text-[11px] font-semibold text-primary hover:underline disabled:opacity-50"
                                >
                                    <Sparkles className="w-3 h-3" />
                                    {isQuickQuizOpen ? "Đóng tạo Quiz" : "+ Tạo Quiz từ Tài liệu lớp"}
                                </button>
                            </div>
                            <select
                                value={selectedQuizId}
                                onChange={(e) => {
                                    const qid = e.target.value ? Number(e.target.value) : "";
                                    setSelectedQuizId(qid);
                                    const matched = availableQuizzes.find((q) => q.id === qid);
                                    if (matched) setTestTitle(matched.title);
                                }}
                                className="w-full text-sm rounded-lg border border-slate-200 p-2.5 bg-white focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary disabled:opacity-50 disabled:bg-slate-50"
                                required
                                disabled={isSavingTest || isLoadingQuizzes || availableQuizzes.length === 0}
                            >
                                {isLoadingQuizzes ? (
                                    <option value="">Đang tải danh sách bộ câu hỏi...</option>
                                ) : availableQuizzes.length === 0 ? (
                                    <option value="">Chưa có bộ câu hỏi Quiz nào</option>
                                ) : (
                                    <>
                                        <option value="" disabled>
                                            -- Chọn bộ câu hỏi Quiz --
                                        </option>
                                        {availableQuizzes.map((quiz) => (
                                            <option key={quiz.id} value={quiz.id}>
                                                {quiz.title} ({quiz.questionCount} câu - {getQuizDifficultyLabel(quiz.difficulty)})
                                            </option>
                                        ))}
                                    </>
                                )}
                            </select>
                            <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-dashed border-teal-200 bg-teal-50/40 px-3 py-2">
                                <label className="inline-flex items-center gap-1.5 text-xs font-semibold text-teal-700 hover:text-teal-800 cursor-pointer">
                                    <UploadCloud className="w-3.5 h-3.5 shrink-0" />
                                    <span>{isImportingQuiz ? "Đang import tệp..." : "Import câu hỏi từ Excel / CSV"}</span>
                                    <input
                                        type="file"
                                        accept=".xlsx,.xls,.csv"
                                        className="hidden"
                                        disabled={isImportingQuiz || isSavingTest}
                                        onChange={(e) => void handleImportQuizFile(e, "test")}
                                    />
                                </label>
                                <button
                                    type="button"
                                    onClick={handleDownloadQuizTemplate}
                                    className="inline-flex items-center gap-1 text-[11px] font-medium text-slate-600 hover:text-primary hover:underline"
                                >
                                    <Download className="w-3 h-3 shrink-0" />
                                    <span>Tải file mẫu (.csv)</span>
                                </button>
                            </div>
                            {!isLoadingQuizzes && availableQuizzes.length === 0 && !isQuickQuizOpen && (
                                <div className="text-[11px] text-amber-700 bg-amber-50 border border-amber-200 rounded-lg px-2.5 py-2 flex items-center justify-between gap-2">
                                    <span>
                                        Chưa có bộ câu hỏi Quiz nào. Bạn có thể tạo ngay từ <strong>Tài liệu lớp</strong>.
                                    </span>
                                    <button
                                        type="button"
                                        onClick={() => setIsQuickQuizOpen(true)}
                                        className="shrink-0 font-semibold text-primary hover:underline"
                                    >
                                        Tạo Quiz ngay →
                                    </button>
                                </div>
                            )}

                            {isQuickQuizOpen && (
                                <div className="p-3 rounded-xl bg-slate-50 border border-slate-200 space-y-2.5">
                                    <p className="text-xs font-bold text-slate-800 flex items-center gap-1.5">
                                        <Sparkles className="w-3.5 h-3.5 text-primary" />
                                        Tạo bộ câu hỏi Quiz từ Tài liệu lớp
                                    </p>
                                    {quickQuizJob.isLoading ? (
                                        <QuizLivePreview
                                            compact
                                            stageMessage={quickQuizJob.stageMessage}
                                            progressText={quickQuizJob.progressText}
                                            items={quickQuizJob.streamedItems}
                                            completedCount={quickQuizJob.completedCount}
                                            totalExpected={quickQuizJob.totalExpected ?? (Number(quickQuizCount) || 10)}
                                            onCancel={quickQuizJob.cancel}
                                        />
                                    ) : materials.length === 0 ? (
                                        <p className="text-[11px] text-slate-500">
                                            Lớp học chưa có tài liệu nào. Vui lòng tải tài liệu lên mục{" "}
                                            <strong>Tài liệu lớp</strong> trước.
                                        </p>
                                    ) : (
                                        <>
                                            <div className="space-y-1 max-h-28 overflow-y-auto pr-1">
                                                {materials.map((mat) => {
                                                    const checked = quickQuizMaterialIds.includes(mat.id);
                                                    return (
                                                        <label
                                                            key={mat.id}
                                                            className="flex items-center gap-2 text-xs text-slate-700 cursor-pointer py-0.5"
                                                        >
                                                            <input
                                                                type="checkbox"
                                                                checked={checked}
                                                                onChange={(e) =>
                                                                    handleToggleQuickQuizMaterial(
                                                                        mat.id,
                                                                        e.target.checked
                                                                    )
                                                                }
                                                                disabled={isGeneratingQuickQuiz}
                                                                className="rounded text-primary focus:ring-primary h-3.5 w-3.5 shrink-0"
                                                            />
                                                            <span className="truncate min-w-0 flex-1">{mat.fileName}</span>
                                                        </label>
                                                    );
                                                })}
                                            </div>
                                            <Input
                                                value={quickQuizTitle}
                                                onChange={(e) => setQuickQuizTitle(e.target.value)}
                                                placeholder="Tiêu đề bộ câu hỏi Quiz..."
                                                disabled={isGeneratingQuickQuiz}
                                                className="h-8 text-xs bg-white"
                                            />
                                            <div className="grid grid-cols-2 gap-2">
                                                <Input
                                                    type="number"
                                                    min={1}
                                                    max={50}
                                                    value={quickQuizCount}
                                                    onChange={(e) => setQuickQuizCount(Number(e.target.value))}
                                                    disabled={isGeneratingQuickQuiz}
                                                    className="h-8 text-xs bg-white"
                                                    placeholder="Số câu"
                                                />
                                                <select
                                                    value={quickQuizDifficulty}
                                                    onChange={(e) =>
                                                        setQuickQuizDifficulty(
                                                            e.target.value as "EASY" | "MEDIUM" | "HARD"
                                                        )
                                                    }
                                                    disabled={isGeneratingQuickQuiz}
                                                    className="h-8 text-xs rounded-lg border border-slate-200 px-2 bg-white"
                                                >
                                                    <option value="EASY">Dễ</option>
                                                    <option value="MEDIUM">Trung bình</option>
                                                    <option value="HARD">Khó</option>
                                                </select>
                                            </div>
                                            <Button
                                                type="button"
                                                size="sm"
                                                onClick={() => void handleGenerateQuizFromClassMaterials()}
                                                disabled={isGeneratingQuickQuiz || quickQuizMaterialIds.length === 0}
                                                className="w-full h-8 text-xs gap-1.5"
                                            >
                                                <Sparkles className="w-3.5 h-3.5 shrink-0" />
                                                {isGeneratingQuickQuiz
                                                    ? "Đang chuẩn bị tài liệu lớp..."
                                                    : "Tạo Quiz bằng AI ngay"}
                                            </Button>
                                        </>
                                    )}
                                </div>
                            )}
                        </div>
                        )}

                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Tiêu đề bài kiểm tra <span className="text-rose-500">*</span>
                            </label>
                            <Input
                                value={testTitle}
                                onChange={(e) => setTestTitle(e.target.value)}
                                placeholder={
                                    testMode === "QUIZ"
                                        ? "Ví dụ: Kiểm tra 15 phút: Tầng giao vận"
                                        : "Ví dụ: Kiểm tra giữa kỳ - Tự luận"
                                }
                                required
                                disabled={isSavingTest}
                            />
                        </div>

                        {testMode === "ESSAY" && (
                            <>
                                <InstructionEditor
                                    id="essay-test-instructions-editor"
                                    label="Đề bài & Hướng dẫn làm bài"
                                    value={essayTestInstructions}
                                    onChange={setEssayTestInstructions}
                                    placeholder="Nhập nội dung câu hỏi tự luận, yêu cầu trình bày, định dạng tệp nộp..."
                                    disabled={isSavingTest}
                                    templateText={ESSAY_TEST_INSTRUCTION_TEMPLATE}
                                />

                                <div className="grid grid-cols-2 gap-3">
                                    <div className="space-y-1">
                                        <label className="text-xs font-semibold text-slate-700">
                                            Thang điểm tối đa
                                        </label>
                                        <Input
                                            type="number"
                                            min={1}
                                            max={100}
                                            value={essayTestMaxScore}
                                            onChange={(e) => setEssayTestMaxScore(Number(e.target.value))}
                                            required
                                            disabled={isSavingTest}
                                        />
                                    </div>
                                    <div className="space-y-1">
                                        <label className="text-xs font-semibold text-slate-700">
                                            Tệp đề bài (tùy chọn)
                                        </label>
                                        <Input
                                            type="file"
                                            multiple
                                            onChange={(e) => setEssayTestFiles(Array.from(e.target.files || []))}
                                            disabled={isSavingTest}
                                            className="text-xs"
                                        />
                                    </div>
                                </div>
                                {essayTestFiles.length > 0 && (
                                    <ul className="space-y-1">
                                        {essayTestFiles.map((file, idx) => (
                                            <li
                                                key={`${file.name}-${idx}`}
                                                className="flex items-center gap-1.5 text-[11px] text-slate-600"
                                            >
                                                <Paperclip className="w-3 h-3 text-slate-400 shrink-0" />
                                                <span className="truncate">{file.name}</span>
                                            </li>
                                        ))}
                                    </ul>
                                )}
                            </>
                        )}

                        <div className="grid grid-cols-1 gap-3">
                            <div className="space-y-1">
                                <label className="text-xs font-semibold text-slate-700">
                                    Thời gian mở <span className="text-rose-500">*</span>
                                </label>
                                <DateTimeInput
                                    value={testStartAt}
                                    onChange={setTestStartAt}
                                    required
                                    disabled={isSavingTest}
                                />
                            </div>
                            <div className="space-y-1">
                                <label className="text-xs font-semibold text-slate-700">
                                    Thời gian đóng <span className="text-rose-500">*</span>
                                </label>
                                <DateTimeInput
                                    value={testEndAt}
                                    onChange={setTestEndAt}
                                    required
                                    disabled={isSavingTest}
                                />
                            </div>
                        </div>

                        {testMode === "QUIZ" && (
                        <>
                        <div className="grid grid-cols-2 gap-3">
                            <div className="space-y-1">
                                <label className="text-xs font-semibold text-slate-700">
                                    Thời lượng (phút)
                                </label>
                                <Input
                                    type="number"
                                    min={1}
                                    max={180}
                                    value={testDuration}
                                    onChange={(e) => setTestDuration(Number(e.target.value))}
                                    required
                                    disabled={isSavingTest}
                                />
                            </div>
                            <div className="space-y-1">
                                <label className="text-xs font-semibold text-slate-700">
                                    Số lần làm tối đa
                                </label>
                                <Input
                                    type="number"
                                    min={1}
                                    max={10}
                                    value={testMaxAttempts}
                                    onChange={(e) => setTestMaxAttempts(Number(e.target.value))}
                                    required
                                    disabled={isSavingTest}
                                />
                            </div>
                        </div>

                        <label className="flex items-center gap-2 text-xs font-medium text-slate-700 cursor-pointer pt-1">
                            <input
                                type="checkbox"
                                checked={testShuffle}
                                onChange={(e) => setTestShuffle(e.target.checked)}
                                className="rounded text-primary focus:ring-primary h-4 w-4"
                                disabled={isSavingTest}
                            />
                            <span>Tự động xáo trộn thứ tự câu hỏi cho từng sinh viên</span>
                        </label>
                        </>
                        )}

                        <div className="space-y-2 pt-1 border-t border-slate-100">
                            <p className="text-[11px] font-semibold uppercase tracking-wide text-slate-500">
                                Tùy chọn hiển thị cho học sinh
                            </p>
                            <label className="flex items-center gap-2 text-xs font-medium text-slate-700 cursor-pointer">
                                <input
                                    type="checkbox"
                                    checked={testShowScore}
                                    onChange={(e) => setTestShowScore(e.target.checked)}
                                    className="rounded text-primary focus:ring-primary h-4 w-4"
                                    disabled={isSavingTest}
                                />
                                <span>Hiển thị điểm cho học sinh sau khi nộp</span>
                            </label>
                            <label className="flex items-center gap-2 text-xs font-medium text-slate-700 cursor-pointer">
                                <input
                                    type="checkbox"
                                    checked={testShowAnswers}
                                    onChange={(e) => setTestShowAnswers(e.target.checked)}
                                    className="rounded text-primary focus:ring-primary h-4 w-4"
                                    disabled={isSavingTest}
                                />
                                <span>Hiển thị đáp án & chi tiết đúng/sai cho học sinh</span>
                            </label>
                        </div>

                        <DialogFooter className="pt-2">
                            <Button
                                type="button"
                                variant="outline"
                                onClick={() => setIsCreateTestOpen(false)}
                                disabled={isSavingTest}
                            >
                                Hủy
                            </Button>
                            <Button
                                type="submit"
                                variant="default"
                                disabled={isSavingTest}
                            >
                                {isSavingTest ? "Đang tạo..." : "Xác nhận tạo bài kiểm tra"}
                            </Button>
                        </DialogFooter>
                    </form>
                </DialogContent>
            </Dialog>

            {/* Add Co-Teacher Modal */}
            <Dialog open={isAddCoTeacherOpen} onOpenChange={setIsAddCoTeacherOpen}>
                <DialogContent className="max-w-md">
                    <DialogHeader>
                        <DialogTitle className="text-lg font-bold text-slate-900">
                            Thêm giảng viên đồng giảng dạy
                        </DialogTitle>
                    </DialogHeader>

                    <form onSubmit={handleAddCoTeacher} className="space-y-4 py-2">
                        <p className="text-xs text-slate-500">
                            Giảng viên đồng giảng dạy có quyền xem bảng tin, đăng tài liệu, tạo bài tập và chấm điểm sinh viên trong lớp.
                        </p>

                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-700">
                                Mã giảng viên <span className="text-rose-500">*</span>
                            </label>
                            <Input
                                type="number"
                                value={coTeacherUserId}
                                onChange={(e) => setCoTeacherUserId(e.target.value)}
                                placeholder="Ví dụ: 5"
                                required
                                disabled={isAddingCoTeacher}
                            />
                        </div>

                        <DialogFooter className="pt-2">
                            <Button
                                type="button"
                                variant="outline"
                                onClick={() => setIsAddCoTeacherOpen(false)}
                                disabled={isAddingCoTeacher}
                            >
                                Hủy
                            </Button>
                            <Button
                                type="submit"
                                variant="default"
                                disabled={isAddingCoTeacher}
                            >
                                {isAddingCoTeacher ? "Đang thêm..." : "Thêm đồng giảng dạy"}
                            </Button>
                        </DialogFooter>
                    </form>
                </DialogContent>
            </Dialog>

            {/* Quiz Preview Modal */}
            <Dialog open={isPreviewQuizOpen} onOpenChange={setIsPreviewQuizOpen}>
                <DialogContent className="max-w-3xl max-h-[90vh] flex flex-col">
                    <DialogHeader className="shrink-0 border-b border-slate-100 pb-3 mb-0">
                        <DialogTitle className="text-lg font-bold text-slate-900 pr-6">
                            {previewQuizDetail?.title || previewQuizSummary?.title || "Chi tiết bộ câu hỏi Quiz"}
                        </DialogTitle>
                        {(previewQuizDetail || previewQuizSummary) && (
                            <div className="flex items-center gap-2 pt-1.5 flex-wrap">
                                <Badge variant="outline" className="text-xs font-semibold">
                                    {previewQuizDetail?.questions.length ?? previewQuizSummary?.questionCount ?? 0} câu hỏi
                                </Badge>
                                <Badge
                                    variant={
                                        (previewQuizDetail?.difficulty ?? previewQuizSummary?.difficulty) === "HARD"
                                            ? "danger"
                                            : (previewQuizDetail?.difficulty ?? previewQuizSummary?.difficulty) === "MEDIUM"
                                            ? "warning"
                                            : "success"
                                    }
                                    className="text-xs font-semibold"
                                >
                                    {getQuizDifficultyLabel(
                                        previewQuizDetail?.difficulty ?? previewQuizSummary?.difficulty
                                    )}
                                </Badge>
                                {previewQuizSummary?.createdAt && (
                                    <span className="text-xs text-slate-500">
                                        Tạo ngày {formatDate(previewQuizSummary.createdAt)}
                                    </span>
                                )}
                            </div>
                        )}
                    </DialogHeader>

                    <div className="flex-1 overflow-y-auto py-4 pr-1 space-y-4">
                        {isLoadingPreviewQuiz ? (
                            <LoadingState label="Đang tải danh sách câu hỏi Quiz..." />
                        ) : previewQuizError ? (
                            <ErrorBanner
                                title="Không thể xem bộ câu hỏi Quiz"
                                message={previewQuizError}
                                onRetry={
                                    previewQuizSummary
                                        ? () => void handleOpenPreviewQuiz(previewQuizSummary)
                                        : undefined
                                }
                            />
                        ) : !previewQuizDetail || previewQuizDetail.questions.length === 0 ? (
                            <EmptyState
                                icon={<BrainCircuit className="w-10 h-10 text-slate-300" />}
                                title="Bộ câu hỏi chưa có dữ liệu"
                                description="Không tìm thấy câu hỏi nào trong bộ Quiz này."
                            />
                        ) : (
                            <>
                                {!previewQuizHasAnswers && (
                                    <div className="flex items-start gap-2.5 rounded-lg border border-amber-200 bg-amber-50 px-3.5 py-2.5 text-xs text-amber-900">
                                        <AlertCircle className="h-4 w-4 shrink-0 text-amber-600 mt-0.5" />
                                        <div className="space-y-0.5">
                                            <p className="font-semibold">
                                                Backend đang chạy phiên bản cũ nên chưa hiển thị đáp án đúng và giải thích.
                                            </p>
                                            <p className="text-amber-800">
                                                Vui lòng khởi động lại tiến trình Backend để kích hoạt API xem trước đáp án (/quizzes/&#123;id&#125;/preview).
                                            </p>
                                        </div>
                                    </div>
                                )}
                                {previewQuizDetail.questions.map((question, idx) => (
                                <div
                                    key={question.id}
                                    className="rounded-xl border border-slate-200 bg-white p-4 space-y-3"
                                >
                                    <div className="flex items-start gap-2.5">
                                        <span className="inline-flex h-6 min-w-6 items-center justify-center rounded-md bg-blue-50 px-1.5 text-xs font-bold text-primary shrink-0">
                                            {question.position || idx + 1}
                                        </span>
                                        <p className="text-sm font-semibold text-slate-900 leading-relaxed">
                                            {question.content}
                                        </p>
                                    </div>

                                    <div className="grid grid-cols-1 gap-2 pl-8">
                                        {question.options.map((opt) => {
                                            const isCorrect = opt.correct === true;
                                            return (
                                                <div
                                                    key={opt.id}
                                                    className={`flex items-start justify-between gap-2 rounded-lg border px-3 py-2 text-xs ${
                                                        isCorrect
                                                            ? "border-emerald-300 bg-emerald-50/70 text-emerald-950 font-medium"
                                                            : "border-slate-200 bg-slate-50/50 text-slate-700"
                                                    }`}
                                                >
                                                    <div className="flex items-start gap-2 min-w-0 flex-1">
                                                        <span
                                                            className={`font-bold shrink-0 ${
                                                                isCorrect ? "text-emerald-700" : "text-slate-500"
                                                            }`}
                                                        >
                                                            {opt.label}.
                                                        </span>
                                                        <span className="leading-relaxed">{opt.content}</span>
                                                    </div>
                                                    {isCorrect && (
                                                        <span className="inline-flex items-center gap-1 text-[11px] font-semibold text-emerald-700 shrink-0 whitespace-nowrap">
                                                            <CheckCircle2 className="h-3.5 w-3.5 shrink-0" />
                                                            <span>Đáp án đúng</span>
                                                        </span>
                                                    )}
                                                </div>
                                            );
                                        })}
                                    </div>

                                    {question.explanation && (
                                        <div className="ml-8 rounded-lg border border-blue-100 bg-blue-50/50 px-3 py-2 text-xs text-slate-700 leading-relaxed">
                                            <span className="font-semibold text-primary">Giải thích: </span>
                                            {question.explanation}
                                        </div>
                                    )}
                                </div>
                            ))}
                            </>
                        )}
                    </div>

                    <DialogFooter className="shrink-0 border-t border-slate-100 pt-3">
                        <Button
                            type="button"
                            variant="outline"
                            onClick={() => setIsPreviewQuizOpen(false)}
                        >
                            Đóng
                        </Button>
                        {previewQuizSummary && (
                            <>
                                <Button
                                    type="button"
                                    variant="outline"
                                    onClick={() => {
                                        const targetQuiz = previewQuizSummary;
                                        setIsPreviewQuizOpen(false);
                                        handleOpenEditQuiz(targetQuiz);
                                    }}
                                    className="gap-1.5"
                                >
                                    <Edit3 className="w-3.5 h-3.5 shrink-0" />
                                    <span>Chỉnh sửa</span>
                                </Button>
                                <Button
                                    type="button"
                                    onClick={() => {
                                        const targetQuiz = previewQuizSummary;
                                        setIsPreviewQuizOpen(false);
                                        void handleOpenCreateTestWithQuiz(targetQuiz);
                                    }}
                                    className="gap-1.5"
                                >
                                    <Clock className="w-3.5 h-3.5 shrink-0" />
                                    <span>Tạo bài kiểm tra từ bộ này</span>
                                </Button>
                            </>
                        )}
                    </DialogFooter>
                </DialogContent>
            </Dialog>

            {/* Quiz Edit Modal */}
            <QuizEditModal
                open={isEditQuizOpen}
                onOpenChange={setIsEditQuizOpen}
                quiz={editingQuizSummary}
                onSaved={handleQuizUpdated}
            />
        </div>
    );
};

export default ClassDetailPage;
