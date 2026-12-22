import { createHash } from 'node:crypto';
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
import { createCallsModule } from '../domain/calls/index.js';
import { registerGroupCalls } from '../domain/calls/rooms.js';
import { CallService } from '../domain/calls/service.js';
import { createCallSignaling } from '../domain/calls/signaling.js';
import type { DomainDependencies } from '../domain/module.js';
import { AppError } from '../foundation/errors.js';
import { loadSpecification } from '../domain/specification.js';
import { loadMessagingFactory, type MessagingFactory } from './factories.js';
import { Pagination } from '../foundation/pagination.js';
import { unavailablePorts } from '../foundation/events.js';
import { loadResetDelivery, type ResetDelivery } from '../domain/identity/delivery.js';

export interface AppOptions { config: Config; database?: Database; sessionLookup?: SessionLookup; messagingFactory?: MessagingFactory; delivery?: ResetDelivery; clock?:()=>number; logger?: boolean }
export async function createApp(options: AppOptions) {
  const app = Fastify({
    logger: options.logger === false ? false : { redact: ['req.headers.authorization', 'req.body', 'res.headers["set-cookie"]'] },
    logController: new LogController({ disableRequestLogging: true }), bodyLimit: 1024 * 1024, trustProxy: options.config.trustedProxies.length ? options.config.trustedProxies : undefined,
  });
  const db = options.database ?? new Database(createPool(options.config.databaseUrl, { statementTimeoutMs: options.config.dbStatementTimeoutMs, lockTimeoutMs: options.config.dbLockTimeoutMs, idleInTransactionTimeoutMs: options.config.dbIdleInTransactionTimeoutMs }), (error) => {
    // OPS-05: a failed provider call must be diagnosable. Only the error class and a
    // redacted message are logged — never the reset token or SMTP credentials.
    const raw = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
    const safe = raw
      .replace(/postgres(?:ql)?:\/\/[^\s]+/gi, '[redacted]')
      .replace(/(password|pass|token|secret|assertion)=[^\s&]*/gi, '$1=[redacted]')
      .slice(0, 300);
    app.log.error({ code: 'AFTER_COMMIT_FAILED', detail: safe }, 'Event delivery failed after commit');
  });
  let poolClosed: Promise<void> | undefined;
  const closePool = () => poolClosed ??= db.pool.end();
  if (!options.database) app.addHook('onClose', closePool);
  try {
  const auth = new Authenticator(options.config.accessSecret, options.sessionLookup ?? new PgSessionLookup(db));
  const access = new AccessService(new AccessRepository(db));
  const dependencies:DomainDependencies = { db, auth, access, config: options.config, pagination: new Pagination(options.config.accessSecret,options.clock),
    messaging: unavailablePorts(), delivery: options.delivery ?? await loadResetDelivery(options.config.resetDeliveryModule),
    revokeCalls: (tx,ids)=>calls.endSessions(tx,ids) };
  const calls=new CallService(dependencies,options.clock);
  const callSignaling = await createCallSignaling(calls);
  const factory = options.messagingFactory ?? (options.config.messagingFactoryModule ? await loadMessagingFactory(options.config.messagingFactoryModule) : undefined);
  const messaging = factory ? await factory({ db, auth, access, domain: access, callSignaling, signalingActivity:{heartbeat:(actor,id)=>calls.heartbeat(actor,id)} }) : undefined;
  dependencies.messaging=messaging?.ports??unavailablePorts();
  if (messaging) app.addHook('onClose', () => messaging.close());
  installHttpFoundation(app, auth);
  if(!messaging)app.addHook('preHandler',async request=>{
    const route=request.routeOptions.url??'';
    const eventWrite=request.method!=='GET'&&(
      /^\/api\/v1\/(conversations|groups|polls|calls)(\/|$)/.test(route)
      ||['/api/v1/auth/logout','/api/v1/auth/password-reset/confirm','/api/v1/me/password'].includes(route));
    if(eventWrite)throw new AppError(503,'SERVICE_UNAVAILABLE','Thao tác cần EventPublisher/ports N2 thật; dùng demo:n1 riêng khi kiểm thử độc lập');
  });
  await app.register(rateLimit, {
    max: options.config.rateLimitMax, timeWindow: '1 minute',
    // Bucket per credential, not per socket address: every client of this deployment reaches the
    // API through one tunnel address, so an address key put all accounts (and all devices of one
    // account) into a single 100/min budget and one chatty inbox starved every other request with
    // 429. The digest keeps token material out of the LRU. Public routes (login, register, reset)
    // stay keyed by address so a forged bearer value cannot mint a fresh brute-force budget.
    keyGenerator: (request: {
      headers: Record<string, string | string[] | undefined>; ip: string;
      routeOptions?: { config?: { public?: boolean } };
    }) => {
      if (request.routeOptions?.config?.public === true) return `ip:${request.ip}`;
      const header = request.headers.authorization;
      const value = Array.isArray(header) ? header[0] : header;
      const match = /^Bearer (\S+)$/i.exec(value ?? '');
      if (match) return `u:${createHash('sha256').update(match[1]!).digest('hex').slice(0, 32)}`;
      return `ip:${request.ip}`;
    },
  });
  app.get('/health', { config: { public: true } }, async request => success({ status: 'ok', milestone: 4 }, request.id));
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
  const modules = [createIdentityModule(dependencies), createSocialModule(dependencies,(tx,a,b)=>calls.block(tx,a,b)), createConversationsModule(dependencies), createGroupsModule(dependencies), createPollsModule(dependencies), createCallsModule(calls)];
  for (const module of modules) await module.register(app, specification.operations);
  if (messaging) registerGroupCalls(app, dependencies);
  if (messaging) await messaging.register(app);
  else app.log.warn('N1 domain active; N2 factory absent, dependent APIs return SERVICE_UNAVAILABLE; no fake fallback');
  return { app, db, auth, access, callSignaling, calls, modules };
  } catch (error) {
    try { await app.close(); }
    finally { if (!options.database) await closePool(); }
    throw error;
  }
}
