import { randomUUID } from 'node:crypto';
import type { Attachment, Message, ConversationSummary, V1Event } from '../../src/foundation/dto.js';
import type { AccessPort, MessagingPorts } from '../../src/foundation/ports.js';
import { AppError } from '../../src/foundation/errors.js';

// Adapter test có fail/deny/record, không phải messaging implementation thật.
export function runtimePorts(access: AccessPort) {
  const events: V1Event[] = [], revokedSessions: string[] = [], revokedAccess: string[] = [];
  const messages = new Map<string, Message>(), summaries = new Map<string, ConversationSummary>();
  const attachments = new Map<string, { userId: string; conversationId?: string; attachment: Attachment }>();
  const state = { failMessage: false, failSummary: false, failEvents: false };
  const ports: MessagingPorts = {
    chatSummary: { async getMany(actorId, ids, tx) {
      if (state.failSummary) throw new AppError(503, 'SERVICE_UNAVAILABLE', 'Fake summary failure');
      const result = new Map<string, ConversationSummary>();
      for (const id of ids) {
        await access.authorize(actorId, id, 'READ', tx);
        result.set(id, summaries.get(id) ?? { conversationId: id, lastMessageId: null, lastSeq: 0, lastMessagePreview: null, lastMessageAt: null, unreadCount: 0 });
      }
      return result;
    } },
    messageCommands: { async createPollAnnouncement(tx, input) {
      await access.authorize(input.actorId, input.conversationId, 'SEND', tx);
      if (state.failMessage) throw new AppError(503, 'SERVICE_UNAVAILABLE', 'Fake message failure');
      const key = `${input.actorId}:${input.clientMessageId}`, existing = messages.get(key);
      if (existing) {
        if (existing.pollId !== input.pollId || existing.conversationId !== input.conversationId) throw new AppError(409, 'IDEMPOTENCY_CONFLICT', 'Fake message conflict');
        return existing;
      }
      const message: Message = { id: randomUUID(), clientMessageId: input.clientMessageId, conversationId: input.conversationId,
        senderId: input.actorId, seq: 1, type: 'POLL', text: null, attachments: [], pollId: input.pollId, replyTo: null,
        forwarded: false, recalled: false, reactions: [], pinned: false, receiptCounts: { recipientCount: 0, deliveredCount: 0, readCount: 0 }, createdAt: new Date().toISOString(), revision: 1 };
      tx.afterCommit(() => { messages.set(key, message); events.push({ eventId: randomUUID(), version: 1, type: 'message.created', occurredAt: message.createdAt, conversationId: message.conversationId, data: { message } }); });
      return message;
    } },
    attachments: { async assertAssignable(actorId, id, purpose, conversationId) {
      const record = attachments.get(id);
      if (!record || record.userId !== actorId || record.attachment.purpose !== purpose || record.conversationId !== conversationId) throw new AppError(403, 'ACCESS_DENIED', 'Fake attachment denied');
      return record.attachment;
    } },
    presence: { async getVisibleActivity(actorId, userId) {
      return { userId, state: (await access.getActivityPolicy(actorId, userId)).allowed ? 'ONLINE' : 'UNKNOWN', lastSeenAt: null };
    } },
    events: { async publish(event) { if (state.failEvents) throw new Error('Fake transport failure'); events.push(event); },
      async revokeSession(id) { revokedSessions.push(id); }, async revokeConversationAccess(id, userId) { revokedAccess.push(`${id}:${userId}`); } },
  };
  return { ports, state, events, messages, summaries, attachments, revokedSessions, revokedAccess };
}
