import { test } from 'node:test';
import assert from 'node:assert/strict';
import { RetentionWorker } from '../../src/maintenance/retention.js';
import type { Sql } from '../../src/foundation/db.js';

function deferred() {
  let resolve!: () => void;
  const promise = new Promise<void>(done => { resolve = done; });
  return { promise, resolve };
}

function fakeDb(run: () => Promise<{ rowCount: number }>): { query: Sql['query']; calls: number } {
  const db = {
    calls: 0,
    query: (async () => {
      db.calls++;
      const result = await run();
      return { rows: [], rowCount: result.rowCount };
    }) as unknown as Sql['query'],
  };
  return db;
}

test('a sweep never overlaps itself and close stops work between batches', async () => {
  const entered = deferred();
  const release = deferred();
  const db = fakeDb(async () => { entered.resolve(); await release.promise; return { rowCount: 5 }; });
  const worker = new RetentionWorker(db, { batchSize: 10, deadlineMs: 60_000 });
  const first = worker.sweep();
  await entered.promise;
  const second = worker.sweep();
  assert.equal(db.calls, 1, 'second sweep must join the in-flight run');
  const closing = worker.close();
  release.resolve();
  await closing;
  const [one, two] = await Promise.all([first, second]);
  assert.equal(one, two);
  assert.equal(one.attachments, 5);
  assert.equal(one.stoppedEarly, true);
  assert.equal(db.calls, 1, 'no further batch after close');
});

test('a failed sweep rejects and a later sweep retries', async () => {
  let attempts = 0;
  const db = fakeDb(async () => {
    if (++attempts === 1) throw new Error('synthetic failure');
    return { rowCount: 0 };
  });
  const worker = new RetentionWorker(db);
  await assert.rejects(worker.sweep(), /synthetic failure/);
  const summary = await worker.sweep();
  assert.equal(summary.attachments, 0);
  assert.equal(summary.passwordResets, 0);
  assert.equal(summary.sessions, 0);
  assert.equal(summary.stoppedEarly, false);
  assert.ok(db.calls >= 4, 'attachments, resets and sessions all ran on retry');
});