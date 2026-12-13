import { createModule, actor, body, params, type DomainDependencies } from '../module.js';
import type { Tx } from '../../foundation/db.js';
import type { PageQuery } from '../../foundation/pagination.js';
import { SocialService } from './service.js';
export function createSocialModule(d: DomainDependencies, blockCalls?: (tx: Tx, a: string, b: string) => Promise<void>) {
  const service = new SocialService(d, blockCalls);
  return createModule('social', {
    'GET /users': request => service.users(actor(request), request.query as PageQuery),
    'GET /users/{userId}': request => d.access.getUserPublic(actor(request).userId, params(request).userId!),
    'GET /users/{userId}/activity': request => service.activity(actor(request), params(request).userId!),
    'POST /friend-requests': request => service.send(actor(request), body<{ targetUserId: string }>(request).targetUserId),
    'GET /friend-requests': request => service.requests(actor(request), request.query as PageQuery),
    'PUT /friend-requests/{id}': request => service.action(actor(request), params(request).id!, body<{ action: 'ACCEPT'|'REJECT'|'CANCEL' }>(request).action),
    'GET /friends': request => service.relations(actor(request), 'friends', request.query as PageQuery),
    'DELETE /friends/{userId}': request => service.removeFriend(actor(request), params(request).userId!),
    'GET /blocks': request => service.relations(actor(request), 'blocks', request.query as PageQuery),
    'PUT /blocks/{userId}': request => service.block(actor(request), params(request).userId!, true),
    'DELETE /blocks/{userId}': request => service.block(actor(request), params(request).userId!, false),
  });
}
