import assert from 'node:assert/strict';
import { Ajv } from 'ajv';
import addFormats from 'ajv-formats';
import type { FastifyInstance, HTTPMethods } from 'fastify';
import type { Session } from '../../src/foundation/dto.js';
import { loadSpecification } from '../../src/domain/specification.js';
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
export function recordProviderOperation(operationId:string) {
  if(process.env.PROVIDER_COVERAGE_DIR)writeFileSync(join(process.env.PROVIDER_COVERAGE_DIR,`${operationId}.json`),JSON.stringify({operationId}));
}
export async function providerClient(app: FastifyInstance) {
  const spec = await loadSpecification(), ajv = new Ajv({ strict: false }); addFormats.default(ajv); ajv.addSchema(spec.common); ajv.addSchema(spec.domain);
  const covered = new Set<string>();
  async function request<T = unknown>(method: HTTPMethods, path: string, payload?: object, session?: Session, expected = 200): Promise<T> {
    const response = await app.inject({ method, url: '/api/v1' + path, payload, headers: session ? { authorization: `Bearer ${session.accessToken}` } : {} });
    assert.equal(response.statusCode, expected, `${method} ${path}: ${response.body}`);
    const result = response.json();
    assert.equal(typeof result.requestId, 'string');
    if (expected < 300) {
      const operation = spec.operations.find(op => op.method === method && new RegExp('^' + op.path.replace(/\{\w+\}/g, '[^/]+') + '$').test(path.split('?')[0]!));
      assert.ok(operation, 'Unknown operation');
      assert.ok(ajv.validate({ $ref: `https://contracts.androidmessageapp.local/contracts/domain/schema.json#/$defs/${operation.response}` }, result.data), JSON.stringify(ajv.errors));
      covered.add(operation.operationId);
      recordProviderOperation(operation.operationId);
    } else assert.ok(ajv.validate({ $ref: 'https://contracts.androidmessageapp.local/contracts/common/schema.json#/$defs/Error' }, result));
    return result.data as T;
  }
  return { request, covered };
}
