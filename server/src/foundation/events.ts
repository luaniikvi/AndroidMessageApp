import { randomUUID } from 'node:crypto';
import type { Tx } from './db.js';
import type { EventPublisher, MessagingPorts } from './ports.js';
import type { V1Event } from './dto.js';
import { AppError } from './errors.js';

export function emit(tx: Tx, publisher: EventPublisher, event: V1Event) {
  tx.afterCommit(() => publisher.publish(event));
}
export function event<K extends V1Event['type']>(type: K, conversationId: string | null,
  data: Extract<V1Event, { type: K }>['data']): Extract<V1Event, { type: K }> {
  return { eventId: randomUUID(), version: 1, type, occurredAt: new Date().toISOString(), conversationId, data } as Extract<V1Event, { type: K }>;
}
export const conversationUpdated = (tx: Tx, publisher: EventPublisher, id: string) => emit(tx, publisher, event('conversation.updated', id, { conversationId: id }));
export function unavailablePorts(): MessagingPorts {
  const fail = async (): Promise<never> => { throw new AppError(503, 'SERVICE_UNAVAILABLE', 'Chưa cấu hình adapter N2 thật'); };
  return { chatSummary: { getMany: fail }, messageCommands: { createPollAnnouncement: fail },
    attachments: { assertAssignable: fail }, presence: { getVisibleActivity: fail },
    events: { publish: fail, revokeSession: fail, revokeConversationAccess: fail } };
}
