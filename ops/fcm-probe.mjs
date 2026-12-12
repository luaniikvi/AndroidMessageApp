/**
 * Verifies the real FCM credential path: mints an OAuth token from the service
 * account and confirms the FCM v1 API accepts the project (probe call, no device).
 *
 * Usage: node ops/fcm-probe.mjs
 * Env: FCM_SERVICE_ACCOUNT_FILE or FCM_PROJECT_ID + ops/fcm-service-account.json
 */
import { pathToFileURL } from 'node:url';
import { existsSync } from 'node:fs';

const credentialsFile = process.env.FCM_SERVICE_ACCOUNT_FILE ?? 'ops/fcm-service-account.json';
if (!existsSync(credentialsFile)) {
  console.log(`RESULT fcm=failed reason=missing service account at ${credentialsFile}`);
  process.exit(1);
}
const projectId = process.env.FCM_PROJECT_ID
  ?? JSON.parse(await (await import('node:fs/promises')).readFile(credentialsFile, 'utf8')).project_id;

const { createAccessTokenProvider } = await import(pathToFileURL('ops/fcm-token-provider.mjs').href);
let token;
const startedMint = Date.now();
try {
  token = await createAccessTokenProvider({ credentialsFile })();
} catch (error) {
  console.log(`RESULT fcm=failed stage=token message=${String(error.message).slice(0, 80)}`);
  process.exit(1);
}
const mintMs = Date.now() - startedMint;
console.log(`token ok len=${token.length} minted_in=${mintMs}ms project=${projectId}`);

// A send with a deliberately invalid device token must be rejected with 404/400
// (INVALID_ARGUMENT/UNREGISTERED), which proves auth+project routing work.
const response = await fetch(`https://fcm.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/messages:send`, {
  method: 'POST',
  headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
  body: JSON.stringify({ message: { token: 'probe-invalid-token', data: { type: 'probe' } } }),
});
const body = await response.text();
let code = null;
try { code = JSON.parse(body)?.error?.status ?? null; } catch { code = null; }
// 403 here means the OAuth scope/project is wrong; 400/404 means auth is correct and
// only the fake device token was rejected, which is the expected outcome.
const authOk = response.status === 400 || response.status === 404;
console.log(`send status=${response.status} code=${code ?? 'n/a'} body=${body.slice(0, 120).replace(/\s+/g, ' ')}`);
console.log(`RESULT fcm=${authOk ? 'ok' : 'failed'} auth_ok=${authOk} mint_ms=${mintMs}`);
process.exit(authOk ? 0 : 1);
