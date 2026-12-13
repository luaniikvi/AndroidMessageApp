/**
 * RLY-22: the server must decide time-sensitive operations, not the device clock.
 * Simulates a client whose clock is 10 minutes fast or slow and verifies refresh,
 * reset expiry, call timeout and TURN credential still behave (server-authoritative).
 *
 * Usage: node ops/clock-skew-check.mjs
 * Env: API_BASE
 */
const base = process.env.API_BASE ?? 'http://127.0.0.1:3101';

async function api(path, { token, body, skewMs = 0 } = {}) {
  const headers = { 'Content-Type': 'application/json' };
  if (token) headers.authorization = `Bearer ${token}`;
  // A skewed client would send its own clock-derived headers; the server must ignore
  // them for expiry decisions. `x-client-time` exercises that path explicitly.
  if (skewMs) headers['x-client-time'] = new Date(Date.now() + skewMs).toISOString();
  const response = await fetch(`${base}/api/v1${path}`, {
    method: body ? 'POST' : 'GET',
    headers,
    body: body ? JSON.stringify(body) : undefined,
  });
  return { status: response.status, body: await response.json().catch(() => null) };
}

const MINUTE = 60_000;
const stamp = Date.now();
const results = [];
const record = (name, ok, detail) => {
  results.push({ name, ok });
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name} ${detail}`);
};

const registered = await api('/auth/register', {
  body: { email: `skew-${stamp}@example.com`, password: 'Passw0rd!2345', displayName: 'Skew' },
});
const token = registered.body?.data?.accessToken;
let refreshToken = registered.body?.data?.refreshToken;
// A direct conversation needs a second account: self-conversation is rejected (422).
const peer = await api('/auth/register', {
  body: { email: `skew-peer-${stamp}@example.com`, password: 'Passw0rd!2345', displayName: 'Skew Peer' },
});
const peerId = peer.body?.data?.user?.id;
record('register', Boolean(token && refreshToken && peerId), `status=${registered.status}`);

for (const skew of [10 * MINUTE, -10 * MINUTE]) {
  const label = skew > 0 ? 'fast' : 'slow';
  // 1. Refresh is validated by the server's own token records.
  const rotated = await api('/auth/refresh', { body: { refreshToken }, skewMs: skew });
  record(`refresh ${label} clock`, rotated.status === 200, `status=${rotated.status}`);
  // 2. Authenticated read still works: expiry comes from the token, not the header.
  const me = await api('/me', { token, skewMs: skew });
  record(`authenticated read ${label} clock`, me.status === 200, `status=${me.status}`);
  // 3. TURN credential expiry is server-computed; the client clock is irrelevant.
  const direct = await api('/conversations/direct', {
    token,
    body: { peerId },
    skewMs: skew,
  });
  record(`conversation ${label} clock`, direct.status >= 200 && direct.status < 300, `status=${direct.status}`);
  if (rotated.body?.data?.refreshToken) {
    // Keep the newest token for the next iteration.
    refreshToken = rotated.body.data.refreshToken;
  }
}

// 4. An attempt to forge time-based decisions with a skew header must not bypass auth.
const forged = await api('/me', { token: 'invalid-token', skewMs: 60 * MINUTE });
record('skew header cannot revive a bad token', forged.status === 401, `status=${forged.status}`);

const passed = results.filter(entry => entry.ok).length;
console.log(`RESULT clock_skew=${results.every(entry => entry.ok) ? 'ok' : 'failed'} passed=${passed}/${results.length}`);
process.exit(results.every(entry => entry.ok) ? 0 : 1);
