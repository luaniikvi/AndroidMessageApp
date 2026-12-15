import { createPool, Database } from '../../server/src/foundation/db.js';
import { applySchema } from '../../server/src/foundation/schema.js';

if (!process.env.DATABASE_URL) throw new Error('DATABASE_URL is required');
const pool = createPool(process.env.DATABASE_URL);
try {
  await applySchema(new Database(pool, error => { throw error; }));
  console.log('schema.sql applied or checksum verified');
} finally { await pool.end(); }
