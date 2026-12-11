import { createApp } from '../../src/bootstrap/app.js';
import type { SessionLookup } from '../../src/foundation/auth.js';
import type { Config } from '../../src/foundation/config.js';

export const testConfig: Config = {
  port: 3101, host: '127.0.0.1', databaseUrl: 'postgres://unused:unused@127.0.0.1:1/chianv_n1_test',
  accessSecret: 'test-only-secret-32-bytes-minimum-length', accessLifetimeSeconds: 900,
  refreshLifetimeSeconds: 3600, resetLifetimeSeconds: 900,
  trustedProxies: ['127.0.0.1/32', '::1/128'],
  dbStatementTimeoutMs: 15000, dbLockTimeoutMs: 5000, dbIdleInTransactionTimeoutMs: 15000,
};
export async function createTestHost(sessions: SessionLookup = { async isActive() { return true; } }) {
  return createApp({ config: testConfig, sessionLookup: sessions, logger: false });
}
