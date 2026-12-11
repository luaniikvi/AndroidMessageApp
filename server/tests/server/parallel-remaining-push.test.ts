import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { resolve } from 'node:path';
import { withTestDatabase } from '../domain/database-host.js';
import { migrate, discoverMigrations } from '../../src/foundation/migrations.js';
import { loadConfig } from '../../src/foundation/config.js';
import { createApp } from '../../src/bootstrap/app.js';
import { productionMessaging } from '../../src/bootstrap/runtime.js';
import type { Session } from '../../src/foundation/dto.js';

test('production composition sends existing call payload through configured FCM HTTP boundary', async t => {
  const requests: Record<string, unknown>[] = [];
  t.mock.method(globalThis, 'fetch', async (url: string, options: RequestInit) => {
    assert.equal(url, 'https://fcm.googleapis.com/v1/projects/stub-project/messages:send');
    assert.equal((options.headers as Record<string, string>).Authorization, 'Bearer stub-oauth');
    requests.push(JSON.parse(options.body as string));
    return new Response('{}');
  });
  await withTestDatabase(async db => {
    await migrate(db.pool, await discoverMigrations(resolve('migrations')));
    const moduleUrl = 'data:text/javascript,' + encodeURIComponent('export async function createAccessTokenProvider() { return async () => "stub-oauth"; }');
    const config = loadConfig({ DATABASE_URL: process.env.TEST_DATABASE_URL, ACCESS_TOKEN_SECRET: 'test-only-secret-at-least-32-bytes',
      PUSH_PROVIDER: 'fcm', FCM_PROJECT_ID: 'stub-project', FCM_TOKEN_PROVIDER_MODULE: moduleUrl });
    const host = await createApp({ config, database: db, logger: false, messagingFactory: await productionMessaging(config) });
    const app = host.app;
    try {
      await app.listen({ host: '127.0.0.1', port: 0 });
      const request = async (method: 'POST' | 'PUT', path: string, payload: object, session?: Session, status = 201) => {
        const response = await app.inject({ method, url: '/api/v1' + path, payload,
          headers: session ? { authorization: 'Bearer ' + session.accessToken } : {} });
        assert.equal(response.statusCode, status, response.body);
        return response.json().data;
      };
      const a: Session = await request('POST', '/auth/register', { email: 'a@example.invalid', displayName: 'A', password: 'Stub-password-only' });
      const b: Session = await request('POST', '/auth/register', { email: 'b@example.invalid', displayName: 'B', password: 'Stub-password-only' });
      const friend = await request('POST', '/friend-requests', { targetUserId: b.user.id }, a);
      await request('PUT', '/friend-requests/' + friend.id, { action: 'ACCEPT' }, b, 200);
      const chat = await request('POST', '/conversations/direct', { peerId: b.user.id }, a);
      await request('PUT', '/devices/' + randomUUID(), { platform: 'ANDROID', pushToken: 'stub-device', notificationsEnabled: true }, b, 200);
      const call = await request('POST', '/calls', { conversationId: chat.id, mode: 'AUDIO', clientRequestId: randomUUID() }, a);
      assert.equal(requests.length, 1);
      const message = requests[0]!.message as { token: string; data: Record<string, string> };
      assert.equal(message.token, 'stub-device');
      assert.equal(message.data.version, '1');
      assert.equal(message.data.type, 'call.incoming');
      assert.equal(message.data.callId, call.id);
      assert.equal(message.data.conversationId, chat.id);
      assert.ok(message.data.eventId);
    } finally { await app.close(); }
  });
});
