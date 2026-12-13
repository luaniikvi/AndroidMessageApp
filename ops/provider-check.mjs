/**
 * Verifies TURN wiring end to end on a running server: creates a direct call,
 * fetches `/calls/{id}/ice-config`, then proves the returned credential actually
 * allocates a relay on coturn. Tokens and credentials are never printed.
 *
 * Usage: node ops/provider-check.mjs <accessToken> <peerUserId>
 * Env: API_BASE, TURN_URLS (must match server TURN_URLS)
 */
import { spawn } from 'node:child_process';
import { randomUUID } from 'node:crypto';

const base = process.env.API_BASE ?? 'http://127.0.0.1:3101/api/v1';
const [token, peer] = process.argv.slice(2);
if (!token || !peer) {
  console.log('usage: node ops/provider-check.mjs <accessToken> <peerUserId>');
  process.exit(2);
}
const headers = { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' };

async function call(path, init = {}) {
  const response = await fetch(`${base}${path}`, { ...init, headers: { ...headers, ...init.headers } });
  const text = await response.text();
  let body = null;
  try { body = JSON.parse(text); } catch { body = null; }
  if (process.env.PROVIDER_DEBUG === '1' && response.status >= 400) {
    console.log(`debug ${path} ${response.status} ${text.slice(0, 300)}`);
  }
  return { status: response.status, body };
}

// 1. A direct conversation is required before a call can reference it.
const conversation = await call('/conversations/direct', {
  method: 'POST',
  body: JSON.stringify({ peerId: peer }),
});
const conversationId = conversation.body?.data?.id ?? conversation.body?.id;
if (!conversationId) {
  console.log(`RESULT conversation=failed status=${conversation.status} code=${conversation.body?.error?.code ?? 'unknown'}`);
  process.exit(1);
}

// 2. Create the call and read the ICE configuration the client would receive.
const created = await call('/calls', {
  method: 'POST',
  body: JSON.stringify({ conversationId, mode: 'AUDIO', clientRequestId: randomUUID() }),
});
let callId = created.body?.data?.id ?? created.body?.id;
if (!callId && created.status === 409) {
  // A previous probe may still hold a RINGING call; reuse it so the ICE check runs.
  const history = await call('/calls?limit=5');
  const active = (history.body?.data ?? history.body ?? []).find(entry => entry.state === 'RINGING');
  callId = active?.id;
}
if (!callId) {
  console.log(`RESULT call=failed status=${created.status} code=${created.body?.error?.code ?? 'unknown'}`);
  process.exit(1);
}
const ice = await call(`/calls/${callId}/ice-config`);
const config = ice.body?.data ?? ice.body;
const turn = config?.iceServers?.find(server => JSON.stringify(server.urls).includes('turn:'));
if (!turn) {
  console.log(`RESULT ice=failed status=${ice.status} reason=no turn entry`);
  process.exit(1);
}
const urls = Array.isArray(turn.urls) ? turn.urls : [turn.urls];
console.log(`ice ok call=${callId.slice(0, 8)} entries=${config.iceServers.length} urls=${urls.length} ttl=${config.expiresAt}`);

// 3. The signed credential must be accepted by the relay itself.
process.env.TURN_URLS = urls[0];
process.env.TURN_SECRET = '';
const child = spawn(process.execPath, ['ops/turn-check.mjs'], {
  env: { ...process.env, TURN_URLS: urls[0], TURN_USERNAME: turn.username, TURN_CREDENTIAL: turn.credential },
  stdio: 'inherit',
});
child.on('exit', code => {
  console.log(`RESULT provider_check=${code === 0 ? 'ok' : 'failed'}`);
  process.exit(code ?? 1);
});
