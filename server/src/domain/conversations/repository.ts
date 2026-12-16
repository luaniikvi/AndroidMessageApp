import { randomUUID } from 'node:crypto';
import type { Sql, Tx } from '../../foundation/db.js';
import type { Role } from '../../foundation/dto.js';
export interface ConversationRow {
  id: string; type: 'DIRECT' | 'GROUP'; name: string | null; avatar_attachment_id: string | null; created_at: Date;
  pinned: boolean; hidden: boolean; muted: boolean; role: Role | null;
}
export class ConversationRepository {
  async row(sql: Sql, actorId: string, id: string) {
    return (await sql.query<ConversationRow>(`SELECT c.*,m.role,COALESCE(p.pinned,false) pinned,COALESCE(p.hidden,false) hidden,COALESCE(p.muted,false) muted
      FROM domain.conversations c JOIN domain.memberships m ON m.conversation_id=c.id AND m.user_id=$1 AND m.left_at IS NULL
      LEFT JOIN domain.conversation_preferences p ON p.conversation_id=c.id AND p.user_id=$1
      WHERE c.id=$2 AND c.archived_at IS NULL`, [actorId, id])).rows[0];
  }
  async ids(sql: Sql, actorId: string, includeHidden: boolean) {
    return (await sql.query<{ id: string }>(`SELECT c.id FROM domain.conversations c
      JOIN domain.memberships m ON m.conversation_id=c.id AND m.user_id=$1 AND m.left_at IS NULL
      LEFT JOIN domain.conversation_preferences p ON p.conversation_id=c.id AND p.user_id=$1
      WHERE c.archived_at IS NULL AND ($2 OR NOT COALESCE(p.hidden,false)) ORDER BY c.id`, [actorId, includeHidden])).rows.map(row => row.id);
  }
  async findDirect(sql: Sql, a: string, b: string) {
    const pairKey = [a, b].sort().join(':');
    return (await sql.query<{ id: string }>('SELECT id FROM domain.conversations WHERE direct_pair_key=$1', [pairKey])).rows[0];
  }
  async ensureDirect(tx: Tx, creator: string, peer: string) {
    const existing = await this.findDirect(tx, creator, peer);
    if (existing) return { id: existing.id, created: false };
    const id = randomUUID();
    await tx.query("INSERT INTO domain.conversations(id,type,direct_pair_key,creator_id) VALUES($1,'DIRECT',$2,$3)",
      [id, [creator, peer].sort().join(':'), creator]);
    for (const userId of [creator, peer]) await this.addMember(tx, id, userId, null);
    return { id, created: true };
  }
  async areFriends(sql: Sql, a: string, b: string) {
    const result = await sql.query('SELECT 1 FROM domain.friendships WHERE user_low=$1 AND user_high=$2', [a, b].sort());
    return Boolean(result.rowCount);
  }
  async addMember(tx: Tx, conversationId: string, userId: string, role: Role | null) {
    await tx.query(`INSERT INTO domain.memberships(conversation_id,user_id,role) VALUES($1,$2,$3)
      ON CONFLICT(conversation_id,user_id) DO UPDATE SET role=$3,joined_at=now(),left_at=NULL`, [conversationId, userId, role]);
    await tx.query('INSERT INTO domain.conversation_preferences(conversation_id,user_id) VALUES($1,$2) ON CONFLICT DO NOTHING', [conversationId, userId]);
  }
}
