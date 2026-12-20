import { test } from 'node:test';
import assert from 'node:assert/strict';
import { loadConfig } from '../../src/foundation/config.js';

test('default session lasts 90 days and respects deployment overrides', () => {
  const env = { DATABASE_URL: 'postgres://unused:unused@127.0.0.1:1/messaging_test',
    ACCESS_TOKEN_SECRET: 'session-lifetime-test-secret-at-least-32-bytes' };
  assert.equal(loadConfig(env).accessLifetimeSeconds, 900);
  assert.equal(loadConfig(env).refreshLifetimeSeconds, 7776000);
  assert.equal(loadConfig({ ...env, REFRESH_LIFETIME_SECONDS: '3600' }).refreshLifetimeSeconds, 3600);
});
