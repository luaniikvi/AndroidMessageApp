import { test } from 'node:test';
import assert from 'node:assert/strict';
import { withTestDatabase } from './database-host.js';
import { createApp } from '../../src/bootstrap/app.js';
import { testConfig } from './test-host.js';
import { runtimePorts } from './runtime-ports.js';
import { providerClient } from './provider-host.js';
import type { Conversation, FriendRequest, Page, Session, UserPublic } from '../../src/foundation/dto.js';

// A permanent friendship with Chi guards against mutations affecting unrelated pairs.
test('relationship changes preserve privacy and direct conversation identity', async t => {
  await withTestDatabase(async db => {
    const { app, access } = await createApp({ config: { ...testConfig, rateLimitMax: 500 }, database: db,
      logger: false, messagingFactory: async d => ({ ports: runtimePorts(d.access).ports,
        async register() {}, async close() {} }) });
    try {
      const { request } = await providerClient(app);
      const register = (name: string) => request<Session>('POST', '/auth/register', {
        email: name + '@example.invalid', password: 'test-password', displayName: name,
      }, undefined, 201);
      const a = await register('Anna'), b = await register('Bao'), c = await register('Chi');
      const profile = (viewer: Session, user: Session) => request<UserPublic>('GET', '/users/' + user.user.id, undefined, viewer);
      const friends = async (s: Session) => (await request<Page<UserPublic>>('GET', '/friends', undefined, s)).items.map(u => u.id);
      const block = (s: Session, other: Session, enable: boolean) => request(enable ? 'PUT' : 'DELETE',
        '/blocks/' + other.user.id, enable ? {} : undefined, s);
      const invite = (s: Session, other: Session) => request<FriendRequest>('POST', '/friend-requests', { targetUserId: other.user.id }, s, 201);
      const connect = async (s: Session, other: Session) => {
        const invitation = await invite(s, other);
        await request('PUT', '/friend-requests/' + invitation.id, { action: 'ACCEPT' }, other);
        return request<Conversation>('POST', '/conversations/direct', { peerId: other.user.id }, s);
      };
      await request('PATCH', '/me', { bio: 'Friends only' }, b);
      await request('PATCH', '/me/privacy', { profileVisibility: 'FRIENDS' }, b);
      await connect(c, b);
      await t.test('pending request never grants profile access to the sender', async () => {
        const pending = await invite(a, b);
        assert.equal((await profile(a, b)).bio, null);
        assert.equal((await profile(b, a)).relationship, 'INCOMING');
        assert.equal((await profile(b, b)).bio, 'Friends only');
        await request('PUT', '/friend-requests/' + pending.id, { action: 'CANCEL' }, a);
        assert.equal((await profile(a, b)).relationship, undefined);
      });
      await t.test('unblocking a friend without a block cannot remove the friendship', async () => {
        await block(c, b, false);
        assert.deepEqual(await friends(c), [b.user.id]);
        assert.equal((await profile(c, b)).bio, 'Friends only');
        assert.equal((await profile(a, b)).bio, null);
      });
      await t.test('simultaneous unfriend is idempotent and restores private visibility', async () => {
        const chat = await connect(a, b);
        assert.equal(chat.peer?.bio, 'Friends only');
        await Promise.all([request('DELETE', '/friends/' + b.user.id, undefined, a),
          request('DELETE', '/friends/' + a.user.id, undefined, b)]);
        assert.deepEqual(await friends(a), []);
        assert.deepEqual(await friends(b), [c.user.id]);
        const after = await request<Conversation>('GET', '/conversations/' + chat.id, undefined, a);
        assert.equal(after.stranger, true);
        assert.equal(after.peer?.bio, null);
        assert.equal((await connect(b, a)).id, chat.id);
        await request('DELETE', '/friends/' + b.user.id, undefined, a);
      });
      await t.test('mutual block survives concurrent retries by just one side', async () => {
        const direct = await connect(a, b);
        await Promise.all([block(a, b, true), block(b, a, true)]);
        assert.equal((await profile(a, b)).blockedByMe, true);
        assert.equal((await profile(b, a)).blockedByMe, true);
        await Promise.all([block(a, b, false), block(a, b, false)]);
        assert.equal((await profile(a, b)).blockedByMe, false);
        assert.equal((await profile(b, a)).blockedByMe, true);
        for (const user of [a, b]) for (const action of ['CALL', 'MESSAGE', 'SEND'] as const)
          await assert.rejects(access.authorize(user.user.id, direct.id, action), { code: 'USER_BLOCKED' });
        await block(b, a, false);
        assert.equal((await profile(a, b)).profileVisible, false);
        assert.deepEqual(await friends(a), []);
        await access.authorize(a.user.id, direct.id, 'MESSAGE');
        assert.equal((await connect(a, b)).id, direct.id);
        assert.equal((await profile(a, b)).bio, 'Friends only');
        await request('DELETE', '/friends/' + b.user.id, undefined, a);
      });
      await t.test('self block and self unblock are rejected without changing other pairs', async () => {
        await request('PUT', '/blocks/' + b.user.id, {}, b, 422);
        await request('DELETE', '/blocks/' + b.user.id, undefined, b, 422);
        assert.deepEqual(await friends(b), [c.user.id]);
      });
      const strangerChat = await request<Conversation>('POST', '/conversations/direct', { peerId: b.user.id }, a);
      const friendChat = await request<Conversation>('POST', '/conversations/direct', { peerId: b.user.id }, c);
      for (const profileVisibility of ['EVERYONE', 'FRIENDS']) {
        for (const allowStrangerMessages of [true, false]) {
          for (const allowStrangerCalls of [true, false]) {
            const settings = { profileVisibility, allowStrangerMessages, allowStrangerCalls };
            await t.test('independent privacy controls ' + JSON.stringify(settings), async () => {
              await request('PATCH', '/me/privacy', settings, b);
              const publicProfile = profileVisibility === 'EVERYONE';
              const stranger = await profile(a, b);
              assert.equal(stranger.profileVisible, publicProfile);
              assert.equal(stranger.bio, publicProfile ? 'Friends only' : null);
              assert.equal((await profile(c, b)).bio, 'Friends only');
              for (const action of ['MESSAGE', 'CALL'] as const) {
                await access.authorize(c.user.id, friendChat.id, action);
                const allowed = action === 'MESSAGE' ? allowStrangerMessages : allowStrangerCalls;
                const check = access.authorize(a.user.id, strangerChat.id, action);
                if (allowed) await check;
                else await assert.rejects(check, { code: action === 'MESSAGE'
                  ? 'STRANGER_MESSAGES_DISABLED' : 'STRANGER_CALLS_DISABLED' });
              }
            });
          }
        }
      }
    } finally { await app.close(); }
  });
});
