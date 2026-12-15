import { randomUUID } from 'node:crypto';
import { createPool, Database } from '../../src/foundation/db.js';
import { applySchema } from '../../src/foundation/schema.js';

export async function withTestDatabase(work: (db: Database) => Promise<void>) {
  await withEmptyDatabase(async db => {
    await applySchema(db);
    await work(db);
  });
}

export async function withEmptyDatabase(work: (db: Database) => Promise<void>) {
  const base = process.env.TEST_DATABASE_URL;
  if (!base) throw new Error('BLOCKED: TEST_DATABASE_URL is required; PostgreSQL tests never auto-pass/skip');
  const url = new URL(base);
  if (!['/messaging_test','/messaging_server_test'].includes(url.pathname)) throw new Error('Test admin URL must target a named N1/server test database');
  const name = `messaging_test_${randomUUID().replaceAll('-', '')}`;
  const admin = createPool(base);
  let pool;
  let created = false;
  try {
    await admin.query(`CREATE DATABASE "${name}"`);
    created = true;
    url.pathname = `/${name}`;
    pool = createPool(url.href);
    await work(new Database(pool, () => { throw new Error('Unexpected afterCommit error'); }));
  } finally {
    if (pool) await pool.end();
    // Chỉ drop tên DB tạm do chính test này tạo. Không reset/drop DB dev/test gốc hoặc DB nhóm.
    if (created && /^messaging_test_[a-f0-9]{32}$/.test(name)) await admin.query(`DROP DATABASE "${name}"`);
    await admin.end();
  }
}
