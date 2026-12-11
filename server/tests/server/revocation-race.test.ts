import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { request as httpRequest } from 'node:http';
import { fileURLToPath } from 'node:url';
import type { FastifyInstance, HTTPMethods } from 'fastify';
import { withTestDatabase } from '../domain/database-host.js';
import { discoverMigrations, migrate } from '../../src/foundation/migrations.js';
import { createApp } from '../../src/bootstrap/app.js';
import { integratedMessaging } from '../../src/bootstrap/integrated.js';
import { loadConfig } from '../../src/foundation/config.js';
import { Database } from '../../src/foundation/db.js';
import type { Message, Session } from '../../src/foundation/dto.js';

interface Pair {
  owner: Session;
  peer: Session;
  conversationId: string;
  email: string;
  password: string;
}

interface HostContext {
  app: FastifyInstance;
  db: Database;
  base: URL;
  inject: <T>(method: HTTPMethods, path: string, token?: string, payload?: object, status?: number) => Promise<T>;
  waitForAuthentication: () => Promise<void>;
  resetToken: () => string;
  registerPair: () => Promise<Pair>;
}

interface DelayedResponse { status: number; body: string }

const PASSWORD = 'Revocation-race-password-1';

async function withHost(work: (ctx: HostContext) => Promise<void>): Promise<void> {
  await withTestDatabase(async db => {
    await migrate(db.pool, await discoverMigrations(fileURLToPath(new URL('../../migrations/', import.meta.url))));
    const config = loadConfig({ DATABASE_URL: process.env.TEST_DATABASE_URL, ACCESS_TOKEN_SECRET: 'revocation-race-integration-secret-32-bytes' });
    let capturedResetToken = '';
    const host = await createApp({
      config, database: db, logger: false,
      messagingFactory: integratedMessaging({ sendPush: async () => {} }),
      delivery: { async send(input) { capturedResetToken = input.token; } },
    });
    const app = host.app;
    const base = new URL(await app.listen({ host: '127.0.0.1', port: 0 }));
    const originalQuery = db.query.bind(db);
    let sessionChecks = 0;
    let waiters: { target: number; resolve: () => void }[] = [];
    db.query = (async (text: string, values?: unknown[]) => {
      const result = await originalQuery(text, values);
      if (/FROM domain\.sessions/.test(text) && result.rowCount === 1) {
        sessionChecks += 1;
        const ready = waiters.filter(waiter => sessionChecks >= waiter.target);
        waiters = waiters.filter(waiter => sessionChecks < waiter.target);
        for (const waiter of ready) waiter.resolve();
      }
      return result;
    }) as unknown as typeof db.query;
    const inject = async <T>(method: HTTPMethods, path: string, token?: string, payload?: object, status = 200): Promise<T> => {
      const response = await app.inject({ method, url: '/api/v1' + path, payload, headers: token ? { authorization: 'Bearer ' + token } : {} });
      assert.equal(response.statusCode, status, `${method} ${path}: ${response.body}`);
      const body = response.json() as { data: T; requestId: string };
      assert.equal(typeof body.requestId, 'string');
      return body.data;
    };
    const waitForAuthentication = () => {
      sessionChecks = 0;
      return new Promise<void>(resolve => waiters.push({ target: 2, resolve }));
    };
    const registerPair = async (): Promise<Pair> => {
      const email = `race-${randomUUID()}@example.invalid`;
      const register = (name: string, address: string) => inject<Session>('POST', '/auth/register', undefined,
        { email: address, password: PASSWORD, displayName: name }, 201);
      const owner = await register('race-owner', email);
      const peerAddress = `race-peer-${randomUUID()}@example.invalid`;
      const peer = await register('race-peer', peerAddress);
      const request = await inject<{ id: string }>('POST', '/friend-requests', owner.accessToken, { targetUserId: peer.user.id }, 201);
      await inject('PUT', '/friend-requests/' + request.id, peer.accessToken, { action: 'ACCEPT' });
      const conversation = await inject<{ id: string }>('POST', '/conversations/direct', owner.accessToken, { peerId: peer.user.id }, 201);
      return { owner, peer, conversationId: conversation.id, email, password: PASSWORD };
    };
    try {
      await work({ app, db, base, inject, waitForAuthentication, resetToken: () => capturedResetToken, registerPair });
    } finally {
      await app.close();
    }
  });
}

function delayedPost(base: URL, path: string, token: string, contentType: string, prefix: Buffer, suffix: Buffer,
  gate: Promise<void>, revoke: () => Promise<void>): Promise<DelayedResponse> {
  return new Promise((resolve, reject) => {
    const total = prefix.length + suffix.length;
    const request = httpRequest({
      hostname: base.hostname, port: Number(base.port), path, method: 'POST',
      headers: { authorization: 'Bearer ' + token, 'content-type': contentType, 'content-length': String(total) },
    });
    request.on('response', response => {
      const chunks: Buffer[] = [];
      response.on('data', (chunk: Buffer) => chunks.push(chunk));
      response.on('end', () => resolve({ status: response.statusCode ?? 0, body: Buffer.concat(chunks).toString('utf8') }));
      response.on('error', reject);
    });
    request.on('error', reject);
    request.write(prefix);
    gate.then(async () => {
      try {
        await revoke();
        request.end(suffix);
      } catch (error) {
        request.destroy();
        reject(error);
      }
    }, reject);
  });
}

function assertRevoked(response: DelayedResponse) {
  assert.equal(response.status, 401, response.body);
  const body = JSON.parse(response.body) as { error: { code: string }; requestId: string };
  assert.equal(body.error.code, 'SESSION_REVOKED');
  assert.equal(typeof body.requestId, 'string');
}

function delayedSend(ctx: HostContext, token: string, conversationId: string, clientMessageId: string, revoke: () => Promise<void>) {
  const prefix = Buffer.from('{"type":"TEXT","text":"');
  const suffix = Buffer.from(`delayed-after-revoke","clientMessageId":"${clientMessageId}"}`);
  return delayedPost(ctx.base, `/api/v1/conversations/${conversationId}/messages`, token, 'application/json', prefix, suffix,
    ctx.waitForAuthentication(), revoke);
}

test('logout after successful authentication but before the JSON transaction rejects send and leaves no message row', async () => {
  await withHost(async ctx => {
    const { owner, peer, conversationId } = await ctx.registerPair();
    const committedKey = randomUUID();
    const committed = await ctx.inject<Message>('POST', `/conversations/${conversationId}/messages`, owner.accessToken,
      { type: 'TEXT', text: 'committed before revoke', clientMessageId: committedKey }, 201);
    const racedKey = randomUUID();
    const response = await delayedSend(ctx, owner.accessToken, conversationId, racedKey, async () => {
      await ctx.inject('POST', '/auth/logout', owner.accessToken, {}, 200);
    });
    assertRevoked(response);
    const raced = await ctx.db.query<{ n: number }>('SELECT count(*)::int AS n FROM messaging.messages WHERE client_id=$1', [racedKey]);
    assert.equal(raced.rows[0]!.n, 0, 'revoked send must not commit a message');
    const revoked = await ctx.db.query<{ n: number }>('SELECT count(*)::int AS n FROM domain.sessions WHERE user_id=$1 AND revoked_at IS NOT NULL', [owner.user.id]);
    assert.equal(revoked.rows[0]!.n, 1);
    const committedRow = await ctx.db.query('SELECT 1 FROM messaging.messages WHERE client_id=$1', [committedKey]);
    assert.equal(committedRow.rowCount, 1, 'message committed before revoke must stay committed');
    const readBack = await ctx.inject<Message>('GET', `/messages/${committed.id}`, peer.accessToken, undefined, 200);
    assert.equal(readBack.text, 'committed before revoke');
  });
});

test('password change revokes the sibling session while its send body is delayed and blocks the write', async () => {
  await withHost(async ctx => {
    const { owner, conversationId, email, password } = await ctx.registerPair();
    const current = await ctx.inject<Session>('POST', '/auth/login', undefined, { email, password }, 200);
    const committedKey = randomUUID();
    await ctx.inject<Message>('POST', `/conversations/${conversationId}/messages`, owner.accessToken,
      { type: 'TEXT', text: 'before password change', clientMessageId: committedKey }, 201);
    const racedKey = randomUUID();
    const response = await delayedSend(ctx, owner.accessToken, conversationId, racedKey, async () => {
      await ctx.inject('PUT', '/me/password', current.accessToken, { currentPassword: password, newPassword: 'Revocation-race-password-2' }, 200);
    });
    assertRevoked(response);
    const raced = await ctx.db.query<{ n: number }>('SELECT count(*)::int AS n FROM messaging.messages WHERE client_id=$1', [racedKey]);
    assert.equal(raced.rows[0]!.n, 0);
    const stillCurrent = await ctx.db.query<{ n: number }>('SELECT count(*)::int AS n FROM domain.sessions WHERE user_id=$1 AND revoked_at IS NULL', [owner.user.id]);
    assert.equal(stillCurrent.rows[0]!.n, 1, 'only the session that changed the password stays active');
    await ctx.inject('GET', '/me', current.accessToken, undefined, 200);
    await ctx.inject<Message>('POST', `/conversations/${conversationId}/messages`, current.accessToken,
      { type: 'TEXT', text: 'current session still works', clientMessageId: randomUUID() }, 201);
    const committedRow = await ctx.db.query('SELECT 1 FROM messaging.messages WHERE client_id=$1', [committedKey]);
    assert.equal(committedRow.rowCount, 1);
  });
});

test('password reset revokes every session and blocks a send whose body was delayed after authentication', async () => {
  await withHost(async ctx => {
    const { owner, conversationId, email } = await ctx.registerPair();
    await ctx.inject('POST', '/auth/password-reset/request', undefined, { email }, 200);
    const token = ctx.resetToken();
    assert.ok(token, 'reset delivery must capture a token');
    const racedKey = randomUUID();
    const response = await delayedSend(ctx, owner.accessToken, conversationId, racedKey, async () => {
      await ctx.inject('POST', '/auth/password-reset/confirm', undefined, { token, newPassword: 'Revocation-race-password-3' }, 200);
    });
    assertRevoked(response);
    const raced = await ctx.db.query<{ n: number }>('SELECT count(*)::int AS n FROM messaging.messages WHERE client_id=$1', [racedKey]);
    assert.equal(raced.rows[0]!.n, 0);
    const revoked = await ctx.db.query<{ n: number }>('SELECT count(*)::int AS n FROM domain.sessions WHERE user_id=$1 AND revoked_at IS NOT NULL', [owner.user.id]);
    assert.equal(revoked.rows[0]!.n, 1);
    await ctx.inject<Session>('POST', '/auth/login', undefined, { email, password: 'Revocation-race-password-3' }, 200);
  });
});

test('a delayed multipart upload cannot commit an attachment after logout revokes the session', async () => {
  await withHost(async ctx => {
    const { owner, conversationId } = await ctx.registerPair();
    const boundary = '----revocation-race-' + randomUUID();
    const prefix = Buffer.from(
      `--${boundary}\r\n` +
      'Content-Disposition: form-data; name="purpose"\r\n\r\nCHAT\r\n' +
      `--${boundary}\r\n` +
      `Content-Disposition: form-data; name="conversationId"\r\n\r\n${conversationId}\r\n` +
      `--${boundary}\r\n` +
      'Content-Disposition: form-data; name="file"; filename="race.txt"\r\n' +
      'Content-Type: text/plain\r\n\r\n',
    );
    const suffix = Buffer.from('race-proof-upload'.repeat(4096) + `\r\n--${boundary}--\r\n`);
    const response = await delayedPost(ctx.base, '/api/v1/attachments', owner.accessToken,
      'multipart/form-data; boundary=' + boundary, prefix, suffix, ctx.waitForAuthentication(), async () => {
        await ctx.inject('POST', '/auth/logout', owner.accessToken, {}, 200);
      });
    assertRevoked(response);
    const attachments = await ctx.db.query<{ n: number }>('SELECT count(*)::int AS n FROM messaging.attachments WHERE owner_id=$1', [owner.user.id]);
    assert.equal(attachments.rows[0]!.n, 0, 'revoked upload must not commit an attachment');
  });
});