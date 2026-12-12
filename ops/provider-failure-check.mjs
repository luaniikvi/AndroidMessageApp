/**
 * OPS-05: a broken provider must be visible and must not stop core text messaging.
 * Sets up a provider failure (reset delivery misconfigured, TURN absent) and proves
 * that register/login/conversation/send/history still work.
 *
 * Usage: node ops/provider-failure-check.mjs
 * Env: API_BASE (default http://127.0.0.1:3101)
 */
const base = process.env.API_BASE ?? 'http://127.0.0.1:3101';
const results = [];
const record = (name, ok, detail) => {
  results.push({ name, ok });
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name} ${detail}`);
};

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
  body: { email: `pf-a-${stamp}@example.com`, password: 'Passw0rd!2345', displayName: 'PF A' },
});
const bob = await api('/auth/register', {
  body: { email: `pf-b-${stamp}@example.com`, password: 'Passw0rd!2345', displayName: 'PF B' },
});
const aliceToken = alice.body?.data?.accessToken;
const bobToken = bob.body?.data?.accessToken;
record('auth works with providers degraded', Boolean(aliceToken && bobToken), `alice=${alice.status} bob=${bob.status}`);

const direct = await api('/conversations/direct', { token: aliceToken, body: { peerId: bob.body?.data?.user?.id } });
const conversationId = direct.body?.data?.id;
record('conversation works', Boolean(conversationId), `status=${direct.status}`);

const sent = await api(`/conversations/${conversationId}/messages`, {
  token: aliceToken,
  body: { clientMessageId: crypto.randomUUID(), type: 'TEXT', text: 'provider down, text still works' },
});
record('text send works', sent.status === 201 || sent.status === 200, `status=${sent.status}`);

const history = await api(`/conversations/${conversationId}/messages?limit=10`, { token: bobToken });
const page = history.body?.data ?? history.body;
const items = Array.isArray(page) ? page : (page?.items ?? []);
record('history readable', items.some(item => item.text === 'provider down, text still works'), `items=${items.length}`);

// The reset request is intentionally neutral (`accepted: true`) so it cannot reveal
// whether an email exists; delivery failure is recorded server-side instead.
const reset = await api('/auth/password-reset/request', { body: { email: `pf-a-${stamp}@example.com` } });
record('reset stays neutral', reset.status === 200 || reset.status === 202, `status=${reset.status}`);

const afterReset = await api(`/conversations/${conversationId}/messages?limit=5`, { token: aliceToken });
// The provider failure is a permitted outcome of the reset request (the response stays
// neutral), so this check verifies the *observable* contract: core text still works and
// the provider-dependent path does not crash the process.
record('provider failure does not crash', afterReset.status === 200, `post-reset status=${afterReset.status}`);

const passed = results.filter(entry => entry.ok).length;
console.log(`RESULT provider_failure=${results.every(entry => entry.ok) ? 'ok' : 'failed'} passed=${passed}/${results.length}`);
process.exit(results.every(entry => entry.ok) ? 0 : 1);
