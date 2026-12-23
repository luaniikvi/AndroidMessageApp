import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { withEmptyDatabase, withTestDatabase } from './database-host.js';
import { applySchema, verifySchema } from '../../src/foundation/schema.js';
import { seedDemo, ids } from '../../../scripts/db/demo.js';

test('concurrent schema initialization, seed, constraints and unique pairs/votes/locks', async () => {
  await withEmptyDatabase(async db => {
    await Promise.all([applySchema(db), applySchema(db)]);
    assert.deepEqual((await db.query('SELECT id FROM public.schema_migrations')).rows, [{ id: 'schema.sql' }]);
    await seedDemo(db, 'test-only-password');
    await seedDemo(db, 'different-password-no-overwrite');
    await assert.rejects(db.query('INSERT INTO domain.blocks(actor_id,target_id) VALUES($1,$1)', [ids.alice]), { code: '23514' });
    await assert.rejects(db.query('INSERT INTO domain.poll_votes(poll_id,user_id,option_id) VALUES($1,$2,$3)', [ids.poll, ids.alice, randomUUID()]), { code: '23503' });
    const pair = [ids.alice, ids.outsider].sort().join(':');
    const direct = await Promise.allSettled([1, 2].map(() => db.query(`INSERT INTO domain.conversations(id,type,direct_pair_key,creator_id) VALUES($1,'DIRECT',$2,$3)`, [randomUUID(), pair, ids.alice])));
    assert.equal(direct.filter(item => item.status === 'fulfilled').length, 1);
    const votes = await Promise.allSettled([ids.option1, ids.option2].map(option => db.query('INSERT INTO domain.poll_votes(poll_id,user_id,option_id) VALUES($1,$2,$3)', [ids.poll, ids.alice, option])));
    assert.equal(votes.filter(item => item.status === 'fulfilled').length, 1);
    const friends = await Promise.allSettled([1, 2].map(() => db.query('INSERT INTO domain.friendships(user_low,user_high) VALUES($1,$2)', [ids.alice, ids.bob])));
    assert.equal(friends.filter(item => item.status === 'fulfilled').length, 1);
    await db.query(`INSERT INTO domain.sessions(id,user_id,refresh_token_hash,refresh_expires_at) VALUES($1,$2,$3,now()+interval '1 day')`, [ids.alice, ids.alice, 'test-hash']);
    const callId = randomUUID();
    await db.query(`INSERT INTO domain.calls(id,conversation_id,caller_id,callee_id,caller_session_id,mode,state,client_request_id,payload_fingerprint,expires_at)
      VALUES($1,$2,$3,$4,$3,'AUDIO','RINGING',$1,'test',now()+interval '45 seconds')`, [callId, ids.direct, ids.alice, ids.bob]);
    const locks = await Promise.allSettled([1, 2].map(() => db.query('INSERT INTO domain.call_user_locks(user_id,call_id) VALUES($1,$2)', [ids.alice, callId])));
    assert.equal(locks.filter(item => item.status === 'fulfilled').length, 1);
    await assert.rejects(db.query("UPDATE domain.calls SET state='ENDED' WHERE id=$1", [callId]), { code: '23514' });
  });
});

test('reapplying schema preserves data and rejects a changed checksum', async () => {
  await withEmptyDatabase(async db => {
    await applySchema(db);
    await seedDemo(db, 'test-only-password');
    await applySchema(db);
    assert.equal((await db.query('SELECT 1 FROM domain.memberships WHERE conversation_id=$1', [ids.group])).rowCount, 3);
    await db.query("UPDATE public.schema_migrations SET checksum = 'tampered'");
    await assert.rejects(applySchema(db), /checksum/);
  });
});

test('username upgrade preserves existing accounts and assigns unique handles', async () => {
  await withEmptyDatabase(async db => {
    await applySchema(db);
    await db.query('ALTER TABLE domain.users DROP COLUMN username');
    await db.query('ALTER TABLE domain.user_privacy DROP COLUMN allow_stranger_messages, DROP COLUMN allow_stranger_calls');
    await db.query("UPDATE public.schema_migrations SET checksum='4c95ed15ee1260774c6614d4220d86de7fa291b4110a2f59244e702f8f27e7fd'");
    await seedDemo(db, 'test-only-password');
    await applySchema(db);
    await applySchema(db);
    assert.equal((await db.query('SELECT DISTINCT username FROM domain.users')).rowCount, 4);
  });
});

test('a failed schema initialization rolls back DDL and checksum', async () => {
  await withEmptyDatabase(async db => {
    await db.query('CREATE SCHEMA messaging');
    await assert.rejects(applySchema(db), { code: '42P06' });
    assert.equal((await db.query("SELECT to_regnamespace('domain') AS name")).rows[0]?.name, null);
    assert.equal((await db.query("SELECT to_regclass('public.schema_migrations') AS name")).rows[0]?.name, null);
  });
});

test('stranger privacy upgrade preserves existing choices and defaults both new controls on', async () => {
  await withEmptyDatabase(async db => {
    await applySchema(db);
    await db.query('ALTER TABLE domain.user_privacy DROP COLUMN allow_stranger_messages, DROP COLUMN allow_stranger_calls');
    await db.query("UPDATE public.schema_migrations SET checksum='0fd2e7b0f0522040dc1da0eb505a6d31aefe15a3e1d8e470f3c19af21d4d46b8'");
    await seedDemo(db, 'test-only-password');
    await db.query("UPDATE domain.user_privacy SET activity_visible=false WHERE user_id=$1", [ids.alice]);
    await applySchema(db);
    await applySchema(db);
    assert.deepEqual((await db.query('SELECT activity_visible, allow_stranger_messages, allow_stranger_calls FROM domain.user_privacy WHERE user_id=$1', [ids.alice])).rows[0],
      { activity_visible: false, allow_stranger_messages: true, allow_stranger_calls: true });
  });
});

test('consolidating an up-to-date database only advances its checksum', async () => {
  await withEmptyDatabase(async db => {
    await applySchema(db);
    await seedDemo(db, 'test-only-password');
    await db.query("UPDATE public.schema_migrations SET checksum='043357eba97803d3f9f6cf704402dd086fab2d88f4df312498d08c2a0c76a5c8'");
    await db.query('UPDATE domain.user_privacy SET allow_stranger_calls=false WHERE user_id=$1', [ids.alice]);
    await applySchema(db);
    await verifySchema(db);
    assert.equal((await db.query('SELECT allow_stranger_calls FROM domain.user_privacy WHERE user_id=$1', [ids.alice])).rows[0]?.allow_stranger_calls, false);
  });
});

test('group event migration upgrades an existing message table without clearing accounts', async () => {
  await withTestDatabase(async db => {
    await seedDemo(db, 'test-only-password');
    await db.query('ALTER TABLE messaging.messages DROP COLUMN group_call');
    await db.query("UPDATE public.schema_migrations SET checksum='521df3d3212fe411565e89e9969995a5e69fd830b3abd9f2ae7e0830aa148764'");
    await applySchema(db);
    await verifySchema(db);
    await db.query('SELECT group_call FROM messaging.messages LIMIT 1');
    assert.equal((await db.query('SELECT 1 FROM domain.users WHERE id=$1',[ids.alice])).rowCount,1);
  });
});
