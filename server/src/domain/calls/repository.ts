import type { Sql, Tx } from '../../foundation/db.js';
import type { CallEndReason, CallState } from '../../foundation/dto.js';
export interface CallRow {
  id: string; conversation_id: string; caller_id: string; callee_id: string; caller_session_id: string; callee_session_id: string | null;
  mode: 'AUDIO'|'VIDEO'; state: CallState; version: number; payload_fingerprint: string; client_request_id: string;
  created_at: Date; answered_at: Date | null; connected_at: Date | null; ended_at: Date | null; expires_at: Date | null;
  end_reason: CallEndReason | null; ended_by: string | null; caller_media_connected: boolean; callee_media_connected: boolean;
  caller_signaling_seen_at: Date | null; callee_signaling_seen_at: Date | null;
}
export interface SignalingRow { call_id: string; negotiation_id: string | null; retired_negotiation_ids: string[]; signal_fingerprints: Record<string,string>; answered: boolean; rate_window_at:Date;rate_count:number }
export class CallRepository {
  async row(sql: Sql, id: string, lock = false) { return (await sql.query<CallRow>(`SELECT * FROM domain.calls WHERE id=$1 ${lock ? 'FOR UPDATE' : ''}`, [id])).rows[0]; }
  async signaling(tx: Tx, id: string) {
    await tx.query('INSERT INTO domain.call_signaling_state(call_id) VALUES($1) ON CONFLICT DO NOTHING',[id]);
    return (await tx.query<SignalingRow>('SELECT * FROM domain.call_signaling_state WHERE call_id=$1 FOR UPDATE',[id])).rows[0]!;
  }
  async history(sql: Sql, userId: string, conversationId?: string) {
    return (await sql.query<{id:string}>(`SELECT id FROM domain.calls WHERE (caller_id=$1 OR callee_id=$1)
      AND ($2::uuid IS NULL OR conversation_id=$2) ORDER BY created_at DESC,id`,[userId,conversationId??null])).rows.map(row=>row.id);
  }
}
