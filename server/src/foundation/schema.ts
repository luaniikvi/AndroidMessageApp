import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import type { Database } from './db.js';

export async function applySchema(db: Database) {
  const sql = (await readFile(new URL('../../schema.sql', import.meta.url), 'utf8')).replaceAll('\r\n', '\n');
  const checksum = createHash('sha256').update(sql).digest('hex');
  await db.transaction(async tx => {
    await tx.query('SELECT pg_advisory_xact_lock(713101, 1)');
    await tx.query(`CREATE TABLE IF NOT EXISTS public.schema_migrations (
      id text PRIMARY KEY, checksum text NOT NULL, applied_at timestamptz NOT NULL DEFAULT now()
    )`);
    const { rows } = await tx.query('SELECT id, checksum FROM public.schema_migrations');
    const [applied] = rows;
    if (applied) {
      const upgrade = sql.indexOf('\n-- Public usernames\n');
      if (rows.length === 1 && applied.id === 'schema.sql' && upgrade > 0 &&
          applied.checksum === createHash('sha256').update(sql.slice(0, upgrade)).digest('hex')) {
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
