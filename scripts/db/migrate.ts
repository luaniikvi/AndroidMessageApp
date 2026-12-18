import { createPool, Database, type Tx } from '../../server/src/foundation/db.js';
import { databaseUrl } from '../../server/src/foundation/config.js';
import { applySchema } from '../../server/src/foundation/schema.js';

async function provision(tx: Tx) {
  const role = process.env.APP_RUN_USER;
  const password = process.env.APP_RUN_PASSWORD;
  if (!role || !/^[a-z_][a-z0-9_]{0,62}$/.test(role) || !password) {
    throw new Error('A valid application role and password are required');
  }
  const result = await tx.query(`SELECT rolcanlogin AND NOT (rolsuper OR rolcreatedb OR rolcreaterole
    OR rolbypassrls OR rolreplication OR rolname = current_user) AS safe FROM pg_roles WHERE rolname=$1`, [role]);
  if (!result.rows.length) {
    const { rows } = await tx.query("SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', $1::text, $2::text) AS ddl", [role, password]);
    await tx.query(rows[0]!.ddl);
  } else if (!result.rows[0]?.safe) {
    throw new Error('Refusing to use an administrative or non-login role for the API');
  }
  await tx.query(`GRANT USAGE ON SCHEMA domain, messaging TO "${role}";
    GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA domain, messaging TO "${role}";
    GRANT SELECT ON public.schema_migrations TO "${role}"`);
}

const pool = createPool(databaseUrl(process.env));
try {
  await applySchema(new Database(pool, error => { throw error; }),
    process.env.PROVISION_APP_ROLE === '1' ? provision : undefined);
  console.log('schema.sql applied or checksum verified');
} finally { await pool.end(); }
