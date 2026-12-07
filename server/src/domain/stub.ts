import type { FastifyInstance, FastifyRequest } from 'fastify';
import { unavailable } from '../foundation/errors.js';
import type { Operation } from './specification.js';
import type { Authenticator } from '../foundation/auth.js';
import type { Database } from '../foundation/db.js';
import type { AccessPort, MessagingPorts } from '../foundation/ports.js';

export interface DomainDependencies {
  db: Database; auth: Authenticator; access: AccessPort;
  messaging?: MessagingPorts;
}

export interface DomainModule {
  name: string;
  enabled: false;
  register(app: FastifyInstance, operations: Operation[]): Promise<void>;
}
export function createStubModule(name: string): DomainModule {
  return {
    name, enabled: false,
    async register(app, operations) {
      for (const operation of operations.filter(item => item.module === name)) {
        const schema: Record<string, unknown> = {};
        for (const [key, part] of [['body', 'body'], ['query', 'querystring'], ['params', 'params']] as const) {
          if (operation[key]) schema[part] = { $ref: `https://chianv.local/contracts/domain/schema.json#/$defs/${operation[key]}` };
        }
        app.route({ method: operation.method, url: `/api/v1${operation.path.replace(/\{(\w+)\}/g, ':$1')}`,
          schema, config: { public: operation.public },
          handler: (_request: FastifyRequest) => unavailable(name),
        });
      }
    },
  };
}
