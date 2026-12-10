import { hashPassword } from '../../server/src/foundation/security.js';
import type { Database } from '../../server/src/foundation/db.js';

export const ids = {
  alice: '11111111-1111-4111-8111-111111111111',
  bob: '22222222-2222-4222-8222-222222222222',
  charlie: '33333333-3333-4333-8333-333333333333',
  outsider: '44444444-4444-4444-8444-444444444444',
  direct: '55555555-5555-4555-8555-555555555555',
  group: '66666666-6666-4666-8666-666666666666',
  poll: '77777777-7777-4777-8777-777777777777',
  option1: '88888888-8888-4888-8888-888888888888',
  option2: '99999999-9999-4999-8999-999999999999',
};
export async function seedDemo(db: Database, password: string) {
  const hash = await hashPassword(password);
  await db.transaction(async tx => {
    for (const name of ['alice', 'bob', 'charlie', 'outsider'] as const) {
      const inserted = await tx.query('INSERT INTO domain.users(id,email,display_name,bio) VALUES($1,$2,$3,$4) ON CONFLICT DO NOTHING RETURNING id', [ids[name], `${name}@example.invalid`, name, `Bio ${name}`]);
      if (inserted.rowCount) await tx.query('INSERT INTO domain.credentials(user_id,password_hash) VALUES($1,$2)', [ids[name], hash]);
      await tx.query('INSERT INTO domain.user_privacy(user_id) VALUES($1) ON CONFLICT DO NOTHING', [ids[name]]);
    }
    await tx.query('INSERT INTO domain.blocks(actor_id,target_id) VALUES($1,$2) ON CONFLICT DO NOTHING', [ids.charlie, ids.outsider]);
    await tx.query(`INSERT INTO domain.conversations(id,type,direct_pair_key,creator_id)
      VALUES($1,'DIRECT',$2,$3) ON CONFLICT DO NOTHING`, [ids.direct, [ids.alice, ids.bob].sort().join(':'), ids.alice]);
    await tx.query(`INSERT INTO domain.conversations(id,type,name,creator_id,client_request_id,payload_fingerprint)
      VALUES($1,'GROUP','Nhóm demo N1',$2,$1,'demo-fixture') ON CONFLICT DO NOTHING`, [ids.group, ids.alice]);
    for (const [conversation, user, role] of [[ids.direct, ids.alice, null], [ids.direct, ids.bob, null], [ids.group, ids.alice, 'OWNER'], [ids.group, ids.bob, 'ADMIN'], [ids.group, ids.charlie, 'MEMBER']]) {
      await tx.query('INSERT INTO domain.memberships(conversation_id,user_id,role) VALUES($1,$2,$3) ON CONFLICT DO NOTHING', [conversation, user, role]);
      await tx.query('INSERT INTO domain.conversation_preferences(conversation_id,user_id) VALUES($1,$2) ON CONFLICT DO NOTHING', [conversation, user]);
    }
    await tx.query(`INSERT INTO domain.polls(id,conversation_id,creator_id,client_message_id,payload_fingerprint,question)
      VALUES($1,$2,$3,$1,'demo-fixture','Chọn thời gian?') ON CONFLICT DO NOTHING`, [ids.poll, ids.group, ids.alice]);
    for (const [id, text, position] of [[ids.option1, 'Sáng', 0], [ids.option2, 'Chiều', 1]]) {
      await tx.query('INSERT INTO domain.poll_options(id,poll_id,text,position) VALUES($1,$2,$3,$4) ON CONFLICT DO NOTHING', [id, ids.poll, text, position]);
    }
  });
}
