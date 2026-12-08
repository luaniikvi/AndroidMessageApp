import Fastify, { LogController } from 'fastify';
import { Ajv } from 'ajv';
import addFormats from 'ajv-formats';
import rateLimit from '@fastify/rate-limit';
import type { Config } from '../foundation/config.js';
import { Authenticator, PgSessionLookup, type SessionLookup } from '../foundation/auth.js';
import { Database, createPool } from '../foundation/db.js';
import { installHttpFoundation, success } from '../foundation/http.js';
import { AccessRepository } from '../domain/access/repository.js';
import { AccessService } from '../domain/access/service.js';
import { createIdentityModule } from '../domain/identity/index.js';
import { createSocialModule } from '../domain/social/index.js';
import { createConversationsModule } from '../domain/conversations/index.js';
import { createGroupsModule } from '../domain/groups/index.js';
import { createPollsModule } from '../domain/polls/index.js';
import { createCallsModule, createCallSignalingStub } from '../domain/calls/index.js';
import { loadSpecification } from '../domain/specification.js';
import { loadMessagingFactory, type MessagingFactory } from './factories.js';
import { Pagination } from '../foundation/pagination.js';
import { unavailablePorts } from '../foundation/events.js';
import { loadResetDelivery, type ResetDelivery } from '../domain/identity/delivery.js';

export interface AppOptions { config: Config; database?: Database; sessionLookup?: SessionLookup; messagingFactory?: MessagingFactory; delivery?: ResetDelivery; logger?: boolean }
export async function createApp(options: AppOptions) {
  const app = Fastify({
    logger: options.logger === false ? false : { redact: ['req.headers.authorization', 'req.body', 'res.headers["set-cookie"]'] },
    logController: new LogController({ disableRequestLogging: true }), bodyLimit: 1024 * 1024,
  });
  const db = options.database ?? new Database(createPool(options.config.databaseUrl), () => {
    app.log.error({ code: 'AFTER_COMMIT_FAILED' }, 'Event delivery failed after commit');
  });
  if (!options.database) app.addHook('onClose', () => db.pool.end());
  const auth = new Authenticator(options.config.accessSecret, options.sessionLookup ?? new PgSessionLookup(db));
  const access = new AccessService(new AccessRepository(db));
  const callSignaling = createCallSignalingStub();
  const factory = options.messagingFactory ?? (options.config.messagingFactoryModule ? await loadMessagingFactory(options.config.messagingFactoryModule) : undefined);
  const messaging = factory ? await factory({ db, auth, access, domain: access, callSignaling }) : undefined;
  if (messaging) app.addHook('onClose', () => messaging.close());
  installHttpFoundation(app, auth);
  await app.register(rateLimit, { max: 100, timeWindow: '1 minute' });
  app.get('/health', { config: { public: true } }, async request => success({ status: 'ok', milestone: 0 }, request.id));
  app.get('/ready', { config: { public: true } }, async request => {
    await db.query('SELECT 1');
    return success({ database: 'connected' }, request.id);
  });
  const specification = await loadSpecification();
  app.addSchema(specification.common);
  app.addSchema(specification.domain);
  const validators = [false, true].map(coerceTypes => {
    const validator = new Ajv({ strict: false, coerceTypes, useDefaults: true, removeAdditional: false });
    addFormats.default(validator);
    validator.addSchema(specification.common); validator.addSchema(specification.domain);
    return validator;
  });
  // Query đến dưới dạng chuỗi HTTP; JSON body phải giữ nguyên type, không tự biến number thành password/string.
  app.setValidatorCompiler(({ schema, httpPart }) => validators[httpPart === 'querystring' ? 1 : 0]!.compile(schema));
  const dependencies = { db, auth, access, config: options.config, pagination: new Pagination(options.config.accessSecret),
    messaging: messaging?.ports ?? unavailablePorts(), delivery: options.delivery ?? await loadResetDelivery(options.config.resetDeliveryModule),
    revokeCalls: async (_tx: import('../foundation/db.js').Tx, _ids: string[]) => {} };
  const modules = [createIdentityModule(dependencies), createSocialModule(dependencies), createConversationsModule(dependencies), createGroupsModule(dependencies), createPollsModule(dependencies), createCallsModule(dependencies)];
  for (const module of modules) await module.register(app, specification.operations);
  if (messaging) await messaging.register(app);
  else app.log.info('Baseline N1: N2 factory absent; messaging/realtime/push unavailable');
  return { app, db, auth, access, callSignaling, modules };
}
