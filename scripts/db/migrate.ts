import { resolve } from 'node:path';
import { createPool } from '../../server/src/foundation/db.js';
import { discoverMigrations, migrate } from '../../server/src/foundation/migrations.js';

if (!process.env.DATABASE_URL) throw new Error('DATABASE_URL is required');
const pool = createPool(process.env.DATABASE_URL);
try {
  await migrate(pool, await discoverMigrations(resolve('migrations')));
  console.log('Migrations applied and checksums verified');
} finally { await pool.end(); }
