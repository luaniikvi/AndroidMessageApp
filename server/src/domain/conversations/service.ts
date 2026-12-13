import { randomUUID } from 'node:crypto';
import type { ActorSession } from '../../foundation/auth.js';
import type { Sql, Tx } from '../../foundation/db.js';
import type { Conversation, ConversationPreferences, ConversationSummary } from '../../foundation/dto.js';
import { AppError } from '../../foundation/errors.js';
import { lockUsers, mutate } from '../../foundation/domain-tx.js';
import { conversationUpdated } from '../../foundation/events.js';
import type { PageQuery } from '../../foundation/pagination.js';
import type { DomainDependencies } from '../module.js';
import { ConversationRepository, type ConversationRow } from './repository.js';

export class ConversationService {
  readonly repository = new ConversationRepository();
  constructor(private readonly d: DomainDependencies) {}
  async project(actorId: string, id: string, sql: Sql = this.d.db, tx?: Tx): Promise<Conversation> {
    if(!tx)return this.d.db.transaction(async readTx=>{
      await readTx.query('SELECT pg_advisory_xact_lock_shared(713101,2)');
      return this.project(actorId,id,readTx,readTx);
    });
    return this.readProject(actorId, id, sql, tx);
  }
  private async readProject(actorId: string, id: string, sql: Sql, tx: Tx, summaryValue?: ConversationSummary, rowValue?: ConversationRow): Promise<Conversation> {
    const grant = await this.d.access.authorize(actorId, id, 'READ', tx);
    const row = rowValue ?? await this.repository.row(sql, actorId, id);
    if (!row) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy hội thoại');
    const summary = summaryValue ?? (await this.d.messaging.chatSummary.getMany(actorId, [id], tx)).get(id);
    if (!summary) throw new AppError(503, 'SERVICE_UNAVAILABLE', 'ChatSummaryPort thiếu summary');
    const peerId = grant.memberIds.find(userId => userId !== actorId);
    const peer = row.type === 'DIRECT' && peerId ? await this.d.access.getUserPublic(actorId, peerId, tx) : null;
    return { id, type: row.type, title: peer?.displayName ?? row.name ?? '', avatarAttachmentId: row.type === 'DIRECT' ? peer?.avatarAttachmentId ?? null : row.avatar_attachment_id,
      peer, myRole: grant.myRole, preferences: { pinned: row.pinned, hidden: row.hidden, muted: row.muted }, summary, createdAt: row.created_at.toISOString() };
  }
  async direct(actor: ActorSession, peerId: string) {
    if (peerId === actor.userId) throw new AppError(422, 'VALIDATION_ERROR', 'Không tạo DIRECT với chính mình');
    return mutate(this.d.db, actor, async tx => {
      await lockUsers(tx, [actor.userId, peerId]);
      const pairKey = [actor.userId, peerId].sort().join(':');
      let row = (await tx.query<{ id: string }>('SELECT id FROM domain.conversations WHERE direct_pair_key=$1', [pairKey])).rows[0];
      const created = !row;
      if (!row) {
        const blocked = await tx.query('SELECT 1 FROM domain.blocks WHERE (actor_id=$1 AND target_id=$2) OR (actor_id=$2 AND target_id=$1)', [actor.userId, peerId]);
        if (blocked.rowCount) throw new AppError(403, 'USER_BLOCKED', 'Không tạo tương tác riêng khi bị chặn');
        row = { id: randomUUID() };
        await tx.query("INSERT INTO domain.conversations(id,type,direct_pair_key,creator_id) VALUES($1,'DIRECT',$2,$3)", [row.id, pairKey, actor.userId]);
        for (const userId of [actor.userId, peerId]) await this.repository.addMember(tx, row.id, userId, null);
      }
      await tx.query('UPDATE domain.conversation_preferences SET hidden=false WHERE conversation_id=$1 AND user_id=$2', [row.id, actor.userId]);
      const conversation = await this.project(actor.userId, row.id, tx, tx);
      conversationUpdated(tx, this.d.messaging.events, row.id);
      return { created, conversation };
    });
  }
  async list(actor: ActorSession, query: PageQuery) {
    const q = query.q ?? '', includeHidden = query.includeHidden ?? false;
    return this.d.db.transaction(async tx => {
      await tx.query('SELECT pg_advisory_xact_lock_shared(713101,2)');
      return this.d.pagination.page(tx, actor.userId, JSON.stringify(['conversations', q, includeHidden]), query, async () => {
        const ids = await this.repository.ids(tx, actor.userId, includeHidden);
        const summaries = await this.d.messaging.chatSummary.getMany(actor.userId, ids, tx);
        const values: Conversation[] = [];
        for (const id of ids) {
          const summary = summaries.get(id);
          if (!summary) throw new AppError(503, 'SERVICE_UNAVAILABLE', 'ChatSummaryPort thiếu summary');
          values.push(await this.readProject(actor.userId, id, tx, tx, summary));
        }
        return values.filter(value => value.title.toLocaleLowerCase().includes(q.toLocaleLowerCase()))
          .sort((a, b) => Number(b.preferences.pinned) - Number(a.preferences.pinned)
            || (b.summary.lastMessageAt ?? b.createdAt).localeCompare(a.summary.lastMessageAt ?? a.createdAt) || a.id.localeCompare(b.id)).map(value => value.id);
      }, async id => {
        // Snapshot giữ thứ tự, luôn đọc lại membership/privacy để không lộ dữ liệu sau revoke.
        const row = await this.repository.row(tx, actor.userId, id);
        return row && (includeHidden || !row.hidden) ? this.readProject(actor.userId, id, tx, tx, undefined, row) : null;
      });
    });
  }
  async preferences(actor: ActorSession, id: string, input: Partial<ConversationPreferences>) {
    return mutate(this.d.db, actor, async tx => {
      await this.d.access.authorize(actor.userId, id, 'READ', tx);
      const row = (await tx.query<ConversationPreferences>(`UPDATE domain.conversation_preferences SET
        pinned=COALESCE($3,pinned),hidden=COALESCE($4,hidden),muted=COALESCE($5,muted)
        WHERE conversation_id=$1 AND user_id=$2 RETURNING pinned,hidden,muted`, [id, actor.userId, input.pinned, input.hidden, input.muted])).rows[0]!;
      conversationUpdated(tx, this.d.messaging.events, id);
      return row;
    });
  }
}
