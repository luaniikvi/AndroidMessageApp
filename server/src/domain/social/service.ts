import { randomUUID } from 'node:crypto';
import type { ActorSession } from '../../foundation/auth.js';
import type { Tx } from '../../foundation/db.js';
import type { FriendRequest } from '../../foundation/dto.js';
import { AppError } from '../../foundation/errors.js';
import { mutate, lockUsers } from '../../foundation/domain-tx.js';
import type { PageQuery } from '../../foundation/pagination.js';
import type { DomainDependencies } from '../module.js';
import { conversationUpdated } from '../../foundation/events.js';
import { ConversationRepository } from '../conversations/repository.js';
import { SocialRepository, type RequestRow } from './repository.js';
export class SocialService {
  readonly repository = new SocialRepository();
  private readonly conversations = new ConversationRepository();
  constructor(private readonly d: DomainDependencies, private readonly blockCalls: (tx: Tx, a: string, b: string) => Promise<void> = async () => {}) {}
  async users(actor: ActorSession, query: PageQuery) {
    return this.d.pagination.page(this.d.db, actor.userId, JSON.stringify(['users', query.q ?? '']), query,
      () => this.repository.users(this.d.db, query.q ?? ''), async id => {
        const user = await this.user(actor, id);
        return user.blocked ? null : user;
      });
  }
  async user(actor: ActorSession, id: string) {
    const user = await this.d.access.getUserPublic(actor.userId, id);
    if (user.blocked) return user;
    return { ...user, relationship: await this.repository.relationship(this.d.db, actor.userId, id) };
  }
  async activity(actor: ActorSession, id: string) {
    if (!(await this.d.access.getActivityPolicy(actor.userId, id)).allowed) return { userId: id, state: 'UNKNOWN', lastSeenAt: null };
    return this.d.messaging.presence.getVisibleActivity(actor.userId, id);
  }
  async project(actorId: string, row: RequestRow, tx?: Tx): Promise<FriendRequest> {
    return { id: row.id, from: await this.d.access.getUserPublic(actorId, row.from_user_id, tx),
      to: await this.d.access.getUserPublic(actorId, row.to_user_id, tx), status: row.status, createdAt: row.created_at.toISOString() };
  }
  async send(actor: ActorSession, target: string) {
    if (actor.userId === target) throw new AppError(422, 'VALIDATION_ERROR', 'Không gửi lời mời cho chính mình');
    return mutate(this.d.db, actor, async tx => {
      await lockUsers(tx, [actor.userId, target]);
      if (await this.repository.blocked(tx, actor.userId, target)) throw new AppError(403, 'USER_BLOCKED', 'Quan hệ bị chặn');
      if (await this.repository.relationship(tx, actor.userId, target)) {
        throw new AppError(409, 'ALREADY_EXISTS', 'Đã là bạn hoặc có lời mời đang chờ');
      }
      const id = randomUUID();
      await tx.query("INSERT INTO domain.friend_requests(id,from_user_id,to_user_id,status) VALUES($1,$2,$3,'PENDING')", [id, actor.userId, target]);
      return this.project(actor.userId, (await this.repository.request(tx, id))!, tx);
    });
  }
  async requests(actor: ActorSession, query: PageQuery & { status?: 'PENDING' }) {
    const column = query.direction === 'incoming' ? 'to_user_id' : 'from_user_id';
    const scope = `requests:${query.direction}` + (query.status ? ':pending' : '');
    return this.d.pagination.page(this.d.db, actor.userId, scope, query,
      async () => (await this.d.db.query<{ id: string }>(`SELECT id FROM domain.friend_requests
        WHERE ${column}=$1 AND ($2::text IS NULL OR status=$2) ORDER BY created_at DESC,id`, [actor.userId, query.status])).rows.map(row => row.id),
      async id => {
        const row = await this.repository.request(this.d.db, id);
        if (row?.status === 'PENDING' && await this.repository.blocked(this.d.db, row.from_user_id, row.to_user_id)) return null;
        return row && (!query.status || row.status === query.status) ? this.project(actor.userId, row) : null;
      });
  }
  async action(actor: ActorSession, id: string, action: 'ACCEPT'|'REJECT'|'CANCEL') {
    return mutate(this.d.db, actor, async tx => {
      const row = await this.repository.request(tx, id);
      if (!row || ![row.from_user_id, row.to_user_id].includes(actor.userId)) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy lời mời');
      if ((action === 'CANCEL' ? row.from_user_id : row.to_user_id) !== actor.userId) throw new AppError(403, 'ACCESS_DENIED', 'Không có quyền xử lý lời mời');
      if (await this.repository.blocked(tx, row.from_user_id, row.to_user_id)) throw new AppError(403, 'USER_BLOCKED', 'Quan hệ bị chặn');
      const status = { ACCEPT: 'ACCEPTED', REJECT: 'REJECTED', CANCEL: 'CANCELLED' }[action] as RequestRow['status'];
      if (row.status !== 'PENDING') throw new AppError(409, 'STATE_CONFLICT', 'Lời mời đã được xử lý');
      await tx.query('UPDATE domain.friend_requests SET status=$2 WHERE id=$1', [id, status]);
      if (action === 'ACCEPT') {
        await tx.query('INSERT INTO domain.friendships(user_low,user_high) VALUES($1,$2) ON CONFLICT DO NOTHING', [row.from_user_id, row.to_user_id].sort());
        const conversation = await this.conversations.ensureDirect(tx, row.from_user_id, row.to_user_id);
        await tx.query('UPDATE domain.conversation_preferences SET hidden=false WHERE conversation_id=$1', [conversation.id]);
        conversationUpdated(tx, this.d.messaging.events, conversation.id);
      }
      return this.project(actor.userId, { ...row, status }, tx);
    });
  }
  async relations(actor: ActorSession, kind: 'friends'|'blocks', query: PageQuery) {
    return this.d.pagination.page(this.d.db, actor.userId, kind, query, () => this.repository.relationIds(this.d.db, actor.userId, kind), async id => {
      // Quan hệ có thể bị xóa trong khi phân trang; không trả snapshot quan hệ cũ.
      if (!(await this.repository.relationIds(this.d.db, actor.userId, kind)).includes(id)) return null;
      const user = await this.d.access.getUserPublic(actor.userId, id);
      return kind === 'friends' && user.blocked ? null : user;
    });
  }
  async removeFriend(actor: ActorSession, target: string) {
    return mutate(this.d.db, actor, async tx => {
      await tx.query('DELETE FROM domain.friendships WHERE user_low=$1 AND user_high=$2', [actor.userId, target].sort());
      const conversation = await this.conversations.findDirect(tx, actor.userId, target);
      if (conversation) conversationUpdated(tx, this.d.messaging.events, conversation.id);
      return null;
    });
  }
  async block(actor: ActorSession, target: string, blocked: boolean) {
    if (target === actor.userId) throw new AppError(422, 'VALIDATION_ERROR', 'Không chặn chính mình');
    return mutate(this.d.db, actor, async tx => {
      await lockUsers(tx, [actor.userId, target]);
      // Clean up legacy friendships on unblock, too, but leave unrelated pairs alone.
      if (!blocked) {
        const removed = await tx.query('DELETE FROM domain.blocks WHERE actor_id=$1 AND target_id=$2', [actor.userId, target]);
        if (!removed.rowCount) return null;
      }
      const pair = [actor.userId, target].sort();
      await tx.query('DELETE FROM domain.friendships WHERE user_low=$1 AND user_high=$2', pair);
      await tx.query("UPDATE domain.friend_requests SET status='CANCELLED' WHERE status='PENDING' " +
        'AND LEAST(from_user_id,to_user_id)=$1 AND GREATEST(from_user_id,to_user_id)=$2', pair);
      if (blocked) {
        await tx.query('INSERT INTO domain.blocks(actor_id,target_id) VALUES($1,$2) ON CONFLICT DO NOTHING', [actor.userId, target]);
        await this.blockCalls(tx, actor.userId, target);
      }
      const conversation = await this.conversations.findDirect(tx, actor.userId, target);
      if (conversation) conversationUpdated(tx, this.d.messaging.events, conversation.id);
      return null;
    });
  }
}
