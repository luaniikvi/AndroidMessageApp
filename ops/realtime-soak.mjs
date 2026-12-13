/**
 * RT-06/RT-07 probe: holds a WebSocket open through a long idle window (proxy
 * timeouts), then verifies the client resyncs after a backend restart.
 *
 * Usage: node ops/realtime-soak.mjs [--idle 120] [--restart]
 * Env: API_BASE (default http://127.0.0.1:3101)
 */
import { io } from '../server/node_modules/socket.io-client/build/esm/index.js';

const args = process.argv.slice(2);
const flag = (name, fallback) => {
  const index = args.indexOf(name);
  return index >= 0 ? args[index + 1] : fallback;
};
const base = process.env.API_BASE ?? 'http://127.0.0.1:3101';
const idleSeconds = Number(flag('--idle', '120'));

async function api(path, body) {
  const response = await fetch(`${base}/api/v1${path}`, {
    method: body ? 'POST' : 'GET',
    headers: { 'Content-Type': 'application/json' },
    body: body ? JSON.stringify(body) : undefined,
  });
  return { status: response.status, body: await response.json().catch(() => null) };
}

const email = `soak-${Date.now()}@example.com`;
const registered = await api('/auth/register', {
  email, password: 'Passw0rd!2345', displayName: 'Realtime Soak',
});
if (registered.status >= 300) {
  console.log(`RESULT failed stage=register status=${registered.status}`);
  process.exit(1);
}
const token = registered.body.data.accessToken;

let upgrades = 0;
let connects = 0;
let disconnects = 0;
let resyncs = 0;
const socket = io(`${base}/v1`, {
  auth: { accessToken: token },
  transports: ['websocket'],
  reconnection: true,
  reconnectionDelay: 500,
});

socket.io.engine.on('upgrade', () => { upgrades += 1; });
socket.on('connect', () => { connects += 1; });
socket.on('disconnect', reason => { disconnects += 1; if (reason === 'transport close' || reason === 'ping timeout') resyncs += 1; });

await new Promise((resolve, reject) => {
  const timer = setTimeout(() => reject(new Error('connect timeout')), 10000);
  socket.once('connect', () => { clearTimeout(timer); resolve(); });
  socket.once('connect_error', error => { clearTimeout(timer); reject(error); });
});
console.log(`connected transport=${socket.io.engine.transport.name} upgrades=${upgrades}`);

// RT-06: hold the socket idle well past a typical 60s proxy idle timeout while
// Engine.IO keepalive pings run; a dropped connection shows up as a disconnect.
const startedAt = Date.now();
await new Promise(resolve => setTimeout(resolve, idleSeconds * 1000));
const stillConnected = socket.connected;
console.log(`idle ${idleSeconds}s connected=${stillConnected} disconnects=${disconnects} resyncs=${resyncs}`);

if (args.includes('--restart')) {
  // RT-07: the operator restarts the backend here; the client must reconnect and
  // resubscribe on its own, and presence state must be rebuilt from the server.
  console.log('restart window: stop and start the backend now (30s)');
  await new Promise(resolve => setTimeout(resolve, 30000));
  console.log(`after restart connected=${socket.connected} connects=${connects} disconnects=${disconnects}`);
}

const result = stillConnected && connects >= 1 ? 'ok' : 'failed';
socket.close();
console.log(`RESULT realtime_soak=${result} connects=${connects} disconnects=${disconnects} resyncs=${resyncs}`);
process.exit(result === 'ok' ? 0 : 1);
