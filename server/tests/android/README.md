# Android backend acceptance

Run from `server/` after `npm run deps:ci`. Requires Node 24, OpenSSL on PATH,
the configured Android SDK/JDK, and a running disposable emulator. Set
`ANDROID_SERIAL` to its adb serial and `TEST_DATABASE_URL` to a PostgreSQL admin
connection targeting `messaging_test` or `messaging_server_test`. Keep credentials
outside the repository. The shared database harness creates, migrates and drops
only its own UUID-named database; it never resets the named base database.

- `npm run test:android:session` checks identity/session HTTP adapters.
- `npm run test:android:chat` checks the production `ChatSession` graph with two
  synthetic accounts, text and file send/receive, two logical surfaces (one via
  contracts `RealtimeClient`), reconnect catch-up, logout and account replacement.

Both commands launch N1 + N2 on a temporary internal port, generate a one-day
localhost TLS certificate, and reverse emulator port 31443. An existing reverse
mapping or unavailable prerequisites fails the run. The certificate is trusted
only in the test process; hostname verification stays enabled. No provider keys,
real accounts or notifications are used. Live tests are excluded from ordinary
offline instrumentation by annotation; use these commands to opt in.

The chat proxy uses Socket.IO polling over HTTPS and temporarily rejects only
Socket.IO traffic while HTTP message sends continue. Both sockets must disconnect
and reconnect, and the receiver must recover the missed message exactly once.
Required backend HTTP counts also reject empty test selections. Reports are in
`android/feature/chat/build/reports/androidTests/connected/debug/` and XML under
`android/feature/chat/build/outputs/androidTest-results/connected/debug/`.

These are production adapter/graph acceptance tests, not launcher navigation or
main APK UI smoke tests. Application bootstrap, shared bubble/full-screen hosts,
FCM and WebSocket transport acceptance are separate checks.

## Main APK journey

`npm run test:android:main` uses the same prerequisites and isolated database/TLS
harness. It builds the main APK with `-PappApiBaseUrl=https://localhost:31443/api/v1/`
and uses the manifest `ProductionApplication` and standard instrumentation runner.
On the explicitly selected disposable emulator, it installs the main and test APK,
clears only this app's data, then drives launcher/login/list/chat/back/profile/People/
settings/logout/relogin. It next saves the encrypted synthetic session, terminates
the OS process, and verifies a new process restores the same session and authenticates
to the backend without another login. A final phase drops one login connection,
checks the offline error and retry affordance, restores the test proxy and retries.
Successful backend HTTP counts and per-phase instrumentation reports reject empty
test selections. Phase reports are under `app/build/reports/live-main/`.

The ephemeral certificate is trusted only inside that instrumentation process;
platform hostname verification stays enabled. The opt-in `LiveMainOnly` annotation
excludes this test from normal offline instrumentation. The harness clears app data
on its selected disposable emulator before and after phases. It sends no real push
notifications and does not verify FCM or TURN.


The main journey also receives a message from a synthetic peer through the real
session-owned realtime connection, then loses Socket.IO polling for five seconds
while the peer sends another message. The visible chat must recover that message.
The local TLS proxy exercises HTTPS polling; WebSocket upgrade is not certified.
CI runs this harness in `android-main-apk` on PR merge commits, merge groups and
main pushes. `android-required` and `backend-required` fail if an essential job
fails, is cancelled or is skipped. Repository protection should require these two
checks plus `contracts`; changing protection settings is separate from editing
workflows. Local actionlint/script tests are not a GitHub Actions run.
