import type { Sql, Tx } from '../../foundation/db.js';
export interface PollRow { id: string; conversation_id: string; creator_id: string; client_message_id: string; payload_fingerprint: string; question: string; closed: boolean; version: number; created_at: Date }
export class PollRepository {
  async row(sql: Sql, id: string, lock = false) { return (await sql.query<PollRow>(`SELECT * FROM domain.polls WHERE id=$1 ${lock ? 'FOR UPDATE' : ''}`, [id])).rows[0]; }
  async options(sql: Sql, id: string) { return (await sql.query<{ id: string; text: string; vote_count: number }>(`SELECT o.id,o.text,COUNT(v.user_id)::int vote_count FROM domain.poll_options o
    LEFT JOIN domain.poll_votes v ON v.poll_id=o.poll_id AND v.option_id=o.id WHERE o.poll_id=$1 GROUP BY o.id ORDER BY o.position`, [id])).rows; }
  async ownVote(sql: Sql, id: string, userId: string) { return (await sql.query<{ option_id: string }>('SELECT option_id FROM domain.poll_votes WHERE poll_id=$1 AND user_id=$2', [id, userId])).rows[0]?.option_id ?? null; }
  async bump(tx: Tx, id: string) { await tx.query('UPDATE domain.polls SET version=version+1 WHERE id=$1', [id]); }
}
