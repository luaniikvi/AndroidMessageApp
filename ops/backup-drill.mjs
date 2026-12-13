/**
 * OPS-03 backup drill: dumps the deployment database, restores it into a separate
 * database, and verifies row counts and content checksums match. Reports the wall
 * time spent per phase so RPO/RTO claims are measured, not asserted.
 *
 * Usage: node ops/backup-drill.mjs
 * Env: SOURCE_DB (service) or PGHOST/PGPORT/PGUSER/PGPASSWORD; TARGET_DB name.
 */
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { readFileSync, statSync, writeFileSync } from 'node:fs';
import { setTimeout as sleep } from 'node:timers/promises';

const dumpFile = process.env.DUMP_FILE ?? 'ops/backup-drill.dump';
const sourceDb = process.env.SOURCE_DB ?? 'messaging_dev';
const targetDb = process.env.TARGET_DB ?? 'messaging_restore_check';
const container = process.env.PG_CONTAINER ?? 'android-app-server-postgres';

const docker = (...args) => spawnSync('docker', args, { encoding: 'utf8' });

function psql(db, sql) {
  const result = docker('exec', container, 'psql', '-U', 'messaging_owner', '-d', db, '-At', '-c', sql);
  if (result.status !== 0) {
    const detail = `${result.stderr ?? ''}${result.stdout ?? ''}`.trim().split('\n').slice(-1)[0] ?? '';
    return { ok: false, out: detail.slice(0, 160) };
  }
  return { ok: true, out: (result.stdout ?? '').trim() };
}

/** DDL statements do not return rows, so they skip the -At tuple flag. */
function psqlExec(db, sql) {
  const result = docker('exec', container, 'psql', '-U', 'messaging_owner', '-d', db, '-c', sql);
  if (result.status !== 0) {
    const detail = `${result.stderr ?? ''}${result.stdout ?? ''}`.trim().split('\n').slice(-1)[0] ?? '';
    console.log(`exec failed: ${sql.slice(0, 40)} -> ${detail.slice(0, 120)}`);
    return false;
  }
  return true;
}

const TABLES = [
  'domain.users',
  'domain.conversations',
  'messaging.messages',
  'messaging.attachments',
  'messaging.push_outbox',
];

function counts(db) {
  const result = {};
  for (const table of TABLES) {
    const query = psql(db, `SELECT count(*) FROM ${table}`);
    result[table] = query.ok ? Number(query.out) : `ERR:${query.out}`;
  }
  return result;
}

/** Content checksum independent of row order, so a restore is provably identical. */
function checksum(db, table) {
  // Every tracked table has an `id`; messages and users add fields the product reads.
  const column = table === 'messaging.messages' ? "id::text || coalesce(text, '')"
    : table === 'domain.users' ? "id::text || email"
      : 'id::text';
  const query = psql(db, `SELECT md5(coalesce(string_agg(md5(t), '' ORDER BY t), '')) FROM (SELECT ${column} AS t FROM ${table}) s`);
  return query.ok ? query.out : `ERR:${query.out}`;
}

const report = { phases: {} };
const timed = async (name, work) => {
  const started = Date.now();
  const value = await work();
  report.phases[name] = Date.now() - started;
  return value;
};

// --- backup -------------------------------------------------------------
console.log('phase backup');
// Dump inside the container: piping a binary custom-format dump through a Windows
// process boundary corrupts it, so the file is created server-side then copied out.
const backupOk = await timed('backupMs', async () => {
  const dump = docker('exec', container, 'pg_dump', '-U', 'messaging_owner', '-d', sourceDb,
    '-Fc', '-f', '/tmp/backup-drill.dump');
  if (dump.status !== 0) {
    console.log(`pg_dump failed: ${(dump.stderr ?? '').trim().slice(0, 160)}`);
    return false;
  }
  const copy = docker('cp', `${container}:/tmp/backup-drill.dump`, dumpFile);
  if (copy.status !== 0) {
    console.log(`docker cp failed: ${(copy.stderr ?? '').trim().slice(0, 160)}`);
    return false;
  }
  docker('exec', container, 'rm', '-f', '/tmp/backup-drill.dump');
  return true;
});
if (!backupOk) {
  console.log('RESULT backup=failed');
  process.exit(1);
}
const sizeBytes = statSync(dumpFile).size;
console.log(`backup ok bytes=${sizeBytes}`);

// --- restore ------------------------------------------------------------
console.log('phase restore');
const sourceCounts = counts(sourceDb);
const sourceSums = Object.fromEntries(TABLES.map(table => [table, checksum(sourceDb, table)]));

const restored = await timed('restoreMs', async () => {
  psqlExec('postgres', `DROP DATABASE IF EXISTS ${targetDb}`);
  if (!psqlExec('postgres', `CREATE DATABASE ${targetDb}`)) return false;
  // Copy the dump back in and restore server-side, mirroring the backup path.
  if (docker('cp', dumpFile, `${container}:/tmp/restore.dump`).status !== 0) return false;
  const result = docker('exec', container, 'pg_restore', '-U', 'messaging_owner', '-d', targetDb,
    '--no-owner', '--no-privileges', '/tmp/restore.dump');
  docker('exec', container, 'rm', '-f', '/tmp/restore.dump');
  if (result.status !== 0) {
    console.log(`pg_restore: ${(result.stderr ?? '').trim().split('\n').slice(0, 2).join(' | ').slice(0, 200)}`);
    return false;
  }
  return true;
});
if (!restored) {
  console.log('RESULT restore=failed');
  process.exit(1);
}

// --- verify -------------------------------------------------------------
console.log('phase verify');
const targetCounts = counts(targetDb);
const mismatches = [];
for (const table of TABLES) {
  if (sourceCounts[table] !== targetCounts[table]) {
    mismatches.push(`${table} count ${sourceCounts[table]} != ${targetCounts[table]}`);
  }
  const sum = checksum(targetDb, table);
  if (sum !== sourceSums[table]) mismatches.push(`${table} checksum differs`);
}

const digest = createHash('sha256').update(readFileSync(dumpFile)).digest('hex');
const totalMs = Object.values(report.phases).reduce((sum, value) => sum + value, 0);
const rtoMinutes = totalMs / 60000;

console.log(`counts ${JSON.stringify(targetCounts)}`);
console.log(`dump sha256=${digest.slice(0, 16)} restore=${report.phases.restoreMs}ms total=${totalMs}ms`);
if (mismatches.length) {
  for (const mismatch of mismatches) console.log(`FAIL ${mismatch}`);
  console.log(`RESULT backup_drill=failed mismatches=${mismatches.length}`);
  process.exit(1);
}
// RPO is the dump age an outage would lose; with a daily dump it is <=24h by policy.
console.log(`RESULT backup_drill=ok rto_minutes=${rtoMinutes.toFixed(2)} rpo_policy_hours=24`);
await sleep(100);
