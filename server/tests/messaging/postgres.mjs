import { createRequire } from "node:module";
import { pathToFileURL } from "node:url";
import { mkdtemp } from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import { randomUUID } from "node:crypto";
import net from "node:net";
import { postgres } from "../../src/messaging/db.mjs";
const req = createRequire(
  new URL("../../src/messaging/package.json", import.meta.url),
);
export async function temporaryPostgres() {
  const { default: EmbeddedPostgres } = await import(
    pathToFileURL(req.resolve("embedded-postgres")).href
  );
  const { Pool } = req("pg");
  const listener = net.createServer();
  await new Promise((ok, no) =>
    listener.once("error", no).listen(0, "127.0.0.1", ok),
  );
  const port = listener.address().port;
  await new Promise((ok) => listener.close(ok));
  const password = randomUUID(),
    pg = new EmbeddedPostgres({
      databaseDir: await mkdtemp(path.join(os.tmpdir(), "n2-pg-")),
      port,
      user: "n2test",
      password,
      persistent: false,
      initdbFlags: ["--encoding=UTF8"],
      postgresFlags: ["-c", "listen_addresses=127.0.0.1"],
      onLog: () => {},
    });
  await pg.initialise();
  await pg.start();
  const pool = new Pool({
    host: "127.0.0.1",
    port,
    user: "n2test",
    database: "postgres",
    password,
  });
  return {
    ...postgres(pool),
    exec: (sql) => pool.query(sql),
    query: (sql, args) => pool.query(sql, args),
    close: async () => {
      await pool.end();
      await pg.stop();
    },
  };
}
