import { randomUUID } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { createPool, Database } from '../../src/foundation/db.js';
import { orderMigrations, migrationChecksum, type Migration } from '../../src/foundation/migrations.js';

export async function withTestDatabase(work: (db: Database) => Promise<void>) {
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
export function mainMigrations(): Migration[] {
  const base = process.env.MIGRATION_BASE_REF ?? 'origin/main';
  const files = execFileSync('git', ['ls-tree', '-r', '--name-only', base, '--', 'server/migrations'], { encoding: 'utf8' }).trim().split('\n').filter(path => path.endsWith('/migration.json'));
  return orderMigrations(files.map(path => {
    const metaRaw = execFileSync('git', ['show', `${base}:${path}`], { encoding: 'utf8' });
    const sql = execFileSync('git', ['show', `${base}:${path.replace('migration.json', 'up.sql')}`], { encoding: 'utf8' });
    return { ...JSON.parse(metaRaw), sql, checksum: migrationChecksum(metaRaw, sql) } as Migration;
  }));
}
