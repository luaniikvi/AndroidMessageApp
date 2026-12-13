import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { demoHost, fixture as f } from "./demo-host.mjs";
import { messages } from "../../src/messaging/messages.mjs";

let h, events, service;

before(async () => {
  h = await demoHost();
  events = [];
  service = messages({
    access: h.access,
    emit: (type, conversationId, data) =>
      events.push({ type, conversationId, data }),
    push: () => {},
  });
});

after(async () => {
  await h.close();
});

const send = async (text, user = "alice") => {
  const r = await h.app.inject({
    method: "POST",
    url: "/api/v1/conversations/" + f.conversationId + "/messages",
    headers: { authorization: "Bearer " + user },
    payload: { text, type: "TEXT", clientMessageId: randomUUID() },
  });
  assert.equal(r.statusCode, 201, r.body);
  return r.json().data;
};

const receipt = async (body, user = f.bob) => {
  const start = events.length;
  const cursor = await h.tx((t) =>
    service.receipts(t, user, f.conversationId, body),
  );
  return {
    cursor,
    all: events.slice(start),
    updated: events
      .slice(start)
      .filter((e) => e.type === "receipt.updated"),
  };
};

let first, second;

test("delivered receipt announces only the committed advance", async () => {
  first = await send("one");
  second = await send("two");
  assert.equal(first.seq, 1);
  assert.equal(second.seq, 2);

  const once = await receipt({ deliveredUpToSeq: first.seq });
  assert.equal(once.updated.length, 1);
  assert.deepEqual(once.updated[0].data.cursor, once.cursor);
  assert.equal(once.cursor.deliveredUpToSeq, first.seq);
  assert.equal(once.cursor.readUpToSeq, 0);
  assert.match(once.cursor.updatedAt, /^\d{4}-\d\d-\d\dT/);

  const repeat = await receipt({ deliveredUpToSeq: first.seq });
  assert.equal(repeat.updated.length, 0);
  assert.equal(repeat.all.length, 0);
  assert.equal(repeat.cursor.deliveredUpToSeq, first.seq);
  assert.equal(repeat.cursor.readUpToSeq, 0);
});

test("decreasing and repeated cursors never announce again", async () => {
  const advance = await receipt({ deliveredUpToSeq: second.seq });
  assert.equal(advance.updated.length, 1);
  assert.equal(advance.cursor.deliveredUpToSeq, second.seq);

  const backwards = await receipt({ deliveredUpToSeq: first.seq });
  assert.equal(backwards.all.length, 0);
  assert.equal(backwards.cursor.deliveredUpToSeq, second.seq);

  const same = await receipt({ deliveredUpToSeq: second.seq });
  assert.equal(same.all.length, 0);
});

test("read cursors are monotonic and imply delivery exactly once", async () => {
  const read = await receipt({ readUpToSeq: first.seq });
  assert.equal(read.updated.length, 1);
  assert.equal(read.cursor.readUpToSeq, first.seq);
  assert.equal(read.cursor.deliveredUpToSeq, second.seq);

  const repeat = await receipt({ readUpToSeq: first.seq });
  assert.equal(repeat.all.length, 0);
  assert.equal(repeat.cursor.readUpToSeq, first.seq);

  const next = await receipt({ readUpToSeq: second.seq });
  assert.equal(next.updated.length, 1);
  assert.equal(next.cursor.readUpToSeq, second.seq);

  const backwards = await receipt({ readUpToSeq: first.seq });
  assert.equal(backwards.all.length, 0);
  assert.equal(backwards.cursor.readUpToSeq, second.seq);
});

test("cursor advances are tracked independently per user", async () => {
  const aliceFirst = await receipt({ deliveredUpToSeq: second.seq }, f.alice);
  assert.equal(aliceFirst.updated.length, 1);
  assert.equal(aliceFirst.cursor.deliveredUpToSeq, second.seq);
  assert.equal(aliceFirst.cursor.readUpToSeq, 0);

  const bobRepeat = await receipt({ deliveredUpToSeq: second.seq }, f.bob);
  assert.equal(bobRepeat.all.length, 0);

  const aliceRepeat = await receipt({ deliveredUpToSeq: second.seq }, f.alice);
  assert.equal(aliceRepeat.all.length, 0);
});

test("receipts still reject non-members without announcing", async () => {
  const start = events.length;
  await assert.rejects(
    h.tx((t) =>
      service.receipts(t, f.outsider, f.conversationId, {
        deliveredUpToSeq: first.seq,
      }),
    ),
    (e) => e.status === 403 && e.code === "ACCESS_DENIED",
  );
  assert.equal(events.slice(start).length, 0);
});