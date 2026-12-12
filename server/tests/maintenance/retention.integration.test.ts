import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { resolve } from 'node:path';
import { withTestDatabase } from '../domain/database-host.js';
import { discoverMigrations, migrate } from '../../src/foundation/migrations.js';
import type { Database } from '../../src/foundation/db.js';
import { RetentionWorker } from '../../src/maintenance/retention.js';

async function seed(db: Database) {
  const alice = randomUUID();
  const bob = randomUUID();
  const direct = randomUUID();
  const group = randomUUID();
  await db.query(`INSERT INTO domain.users(id,email,display_name) VALUES($1,$2,'Alice'),($3,$4,'Bob')`,
    [alice, `${alice}@example.test`, bob, `${bob}@example.test`]);
  await db.query(`INSERT INTO domain.conversations(id,type,direct_pair_key,creator_id) VALUES($1,'DIRECT',$2,$3)`,
    [direct, `${alice}:${bob}`, alice]);
  await db.query(`INSERT INTO domain.conversations(id,type,name,creator_id,client_request_id,payload_fingerprint)
    VALUES($1,'GROUP','Team',$2,$3,'fp')`, [group, alice, randomUUID()]);
  return { alice, bob, direct, group };
}

async function attachment(db: Database, owner: string, options: {
  purpose?: string; used?: boolean; ageHours?: number; conversationId?: string | null; name?: string;
}) {
  const id = randomUUID();
  await db.query(`INSERT INTO messaging.attachments(id,owner_id,conversation_id,purpose,name,mime,bytes,used,created_at)
    VALUES($1,$2,$3,$4,$5,'image/png',$6,$7,now() - ($8::int * interval '1 hour'))`, [
    id, owner, options.conversationId ?? null, options.purpose ?? 'CHAT', options.name ?? 'file.png',
    Buffer.from([0x89, 0x50, 0x4e, 0x47]), options.used ?? false, options.ageHours ?? 0,
  ]);
  return id;
}

async function message(db: Database, conversationId: string, senderId: string, seq: number) {
  const id = randomUUID();
  await db.query(`INSERT INTO messaging.messages(id,conversation_id,sender_id,client_id,fingerprint,seq,type,forwarded,recipients)
    VALUES($1,$2,$3,$4,'fp',$5,'FILE',false,$6::uuid[])`,
    [id, conversationId, senderId, randomUUID(), seq, [senderId]]);
  return id;
}

async function passwordReset(db: Database, userId: string, options: { ageHours: number; expired?: boolean; used?: boolean }) {
  const id = randomUUID();
  await db.query(`INSERT INTO domain.password_resets(id,user_id,token_hash,expires_at,used_at,created_at)
    VALUES($1,$2,$3, now() + ($4::int * interval '1 hour'), CASE WHEN $5 THEN now() ELSE NULL END,
    now() - ($6::int * interval '1 hour'))`, [
    id, userId, randomUUID(), options.expired ? -1 : 24, options.used ?? false, options.ageHours,
  ]);
  return id;
}

async function session(db: Database, userId: string, options: { ageHours: number; revoked?: boolean; expired?: boolean }) {
  const id = randomUUID();
  await db.query(`INSERT INTO domain.sessions(id,user_id,refresh_token_hash,refresh_expires_at,revoked_at,created_at)
    VALUES($1,$2,$3, now() + ($4::int * interval '1 hour'), CASE WHEN $5 THEN now() ELSE NULL END,
    now() - ($6::int * interval '1 hour'))`, [
    id, userId, randomUUID(), options.expired ? -1 : 24, options.revoked ?? false, options.ageHours,
  ]);
  return id;
}

async function present(db: Database, table: string, id: string) {
  return (await db.query(`SELECT 1 FROM ${table} WHERE id=$1`, [id])).rowCount === 1;
}

async function setup(work: (db: Database) => Promise<void>) {
  await withTestDatabase(async db => {
    await migrate(db.pool, await discoverMigrations(resolve('migrations')));
    await work(db);
  });
}

test('real PostgreSQL: referenced forward files and avatars survive, only unreferenced old uploads go', async () => {
  await setup(async db => {
    const ids = await seed(db);
    const fresh = await attachment(db, ids.alice, { ageHours: 1 });
    const unreferencedUnused = await attachment(db, ids.alice, { ageHours: 25 });
    const forwardReferenced = await attachment(db, ids.alice, { ageHours: 200, used: true, conversationId: ids.direct });
    const sent = await message(db, ids.direct, ids.alice, 1);
    await db.query('INSERT INTO messaging.message_attachments(message_id,attachment_id,position) VALUES($1,$2,0)',
      [sent, forwardReferenced]);
    const avatarReferenced = await attachment(db, ids.alice, { ageHours: 200, used: true, purpose: 'AVATAR' });
    await db.query('UPDATE domain.users SET avatar_attachment_id=$1 WHERE id=$2', [avatarReferenced, ids.bob]);
    const groupAvatarReferenced = await attachment(db, ids.alice, {
      ageHours: 200, used: true, purpose: 'GROUP_AVATAR', conversationId: ids.group,
    });
    await db.query('UPDATE domain.conversations SET avatar_attachment_id=$1 WHERE id=$2', [groupAvatarReferenced, ids.group]);
    const orphanedMedia = await attachment(db, ids.alice, { ageHours: 200, used: true });
    const orphanedAvatar = await attachment(db, ids.alice, { ageHours: 200, used: true, purpose: 'AVATAR' });

    const summary = await new RetentionWorker(db, { batchSize: 100 }).sweep();
    assert.equal(summary.attachments, 3);
    assert.equal(await present(db, 'messaging.attachments', unreferencedUnused), false);
    assert.equal(await present(db, 'messaging.attachments', orphanedMedia), false);
    assert.equal(await present(db, 'messaging.attachments', orphanedAvatar), false);
    for (const kept of [fresh, forwardReferenced, avatarReferenced, groupAvatarReferenced]) {
      assert.equal(await present(db, 'messaging.attachments', kept), true);
    }
    const repeated = await new RetentionWorker(db, { batchSize: 100 }).sweep();
    assert.equal(repeated.attachments, 0);
  });
});

test('real PostgreSQL: a failing batch rolls back, keeps earlier batches and recovers next run', async () => {
  await setup(async db => {
    const ids = await seed(db);
    const oldest = await attachment(db, ids.alice, { ageHours: 200, name: 'a.png' });
    const blocked = await attachment(db, ids.alice, { ageHours: 199, name: 'blocked.bin' });
    const newest = await attachment(db, ids.alice, { ageHours: 198, name: 'c.png' });
    await db.query(`CREATE FUNCTION retention_block_delete() RETURNS trigger LANGUAGE plpgsql AS
      $$BEGIN IF OLD.name = 'blocked.bin' THEN RAISE EXCEPTION 'blocked retention delete'; END IF; RETURN OLD; END;$$`);
    await db.query(`CREATE TRIGGER retention_block BEFORE DELETE ON messaging.attachments
      FOR EACH ROW EXECUTE FUNCTION retention_block_delete()`);

    await assert.rejects(new RetentionWorker(db, { batchSize: 1 }).sweep(), /blocked retention delete/);
    assert.equal(await present(db, 'messaging.attachments', oldest), false, 'committed batch stays deleted');
    assert.equal(await present(db, 'messaging.attachments', blocked), true, 'failed batch rolls back');
    assert.equal(await present(db, 'messaging.attachments', newest), true);

    await db.query('DROP TRIGGER retention_block ON messaging.attachments');
    await db.query('DROP FUNCTION retention_block_delete()');
    const recovered = await new RetentionWorker(db, { batchSize: 1 }).sweep();
    assert.equal(recovered.attachments, 2);
    assert.equal(await present(db, 'messaging.attachments', blocked), false);
    assert.equal(await present(db, 'messaging.attachments', newest), false);
  });
});

test('real PostgreSQL: password resets and sessions respect age and device/call references', async () => {
  await setup(async db => {
    const ids = await seed(db);
    const expiredOld = await passwordReset(db, ids.alice, { ageHours: 200, expired: true });
    const usedOld = await passwordReset(db, ids.alice, { ageHours: 200, used: true });
    const freshExpired = await passwordReset(db, ids.alice, { ageHours: 1, expired: true });
    const futureUnused = await passwordReset(db, ids.alice, { ageHours: 200 });

    const oldRevoked = await session(db, ids.alice, { ageHours: 800, revoked: true });
    const oldExpired = await session(db, ids.alice, { ageHours: 800, expired: true });
    const freshRevoked = await session(db, ids.alice, { ageHours: 1, revoked: true });
    const activeOld = await session(db, ids.alice, { ageHours: 800 });
    const deviceProtected = await session(db, ids.alice, { ageHours: 800, revoked: true });
    await db.query(`INSERT INTO messaging.device_tokens(installation_id,user_id,session_id,token,enabled)
      VALUES($1,$2,$3,$4,true)`, [randomUUID(), ids.alice, deviceProtected, randomUUID()]);
    const callProtected = await session(db, ids.alice, { ageHours: 800, revoked: true });
    await db.query(`INSERT INTO domain.calls(id,conversation_id,caller_id,callee_id,caller_session_id,mode,state,
      client_request_id,payload_fingerprint,created_at,ended_at,end_reason)
      VALUES($1,$2,$3,$4,$5,'AUDIO','ENDED',$6,'fp', now() - interval '800 hours', now(), 'HANGUP')`,
      [randomUUID(), ids.direct, ids.alice, ids.bob, callProtected, randomUUID()]);

    const summary = await new RetentionWorker(db, { batchSize: 100 }).sweep();
    assert.equal(summary.passwordResets, 2);
    assert.equal(summary.deviceTokens, 1);
    // deviceProtected loses its stale token first, so its session becomes sweepable in this run.
    assert.equal(summary.sessions, 3);
    for (const gone of [expiredOld, usedOld]) {
      assert.equal(await present(db, 'domain.password_resets', gone), false);
    }
    for (const kept of [freshExpired, futureUnused]) {
      assert.equal(await present(db, 'domain.password_resets', kept), true);
    }
    for (const gone of [oldRevoked, oldExpired, deviceProtected]) {
      assert.equal(await present(db, 'domain.sessions', gone), false);
    }
    for (const kept of [freshRevoked, activeOld, callProtected]) {
      assert.equal(await present(db, 'domain.sessions', kept), true);
    }
    const repeated = await new RetentionWorker(db, { batchSize: 100 }).sweep();
    assert.equal(repeated.passwordResets, 0);
    assert.equal(repeated.sessions, 0);
    assert.equal(repeated.deviceTokens, 0);
    assert.equal(repeated.deviceTokens, 0);
  });
});

test('real PostgreSQL: stale device tokens are swept before sessions, live sessions keep tokens', async () => {
  await setup(async db => {
    const ids = await seed(db);
    const staleSession = await session(db, ids.alice, { ageHours: 800, revoked: true });
    const staleToken = randomUUID();
    await db.query(`INSERT INTO messaging.device_tokens(installation_id,user_id,session_id,token,enabled)
      VALUES($1,$2,$3,$4,true)`, [staleToken, ids.alice, staleSession, randomUUID()]);

    const activeSession = await session(db, ids.alice, { ageHours: 1 });
    const liveToken = randomUUID();
    await db.query(`INSERT INTO messaging.device_tokens(installation_id,user_id,session_id,token,enabled)
      VALUES($1,$2,$3,$4,true)`, [liveToken, ids.alice, activeSession, randomUUID()]);

    const summary = await new RetentionWorker(db, { batchSize: 100 }).sweep();
    assert.equal(summary.deviceTokens, 1);
    assert.equal((await db.query(`SELECT 1 FROM messaging.device_tokens WHERE installation_id=$1`, [staleToken])).rowCount, 0);
    assert.equal((await db.query(`SELECT 1 FROM messaging.device_tokens WHERE installation_id=$1`, [liveToken])).rowCount, 1);
    // The session that lost its device token becomes sweepable in a later run, not this one.
    assert.equal(await present(db, 'domain.sessions', staleSession), false);
    assert.equal(await present(db, 'domain.sessions', activeSession), true);
    const repeated = await new RetentionWorker(db, { batchSize: 100 }).sweep();
    assert.equal(repeated.deviceTokens, 0);
  });
});