import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { createRequire } from "node:module";
import { once } from "node:events";
import { readFileSync } from "node:fs";
import { demoHost, fixture as f } from "./demo-host.mjs";
import { api } from "../../src/messaging/index.mjs";
const require = createRequire(
  new URL("../../src/messaging/package.json", import.meta.url),
);
const { io } = require("socket.io-client");
const Ajv = require("ajv");
const ajv = new Ajv({ strict: false });
require("ajv-formats")(ajv);
ajv.addSchema({ $id: "urn:n2:api", components: api.components });
const validator = (s) =>
  ajv.compile(
    JSON.parse(
      JSON.stringify(s).replaceAll("#/components/", "urn:n2:api#/components/"),
    ),
  );
const eventValid = ajv.compile(
  JSON.parse(
    readFileSync(
      new URL("../../../contracts/messaging/events.json", import.meta.url),
    ),
  ),
);
let h, base;
const c = "/conversations/" + f.conversationId,
  sockets = [];
const req = async (method, url, payload, user = "alice") => {
  const r = await h.app.inject({
    method,
    url: "/api/v1" + url,
    headers: { authorization: "Bearer " + user },
    payload,
  });
  return [r.statusCode, r.json()];
};
const send = (text, clientMessageId = randomUUID()) =>
  req("POST", c + "/messages", { text, type: "TEXT", clientMessageId });
const connect = async (user) => {
  const s = io(base + "/v1", {
    auth: { accessToken: user },
    reconnection: false,
  });
  sockets.push(s);
  await once(s, "connect");
  return s;
};
const cmd = (s, k, p) =>
  s.timeout(3000).emitWithAck(k, { requestId: randomUUID(), ...p });
before(async () => {
  h = await demoHost();
  base = await h.app.listen({ host: "127.0.0.1", port: 0 });
});
after(async () => {
  for (const s of sockets) s.disconnect();
  await h.close();
});
test("HTTP retry, ownership, search, pagination, summary and monotone receipts", async () => {
  const id = randomUUID();
  let results = await Promise.all([send("xin chào", id), send("xin chào", id)]);
  assert.deepEqual(results.map((x) => x[0]).sort(), [200, 201]);
  const a = results[0][1].data;
  assert.equal(
    validator(
      api.paths["/conversations/{id}/messages"].post.responses[201].content[
        "application/json"
      ].schema,
    )(results[0][1]),
    true,
  );
  assert.equal(
    (await send("changed", id))[1].error.code,
    "IDEMPOTENCY_CONFLICT",
  );
  assert.equal(
    (await req("GET", c + "/messages", undefined, "outsider"))[0],
    403,
  );
  const b = (await send("second"))[1].data;
  const page = (await req("GET", c + "/messages?limit=1"))[1].data;
  await send("third");
  assert.equal(page.items[0].id, b.id);
  assert.equal(
    (await req("GET", c + "/messages?before=" + page.nextCursor))[1].data
      .items[0].id,
    a.id,
  );
  assert.equal(
    (await req("GET", c + "/messages/search?q=xin"))[1].data.items[0].id,
    a.id,
  );
  const sum = async (u) =>
    (await h.ports.ChatSummaryPort.getMany(u, [f.conversationId])).get(
      f.conversationId,
    );
  assert.equal((await sum(f.alice)).unreadCount, 0);
  assert.equal((await sum(f.bob)).unreadCount, 3);
  await req("PUT", c + "/receipts", { readUpToSeq: b.seq }, "bob");
  const cursor = (
    await req("PUT", c + "/receipts", { deliveredUpToSeq: a.seq }, "bob")
  )[1].data;
  assert.equal(cursor.deliveredUpToSeq, b.seq);
  assert.equal((await sum(f.bob)).unreadCount, 1);
  const url = "/messages/" + a.id;
  await req("PUT", url + "/reactions/like", {}, "bob");
  assert.deepEqual(
    (await req("PUT", url + "/reactions/heart", {}, "bob"))[1].data.reactions,
    [{ emoji: "heart", count: 1, mine: true }],
  );
  await req("PUT", c + "/pins/" + a.id, {});
  assert.equal((await req("GET", c + "/pins"))[1].data.items[0].id, a.id);
  assert.equal((await req("POST", url + "/recall", {}, "bob"))[0], 403);
  let rec = (await req("POST", url + "/recall", {}))[1].data;
  assert.equal(rec.text, null);
  assert.equal(rec.pinned, false);
  assert.equal(rec.reactions.length, 0);
});
test("file transfer validates format and checks membership even with known ID", async () => {
  const form = new FormData();
  form.append(
    "file",
    new Blob(["Xin chào"], { type: "text/plain" }),
    "hello.txt",
  );
  form.append("purpose", "CHAT");
  form.append("conversationId", f.conversationId);
  const uploaded = await fetch(base + "/api/v1/attachments", {
    method: "POST",
    headers: { authorization: "Bearer alice" },
    body: form,
  });
  const ar = await uploaded.json();
  assert.equal(uploaded.status, 201, JSON.stringify(ar));
  const a = ar.data;
  const path = "/api/v1/attachments/" + a.id + "/content";
  const read = (u) =>
    fetch(base + path, { headers: { authorization: "Bearer " + u } });
  assert.equal((await read("bob")).status, 403);
  const file = (
    await req("POST", c + "/messages", {
      type: "FILE",
      clientMessageId: randomUUID(),
      attachmentIds: [a.id],
    })
  )[1].data;
  assert.equal(await (await read("bob")).text(), "Xin chào");
  assert.equal((await read("outsider")).status, 403);
  const forwarded = (
    await req(
      "POST",
      "/messages/" + file.id + "/forward",
      { targetConversationId: f.conversationId, clientMessageId: randomUUID() },
      "bob",
    )
  )[1].data;
  await req("POST", "/messages/" + file.id + "/recall", {});
  assert.equal((await read("bob")).status, 200);
  await req("POST", "/messages/" + forwarded.id + "/recall", {}, "bob");
  assert.equal((await read("bob")).status, 403);
});
test("push delivery, rooms, subscription revocation and reconnect catch-up", async () => {
  const s = await connect("bob"),
    no = await connect("outsider");
  const payload = { conversationId: f.conversationId };
  assert.equal((await cmd(no, "conversation.subscribe", payload)).ok, false);
  assert.equal((await cmd(s, "conversation.subscribe", payload)).ok, true);
  await req(
    "PUT",
    "/devices/" + randomUUID(),
    { platform: "ANDROID", pushToken: "demo", notificationsEnabled: true },
    "bob",
  );
  const incoming = once(s, "message.created", {
    signal: AbortSignal.timeout(5000),
  });
  const sentBefore = h.sent.length;
  const message = (await send("realtime"))[1].data;
  const [e] = await incoming;
  assert.equal(e.data.message.id, message.id);
  assert.ok(eventValid(e), JSON.stringify(eventValid.errors));
  await h.pushWorker.drain();
  assert.ok(h.sent.slice(sentBefore).some((x) => x.data.messageId === message.id));
  h.members.delete(f.bob);
  h.ports.EventPublisher.revokeConversationAccess(f.conversationId, f.bob);
  assert.equal(
    (await cmd(s, "typing.set", { ...payload, isTyping: true })).ok,
    false,
  );
  assert.equal((await req("GET", c + "/messages", undefined, "bob"))[0], 403);
  h.members.add(f.bob);
  s.disconnect();
  const missed = (await send("offline"))[1].data;
  const again = await connect("bob");
  await cmd(again, "conversation.subscribe", payload);
  assert.equal(
    (await req("GET", c + "/messages?limit=1", undefined, "bob"))[1].data
      .items[0].id,
    missed.id,
  );
});
test("poll announcement rolls back atomically and emits only after commit", async () => {
  const s = await connect("alice");
  await cmd(s, "conversation.subscribe", { conversationId: f.conversationId });
  const received = [];
  s.on("message.created", (e) => received.push(e));
  const pollId = randomUUID(),
    input = {
      actorId: f.alice,
      conversationId: f.conversationId,
      pollId,
      clientMessageId: randomUUID(),
    };
  const insertPoll = (t) =>
    t.query(
      `INSERT INTO domain.polls(id, conversation_id, creator_id, client_message_id, payload_fingerprint, question)
       VALUES($1, $2, $3, $4, 'fixture', 'Test poll?')`,
      [pollId, f.conversationId, f.alice, input.clientMessageId],
    );
  await assert.rejects(
    h.tx(async (t) => {
      await insertPoll(t);
      await h.ports.MessageCommands.createPollAnnouncement(t, input);
      throw Error("rollback");
    }),
    /rollback/,
  );
  assert.equal(
    (
      await h.db.query("SELECT * FROM messaging.messages WHERE client_id=$1", [
        input.clientMessageId,
      ])
    ).rows.length,
    0,
  );
  const event = once(s, "message.created", {
    signal: AbortSignal.timeout(5000),
  });
  const data = await h.tx(async (t) => {
    await insertPoll(t);
    return h.ports.MessageCommands.createPollAnnouncement(t, input);
  });
  assert.equal((await event)[0].data.message.id, data.id);
  assert.equal(received.length, 1);
  assert.equal(data.type, "POLL");
  assert.equal(
    (
      await req("POST", "/messages/" + data.id + "/forward", {
        targetConversationId: f.conversationId,
        clientMessageId: randomUUID(),
      })
    )[0],
    422,
  );
});
test("call push and device unregister are scoped to the active account", async () => {
  const install = randomUUID();
  await req("PUT", "/devices/" + install, {
    platform: "ANDROID",
    pushToken: "only-alice",
    notificationsEnabled: false,
  });
  await req("DELETE", "/devices/" + install, undefined, "bob");
  const callId = randomUUID();
  await h.ports.CallPush(f.alice, "call.incoming", callId, f.conversationId);
  assert.equal(h.sent.at(-1).data.callId, callId);
  assert.equal(h.sent.at(-1).token, "only-alice");
  await req("DELETE", "/devices/" + install);
  const n = h.sent.length;
  await h.ports.CallPush(f.alice, "call.ended", callId, f.conversationId);
  assert.equal(h.sent.length, n);
});
test("call signal bound to peer session and active negotiation", async () => {
  const a = await connect("alice"),
    b = await connect("bob"),
    z = await connect("outsider");
  const callId = randomUUID(),
    negotiationId = randomUUID();
  const call = {
    state: "CONNECTING",
    caller: h.sessions.get("alice").sessionId,
    callee: h.sessions.get("bob").sessionId,
    negotiationId,
  };
  h.calls.set(callId, call);
  const p = {
    callId,
    signalId: randomUUID(),
    negotiationId,
    type: "OFFER",
    sdp: "v=0",
  };
  assert.equal((await cmd(z, "call.signal", p)).ok, false);
  assert.equal(
    (await cmd(a, "call.signal", { ...p, negotiationId: randomUUID() })).ok,
    false,
  );
  const signal = once(b, "call.signal", { signal: AbortSignal.timeout(5000) });
  assert.equal((await cmd(a, "call.signal", p)).ok, true);
  assert.equal((await signal)[0].data.fromUserId, f.alice);
  call.state = "ENDED";
  assert.equal((await cmd(a, "call.signal", p)).ok, false);
});
test("revoked session cannot commit a send authenticated earlier", async () => {
  const saved = h.sessions.get("alice");
  const clientMessageId = randomUUID();
  let arrive, release;
  const reached = new Promise((resolve) => (arrive = resolve));
  const gate = new Promise((resolve) => (release = resolve));
  h.transactionGate.before = async () => {
    arrive();
    await gate;
  };
  let status, body;
  try {
    const pending = send("revoked during write", clientMessageId);
    await reached;
    h.sessions.delete("alice");
    release();
    [status, body] = await pending;
  } finally {
    h.transactionGate.before = null;
    h.sessions.set("alice", saved);
  }
  assert.equal(status, 401);
  assert.equal(body.error.code, "SESSION_REVOKED");
  const rows = (
    await h.db.query(
      "SELECT 1 FROM messaging.messages WHERE client_id=$1",
      [clientMessageId],
    )
  ).rows;
  assert.equal(rows.length, 0);
});
test("revoked session cannot commit an upload authenticated earlier", async () => {
  const saved = h.sessions.get("alice");
  const count = async () =>
    Number(
      (
        await h.db.query(
          "SELECT count(*)::int AS n FROM messaging.attachments",
        )
      ).rows[0].n,
    );
  const before = await count();
  let arrive, release;
  const reached = new Promise((resolve) => (arrive = resolve));
  const gate = new Promise((resolve) => (release = resolve));
  h.transactionGate.before = async () => {
    arrive();
    await gate;
  };
  const form = new FormData();
  form.append(
    "file",
    new Blob(["Xin chào"], { type: "text/plain" }),
    "race.txt",
  );
  form.append("purpose", "CHAT");
  form.append("conversationId", f.conversationId);
  let response, body;
  try {
    const pending = fetch(base + "/api/v1/attachments", {
      method: "POST",
      headers: { authorization: "Bearer alice" },
      body: form,
    });
    await reached;
    h.sessions.delete("alice");
    release();
    response = await pending;
    body = await response.json();
  } finally {
    h.transactionGate.before = null;
    h.sessions.set("alice", saved);
  }
  assert.equal(response.status, 401);
  assert.equal(body.error.code, "SESSION_REVOKED");
  assert.equal(await count(), before);
});
test("protected writes recheck the session in transaction, reads do not", async () => {
  h.assertCalls.length = 0;
  const messages = async () =>
    Number(
      (
        await h.db.query(
          "SELECT count(*)::int AS n FROM messaging.messages",
        )
      ).rows[0].n,
    );
  const before = await messages();
  const sent = (await send("write boundary"))[1].data;
  assert.equal(h.assertCalls.length, 1);
  assert.equal(Number(h.assertCalls[0].messages), before);
  assert.equal(await messages(), before + 1);
  await req("GET", c + "/messages?limit=1");
  assert.equal(h.assertCalls.length, 1);
  await req("PUT", c + "/receipts", { deliveredUpToSeq: sent.seq }, "bob");
  assert.equal(h.assertCalls.length, 2);
  const install = randomUUID();
  await req("PUT", "/devices/" + install, {
    platform: "ANDROID",
    pushToken: "boundary",
    notificationsEnabled: false,
  });
  assert.equal(h.assertCalls.length, 3);
  await req("DELETE", "/devices/" + install);
  assert.equal(h.assertCalls.length, 4);
  const form = new FormData();
  form.append(
    "file",
    new Blob(["boundary"], { type: "text/plain" }),
    "boundary.txt",
  );
  form.append("purpose", "CHAT");
  form.append("conversationId", f.conversationId);
  const uploaded = await fetch(base + "/api/v1/attachments", {
    method: "POST",
    headers: { authorization: "Bearer alice" },
    body: form,
  });
  assert.equal(uploaded.status, 201);
  assert.equal(h.assertCalls.length, 5);
  const messagePath = "/messages/" + sent.id;
  await req("POST", messagePath + "/forward", {
    targetConversationId: f.conversationId,
    clientMessageId: randomUUID(),
  });
  assert.equal(h.assertCalls.length, 6);
  await req("PUT", messagePath + "/reactions/like", {}, "bob");
  assert.equal(h.assertCalls.length, 7);
  await req("DELETE", messagePath + "/reactions/like", undefined, "bob");
  assert.equal(h.assertCalls.length, 8);
  await req("PUT", c + "/pins/" + sent.id, {});
  assert.equal(h.assertCalls.length, 9);
  await req("DELETE", c + "/pins/" + sent.id, undefined);
  assert.equal(h.assertCalls.length, 10);
  await req("POST", messagePath + "/recall", {});
  assert.equal(h.assertCalls.length, 11);
});
test("rate limit failures normalize to RATE_LIMITED", async () => {
  const original = h.access.authorize;
  h.access.authorize = async () => {
    throw Object.assign(new Error("slow down"), { statusCode: 429 });
  };
  try {
    const [status, body] = await send("rate limited");
    assert.equal(status, 429);
    assert.equal(body.error.code, "RATE_LIMITED");
  } finally {
    h.access.authorize = original;
  }
});
