# Push provider contract

Backend provider and main Android receiver use the shared session/access boundaries described below.

## Configuration

`PUSH_PROVIDER=disabled` is the default. It loads no provider and makes no FCM requests. Sending rejects with `503 SERVICE_UNAVAILABLE`; startup logs the mode only. This is not successful notification delivery.

`PUSH_PROVIDER=fcm` requires nonblank `FCM_PROJECT_ID` and `FCM_TOKEN_PROVIDER_MODULE`. Partial, unknown, or disabled-with-FCM configuration fails startup. N1-only mode does not load a push provider.

`FCM_TOKEN_PROVIDER_MODULE` is a deployment-controlled ES module specifier. Prefer an absolute `file:///.../provider.mjs` URL mounted separately from the artifact. It must export `async createAccessTokenProvider()` returning `async () => string`. The returned function obtains a current short-lived OAuth access token with `https://www.googleapis.com/auth/firebase.messaging` scope and send permission for the target project. It runs per delivery; the provider owns caching, refresh and credential acquisition through deployment identity/credential storage. Never commit credentials, keys or tokens.

The implementation reuses `firebaseSender` and `IntegratedOptions.sendPush`, without new dependencies. Missing modules/exports or invalid factory results fail startup with a generic error. Token acquisition and HTTP share a 10-second budget. Empty token results, authorization/network errors, HTTP non-2xx and timeouts reject with generic `503 SERVICE_UNAVAILABLE`. Response bodies and credentials are not logged.

Delivery isolates provider failures per device so later devices and recipients are still attempted. A confirmed FCM `UNREGISTERED` response removes only the matching installation/token row; a bare 404 does not prove that a token is invalid. Auth/permanent errors are not retried. Transient errors allow at most two inline attempts, only when the provider delay fits a one-second inline wait. Longer `Retry-After` values and the quota minimum are never shortened: delivery logs `PUSH_RETRY_REQUIRED` and stops that device's attempt. See [FCM error guidance](https://firebase.google.com/docs/cloud-messaging/error-codes).

## Durable message outbox (PUSH09/RLY14)

Message push is durable. `POST /conversations/{id}/messages` inserts one `messaging.push_outbox` row per recipient inside the same DB transaction as the message row (`M_0004_push_outbox`), so a rolled-back write leaves no job and a committed message always has its job. The HTTP path never calls the provider: it returns as soon as the write commits, so group fan-out and slow providers do not delay the request.

An in-process worker (no external queue or dependency) starts on Fastify `ready`, polls the outbox, and on `preClose` stops and drains the bounded in-flight pass. Each pass expires overdue jobs, prunes delivered/dead rows after a bounded retention window, then claims a bounded batch atomically with PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED` under a 30-second lease. A process death leaves the lease to expire so a later pass reclaims the job (bounded by `attempt` and `expires_at`).

Each attempt resolves the recipient's devices fresh and rechecks session liveness, conversation membership/access and mute before sending; provider network runs outside any DB transaction. Per-installation progress (`delivered_targets`) is persisted, so a device that already succeeded is never resent because another device failed. A confirmed `UNREGISTERED` response deletes only the matching installation/token row. Auth/permanent failures skip that device; retryable failures (honoring `Retry-After`, including the 60-second 429 minimum) are rescheduled with backoff and jitter. Exhausted or expired jobs become `dead` with a fixed sanitized code (`RETRY_EXHAUSTED`/`EXPIRED`); raw provider details are never logged or stored.

Call push (`call.incoming`, `call.ended`) remains an explicit gap: it still uses the inline after-commit delivery path described below, including fixed failure codes and at most two inline attempts. The message outbox requires the `M_0004_push_outbox` migration; existing M_0001â€“M_0003 files are unchanged.

## Existing Android contract

Register the FCM device token through authenticated `PUT /api/v1/devices/{installationId}` with `platform: "ANDROID"`, `pushToken` and `notificationsEnabled`. This is a registration token, not the server OAuth token. Existing session/access/mute checks apply; chat respects device enable/mute preferences, calls follow existing call rules.

FCM HTTP v1 uses `{ message: { token, data } }`, with string-valued data:

| Type | Data keys |
| --- | --- |
| `message` | `version="1"`, `type`, `eventId`, `messageId`, `conversationId`, `senderId` |
| `call.incoming`, `call.ended` | `version="1"`, `type`, `eventId`, `callId`, `conversationId` |

The production receiver registers refreshed tokens for the active session, invalidates stale callbacks on account changes and requests unregister on logout. It deduplicates `eventId`, validates version/type/IDs and fetches authorized conversation/call state before routing. Delivery order and exactly-once behavior are not guaranteed. See the Android receiver section for configuration and offline logout limits.

## Tests

From `server/`, after installing both packages:

```powershell
node scripts/run-tests.mjs 'tests/server/parallel-remaining*.test.ts'
node scripts/run-tests.mjs 'tests/push/*.unit.test.ts'
```

The unit tests cover config/loading, authorization/HTTP/network errors and timeouts. `tests/messaging/durable-push.test.mjs` covers transactional rollback, process-restart delivery, per-device isolation, lease recovery, retry exhaustion/expiry, revoked recipients and provider-decoupled enqueue on PGlite and isolated PostgreSQL. The PostgreSQL case uses production composition and a stub HTTP boundary for the existing call payload; it requires guarded `TEST_DATABASE_URL` from [CHECKS.md](CHECKS.md). The unit file is included in `test:runtime`. No test sends real FCM traffic or certifies Android notifications.

## Android receiver

The main APK uses `ProductionMessagingService` for data messages and token rotation.
The Firebase Messaging SDK is required for this provider boundary. Google Services
JSON and real credentials are not included. Builds default to `appPushProvider=disabled`.
Enable with `appPushProvider=fcm` and all four Gradle properties:
`appFcmApplicationId`, `appFcmApiKey`, `appFcmProjectId`, `appFcmSenderId`.
Partial or ambiguous configuration fails Gradle configuration. Supply values outside
the repository; never pass service-account private keys to an APK.

`ProductionApplication.pushState()` and the sanitized startup log distinguish disabled,
configured and unavailable. Configured means the SDK initialized, not proven delivery.
Token retrieval/rotation reuses the current SessionStore and DeviceCoordinator;
registration writes are serialized, account changes invalidate acknowledgements, and
logout requests unregister before clearing the shared session. Offline logout cannot
guarantee server-side revocation until connectivity returns; receiver dispatch still
requires a current session and server authorization. Notification permission/preferences
are sent when registering and refreshed from device settings.

Messages pass conversation authorization, mute, visibility and NotificationPolicy.
Call payloads pass the existing VerifiedIncomingCalls fresh repository checks before
notifications. A cold-start receiver waits for production session restoration.
FCM auto-init and analytics collection default off; explicit enabled composition obtains
tokens. Live FCM delivery is NOT_RUN without provider credentials and an enrolled device.
