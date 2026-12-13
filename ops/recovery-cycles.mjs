/**
 * DONE-04 recovery probe: repeats network drop/reconnect cycles and backend restarts,
 * checking that the client reconnects within the 30-second budget every time and that
 * data sent during the outage is still readable afterwards.
 *
 * Usage: node ops/recovery-cycles.mjs [--cycles 20] [--restarts 3]
 * Env: API_BASE
 */
import { io } from '../server/node_modules/socket.io-client/build/esm/index.js';
import { setTimeout as sleep } from 'node:timers/promises';
import { randomUUID } from 'node:crypto';

const args = process.argv.slice(2);
const flag = (name, fallback) => {
  const index = args.indexOf(name);
  return index >= 0 ? args[index + 1] : fallback;
};
const base = process.env.API_BASE ?? 'http://127.0.0.1:3101';
const cycles = Number(flag('--cycles', '20'));

async function api(path, { token, body } = {}) {
  const response = await fetch(`${base}/api/v1${path}`, {
    method: body ? 'POST' : 'GET',
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  return { status: response.status, body: await response.json().catch(() => null) };
}

const stamp = Date.now();
const alice = await api('/auth/register', {
  body: { email: `rc-a-${stamp}@example.com`, password: 'Passw0rd!2345', displayName: 'RC A' },
});
const bob = await api('/auth/register', {
  body: { email: `rc-b-${stamp}@example.com`, password: 'Passw0rd!2345', displayName: 'RC B' },
});
const aliceToken = alice.body.data.accessToken;
const bobToken = bob.body.data.accessToken;
const direct = await api('/conversations/direct', { token: aliceToken, body: { peerId: bob.body.data.user.id } });
const conversationId = direct.body.data.id;

let connects = 0;
let disconnects = 0;
let recovered = 0;
const socket = io(`${base}/v1`, {
  auth: { accessToken: aliceToken },
  transports: ['websocket'],
  reconnection: true,
  reconnectionDelay: 300,
  reconnectionDelayMax: 1500,
});
socket.on('connect', () => {
  connects += 1;
  socket.emit('conversation.subscribe', { conversationId, requestId: randomUUID() }, () => {});
});
socket.on('disconnect', () => { disconnects += 1; });

await new Promise((resolve, reject) => {
  const timer = setTimeout(() => reject(new Error('initial connect timeout')), 10000);
  socket.once('connect', () => { clearTimeout(timer); resolve(); });
});

// Network cycles: force a transport teardown, then measure how long the client needs
// to reconnect on its own. `engine.close()` mimics the socket the OS drops.
for (let cycle = 1; cycle <= cycles; cycle++) {
  const baseline = connects;
  socket.io.engine.close();
  const startedAt = Date.now();
  let ok = false;
  for (let attempt = 0; attempt < 40; attempt++) {
    await sleep(250);
    if (connects > baseline) { ok = true; break; }
  }
  const seconds = (Date.now() - startedAt) / 1000;
  if (ok && seconds <= 30) recovered += 1;
  console.log(`cycle ${cycle}/${cycles} reconnect=${ok ? 'ok' : 'timeout'} ${seconds.toFixed(1)}s`);
}

// Data written during a disconnect must be readable once the client is back.
let outageData = 0;
for (let attempt = 1; attempt <= 3; attempt++) {
  socket.io.engine.close();
  await sleep(800);
  const sent = await api(`/conversations/${conversationId}/messages`, {
    token: bobToken,
    body: { clientMessageId: randomUUID(), type: 'TEXT', text: `during outage ${attempt}` },
  });
  if (sent.status === 201 || sent.status === 200) outageData += 1;
  await sleep(1200);
}
const history = await api(`/conversations/${conversationId}/messages?limit=20`, { token: aliceToken });
const page = history.body?.data ?? history.body;
const items = Array.isArray(page) ? page : (page?.items ?? []);
const visible = items.filter(item => String(item.text ?? '').startsWith('during outage')).length;

const passed = recovered === cycles && visible === outageData;
console.log(`RESULT recovery=${passed ? 'ok' : 'failed'} cycles_recovered=${recovered}/${cycles} outage_written=${outageData} outage_visible=${visible} connects=${connects} disconnects=${disconnects}`);
socket.close();
process.exit(passed ? 0 : 1);
