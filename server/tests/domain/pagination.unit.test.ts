import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { Pagination } from '../../src/foundation/pagination.js';
test('opaque encrypted cursor rejects tamper, excessive input and invalid position', () => {
  const pagination = new Pagination('unit-test-cursor-secret');
  const id = randomUUID(), token = pagination.encode(id, 2);
  assert.deepEqual(pagination.decode(token), { id, offset: 2 });
  assert.ok(!token.includes(id));
  assert.throws(() => pagination.decode(token.slice(0, -3) + 'ABC'), { code: 'INVALID_CURSOR' });
  assert.throws(() => pagination.decode('x'.repeat(1025)), { code: 'INVALID_CURSOR' });
  assert.throws(() => pagination.decode(pagination.encode(id, -1)), { code: 'INVALID_CURSOR' });
});
