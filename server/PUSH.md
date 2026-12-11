# Push provider contract

Checked from base `40076fd91151dfbf89b890c20fc63d5b018cf974` plus this lane's provider change. Android wiring remains primary-owned.

## Configuration

`PUSH_PROVIDER=disabled` is the default. It loads no provider and makes no FCM requests. Sending rejects with `503 SERVICE_UNAVAILABLE`; startup logs the mode only. This is not successful notification delivery.

`PUSH_PROVIDER=fcm` requires nonblank `FCM_PROJECT_ID` and `FCM_TOKEN_PROVIDER_MODULE`. Partial, unknown, or disabled-with-FCM configuration fails startup. N1-only mode does not load a push provider.

`FCM_TOKEN_PROVIDER_MODULE` is a deployment-controlled ES module specifier. Prefer an absolute `file:///.../provider.mjs` URL mounted separately from the artifact. It must export `async createAccessTokenProvider()` returning `async () => string`. The returned function obtains a current short-lived OAuth access token with `https://www.googleapis.com/auth/firebase.messaging` scope and send permission for the target project. It runs per delivery; the provider owns caching, refresh and credential acquisition through deployment identity/credential storage. Never commit credentials, keys or tokens.

The implementation reuses `firebaseSender` and `IntegratedOptions.sendPush`, without new dependencies. Missing modules/exports or invalid factory results fail startup with a generic error. Token acquisition and HTTP share a 10-second budget. Empty token results, authorization/network errors, HTTP non-2xx and timeouts reject with generic `503 SERVICE_UNAVAILABLE`. Response bodies and credentials are not logged. No automatic retry or invalid-device pruning is added.

Push runs in the existing after-commit delivery paths. Failure cannot roll back an already committed write. Existing after-commit handling reports delivery failure; push is not a durable queue.

## Existing Android contract

Register the FCM device token through authenticated `PUT /api/v1/devices/{installationId}` with `platform: "ANDROID"`, `pushToken` and `notificationsEnabled`. This is a registration token, not the server OAuth token. Existing session/access/mute checks apply; chat respects device enable/mute preferences, calls follow existing call rules.

FCM HTTP v1 uses `{ message: { token, data } }`, with string-valued data:

| Type | Data keys |
| --- | --- |
| `message` | `version="1"`, `type`, `eventId`, `messageId`, `conversationId`, `senderId` |
| `call.incoming`, `call.ended` | `version="1"`, `type`, `eventId`, `callId`, `conversationId` |

Primary must connect the production Firebase receiver and token refresh, register refreshed tokens for the active session, revoke on logout/account changes, deduplicate `eventId`, validate version/type/IDs and route through authenticated navigation. Fetch authorized content/call state from the server. Delivery order and exactly-once behavior are not guaranteed. Permissions/channels, background behavior and main-APK receiver/navigation require primary verification.

## Tests

From `server/`, after installing both packages:

```powershell
node scripts/run-tests.mjs 'tests/server/parallel-remaining*.test.ts'
```

The unit tests cover config/loading, authorization/HTTP/network errors and timeouts. The PostgreSQL case uses production composition and a stub HTTP boundary for the existing call payload; it requires guarded `TEST_DATABASE_URL` from [CHECKS.md](CHECKS.md). The unit file is included in `test:runtime`. No test sends real FCM traffic or certifies Android notifications.
