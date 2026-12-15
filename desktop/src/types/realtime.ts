export type WsConnectionStatus =
    | "DISCONNECTED"
    | "CONNECTING"
    | "CONNECTED"
    | "RECONNECTING"
    | "ERROR";

export interface NotificationItem {
    id: number;
    type: string;
    title: string;
    body: string;
    targetType: string | null;
    targetId: number | null;
    readAt: string | null;
    createdAt: string;
}

export interface NotificationUnreadCount {
    unreadCount: number;
}

export interface NotificationSetting {
    type: string;
    inAppEnabled: boolean;
    emailEnabled: boolean;
}

export type AiJobType =
    | "SUMMARY"
    | "EXPLAIN"
    | "EXPLANATION"
    | "QUIZ"
    | "FLASHCARD"
    | "PLAN"
    | "STUDY_PLAN"
    | (string & {});

export type AiJobStatus =
    | "PENDING"
    | "RUNNING"
    | "SUCCEEDED"
    | "FAILED"
    | "CANCELLED";

export type AiJobStreamEventType = "STAGE" | "TEXT_DELTA" | "ITEM_READY" | "RESET";

export interface QuizOptionPreview {
    label: string;
    content: string;
}

export interface QuizQuestionPreview {
    position: number;
    content: string;
    type: string;
    options: QuizOptionPreview[];
}

export interface FlashcardPreview {
    front: string;
    back: string;
}

export interface StudyPlanItemPreview {
    title: string;
    description?: string | null;
    plannedStart: string;
    plannedEnd: string;
}

export interface AiJobStreamEvent<TItem = unknown> {
    jobId: string;
    jobType: AiJobType;
    eventType: AiJobStreamEventType;
    stageMessage?: string | null;
    textDelta?: string | null;
    item?: TItem | null;
    completedCount?: number | null;
    totalExpected?: number | null;
    attempt?: number | null;
}

export interface AiJobResponse {
    jobId: string;
    type: AiJobType;
    status: AiJobStatus;
    resultType: string | null;
    resultId: number | null;
    resultPayload?: Record<string, unknown> | null;
    errorCode: string | null;
    errorMessage: string | null;
    attempts: number;
    createdAt: string;
    finishedAt: string | null;
}

export type ConversationType = "CLASSROOM" | "ADMIN_CLASS" | "DIRECT";

export interface ConversationMember {
    userId: number;
    fullName: string;
    email: string;
    userCode: string | null;
    role: string;
}

export interface ConversationLastMessage {
    id: number;
    senderId: number;
    senderName: string;
    content: string;
    createdAt: string;
}

export interface Conversation {
    id: number;
    type: ConversationType;
    classId: number | null;
    title: string;
    unreadCount: number;
    lastMessage: ConversationLastMessage | null;
    updatedAt: string;
}

export interface CreateDirectConversationRequest {
    userId?: number;
    userCode?: string;
}

export type ChatMessageDeliveryStatus = "SENDING" | "SENT" | "DELIVERED" | "READ" | "FAILED";

export interface ChatMessage {
    id: number;
    conversationId: number;
    senderId: number;
    senderName: string;
    content: string;
    status: ChatMessageDeliveryStatus;
    clientMessageId: string | null;
    createdAt: string;
}

export type ChatRoomMessage = ChatMessage;

export interface SendMessageRequest {
    clientMessageId: string;
    content: string;
}

export interface ConversationReadStateResponse {
    conversationId: number;
    lastReadMessageId: number;
    updatedAt: string;
}
