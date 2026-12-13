import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createPool, Database } from '../../src/foundation/db.js';
import { withTestDatabase } from '../domain/database-host.js';

const isCode = (code: string) => (error: Error & { code?: string }) => error.code === code;

test('createPool enforces real statement and lock timeouts and Database rollback returns its client to the pool', async () => {
  await withTestDatabase(async db => {
    const connectionString = db.pool.options.connectionString;
    assert.ok(connectionString, 'test database connection string must be available');
    const pool = createPool(connectionString, { statementTimeoutMs: 1000, lockTimeoutMs: 250, idleInTransactionTimeoutMs: 5000 });
    try {
      await assert.rejects(pool.query('SELECT pg_sleep(3)'), isCode('57014'));
      const usable = await pool.query<{ ok: number }>('SELECT 1 AS ok');
      assert.equal(usable.rows[0]!.ok, 1, 'statement timeout must not poison the pool');

      await pool.query('CREATE TABLE budget_lock(id integer PRIMARY KEY)');
      await pool.query('INSERT INTO budget_lock(id) VALUES (1)');
      const holder = await pool.connect();
      try {
        await holder.query('BEGIN');
        await holder.query('UPDATE budget_lock SET id=id WHERE id=1');
        await assert.rejects(pool.query('UPDATE budget_lock SET id=2 WHERE id=1'), isCode('55P03'));
        await holder.query('ROLLBACK');
      } finally {
        holder.release();
      }
      await pool.query('UPDATE budget_lock SET id=3 WHERE id=1');
      const moved = await pool.query<{ id: number }>('SELECT id FROM budget_lock');
      assert.deepEqual(moved.rows.map(row => row.id), [3], 'lock release must let the blocked statement proceed');

      const database = new Database(pool, () => { throw new Error('unexpected afterCommit error'); });
      await assert.rejects(database.transaction(async tx => {
        await tx.query('INSERT INTO budget_lock(id) VALUES (99)');
        throw new Error('forced rollback');
      }), /forced rollback/);
      const rolledBack = await pool.query<{ n: number }>('SELECT count(*)::int AS n FROM budget_lock WHERE id=99');
      assert.equal(rolledBack.rows[0]!.n, 0, 'failed transaction must roll back its write');
      assert.equal(pool.waitingCount, 0);
      assert.equal(pool.idleCount, pool.totalCount, 'rollback must release the client back to the pool');

      const nextValue = await database.transaction(async tx => (await tx.query<{ ok: number }>('SELECT 42 AS ok')).rows[0]!.ok);
      assert.equal(nextValue, 42, 'next transaction on the new pool must work');
      await database.transaction(tx => tx.query('INSERT INTO budget_lock(id) VALUES (10)'));
      const committed = await pool.query<{ n: number }>('SELECT count(*)::int AS n FROM budget_lock WHERE id=10');
      assert.equal(committed.rows[0]!.n, 1);
    } finally {
      await pool.end();
    }
  });
});