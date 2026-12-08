import { createModule, actor, body, params, type DomainDependencies } from '../module.js';
import type { PageQuery } from '../../foundation/pagination.js';
import { GroupService } from './service.js';
export function createGroupsModule(d: DomainDependencies) {
  const service = new GroupService(d);
  return createModule('groups', {
    'POST /groups': request => service.create(actor(request), body(request)),
    'PATCH /groups/{id}': request => service.update(actor(request), params(request).id!, body(request)),
    'GET /groups/{id}/members': request => service.members(actor(request), params(request).id!, request.query as PageQuery),
    'POST /groups/{id}/members': request => service.add(actor(request), params(request).id!, body<{ userIds: string[] }>(request).userIds),
    'PATCH /groups/{id}/members/{userId}': request => service.role(actor(request), params(request).id!, params(request).userId!, body<{ role: 'ADMIN'|'MEMBER' }>(request).role),
    'DELETE /groups/{id}/members/{userId}': request => service.remove(actor(request), params(request).id!, params(request).userId!),
    'PUT /groups/{id}/owner': request => service.owner(actor(request), params(request).id!, body<{ userId: string }>(request).userId),
    'POST /groups/{id}/leave': request => service.leave(actor(request), params(request).id!),
  });
}
