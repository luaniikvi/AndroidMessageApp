import { spawn } from 'node:child_process';
import { createHash, randomBytes } from 'node:crypto';
import { createReadStream, createWriteStream, promises as fs } from 'node:fs';
import { dirname } from 'node:path';
import { Transform } from 'node:stream';
import { pipeline } from 'node:stream/promises';

export class BackupError extends Error {}

export const randomSuffix = (bytes = 6) => randomBytes(bytes).toString('hex');

export function sanitize(value, secrets = []) {
  let text = String(value ?? '');
  for (const secret of secrets) {
    if (secret && secret.length >= 4) text = text.split(secret).join('[redacted]');
  }
  return text;
}

export function tail(value) {
  const text = String(value ?? '').trim();
  return text ? `: ${text.split(/\r?\n/).slice(-6).join(' | ')}` : '';
}

export function readConnectionUrl(raw, label = 'DATABASE_URL') {
  if (!raw || !raw.trim()) throw new BackupError(`${label} is required`);
  let url;
  try { url = new URL(raw.trim()); }
  catch { throw new BackupError(`${label} is not a valid connection URL`); }
  let user; let password;
  try { user = decodeURIComponent(url.username); password = decodeURIComponent(url.password); }
  catch { throw new BackupError(`${label} has invalid percent-encoding`); }
  if (!user) throw new BackupError(`${label} must include a user`);
  if (!password) throw new BackupError(`${label} must include a password`);
  const database = decodeURIComponent(url.pathname.replace(/^\/+/, ''));
  return { user, password, database, host: url.hostname, port: url.port };
}

export function credentialEnv(credential) {
  return {
    PGPASSWORD: credential.password,
    PGUSER: credential.user,
    PGHOST: '127.0.0.1',
    PGSSLMODE: 'disable',
    PGCONNECT_TIMEOUT: '15',
  };
}

export function validateDatabaseName(name) {
  if (!/^[A-Za-z0-9_]{1,63}$/.test(String(name ?? ''))) {
    throw new BackupError('database name must match [A-Za-z0-9_]{1,63}');
  }
  return name;
}

export function resolveContainer(explicit) {
  const name = explicit || process.env.PG_CONTAINER || process.env.BACKUP_PG_CONTAINER;
  if (!name) throw new BackupError('PG_CONTAINER is required (docker container running postgres 17)');
  if (!/^[A-Za-z0-9_.-]+$/.test(name)) throw new BackupError('PG_CONTAINER contains invalid characters');
  return name;
}

function envArgs(env) {
  return Object.keys(env || {}).flatMap(key => ['-e', key]);
}

function docker(container, args, options = {}) {
  return new Promise((resolve, reject) => {
    const child = spawn('docker', ['exec', '-i', ...envArgs(options.env), container, ...args], {
      env: { ...process.env, ...options.env },
      windowsHide: true,
      stdio: [options.stdin === undefined ? 'ignore' : 'pipe', 'pipe', 'pipe'],
    });
    const out = [];
    const err = [];
    child.stdout.on('data', chunk => out.push(chunk));
    child.stderr.on('data', chunk => err.push(chunk));
    child.on('error', error => reject(new BackupError(`docker unavailable: ${error.code || 'spawn error'}`)));
    child.on('close', code => resolve({ code, stdout: Buffer.concat(out), stderr: Buffer.concat(err).toString('utf8') }));
    if (options.stdin === undefined) return;
    child.stdin.on('error', () => {});
    if (Buffer.isBuffer(options.stdin) || typeof options.stdin === 'string') child.stdin.end(options.stdin);
    else { options.stdin.on('error', () => {}); options.stdin.pipe(child.stdin); }
  });
}

function checked(result, action, secrets) {
  if (result.code !== 0) {
    throw new BackupError(`${action} failed (exit ${result.code})${tail(sanitize(result.stderr, secrets))}`);
  }
  return result;
}

export async function psql(container, credential, database, sql, options = {}) {
  validateDatabaseName(database);
  const args = ['psql', '-X', '-q', '-v', 'ON_ERROR_STOP=1', '-At', '-F', '\t', '-d', database];
  if (options.stdin !== undefined) args.push('-f', '-');
  else args.push('-c', sql);
  const result = await docker(container, args, {
    env: credentialEnv(credential),
    stdin: options.stdin !== undefined ? (options.stdin) : undefined,
  });
  return checked(result, options.action || 'psql', [credential.password]).stdout.toString('utf8');
}

export async function databaseExists(container, credential, database) {
  validateDatabaseName(database);
  const output = await psql(container, credential, 'postgres',
    `SELECT 1 FROM pg_database WHERE datname = '${database.replaceAll("'", "''")}'`, { action: 'database lookup' });
  return output.trim() === '1';
}

export async function createDatabase(container, credential, database) {
  validateDatabaseName(database);
  if (await databaseExists(container, credential, database)) {
    throw new BackupError(`refusing to create database that already exists: ${database}`);
  }
  await psql(container, credential, 'postgres', `CREATE DATABASE "${database}"`, { action: 'CREATE DATABASE' });
}

export async function dropDatabase(container, credential, database) {
  validateDatabaseName(database);
  await psql(container, credential, 'postgres',
    `DROP DATABASE IF EXISTS "${database}" WITH (FORCE)`, { action: 'DROP DATABASE' });
}

export async function verifyArchives(container, archivePath) {
  let stat;
  try { stat = await fs.stat(archivePath); }
  catch { throw new BackupError(`backup archive missing: ${archivePath}`); }
  if (!stat.isFile() || stat.size < 128) throw new BackupError(`backup archive is empty or truncated (${stat.size} bytes)`);
  const handle = await fs.open(archivePath, 'r');
  let magic;
  try {
    const buffer = Buffer.alloc(5);
    await handle.read(buffer, 0, 5, 0);
    magic = buffer;
  } finally { await handle.close(); }
  if (magic.toString('ascii') !== 'PGDMP') throw new BackupError('backup archive does not start with PGDMP magic');
  const listing = await docker(container, ['pg_restore', '--list'], { stdin: createReadStream(archivePath) });
  const checkedListing = checked(listing, 'archive listing validation', []);
  const entries = checkedListing.stdout.toString('utf8').split(/\r?\n/).filter(line => line.trim() && !line.trimStart().startsWith(';'));
  if (entries.length === 0) throw new BackupError('backup archive contains no restorable entries');
  return { bytes: stat.size, entries: entries.length };
}

export async function dumpDatabase(container, credential, sourceDatabase, destination) {
  validateDatabaseName(sourceDatabase);
  await fs.mkdir(dirname(destination), { recursive: true });
  try {
    await fs.access(destination);
    throw new BackupError(`refusing to overwrite existing backup archive: ${destination}`);
  } catch (error) {
    if (error instanceof BackupError) throw error;
    if (error.code !== 'ENOENT') throw error;
  }
  const partial = `${destination}.partial-${randomSuffix()}`;
  const hash = createHash('sha256');
  let bytes = 0;
  const started = Date.now();
  const hasher = new Transform({
    transform(chunk, _encoding, callback) { hash.update(chunk); bytes += chunk.length; callback(null, chunk); },
  });
  const child = spawn('docker',
    ['exec', '-i', ...envArgs(credentialEnv(credential)), container, 'pg_dump', '-Fc', '--no-owner', '--no-privileges', '-d', sourceDatabase],
    { env: { ...process.env, ...credentialEnv(credential) }, windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] });
  const stderr = [];
  child.stderr.on('data', chunk => stderr.push(chunk));
  const closed = new Promise((resolve, reject) => {
    child.on('error', error => reject(new BackupError(`docker unavailable: ${error.code || 'spawn error'}`)));
    child.on('close', code => resolve(code));
  });
  try {
    await pipeline(child.stdout, hasher, createWriteStream(partial));
    const code = await closed;
    if (code !== 0) throw new BackupError(`pg_dump failed (exit ${code})${tail(sanitize(Buffer.concat(stderr).toString('utf8'), [credential.password]))}`);
    if (bytes === 0) throw new BackupError('pg_dump produced an empty archive');
    const validation = await verifyArchives(container, partial);
    await fs.rename(partial, destination);
    return { archive: destination, bytes, sha256: hash.digest('hex'), entries: validation.entries, durationMs: Date.now() - started };
  } catch (error) {
    await fs.rm(partial, { force: true });
    if (error instanceof BackupError) throw error;
    throw new BackupError(`backup failed: ${sanitize(error.message, [credential.password])}`);
  }
}

export async function restoreArchive(container, credential, archivePath, targetDatabase) {
  validateDatabaseName(targetDatabase);
  const validation = await verifyArchives(container, archivePath);
  if (await databaseExists(container, credential, targetDatabase)) {
    throw new BackupError(`refusing to restore over existing database: ${targetDatabase}`);
  }
  const started = Date.now();
  await createDatabase(container, credential, targetDatabase);
  let created = true;
  try {
    const result = await docker(container,
      ['pg_restore', '--no-owner', '--no-privileges', '--exit-on-error', '-d', targetDatabase],
      { env: credentialEnv(credential), stdin: createReadStream(archivePath) });
    checked(result, 'pg_restore', [credential.password]);
    return { database: targetDatabase, bytes: validation.bytes, entries: validation.entries, durationMs: Date.now() - started };
  } catch (error) {
    if (created) {
      created = false;
      try { await dropDatabase(container, credential, targetDatabase); } catch { /* cleanup best effort */ }
    }
    throw error;
  }
}

export async function computeManifest(container, credential, database) {
  const tableRows = await psql(container, credential, database,
    "SELECT n.nspname || '.' || c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace " +
    "WHERE c.relkind = 'r' AND n.nspname IN ('domain','messaging') ORDER BY 1", { action: 'table discovery' });
  const tables = tableRows.split(/\r?\n/).map(line => line.trim()).filter(Boolean);
  if (!tables.includes('domain.users')) throw new BackupError('expected domain schema is missing');
  tables.push('public.schema_migrations');
  const query = tables.map(table => {
    const [schema, relation] = table.split('.');
    return `SELECT '${table}', count(*)::text, coalesce(md5(string_agg(t::text, '|' ORDER BY t::text)), '-') ` +
      `FROM "${schema}"."${relation}" t`;
  }).join(' UNION ALL ');
  const output = await psql(container, credential, database, query, { action: 'manifest checksum' });
  const manifest = {};
  for (const line of output.split(/\r?\n/)) {
    if (!line.trim()) continue;
    const [table, count, checksum] = line.split('\t');
    manifest[table] = { rows: Number(count), md5: checksum };
  }
  const attachment = await psql(container, credential, database,
    "SELECT coalesce(string_agg(encode(sha256(bytes), 'hex'), ',' ORDER BY id), '-') FROM messaging.attachments",
    { action: 'attachment checksum' });
  return { tables: manifest, attachmentSha256: attachment.trim() };
}

export function compareManifests(source, target) {
  const differences = [];
  const names = new Set([...Object.keys(source.tables), ...Object.keys(target.tables)]);
  for (const name of [...names].sort()) {
    const a = source.tables[name];
    const b = target.tables[name];
    if (!a || !b) { differences.push(`${name}: missing on ${a ? 'target' : 'source'}`); continue; }
    if (a.rows !== b.rows) differences.push(`${name}: row count ${a.rows} != ${b.rows}`);
    else if (a.md5 !== b.md5) differences.push(`${name}: content checksum mismatch`);
  }
  if (source.attachmentSha256 !== target.attachmentSha256) differences.push('messaging.attachments: bytea sha256 mismatch');
  return differences;
}