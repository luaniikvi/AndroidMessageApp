# Backend checks

Use Node 24.x. From `server/`, run `npm run deps:ci` to install the root
and messaging lockfiles without changing dependency versions. These are two
packages, not an npm workspace. Alternatively run `npm ci` followed by
`npm ci --prefix src/messaging`.

`npm run check:backend` is the aggregate backend gate. It runs both groups below
and stops on the first failure. PostgreSQL is required for the complete gate.

| Command (in `server/`) | Coverage / requirements |
| --- | --- |
| `npm test` or `npm run check:offline` | Root lint/typecheck, messaging port typecheck, all contracts, runner regression, domain unit tests, runtime lifecycle, messaging HTTP/realtime tests using in-process PGlite, runtime build. No external database or provider. |
| `npm run check:postgres` | N1 integration with successful HTTP provider coverage, migration/upgrade tests, messaging on real temporary PostgreSQL, integrated N1+N2 HTTP/Socket.IO, staged runtime artifact. |
| `npm run test:domain` | Domain unit tests. |
| `npm run test:runtime` | Offline startup/shutdown lifecycle tests. |
| `npm run test:scripts` | Test selection, failure propagation and DB mode regression. |
| `npm run test:messaging` | Delegates to messaging `npm test`; explicitly uses PGlite. |
| `npm run test:messaging:postgres` | Delegates to messaging `npm run test:postgres`; starts embedded PostgreSQL on a temporary local port and removes its database on close. Requires the installed platform binary and a host that can run PostgreSQL. |
| `npm run test:integration` | N1 domain PostgreSQL integration without the provider coverage gate. |
| `npm run test:smoke:n1` | Same integration tests plus successful HTTP provider coverage gate (N2 ports are fakes). |
| `npm run test:migrations` | Empty DB, upgrade, checksum and data preservation; requires Git base ref (default `origin/main`, override `MIGRATION_BASE_REF`). |
| `npm run test:server` or `npm run test:smoke` | All server tests: real integrated N1+N2 PostgreSQL HTTP/Socket.IO, staged runtime artifact and lifecycle. Build first. |
| `npm run test:artifact` | Builds and checks staged runtime-only artifact; installs production dependencies in a temporary directory (registry access or npm cache needed). |
| `npm run test:docker` | Additional opt-in image smoke; build the image as described in RUNTIME.md first. Requires Docker and test PostgreSQL reachable from Docker. |
| `npm run contracts:check` | Delegates to messaging; validates common/domain/messaging schemas, examples and fixtures. |
| `npm run contracts:mock` | Starts the messaging fixture demo server (default port 3102); stop with Ctrl+C. Uses fixture tokens, never production auth. |

Before PostgreSQL checks, set `TEST_DATABASE_URL` in the process environment to
an isolated test PostgreSQL admin database named `chianv_n1_test` or
`chianv_server_test`. The harness rejects other database names, creates a distinct
database for each test and drops only that generated database. The role needs
CREATE DATABASE permission. Never use the application's local env file or its
development database for these checks. Messaging's PostgreSQL tests instead
start their own embedded instance and do not read `TEST_DATABASE_URL`.

Root messaging/contracts commands delegate to `src/messaging/package.json` so
both entrypoints select the same source and suite. Both test runners reject
an empty selection or any unmatched pattern and propagate failing tests.
`test:smoke` intentionally selects the integrated suite: there is no separate
messaging `smoke.test.ts` file. Offline messaging ignores inherited
`N2_TEST_POSTGRES`; select `test:postgres` explicitly in CI or locally.

These checks do not establish Android APK behavior or real push/email delivery.
