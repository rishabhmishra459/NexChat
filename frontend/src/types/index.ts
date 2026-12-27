export interface AuthUser {
  id: string;
  username: string;
  email: string;
  displayName: string;
  bio?: string | null;
  avatarUrl?: string | null;
  emailVerified: boolean;
  mfaEnabled: boolean;
  themePreference: 'dark' | 'light';
  roles: string[];
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  user: AuthUser;
}

export interface UserSummary {
  id: string;
  username: string;
  displayName: string;
  bio?: string | null;
  avatarUrl?: string | null;
  online: boolean;
  lastSeenAt?: string | null;
  blocked: boolean;
}

export interface ConversationMember {
  userId: string;
  username: string;
  displayName: string;
  avatarUrl?: string | null;
  online: boolean;
  lastSeenAt?: string | null;
  role: 'OWNER' | 'ADMIN' | 'MEMBER';
}

export interface Conversation {
  id: string;
  type: 'DIRECT' | 'GROUP' | 'AI';
  title: string;
  description?: string | null;
  avatarUrl?: string | null;
  archived: boolean;
  unreadCount: number;
  lastMessagePreview?: string | null;
  lastMessageAt?: string | null;
  createdAt: string;
  members: ConversationMember[];
}

export interface Message {
  id: string;
  conversationId: string;
  senderId?: string | null;
  senderName: string;
  senderAvatar?: string | null;
  replyToId?: string | null;
  content: string;
  type: 'TEXT' | 'IMAGE' | 'FILE' | 'SYSTEM' | 'AI';
  aiGenerated: boolean;
  edited: boolean;
  deleted: boolean;
  deliveredAt?: string | null;
  createdAt: string;
  reactions: Record<string, number>;
  readBy: string[];
}

export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasNext: boolean;
}

export interface Attachment {
  id: string;
  conversationId: string;
  originalName: string;
  contentType: string;
  sizeBytes: number;
  signedDownloadUrl: string;
  createdAt: string;
}

export interface CallHistoryItem {
  id: string;
  conversationId: string;
  callerId: string;
  calleeId: string;
  callType: 'VOICE' | 'VIDEO';
  status: string;
  startedAt: string;
  answeredAt?: string | null;
  endedAt?: string | null;
  durationSec: number;
}
