import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { resolve } from 'node:path';
import { withTestDatabase } from './database-host.js';
import { discoverMigrations, migrate } from '../../src/foundation/migrations.js';
import { seedDemo, ids } from '../../../scripts/db/demo.js';
import { createApp } from '../../src/bootstrap/app.js';
import { testConfig } from './test-host.js';
import { hashToken } from '../../src/foundation/security.js';

test('real PostgreSQL: auth revocation, access/block/privacy, membership removal and transactional events', async () => {
  await withTestDatabase(async db => {
    await migrate(db.pool, await discoverMigrations(resolve('migrations')));
    await seedDemo(db, 'test-only-password');
    const sessionId = randomUUID();
    await db.query(`INSERT INTO domain.sessions(id,user_id,refresh_token_hash,refresh_expires_at) VALUES($1,$2,$3,now()+interval '1 day')`, [sessionId, ids.alice, hashToken(randomUUID())]);
    const { app, auth, access } = await createApp({ config: testConfig, database: db, logger: false });
    try {
      const header = `Bearer ${await auth.issue({ userId: ids.alice, sessionId }, 900)}`;
      assert.equal((await app.inject({ url: '/api/v1/me', headers: { authorization: header } })).statusCode, 200);
      assert.equal((await app.inject('/ready')).json().data.database, 'connected');
      await assert.rejects(access.authorize(ids.outsider, ids.group, 'READ'), { code: 'NOT_FOUND' });
      await assert.rejects(access.authorize(ids.charlie, ids.group, 'MANAGE'), { code: 'ROLE_REQUIRED' });
      assert.equal((await access.authorize(ids.bob, ids.group, 'MANAGE')).myRole, 'ADMIN');
      await db.query('INSERT INTO domain.blocks(actor_id,target_id) VALUES($1,$2)', [ids.bob, ids.alice]);
      assert.equal((await access.authorize(ids.alice, ids.direct, 'READ')).type, 'DIRECT');
      await assert.rejects(access.authorize(ids.alice, ids.direct, 'SEND'), { code: 'USER_BLOCKED' });
      await assert.rejects(access.authorize(ids.alice, ids.direct, 'PIN'), { code: 'USER_BLOCKED' });
      assert.equal((await access.getUserPublic(ids.alice, ids.bob)).bio, null);
      assert.equal((await access.getActivityPolicy(ids.alice, ids.bob)).allowed, false);
      await db.query('UPDATE domain.user_privacy SET activity_visible=false WHERE user_id=$1', [ids.alice]);
      assert.equal((await access.getActivityPolicy(ids.alice, ids.alice)).allowed, false);
      await db.transaction(async tx => {
        await tx.query('SELECT id FROM domain.conversations WHERE id=$1 FOR UPDATE', [ids.group]);
        await tx.query('UPDATE domain.memberships SET left_at=now() WHERE conversation_id=$1 AND user_id=$2', [ids.group, ids.charlie]);
      });
      await assert.rejects(access.authorize(ids.charlie, ids.group, 'READ'), { code: 'NOT_FOUND' });
      await assert.rejects(access.authorize(ids.charlie, ids.group, 'SEND'), { code: 'NOT_FOUND' });
      await db.query('UPDATE domain.sessions SET revoked_at=now() WHERE id=$1', [sessionId]);
      assert.equal((await app.inject({ url: '/api/v1/me', headers: { authorization: header } })).json().error.code, 'SESSION_REVOKED');
      let seen = false;
      await assert.rejects(db.transaction(async tx => {
        await tx.query('INSERT INTO domain.blocks(actor_id,target_id) VALUES($1,$2)', [ids.alice, ids.outsider]);
        tx.afterCommit(() => { seen = true; });
        throw new Error('rollback');
      }));
      assert.equal(seen, false);
      assert.equal((await db.query('SELECT 1 FROM domain.blocks WHERE actor_id=$1 AND target_id=$2', [ids.alice, ids.outsider])).rowCount, 0);
      await db.transaction(async tx => { tx.afterCommit(async () => { seen = (await db.query('SELECT 1')).rowCount === 1; }); });
      assert.equal(seen, true);
    } finally { await app.close(); }
  });
});
