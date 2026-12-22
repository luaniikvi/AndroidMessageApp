import type { FastifyInstance, FastifyReply, FastifyRequest } from 'fastify';
import type { Operation } from './specification.js';
import type { Authenticator, ActorSession } from '../foundation/auth.js';
import type { Database, Tx } from '../foundation/db.js';
import type { AccessPort, MessagingPorts } from '../foundation/ports.js';
import type { Config } from '../foundation/config.js';
import type { Pagination } from '../foundation/pagination.js';
import type { ResetDelivery } from './identity/delivery.js';
import { success } from '../foundation/http.js';
import { AppError } from '../foundation/errors.js';

export interface DomainDependencies {
  db: Database; auth: Authenticator; access: AccessPort; config: Config; pagination: Pagination;
  messaging: MessagingPorts; delivery: ResetDelivery;
  inGroupCall?(userId: string): boolean;
  revokeCalls(tx: Tx, sessionIds: string[]): Promise<void>;
}
export type Handler = (request: FastifyRequest, reply: FastifyReply) => Promise<unknown>;
export type Handlers = Record<string, Handler>;
export interface DomainModule { name: string; enabled: boolean; register(app: FastifyInstance, operations: Operation[]): Promise<void> }
export function createModule(name: string, handlers: Handlers): DomainModule {
  return { name, enabled: true, async register(app, operations) {
    for (const op of operations.filter(item => item.module === name)) {
      const handler = handlers[`${op.method} ${op.path}`];
      if (!handler) throw new Error(`Missing domain handler: ${op.operationId}`);
      const schema: Record<string, unknown> = {};
      for (const [key, part] of [['body', 'body'], ['query', 'querystring'], ['params', 'params']] as const) {
        if (op[key]) schema[part] = { $ref: `https://contracts.androidmessageapp.local/contracts/domain/schema.json#/$defs/${op[key]}` };
      }
      app.route({ method: op.method, url: `/api/v1${op.path.replace(/\{(\w+)\}/g, ':$1')}`, schema,
        config: { public: op.public, ...(op.public ? { rateLimit: { max: 20, timeWindow: '1 minute' } } : {}) }, handler: async (request, reply) => {
          reply.code(op.status);
          return success(await handler(request, reply), request.id);
        } });
    }
  } };
}
export function actor(request: FastifyRequest): ActorSession {
  if (!request.actor) throw new AppError(401, 'AUTH_REQUIRED', 'Cần đăng nhập');
  return request.actor;
}
export const body = <T>(request: FastifyRequest) => request.body as T;
export const params = (request: FastifyRequest) => request.params as Record<string, string>;
