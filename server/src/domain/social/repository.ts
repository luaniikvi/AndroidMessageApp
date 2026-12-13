import type { Sql } from '../../foundation/db.js';
export interface RequestRow { id: string; from_user_id: string; to_user_id: string; status: 'PENDING'|'ACCEPTED'|'REJECTED'|'CANCELLED'; created_at: Date }
export class SocialRepository {
  async request(sql: Sql, id: string) { return (await sql.query<RequestRow>('SELECT * FROM domain.friend_requests WHERE id=$1', [id])).rows[0]; }
  async blocked(sql: Sql, a: string, b: string) { return (await sql.query('SELECT 1 FROM domain.blocks WHERE (actor_id=$1 AND target_id=$2) OR (actor_id=$2 AND target_id=$1)', [a, b])).rowCount !== 0; }
  async users(sql: Sql, q: string) { return (await sql.query<{ id: string }>("SELECT id FROM domain.users WHERE strpos(lower(display_name),lower($1))>0 ORDER BY display_name,id", [q])).rows.map(row => row.id); }
  async relationIds(sql: Sql, actorId: string, kind: 'friends'|'blocks') {
    const query = kind === 'blocks' ? 'SELECT target_id AS id FROM domain.blocks WHERE actor_id=$1 ORDER BY created_at DESC,target_id'
      : 'SELECT CASE WHEN user_low=$1 THEN user_high ELSE user_low END AS id FROM domain.friendships WHERE user_low=$1 OR user_high=$1 ORDER BY created_at DESC,id';
    return (await sql.query<{ id: string }>(query, [actorId])).rows.map(row => row.id);
  }
}
