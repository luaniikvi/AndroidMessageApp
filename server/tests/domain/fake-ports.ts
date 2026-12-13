import type { Attachment, Message, UUID, V1Event } from '../../src/foundation/dto.js';
import type { MessagingPorts } from '../../src/foundation/ports.js';
import { AppError } from '../../src/foundation/errors.js';

export function fakePorts(message: Message, attachments = new Map<UUID, { ownerId: UUID; conversationId?: UUID; value: Attachment }>()) {
  const events: V1Event[] = [];
  const revokedSessions: string[] = [];
  const revokedAccess: string[] = [];
  const ports: MessagingPorts = {
    chatSummary: { async getMany(_actorId, conversationIds) {
      return new Map(conversationIds.map(conversationId => [conversationId, { conversationId, lastMessageId: null, lastSeq: 0, lastMessagePreview: null, lastMessageAt: null, unreadCount: 0 }]));
    } },
    messageCommands: { async createPollAnnouncement(tx, input) {
      if (input.pollId !== message.pollId || input.actorId !== message.senderId || input.conversationId !== message.conversationId || input.clientMessageId !== message.clientMessageId) throw new Error('Fake input mismatch');
      tx.afterCommit(() => { events.push({ eventId: message.id, version: 1, type: 'message.created', occurredAt: message.createdAt, conversationId: message.conversationId, data: { message } }); });
      return message;
    } },
    attachments: { async assertAssignable(actorId, id, purpose, conversationId) {
      const item = attachments.get(id);
      if (!item || item.ownerId !== actorId || item.value.purpose !== purpose || item.conversationId !== conversationId) throw new AppError(403, 'ACCESS_DENIED', 'File không được gán');
      return item.value;
    } },
    presence: { async getVisibleActivity(_actorId, userId) { return { userId, state: 'UNKNOWN', lastSeenAt: null }; } },
    events: {
      async publish(event) { events.push(event); },
      async revokeSession(sessionId) { revokedSessions.push(sessionId); },
      async revokeConversationAccess(conversationId, userId) { revokedAccess.push(`${conversationId}:${userId}`); },
    },
  };
  return { ports, events, revokedSessions, revokedAccess };
}
