import type { FastifyInstance } from 'fastify';
import { createApp } from './app.js';
import { integratedMessaging } from './integrated.js';
import { loadConfig } from '../foundation/config.js';
import type { Config } from '../foundation/config.js';
import { loadPushSender } from '../push/provider.js';
import { RetentionWorker } from '../maintenance/retention.js';
import { verifySchema as checkSchema } from '../foundation/schema.js';

export const DEFAULT_SHUTDOWN_TIMEOUT_MS = 10_000;

export async function productionMessaging(config: Config) {
  return integratedMessaging({ sendPush: await loadPushSender(config.push) });
}

export interface RuntimeRetention {
  readonly intervalMs: number;
  sweep(): Promise<unknown>;
  close(): Promise<void>;
}

interface RuntimeHost {
  app: FastifyInstance;
  db: { query(sql: string): Promise<unknown> };
  calls: { sweep(): Promise<unknown> };
  retention?: RuntimeRetention;
  /** Startup schema guard; supplied by runBackend so a drifted database fails at boot. */
  verifySchema?: () => Promise<void>;
}

/** One lifecycle for integrated and explicitly domain-only processes. */
export async function startRuntime({ app, db, calls, retention, verifySchema }: RuntimeHost,
  address: { host: string; port: number }, intervalMs = 1000, shutdownTimeoutMs = DEFAULT_SHUTDOWN_TIMEOUT_MS,
  forceExit: (code: number) => void = code => process.exit(code)) {
  let worker: NodeJS.Timeout | undefined;
  let retentionWorker: NodeJS.Timeout | undefined;
  let pending: Promise<unknown> | undefined;
  let retentionPending: Promise<unknown> | undefined;
  let shutdownTimer: NodeJS.Timeout | undefined;
  const stop = () => {
    if (worker) clearInterval(worker);
    if (retentionWorker) clearInterval(retentionWorker);
    process.off('SIGINT', shutdown);
    process.off('SIGTERM', shutdown);
  };
  const shutdown = () => {
    app.log.info('Server shutdown requested');
    stop();
    shutdownTimer = setTimeout(() => {
      app.log.error({ code: 'SHUTDOWN_TIMEOUT' }, 'Server shutdown timed out');
      forceExit(1);
    }, shutdownTimeoutMs);
    void app.close().then(() => {
      if (shutdownTimer) clearTimeout(shutdownTimer);
      app.log.info('Server shutdown completed');
    }).catch(() => {
      if (shutdownTimer) clearTimeout(shutdownTimer);
      app.log.error({ code: 'SHUTDOWN_FAILED' }, 'Server shutdown failed');
      process.exitCode = 1;
    });
  };
  // Drain in-flight sweeps before onClose releases messaging/database resources.
  app.addHook('preClose', async () => {
    stop();
    if (retention) await retention.close();
    await pending;
    await retentionPending;
  });
  try {
    await db.query('SELECT 1');
    // A database left behind by an older schema.sql accepted connections but failed every request
    // with 500 INTERNAL_ERROR; fail the boot instead so the mismatch is visible immediately.
    if (verifySchema) await verifySchema();
    await calls.sweep();
    worker = setInterval(() => {
      if (pending) return;
      pending = calls.sweep()
        .catch(() => app.log.error({ code: 'CALL_SWEEP_FAILED' }, 'Call sweep failed'))
        .finally(() => { pending = undefined; });
    }, intervalMs);
    worker.unref();
    if (retention) {
      // First run waits for the interval, so nothing is deleted before the schema is known ready.
      retentionWorker = setInterval(() => {
        if (retentionPending) return;
        retentionPending = retention.sweep()
          .catch(() => app.log.error({ code: 'RETENTION_SWEEP_FAILED' }, 'Retention sweep failed'))
          .finally(() => { retentionPending = undefined; });
      }, retention.intervalMs);
      retentionWorker.unref();
    }
    await app.listen(address);
    process.once('SIGINT', shutdown);
    process.once('SIGTERM', shutdown);
    return app;
  } catch (error) {
    stop();
    if (shutdownTimer) clearTimeout(shutdownTimer);
    await app.close();
    throw error;
  }
}

export async function runBackend(n1Only = false,
  forceExit: (code: number) => void = code => process.exit(code)) {
  try {
    const config = loadConfig();
    const host = await createApp({ config,
      messagingFactory: n1Only ? undefined : await productionMessaging(config) });
    if (!n1Only) host.app.log.info({ pushProvider: config.push?.mode ?? 'disabled' }, 'Push provider state');
    // OPS-05: a provider that is configured but broken must be visible at boot, and a
    // provider that is simply absent must say so once instead of failing later per request.
    host.app.log.info({
      resetDelivery: Boolean(config.resetDeliveryModule),
      turn: Boolean(config.turnSecret && config.turnUrls?.length),
      turnUrls: config.turnUrls?.length ?? 0,
    }, 'Provider configuration');
    await startRuntime({ ...host, retention: new RetentionWorker(host.db),
      verifySchema: () => checkSchema(host.db) }, { host: config.host, port: config.port });
  } catch (error) {
    // Never expose database URLs or credentials; config errors are static, provider/driver
    // messages are redacted against connection strings before printing.
    const raw = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
    const safe = raw.replace(/postgres(?:ql)?:\/\/[^\s]+/gi, '[redacted]');
    console.error(`Server startup failed: ${safe}`);
    console.error('Verify environment, PostgreSQL and schema.sql.');
    // A failed boot must not linger with an open pool/listener: exit non-zero promptly so a
    // supervisor sees the dead child and restarts instead of a hung bound-but-silent port.
    process.exitCode = 1;
    forceExit(1);
  }
}
