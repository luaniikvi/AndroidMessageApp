import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import type { Message } from '../../src/foundation/dto.js';
import type { Tx } from '../../src/foundation/db.js';
import { fakePorts } from './fake-ports.js';
import { createApp } from '../../src/bootstrap/app.js';
import { testConfig } from './test-host.js';

test('fake N2 ports honor Tx afterCommit, scoped attachments and empty conversation summaries', async () => {
  const fixtures = JSON.parse(await readFile('../contracts/fixtures/domain/http.json', 'utf8'));
  const message = fixtures.find((item: { operationId: string }) => item.operationId === 'polls_post__conversations_id_polls').contractSuccess.body.data.message as Message;
  const callbacks: (() => void | Promise<void>)[] = [];
  const tx: Tx = { async query() { throw new Error('Not used by fake'); }, afterCommit(callback) { callbacks.push(callback); } };
  const { ports, events } = fakePorts(message);
  const result = await ports.messageCommands.createPollAnnouncement(tx, { actorId: message.senderId, conversationId: message.conversationId, pollId: message.pollId!, clientMessageId: message.clientMessageId });
  assert.equal(result, message);
  assert.equal(events.length, 0);
  for (const callback of callbacks) await callback();
  assert.equal(events[0]?.type, 'message.created');
  assert.equal((await ports.chatSummary.getMany(message.senderId, [message.conversationId])).get(message.conversationId)?.unreadCount, 0);
  await assert.rejects(ports.attachments.assertAssignable(message.senderId, message.id, 'AVATAR'), { code: 'ACCESS_DENIED' });
});
test('composition root injects N2 factory with real access policy and closes adapter', async () => {
  let closed = false;
  let received = false;
  const { app } = await createApp({ config: testConfig, logger: false, messagingFactory: async dependencies => {
    received = dependencies.access === dependencies.domain;
    return {
      ports: fakePorts({} as Message).ports,
      async register(instance) { instance.get('/factory-test', { config: { public: true } }, async () => ({ injected: true })); },
      async close() { closed = true; },
    };
  } });
  assert.equal((await app.inject('/factory-test')).json().injected, true);
  await app.close();
  assert.equal(received, true);
  assert.equal(closed, true);
});
