#!/bin/sh
# Boot sequence for the single backend container.
#
#   1. Initialise the data directory on a brand-new volume.
#   2. Start PostgreSQL and wait for it to accept connections.
#   3. Make sure the application role and databases exist.
#   4. Apply migrations (the server never migrates itself).
#   5. Hand the process over to the Node server, so it becomes PID 1's child and
#      receives SIGTERM directly on `docker stop`.
#
# Every step is idempotent: the container is expected to be restarted often and
# must never re-initialise an existing cluster.
set -eu

DATADIR="${PGDATA:-/var/lib/postgresql/data}"
APP_DB="${POSTGRES_DB:-chianv_n1_dev}"
APP_USER="${POSTGRES_USER:-chianv_n1}"
APP_PASSWORD="${POSTGRES_PASSWORD:?POSTGRES_PASSWORD must be set}"
RUN_AS="${APP_RUN_USER:-chianv_app}"
RUN_AS_PASSWORD="${APP_RUN_PASSWORD:-$APP_PASSWORD}"
PORT="${PORT:-3101}"

log() { echo "[entrypoint] $*"; }

# ---------------------------------------------------------------- 1. initdb ---
# A missing PG_VERSION means the volume is empty (first boot) or was never
# initialised. The existing volume already has PG_VERSION=17, so this branch is
# skipped on every restart of a real deployment.
#
# The upstream postgres image ships `gosu` (not `su-exec`) and drops privileges
# with it, so the same helper is used here to run every database command as the
# postgres user regardless of whether the container was started as root.
as_postgres() {
  if [ "$(id -u)" = "0" ]; then
    gosu 70:70 "$@"
  else
    "$@"
  fi
}

if [ ! -s "$DATADIR/PG_VERSION" ]; then
  log "empty data directory, running initdb"
  mkdir -p "$DATADIR"
  chown 70:70 "$DATADIR"
  chmod 700 "$DATADIR"
  as_postgres initdb -D "$DATADIR" -U "$APP_USER" \
    --auth-local=trust --auth-host=scram-sha-256
else
  log "existing cluster found (PG_VERSION=$(cat "$DATADIR/PG_VERSION"))"
fi

# ------------------------------------------------------------- 2. postgres ----
# Listen on the loopback plus the container interface; the port is published by
# compose, never exposed outside the host.
log "starting postgres"
as_postgres postgres -D "$DATADIR" \
  -c listen_addresses='127.0.0.1,0.0.0.0' \
  -c port=5432 \
  -c logging_collector=off &
PG_PID=$!

# If PostgreSQL dies the container must die too, otherwise the health check
# would keep reporting a live-but-broken server.
trap 'log "shutting down"; kill -TERM "$PG_PID" 2>/dev/null || true; exit 0' TERM INT

log "waiting for postgres"
# `pg_isready` returns 0/1/2; only 0 means accepting connections. `-d postgres`
# matters: without it pg_isready defaults to a database named after the user,
# which does not exist yet on a fresh cluster and prints a misleading FATAL.
i=0
until pg_isready -h 127.0.0.1 -p 5432 -U "$APP_USER" -d postgres -q; do
  i=$((i + 1))
  if [ "$i" -gt 120 ]; then
    log "postgres did not become ready"
    exit 1
  fi
  # A crashed postmaster leaves pg_isready looping forever; detect it early.
  if ! kill -0 "$PG_PID" 2>/dev/null; then
    log "postgres exited during startup"
    exit 1
  fi
  sleep 1
done
log "postgres ready"

# ------------------------------------------------------- 3. role + database ---
# The application connects as a non-superuser role; migrations are applied by the
# same role, so it must own the schemas or at least be able to create objects.
log "ensuring role $RUN_AS and database $APP_DB"
psql -h 127.0.0.1 -p 5432 -U "$APP_USER" -d postgres -v ON_ERROR_STOP=1 -q <<SQL
DO \$\$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '$RUN_AS') THEN
    CREATE ROLE "$RUN_AS" LOGIN PASSWORD '$RUN_AS_PASSWORD';
  ELSE
    ALTER ROLE "$RUN_AS" LOGIN PASSWORD '$RUN_AS_PASSWORD';
  END IF;
END
\$\$;
SQL

# CREATE DATABASE cannot run inside a transaction block, so it is guarded by a
# separate existence check instead of a DO block.
if [ "$(psql -h 127.0.0.1 -p 5432 -U "$APP_USER" -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname='$APP_DB'")" != "1" ]; then
  log "creating database $APP_DB"
  psql -h 127.0.0.1 -p 5432 -U "$APP_USER" -d postgres -v ON_ERROR_STOP=1 -q \
    -c "CREATE DATABASE \"$APP_DB\" OWNER \"$APP_USER\""
fi

# The app role needs to be able to create the domain/messaging schemas on a fresh
# database, and to read/write everything on an existing one.
psql -h 127.0.0.1 -p 5432 -U "$APP_USER" -d "$APP_DB" -v ON_ERROR_STOP=1 -q <<SQL
GRANT CONNECT ON DATABASE "$APP_DB" TO "$RUN_AS";
GRANT USAGE, CREATE ON SCHEMA public TO "$RUN_AS";
SQL

# ------------------------------------------------------------ 4. migrations ---
# The compiled server deliberately does not migrate on boot, so the container
# applies them here before the server is allowed to take traffic. Both this step
# and the server read the same DATABASE_URL.
DATABASE_URL="postgresql://$RUN_AS:$RUN_AS_PASSWORD@127.0.0.1:5432/$APP_DB"
export DATABASE_URL

log "applying migrations"
node /work/migrate.mjs

# --------------------------------------------------------------- 5. server ----
# `exec` replaces this shell, so the Node process inherits the signal handling
# that runtime.ts expects for a graceful shutdown.
log "starting server on port $PORT"
exec node /work/server/dist/server/src/bootstrap/main.js
