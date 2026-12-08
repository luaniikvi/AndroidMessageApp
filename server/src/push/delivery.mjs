import { randomUUID } from "node:crypto";
// getAccessToken supplies a short-lived OAuth token with Firebase Messaging scope.
export function firebaseSender(projectId, getAccessToken) {
  return async (token, data) => {
    const result = await fetch(
      "https://fcm.googleapis.com/v1/projects/" +
        encodeURIComponent(projectId) +
        "/messages:send",
      {
        method: "POST",
        headers: {
          Authorization: "Bearer " + (await getAccessToken()),
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ message: { token, data } }),
        signal: AbortSignal.timeout(10000),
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
