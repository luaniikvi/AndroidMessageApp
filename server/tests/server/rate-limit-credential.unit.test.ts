import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createApp } from '../../src/bootstrap/app.js';
import { loadConfig } from '../../src/foundation/config.js';

// Every client reaches the deployment through one tunnel address, so a per-address budget made
// one account's chat traffic answer 429 to every other request on the device.
const config = () => loadConfig({
  DATABASE_URL: 'postgres://unused:unused@127.0.0.1:1/messaging_test',
  ACCESS_TOKEN_SECRET: 'credential-bucket-test-secret-32-bytes',
  RATE_LIMIT_MAX: '5',
});

test('authenticated requests get their own budget instead of sharing the tunnel address', async () => {
  const host = await createApp({ config: config(), logger: false });
  // Non-public route: the limiter runs on onRequest, before authentication, so a 401 still
  // consumes the credential's budget and isolates the keying behaviour being asserted.
  host.app.get('/private-ping', async () => ({ ok: true }));
  try {
    const hit = async (token: string) => host.app.inject({
      url: '/private-ping', remoteAddress: '172.22.0.1',
      headers: { authorization: `Bearer ${token}` },
    });
    for (let i = 0; i < 5; i++) assert.equal((await hit('token-a')).statusCode, 401);
    const limited = await hit('token-a');
    assert.equal(limited.statusCode, 429);
    assert.equal(limited.json().error.code, 'RATE_LIMITED');
    // A second credential on the very same tunnel address is unaffected.
    assert.equal((await hit('token-b')).statusCode, 401);
    // The raw token never becomes the limiter key.
    assert.ok(!JSON.stringify(limited.headers).includes('token-a'));
  } finally { await host.app.close(); }
});

test('requests without a bearer token still share the address budget', async () => {
  const host = await createApp({ config: config(), logger: false });
  try {
    const hit = async () => host.app.inject({ url: '/health', remoteAddress: '203.0.113.9' });
    for (let i = 0; i < 5; i++) assert.equal((await hit()).statusCode, 200);
    assert.equal((await hit()).statusCode, 429);
  } finally { await host.app.close(); }
});

test('a forged bearer value cannot create a fresh budget on a public route', async () => {
  const host = await createApp({ config: config(), logger: false });
  try {
    const hit = async (token: string) => host.app.inject({
      method: 'POST', url: '/api/v1/auth/login', remoteAddress: '203.0.113.20',
      headers: { authorization: `Bearer ${token}` },
      payload: { email: 'nobody@example.invalid', password: 'not-a-real-password' },
    });
    let limited = 0;
    // Public routes keep their own 20/min ceiling; rotating forged tokens must still hit it.
    for (let i = 0; i < 40 && limited === 0; i++) {
      const response = await hit(`forged-${i}`);
      if (response.statusCode === 429) limited = response.statusCode;
    }
    assert.equal(limited, 429);
  } finally { await host.app.close(); }
});
