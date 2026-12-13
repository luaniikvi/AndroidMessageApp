import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { resolve } from 'node:path';
import { withTestDatabase } from './database-host.js';
import { seedDemo, ids } from '../../../scripts/db/demo.js';
import { discoverMigrations, migrate } from '../../src/foundation/migrations.js';
import { AccessService } from '../../src/domain/access/service.js';
import { AccessRepository } from '../../src/domain/access/repository.js';
import { PgSessionLookup, type ActorSession } from '../../src/foundation/auth.js';

// In-process Socket.IO room adapter: deterministic delivery and check counts,
// with real PostgreSQL session and access policies, no timing assertions.
test('parallel-perf socket candidates preserve routing and fresh PostgreSQL policy', async () => {
 await withTestDatabase(async db => {
  await migrate(db.pool, await discoverMigrations(resolve('migrations')));
  await seedDemo(db, 'parallel-perf-test-only');
  const access = new AccessService(new AccessRepository(db));
  const sessions = new PgSessionLookup(db);
  let checks = { session: 0, authorization: 0, discovery: 0 };
  type Envelope = { type: string; conversationId: string | null; data: Record<string, unknown> };
  class Socket {
   id = randomUUID();
   rooms = new Set<string>();
   received: Envelope[] = [];
   disconnected = false;
   constructor(readonly data: { actor: ActorSession }) {}
   emit(_type: string, e: Envelope) { this.received.push(e); }
   disconnect() { this.disconnected = true; ns.sockets.delete(this.id); for (const room of this.rooms) ns.adapter.rooms.get(room)?.delete(this.id); }
  }
  const ns = {
   sockets: new Map<string, Socket>(), adapter: { rooms: new Map<string, Set<string>>() },
   use() {}, on() {},
   in(room: string) {
    const selected = () => [...(ns.adapter.rooms.get(room) ?? [])].map(id => ns.sockets.get(id)!);
    return {
     emit: (type: string, e: Envelope) => selected().forEach(s => s.emit(type, e)),
     socketsLeave: (room: string) => selected().forEach(s => { s.rooms.delete(room); ns.adapter.rooms.get(room)?.delete(s.id); }),
     disconnectSockets: () => selected().forEach(s => s.disconnect()),
    };
   },
  };
  const join = (s: Socket, room: string) => { s.rooms.add(room); if (!ns.adapter.rooms.has(room)) ns.adapter.rooms.set(room, new Set()); ns.adapter.rooms.get(room)!.add(s.id); };
  async function socket(userId: string, rooms: string[] = []) {
   const actor = { userId, sessionId: randomUUID() };
   await db.query("INSERT INTO domain.sessions(id,user_id,refresh_token_hash,refresh_expires_at) VALUES($1,$2,$3,now()+interval '1 day')", [actor.sessionId, userId, randomUUID()]);
   const s = new Socket({ actor }); ns.sockets.set(s.id, s);
   for (const room of ['user:' + userId, 'session:' + actor.sessionId, ...rooms]) join(s, room);
   return s;
  }
  const moduleUrl = new URL('../../src/realtime/gateway.mjs', import.meta.url).href;
  const { gateway } = await import(moduleUrl);
  const gw = gateway({ of: () => ns }, {
   access: { ...access, authorize: async (...args: Parameters<AccessService['authorize']>) => { checks.authorization++; return access.authorize(...args); } },
   sessionLive: async (a: ActorSession) => { checks.session++; return sessions.isActive(a); },
   conversationUsers: async (c: string) => { checks.discovery++; return new AccessRepository(db).members(c); },
  });
  const a = await socket(ids.alice, ['chat:' + ids.group, 'chat:' + ids.direct]);
  const b = await socket(ids.bob, ['chat:' + ids.group]);
  const b2 = await socket(ids.bob);
  const outsider = await socket(ids.outsider, ['chat:unrelated']);
  for (let i = 0; i < 100; i++) await socket(ids.outsider, ['chat:unrelated-' + i]);
  async function publish(type: string, c: string | null, data: Record<string, unknown> = {}, targets?: string[]) {
   checks = { session: 0, authorization: 0, discovery: 0 };
   for (const s of ns.sockets.values()) s.received = [];
   await gw.publish({ type, conversationId: c, data }, targets);
   return { ...checks };
  }
  const subscriber = await publish('message.created', ids.group);
  assert.equal(a.received.length, 1); assert.equal(b.received.length, 1); assert.equal(b2.received.length, 0); assert.equal(outsider.received.length, 0);
  assert.deepEqual(subscriber, { session: 2, authorization: 2, discovery: 0 });
  for (const type of ['conversation.updated', 'poll.updated', 'membership.changed']) {
   assert.deepEqual(await publish(type, ids.group), { session: 3, authorization: 3, discovery: 1 });
   assert.equal(b2.received.length, 1); assert.equal(outsider.received.length, 0);
  }
  assert.deepEqual(await publish('call.invited', ids.direct, {}, [ids.bob, ids.bob]), { session: 2, authorization: 2, discovery: 0 });
  assert.equal(a.received.length, 0); assert.equal(b.received.length, 1); assert.equal(b2.received.length, 1);
  await assert.rejects(publish('call.updated', ids.direct), /recipient/);
  await db.query('UPDATE domain.memberships SET left_at=now() WHERE conversation_id=$1 AND user_id=$2', [ids.group, ids.bob]);
  await publish('message.created', ids.group); assert.equal(b.received.length, 0);
  gw.revokeConversationAccess(ids.group, ids.bob);
  assert.deepEqual(await publish('membership.changed', ids.group, { action: 'REMOVED', userId: ids.bob }), { session: 3, authorization: 1, discovery: 1 });
  assert.equal(b.received.length, 1); assert.equal(b2.received.length, 1); assert.equal(outsider.received.length, 0);
  await publish('conversation.updated', ids.group); assert.equal(b.received.length, 0);
  await db.query('UPDATE domain.sessions SET revoked_at=now() WHERE id=$1', [b.data.actor.sessionId]);
  await publish('call.updated', ids.direct, {}, [ids.bob]); assert.equal(b.disconnected, true); assert.equal(b2.received.length, 1);
  assert.deepEqual(await publish('session.revoked', null, { sessionId: b2.data.actor.sessionId }), { session: 0, authorization: 0, discovery: 0 });
  assert.equal(b2.received.length, 1); assert.equal(a.received.length, 0);
  gw.revokeSession(b2.data.actor.sessionId); assert.equal(b2.disconnected, true);
  const again = await socket(ids.bob); await publish('message.created', ids.direct); assert.equal(again.received.length, 0);
  await access.authorize(ids.bob, ids.direct, 'READ'); join(again, 'chat:' + ids.direct);
  await publish('message.created', ids.direct); assert.equal(again.received.length, 1);
  await db.query('UPDATE domain.sessions SET revoked_at=now() WHERE id=$1', [outsider.data.actor.sessionId]);
  await publish('message.created', ids.direct); assert.equal(outsider.disconnected, false, 'unrelated cleanup waits for relevant event or explicit revoke');
  gw.revokeSession(outsider.data.actor.sessionId); assert.equal(outsider.disconnected, true);
 });
});
