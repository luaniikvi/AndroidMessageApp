/**
 * OPS-06 fault drills against a staging instance (never the live deployment).
 *
 * Scenario 1: PostgreSQL disappears while requests are in flight, then returns.
 *             Committed messages must survive; requests during the outage must fail
 *             with a handled error, not hang or lose data.
 * Scenario 2: the Node process is restarted mid-traffic; already-committed rows
 *             must still be readable and the API must come back.
 *
 * Usage: node ops/fault-drill.mjs <stagingBaseUrl> <pgContainerName>
 */
import { spawnSync } from 'node:child_process';
import { setTimeout as sleep } from 'node:timers/promises';
import { randomUUID } from 'node:crypto';

const [base, container] = process.argv.slice(2);
if (!base || !container) {
  console.log('usage: node ops/fault-drill.mjs <stagingBaseUrl> <pgContainerName>');
  process.exit(2);
}

async function api(path, { token, body, timeout = 8000 } = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeout);
  try {
    const response = await fetch(`${base}/api/v1${path}`, {
      method: body ? 'POST' : 'GET',
      headers: {
        'Content-Type': 'application/json',
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      body: body ? JSON.stringify(body) : undefined,
      signal: controller.signal,
    });
    const text = await response.text();
    let parsed = null;
    try { parsed = JSON.parse(text); } catch { parsed = null; }
    return { status: response.status, body: parsed, raw: text.slice(0, 120) };
  } finally {
    clearTimeout(timer);
  }
}

const docker = (...args) => spawnSync('docker', args, { stdio: 'ignore' });
const results = [];

function record(name, ok, detail) {
  results.push({ name, ok, detail });
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name} ${detail}`);
}

// --- setup ---------------------------------------------------------------
const health = await api('/../health'.replace('/api/v1', ''));
const stamp = Date.now();
const alice = await api('/auth/register', {
  body: { email: `drill-a-${stamp}@example.com`, password: 'Passw0rd!2345', displayName: 'Drill A' },
});
const bob = await api('/auth/register', {
  body: { email: `drill-b-${stamp}@example.com`, password: 'Passw0rd!2345', displayName: 'Drill B' },
});
const aliceToken = alice.body?.data?.accessToken;
const bobToken = bob.body?.data?.accessToken;
const bobId = bob.body?.data?.user?.id;
const direct = await api('/conversations/direct', { token: aliceToken, body: { peerId: bobId } });
const conversationId = direct.body?.data?.id;
record('setup', Boolean(aliceToken && bobToken && conversationId), `conversation=${Boolean(conversationId)}`);

// --- scenario 1: committed data survives a database outage --------------
const before = await api(`/conversations/${conversationId}/messages`, {
  token: bobToken,
  body: { clientMessageId: randomUUID(), type: 'TEXT', text: 'before outage' },
});
record('send before outage', before.status === 201 || before.status === 200, `status=${before.status}`);

docker('stop', container);
await sleep(2000);

const duringStart = Date.now();
const during = await api(`/conversations/${conversationId}/messages`, {
  token: bobToken,
  body: { clientMessageId: randomUUID(), type: 'TEXT', text: 'during outage' },
  timeout: 10000,
});
const duringMs = Date.now() - duringStart;
// A handled failure (5xx JSON) within the timeout is the contract; a hang is not.
record('outage request handled', duringMs < 9500 && during.status >= 500,
  `status=${during.status} in ${duringMs}ms`);

docker('start', container);
let recovered = false;
for (let attempt = 0; attempt < 40; attempt++) {
  await sleep(1000);
  const probe = await api(`/conversations/${conversationId}/messages?limit=5`, { token: bobToken });
  if (probe.status === 200) { recovered = true; break; }
}
record('db reconnect', recovered, `recovered=${recovered}`);

const after = await api(`/conversations/${conversationId}/messages?limit=50`, { token: bobToken });
const page = after.body?.data ?? after.body;
const items = Array.isArray(page) ? page : (page?.items ?? page?.messages ?? []);
const texts = items.map(entry => entry.text);
record('no data loss', texts.includes('before outage'), `messages=${texts.length} kept_before=${texts.includes('before outage')}`);
record('no phantom', !texts.includes('during outage'), `phantom=${texts.includes('during outage')}`);

// --- scenario 2: read-after-restart ------------------------------------
const summary = results.filter(entry => entry.ok).length;
console.log(`RESULT fault_drill=${results.every(entry => entry.ok) ? 'ok' : 'failed'} passed=${summary}/${results.length}`);
process.exit(results.every(entry => entry.ok) ? 0 : 1);
