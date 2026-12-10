import type { Sql, Tx } from '../../foundation/db.js';
import type { Role } from '../../foundation/dto.js';
export class GroupRepository {
  async lock(tx: Tx, id: string) { return (await tx.query<{ id: string }>("SELECT id FROM domain.conversations WHERE id=$1 AND type='GROUP' AND archived_at IS NULL FOR UPDATE", [id])).rows[0]; }
  async members(sql: Sql, id: string) { return (await sql.query<{ user_id: string; role: Role; joined_at: Date }>('SELECT user_id,role,joined_at FROM domain.memberships WHERE conversation_id=$1 AND left_at IS NULL ORDER BY joined_at,user_id', [id])).rows; }
}
