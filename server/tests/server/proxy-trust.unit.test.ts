import { test } from 'node:test';
import assert from 'node:assert/strict';
import type { HTTPMethods } from 'fastify';
import { createApp } from '../../src/bootstrap/app.js';
import { loadConfig } from '../../src/foundation/config.js';

const config = () => loadConfig({
  DATABASE_URL: 'postgres://unused:unused@127.0.0.1:1/messaging_test',
  ACCESS_TOKEN_SECRET: 'proxy-trust-test-secret-at-least-32-bytes',
  // These tests pin the limiter identity, so keep the original per-minute budget.
  RATE_LIMIT_MAX: '100',
});

async function hostWithIpRoute() {
  const host = await createApp({ config: config(), logger: false });
  host.app.get('/proxy-identity', { config: { public: true } }, async request => ({
    ip: request.ip, ips: request.ips,
  }));
  return host;
}

test('explicit none disables proxy trust and ignores loopback forwarding headers', async () => {
  const disabled = config();
  disabled.trustedProxies = [];
  const host = await createApp({ config: disabled, logger: false });
  host.app.get('/proxy-identity', { config: { public: true } }, async request => ({ ip: request.ip, ips: request.ips }));
  try {
    const response = await host.app.inject({
      method: 'GET' as HTTPMethods, url: '/proxy-identity', remoteAddress: '127.0.0.1',
      headers: { 'x-forwarded-for': '203.0.113.9' },
    });
    assert.equal(response.statusCode, 200);
    assert.deepEqual(response.json(), { ip: '127.0.0.1' });
  } finally { await host.app.close(); }
});

test('forged forwarding headers from an untrusted peer cannot choose request identity', async () => {
  const host = await hostWithIpRoute();
  try {
    const response = await host.app.inject({
      method: 'GET' as HTTPMethods, url: '/proxy-identity', remoteAddress: '203.0.113.9',
      headers: { 'x-forwarded-for': '198.51.100.7' },
    });
    assert.equal(response.statusCode, 200);
    assert.deepEqual(response.json(), { ip: '203.0.113.9', ips: ['203.0.113.9'] });
  } finally { await host.app.close(); }
});

test('trusted local proxy uses the rightmost untrusted hop and ignores a forged leftmost value', async () => {
  const host = await hostWithIpRoute();
  try {
    const response = await host.app.inject({
      method: 'GET' as HTTPMethods, url: '/proxy-identity', remoteAddress: '127.0.0.1',
      headers: { 'x-forwarded-for': '198.51.100.7, 203.0.113.9' },
    });
    assert.equal(response.statusCode, 200);
    assert.deepEqual(response.json(), { ip: '203.0.113.9', ips: ['127.0.0.1', '203.0.113.9'] });
  } finally { await host.app.close(); }
});

test('rate-limit identity ignores forged XFF from untrusted peers', async () => {
  const host = await hostWithIpRoute();
  try {
    for (let index = 0; index < 100; index++) {
      const response = await host.app.inject({
        method: 'GET' as HTTPMethods, url: '/health', remoteAddress: '203.0.113.9',
        headers: { 'x-forwarded-for': `198.51.100.${index}` },
      });
      assert.equal(response.statusCode, 200, `request ${index} must share one untrusted identity`);
    }
    const limited = await host.app.inject({
      method: 'GET' as HTTPMethods, url: '/health', remoteAddress: '203.0.113.9',
      headers: { 'x-forwarded-for': '198.51.100.250' },
    });
    assert.equal(limited.statusCode, 429);
  } finally { await host.app.close(); }
});

test('trusted proxy hop gives each forwarded client its own rate-limit bucket', async () => {
  const host = await hostWithIpRoute();
  try {
    for (let index = 0; index < 100; index++) {
      const response = await host.app.inject({
        method: 'GET' as HTTPMethods, url: '/health', remoteAddress: '127.0.0.1',
        headers: { 'x-forwarded-for': '203.0.113.9' },
      });
      assert.equal(response.statusCode, 200, `request ${index} uses client identity`);
    }
    const limited = await host.app.inject({
      method: 'GET' as HTTPMethods, url: '/health', remoteAddress: '127.0.0.1',
      headers: { 'x-forwarded-for': '203.0.113.9' },
    });
    assert.equal(limited.statusCode, 429);
    const otherClient = await host.app.inject({
      method: 'GET' as HTTPMethods, url: '/health', remoteAddress: '127.0.0.1',
      headers: { 'x-forwarded-for': '203.0.113.10' },
    });
    assert.equal(otherClient.statusCode, 200);
  } finally { await host.app.close(); }
});
