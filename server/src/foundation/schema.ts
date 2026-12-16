import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import type { Database } from './db.js';

const schemaSql = async () => (await readFile(new URL('../../schema.sql', import.meta.url), 'utf8')).replaceAll('\r\n', '\n');

/**
 * Refuses to start on a database whose applied schema differs from this build's schema.sql.
 * Without this the process bound port 3101 and answered every request with 500 INTERNAL_ERROR
 * (the client shows "Không thể hoàn tất thao tác") until someone noticed and ran the migration;
 * a clear boot failure is diagnosable from `docker logs` and from the supervisor restart loop.
 */
export async function verifySchema(db: { query(text: string): Promise<unknown> }) {
  const sql = await schemaSql();
  const checksum = createHash('sha256').update(sql).digest('hex');
  let rows: Array<{ id?: string; checksum?: string }>;
  try {
    const result = await db.query('SELECT id, checksum FROM public.schema_migrations');
    rows = (Array.isArray(result) ? result : (result as { rows?: unknown })?.rows ?? []) as Array<{ id?: string; checksum?: string }>;
  } catch {
    throw new Error('Database schema is not initialized: run `npm run db:migrate` with the owner DATABASE_URL.');
  }
  if (rows.length !== 1 || rows[0]?.id !== 'schema.sql') {
    throw new Error('Database schema state is unknown: run `npm run db:migrate` with the owner DATABASE_URL.');
  }
  if (rows[0].checksum !== checksum) {
    throw new Error('Database schema is out of date: run `npm run db:migrate` with the owner DATABASE_URL.');
  }
}

export async function applySchema(db: Database) {
  const sql = await schemaSql();
  const checksum = createHash('sha256').update(sql).digest('hex');
  await db.transaction(async tx => {
    await tx.query('SELECT pg_advisory_xact_lock(713101, 1)');
    await tx.query(`CREATE TABLE IF NOT EXISTS public.schema_migrations (
      id text PRIMARY KEY, checksum text NOT NULL, applied_at timestamptz NOT NULL DEFAULT now()
    )`);
    const { rows } = await tx.query('SELECT id, checksum FROM public.schema_migrations');
    const [applied] = rows;
    if (applied) {
      const upgrade = ['Public usernames', 'Stranger privacy']
        .map(marker => sql.indexOf('\n-- ' + marker + '\n'))
        .find(offset => offset > 0 && applied.checksum === createHash('sha256').update(sql.slice(0, offset)).digest('hex'));
      if (rows.length === 1 && applied.id === 'schema.sql' && upgrade !== undefined) {
        await tx.query(sql.slice(upgrade));
        await tx.query("UPDATE public.schema_migrations SET checksum=$1 WHERE id='schema.sql'", [checksum]);
        return;
      }
      if (rows.length !== 1 || applied.id !== 'schema.sql' || applied.checksum !== checksum) {
        throw new Error('Schema checksum mismatch or legacy migrations. Initialize a fresh database with schema.sql.');
      }
      return;
    }
    await tx.query(sql);
    await tx.query("INSERT INTO public.schema_migrations(id, checksum) VALUES ('schema.sql', $1)", [checksum]);
  });
}
