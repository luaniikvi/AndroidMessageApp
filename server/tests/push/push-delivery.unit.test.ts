import { test } from 'node:test';
import assert from 'node:assert/strict';
import { AppError } from '../../src/foundation/errors.js';
import {
  MAX_PUSH_ATTEMPTS,
  PushError,
  firebaseSender,
  pushService,
  type PushDevice,
  type PushService,
  type PushServiceDeps,
} from '../../src/push/delivery.mjs';

interface Query {
  sql: string;
  params: unknown[];
}

function device(installation: string, token: string, session: string): PushDevice {
  return { installation_id: installation, token, session_id: session, enabled: true };
}

// Mirrors what provider.ts rethrows: a redacted AppError carrying the failure class.
function providerFailure(kind: string): Error {
  const failure = new AppError(503, 'SERVICE_UNAVAILABLE', 'Push delivery failed') as
    AppError & { pushKind: string };
  failure.pushKind = kind;
  return failure;
}

function makeService(devices: PushDevice[], send: PushServiceDeps['send']): {
  service: PushService;
  queries: Query[];
} {
  const queries: Query[] = [];
  const deps: PushServiceDeps = {
    tx: (fn) => fn({
      query: async (sql, params = []) => {
        queries.push({ sql, params });
        return { rows: sql.includes('WHERE user_id=$1') ? devices : [] };
      },
    }),
    access: { authorize: async () => {} },
    sessionLive: async () => true,
    devicesMuted: async () => false,
    conversationUsers: async () => ['sender', 'recipient'],
    send,
  };
  return { service: pushService(deps), queries };
}

test('one failing device does not skip later devices or recipients', async () => {
  const sent: string[] = [];
  const { service } = makeService(
    [device('install-1', 'token-1', 'session-1'), device('install-2', 'token-2', 'session-2')],
    async (token) => {
      sent.push(token);
      if (token === 'token-1') throw new PushError('permanent', 'FCM returned 400');
    },
  );
  await service.message('conversation-1', 'sender', 'message-1');
  assert.deepEqual(sent, ['token-1', 'token-2']);
});

test('an unregistered token invalidates only its own device row', async () => {
  const { service, queries } = makeService(
    [device('install-1', 'token-1', 'session-1'), device('install-2', 'token-2', 'session-2')],
    async (token) => {
      if (token === 'token-1') throw providerFailure('unregistered');
    },
  );
  await service.message('conversation-1', 'sender', 'message-1');
  const deletes = queries.filter((query) => query.sql.startsWith('DELETE'));
  assert.equal(deletes.length, 1);
  const [only] = deletes;
  assert.ok(only);
  assert.deepEqual(only.params, ['install-1', 'token-1']);
});

test('a transient failure is retried with a bounded number of attempts', async () => {
  let attempts = 0;
  const { service } = makeService([device('install-1', 'token-1', 'session-1')], async () => {
    attempts++;
    if (attempts < 2) throw new PushError('retryable', 'FCM returned 429', 1);
  });
  await service.message('conversation-1', 'sender', 'message-1');
  assert.equal(attempts, 2);
});

test('exhausted retries stop at the bound instead of looping forever', async () => {
  let attempts = 0;
  const { service } = makeService([device('install-1', 'token-1', 'session-1')], async () => {
    attempts++;
    throw new PushError('retryable', 'FCM returned 503', 1);
  });
  await service.message('conversation-1', 'sender', 'message-1');
  assert.ok(attempts <= MAX_PUSH_ATTEMPTS);
  assert.equal(attempts, 2, 'longer retry belongs in a durable worker');
});

test('FCM calls are urgent data messages limited to the ringing window', async () => {
  const messages: Array<{ android?: unknown; notification?: unknown }> = [];
  const send = firebaseSender('project', async () => 'oauth', {
    http: async (_, init) => {
      messages.push(JSON.parse(String(init?.body)).message);
      return Response.json({ name: 'sent' });
    },
  });
  for (const type of ['call.incoming', 'call.ended', 'message']) await send('token', { type });
  for (const message of messages.slice(0, 2)) {
    assert.deepEqual(message.android, { priority: 'HIGH', ttl: '45s' });
    assert.equal(message.notification, undefined);
  }
  assert.deepEqual(messages[2]?.android, { priority: 'HIGH', ttl: '86400s' });
  assert.equal(messages[2]?.notification, undefined);
});

test('a bare 404 does not delete a token without UNREGISTERED evidence', async () => {
  const send = firebaseSender('project', async () => 'oauth', {
    http: async () => new Response('{}', { status: 404 }),
  });
  await assert.rejects(send('token', {}), (error: unknown) =>
    error instanceof PushError && error.kind === 'permanent');
  const unregistered = firebaseSender('project', async () => 'oauth', {
    http: async () => Response.json({ error: { details: [{ errorCode: 'UNREGISTERED' }] } }, { status: 404 }),
  });
  await assert.rejects(unregistered('token', {}), (error: unknown) =>
    error instanceof PushError && error.kind === 'unregistered');
});

test('Retry-After longer than the inline budget is never shortened', async () => {
  let attempts = 0;
  const { service } = makeService([device('install', 'token', 'session')], async () => {
    attempts++;
    throw new PushError('retryable', 'unavailable', 60000);
  });
  await service.message('conversation', 'sender', 'message');
  assert.equal(attempts, 1);
});

test('FCM quota responses retain the required minimum retry delay', async () => {
  const send = firebaseSender('project', async () => 'oauth', {
    http: async () => new Response('{}', { status: 429 }),
  });
  await assert.rejects(send('token', {}), (error: unknown) =>
    error instanceof PushError && error.kind === 'retryable' && error.retryAfterMs >= 60000);
});

test('an auth/config failure is not retried', async () => {
  let attempts = 0;
  const { service } = makeService([device('install-1', 'token-1', 'session-1')], async () => {
    attempts++;
    throw providerFailure('auth');
  });
  await service.message('conversation-1', 'sender', 'message-1');
  assert.equal(attempts, 1);
});
