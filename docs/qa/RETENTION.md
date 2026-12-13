# Retention cleanup

`server/src/maintenance/retention.ts` runs a bounded, conservative cleanup sweep. It is scheduled
from `startRuntime` only after `SELECT 1` proves the database is reachable and before the HTTP
listener starts, so nothing is deleted during startup or before migrations are ready.

## Policy

| Data | Deleted when | Never deleted |
| --- | --- | --- |
| `messaging.attachments` | `used=false` and older than 24h, or any purpose older than 7d, **and** no reference exists | Any attachment referenced by `messaging.message_attachments` (including forwarded files), `domain.users.avatar_attachment_id` or `domain.conversations.avatar_attachment_id` |
| `domain.password_resets` | `used_at` set or `expires_at` past, and created more than 7d ago | Unused, unexpired rows and anything younger than 7d |
| `domain.sessions` | revoked or expired, created more than 30d ago, and no device or call reference | Sessions referenced by `messaging.device_tokens.session_id` or `domain.calls.caller_session_id`/`callee_session_id`; active sessions. Deferred rather than deleted because those references are meaningful push/call state. |

Reference checks win over age: a forward file or avatar that still points at an attachment keeps it
forever, even after the 7d window. A group avatar is a `domain.conversations` row with
`type='GROUP'`; direct-conversation avatars come from the peer user row, both checked.

## Limits and lifecycle

- Batches are `200` rows by default, ordered by `created_at, id`, `FOR UPDATE SKIP LOCKED`, bound
  parameters only, and capped at `20` batches per category per run (`8s` soft deadline).
- One sweep runs at a time: `sweep()` joins an in-flight run, and the runtime skips a tick while the
  previous timer work is pending, so runs never overlap.
- Each `DELETE` is a single statement and therefore atomic; a failing batch rolls back that batch
  while earlier committed batches stay deleted. Failures are logged as `RETENTION_SWEEP_FAILED`
  without content, and the next interval retries.
- `close()` sets a stop flag checked between batches; the runtime `preClose` hook stops the timers,
  closes the worker and drains in-flight work before database/messaging resources close. The existing
  `10s` shutdown timeout still forces exit if a drain hangs.
- No IDs, file names or message content are logged. Only aggregate counts are returned to callers.

## Deferred decisions

Session deletion for rows referenced by device tokens or calls is intentionally deferred. Those
tables have no cascade policy and deleting the session would leave dangling history or push state, so
the conservative limit is to retain them until a dedicated cascade/cleanup policy exists.

## Tests

- `server/tests/maintenance/retention.unit.test.ts`: no overlap, close-between-batches, retry after
  failure.
- `server/tests/maintenance/retention.integration.test.ts`: real isolated PostgreSQL; forward
  file/avatar/group-avatar retention, fresh upload retention, old unreferenced deletion, batch
  rollback plus recovery, password reset and session boundaries, idempotent repeat runs. Uses
  `TEST_DATABASE_URL` only through the existing isolated test helper and never touches real data.