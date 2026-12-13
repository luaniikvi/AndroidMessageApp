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
an isolated test PostgreSQL admin database named `messaging_test` or
`messaging_server_test`. The harness rejects other database names, creates a distinct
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

## Main APK acceptance

`npm run test:android:main` uses the manifest's real `ProductionApplication`,
session/network/realtime composition and standard AndroidJUnitRunner. Set the
guarded `TEST_DATABASE_URL` above and `ANDROID_SERIAL` to a disposable running
emulator. Install both Node packages, a working JDK/Android SDK and OpenSSL on
PATH. Port 31443 and its adb reverse mapping must be unused. The harness installs
the APK and clears its package data; do not use a personal device.

It creates a private migrated database and temporary HTTPS certificate/proxy,
then checks launcher login/list/chat send and peer receive, polling outage and
catch-up, profile/People/settings/logout/relogin, encrypted session persistence,
host-controlled force-stop/restore and connection failure/retry. The test trusts
only its ephemeral CA on test connections and retains hostname verification;
production TLS policy is unchanged. Proxy transport uses Socket.IO polling;
WebSocket upgrade and live FCM delivery are not covered. Cleanup removes only
its generated database, proxy, temporary TLS files and adb reverse mapping.

`npm run test:android:chat` is a focused host fixture check, and the session check
below covers adapters. Neither substitutes for main APK acceptance. Ordinary
instrumentation excludes `LiveMainOnly`; the main harness explicitly selects it.

`npm run test:android:session` is an additional opt-in Android adapter check.
Set the guarded `TEST_DATABASE_URL` described above and `ANDROID_SERIAL` to a
disposable emulator (for example `emulator-5554`). It requires the Android SDK,
JDK, installed emulator, Node dependencies and `openssl` on PATH. It migrates a
new database, starts the integrated N1+N2 backend and a temporary HTTPS proxy
on loopback port 31443, then runs `LiveSessionIntegrationTest` in the identity
module. Port 31443 and its adb reverse mapping must be unused. The SDK is found
via `ANDROID_SDK_ROOT`, `ANDROID_HOME`, or the usual Windows user SDK path.

The one-day certificate/key live only in a temporary directory; only the public
certificate reaches instrumentation. The test installs trust on its own HTTPS
connections and retains hostname verification. Production trust settings and
HTTPS policy are unchanged. The harness removes its reverse mapping, closes
servers and drops only its generated database. It fails if prerequisites are
missing, instrumentation fails, or required backend HTTP exchanges did not occur.
`LiveBackendOnly` excludes this class from ordinary offline instrumentation;
the harness explicitly selects it and enables the annotation. This tests real
identity/session/network adapters with encrypted restore, not the main APK
navigation, chat/realtime, or Firebase delivery.
