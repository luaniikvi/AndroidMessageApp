// Local fixture host only. Never mount this authentication adapter in production.
import { createRequire } from "node:module";
import { readFileSync } from "node:fs";
import { randomUUID } from "node:crypto";
import { createMessagingHost } from "../../src/messaging/index.mjs";
const require = createRequire(
  new URL("../../src/messaging/package.json", import.meta.url),
);
const { PGlite } = require("@electric-sql/pglite");
export const fixture = JSON.parse(
  readFileSync(
    new URL("../../../contracts/fixtures/messaging/demo.json", import.meta.url),
  ),
);
export async function demoHost() {
  const db =
      process.env.N2_TEST_POSTGRES === "1"
        ? await (await import("./postgres.mjs")).temporaryPostgres()
        : new PGlite(),
    f = fixture,
    users = [f.alice, f.bob, f.outsider],
    members = new Set(users.slice(0, 2)),
    sessions = new Map(
      ["alice", "bob", "outsider"].map((k, i) => [
        k,
        { userId: users[i], sessionId: randomUUID() },
      ]),
    ),
    sent = [];
  await db.exec(
    "CREATE SCHEMA domain;CREATE TABLE domain.users(id uuid PRIMARY KEY);CREATE TABLE domain.conversations(id uuid PRIMARY KEY);CREATE TABLE domain.polls(id uuid PRIMARY KEY);",
  );
  for (const u of users)
    await db.query("INSERT INTO domain.users VALUES($1)", [u]);
  await db.query("INSERT INTO domain.conversations VALUES($1)", [
    f.conversationId,
  ]);
  for (const id of [
    "M_0001_messages",
    "M_0002_media_engagement",
    "M_0003_receipts_push",
    "M_0004_push_outbox",
  ])
    await db.exec(
      readFileSync(
        new URL(
          "../../migrations/messaging/" + id + "/up.sql",
          import.meta.url,
        ),
        "utf8",
      ),
    );
  const deny = () => {
    throw Object.assign(new Error("Access denied"), {
      status: 403,
      code: "ACCESS_DENIED",
    });
  };
  const access = {
    authorize: async (u, c, action) => {
      if (c !== f.conversationId || !members.has(u) || action === "MANAGE")
        deny();
      return {
        type: "DIRECT",
        conversationId: c,
        memberIds: [...members],
        myRole: null,
      };
    },
    getUserPublic: async (a, u) => ({ id: u, avatarAttachmentId: null }),
    getActivityPolicy: async (a, u) => ({
      allowed: members.has(a) && members.has(u),
    }),
  };
  const calls = new Map();
  const assertCalls = [];
  const transactionGate = { before: null };
  const live = (a) =>
    [...sessions.values()].some(
      (s) => s.sessionId === a.sessionId && s.userId === a.userId,
    );
  const dbForHost = {
    transaction: async (fn) => {
      if (transactionGate.before) await transactionGate.before();
      return db.transaction(fn);
    },
  };
  const opts = {
    db: dbForHost,
    access,
    authenticate: async (token) => sessions.get(token),
    sessionLive: async (a) => live(a),
    assertActor: async (t, a) => {
      const { rows: counted } = await t.query(
        "SELECT count(*)::int AS n FROM messaging.messages",
      );
      assertCalls.push({ actor: a, messages: counted[0].n });
      if (!live(a))
        throw Object.assign(new Error("Session revoked"), {
          status: 401,
          code: "SESSION_REVOKED",
        });
    },
    devicesMuted: async () => false,
    conversationUsers: async () => [...members],
    send: async (token, data) => sent.push({ token, data }),
    callPolicy: {
      authorizeAndRoute: async (a, b) => {
        const call = calls.get(b.callId);
        if (
          !call ||
          !["CONNECTING", "ACTIVE"].includes(call.state) ||
          ![call.caller, call.callee].includes(a.sessionId) ||
          call.negotiationId !== b.negotiationId ||
          (b.type === "OFFER" && call.caller !== a.sessionId) ||
          (b.type === "ANSWER" && call.callee !== a.sessionId)
        )
          deny();
        return {
          peerSessionId:
            a.sessionId === call.caller ? call.callee : call.caller,
          normalizedSignal: {
            callId: b.callId,
            negotiationId: b.negotiationId,
            signalId: b.signalId,
            type: b.type,
            ...(b.sdp ? { sdp: b.sdp } : { candidate: b.candidate }),
          },
        };
      },
    },
  };
  const host = await createMessagingHost(opts);
  // Tests drive delivery deterministically via host.pushWorker.drain().
  await host.pushWorker.stop();
  return {
    ...host,
    members,
    db,
    sent,
    sessions,
    calls,
    access,
    assertCalls,
    transactionGate,
    close: async () => {
      await host.app.close();
      await db.close();
    },
  };
}
