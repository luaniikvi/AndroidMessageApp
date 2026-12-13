#!/usr/bin/env node
import { spawn } from 'node:child_process';
import { promises as fs } from 'node:fs';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  BackupError, compareManifests, computeManifest, createDatabase,
  dropDatabase, dumpDatabase, psql, randomSuffix, readConnectionUrl, resolveContainer,
  restoreArchive, sanitize, tail, verifyArchives,
} from './lib.mjs';

const root = resolve(fileURLToPath(new URL('.', import.meta.url)), '..', '..');
const backupDir = resolve(process.env.BACKUP_DIR || join(root, '.git', 'codex-orchestrator', 'backups'));
const tsxCli = join(root, 'server', 'node_modules', 'tsx', 'dist', 'cli.mjs');

const SEED_SQL = `
BEGIN;
INSERT INTO domain.users(id,email,display_name) VALUES
 ('11111111-1111-4111-8111-111111111111','drill.alice@example.invalid','Drill Alice'),
 ('22222222-2222-4222-8222-222222222222','drill.bob@example.invalid','Drill Bob');
INSERT INTO domain.credentials(user_id,password_hash) VALUES ('11111111-1111-4111-8111-111111111111','drill-fake-hash');
INSERT INTO domain.user_privacy(user_id) VALUES ('11111111-1111-4111-8111-111111111111');
INSERT INTO domain.conversations(id,type,direct_pair_key,name,creator_id) VALUES
 ('33333333-3333-4333-8333-333333333333','DIRECT','drill|pair',NULL,'11111111-1111-4111-8111-111111111111');
INSERT INTO domain.memberships(conversation_id,user_id,role) VALUES
 ('33333333-3333-4333-8333-333333333333','11111111-1111-4111-8111-111111111111','OWNER'),
 ('33333333-3333-4333-8333-333333333333','22222222-2222-4222-8222-222222222222','MEMBER');
INSERT INTO domain.conversation_preferences(conversation_id,user_id,pinned) VALUES
 ('33333333-3333-4333-8333-333333333333','11111111-1111-4111-8111-111111111111',true);
INSERT INTO messaging.conversation_sequences(conversation_id,last_seq) VALUES
 ('33333333-3333-4333-8333-333333333333',2);
INSERT INTO messaging.messages(id,conversation_id,sender_id,client_id,fingerprint,seq,type,body,recipients,forwarded) VALUES
 ('44444444-4444-4444-8444-444444444444','33333333-3333-4333-8333-333333333333','11111111-1111-4111-8111-111111111111','a0000000-0000-4000-8000-000000000001','drill-parent',1,'TEXT','drill parent',ARRAY['11111111-1111-4111-8111-111111111111','22222222-2222-4222-8222-222222222222']::uuid[],false);
INSERT INTO messaging.messages(id,conversation_id,sender_id,client_id,fingerprint,seq,type,body,reply_id,recipients,forwarded) VALUES
 ('55555555-5555-4555-8555-555555555555','33333333-3333-4333-8333-333333333333','11111111-1111-4111-8111-111111111111','a0000000-0000-4000-8000-000000000002','drill-reply',2,'FILE','drill reply','44444444-4444-4444-8444-444444444444',ARRAY['11111111-1111-4111-8111-111111111111','22222222-2222-4222-8222-222222222222']::uuid[],false);
INSERT INTO messaging.attachments(id,owner_id,conversation_id,purpose,name,mime,bytes,used) VALUES
 ('66666666-6666-4666-8666-666666666666','11111111-1111-4111-8111-111111111111','33333333-3333-4333-8333-333333333333','CHAT','drill-marker.bin','application/octet-stream',decode(repeat('00ff10aa',256),'hex'),true);
INSERT INTO messaging.message_attachments(message_id,attachment_id,position) VALUES
 ('55555555-5555-4555-8555-555555555555','66666666-6666-4666-8666-666666666666',0);
INSERT INTO messaging.conversation_summaries(conversation_id,last_message_id) VALUES
 ('33333333-3333-4333-8333-333333333333','55555555-5555-4555-8555-555555555555');
INSERT INTO messaging.reactions(message_id,user_id,emoji) VALUES
 ('44444444-4444-4444-8444-444444444444','22222222-2222-4222-8222-222222222222','ok');
INSERT INTO domain.polls(id,conversation_id,creator_id,client_message_id,payload_fingerprint,question) VALUES
 ('77777777-7777-4777-8777-777777777777','33333333-3333-4333-8333-333333333333','11111111-1111-4111-8111-111111111111','a0000000-0000-4000-8000-000000000003','drill-poll','Drill poll?');
INSERT INTO domain.poll_options(id,poll_id,text,position) VALUES
 ('88888888-8888-4888-8888-888888888888','77777777-7777-4777-8777-777777777777','Yes',0),
 ('99999999-9999-4999-8999-999999999999','77777777-7777-4777-8777-777777777777','No',1);
INSERT INTO domain.poll_votes(poll_id,user_id,option_id) VALUES
 ('77777777-7777-4777-8777-777777777777','22222222-2222-4222-8222-222222222222','88888888-8888-4888-8888-888888888888');
COMMIT;
`;

function runMigrations(databaseUrl, password) {
  return new Promise((resolvePromise, rejectPromise) => {
    const child = spawn(process.execPath, [tsxCli, '../scripts/db/migrate.ts'], {
      cwd: join(root, 'server'),
      env: { ...process.env, DATABASE_URL: databaseUrl },
      windowsHide: true,
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    const out = [];
    const err = [];
    child.stdout.on('data', chunk => out.push(chunk));
    child.stderr.on('data', chunk => err.push(chunk));
    child.on('error', error => rejectPromise(new BackupError(`migration runner unavailable: ${error.code || 'spawn error'}`)));
    child.on('close', code => {
      if (code !== 0) {
        rejectPromise(new BackupError(`migration runner failed (exit ${code})${tail(sanitize(Buffer.concat(err).toString('utf8'), [password]))}`));
        return;
      }
      resolvePromise(Buffer.concat(out).toString('utf8').trim());
    });
  });
}

const srcDb = `backupdrill_src_${randomSuffix()}`;
const dstDb = `backupdrill_dst_${randomSuffix()}`;
let srcCreated = false;
let dstCreated = false;
const summary = { drill: 'postgres-backup-drill', startedAt: new Date().toISOString(), container: null, sourceDatabase: srcDb, targetDatabase: dstDb };
const started = Date.now();

function own(name) {
  if (name !== srcDb && name !== dstDb) throw new BackupError(`refusing to clean up unexpected database: ${name}`);
  return name;
}

try {
  const rawUrl = process.env.TEST_DATABASE_URL
    || await fs.readFile(join(root, '.git', 'codex-orchestrator', 'test-database.url'), 'utf8').catch(() => { throw new BackupError('TEST_DATABASE_URL env or .git/codex-orchestrator/test-database.url is required'); });
  const credential = readConnectionUrl(rawUrl, 'TEST_DATABASE_URL');
  const container = resolveContainer();
  summary.container = container;

  const base = new URL(rawUrl.trim());
  const sourceUrl = new URL(base);
  sourceUrl.pathname = `/${srcDb}`;
  sourceUrl.search = '';

  await fs.mkdir(backupDir, { recursive: true });
  await createDatabase(container, credential, srcDb);
  srcCreated = true;
  summary.migrationOutput = await runMigrations(sourceUrl.toString(), credential.password);
  await psql(container, credential, srcDb, SEED_SQL, { stdin: SEED_SQL, action: 'seed marker rows' });

  const sourceManifest = await computeManifest(container, credential, srcDb);
  summary.tables = Object.keys(sourceManifest.tables).length;
  summary.migrationRows = sourceManifest.tables['public.schema_migrations']?.rows ?? 0;
  if (summary.migrationRows !== 9) throw new BackupError(`expected 9 applied migrations, saw ${summary.migrationRows}`);
  const expected = { 'domain.users': 2, 'domain.memberships': 2, 'messaging.messages': 2, 'messaging.attachments': 1, 'messaging.message_attachments': 1, 'domain.polls': 1, 'domain.poll_votes': 1 };
  for (const [table, rows] of Object.entries(expected)) {
    if (sourceManifest.tables[table]?.rows !== rows) throw new BackupError(`seed sanity failed for ${table}: expected ${rows} rows`);
  }
  summary.sourceAttachmentSha256 = sourceManifest.attachmentSha256;
  if (!/^[0-9a-f]{64}$/.test(sourceManifest.attachmentSha256)) throw new BackupError('attachment sha256 was not produced');

  const stamp = new Date().toISOString().replace(/[:.]/g, '-');
  const archivePath = join(backupDir, `${srcDb}-${stamp}.dump`);
  summary.backup = await dumpDatabase(container, credential, srcDb, archivePath);
  summary.archivePath = archivePath;

  const truncatedPath = `${archivePath}.truncated-${randomSuffix()}`;
  const full = await fs.readFile(archivePath);
  await fs.writeFile(truncatedPath, full.subarray(0, Math.max(64, Math.floor(full.length / 2))));
  let truncatedRejected = false;
  try { await verifyArchives(container, truncatedPath); }
  catch (error) { if (error instanceof BackupError) truncatedRejected = true; else throw error; }
  finally { await fs.rm(truncatedPath, { force: true }); }
  if (!truncatedRejected) throw new BackupError('incomplete archive was not rejected');
  summary.incompleteArchiveRejected = true;

  summary.restore = await restoreArchive(container, credential, archivePath, dstDb);
  dstCreated = true;

  const targetManifest = await computeManifest(container, credential, dstDb);
  const differences = compareManifests(sourceManifest, targetManifest);
  if (differences.length > 0) throw new BackupError(`restore verification failed: ${differences.join('; ')}`);
  summary.targetAttachmentSha256 = targetManifest.attachmentSha256;
  summary.verifiedTables = Object.keys(targetManifest.tables).length;
  summary.checks = 'row counts and per-table md5 checksums match; attachment bytea sha256 matches';
  summary.ok = true;
} catch (error) {
  summary.ok = false;
  summary.error = error instanceof BackupError ? error.message : 'unexpected drill failure';
  process.exitCode = 1;
} finally {
  try {
    const rawUrl = process.env.TEST_DATABASE_URL || await fs.readFile(join(root, '.git', 'codex-orchestrator', 'test-database.url'), 'utf8');
    const credential = readConnectionUrl(rawUrl, 'TEST_DATABASE_URL');
    const container = resolveContainer();
    if (dstCreated) { await dropDatabase(container, credential, own(dstDb)); dstCreated = false; }
    if (srcCreated) { await dropDatabase(container, credential, own(srcDb)); srcCreated = false; }
    summary.cleanup = 'dropped generated source and target databases';
  } catch (error) {
    summary.cleanup = `cleanup incomplete: ${error instanceof BackupError ? error.message : 'unexpected cleanup failure'}`;
    process.exitCode = 1;
  }
  summary.durationMs = Date.now() - started;
  summary.finishedAt = new Date().toISOString();
  try {
    await fs.mkdir(backupDir, { recursive: true });
    await fs.writeFile(join(backupDir, 'drill-result.json'), JSON.stringify(summary, null, 2) + '\n');
  } catch { /* result file is best effort */ }
  console.log(JSON.stringify(summary, null, 2));
}