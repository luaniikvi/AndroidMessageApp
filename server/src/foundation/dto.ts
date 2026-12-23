export type UUID = string;
export type Timestamp = string;
export interface Page<T> { items: T[]; nextCursor: string | null }
export interface UserPublic { profileVisible?: boolean; blocked?: boolean; blockedByMe?: boolean; id: UUID; displayName: string; username?: string; relationship?: 'FRIENDS'|'INCOMING'|'OUTGOING'; avatarAttachmentId: UUID | null; bio: string | null }
export interface Privacy { profileVisibility: 'EVERYONE' | 'FRIENDS'; activityVisible: boolean; allowStrangerMessages: boolean; allowStrangerCalls: boolean }
export interface UserSelf extends UserPublic { email: string; privacy: Privacy; createdAt: Timestamp }
export interface Session { user: UserSelf; accessToken: string; accessExpiresAt: Timestamp; refreshToken: string; refreshExpiresAt: Timestamp }
export type Role = 'OWNER' | 'ADMIN' | 'MEMBER';
export interface Member { user: UserPublic; role: Role; joinedAt: Timestamp }
export interface ConversationSummary { conversationId: UUID; lastMessageId: UUID | null; lastSeq: number; lastMessagePreview: string | null; lastMessageAt: Timestamp | null; unreadCount: number }
export interface ConversationPreferences { pinned: boolean; hidden: boolean; muted: boolean }
export interface Conversation { id: UUID; type: 'DIRECT' | 'GROUP'; title: string; avatarAttachmentId: UUID | null; peer: UserPublic | null; stranger: boolean; myRole: Role | null; preferences: ConversationPreferences; summary: ConversationSummary; createdAt: Timestamp }
export interface FriendRequest { id: UUID; from: UserPublic; to: UserPublic; status: 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'CANCELLED'; createdAt: Timestamp }
export interface PollOption { id: UUID; text: string; voteCount: number }
export interface Poll { id: UUID; conversationId: UUID; creatorId: UUID; question: string; options: PollOption[]; myOptionId: UUID | null; totalVoters: number; closed: boolean; version: number; createdAt: Timestamp }
export interface Attachment { id: UUID; purpose: 'CHAT' | 'AVATAR' | 'GROUP_AVATAR'; fileName: string; mimeType: string; sizeBytes: number; createdAt: Timestamp }
export interface Activity { userId: UUID; state: 'ONLINE' | 'OFFLINE' | 'UNKNOWN'; lastSeenAt: Timestamp | null }
// Kiểu wire dùng tại port; N2 sở hữu implementation và schema Message chuẩn.
export interface GroupCallEvent {
  roomId: UUID; video: boolean; kind: 'START'|'JOIN'|'LEAVE'|'VIDEO'|'END'; seconds?: number;
}
export interface Message {
  groupCall?: GroupCallEvent;
  id: UUID; clientMessageId: UUID; conversationId: UUID; senderId: UUID; seq: number;
  type: 'TEXT' | 'FILE' | 'POLL'; text: string | null; attachments: Attachment[]; pollId: UUID | null;
  replyTo: { messageId: UUID; senderId: UUID; textPreview: string | null; type: 'TEXT' | 'FILE' | 'POLL'; recalled: boolean } | null;
  forwarded: boolean; recalled: boolean; reactions: { emoji: string; count: number; mine: boolean }[];
  pinned: boolean; receiptCounts: { recipientCount: number; deliveredCount: number; readCount: number };
  createdAt: Timestamp; revision: number;
}
export type CallState = 'RINGING' | 'CONNECTING' | 'ACTIVE' | 'ENDED';
export type CallEndReason = 'DECLINED' | 'MISSED' | 'CANCELLED' | 'HANGUP' | 'CONNECTION_FAILED' | 'DISCONNECTED' | 'SESSION_REVOKED' | 'ACCESS_REVOKED' | 'PERMISSION_DENIED';
export interface Call {
  id: UUID; conversationId: UUID; callerId: UUID; calleeId: UUID; mode: 'AUDIO' | 'VIDEO'; state: CallState; version: number;
  createdAt: Timestamp; answeredAt: Timestamp | null; connectedAt: Timestamp | null; endedAt: Timestamp | null;
  expiresAt: Timestamp | null; endReason: CallEndReason | null; endedBy: UUID | null; canControl: boolean;
}
export type CallSignal = {
  requestId: string; signalId: UUID; callId: UUID; negotiationId: UUID;
} & ({ type: 'OFFER' | 'ANSWER'; sdp: string; candidate?: never }
  | { type: 'ICE'; sdp?: never; candidate: { candidate: string; sdpMid: string | null; sdpMLineIndex: number | null } });

type EventData = {
  'conversation.updated': { conversationId: UUID };
  'membership.changed': { conversationId: UUID; userId: UUID; action: 'ADDED' | 'REMOVED' | 'ROLE_CHANGED' };
  'poll.updated': { pollId: UUID; version: number };
  'session.revoked': { sessionId: UUID };
  'call.invited': { callId: UUID; version: number };
  'call.updated': { callId: UUID; version: number };
  'call.signal': SignalEvent<CallSignal>;
  'message.created': { message: Message };
  'message.recalled': { message: Message };
  'message.reactionChanged': { messageId: UUID; revision: number };
  'message.pinChanged': { messageId: UUID; revision: number; pinned: boolean };
  'receipt.updated': { cursor: { conversationId: UUID; userId: UUID; deliveredUpToSeq: number; readUpToSeq: number; updatedAt: Timestamp } };
  'typing.changed': { conversationId: UUID; userId: UUID; isTyping: boolean; expiresAt: Timestamp };
  'presence.changed': { activity: Activity };
};
type SignalEvent<T> = T extends CallSignal ? Omit<T, 'requestId'> & { fromUserId: UUID } : never;
export type V1Event = { [K in keyof EventData]: { eventId: UUID; version: 1; type: K; occurredAt: Timestamp; conversationId: UUID | null; data: EventData[K] } }[keyof EventData];
