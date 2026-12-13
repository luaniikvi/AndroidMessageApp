# PostgreSQL Backup/Restore Drill - 2026-12-12

## Scope

Local, container-based drill of the PostgreSQL backup/restore path for SRV06/OPS03.
This proves the tooling can take a verified custom-format archive and restore it into a
fresh database without overwriting anything. It does **not** provide off-host storage,
encryption, scheduling, retention, or an RPO/RTO guarantee. Those remain operator
responsibilities (see "Production runbook requirements").

## Tooling (new, no dependencies)

- `infra/backup/lib.mjs` - container exec helpers, connection parsing, atomic dump with
  `PGDMP` + `pg_restore --list` validation, collision-refusing create, restore, and
  per-table row-count/md5 manifest comparison.
- `infra/backup/backup.mjs` - back up one existing database to a custom archive.
- `infra/backup/restore.mjs` - restore an archive into a new database only.
- `infra/backup/drill.mjs` - end-to-end drill: create random source DB, run the existing
  migration runner (`scripts/db/migrate.ts`), seed marker rows, dump, verify manifest,
  verify a truncated archive is rejected, restore to a second random DB, compare, drop
  only the databases it created.

All tools shell out to `docker exec` in the Postgres container. `psql`, `pg_dump` and
`pg_restore` therefore run at the server's own version (Postgres 17). No npm packages are
required.

## Secret handling

- The connection URL is read from `DATABASE_URL` (or `TEST_DATABASE_URL` for the drill)
  into the process environment. It is never printed and never interpolated onto a command
  line. The password, username and libpq host/user arrive in the container through
  `docker exec -e NAME` (value inherited from the client environment), not as arguments.
- Error output is redacted against the password before it is surfaced.
- The drill report and archive contain no credentials.

## Requirements

- Docker CLI and the `postgres:17` (or 17.x) image; the container must already be running.
- `PG_CONTAINER` - container name (the drill used `completion-checklist-pg-20261212`).
- `DATABASE_URL` - credentials URL; host/port are ignored by the tools (they always run
  inside the container). The role needs `CREATEDB` for the drill. Production should use a
  dedicated backup/restore role, not the application role.
- `TEST_DATABASE_URL` - used only by the drill to inherit credentials for generated DBs.
  For an isolated run it can be loaded from `.git/codex-orchestrator/test-database.url`.
- `BACKUP_DIR` - optional archive output directory; the drill defaults to
  `.git/codex-orchestrator/backups`.

## Commands

Set the environment without echoing secrets, for example in an operator shell that already
holds the URL:

```sh
export PG_CONTAINER=<container-name>
export DATABASE_URL=<connection-url>   # never printed
```

Back up one database (new archive, refuses to overwrite an existing file):

```sh
node infra/backup/backup.mjs --database <source-db> --out /secure/staging/<name>.dump
```

Restore into a brand-new database (refuses if the target already exists; drops only the
target it created if the restore fails):

```sh
node infra/backup/restore.mjs --archive /secure/staging/<name>.dump --database <new-db>
```

Run the complete drill:

```sh
node infra/backup/drill.mjs
```

## Failure detection

A backup is only renamed into place after all of the following pass:

- `pg_dump` exited 0 and produced non-zero bytes;
- the archive starts with the `PGDMP` magic;
- `pg_restore --list` accepts the archive and reports at least one restorable entry.

The drill additionally truncates the archive to half its size and asserts that validation
rejects it, so an incomplete archive cannot be reported as a successful backup. Restore
uses `--exit-on-error`; on failure the newly created target is dropped again.

## Measured result (2026-12-12, container `completion-checklist-pg-20261212`)

- Source/target databases: random `backupdrill_src_*` / `backupdrill_dst_*`, both dropped
  after verification. `messaging_server_test` and pre-existing databases were not modified.
- Migrations: 9 applied through the existing runner (`domain` 6, `messaging` 3).
- Verified tables: 29 (`domain`/`messaging` plus `public.schema_migrations`), row counts
  and per-table md5 checksums identical between source and restored target.
- Attachment bytes: 1024-byte marker, SHA-256
  `c91d4757af8751fe9a0cdcf910dc1548c8845abbfbc683b91aafad95e441a817` on both sides.
- Archive: 68,489 bytes, SHA-256
  `f073c6bda358ce47619a3cf6d37fd64c4abc2829a5552772dc24c7fad60dc65d`, 161 archive
  entries; dump 481 ms, restore 1073 ms, whole drill 6122 ms.
- Incomplete (half-truncated) archive: rejected as expected.
- Result artifact: `.git/codex-orchestrator/backups/drill-result.json`.

## Production runbook requirements

The local drill is not an off-host backup. Before relying on this path for SRV06/OPS03 an
operator must:

1. Select an independent, encrypted storage target (separate account/media, encryption at
   rest, restricted access) and set retention.
2. Schedule backups (and an automated or manual restore test cadence) outside the app
   process; the scripts deliberately do not install Task Scheduler entries or production
   configuration.
3. Define and monitor RPO/RTO, and alert on dump validation failure or stale archives.
4. Periodically restore into a fresh instance and repeat the checksum/count verification.
5. Store credentials in the platform secret store, not in shell history or the repository.

## Cleanup

The drill drops only the exact `backupdrill_src_*` and `backupdrill_dst_*` databases it
creates. Archives and `drill-result.json` stay under the configured backup directory for
inspection.