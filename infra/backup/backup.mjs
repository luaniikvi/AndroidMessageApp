#!/usr/bin/env node
import { resolve } from 'node:path';
import { BackupError, dumpDatabase, readConnectionUrl, resolveContainer } from './lib.mjs';

function argument(name) {
  const index = process.argv.indexOf(`--${name}`);
  return index === -1 ? undefined : process.argv[index + 1];
}

try {
  const credential = readConnectionUrl(process.env.DATABASE_URL);
  const container = resolveContainer(argument('container'));
  const database = argument('database') || credential.database;
  if (!database) throw new BackupError('--database is required when DATABASE_URL has no database path');
  const out = argument('out');
  if (!out) throw new BackupError('--out <archive-file> is required');
  const result = await dumpDatabase(container, credential, database, resolve(out));
  console.log(JSON.stringify(result));
} catch (error) {
  const message = error instanceof BackupError ? error.message : 'backup failed';
  console.error(`backup: ${message}`);
  process.exitCode = 1;
}