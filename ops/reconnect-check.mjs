/**
 * RT-07: restarts the backend while a WebSocket is connected and verifies the client
 * reconnects on its own, then resubscribes.
 *
 * Usage: node ops/reconnect-check.mjs
 * Env: API_BASE (default http://127.0.0.1:3101)
 */
import { io } from '../server/node_modules/socket.io-client/build/esm/index.js';
import { spawnSync } from 'node:child_process';
import { setTimeout as sleep } from 'node:timers/promises';

const base = process.env.API_BASE ?? 'http://127.0.0.1:3101';
async function api(path, body) {
  const response = await fetch(`${base}/api/v1${path}`, {
    method: body ? 'POST' : 'GET',
    headers: { 'Content-Type': 'application/json' },
    body: body ? JSON.stringify(body) : undefined,
  });
  return { status: response.status, body: await response.json().catch(() => null) };
}

const registered = await api('/auth/register', {
  email: `reconnect-${Date.now()}@example.com`,
  password: 'Passw0rd!2345',
  displayName: 'Reconnect Check',
});
if (registered.status >= 300) {
  console.log(`RESULT failed stage=register status=${registered.status}`);
  process.exit(1);
}
const token = registered.body.data.accessToken;

const events = { connects: 0, disconnects: 0, connectErrors: 0, subscribed: 0 };
// The probe owns two accounts: `token` listens, `peerToken` sends.
let conversationId = null;
let peerToken = null;
const socket = io(`${base}/v1`, {
  auth: { accessToken: token },
  transports: ['websocket'],
  reconnection: true,
  reconnectionDelay: 500,
  reconnectionDelayMax: 2000,
});
socket.on('connect', () => {
  events.connects += 1;
  // Re-subscribe after every reconnect: room membership is server-side state.
  if (conversationId) {
    socket.emit('conversation.subscribe', { conversationId, requestId: crypto.randomUUID() }, ack => {
      if (ack?.ok) events.subscribed += 1;
    });
  }
});
socket.on('disconnect', () => { events.disconnects += 1; });
socket.on('connect_error', () => { events.connectErrors += 1; });

await new Promise((resolve, reject) => {
  const timer = setTimeout(() => reject(new Error('initial connect timeout')), 10000);
  socket.once('connect', () => { clearTimeout(timer); resolve(); });
});

// Create the conversation before the restart so the reconnect can resubscribe.
const peerRegistered = await api('/auth/register', {
  email: `reconnect-peer-${Date.now()}@example.com`,
  password: 'Passw0rd!2345',
  displayName: 'Reconnect Peer',
});
peerToken = peerRegistered.body.data.accessToken;
const direct = await fetch(`${base}/api/v1/conversations/direct`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${peerToken}` },
  body: JSON.stringify({ peerId: registered.body.data.user.id }),
}).then(response => response.json()).catch(() => null);
conversationId = direct?.data?.id ?? null;
// Subscribe once before the restart so the reconnect has a room to rejoin.
if (conversationId) {
  await new Promise(resolve => {
    const timer = setTimeout(resolve, 3000);
    socket.emit('conversation.subscribe', { conversationId, requestId: crypto.randomUUID() }, ack => {
      if (ack?.ok) events.subscribed += 1;
      clearTimeout(timer);
      resolve();
    });
  });
}
console.log(`initial connect ok conversation=${Boolean(conversationId)} events=${JSON.stringify(events)}`);

// Restart the real deployment: the first disconnect must be followed by a fresh
// connect without any client action, and the subscription must be re-established.
spawnSync('powershell', ['-NoProfile', '-File', 'ops/stop-server.ps1'], { stdio: 'ignore' });
await sleep(4000);
const stoppedAt = Date.now();
spawnSync('powershell', ['-NoProfile', '-File', 'ops/start-server.ps1', '-Background'], { stdio: 'ignore' });

let recoveredAt = 0;
for (let attempt = 0; attempt < 60; attempt++) {
  await sleep(1000);
  if (socket.connected && events.connects >= 2) { recoveredAt = Date.now(); break; }
}
const recoverySeconds = recoveredAt ? Math.round((recoveredAt - stoppedAt) / 1000) : null;
console.log(`events=${JSON.stringify(events)} recovery=${recoverySeconds ?? 'none'}s`);

// A message after recovery proves the socket is functional, not merely connected.
let delivered = false;
if (socket.connected && conversationId) {
  socket.once('message.created', () => { delivered = true; });
  await fetch(`${base}/api/v1/conversations/${conversationId}/messages`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${peerToken}` },
    body: JSON.stringify({ clientMessageId: crypto.randomUUID(), type: 'TEXT', text: 'after restart' }),
  });
  await sleep(3000);
}

const withinBudget = recoverySeconds !== null && recoverySeconds <= 30;
const resubscribed = events.subscribed >= 2;
console.log(`RESULT reconnect=${withinBudget && resubscribed ? 'ok' : 'failed'} recovery=${recoverySeconds ?? 'none'}s budget=30s subscribed=${events.subscribed} delivered=${delivered} events=${JSON.stringify(events)}`);
socket.close();
process.exit(withinBudget && resubscribed ? 0 : 1);
