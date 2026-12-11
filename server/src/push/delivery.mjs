import { randomUUID } from "node:crypto";
// getAccessToken supplies a short-lived OAuth token with Firebase Messaging scope.
export function firebaseSender(projectId, getAccessToken, { http = fetch, timeoutMs = 10000 } = {}) {
  return async (token, data) => {
    const signal = AbortSignal.timeout(timeoutMs);
    const accessToken = await Promise.race([
      Promise.resolve().then(getAccessToken),
      new Promise((_, reject) => signal.addEventListener('abort', () => reject(new Error('FCM authorization timed out')), { once: true })),
    ]);
    if (typeof accessToken !== 'string' || !accessToken.trim()) throw new Error('FCM authorization unavailable');
    const result = await http(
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
    if (!result.ok) throw new Error("FCM returned " + result.status);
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
      await send(d.token, data);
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
