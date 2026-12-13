/**
 * End-to-end FCM path without a phone: registers a user, stores a device token, sends
 * a message and inspects the push outbox outcome. A rejected token must be classified
 * (unregistered/dead), not crash the worker — that is PUSH-08 behaviour.
 *
 * Usage: node ops/fcm-outbox-check.mjs
 * Env: API_BASE
 */
const base = process.env.API_BASE ?? 'http://127.0.0.1:3101';
const stamp = Date.now();
const results = [];
const record = (name, ok, detail) => {
  results.push({ ok });
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name} ${detail}`);
};

async function api(path, { token, body, method } = {}) {
  const response = await fetch(`${base}/api/v1${path}`, {
    method: method ?? (body ? 'POST' : 'GET'),
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  return { status: response.status, body: await response.json().catch(() => null) };
}

const alice = await api('/auth/register', {
  body: { email: `fcm-a-${stamp}@example.com`, password: 'Passw0rd!2345', displayName: 'FCM A' },
});
const bob = await api('/auth/register', {
  body: { email: `fcm-b-${stamp}@example.com`, password: 'Passw0rd!2345', displayName: 'FCM B' },
});
const aliceToken = alice.body?.data?.accessToken;
const bobToken = bob.body?.data?.accessToken;
const bobId = bob.body?.data?.user?.id;
record('register both', Boolean(aliceToken && bobToken), `a=${alice.status} b=${bob.status}`);

// A syntactically valid but non-existent FCM token: the provider must reject it and the
// outbox must record a failure class rather than retrying forever.
const installationId = crypto.randomUUID();
const device = await api(`/devices/${installationId}`, {
  method: 'PUT',
  token: bobToken,
  body: { platform: 'ANDROID', pushToken: 'probe-invalid-fcm-token-' + stamp, notificationsEnabled: true },
});
record('device registered', device.status < 300, `status=${device.status}`);

const direct = await api('/conversations/direct', { token: aliceToken, body: { peerId: bobId } });
const conversationId = direct.body?.data?.id;
record('conversation', Boolean(conversationId), `status=${direct.status}`);

const sent = await api(`/conversations/${conversationId}/messages`, {
  token: aliceToken,
  body: { clientMessageId: crypto.randomUUID(), type: 'TEXT', text: 'push path probe' },
});
record('message send', sent.status === 201 || sent.status === 200, `status=${sent.status}`);

// The worker runs every second; give it a couple of passes to classify the token.
await new Promise(resolve => setTimeout(resolve, 5000));
console.log('CHECK the outbox with:');
console.log('  docker exec android-app-server-postgres psql -U messaging_app -d messaging_dev -At \\');
console.log(`    -c "SELECT status,last_error FROM messaging.push_outbox ORDER BY updated_at DESC LIMIT 3"`);
console.log(`installation=${installationId}`);

const passed = results.filter(entry => entry.ok).length;
console.log(`RESULT fcm_outbox_setup=${results.every(entry => entry.ok) ? 'ok' : 'failed'} passed=${passed}/${results.length}`);
process.exit(results.every(entry => entry.ok) ? 0 : 1);
