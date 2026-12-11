import { test } from 'node:test';
import assert from 'node:assert/strict';
import type { PoolClient } from 'pg';
import { createPool, runTransaction } from '../../src/foundation/db.js';
import { loadConfig } from '../../src/foundation/config.js';
import { hashPassword, verifyPassword, hashToken, newOpaqueToken } from '../../src/foundation/security.js';
import { Authenticator } from '../../src/foundation/auth.js';
import { orderMigrations, type Migration } from '../../src/foundation/migrations.js';
import { assertOwnership } from '../../../scripts/db/ownership.js';
import { ids } from '../../../scripts/db/demo.js';
import { testConfig } from './test-host.js';

test('config rejects missing secrets and invalid ports', () => {
  assert.throws(() => loadConfig({}), /DATABASE_URL/);
  assert.throws(() => loadConfig({ DATABASE_URL: 'postgres://localhost/db', ACCESS_TOKEN_SECRET: 'short' }), /32 bytes/);
  assert.throws(() => loadConfig({ DATABASE_URL: 'postgres://localhost/db', ACCESS_TOKEN_SECRET: testConfig.accessSecret, PORT: '65536' }), /PORT/);
});
test('scrypt preserves whitespace and opaque token hashes hide originals', async () => {
  const hash = await hashPassword(' password with space ');
  assert.equal(await verifyPassword(' password with space ', hash), true);
  assert.equal(await verifyPassword('password with space', hash), false);
  assert.equal(await verifyPassword('x', 'broken'), false);
  const token = newOpaqueToken();
  assert.equal(hashToken(token).length, 64);
  assert.notEqual(hashToken(token), token);
  assert.notEqual(newOpaqueToken(), token);
});
test('JWT auth checks signature, expiry and live DB session state', async () => {
  let active = true;
  const auth = new Authenticator(testConfig.accessSecret, { async isActive() { return active; } });
  const actor = { userId: ids.alice, sessionId: ids.bob };
  const token = await auth.issue(actor, 60);
  assert.deepEqual(await auth.authenticate(`Bearer ${token}`), actor);
  active = false;
  await assert.rejects(auth.authenticate(`Bearer ${token}`), { code: 'SESSION_REVOKED' });
  await assert.rejects(auth.authenticate(undefined), { code: 'AUTH_REQUIRED' });
  await assert.rejects(auth.authenticate('Bearer forged'), { code: 'AUTH_REQUIRED' });
  await assert.rejects(auth.authenticate(`Bearer ${await auth.issue(actor, -1)}`), { code: 'TOKEN_EXPIRED' });
});
test('Tx commit flushes callbacks after release; rollback discards; callback failure does not undo commit', async () => {
  const trace: string[] = [];
  const client = { async query(sql: string) { trace.push(sql); return { rows: [] }; }, release() { trace.push('release'); } } as unknown as Pick<PoolClient, 'query' | 'release'>;
  const result = await runTransaction(client, async tx => {
    await tx.query('INSERT');
    tx.afterCommit(() => { trace.push('event'); throw new Error('delivery failed'); });
    tx.afterCommit(() => { trace.push('second event'); });
    return 42;
  }, () => trace.push('event error'));
  assert.equal(result, 42);
  assert.deepEqual(trace, ['BEGIN', 'INSERT', 'COMMIT', 'release', 'event', 'event error', 'second event']);
  trace.length = 0;
  await assert.rejects(runTransaction(client, async tx => {
    tx.afterCommit(() => { trace.push('forbidden'); }); throw new Error('rollback');
  }, () => {}));
  assert.deepEqual(trace, ['BEGIN', 'ROLLBACK', 'release']);
  assert.equal(await runTransaction(client,async tx=>{tx.afterCommit(()=>{throw new Error('transport failed');});return 'committed';},()=>{throw new Error('reporter failed');}),'committed');
});
const migration = (id: string, dependsOn: string[] = []): Migration => ({ id, dependsOn, checksum: id, sql: '' });
test('migration graph detects duplicate/missing/cyclic dependencies and sorts deterministically', () => {
  assert.deepEqual(orderMigrations([migration('B', ['A']), migration('A')]).map(item => item.id), ['A', 'B']);
  assert.throws(() => orderMigrations([migration('A'), migration('A')]), /Duplicate/);
  assert.throws(() => orderMigrations([migration('A', ['B'])]), /Missing/);
  assert.throws(() => orderMigrations([migration('A', ['B']), migration('B', ['A'])]), /Cyclic/);
});
test('ownership rejects edits outside owner and unknown branch (including rename source)', () => {
  const rules = { version: 1, rules: [{ branches: ['akhoa'], paths: ['server/src/domain/**'] }] };
  assertOwnership(rules, 'akhoa', ['server/src/domain/identity/index.ts']);
  assert.throws(() => assertOwnership(rules, 'akhoa', ['app/src/Main.java']), /denied/);
  assert.throws(() => assertOwnership(rules, 'unknown', ['server/src/domain/test.ts']), /denied/);
});

test('config defaults proxy trust to loopback only and parses explicit narrow ranges', () => {
  const base = { DATABASE_URL: 'postgres://localhost/db', ACCESS_TOKEN_SECRET: testConfig.accessSecret };
  const defaults = loadConfig(base);
  assert.deepEqual(defaults.trustedProxies, ['127.0.0.1/32', '::1/128']);
  assert.equal(defaults.dbStatementTimeoutMs, 15000);
  assert.equal(defaults.dbLockTimeoutMs, 5000);
  assert.equal(defaults.dbIdleInTransactionTimeoutMs, 15000);
  const narrow = loadConfig({ ...base, TRUSTED_PROXY_CIDRS: '10.0.0.0/8, 192.168.0.0/16', DB_STATEMENT_TIMEOUT_MS: '9000' });
  assert.deepEqual(narrow.trustedProxies, ['10.0.0.0/8', '192.168.0.0/16']);
  assert.equal(narrow.dbStatementTimeoutMs, 9000);
  assert.deepEqual(loadConfig({ ...base, TRUSTED_PROXY_CIDRS: 'none' }).trustedProxies, []);
  assert.throws(() => loadConfig({ ...base, TRUSTED_PROXY_CIDRS: ' , ' }), /TRUSTED_PROXY_CIDRS/);
  assert.throws(() => loadConfig({ ...base, DB_LOCK_TIMEOUT_MS: '0' }), /millisecond/);
});
test('pool applies statement, lock and idle-in-transaction budgets', async () => {
  const pool = createPool('postgres://unused:unused@127.0.0.1:1/chianv_n1_test', {
    statementTimeoutMs: 15000, lockTimeoutMs: 5000, idleInTransactionTimeoutMs: 15000,
  });
  assert.equal(pool.options.statement_timeout, 15000);
  assert.equal(pool.options.lock_timeout, 5000);
  assert.equal(pool.options.idle_in_transaction_session_timeout, 15000);
  await pool.end();
});
