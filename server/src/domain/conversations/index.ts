import { createModule, actor, body, params, type DomainDependencies } from '../module.js';
import type { ConversationPreferences } from '../../foundation/dto.js';
import type { PageQuery } from '../../foundation/pagination.js';
import { ConversationService } from './service.js';
export function createConversationsModule(d: DomainDependencies) {
  const service = new ConversationService(d);
  return createModule('conversations', {
    'POST /conversations/direct': async (request, reply) => { const result = await service.direct(actor(request), body<{ peerId: string }>(request).peerId); reply.code(result.created ? 201 : 200); return result.conversation; },
    'GET /conversations': request => service.list(actor(request), request.query as PageQuery),
    'GET /conversations/{id}': request => service.project(actor(request).userId, params(request).id!),
    'PATCH /conversations/{id}/preferences': request => service.preferences(actor(request), params(request).id!, body<Partial<ConversationPreferences>>(request)),
  });
}
