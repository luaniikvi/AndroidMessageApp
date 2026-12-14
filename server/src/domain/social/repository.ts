import type { Sql } from '../../foundation/db.js';
export interface RequestRow { id: string; from_user_id: string; to_user_id: string; status: 'PENDING'|'ACCEPTED'|'REJECTED'|'CANCELLED'; created_at: Date }
export class SocialRepository {
  async request(sql: Sql, id: string) { return (await sql.query<RequestRow>('SELECT * FROM domain.friend_requests WHERE id=$1', [id])).rows[0]; }
  async blocked(sql: Sql, a: string, b: string) { return (await sql.query('SELECT 1 FROM domain.blocks WHERE (actor_id=$1 AND target_id=$2) OR (actor_id=$2 AND target_id=$1)', [a, b])).rowCount !== 0; }
  async users(sql: Sql, q: string) {
    return (await sql.query<{ id: string }>(`SELECT id FROM domain.users
      WHERE strpos(username,lower($1))>0 OR strpos(lower(display_name),lower($2))>0
      ORDER BY (username=lower($1)) DESC,display_name,id`, [q.replace(/^@/, ''), q])).rows.map(row => row.id);
  }
  async relationship(sql: Sql, actorId: string, targetId: string) {
    const [low, high] = [actorId, targetId].sort();
    return (await sql.query<{ relationship: 'FRIENDS'|'INCOMING'|'OUTGOING' }>(
      `SELECT 'FRIENDS' AS relationship FROM domain.friendships WHERE user_low=$1 AND user_high=$2
       UNION ALL SELECT CASE WHEN from_user_id=$3 THEN 'OUTGOING' ELSE 'INCOMING' END
       FROM domain.friend_requests WHERE LEAST(from_user_id,to_user_id)=$1
         AND GREATEST(from_user_id,to_user_id)=$2 AND status='PENDING'`, [low, high, actorId])).rows[0]?.relationship;
  }
  async relationIds(sql: Sql, actorId: string, kind: 'friends'|'blocks') {
    const query = kind === 'blocks' ? 'SELECT target_id AS id FROM domain.blocks WHERE actor_id=$1 ORDER BY created_at DESC,target_id'
      : 'SELECT CASE WHEN user_low=$1 THEN user_high ELSE user_low END AS id FROM domain.friendships WHERE user_low=$1 OR user_high=$1 ORDER BY created_at DESC,id';
    return (await sql.query<{ id: string }>(query, [actorId])).rows.map(row => row.id);
  }
}
