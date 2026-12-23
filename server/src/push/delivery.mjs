import { randomUUID } from "node:crypto";
import { setTimeout as sleep } from "node:timers/promises";

// Failure classes never include tokens or raw provider errors.
export class PushError extends Error {
  constructor(kind, message, retryAfterMs = 0) {
    super(message);
    this.name = "PushError";
    this.kind = kind;
    this.retryAfterMs = retryAfterMs;
  }
}

export const MAX_PUSH_ATTEMPTS = 2;
const MAX_RETRY_DELAY_MS = 1000;

function retryAfterHint(headers) {
  const value = headers?.get?.("retry-after");
  if (!value) return 0;
  const seconds = Number(value);
  if (Number.isFinite(seconds)) return Math.max(0, seconds * 1000);
  const at = Date.parse(value);
  return Number.isFinite(at) ? Math.max(0, at - Date.now()) : 0;
}

function errorCode(payload) {
  const details = payload?.error?.details;
  const match = Array.isArray(details)
    ? details.find((d) => d && d.errorCode)
    : null;
  return match?.errorCode ?? payload?.error?.status;
}

function classifyFailure(status, code, retryAfterMs) {
  // FCM v1 reports a dead device token as UNREGISTERED, and commonly as
  // INVALID_ARGUMENT when the token is malformed or was issued for another project.
  // Both mean "this token will never work again", so the device row must be dropped
  // instead of being retried as a permanent failure forever.
  if (code === "UNREGISTERED" || code === "INVALID_ARGUMENT")
    return new PushError("unregistered", "FCM returned " + status, retryAfterMs);
  if (status === 401 || status === 403)
    return new PushError("auth", "FCM returned " + status, retryAfterMs);
  if (status === 429 || status >= 500)
    return new PushError("retryable", "FCM returned " + status,
      Math.max(retryAfterMs, status === 429 ? 60000 : 1000));
  return new PushError("permanent", "FCM returned " + status, retryAfterMs);
}

// getAccessToken supplies a short-lived OAuth token with Firebase Messaging scope.
export function firebaseSender(projectId, getAccessToken, { http = fetch, timeoutMs = 10000 } = {}) {
  return async (token, data) => {
    const signal = AbortSignal.timeout(timeoutMs);
    let accessToken;
    try {
      accessToken = await Promise.race([
        Promise.resolve().then(getAccessToken),
        new Promise((_, reject) => signal.addEventListener('abort', () => reject(new Error('FCM authorization timed out')), { once: true })),
      ]);
    } catch (error) {
      if (error instanceof PushError) throw error;
      throw new PushError("auth", signal.aborted ? "FCM authorization timed out" : "FCM authorization failed");
    }
    if (typeof accessToken !== 'string' || !accessToken.trim())
      throw new PushError("auth", "FCM authorization unavailable");
    let result;
    try {
      result = await http(
        "https://fcm.googleapis.com/v1/projects/" +
          encodeURIComponent(projectId) +
          "/messages:send",
        {
          method: "POST",
          headers: {
            Authorization: "Bearer " + accessToken,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ message: { token, data,
            ...(data.type === "call.incoming" || data.type === "call.ended" || data.type === "group.ended" || data.groupMode
              ? { android: { priority: "HIGH", ttl: "45s" } }
              : data.type === "message" ? { android: { priority: "HIGH", ttl: "86400s" } } : {}),
          } }),
          signal,
        },
      );
    } catch (error) {
      if (error instanceof PushError) throw error;
      throw new PushError("retryable", signal.aborted ? "FCM request timed out" : "FCM network failure");
    }
    if (!result.ok) {
      let payload = null;
      try {
        payload = await result.json();
      } catch {
        payload = null;
      }
      throw classifyFailure(result.status, errorCode(payload), retryAfterHint(result.headers));
    }
  };
}

const LEASE_INTERVAL = "30 seconds";
const RETENTION_INTERVAL = "1 day";

// Transactional message push. The HTTP write path only enqueues a durable job
// inside the same DB transaction; a worker claims, fans out and retries later.
export function pushService({
  tx,
  access,
  sessionLive,
  devicesMuted,
  conversationUsers,
  send,
  clock = () => Date.now(),
}) {
  async function deliver(u, data, chat) {
    const devices = await tx(
      async (t) =>
        (
          await t.query(
            "SELECT * FROM messaging.device_tokens WHERE user_id=$1",
            [u],
          )
        ).rows,
    );
    let failed = 0;
    for (const d of devices) {
      if (!(await sessionLive({ userId: u, sessionId: d.session_id })))
        continue;
      if (chat && (!d.enabled || (await devicesMuted(u, data.conversationId))))
        continue;
      try {
        await access.authorize(u, data.conversationId, "READ");
      } catch {
        continue;
      }
      const outcome = await sendToDevice(d, data);
      // One device's failure must never skip the remaining devices or recipients, so the
      // error is counted and logged here instead of aborting the loop.
      if (!outcome.ok && outcome.kind !== "unregistered") {
        failed += 1;
        console.error({ code: "PUSH_DELIVERY_FAILED", kind: outcome.kind });
      }
    }
    return { failed };
  }

  // Invalidate only the exact device row that reported the token invalid.
  async function dropDevice(device) {
    try {
      await tx(async (t) =>
        t.query(
          "DELETE FROM messaging.device_tokens WHERE installation_id=$1 AND token=$2",
          [device.installation_id, device.token],
        ),
      );
    } catch {
      // Cleanup is best-effort; leave the row for the next registration.
    }
  }

  // Returns the outcome instead of swallowing it: the legacy path must not report a
  // device as delivered when the provider rejected its token.
  async function sendToDevice(device, data) {
    for (let attempt = 1; ; attempt++) {
      try {
        await send(device.token, data);
        return { ok: true };
      } catch (error) {
        const kind = error?.pushKind ?? error?.kind;
        if (kind === "unregistered") {
          await dropDevice(device);
          return { ok: false, kind: "unregistered" };
        }
        if (kind === "retryable" && attempt < MAX_PUSH_ATTEMPTS) {
          const requested = typeof error?.retryAfterMs === "number" ? error.retryAfterMs : 0;
          const delay = Math.max(requested, 1000 * 2 ** (attempt - 1));
          // Long provider backoffs require a durable worker; never retry before Retry-After.
          if (delay > MAX_RETRY_DELAY_MS) {
            console.error({ code: "PUSH_RETRY_REQUIRED" });
            return { ok: false, kind: "retryable" };
          }
          await sleep(delay);
          continue;
        }
        console.error({ code: "PUSH_DELIVERY_FAILED" });
        return { ok: false, kind: kind ?? "permanent" };
      }
    }
  }

  const messagePayload = (c, senderId, messageId, eventId) => ({
    version: "1",
    type: "message",
    eventId,
    messageId,
    conversationId: c,
    senderId,
  });

  // Enqueue one durable job per recipient inside the caller's transaction.
  // Idempotent (UNIQUE(message_id, recipient_id)); a rolled-back write leaves no job.
  async function enqueue(t, c, senderId, messageId, groupMode = null) {
    for (const receiver of await conversationUsers(c)) {
      if (receiver === senderId) continue;
      const eventId = randomUUID();
      await t.query(
        `INSERT INTO messaging.push_outbox(id,event_id,conversation_id,message_id,recipient_id,payload)
         VALUES($1,$2,$3,$4,$5,$6::jsonb) ON CONFLICT(message_id,recipient_id) DO NOTHING`,
        [randomUUID(), eventId, c, messageId, receiver,
          JSON.stringify(groupMode?.ended
            ? {version:"1",type:"group.ended",conversationId:c,roomId:groupMode.ended,eventId}
            : { ...messagePayload(c, senderId, messageId, eventId), ...(groupMode ? { groupMode } : {}) })],
      );
    }
  }

  async function claim(batch) {
    const { rows } = await tx((t) =>
      t.query(
        `UPDATE messaging.push_outbox o
           SET attempt=o.attempt+1,
               lease_until=now()+interval '${LEASE_INTERVAL}',
               updated_at=now()
         WHERE o.id IN (
           SELECT id FROM messaging.push_outbox
            WHERE status='pending'
              AND next_attempt_at<=now()
              AND (lease_until IS NULL OR lease_until<now())
            ORDER BY next_attempt_at
            LIMIT $1
            FOR UPDATE SKIP LOCKED)
         RETURNING o.*`,
        [batch],
      ),
    );
    return rows;
  }

  // Provider network happens outside any DB transaction. Progress per installation
  // is persisted so a device that already succeeded is never resent because a peer
  // device failed; fresh session/mute/access is rechecked on every attempt.
  async function processJob(job) {
    const data =
      typeof job.payload === "string" ? JSON.parse(job.payload) : job.payload;
    // Do not ring for a queued invitation that is already stale.
    if (data.groupMode && Date.now() - new Date(job.created_at).getTime() > 45000) delete data.groupMode;
    const delivered = new Set(job.delivered_targets ?? []);
    let retry = false;
    let retryAfter = 0;
    let devices = [];
    try {
      devices = (
        await tx((t) =>
          t.query(
            "SELECT * FROM messaging.device_tokens WHERE user_id=$1",
            [job.recipient_id],
          ),
        )
      ).rows;
    } catch {
      // A transient database failure is not a successful delivery to zero devices.
      retry = true;
    }
    for (const d of devices) {
      if (delivered.has(d.installation_id)) continue;
      if (!d.enabled) continue;
      if (!(await sessionLive({ userId: job.recipient_id, sessionId: d.session_id })))
        continue;
      if (await devicesMuted(job.recipient_id, job.conversation_id)) continue;
      try {
        await access.authorize(job.recipient_id, job.conversation_id, "READ");
      } catch (error) {
        if (!error?.status || error.status >= 500) retry = true;
        continue;
      }
      try {
        await send(d.token, data);
        delivered.add(d.installation_id);
      } catch (error) {
        const kind = error?.pushKind ?? error?.kind;
        if (kind === "unregistered") {
          await dropDevice(d);
          delivered.add(d.installation_id);
        } else if (kind === "retryable") {
          retry = true;
          if (typeof error?.retryAfterMs === "number")
            retryAfter = Math.max(retryAfter, error.retryAfterMs);
        } else {
          // auth/permanent failures are not retried for this device.
          delivered.add(d.installation_id);
        }
      }
    }
    const targets = [...delivered];
    await tx(async (t) => {
      if (!retry) {
        await t.query(
          "UPDATE messaging.push_outbox SET status='delivered', delivered_targets=$2, lease_until=NULL, updated_at=now() WHERE id=$1 AND status='pending'",
          [job.id, targets],
        );
        return;
      }
      const expired = new Date(job.expires_at).getTime() <= clock();
      const exhausted = job.attempt >= job.max_attempts;
      if (expired || exhausted) {
        await t.query(
          "UPDATE messaging.push_outbox SET status='dead', last_error=$2, delivered_targets=$3, lease_until=NULL, updated_at=now() WHERE id=$1 AND status='pending'",
          [job.id, expired ? "EXPIRED" : "RETRY_EXHAUSTED", targets],
        );
        return;
      }
      const backoff = Math.max(
        retryAfter,
        1000 * 2 ** Math.min(job.attempt, 5),
      );
      const delayMs = backoff + Math.floor(Math.random() * 250);
      await t.query(
        "UPDATE messaging.push_outbox SET next_attempt_at=now()+($2::text||' milliseconds')::interval, delivered_targets=$3, lease_until=NULL, last_error='RETRY', updated_at=now() WHERE id=$1 AND status='pending'",
        [job.id, String(delayMs), targets],
      );
    });
  }

  // One worker pass: expire stale jobs, bound delivered/dead retention, then
  // atomically claim and process a bounded batch. Returns jobs processed.
  async function processDue({ batch = 20 } = {}) {
    await tx(async (t) => {
      await t.query(
        "UPDATE messaging.push_outbox SET status='dead', last_error='EXPIRED', lease_until=NULL, updated_at=now() WHERE status='pending' AND expires_at<now()",
      );
      await t.query(
        `DELETE FROM messaging.push_outbox WHERE status IN ('delivered','dead') AND updated_at<now()-interval '${RETENTION_INTERVAL}'`,
      );
    });
    const jobs = await claim(batch);
    for (const job of jobs) {
      try {
        await processJob(job);
      } catch {
        // Leave the lease to expire so a later pass reclaims the job.
      }
    }
    return jobs.length;
  }

  return {
    async message(c, senderId, messageId) {
      const data = messagePayload(c, senderId, messageId, randomUUID());
      for (const u of await conversationUsers(c))
        if (u !== senderId) await deliver(u, data, true);
    },
    async call(userId, type, callId, conversationId) {
      if (!["call.incoming", "call.ended"].includes(type))
        throw new TypeError("Invalid call push");
      await deliver(
        userId,
        { version: "1", type, eventId: randomUUID(), callId, conversationId },
        false,
      );
    },
    enqueue,
    processDue,
  };
}

// Minimal in-process worker; no external queue or dependency. Start on server
// ready, stop and drain the bounded in-flight pass on preClose.
export function createPushOutboxWorker(
  push,
  { intervalMs = 1000, batch = 20, onError = () => {} } = {},
) {
  let timer;
  let inFlight = null;
  let stopped = false;
  const run = () => {
    if (inFlight) return inFlight;
    inFlight = push
      .processDue({ batch })
      .catch(onError)
      .finally(() => {
        inFlight = null;
      });
    return inFlight;
  };
  return {
    start() {
      if (stopped || timer) return;
      timer = setInterval(run, intervalMs);
      if (typeof timer.unref === "function") timer.unref();
      void run();
    },
    async drain() {
      let total = 0;
      for (let pass = 0; pass < 100; pass++) {
        const processed = await push.processDue({ batch });
        total += processed;
        if (!processed) break;
      }
      return total;
    },
    async stop() {
      stopped = true;
      if (timer) clearInterval(timer);
      timer = undefined;
      if (inFlight) {
        try {
          await inFlight;
        } catch {
          // Errors are reported through onError.
        }
      }
    },
  };
}