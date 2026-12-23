import { test, before, after, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { demoHost, fixture as f } from "./demo-host.mjs";
import { pushService } from "../../src/push/delivery.mjs";

// Durable message push: message write + job share one DB transaction; a worker
// (not the HTTP path) claims jobs with a bounded lease and delivers per device.
// Runs on in-process PGlite by default and on isolated PostgreSQL with --postgres.

let h;
before(async () => {
  h = await demoHost();
  // Disable the automatic interval so each test drives processDue deterministically.
  await h.pushWorker.stop();
});
after(async () => {
  await h.close();
});
beforeEach(async () => {
  await h.db.query("DELETE FROM messaging.push_outbox");
  await h.db.query("DELETE FROM messaging.device_tokens");
});

let seq = 0;
const service = (send, overrides = {}) =>
  pushService({
    tx: (fn) => h.db.transaction(fn),
    access: { authorize: async () => {} },
    sessionLive: async () => true,
    devicesMuted: async () => false,
    conversationUsers: async () => [f.alice, f.bob],
    send,
    ...overrides,
  });

async function insertMessage(messageId) {
  await h.db.query(
    "INSERT INTO messaging.messages(id,conversation_id,sender_id,client_id,fingerprint,seq,type,forwarded,recipients) VALUES($1,$2,$3,$4,'fp',$5,'TEXT',false,$6)",
    [messageId, f.conversationId, f.alice, randomUUID(), ++seq, [f.alice]],
  );
}

async function seedJob({ recipient = f.bob, sender = f.alice, attempt = 0,
  maxAttempts = 5, status = "pending", leaseUntil = null, expiresAt = null } = {}) {
  const messageId = randomUUID();
  const payload = { version: "1", type: "message", eventId: randomUUID(),
    messageId, conversationId: f.conversationId, senderId: sender };
  await insertMessage(messageId);
  const jobId = randomUUID();
  await h.db.query(
    `INSERT INTO messaging.push_outbox(id,event_id,conversation_id,message_id,recipient_id,payload,attempt,max_attempts,status,lease_until,expires_at)
     VALUES($1,$2,$3,$4,$5,$6::jsonb,$7,$8,$9,$10,coalesce($11,now()+interval '1 hour'))`,
    [jobId, payload.eventId, f.conversationId, messageId, recipient,
      JSON.stringify(payload), attempt, maxAttempts, status, leaseUntil, expiresAt],
  );
  return { messageId, jobId, payload };
}

async function addDevice(userId, token, extra = {}) {
  const installation = extra.installation ?? randomUUID();
  const session = extra.session ?? randomUUID();
  await h.db.query(
    "INSERT INTO messaging.device_tokens(installation_id,user_id,session_id,token,enabled) VALUES($1,$2,$3,$4,$5) ON CONFLICT(installation_id) DO UPDATE SET token=excluded.token,enabled=excluded.enabled,session_id=excluded.session_id",
    [installation, userId, session, token, extra.enabled ?? true],
  );
  return { installation, session, token };
}

const job = async (id) =>
  (await h.db.query("SELECT * FROM messaging.push_outbox WHERE id=$1", [id])).rows[0];
const jobCount = async (messageId) =>
  Number((await h.db.query("SELECT count(*)::int AS n FROM messaging.push_outbox WHERE message_id=$1", [messageId])).rows[0].n);

test("a rolled-back message write leaves no push job", async () => {
  const svc = service(async () => {});
  const messageId = randomUUID();
  await assert.rejects(
    h.db.transaction(async (t) => {
      await t.query(
        "INSERT INTO messaging.messages(id,conversation_id,sender_id,client_id,fingerprint,seq,type,forwarded,recipients) VALUES($1,$2,$3,$4,'fp',$5,'TEXT',false,$6)",
        [messageId, f.conversationId, f.alice, randomUUID(), ++seq, [f.alice]],
      );
      await svc.enqueue(t, f.conversationId, f.alice, messageId);
      throw new Error("rollback");
    }),
    /rollback/,
  );
  assert.equal(await jobCount(messageId), 0);
  const messages = await h.db.query("SELECT count(*)::int AS n FROM messaging.messages WHERE id=$1", [messageId]);
  assert.equal(Number(messages.rows[0].n), 0);
});

test("a committed job is delivered by a fresh worker after restart", async () => {
  const messageId = randomUUID();
  await h.db.transaction(async (t) => {
    await t.query(
      "INSERT INTO messaging.messages(id,conversation_id,sender_id,client_id,fingerprint,seq,type,forwarded,recipients) VALUES($1,$2,$3,$4,'fp',$5,'TEXT',false,$6)",
      [messageId, f.conversationId, f.alice, randomUUID(), ++seq, [f.alice]],
    );
    await service(async () => {}).enqueue(t, f.conversationId, f.alice, messageId);
  });
  await addDevice(f.bob, "restart-token");
  assert.equal(await jobCount(messageId), 1);
  // Simulate process exit between commit and delivery: a brand new worker drains.
  const sent = [];
  const processed = await service(async (token, data) => sent.push(data.messageId)).processDue();
  assert.equal(processed, 1);
  assert.deepEqual(sent, [messageId]);
  const row = (await h.db.query("SELECT status FROM messaging.push_outbox WHERE message_id=$1", [messageId])).rows[0];
  assert.equal(row.status, "delivered");
});

test("one failing device does not resend a device that already succeeded", async () => {
  await addDevice(f.bob, "tok-1");
  const ok = await addDevice(f.bob, "tok-2");
  const first = [];
  const retryable = service(async (token) => {
    first.push(token);
    if (token === "tok-1")
      throw Object.assign(new Error("x"), { pushKind: "retryable", retryAfterMs: 1 });
  });
  const { jobId } = await seedJob();
  await retryable.processDue();
  const pending = await job(jobId);
  assert.equal(pending.status, "pending");
  assert.ok(pending.delivered_targets.includes(ok.installation));
  assert.ok(first.includes("tok-2"));

  await h.db.query("UPDATE messaging.push_outbox SET next_attempt_at=now()-interval '1 second' WHERE id=$1", [jobId]);
  const second = [];
  const escalated = service(async (token) => {
    second.push(token);
    if (token === "tok-1") throw Object.assign(new Error("x"), { pushKind: "permanent" });
  });
  await escalated.processDue();
  assert.equal(second.filter((t) => t === "tok-2").length, 0, "succeeded device must not be resent");
  assert.ok(second.includes("tok-1"));
  assert.equal((await job(jobId)).status, "delivered");
});

test("a job whose lease expired is reclaimed after a worker dies", async () => {
  await addDevice(f.bob, "lease-token");
  const { jobId } = await seedJob({ attempt: 1, leaseUntil: new Date(Date.now() - 60000).toISOString() });
  const sent = [];
  await service(async (token) => sent.push(token)).processDue();
  assert.deepEqual(sent, ["lease-token"]);
  assert.equal((await job(jobId)).status, "delivered");
});

test("retry exhaustion and expiry dead-letter a job with a sanitized code", async () => {
  await addDevice(f.bob, "dead-token");
  const retryable = service(async () => {
    throw Object.assign(new Error("provider detail"), { pushKind: "retryable", retryAfterMs: 1 });
  });
  const exhausted = await seedJob({ attempt: 5, maxAttempts: 5 });
  await retryable.processDue();
  const ex = await job(exhausted.jobId);
  assert.equal(ex.status, "dead");
  assert.equal(ex.last_error, "RETRY_EXHAUSTED");
  assert.ok(!String(ex.last_error).includes("provider detail"));

  const expired = await seedJob({ expiresAt: new Date(Date.now() - 3600000).toISOString() });
  await retryable.processDue();
  const ep = await job(expired.jobId);
  assert.equal(ep.status, "dead");
  assert.equal(ep.last_error, "EXPIRED");
});

test("revoked sessions and lost membership receive nothing", async () => {
  await addDevice(f.bob, "revoked-token");
  const sent = [];
  const { jobId } = await seedJob();
  await service(async (token) => sent.push(token), { sessionLive: async () => false }).processDue();
  assert.deepEqual(sent, []);
  assert.equal((await job(jobId)).status, "delivered");

  const denied = await seedJob();
  await service(async (token) => sent.push(token), {
    access: { authorize: async () => { throw Object.assign(new Error("denied"), { status: 404 }); } },
  }).processDue();
  assert.deepEqual(sent, []);
  assert.equal((await job(denied.jobId)).status, "delivered");
});

test("message enqueue never waits for the provider", async () => {
  const never = service(() => new Promise(() => {})); // provider would block forever
  const messageId = randomUUID();
  const started = Date.now();
  await h.db.transaction(async (t) => {
    await t.query(
      "INSERT INTO messaging.messages(id,conversation_id,sender_id,client_id,fingerprint,seq,type,forwarded,recipients) VALUES($1,$2,$3,$4,'fp',$5,'TEXT',false,$6)",
      [messageId, f.conversationId, f.alice, randomUUID(), ++seq, [f.alice]],
    );
    await never.enqueue(t, f.conversationId, f.alice, messageId);
  });
  assert.ok(Date.now() - started < 1000);
  assert.equal(await jobCount(messageId), 1);
});

test("HTTP message write delivers through the outbox worker", async () => {
  await addDevice(f.bob, "e2e-token", { session: h.sessions.get("bob").sessionId });
  const before = h.sent.length;
  const response = await h.app.inject({
    method: "POST",
    url: "/api/v1/conversations/" + f.conversationId + "/messages",
    headers: { authorization: "Bearer alice" },
    payload: { text: "durable", type: "TEXT", clientMessageId: randomUUID() },
  });
  assert.equal(response.statusCode, 201, response.body);
  await h.pushWorker.drain();
  const delivered = h.sent.slice(before).filter((x) => x.token === "e2e-token");
  assert.equal(delivered.length, 1);
  assert.equal(delivered[0].data.messageId, response.json().data.id);
});