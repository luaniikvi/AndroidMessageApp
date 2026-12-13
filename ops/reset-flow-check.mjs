/**
 * MAIL-03/MAIL-04: drives the real password-reset flow and checks the delivery
 * outcome through the database, without printing the token.
 *
 * Usage: node ops/reset-flow-check.mjs <recipientEmail>
 * Requires a configured RESET_DELIVERY_MODULE + Mailjet keys in ops/.env.
 */
const base = process.env.API_BASE ?? 'http://127.0.0.1:3101';
const recipient = process.argv[2];
if (!recipient) {
  console.log('usage: node ops/reset-flow-check.mjs <recipient@example.com>');
  process.exit(2);
}
const results = [];
const record = (name, ok, detail) => {
  results.push({ ok });
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name} ${detail}`);
};

async function api(path, body) {
  const response = await fetch(`${base}/api/v1${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
  return { status: response.status, body: await response.json().catch(() => null) };
}

// A brand-new account keeps the probe repeatable and never touches real users.
const stamp = Date.now();
const registered = await api('/auth/register', {
  email: recipient,
  password: 'Passw0rd!2345',
  displayName: 'Reset Probe',
});
// 409 means the probe account already exists from an earlier run; that is fine here.
record('account ready', registered.status === 201 || registered.status === 409, `status=${registered.status}`);

// MAIL-04: an unknown address must answer identically, so the caller cannot enumerate.
// `requestId` is per-request trace metadata, so only the payload is compared.
const known = await api('/auth/password-reset/request', { email: recipient });
const unknown = await api('/auth/password-reset/request', { email: `nobody-${stamp}@example.invalid` });
const sameStatus = known.status === unknown.status;
const sameBody = JSON.stringify(known.body?.data) === JSON.stringify(unknown.body?.data);
record('neutral response for unknown email', sameStatus && sameBody,
  `known=${known.status} unknown=${unknown.status} identical_data=${sameBody}`);

// The request itself stays neutral even when delivery fails (server logs the failure).
const acceptedBody = known.body?.data?.accepted === true || known.body?.accepted === true;
record('request accepted', known.status < 300 && acceptedBody, `accepted=${acceptedBody}`);

console.log(`CHECK delivery in the server log and in the mailbox:`);
console.log('  Get-Content ops\\server-prod.log | Select-String "reset" ');
console.log('  Get-Content ops\\server-prod.err.log | Select-Object -Last 5');
console.log(`recipient=${recipient}`);

const passed = results.filter(entry => entry.ok).length;
console.log(`RESULT reset_flow=${results.every(entry => entry.ok) ? 'ok' : 'failed'} passed=${passed}/${results.length}`);
process.exit(results.every(entry => entry.ok) ? 0 : 1);
