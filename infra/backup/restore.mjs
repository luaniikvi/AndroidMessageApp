#!/usr/bin/env node
import { resolve } from 'node:path';
import { BackupError, readConnectionUrl, resolveContainer, restoreArchive } from './lib.mjs';

function argument(name) {
  const index = process.argv.indexOf(`--${name}`);
  return index === -1 ? undefined : process.argv[index + 1];
}

try {
  const credential = readConnectionUrl(process.env.DATABASE_URL);
  const container = resolveContainer(argument('container'));
  const archive = argument('archive');
  if (!archive) throw new BackupError('--archive <archive-file> is required');
  const database = argument('database');
  if (!database) throw new BackupError('--database <new-database-name> is required');
  const result = await restoreArchive(container, credential, resolve(archive), database);
  console.log(JSON.stringify(result));
} catch (error) {
  const message = error instanceof BackupError ? error.message : 'restore failed';
  console.error(`restore: ${message}`);
  process.exitCode = 1;
}