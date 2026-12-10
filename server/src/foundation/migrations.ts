import { createHash } from 'node:crypto';
import { readFile, readdir } from 'node:fs/promises';
import { join } from 'node:path';
import type pg from 'pg';

export interface Migration { id: string; dependsOn: string[]; sql: string; checksum: string }
export const migrationChecksum = (metadata: string, sql: string) => createHash('sha256')
  .update(metadata.replaceAll('\r\n', '\n')).update('\0').update(sql.replaceAll('\r\n', '\n')).digest('hex');
export function orderMigrations(migrations: Migration[]): Migration[] {
  const byId = new Map<string, Migration>();
  for (const migration of migrations) {
    if (byId.has(migration.id)) throw new Error(`Duplicate migration: ${migration.id}`);
    byId.set(migration.id, migration);
  }
  const ordered: Migration[] = [];
  const pending = new Set<string>();
  const done = new Set<string>();
  const visit = (id: string) => {
    if (done.has(id)) return;
    if (pending.has(id)) throw new Error(`Cyclic migration: ${id}`);
    const migration = byId.get(id);
    if (!migration) throw new Error(`Missing migration dependency: ${id}`);
    pending.add(id);
    for (const dependency of [...migration.dependsOn].sort()) visit(dependency);
    pending.delete(id);
    done.add(id);
    ordered.push(migration);
  };
  [...byId.keys()].sort().forEach(visit);
  return ordered;
}

export async function discoverMigrations(root: string): Promise<Migration[]> {
  const migrations: Migration[] = [];
  for (const owner of ['domain', 'messaging']) {
    const directory = join(root, owner);
    let entries;
    try { entries = await readdir(directory, { withFileTypes: true }); }
    catch (error) { if ((error as NodeJS.ErrnoException).code === 'ENOENT') continue; throw error; }
    for (const entry of entries) {
      if (!entry.isDirectory()) continue;
      const metaRaw = await readFile(join(directory, entry.name, 'migration.json'), 'utf8');
      const meta = JSON.parse(metaRaw) as { id: string; dependsOn: string[] };
      if (!new RegExp(`^${owner === 'domain' ? 'D' : 'M'}_\\d{4}_[a-z0-9_]+$`).test(meta.id)
        || meta.id !== entry.name || !Array.isArray(meta.dependsOn)
        || !meta.dependsOn.every(value => typeof value === 'string')) throw new Error(`Invalid migration metadata: ${entry.name}`);
      const sql = await readFile(join(directory, entry.name, 'up.sql'), 'utf8');
      // Checksum bao gồm cả metadata; không sửa file đã áp dụng, kể cả dependency.
      const checksum = migrationChecksum(metaRaw, sql);
      migrations.push({ ...meta, sql, checksum });
    }
  }
  return orderMigrations(migrations);
}

export async function migrate(pool: pg.Pool, migrations: Migration[]): Promise<void> {
  const ordered = orderMigrations(migrations);
  const client = await pool.connect();
  let locked = false;
  let discard=false;
  try {
    await client.query("SELECT pg_advisory_lock(713101, 1)");
    locked = true;
    await client.query(`CREATE TABLE IF NOT EXISTS public.schema_migrations(
      id text PRIMARY KEY, checksum text NOT NULL, applied_at timestamptz NOT NULL DEFAULT now())`);
    const applied = await client.query<{ id: string; checksum: string }>('SELECT id,checksum FROM public.schema_migrations');
    const byId = new Map(ordered.map(migration => [migration.id, migration]));
    const done = new Set(applied.rows.map(row => row.id));
    for (const row of applied.rows) {
      const migration = byId.get(row.id);
      if (!migration || migration.checksum !== row.checksum) throw new Error(`Migration checksum/missing file: ${row.id}`);
      if (migration.dependsOn.some(id => !done.has(id))) throw new Error(`Applied migration lacks dependency: ${row.id}`);
    }
    for (const migration of ordered) {
      if (done.has(migration.id)) continue;
      await client.query('BEGIN');
      try {
        await client.query(migration.sql);
        await client.query('INSERT INTO public.schema_migrations(id,checksum) VALUES($1,$2)', [migration.id, migration.checksum]);
        await client.query('COMMIT');
      } catch (error) { await client.query('ROLLBACK'); throw error; }
      done.add(migration.id);
    }
  } finally {
    try { if (locked) await client.query('SELECT pg_advisory_unlock(713101, 1)'); }
    catch { discard=true; }
    finally { client.release(discard); }
  }
}
