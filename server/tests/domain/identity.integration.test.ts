import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { resolve } from 'node:path';
import { withTestDatabase } from './database-host.js';
import { migrate, discoverMigrations } from '../../src/foundation/migrations.js';
import { createApp } from '../../src/bootstrap/app.js';
import { testConfig } from './test-host.js';
import { runtimePorts } from './runtime-ports.js';
import type { Session } from '../../src/foundation/dto.js';
import { Ajv } from 'ajv';
import addFormats from 'ajv-formats';
import { loadSpecification } from '../../src/domain/specification.js';
import { recordProviderOperation } from './provider-host.js';

test('M1 PostgreSQL provider: identity/session/reset/profile and concurrent DIRECT/preferences/snapshot', async () => {
  await withTestDatabase(async db => {
    await migrate(db.pool, await discoverMigrations(resolve('migrations')));
    const deliveries: { email: string; token: string; expiresAt: string }[] = [];
    let fake!: ReturnType<typeof runtimePorts>;
    const { app } = await createApp({ config: testConfig, database: db, logger: false,
      delivery: { async send(input) { deliveries.push(input); } },
      messagingFactory: async d => { fake = runtimePorts(d.access); return { ports: fake.ports, async register() {}, async close() {} }; } });
    const spec = await loadSpecification(), ajv = new Ajv({ strict: false }); addFormats.default(ajv); ajv.addSchema(spec.common); ajv.addSchema(spec.domain);
    const request = async (method: 'GET'|'POST'|'PUT'|'PATCH', path: string, payload?: object, session?: Session, status = 200, dto?: string) => {
      const response = await app.inject({ method, url: '/api/v1' + path, payload, headers: session ? { authorization: `Bearer ${session.accessToken}` } : {} });
      assert.equal(response.statusCode, status, response.body);
      const result = response.json();
      if (dto) assert.ok(ajv.validate({ $ref: `https://contracts.androidmessageapp.local/contracts/domain/schema.json#/$defs/${dto}` }, result.data), JSON.stringify(ajv.errors));
      if(status<300){
        const op=spec.operations.find(op=>op.method===method&&new RegExp('^'+op.path.replace(/\{\w+\}/g,'[^/]+')+'$').test(path.split('?')[0]!));
        if(op)recordProviderOperation(op.operationId);
      }
      return result.data;
    };
    try {
      const input = { email: ' Alice@Example.invalid ', password: '  password one  ', displayName: 'Alice' };
      let alice: Session = await request('POST', '/auth/register', input, undefined, 201, 'Session');
      const bob: Session = await request('POST', '/auth/register', { email: 'bob@example.invalid', password: 'password two', displayName: 'Bob' }, undefined, 201, 'Session');
      await request('POST', '/auth/register', input, undefined, 409);
      await request('POST', '/auth/login', { email: input.email, password: input.password.trim() }, undefined, 401);
      const other: Session = await request('POST', '/auth/login', { email: input.email, password: input.password }, undefined, 200, 'Session');
      const refresh = await Promise.all([1, 2].map(() => app.inject({ method: 'POST', url: '/api/v1/auth/refresh', payload: { refreshToken: alice.refreshToken } })));
      assert.deepEqual(refresh.map(r => r.statusCode).sort(), [200, 401]);
      alice = refresh.find(r => r.statusCode === 200)!.json().data;
      alice = await request('POST','/auth/refresh',{refreshToken:alice.refreshToken},undefined,200,'Session');
      await request('GET', '/me', undefined, alice, 200, 'UserSelf');
      await request('PATCH', '/me', { displayName: 'Alice new', bio: 'Private bio' }, alice, 200, 'UserSelf');
      await request('PATCH', '/me/privacy', { profileVisibility: 'FRIENDS', activityVisible: false }, alice, 200, 'Privacy');
      await request('PATCH', '/me', { avatarAttachmentId: randomUUID() }, alice, 403);
      const pair = await Promise.all([1, 2].map(() => app.inject({ method: 'POST', url: '/api/v1/conversations/direct', payload: { peerId: bob.user.id }, headers: { authorization: `Bearer ${alice.accessToken}` } })));
      assert.deepEqual(pair.map(r => r.statusCode).sort(), [200, 201], pair.map(r => r.body).join('\n'));
      const conversationId = pair[0]!.json().data.id;
      assert.equal(pair[1]!.json().data.id, conversationId);
      await request('GET', `/conversations/${conversationId}`, undefined, alice, 200, 'Conversation');
      await request('PATCH', `/conversations/${conversationId}/preferences`, { hidden: true, pinned: true, muted: true }, alice, 200, 'ConversationPreferences');
      assert.equal((await request('GET', '/conversations', undefined, alice, 200, 'PageConversation')).items.length, 0);
      await request('GET', '/conversations?includeHidden=true', undefined, alice, 200, 'PageConversation');
      await request('POST', '/conversations/direct', { peerId: bob.user.id }, alice, 200, 'Conversation');
      await request('PUT', '/me/password', { currentPassword: input.password, newPassword: 'password changed' }, alice, 200, 'Null');
      await request('GET', '/me', undefined, other, 401);
      await request('POST', '/auth/password-reset/request', { email: 'missing@example.invalid' }, undefined, 200, 'Accepted');
      await request('POST', '/auth/password-reset/request', { email: input.email }, undefined, 200, 'Accepted');
      assert.equal(deliveries.length, 1);
      const token = deliveries[0]!.token;
      const stored = await db.query('SELECT token_hash FROM domain.password_resets');
      assert.notEqual(stored.rows[0]?.token_hash, token);
      await request('POST', '/auth/password-reset/confirm', { token, newPassword: 'reset password new' }, undefined, 200, 'Null');
      await request('POST', '/auth/password-reset/confirm', { token, newPassword: 'reset password new' }, undefined, 422);
      await request('GET', '/me', undefined, alice, 401);
      const resetSession: Session = await request('POST', '/auth/login', { email: input.email, password: 'reset password new' }, undefined, 200, 'Session');
      await request('POST', '/auth/logout', {}, resetSession, 200, 'Null');
      await request('GET', '/me', undefined, resetSession, 401);
      assert.ok(fake.revokedSessions.length >= 3);
    } finally { await app.close(); }
  });
});
