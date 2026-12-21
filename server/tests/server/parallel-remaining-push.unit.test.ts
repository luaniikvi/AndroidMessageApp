import { test } from 'node:test';
import assert from 'node:assert/strict';
import { setTimeout as delay } from 'node:timers/promises';
import { AppError } from '../../src/foundation/errors.js';
import { loadConfig } from '../../src/foundation/config.js';
import { loadPushSender } from '../../src/push/provider.js';
import { firebaseSender } from '../../src/push/delivery.mjs';

const env = { DATABASE_URL: 'postgresql://unused@localhost/messaging_server_test', ACCESS_TOKEN_SECRET: 'test-only-secret-at-least-32-bytes' };
const enabled = { mode: 'fcm' as const, projectId: 'test-project', tokenProviderModule: 'file:///test-provider.mjs' };
test('push config defaults disabled and rejects partial, ambiguous or unknown configuration', () => {
  assert.deepEqual(loadConfig(env).push, { mode: 'disabled' });
  for (const config of [{ PUSH_PROVIDER: 'unknown' }, { PUSH_PROVIDER: 'fcm' },
    { PUSH_PROVIDER: 'fcm', FCM_PROJECT_ID: 'test-project' }, { FCM_PROJECT_ID: 'test-project' },
    { PUSH_PROVIDER: 'fcm', FCM_PROJECT_ID: ' ', FCM_TOKEN_PROVIDER_MODULE: 'file:///stub.mjs' }]) {
    assert.throws(() => loadConfig({ ...env, ...config }));
  }
  assert.deepEqual(loadConfig({ ...env, PUSH_PROVIDER: 'fcm', FCM_PROJECT_ID: enabled.projectId,
    FCM_TOKEN_PROVIDER_MODULE: enabled.tokenProviderModule }).push, enabled);
});
test('disabled never imports a provider or reports delivery success', async () => {
  const send = await loadPushSender(undefined, async () => { throw new Error('must not load'); });
  await assert.rejects(send('test-token', {}), /disabled/);
});
test('provider initialization rejects missing exports and redacts provider errors', async () => {
  for (const module of [{}, { createAccessTokenProvider: async () => null }]) {
    await assert.rejects(loadPushSender(enabled, async () => module), /could not be initialized/);
  }
  await assert.rejects(loadPushSender(enabled, async () => { throw new Error('sensitive-provider-detail'); }),
    error => error instanceof Error && !error.message.includes('sensitive-provider-detail'));
});
test('FCM uses a fresh OAuth token per send and preserves the existing data payload', async () => {
  let authorizations = 0, requests = 0;
  const data = { version: '1', type: 'call.incoming', eventId: 'event', callId: 'call', conversationId: 'chat' };
  const send = firebaseSender('test/project', async () => 'stub-oauth-' + ++authorizations, {
    http: async (url, options) => {
      requests++;
      assert.equal(url, 'https://fcm.googleapis.com/v1/projects/test%2Fproject/messages:send');
      assert.equal((options?.headers as Record<string, string>).Authorization, 'Bearer stub-oauth-' + requests);
      assert.deepEqual(JSON.parse(options!.body as string), {
        message: { token: 'stub-device', data, android: { priority: 'HIGH', ttl: '45s' } },
      });
      assert.equal(options?.method, 'POST');
      return new Response('{}');
    },
  });
  await send('stub-device', data); await send('stub-device', data);
  assert.equal(requests, 2);
});
test('FCM authorization, HTTP and network failures reject without fake success', async () => {
  for (const status of [401, 403, 429, 500]) {
    const send = firebaseSender('test', async () => 'stub-oauth', { http: async () => new Response('', { status }) });
    await assert.rejects(send('stub-device', {}), new RegExp(String(status)));
  }
  for (const getToken of [async () => '', async () => { throw new Error('authorization failure'); }]) {
    const send = firebaseSender('test', getToken, { http: async () => { assert.fail('no HTTP without authorization'); } });
    await assert.rejects(send('stub-device', {}));
  }
  await assert.rejects(firebaseSender('test', async () => 'stub', { http: async () => { throw new Error('network failure'); } })('device', {}), /network failure/);
});
test('authorization and HTTP requests both have a bounded timeout', async () => {
  // Keep event loop alive because AbortSignal.timeout is unrefed by Node.
  const keepAlive = delay(100);
  await assert.rejects(firebaseSender('test', () => new Promise(() => {}), { timeoutMs: 10 })('device', {}), /timed out/);
  await assert.rejects(firebaseSender('test', async () => 'stub', { timeoutMs: 10,
    http: async (_url, options) => new Promise((_resolve, reject) => {
      options!.signal!.addEventListener('abort', () => reject(new Error('HTTP timed out')), { once: true });
    }),
  })('device', {}), /timed out/);
  await keepAlive;
});
test('configured provider redacts token acquisition failures', async () => {
  const send = await loadPushSender(enabled, async () => ({ createAccessTokenProvider: async () => async () => { throw new Error('private-token'); } }));
  await assert.rejects(send('device', {}), error => error instanceof AppError && error.status === 503 && error.code === 'SERVICE_UNAVAILABLE' && error.message === 'Push delivery failed');
});
