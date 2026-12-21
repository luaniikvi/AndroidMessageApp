import type { Sql, Tx } from '../../foundation/db.js';

export class AccessRepository {
  constructor(private readonly sql: Sql) {}
  async conversation(actorId: string, id: string, tx?: Tx) {
    if (tx) await tx.query('SELECT pg_advisory_xact_lock_shared(713101,2)');
    // Khóa conversation + membership khi có Tx: các mutation membership phải khóa cùng conversation trước.
    const result = await (tx ?? this.sql).query<{
      id: string; type: 'DIRECT' | 'GROUP'; role: 'OWNER' | 'ADMIN' | 'MEMBER' | null;
    }>(`SELECT c.id,c.type,m.role FROM domain.conversations c
       JOIN domain.memberships m ON m.conversation_id=c.id AND m.user_id=$1 AND m.left_at IS NULL
       WHERE c.id=$2 AND c.archived_at IS NULL ${tx ? 'FOR SHARE OF c,m' : ''}`, [actorId, id]);
    return result.rows[0];
  }
  async members(id: string, tx?: Tx): Promise<string[]> {
    const result = await (tx ?? this.sql).query<{ user_id: string }>(
      'SELECT user_id FROM domain.memberships WHERE conversation_id=$1 AND left_at IS NULL ORDER BY user_id', [id]);
    return result.rows.map(row => row.user_id);
  }
  async blocked(actorId: string, targetId: string, tx?: Tx): Promise<boolean> {
    const result = await (tx ?? this.sql).query(
      `SELECT 1 FROM domain.blocks WHERE (actor_id=$1 AND target_id=$2) OR (actor_id=$2 AND target_id=$1)`, [actorId, targetId]);
    return (result.rowCount ?? 0) > 0;
  }
  async user(actorId: string, targetId: string, tx?: Tx) {
    const result = await (tx ?? this.sql).query<{
      id: string; display_name: string; username: string; avatar_attachment_id: string | null; bio: string | null;
      profile_visibility: 'EVERYONE' | 'FRIENDS'; activity_visible: boolean; allow_stranger_messages: boolean; allow_stranger_calls: boolean; friends: boolean; blocked_by_me: boolean; blocked_by_peer: boolean;
    }>(`SELECT u.id,u.display_name,u.username,u.avatar_attachment_id,u.bio,p.profile_visibility,p.activity_visible,p.allow_stranger_messages,p.allow_stranger_calls,
        EXISTS(SELECT 1 FROM domain.blocks WHERE actor_id=$1 AND target_id=$2) AS blocked_by_me,
        EXISTS(SELECT 1 FROM domain.blocks WHERE actor_id=$2 AND target_id=$1) AS blocked_by_peer,
        EXISTS(SELECT 1 FROM domain.friendships f
          WHERE f.user_low=LEAST($1::uuid,$2::uuid) AND f.user_high=GREATEST($1::uuid,$2::uuid)) AS friends
        FROM domain.users u JOIN domain.user_privacy p ON p.user_id=u.id WHERE u.id=$2`, [actorId, targetId]);
    return result.rows[0];
  }
}
