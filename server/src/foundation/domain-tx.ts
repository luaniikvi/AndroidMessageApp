import type { ActorSession } from './auth.js';
import type { Database, Tx, Sql } from './db.js';
import { AppError } from './errors.js';

export async function assertSession(sql: Sql, actor: ActorSession) {
  const result = await sql.query(`SELECT 1 FROM domain.sessions WHERE id=$1 AND user_id=$2
    AND revoked_at IS NULL AND refresh_expires_at > now()`, [actor.sessionId, actor.userId]);
  if (!result.rowCount) throw new AppError(401, 'SESSION_REVOKED', 'Phiên đã mất hiệu lực');
}
export async function mutate<T>(db: Database, actor: ActorSession | null, work: (tx: Tx) => Promise<T>) {
  return db.transaction(async tx => {
    // Cổng khóa chung N1: mutation không đua với policy/ghi N2 dùng AccessPort(tx).
    // Đơn giản cho đồ án, hy sinh thông lượng; không dùng mutex chỉ trong RAM.
    await tx.query('SELECT pg_advisory_xact_lock(713101,2)');
    if (actor) await assertSession(tx, actor);
    return work(tx);
  });
}
export const fingerprint = (value: unknown) => JSON.stringify(value);
export async function lockUsers(tx: Tx, ids: string[]) {
  const unique = [...new Set(ids)].sort();
  const result = await tx.query('SELECT id FROM domain.users WHERE id=ANY($1::uuid[]) ORDER BY id FOR UPDATE', [unique]);
  if (result.rowCount !== unique.length) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy người dùng');
}
