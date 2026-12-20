import { validSignal } from "../messaging/signal.ts";
import { randomUUID } from "node:crypto";
export function gateway(
  io,
  { authenticate, access, callPolicy, sessionLive, signalingActivity, conversationUsers },
) {
  const ns = io.of("/v1"),
    seen = new Map(),
    until = new Map();
  const room = (c) => "chat:" + c;
  const pending = new Set();
  let closing = false;
  // Socket.IO does not await asynchronous event listeners on close. Keep their DB work
  // alive until the host can safely release its pool.
  function track(work) {
    const task = Promise.resolve().then(work);
    pending.add(task);
    task.then(() => pending.delete(task), () => {
      pending.delete(task);
      console.error({ code: "REALTIME_TASK_FAILED" });
    });
    return task;
  }
  ns.use((s, next) => track(async () => {
    try {
      const a = await authenticate(s.handshake.auth.accessToken);
      if (closing || !a || !(await sessionLive(a))) throw { code: "AUTH_REQUIRED" };
      if (closing) throw { code: "AUTH_REQUIRED" };
      s.data.actor = a;
      next();
    } catch (e) {
      next(
        Object.assign(new Error("Unauthorized"), {
          data: { code: e?.code ?? "AUTH_REQUIRED" },
        }),
      );
    }
  }));
  const pack = (type, conversationId, data) => ({
    eventId: randomUUID(),
    version: 1,
    type,
    occurredAt: new Date().toISOString(),
    conversationId,
    data,
  });
  async function allowed(fn) {
    try {
      return await fn();
    } catch {
      return false;
    }
  }
  async function presence(u) {
    return {
      userId: u,
      state: [...ns.sockets.values()].some((s) => s.data.actor.userId === u)
        ? "ONLINE"
        : "OFFLINE",
      lastSeenAt: seen.get(u) ?? null,
    };
  }
  async function visible(a, u) {
    return (await access.getActivityPolicy(a, u)).allowed
      ? presence(u)
      : { userId: u, state: "UNKNOWN", lastSeenAt: null };
  }
  async function sendPresence(u) {
    for (const s of ns.sockets.values()) {
      if (closing) return;
      const a = s.data.actor;
      if (
        (await sessionLive(a)) &&
        (await visible(a.userId, u)).state !== "UNKNOWN"
      )
        s.emit(
          "presence.changed",
          pack("presence.changed", null, { activity: await presence(u) }),
        );
    }
  }
  async function eventCandidates(e, targets) {
    const c = e.conversationId;
    if (!c) {
      if (targets) {
        const selected = new Set();
        for (const userId of targets)
          for (const id of ns.adapter.rooms.get("user:" + userId) ?? [])
            selected.add(id);
        return [...selected].map((id) => ns.sockets.get(id)).filter(Boolean);
      }
      return [...ns.sockets.values()];
    }
    const userEvents = [
      "conversation.updated",
      "poll.updated",
      "membership.changed",
      "call.invited",
      "call.updated",
    ];
    if (!userEvents.includes(e.type))
      return [...(ns.adapter.rooms.get(room(c)) ?? [])]
        .map((id) => ns.sockets.get(id))
        .filter(Boolean);

    const recipients = new Set(targets ?? (await conversationUsers(c)));
    if (e.type === "membership.changed" && e.data.action === "REMOVED")
      recipients.add(e.data.userId);
    const selected = new Set();
    for (const userId of recipients)
      for (const id of ns.adapter.rooms.get("user:" + userId) ?? [])
        selected.add(id);
    return [...selected].map((id) => ns.sockets.get(id)).filter(Boolean);
  }
  async function publish(e, targets) {
    const c = e.conversationId;
    if (e.type === "session.revoked") {
      ns.in("session:" + e.data.sessionId).emit(e.type, e);
      return;
    }
    if (e.type.startsWith("call.") && !targets?.length)
      throw new TypeError("Call lifecycle events require recipient user IDs");
    const candidates = await eventCandidates(e, targets);
    for (const s of candidates) {
      if (closing) return;
      const a = s.data.actor;
      if (!(await sessionLive(a))) {
        s.disconnect(true);
        continue;
      }
      if (targets && !targets.includes(a.userId)) continue;
      if (c) {
        const removed =
          e.type === "membership.changed" &&
          e.data.action === "REMOVED" &&
          e.data.userId === a.userId;
        if (
          !removed &&
          !(await allowed(() => access.authorize(a.userId, c, "READ")))
        )
          continue;
        if (
          ![
            "conversation.updated",
            "poll.updated",
            "membership.changed",
            "call.invited",
            "call.updated",
          ].includes(e.type) && !s.rooms.has(room(c))
        ) continue;
      }
      s.emit(e.type, e);
    }
  }
  ns.on("connection", (s) => {
    if (closing) { s.disconnect(true); return; }
    const a = s.data.actor;
    let timer, disconnected = false;
    function armExpiry() {
      clearTimeout(timer);
      if (!a.expiresAt) return;
      const remaining = Date.parse(a.expiresAt) - Date.now();
      if (!(remaining > 0)) { s.disconnect(true); return; }
      timer = setTimeout(armExpiry, Math.min(2147483647, remaining));
    }
    const heartbeat = signalingActivity
      ? setInterval(() => {
          if (closing) return;
          void track(async () => {
            if (!(await sessionLive(a))) {
              s.disconnect(true);
              return;
            }
            await signalingActivity(a);
          });
        }, 10000)
      : null;
    s.join("user:" + a.userId);
    s.join("session:" + a.sessionId);
    if (!closing) void track(() => sendPresence(a.userId));
    const handlers = {
      "auth.refresh": async (b) => {
        if (typeof b.accessToken !== "string" || !b.accessToken || b.accessToken.length > 8192)
          throw { code: "INVALID_REQUEST" };
        const next = await authenticate(b.accessToken);
        if (!next || next.userId !== a.userId || next.sessionId !== a.sessionId)
          throw { code: "ACCESS_DENIED" };
        if (!(await sessionLive(next))) throw { code: "SESSION_REVOKED" };
        // Authentication can finish out of order or race the old deadline or logout.
        const expiry = Date.parse(next.expiresAt);
        const current = Date.parse(a.expiresAt);
        if (closing || disconnected || !(current > Date.now()) || !(expiry > Date.now()))
          throw { code: "TOKEN_EXPIRED" };
        if (expiry < current) throw { code: "INVALID_REQUEST" };
        a.expiresAt = next.expiresAt;
        armExpiry();
        return { expiresAt: a.expiresAt };
      },
      "conversation.subscribe": async (b) => {
        await access.authorize(a.userId, b.conversationId, "READ");
        await s.join(room(b.conversationId));
        return { conversationId: b.conversationId };
      },
      "conversation.unsubscribe": async (b) => {
        await s.leave(room(b.conversationId));
        return { conversationId: b.conversationId };
      },
      "typing.set": async (b) => {
        if (
          typeof b.isTyping !== "boolean" ||
          !s.rooms.has(room(b.conversationId))
        )
          throw { code: "ACCESS_DENIED" };
        await access.authorize(a.userId, b.conversationId, b.isTyping ? "MESSAGE" : "SEND");
        await publish(
          pack("typing.changed", b.conversationId, {
            conversationId: b.conversationId,
            userId: a.userId,
            isTyping: b.isTyping,
            expiresAt: new Date(Date.now() + 5000).toISOString(),
          }),
        );
        return { conversationId: b.conversationId };
      },
      "call.signal": async (b) => {
        if (!validSignal(b)) throw { code: "INVALID_REQUEST" };
        const now = Date.now();
        s.data.rate = (s.data.rate ?? []).filter((v) => v > now - 1000);
        if (s.data.rate.length >= 60) throw { code: "RATE_LIMITED" };
        s.data.rate.push(now);
        const { peerSessionId, normalizedSignal } =
          await callPolicy.authorizeAndRoute(a, b);
        const key = a.sessionId + ":" + b.signalId;
        for (const [k, ts] of until) if (ts < now) until.delete(k);
        if (!until.has(key)) {
          until.set(key, now + 60000);
          const e = pack("call.signal", null, {
            ...normalizedSignal,
            fromUserId: a.userId,
          });
          for (const peer of ns.sockets.values())
            if (
              peer.data.actor.sessionId === peerSessionId &&
              (await sessionLive(peer.data.actor))
            )
              peer.emit(e.type, e);
        }
        return { signalId: b.signalId };
      },
    };
    for (const [name, fn] of Object.entries(handlers))
      s.on(name, (b, ack) => track(async () => {
        if (typeof ack !== "function") return;
        try {
          if (closing) throw { code: "SESSION_REVOKED" };
          if (typeof b?.requestId !== "string")
            throw { code: "INVALID_REQUEST" };
          if (!(await sessionLive(a))) throw { code: "SESSION_REVOKED" };
          ack({ requestId: b.requestId, ok: true, data: await fn(b) });
        } catch (e) {
          ack({
            requestId: b?.requestId,
            ok: false,
            error: {
              code: e.code ?? "ACCESS_DENIED",
              message: "Command rejected",
            },
          });
        }
      }));
    s.on("disconnect", () => {
      disconnected = true;
      clearInterval(heartbeat);
      clearTimeout(timer);
      seen.set(a.userId, new Date().toISOString());
      if (!closing) void track(() => sendPresence(a.userId));
    });
    armExpiry();
  });
  return {
    async close() {
      closing = true;
      ns.disconnectSockets(true);
      while (pending.size) await Promise.allSettled([...pending]);
    },
    publish,
    emit: (type, c, data) => publish(pack(type, c, data)),
    getVisibleActivity: visible,
    revokeConversationAccess: (c, u) =>
      ns.in("user:" + u).socketsLeave(room(c)),
    revokeSession: (id) => ns.in("session:" + id).disconnectSockets(true),
  };
}
