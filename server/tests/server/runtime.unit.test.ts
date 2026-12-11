import { test } from 'node:test';
import assert from 'node:assert/strict';
import { setTimeout as delay } from 'node:timers/promises';
import Fastify from 'fastify';
import { startRuntime } from '../../src/bootstrap/runtime.js';

const address = { host: '127.0.0.1', port: 0 };
function deferred() {
  let resolve!: () => void;
  const promise = new Promise<void>(done => { resolve = done; });
  return { promise, resolve };
}
for (const stage of ['database', 'sweep', 'listen']) {
  test(`startup failure at ${stage} closes resources and leaves no signal listeners`, async () => {
    const app = Fastify({ logger: false });
    let closed = false;
    app.addHook('onClose', async () => { closed = true; });
    const before = process.listenerCount('SIGTERM');
    const fail = async () => { throw new Error('synthetic failure'); };
    if (stage === 'listen') app.listen = fail;
    await assert.rejects(startRuntime({ app,
      db: { query: stage === 'database' ? fail : async () => undefined },
      calls: { sweep: stage === 'sweep' ? fail : async () => undefined },
    }, address, 10), /synthetic failure/);
    assert.equal(closed, true);
    assert.equal(process.listenerCount('SIGTERM'), before);
  });
}

test('sweeps do not overlap and shutdown drains active work before resource close', async () => {
  const app = Fastify({ logger: false });
  let sweeps = 0, closed = false;
  const gate = deferred();
  const entered = deferred();
  const before = process.listenerCount('SIGTERM');
  app.addHook('onClose', async () => { closed = true; });
  await startRuntime({ app, db: { query: async () => undefined }, calls: {
    sweep: async () => {
      if (++sweeps === 1) return;
      entered.resolve();
      await gate.promise;
      assert.equal(closed, false, 'resource must stay open while sweeping');
    },
  } }, address, 10);
  try {
    await entered.promise;
    await delay(35);
    assert.equal(sweeps, 2);
    const closing = app.close();
    await delay(25);
    assert.equal(closed, false);
    gate.resolve();
    await closing;
    await delay(25);
    assert.equal(sweeps, 2, 'no sweep after shutdown');
    assert.equal(closed, true);
    assert.equal(process.listenerCount('SIGTERM'), before);
  } finally {
    gate.resolve();
    await app.close();
  }
});

test('a failed periodic sweep can retry', async () => {
  const app = Fastify({ logger: false });
  let sweeps = 0;
  const retried = deferred();
  await startRuntime({ app, db: { query: async () => undefined }, calls: {
    sweep: async () => {
      sweeps++;
      if (sweeps === 2) throw new Error('temporary failure');
      if (sweeps === 3) retried.resolve();
    },
  } }, address, 10);
  try { await retried.promise; }
  finally { await app.close(); }
  assert.ok(sweeps >= 3);
});

test('shutdown forces exit when resource close never settles', async () => {
  const app = Fastify({ logger: false });
  app.listen = (async () => '127.0.0.1:0') as typeof app.listen;
  app.close = (() => new Promise<void>(() => {})) as typeof app.close;
  const before = process.listenerCount('SIGTERM');
  let exitCode: number | undefined;
  await startRuntime({ app, db: { query: async () => undefined }, calls: { sweep: async () => undefined } },
    address, 10, 5, code => { exitCode = code; });
  process.emit('SIGTERM');
  await delay(30);
  assert.equal(exitCode, 1);
  assert.equal(process.listenerCount('SIGTERM'), before);
});
