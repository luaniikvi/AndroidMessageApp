import { createSign } from 'node:crypto';
import { readFile } from 'node:fs/promises';



const SCOPE = 'https://www.googleapis.com/auth/firebase.messaging';
const TOKEN_URL = 'https://oauth2.googleapis.com/token';
const DEFAULT_TTL_SECONDS = 3600;



/**
 * Builds a `createAccessTokenProvider()` factory for `PUSH_PROVIDER=fcm`.
 *
 * `provider.ts` imports this module and calls `createAccessTokenProvider()`; the
 * returned function yields a short-lived OAuth token for the FCM v1 API. The key
 * file path comes from `FCM_SERVICE_ACCOUNT_FILE`, so the private key never enters
 * `Config`, logs, or the checked-in repo (`ops/fcm-service-account.json` is ignored).
 *
 * @param {object} [options]
 * @param {string} [options.credentialsFile] Path to a Google service account JSON.
 * @param {typeof fetch} [options.fetchImpl] Injectable HTTP client for tests.
 * @param {() => number} [options.clock] Injectable clock for tests.
 * @param {number} [options.refreshWindowMs] Renew this long before expiry.
 * @returns {() => Promise<string>} Minted OAuth access token.
 */
export function createAccessTokenProvider({
  credentialsFile = process.env.FCM_SERVICE_ACCOUNT_FILE,
  fetchImpl = fetch,
  clock = () => Date.now(),
  refreshWindowMs = 60_000,
} = {}) {
  if (!credentialsFile?.trim()) {
    throw new Error('FCM_SERVICE_ACCOUNT_FILE must point at a service account JSON');
  }
  /** @type {{ value: string, expiresAtMs: number } | null} */
  let cached = null;
  /** @type {Promise<{ value: string, expiresAtMs: number }> | null} */
  let inFlight = null;

  // Avoids a token request per push when many devices are fanned out at once.
  async function mint() {
    if (cached && cached.expiresAtMs - refreshWindowMs > clock()) return cached;
    if (inFlight) return inFlight;
    inFlight = (async () => {
      const raw = await readFile(credentialsFile, 'utf8');
      /** @type {{ client_email?: string, private_key?: string }} */
      const account = JSON.parse(raw);
      if (!account.client_email?.trim() || !account.private_key?.trim()) {
        throw new Error('Service account JSON is missing client_email or private_key');

      }
      const issuedAt = Math.floor(clock() / 1000);
      const header = Buffer.from(JSON.stringify({ alg: 'RS256', typ: 'JWT' })).toString('base64url');
      const claims = Buffer.from(JSON.stringify({
        iss: account.client_email,
        scope: SCOPE,
        aud: TOKEN_URL,
        iat: issuedAt,
        exp: issuedAt + DEFAULT_TTL_SECONDS,
      })).toString('base64url');
      const signature = createSign('RSA-SHA256')
        .update(`${header}.${claims}`)
        .sign(account.private_key)
        .toString('base64url');
      const response = await fetchImpl(TOKEN_URL, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({
          grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
          assertion: `${header}.${claims}.${signature}`,
        }).toString(),
      });
      // The error body can echo the assertion, so only the status is surfaced.
      if (!response.ok) throw new Error(`OAuth token request failed: ${response.status}`);
      const payload = await response.json();
      if (typeof payload.access_token !== 'string' || !payload.access_token.trim()) {
        throw new Error('OAuth token response did not contain access_token');
      }
      const lifetimeSeconds = Number(payload.expires_in);
      const ttlMs = Number.isFinite(lifetimeSeconds) && lifetimeSeconds > 0
        ? lifetimeSeconds * 1000
        : DEFAULT_TTL_SECONDS * 1000;
      cached = { value: payload.access_token, expiresAtMs: clock() + ttlMs };
      return cached;
    })();
    try {
      return await inFlight;
    } finally {
      inFlight = null;
    }
  }

  return async () => (await mint()).value;
}
