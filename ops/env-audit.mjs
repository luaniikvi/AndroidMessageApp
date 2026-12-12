#!/usr/bin/env node
/**
 * Audits the deployment environment without printing secret values: presence,
 * length, and obvious placeholder markers only. Used for SRV-01/SRV-02 evidence.
 *
 * Usage: node ops/env-audit.mjs [file]   (default: ops/prod.env)
 */
import { readFile } from 'node:fs/promises';
import { existsSync } from 'node:fs';

const file = process.argv[2] ?? 'ops/prod.env';
if (!existsSync(file)) {
  console.log(`MISSING ${file}`);
  process.exit(1);
}

const PLACEHOLDERS = /^(replace|change|test|example|xxx|todo|secret|password)/i;
const REQUIRED = [
  'DATABASE_URL',
  'ACCESS_TOKEN_SECRET',
  'HOST',
  'PORT',
];
const MIN_SECRET = 32;

const entries = (await readFile(file, 'utf8'))
  .split(/\r?\n/)
  .filter(line => line.trim() && !line.trim().startsWith('#'))
  .map(line => {
    const index = line.indexOf('=');
    return [line.slice(0, index).trim(), line.slice(index + 1).trim()];
  });

const map = new Map(entries);
const problems = [];
const results = [];

for (const key of REQUIRED) {
  if (!map.has(key)) { problems.push(`missing ${key}`); continue; }
  const value = map.get(key);
  if (!value) { problems.push(`empty ${key}`); continue; }
  if (PLACEHOLDERS.test(value)) problems.push(`placeholder ${key}`);
  results.push(`${key} present len=${value.length}`);
}

const secret = map.get('ACCESS_TOKEN_SECRET') ?? '';
if (secret && secret.length < MIN_SECRET) problems.push(`ACCESS_TOKEN_SECRET shorter than ${MIN_SECRET} bytes`);
// A base64/hex JWT secret should not be a low-entropy repeated character.
if (secret && new Set(secret).size < 16) problems.push('ACCESS_TOKEN_SECRET has too few distinct characters');

const url = map.get('DATABASE_URL') ?? '';
if (url) {
  if (!/^postgres(ql)?:\/\//.test(url)) problems.push('DATABASE_URL is not a postgres URL');
  // Password must be percent-encoded if it contains reserved characters.
  const user = /^postgres(?:ql)?:\/\/([^:/@]+)/.exec(url)?.[1] ?? '';
  if (/[@/%?#]/.test(user)) problems.push('DATABASE_URL user part looks unencoded');
  results.push(`DATABASE_URL scheme=${url.split(':')[0]} has_password=${/:[^:@/]+@/.test(url)}`);
}

const port = map.get('PORT') ?? '';
if (port && port !== '3101') problems.push(`PORT is ${port}, deployment expects 3101`);
const host = map.get('HOST') ?? '';
if (host && !['127.0.0.1', 'localhost', '0.0.0.0'].includes(host)) {
  results.push(`HOST=${host} (confirm this is intentional)`);
}

for (const line of results) console.log(line);
if (problems.length) {
  for (const problem of problems) console.log(`PROBLEM ${problem}`);
  console.log(`RESULT env_audit=failed problems=${problems.length}`);
  process.exit(1);
}
console.log('RESULT env_audit=ok (no values printed)');
