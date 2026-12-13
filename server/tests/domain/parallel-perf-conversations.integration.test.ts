import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { resolve } from 'node:path';
import { withTestDatabase } from './database-host.js';
import { seedDemo, ids } from '../../../scripts/db/demo.js';
import { discoverMigrations, migrate } from '../../src/foundation/migrations.js';
import { createApp } from '../../src/bootstrap/app.js';
import { integratedMessaging } from '../../src/bootstrap/integrated.js';
import { testConfig } from './test-host.js';
import type { Sql } from '../../src/foundation/db.js';
import type { Conversation, Page } from '../../src/foundation/dto.js';
import type { MessagingPorts } from '../../src/foundation/ports.js';

test('parallel-perf real PostgreSQL list counts, snapshots and revoked membership', async () => {
  await withTestDatabase(async db => {
    await migrate(db.pool, await discoverMigrations(resolve('migrations')));
    await seedDemo(db, 'parallel-perf-test-only');
    await db.query('UPDATE domain.conversations SET archived_at=now()');
    let counts = { membership: 0, projection: 0, summary: 0, other: 0 };
    const transaction = db.transaction.bind(db);
    db.transaction = work => transaction(tx => {
      const query: Sql['query'] = (sql, values) => {
        if (/messaging\.(messages|conversation_summaries|read_cursors)/.test(sql)) counts.summary++;
        else if (/SELECT c\.\*/.test(sql)) counts.projection++;
        else if (/domain\.memberships/.test(sql)) counts.membership++;
        else counts.other++;
        return tx.query(sql, values);
      };
      return work({ ...tx, query });
    });
    let ports!: MessagingPorts;
    const factory = integratedMessaging({ sendPush: async () => {} });
    const host = await createApp({ config: testConfig, database: db, logger: false,
      messagingFactory: async deps => {
        const adapter = await factory(deps);
        ports = adapter.ports;
        return adapter;
      } });
    const headers: Record<string, string> = {};
    for (const userId of [ids.alice, ids.bob]) {
      const sessionId = randomUUID();
      await db.query("INSERT INTO domain.sessions(id,user_id,refresh_token_hash,refresh_expires_at) VALUES($1,$2,$3,now()+interval '1 day')", [sessionId, userId, randomUUID()]);
      headers[userId] = 'Bearer ' + await host.auth.issue({ userId, sessionId }, 900);
    }
    const request = async (url: string, method: 'GET' | 'POST' = 'GET', payload?: object, user = ids.alice) => {
      const response = await host.app.inject({ url: '/api/v1' + url, method, payload, headers: { authorization: headers[user] } });
      assert.equal(response.statusCode, method === 'POST' && url.endsWith('/messages') ? 201 : 200, response.body);
      return response.json().data;
    };
    const list = (query = ''): Promise<Page<Conversation>> => request('/conversations' + query);
    const conversations: string[] = [];
    try {
      for (const size of [2, 100]) {
        while (conversations.length < size) {
          const id = randomUUID(); conversations.push(id);
          await db.query("INSERT INTO domain.conversations(id,type,name,creator_id,client_request_id,payload_fingerprint,created_at) VALUES($1,'GROUP','Perf group',$2,$1,'fixture','2026-01-01')", [id, ids.alice]);
          for (const user of [ids.alice, ids.bob]) {
            await db.query("INSERT INTO domain.memberships(conversation_id,user_id,role) VALUES($1,$2,'MEMBER')", [id, user]);
            await db.query('INSERT INTO domain.conversation_preferences(conversation_id,user_id) VALUES($1,$2)', [id, user]);
          }
        }
        counts = { membership: 0, projection: 0, summary: 0, other: 0 };
        const page = await list('?limit=1');
        console.log(JSON.stringify({ fixture: size, counts }));
        assert.equal(page.items[0]!.id, [...conversations].sort()[0]);
        assert.equal(page.items[0]!.summary.lastSeq, 0);
        assert.ok(page.nextCursor);
        assert.equal(counts.summary, 2);
        assert.equal(counts.projection, size + 1);
        assert.equal(counts.membership, 4 * size + 5);
      }
      const first = await list('?limit=1');
      counts.summary = 0;
      assert.deepEqual([...(await ports.chatSummary.getMany(ids.alice, conversations)).keys()], conversations);
      assert.equal(counts.summary, 1);
      counts.summary = 0;
      assert.equal((await ports.chatSummary.getMany(ids.alice, [])).size, 0);
      assert.equal(counts.summary, 0);
      assert.equal((await ports.chatSummary.getMany(ids.alice, [conversations[0]!, conversations[0]!])).size, 1);
      const removed = [...conversations].sort()[1]!;
      const reordered = [...conversations].sort().at(-1)!;
      await db.query('UPDATE domain.conversation_preferences SET pinned=true WHERE conversation_id=$1 AND user_id=$2', [reordered, ids.alice]);
      await db.query('UPDATE domain.memberships SET left_at=now() WHERE conversation_id=$1 AND user_id=$2', [removed, ids.alice]);
      counts.summary = 0;
      await assert.rejects(ports.chatSummary.getMany(ids.alice, [conversations[0]!, removed]), { code: 'NOT_FOUND' });
      assert.equal(counts.summary, 0); // denied batch never reads summary data
      const next = await list('?limit=100&cursor=' + encodeURIComponent(first.nextCursor!));
      assert.equal(next.items.length, 98);
      assert.equal(next.nextCursor, null);
      assert.ok(!next.items.some(c => c.id === removed));
      assert.equal(next.items.at(-1)!.id, reordered); // snapshot order survives pin changes
      await db.query('UPDATE domain.conversation_preferences SET pinned=false WHERE user_id=$1', [ids.alice]);
      const hidden = conversations.find(id => id !== removed)!;
      await db.query('UPDATE domain.conversation_preferences SET hidden=true,pinned=true WHERE conversation_id=$1 AND user_id=$2', [hidden, ids.alice]);
      assert.equal((await list('?limit=100')).items.length, 98);
      assert.equal((await list('?limit=100&includeHidden=true')).items[0]!.id, hidden);
      assert.deepEqual((await list('?q=no-such-title')).items, []);
      assert.equal((await list('?q=PERF&includeHidden=true&limit=100')).items.length, 99);
      const message = await request('/conversations/' + hidden + '/messages', 'POST', { type: 'TEXT', text: 'batch preview', clientMessageId: randomUUID() }, ids.bob);
      let value = (await list('?includeHidden=true&limit=100')).items[0]!;
      assert.equal(value.summary.unreadCount, 1);
      assert.equal(value.summary.lastMessagePreview, 'batch preview');
      await db.query('INSERT INTO messaging.read_cursors VALUES($1,$2,$3)', [hidden, ids.alice, message.seq]);
      assert.equal((await list('?includeHidden=true&limit=100')).items[0]!.summary.unreadCount, 0);
      await db.query('DELETE FROM messaging.read_cursors WHERE conversation_id=$1 AND user_id=$2', [hidden, ids.alice]);
      await request('/messages/' + message.id + '/recall', 'POST', {}, ids.bob);
      value = (await list('?includeHidden=true&limit=100')).items[0]!;
      assert.equal(value.summary.unreadCount, 0);
      assert.equal(value.summary.lastMessagePreview, 'Tin nhắn đã thu hồi');
      const active = conversations.find(id => id !== hidden && id !== removed)!;
      await request('/conversations/' + active + '/messages', 'POST', { type: 'TEXT', text: 'activity ordering', clientMessageId: randomUUID() }, ids.bob);
      assert.equal((await list()).items[0]!.id, active);
      await db.query('UPDATE domain.conversations SET archived_at=NULL WHERE id=$1', [ids.direct]);
      assert.equal((await list('?q=bob')).items[0]!.peer!.id, ids.bob);
      assert.deepEqual((await list('?q=no-such-title')).nextCursor, null);
    } finally { await host.app.close(); }
  });
});
