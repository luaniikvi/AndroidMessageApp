# Isolated local baseline — 12 December 2026

This is a local baseline before the parallel fixes, not release acceptance or completion of the project checklist. Source HEAD was `0879328f8a58fe50ab71913617b5d13ca964e285` on `integration`, with the owner's existing uncommitted documentation/configuration changes preserved. Changes made by the parallel workers after these builds require new checks.

## Executed checks

| Check | Actual result |
| --- | --- |
| `npm --prefix server run check:offline` | PASS: lint, TypeScript, contracts, script/domain/runtime/messaging tests and runtime packaging. |
| `npm --prefix server run check:postgres` | PASS against a newly created, isolated PostgreSQL 17 container. The harness creates temporary databases and drops only those databases. Includes provider/API coverage, migrations, PostgreSQL messaging tests, build and 15 server tests. |
| Android debug unit tests | PASS: network 57, realtime 13, identity 6, device 8, chat 208, app 62; total 354, zero failures/errors. The calls module had no unit-test results; this does not prove media or relay behavior. |
| `npm --prefix server run test:android:main` | PASS on a newly created, isolated API 37 AVD (`emulator-5580`): launcher login/chat/identity/settings/relogin; persist session; actual process stop and session restore without login; connection failure and explicit retry. |

Android unit-test invocation (JDK from Android Studio):

```powershell
.\gradlew.bat :foundation:network:testDebugUnitTest :feature:identity:testDebugUnitTest :feature:device:testDebugUnitTest :foundation:realtime:testDebugUnitTest :feature:chat:testDebugUnitTest :feature:calls:testDebugUnitTest :app:testDebugUnitTest --max-workers=2 --console=plain
```

For database checks, set `TEST_DATABASE_URL` to an isolated admin database named `messaging_server_test` or `messaging_test`; the test account needs permission to create temporary databases. Never point these commands at the deployment database. For the Android harness, select a disposable AVD with `ANDROID_SERIAL`, provide the Android SDK/JDK and OpenSSL in the process environment. The harness installs the main APK, clears its test app data, creates test accounts in its temporary database, and uses a localhost HTTPS test endpoint with a test certificate.

The harness APK SHA-256 was `6A592044BFD5801A7B711BEBCDF9508626B3DDCD050A16723E16AAB05236F19D`. This is a debug test artifact with a localhost override, not an APK to distribute. Rebuild the production endpoint after running the harness. Runtime logs are local under `.git/codex-orchestrator/`; these are not durable release evidence and contain no credentials intentionally exported by this report.

## Deployment check and remaining acceptance

Read-only HTTPS checks with normal TLS validation returned **502** for `https://luaniikvi.online/health`, `/ready`, and `/api/v1/me`. Local `127.0.0.1:3101` was not serving either health endpoint. No deployment credentials were available, and the live database/tunnel configuration was not changed. Earlier audit results in the project checklist must not be treated as current service availability.

The owner authorized creating test resources. A local test signing key and disposable PostgreSQL/AVD resources were created outside tracked source. These do not supply real Firebase credentials, email delivery, public TURN relay, production signing custody, off-host backups, two physical phones on separate networks, or the required soak/load durations. Those checks remain open. No project checklist item was marked complete by this baseline.
