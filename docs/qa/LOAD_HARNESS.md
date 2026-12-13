# Load and recovery harness (DONE-03 / DONE-05)

`server/tests/load/harness.ts` is an isolated, executable load and data-integrity
harness for the messaging backend. It boots the real integrated Fastify +
Socket.IO server in-process and runs every read/write through the public HTTP and
socket API. Only history seeding uses SQL, and it uses the real migrated schema.

## What it does

- Creates a fresh temporary PostgreSQL database through `withTestDatabase`,
  applies every migration, and drops the database afterwards.
- Registers 10 users through `POST /api/v1/auth/register` and connects 20
  sockets (2 devices per user) to the `/v1` namespace.
- Creates 5 DIRECT conversations through the public API and one real GROUP
  conversation with all 10 members.
- Bulk-seeds 10,000 rows across the conversations (6,000 / 1,500 / 1,200 / 800 /
  500) so one conversation starts above 1,000 messages.
- Runs these correctness checks:
  - history at `limit=30` spans multiple pages with contiguous sequence order,
    and a post-load pass re-reads every message and compares it to the database
    count (no loss, no duplicates);
  - reconnect recovery: a device disconnects, the peer sends, the device
    reconnects, subscribes and finds the message through `GET .../messages`;
  - one excluded deliberate fault: a non-member send must be rejected (403/404);
  - `LOAD_RECONCILE_SENDS` logical sends are each retried once with the same
    `clientMessageId`; every logical send must return `201` then `200` with the
    same message id and exactly one row in `messaging.messages`;
  - receipt traffic must quiesce after the measured window.
- Measures, during the window:
  - real HTTP small-API latency (`GET /conversations/{id}/messages?limit=30` and
    `GET /me`) and its p95;
  - text send-to-visible latency at the foreground peer (HTTP send start until
    the peer socket receives `message.created`) and its p95;
  - HTTP 429 count, unexpected error rate, receipt event count, send count,
    message event count;
  - process CPU/RAM, socket count and database size at baseline and end.

## Run it

From `server/` with the repository's PostgreSQL test admin URL available:

```powershell
# PowerShell 5 on Windows; run from server/
$env:TEST_DATABASE_URL = (Get-Content -Raw ..\.git\codex-orchestrator\test-database.url).Trim()
node --import tsx tests/load/harness.ts
```

When `TEST_DATABASE_URL` is unset the harness reads
`.git/codex-orchestrator/test-database.url` directly; the value is never printed.
The URL must target a named `messaging_test` or `messaging_server_test` database:
`withTestDatabase` creates and drops a per-run `messaging_test_<uuid>` database.

Default measured workload is 30 minutes. A shorter run is a development smoke
and is labelled as such; a smoke result is never a 30-minute DONE-05 claim.

```powershell
# Short smoke (labelled SMOKE in output and limits)
$env:LOAD_DURATION_SECONDS='45'; $env:LOAD_RECONCILE_SENDS='100'
node --import tsx tests/load/harness.ts
```

## Environment knobs

| Variable | Default | Meaning |
| --- | --- | --- |
| `LOAD_DURATION_SECONDS` | `1800` | Measured window; below 1800 is labelled SMOKE |
| `LOAD_RECONCILE_SENDS` | `1000` (100 in smoke) | Logical idempotent sends, each retried once |
| `LOAD_SEND_INTERVAL_MS` | `3000` | Per-user text send cadence |
| `LOAD_RECEIPT_INTERVAL_MS` | `5000` | Per-user receipt cadence |
| `LOAD_READ_INTERVAL_MS` | `10000` | Small-API history read cadence |
| `LOAD_ME_INTERVAL_MS` | `20000` | `GET /me` cadence |
| `LOAD_TYPING_INTERVAL_MS` | `15000` | Socket typing cadence |
| `LOAD_HTTP_PER_IP_PER_MINUTE` | `90` (cap 100) | Client-side request budget per source IP |
| `LOAD_VERIFY_PAGINATION` | enabled | `0` skips long pagination passes (diagnostics only) |
| `TEST_DATABASE_URL` | file fallback | PostgreSQL admin URL for the temporary database |

## Rate limiting and isolation

The server applies a 100 request/IP/minute limiter, so the harness keeps valid
traffic below a conservative 90/IP/minute per source address. Each of the 10
users owns a distinct loopback source address (`127.0.0.2` through `127.0.0.11`)
used by its HTTP agent and its sockets. These are real socket source addresses;
no `X-Forwarded-For` or other proxy header is forged, and no production bypass
is used. Requests are paced before the latency clock starts, so reported
latency is server latency, not client backpressure.

Interactions are staggered per user (send, receipt, read, `/me`, typing and
connect order) to represent natural device pacing rather than a synchronized
thundering herd. The correctness phase limits its own concurrent idempotent
sends to 4.

## Pass/fail thresholds

The run fails (exit code 1) when any of these is violated:

- small-API p95 **> 2000 ms**;
- send-to-visible peer p95 **> 3000 ms**;
- measured error rate **>= 1%** (deliberate faults are excluded);
- any HTTP **429** during valid traffic;
- receipt events still arriving after the quiet window (30 s maximum);
- reconcile not exactly one row per logical send, or pagination losing or
  duplicating messages;
- reconnect recovery or the deliberate-fault check failing.

## Output

A single JSON report is printed. Important fields:

- `mode` (`MEASURED_30M` or `SMOKE`), `durationSeconds`, `thresholds`;
- `machine`, `workload`;
- `measured.httpRequests`, `measured.loadHttpRequests`, `measured.apiP95Ms`,
  `measured.peerP95Ms`, `measured.errors`,
  `measured.errorRatePct`, `measured.rateLimited429`, `measured.sends`,
  `measured.receiptEvents`, `measured.receiptPosts`, `measured.receiptQuiesced`,
  `measured.receiptQuiesceMs`, `measured.serverErrorCodes`,
  `measured.dbErrorCodes`;
- `correctness.multipageAt30`, `correctness.postLoadPagination`,
  `correctness.reconnectRecovery`, `correctness.reconcile`,
  `correctness.groupPagination`;
- `resources` (CPU/RAM/socket/db-size baseline and end, pool state);
- `failures`, `pass`.

Logs are sanitized: no tokens, emails, passwords or URLs are printed. Error taps
record only error codes and sanitized messages.

## Limits (do not over-claim)

- This is one in-process backend on one Windows machine, not two physical APK
  phones and not a 24-hour soak.
- History is seeded with SQL using the real schema; every measured read, send,
  receipt and reconnect still goes through the public API.
- Push delivery uses a no-op adapter, so provider latency and cold start are not
  part of the small-API statistics.
- Only a run with `durationSeconds >= 1800` and `mode = MEASURED_30M` can be
  quoted as the DONE-05 30-minute result. The orchestrator schedules that full
  run after sources settle; the smoke run proves the harness executes and the
  thresholds/correctness checks are wired correctly.