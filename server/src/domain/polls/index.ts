import { createModule, actor, body, params, type DomainDependencies } from '../module.js';
import { PollService } from './service.js';
export function createPollsModule(d: DomainDependencies) {
  const service = new PollService(d);
  return createModule('polls', {
    'POST /conversations/{id}/polls': request => service.create(actor(request), params(request).id!, body(request)),
    'GET /polls/{pollId}': request => service.project(actor(request).userId, params(request).pollId!),
    'PUT /polls/{pollId}/vote': request => service.vote(actor(request), params(request).pollId!, body<{ optionId: string }>(request).optionId),
    'POST /polls/{pollId}/close': request => service.close(actor(request), params(request).pollId!),
  });
}
