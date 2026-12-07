import { createPool, Database } from '../../server/src/foundation/db.js';
import { seedDemo } from './demo.js';

const url = process.env.DATABASE_URL;
if (!url || new URL(url).pathname !== '/chianv_n1_dev') throw new Error('Seed allowed only on chianv_n1_dev');
if (!process.env.DEMO_PASSWORD || process.env.DEMO_PASSWORD.length < 8) throw new Error('Set DEMO_PASSWORD (8+ characters); never logged');
const pool = createPool(url);
try {
  await seedDemo(new Database(pool, () => { throw new Error('Unexpected callback'); }), process.env.DEMO_PASSWORD);
  console.log('Seed complete: alice/bob/charlie/outsider@example.invalid; password from DEMO_PASSWORD');
} finally { await pool.end(); }
