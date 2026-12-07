import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { Ajv } from 'ajv';
import addFormats from 'ajv-formats';
import { loadSpecification } from '../../src/domain/specification.js';
import { createTestHost } from './test-host.js';
import { ids } from '../../../scripts/db/demo.js';

interface Fixture {
  operationId: string;
  request: { method: string; path: string; body?: object; query?: Record<string, string | number | boolean> };
  contractSuccess: { status: number; body: { data: unknown; requestId: string } };
  baselineError: { status: number; body: object };
}
const fixtures: Fixture[] = JSON.parse(await readFile('../contracts/fixtures/domain/http.json', 'utf8'));
test('every N1 endpoint has valid schema, success/null/error fixture and authenticated baseline provider', async t => {
  const spec = await loadSpecification();
  const ajv = new Ajv({ strict: false });
  addFormats.default(ajv);
  ajv.addSchema(spec.common); ajv.addSchema(spec.domain);
  const scenarios: { schema: string; value: unknown }[] = JSON.parse(await readFile('../contracts/fixtures/domain/scenarios.json', 'utf8'));
  for (const scenario of scenarios) {
    assert.ok(ajv.validate({ $ref: `https://chianv.local/contracts/domain/schema.json#/$defs/${scenario.schema}` }, scenario.value), JSON.stringify(ajv.errors));
  }
  const { app, auth, callSignaling } = await createTestHost();
  const authorization = `Bearer ${await auth.issue({ userId: ids.alice, sessionId: ids.bob }, 900)}`;
  try {
    await app.ready();
    for (const operation of spec.operations) await t.test(operation.operationId, async () => {
      const fixture = fixtures.find(item => item.operationId === operation.operationId)!;
      assert.ok(fixture);
      const valid = ajv.compile({ $ref: `https://chianv.local/contracts/domain/schema.json#/$defs/${operation.response}` });
      assert.ok(valid(fixture.contractSuccess.body.data), JSON.stringify(valid.errors));
      assert.ok(ajv.validate({ $ref: 'https://chianv.local/contracts/common/schema.json#/$defs/Error' }, fixture.baselineError.body));
      const url = `${fixture.request.path}?${new URLSearchParams(Object.entries(fixture.request.query ?? {}).map(([key, value]) => [key, String(value)]))}`;
      const response = await app.inject({ method: operation.method, url: `/api/v1${url}`, payload: fixture.request.body, headers: { authorization } });
      assert.equal(response.statusCode, 503, response.body);
      assert.equal(response.json().error.code, 'SERVICE_UNAVAILABLE');
      assert.ok(ajv.validate({ $ref: 'https://chianv.local/contracts/common/schema.json#/$defs/Error' }, response.json()));
      if (!operation.public) {
        const unauthenticated = await app.inject({ method: operation.method, url: `/api/v1${url}`, payload: fixture.request.body });
        assert.equal(unauthenticated.statusCode, 401);
      }
    });
    await assert.rejects(callSignaling.authorizeAndRoute({ userId: ids.outsider, sessionId: ids.bob }, { requestId: 'req', signalId: ids.alice, callId: ids.direct, negotiationId: ids.group, type: 'OFFER', sdp: 'test' }), { code: 'SERVICE_UNAVAILABLE' });
  } finally { await app.close(); }
});
test('validation rejects actor spoofing, whitespace, invalid UUID, empty patch, malformed JSON; health envelope and rate limit', async () => {
  const { app, auth } = await createTestHost();
  const authorization = `Bearer ${await auth.issue({ userId: ids.alice, sessionId: ids.bob }, 900)}`;
  try {
    for (const payload of [
      { email: 'a@example.invalid', password: '12345678', displayName: '   ' },
      { email: 'a@example.invalid', password: 'short', displayName: 'A' },
      { email: 'a@example.invalid', password: 12345678, displayName: 'A' },
      { email: 'a@example.invalid', password: '12345678', displayName: 'A', userId: ids.outsider },
    ]) assert.equal((await app.inject({ method: 'POST', url: '/api/v1/auth/register', payload })).statusCode, 422);
    assert.equal((await app.inject({ method: 'PATCH', url: '/api/v1/me', payload: {}, headers: { authorization } })).statusCode, 422);
    assert.equal((await app.inject({ method: 'GET', url: '/api/v1/users/not-uuid', headers: { authorization } })).statusCode, 422);
    assert.equal((await app.inject({ method: 'POST', url: '/api/v1/auth/login', payload: '{bad', headers: { 'content-type': 'application/json' } })).statusCode, 400);
    assert.equal((await app.inject('/health')).json().data.status, 'ok');
    let status = 0;
    for (let i = 0; i < 102; i++) status = (await app.inject('/health')).statusCode;
    assert.equal(status, 429);
  } finally { await app.close(); }
});
