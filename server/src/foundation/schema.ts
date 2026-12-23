import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import type { Database, Tx } from './db.js';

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

// These three released layouts predate the consolidated CREATE TABLE definitions.
// A new schema must supply its own upgrade path, never stamp an unknown layout as current.
const baseline = '2f666ddeb50fb9e71be73c03085a9498cecbcf64d410ec11dcaad950e3f42dc9';
const beforeGroupEvents = '521df3d3212fe411565e89e9969995a5e69fd830b3abd9f2ae7e0830aa148764';
const beforeUsername = '4c95ed15ee1260774c6614d4220d86de7fa291b4110a2f59244e702f8f27e7fd';
const beforePrivacy = '0fd2e7b0f0522040dc1da0eb505a6d31aefe15a3e1d8e470f3c19af21d4d46b8';
const beforeConsolidation = '043357eba97803d3f9f6cf704402dd086fab2d88f4df312498d08c2a0c76a5c8';

async function upgrade(tx: Tx, previous: string, checksum: string) {
  if (checksum !== baseline || ![beforeUsername, beforePrivacy, beforeConsolidation, beforeGroupEvents].includes(previous)) {
    throw new Error('Unknown schema checksum. Refusing to modify this database.');
  }
  if (previous === beforeUsername) {
    await tx.query(`ALTER TABLE domain.users ADD COLUMN username text NOT NULL UNIQUE
      DEFAULT ('user_' || left(replace(gen_random_uuid()::text, '-', ''), 16))
      CHECK (username ~ '^[a-z0-9_][a-z0-9_.]{2,29}$')`);
  }
  await tx.query('ALTER TABLE messaging.messages ADD COLUMN IF NOT EXISTS group_call jsonb');
  if (previous === beforeUsername || previous === beforePrivacy) {
    await tx.query(`ALTER TABLE domain.user_privacy
      ADD COLUMN allow_stranger_messages boolean NOT NULL DEFAULT true,
      ADD COLUMN allow_stranger_calls boolean NOT NULL DEFAULT true`);
  }
  await tx.query("UPDATE public.schema_migrations SET checksum=$1 WHERE id='schema.sql'", [checksum]);
}

export async function applySchema(db: Database, provision?: (tx: Tx) => Promise<void>) {
  const sql = await schemaSql();
  const checksum = createHash('sha256').update(sql).digest('hex');
  await db.transaction(async tx => {
    await tx.query('SELECT pg_advisory_xact_lock(713101, 1)');
    await tx.query(`CREATE TABLE IF NOT EXISTS public.schema_migrations (
      id text PRIMARY KEY, checksum text NOT NULL, applied_at timestamptz NOT NULL DEFAULT now()
    )`);
    const { rows } = await tx.query('SELECT id, checksum FROM public.schema_migrations');
    if (!rows.length) {
      await tx.query(sql);
      await tx.query("INSERT INTO public.schema_migrations(id, checksum) VALUES ('schema.sql', $1)", [checksum]);
    } else if (rows.length !== 1 || rows[0]?.id !== 'schema.sql') {
      throw new Error('Unknown schema migration history. Refusing to modify this database.');
    } else if (rows[0].checksum !== checksum) {
      await upgrade(tx, rows[0].checksum, checksum);
    }
    await provision?.(tx);
  });
}
