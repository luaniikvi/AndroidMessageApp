// Applies the SQL migrations inside the container before the server starts.
//
// The shipped server does not migrate on boot by design (`scripts/db/migrate.ts`
// is a separate operator command), so the container runs this once per boot. It
// reuses the same discovered migrations and checksum verification as the CLI, so
// an edited migration fails the boot instead of silently applying.
import { createPool } from '/work/server/dist/server/src/foundation/db.js';
import { discoverMigrations, migrate } from '/work/server/dist/server/src/foundation/migrations.js';

const url = process.env.DATABASE_URL;
if (!url) {
  console.error('[migrate] DATABASE_URL is required');
  process.exit(1);
}

const pool = createPool(url);
try {
  const migrations = await discoverMigrations('/work/server/migrations');
  await migrate(pool, migrations);
  console.log(`[migrate] applied and verified ${migrations.length} migrations`);
} catch (error) {
  // Connection strings must never reach the log; the migration error itself is
  // static text from the checksum/apply path.
  const raw = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
  console.error(`[migrate] failed: ${raw.replace(/postgres(?:ql)?:\/\/\S+/gi, '[redacted]')}`);
  process.exitCode = 1;
} finally {
  await pool.end().catch(() => {});
}
