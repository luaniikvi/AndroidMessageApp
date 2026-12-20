import test from "node:test";
import assert from "node:assert/strict";
import { once } from "node:events";
import { createServer } from "node:http";
import { createRequire } from "node:module";
import { setTimeout as wait } from "node:timers/promises";
import { gateway } from "../../src/realtime/gateway.mjs";

const require = createRequire(new URL("../../src/messaging/package.json", import.meta.url));
const { Server } = require("socket.io");
const { io } = require("socket.io-client");

async function fixture(t, lifetime = 5000) {
  const http = createServer(), server = new Server(http);
  const tokens = new Map();
  let live = true;
  const actor = (ms, fields = {}) => ({ userId: "user", sessionId: "session",
    expiresAt: new Date(Date.now() + ms).toISOString(), ...fields });
  const host = gateway(server, {
    authenticate: async token => token === "first" ? actor(lifetime) : tokens.get(token),
    sessionLive: async () => live,
    access: { authorize: async () => {}, getActivityPolicy: async () => ({ allowed: false }) },
  });
  await new Promise(resolve => http.listen(0, "127.0.0.1", resolve));
  const client = io(`http://127.0.0.1:${http.address().port}/v1`, {
    auth: { accessToken: "first" }, transports: ["websocket"], reconnection: false,
  });
  t.after(async () => { client.close(); await host.close(); await server.close(); });
  await once(client, "connect", { signal: AbortSignal.timeout(5000) });
  const peer = server.of("/v1").sockets.get(client.id);
  const send = (name, body) => client.timeout(2000).emitWithAck(name, { requestId: "req", ...body });
  return { client, peer, actor, tokens, send, revoke: () => { live = false; },
    renew: accessToken => send("auth.refresh", { accessToken }) };
}

test("renewal retains the socket and room past the old deadline, then expires", async t => {
  const { client, peer, actor, tokens, send, renew } = await fixture(t, 1000);
  assert.ok((await send("conversation.subscribe", { conversationId: "chat" })).ok);
  const next = actor(2500);
  tokens.set("next", next);
  for (let i = 0; i < 2; i++) {
    assert.deepEqual(await renew("next"), { requestId: "req", ok: true, data: { expiresAt: next.expiresAt } });
  }
  await wait(1200);
  assert.equal(client.id, peer.id);
  assert.ok(peer.rooms.has("chat:chat"));
  const [reason] = await once(client, "disconnect", { signal: AbortSignal.timeout(4000) });
  assert.equal(reason, "io server disconnect");
});

test("wrong identity, revoked session, invalid and stale credentials cannot move expiry", async t => {
  const { peer, actor, tokens, renew, revoke } = await fixture(t);
  const original = peer.data.actor.expiresAt;
  tokens.set("other", actor(10000, { userId: "other" }));
  tokens.set("session", actor(10000, { sessionId: "other" }));
  tokens.set("expired", actor(-5000));
  tokens.set("older", actor(1000));
  tokens.set("valid", actor(10000));
  for (const token of [null, "", "bad", "other", "session", "expired", "older"]) {
    assert.equal((await renew(token)).ok, false);
    assert.equal(peer.data.actor.expiresAt, original);
  }
  revoke();
  assert.equal((await renew("valid")).error.code, "SESSION_REVOKED");
  assert.equal(peer.data.actor.expiresAt, original);
});

test("slow authentication cannot roll back a newer deadline", async t => {
  const { peer, actor, tokens, renew } = await fixture(t);
  const slow = Promise.withResolvers();
  tokens.set("slow", slow.promise);
  tokens.set("new", actor(30000));
  const delayed = renew("slow");
  assert.ok((await renew("new")).ok);
  slow.resolve(actor(15000));
  assert.equal((await delayed).ok, false);
  assert.equal(peer.data.actor.expiresAt, tokens.get("new").expiresAt);
});
