import type { ActorSession } from './auth.js';
import type { Tx } from './db.js';
import type { Activity, Attachment, CallSignal, ConversationSummary, Message, Role, UserPublic, UUID, V1Event } from './dto.js';

export type AccessAction = 'READ' | 'SEND' | 'MESSAGE' | 'CALL' | 'PIN' | 'MANAGE';
export interface AccessGrant { conversationId: UUID; type: 'DIRECT' | 'GROUP'; memberIds: UUID[]; myRole: Role | null }
export interface AccessPort {
  checkStrangerPolicy?(actorId: UUID, peerId: UUID, action: 'MESSAGE' | 'CALL', tx?: Tx): Promise<void>;
  authorize(actorId: UUID, conversationId: UUID, action: AccessAction, tx?: Tx): Promise<AccessGrant>;
  getUserPublic(actorId: UUID, targetUserId: UUID, tx?: Tx): Promise<UserPublic>;
  getActivityPolicy(actorId: UUID, targetUserId: UUID, tx?: Tx): Promise<{ allowed: boolean }>;
}
// Đề xuất Mốc 0: facade read-only, cần review N2 trước khi chốt baseline-v1.
export type DomainPort = Pick<AccessPort, 'getUserPublic' | 'getActivityPolicy'>;
export interface ChatSummaryPort { getMany(actorId: UUID, conversationIds: UUID[], tx?: Tx): Promise<Map<UUID, ConversationSummary>> }
export interface MessageCommands {
  announceGroupCall?(tx: Tx, user: UUID, conversation: UUID, id: UUID, event: import('./dto.js').GroupCallEvent): Promise<string>;
  createPollAnnouncement(tx: Tx, input: { actorId: UUID; conversationId: UUID; pollId: UUID; clientMessageId: UUID }): Promise<Message>;
}
export interface AttachmentPort {
  assertAssignable(actorId: UUID, attachmentId: UUID, purpose: Attachment['purpose'], conversationId?: UUID, tx?: Tx): Promise<Attachment>;
}
export interface PresencePort { getVisibleActivity(actorId: UUID, targetUserId: UUID): Promise<Activity> }
export interface EventPublisher {
  publish(event: V1Event): Promise<void>;
  revokeConversationAccess(conversationId: UUID, userId: UUID): Promise<void>;
  revokeSession(sessionId: UUID): Promise<void>;
}
export interface CallSignalingPort {
  authorizeAndRoute(actorSession: ActorSession, signal: CallSignal): Promise<{ peerSessionId: UUID; normalizedSignal: CallSignal }>;
}
export interface MessagingPorts { chatSummary: ChatSummaryPort; messageCommands: MessageCommands; attachments: AttachmentPort; presence: PresencePort; events: EventPublisher }
