#!/usr/bin/env node
/**
 * Writes TURN settings into the shared `ops/.env` (gitignored), creating the file
 * from `ops/.env.example` when it is missing. coturn reads the same file through
 * `--env-file`, so the relay and the backend always share one TURN_SECRET.
 *
 * Usage: node ops/init-turn.mjs [realm] [--force]
 */
import { randomBytes } from 'node:crypto';
import { readFile, writeFile } from 'node:fs/promises';
import { existsSync } from 'node:fs';

const file = 'ops/.env';
const example = 'ops/.env.example';
const realm = process.argv[2]?.startsWith('--') ? 'luaniikvi.online' : (process.argv[2] ?? 'luaniikvi.online');
const force = process.argv.includes('--force');

/** Replaces one key in place, or appends it when absent; other lines are untouched. */
function setKey(text, key, value) {
  const pattern = new RegExp(`^${key}=.*$`, 'm');
  if (pattern.test(text)) return text.replace(pattern, `${key}=${value}`);
  return `${text.replace(/\s*$/, '')}\n${key}=${value}\n`;
}

let text;
if (existsSync(file)) {
  text = await readFile(file, 'utf8');
  const existing = /^TURN_SECRET=(.+)$/m.exec(text)?.[1]?.trim();
  if (existing && existing !== 'THAY_BANG_SECRET_COTURN' && !force) {
    console.log(`EXISTS ${file} with TURN_SECRET (len=${existing.length}); use --force to rotate`);
    process.exit(0);
  }
} else if (existsSync(example)) {
  text = await readFile(example, 'utf8');
  console.log(`SEEDED ${file} from ${example}; fill in DATABASE_URL and ACCESS_TOKEN_SECRET`);
} else {
  text = '# Cấu hình triển khai — KHÔNG commit (đã bị .gitignore chặn).\n';
  console.log(`CREATED ${file} (no example found)`);
}

const secret = randomBytes(32).toString('base64url');
text = setKey(text, 'TURN_SECRET', secret);
text = setKey(text, 'TURN_REALM', realm);
await writeFile(file, text, 'utf8');
console.log(`WROTE ${file} TURN_SECRET len=${secret.length} realm=${realm}`);
