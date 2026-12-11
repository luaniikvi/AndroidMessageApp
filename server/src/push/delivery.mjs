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
  if (code === "UNREGISTERED")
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
          body: JSON.stringify({ message: { token, data } }),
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
export function pushService({
  tx,
  access,
  sessionLive,
  devicesMuted,
  conversationUsers,
  send,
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
      await sendToDevice(d, data);
    }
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

  // Never throws: one device's failure must not skip subsequent devices.
  async function sendToDevice(device, data) {
    for (let attempt = 1; ; attempt++) {
      try {
        await send(device.token, data);
        return;
      } catch (error) {
        const kind = error?.pushKind ?? error?.kind;
        if (kind === "unregistered") {
          await dropDevice(device);
          return;
        }
        if (kind === "retryable" && attempt < MAX_PUSH_ATTEMPTS) {
          const requested = typeof error?.retryAfterMs === "number" ? error.retryAfterMs : 0;
          const delay = Math.max(requested, 1000 * 2 ** (attempt - 1));
          // Long provider backoffs require a durable worker; never retry before Retry-After.
          if (delay > MAX_RETRY_DELAY_MS) {
            console.error({ code: "PUSH_RETRY_REQUIRED" });
            return;
          }
          await sleep(delay);
          continue;
        }
        console.error({ code: "PUSH_DELIVERY_FAILED" });
        return;
      }
    }
  }
  return {
    async message(c, senderId, messageId) {
      const data = {
        version: "1",
        type: "message",
        eventId: randomUUID(),
        messageId,
        conversationId: c,
        senderId,
      };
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
  };
}
