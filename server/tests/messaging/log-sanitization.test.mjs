import test from "node:test";
import assert from "node:assert/strict";
import Fastify from "fastify";
import { createMessagingHost } from "../../src/messaging/index.mjs";
import { transactionRunner } from "../../src/messaging/db.mjs";

const sensitive = "private-reset-token-and-query-value";

test("messaging HTTP failures log a stable code without error data", async () => {
  let output = "";
  const app = Fastify({ logger: { stream: { write(chunk) { output += chunk; } } } });
  const actor = { userId: "11111111-1111-4111-8111-111111111111", sessionId: "session" };
  await createMessagingHost({
    db: { transaction: async fn => fn({ query: async () => ({ rows: [] }) }) },
    access: { authorize: async () => { throw new Error(sensitive); } },
    authenticate: async () => actor,
    sessionLive: async () => true,
  }, app);
  try {
    const response = await app.inject({
      method: "GET",
      url: "/api/v1/conversations/22222222-2222-4222-8222-222222222222/messages",
      headers: { authorization: "Bearer test-only" },
    });
    assert.equal(response.statusCode, 500);
    assert.match(output, /MESSAGING_REQUEST_FAILED/);
    assert.ok(!output.includes(sensitive));
    assert.ok(!response.body.includes(sensitive));
  } finally { await app.close(); }
});

test("after-commit failures preserve committed result and sanitize default logging", async () => {
  const logged = [];
  const original = console.error;
  console.error = (...args) => logged.push(args);
  try {
    const run = transactionRunner({ transaction: async fn => fn({ query: async () => ({ rows: [] }) }) });
    const result = await run(async tx => {
      tx.afterCommit(() => { throw new Error(sensitive); });
      return "committed";
    });
    assert.equal(result, "committed");
    assert.deepEqual(logged, [[{ code: "AFTER_COMMIT_FAILED" }]]);
  } finally { console.error = original; }
});
