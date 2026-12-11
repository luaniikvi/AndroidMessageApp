import test from "node:test";
import assert from "node:assert/strict";
import { EventEmitter } from "node:events";
import { gateway } from "../../src/realtime/gateway.mjs";

function deferred() {
  let resolve;
  const promise = new Promise((done) => { resolve = done; });
  return { promise, resolve };
}

function fixture(access) {
  const ns = new EventEmitter();
  ns.sockets = new Map();
  ns.use = () => {};
  ns.disconnectSockets = () => {
    for (const socket of [...ns.sockets.values()]) socket.disconnect();
  };
  const socket = new EventEmitter();
  socket.data = { actor: { userId: "user", sessionId: "session" } };
  socket.rooms = new Set();
  socket.join = (room) => socket.rooms.add(room);
  socket.disconnect = () => { ns.sockets.delete("socket"); socket.emit("disconnect"); };
  const host = gateway({ of: () => ns }, {
    access, authenticate: async () => socket.data.actor, sessionLive: async () => true,
  });
  ns.sockets.set("socket", socket);
  ns.emit("connection", socket);
  return { host, socket, ns };
}

test("gateway close drains pending presence before pool disposal", async () => {
  const started = deferred(), release = deferred();
  let checks = 0;
  const { host, ns } = fixture({ getActivityPolicy: async () => {
    checks++; started.resolve(); await release.promise; return { allowed: true };
  } });
  await started.promise;
  let closed = false;
  const closing = host.close().then(() => { closed = true; });
  await new Promise((done) => setImmediate(done));
  assert.equal(closed, false);
  assert.equal(ns.sockets.size, 0);
  release.resolve(); await closing;
  assert.equal(closed, true);
  assert.equal(checks, 1, "disconnect during shutdown starts no additional DB work");
  await host.close();
});

test("gateway close also drains commands awaiting authorization", async () => {
  const started = deferred(), release = deferred();
  const { host, socket } = fixture({
    getActivityPolicy: async () => ({ allowed: false }),
    authorize: async () => { started.resolve(); await release.promise; },
  });
  const ack = deferred();
  socket.emit("conversation.subscribe", { requestId: "request", conversationId: "room" }, ack.resolve);
  await started.promise;
  let closed = false;
  const closing = host.close().then(() => { closed = true; });
  await new Promise((done) => setImmediate(done));
  assert.equal(closed, false);
  release.resolve(); await closing;
  assert.equal((await ack.promise).requestId, "request");
  assert.equal(closed, true);
});

test("gateway background failures do not log private error contents", async () => {
  const original = console.error, logged = [];
  console.error = (...args) => logged.push(args);
  let host;
  try {
    ({ host } = fixture({ getActivityPolicy: async () => {
      throw new Error("private-token-query-and-sdp");
    } }));
    await new Promise(done => setImmediate(done));
    await host.close();
    assert.deepEqual(logged, [[{ code: "REALTIME_TASK_FAILED" }]]);
  } finally {
    if (host) await host.close();
    console.error = original;
  }
});
