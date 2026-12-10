import { createCipheriv, createDecipheriv, createHash, randomBytes, randomUUID } from 'node:crypto';
import type { Sql } from './db.js';
import type { Page } from './dto.js';
import { AppError } from './errors.js';

export interface PageQuery { cursor?: string; limit?: number; q?: string; includeHidden?: boolean; direction?: string; conversationId?: string }
export class Pagination {
  private readonly key: Buffer;
  constructor(secret: string, private readonly clock = () => Date.now()) {
    this.key = createHash('sha256').update(`cursor:${secret}`).digest();
  }
  encode(id: string, offset: number): string {
    const iv = randomBytes(12), cipher = createCipheriv('aes-256-gcm', this.key, iv);
    const encrypted = Buffer.concat([cipher.update(JSON.stringify({ id, offset })), cipher.final()]);
    return Buffer.concat([iv, cipher.getAuthTag(), encrypted]).toString('base64url');
  }
  decode(cursor: string): { id: string; offset: number } {
    try {
      if (cursor.length > 1024) throw new Error();
      const bytes = Buffer.from(cursor, 'base64url');
      const decipher = createDecipheriv('aes-256-gcm', this.key, bytes.subarray(0, 12));
      decipher.setAuthTag(bytes.subarray(12, 28));
      const result = JSON.parse(Buffer.concat([decipher.update(bytes.subarray(28)), decipher.final()]).toString());
      if (!/^[a-f0-9-]{36}$/.test(result.id) || !Number.isSafeInteger(result.offset) || result.offset < 1) throw new Error();
      return result;
    } catch { throw new AppError(400, 'INVALID_CURSOR', 'Cursor không hợp lệ'); }
  }
  async page<T>(sql: Sql, actorId: string, scope: string, query: PageQuery,
    load: () => Promise<string[]>, project: (id: string) => Promise<T | null>): Promise<Page<T>> {
    const limit = query.limit ?? 30;
    let id: string, offset = 0, ids: string[];
    if (query.cursor) {
      const cursor = this.decode(query.cursor); id = cursor.id; offset = cursor.offset;
      const result = await sql.query<{ ordered_ids: string[] }>(`SELECT ordered_ids FROM domain.list_snapshots
        WHERE id=$1 AND actor_id=$2 AND scope=$3 AND expires_at > $4`, [id, actorId, scope, new Date(this.clock())]);
      if (!result.rows[0]) throw new AppError(400, 'INVALID_CURSOR', 'Cursor hết hạn hoặc sai actor/query');
      ids = result.rows[0].ordered_ids;
      if (offset >= ids.length) throw new AppError(400, 'INVALID_CURSOR', 'Cursor vượt snapshot');
    } else {
      id = randomUUID(); ids = await load();
      await sql.query('DELETE FROM domain.list_snapshots WHERE expires_at <= $1', [new Date(this.clock())]);
      if (ids.length > limit) await sql.query('INSERT INTO domain.list_snapshots VALUES($1,$2,$3,$4,$5)',
        [id, actorId, scope, ids, new Date(this.clock() + 300000)]);
    }
    const items: T[] = [];
    while (offset < ids.length && items.length < limit) {
      const value = await project(ids[offset++]!);
      if (value !== null) items.push(value);
    }
    return { items, nextCursor: offset < ids.length ? this.encode(id, offset) : null };
  }
}
