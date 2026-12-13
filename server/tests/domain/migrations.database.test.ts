import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { resolve } from 'node:path';
import { withTestDatabase, mainMigrations } from './database-host.js';
import { discoverMigrations, migrate } from '../../src/foundation/migrations.js';
import { seedDemo, ids } from '../../../scripts/db/demo.js';

test('empty DB: concurrent migration runners, seed, constraints, checksum, concurrent unique pairs/votes/locks', async () => {
  await withTestDatabase(async db => {
    const migrations = await discoverMigrations(resolve('migrations'));
    await Promise.all([migrate(db.pool, migrations), migrate(db.pool, migrations)]);
    assert.equal((await db.query('SELECT count(*)::int AS n FROM public.schema_migrations')).rows[0]?.n, migrations.length);
    await seedDemo(db, 'test-only-password');
    await seedDemo(db, 'different-password-no-overwrite');
    await assert.rejects(migrate(db.pool, migrations.map((value, i) => i === 0 ? { ...value, checksum: 'tampered' } : value)), /checksum/);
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
    // Migration bị lỗi phải rollback cả DDL và ledger, không để lại nửa schema.
    const broken = { id: 'D_9999_test', dependsOn: ['D_0004_calls'], checksum: 'test', sql: 'CREATE TABLE domain.must_rollback(id int); SELECT missing_column;' };
    await assert.rejects(migrate(db.pool, [...migrations, broken]));
    assert.equal((await db.query("SELECT to_regclass('domain.must_rollback') AS table_name")).rows[0]?.table_name, null);
  });
});
test('upgrade from actual origin/main migrations preserves committed data', async () => {
  await withTestDatabase(async db => {
    const base = mainMigrations();
    await migrate(db.pool, base);
    await db.query("CREATE TABLE public.n1_upgrade_sentinel(id int PRIMARY KEY, value text); INSERT INTO public.n1_upgrade_sentinel VALUES(1,'preserved')");
    await migrate(db.pool, await discoverMigrations(resolve('migrations')));
    assert.equal((await db.query('SELECT value FROM public.n1_upgrade_sentinel WHERE id=1')).rows[0]?.value, 'preserved');
    console.log(`Upgrade base migrations: ${base.length}; main initially has no server migrations`);
  });
});
test('upgrade from pushed N1 milestone 0 preserves real domain users and memberships', async () => {
  await withTestDatabase(async db => {
    const migrations=await discoverMigrations(resolve('migrations'));
    await migrate(db.pool,migrations.filter(m=>m.id<='D_0004_calls'));
    await seedDemo(db,'upgrade-test-password');
    const before=(await db.query('SELECT password_hash FROM domain.credentials WHERE user_id=$1',[ids.alice])).rows[0]!.password_hash;
    await migrate(db.pool,migrations);
    assert.equal((await db.query('SELECT password_hash FROM domain.credentials WHERE user_id=$1',[ids.alice])).rows[0]!.password_hash,before);
    assert.equal((await db.query('SELECT 1 FROM domain.memberships WHERE conversation_id=$1',[ids.group])).rowCount,3);
  });
});
