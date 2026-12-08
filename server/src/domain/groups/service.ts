import { randomUUID } from 'node:crypto';
import type { ActorSession } from '../../foundation/auth.js';
import type { Tx } from '../../foundation/db.js';
import type { Member, Role } from '../../foundation/dto.js';
import { AppError } from '../../foundation/errors.js';
import { mutate, lockUsers, fingerprint } from '../../foundation/domain-tx.js';
import { conversationUpdated, emit, event } from '../../foundation/events.js';
import type { PageQuery } from '../../foundation/pagination.js';
import type { DomainDependencies } from '../module.js';
import { ConversationService } from '../conversations/service.js';
import { SocialRepository } from '../social/repository.js';
import { GroupRepository } from './repository.js';
export class GroupService {
  readonly repository = new GroupRepository();
  readonly conversations: ConversationService;
  constructor(private readonly d: DomainDependencies) { this.conversations = new ConversationService(d); }
  async requireGroup(tx: Tx, actor: ActorSession, id: string, action: 'READ'|'MANAGE' = 'MANAGE') {
    if (!await this.repository.lock(tx, id)) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy nhóm');
    return this.d.access.authorize(actor.userId, id, action, tx);
  }
  async projectMember(actorId: string, row: { user_id: string; role: Role; joined_at: Date }, tx?: Tx): Promise<Member> {
    return { user: await this.d.access.getUserPublic(actorId, row.user_id, tx), role: row.role, joinedAt: row.joined_at.toISOString() };
  }
  changed(tx: Tx, id: string, userId: string, action: 'ADDED'|'REMOVED'|'ROLE_CHANGED') {
    emit(tx, this.d.messaging.events, event('membership.changed', id, { conversationId: id, userId, action }));
    if (action === 'REMOVED') tx.afterCommit(() => this.d.messaging.events.revokeConversationAccess(id, userId));
    conversationUpdated(tx, this.d.messaging.events, id);
  }
  async create(actor: ActorSession, input: { name: string; memberIds: string[]; clientRequestId: string }) {
    if (input.memberIds.includes(actor.userId)) throw new AppError(422, 'VALIDATION_ERROR', 'Actor không được lặp trong memberIds');
    const hash = fingerprint({ name: input.name, memberIds: [...input.memberIds].sort() });
    return mutate(this.d.db, actor, async tx => {
      const old = (await tx.query<{ id: string; payload_fingerprint: string }>('SELECT id,payload_fingerprint FROM domain.conversations WHERE creator_id=$1 AND client_request_id=$2', [actor.userId, input.clientRequestId])).rows[0];
      if (old) {
        if (old.payload_fingerprint !== hash) throw new AppError(409, 'IDEMPOTENCY_CONFLICT', 'clientRequestId đã dùng cho nội dung khác');
        return this.conversations.project(actor.userId, old.id, tx, tx);
      }
      await lockUsers(tx, [actor.userId, ...input.memberIds]);
      for (const userId of input.memberIds) if (await new SocialRepository().blocked(tx, actor.userId, userId)) throw new AppError(403, 'USER_BLOCKED', 'Thành viên chặn actor');
      const id = randomUUID();
      await tx.query("INSERT INTO domain.conversations(id,type,name,creator_id,client_request_id,payload_fingerprint) VALUES($1,'GROUP',$2,$3,$4,$5)", [id, input.name, actor.userId, input.clientRequestId, hash]);
      for (const userId of [actor.userId, ...input.memberIds]) {
        await this.conversations.repository.addMember(tx, id, userId, userId === actor.userId ? 'OWNER' : 'MEMBER');
        this.changed(tx, id, userId, 'ADDED');
      }
      return this.conversations.project(actor.userId, id, tx, tx);
    });
  }
  async update(actor: ActorSession, id: string, input: { name?: string; avatarAttachmentId?: string | null }) {
    return mutate(this.d.db, actor, async tx => {
      await this.requireGroup(tx, actor, id);
      if (input.avatarAttachmentId) await this.d.messaging.attachments.assertAssignable(actor.userId, input.avatarAttachmentId, 'GROUP_AVATAR', id, tx);
      await tx.query('UPDATE domain.conversations SET name=COALESCE($2,name),avatar_attachment_id=CASE WHEN $3 THEN $4 ELSE avatar_attachment_id END WHERE id=$1', [id, input.name, input.avatarAttachmentId !== undefined, input.avatarAttachmentId ?? null]);
      conversationUpdated(tx, this.d.messaging.events, id);
      return this.conversations.project(actor.userId, id, tx, tx);
    });
  }
  async members(actor: ActorSession, id: string, query: PageQuery) {
    return this.d.db.transaction(async tx => {
      const grant = await this.d.access.authorize(actor.userId, id, 'READ', tx);
      if (grant.type !== 'GROUP') throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy nhóm');
      return this.d.pagination.page(tx, actor.userId, `members:${id}`, query,
        async () => (await this.repository.members(tx, id)).map(row => row.user_id), async userId => {
          const row = (await this.repository.members(tx, id)).find(row => row.user_id === userId);
          return row ? this.projectMember(actor.userId, row, tx) : null;
        });
    });
  }
  async add(actor: ActorSession, id: string, userIds: string[]) {
    return mutate(this.d.db, actor, async tx => {
      await this.requireGroup(tx, actor, id);
      const members = await this.repository.members(tx, id), current = new Set(members.map(row => row.user_id));
      const added = userIds.filter(userId => !current.has(userId));
      if (members.length + added.length > 100) throw new AppError(422, 'VALIDATION_ERROR', 'Nhóm tối đa 100 thành viên');
      await lockUsers(tx, userIds);
      for (const userId of added) {
        if (await new SocialRepository().blocked(tx, actor.userId, userId)) throw new AppError(403, 'USER_BLOCKED', 'Thành viên chặn actor');
        await this.conversations.repository.addMember(tx, id, userId, 'MEMBER');
        this.changed(tx, id, userId, 'ADDED');
      }
      return { members: await Promise.all((await this.repository.members(tx, id)).filter(row => userIds.includes(row.user_id)).map(row => this.projectMember(actor.userId, row, tx))) };
    });
  }
  async role(actor: ActorSession, id: string, userId: string, role: 'ADMIN'|'MEMBER') {
    return mutate(this.d.db, actor, async tx => {
      const grant = await this.requireGroup(tx, actor, id);
      if (grant.myRole !== 'OWNER') throw new AppError(403, 'ROLE_REQUIRED', 'Chỉ OWNER đổi vai trò');
      const member = (await this.repository.members(tx, id)).find(row => row.user_id === userId);
      if (!member) throw new AppError(404, 'NOT_FOUND', 'Không có thành viên');
      if (member.role === 'OWNER') throw new AppError(409, 'OWNER_TRANSFER_REQUIRED', 'Dùng endpoint chuyển quyền sở hữu');
      if (member.role !== role) { await tx.query('UPDATE domain.memberships SET role=$3 WHERE conversation_id=$1 AND user_id=$2', [id, userId, role]); this.changed(tx, id, userId, 'ROLE_CHANGED'); }
      return this.projectMember(actor.userId, { ...member, role }, tx);
    });
  }
  async remove(actor: ActorSession, id: string, userId: string) {
    if (actor.userId === userId) throw new AppError(422, 'VALIDATION_ERROR', 'Dùng endpoint leave để rời nhóm');
    return mutate(this.d.db, actor, async tx => {
      const grant = await this.requireGroup(tx, actor, id);
      const member = (await this.repository.members(tx, id)).find(row => row.user_id === userId);
      if (!member) throw new AppError(404, 'NOT_FOUND', 'Không có thành viên');
      if (member.role === 'OWNER' || (grant.myRole === 'ADMIN' && member.role !== 'MEMBER')) throw new AppError(403, 'ROLE_REQUIRED', 'Không được xóa vai trò này');
      await tx.query('UPDATE domain.memberships SET left_at=now() WHERE conversation_id=$1 AND user_id=$2', [id, userId]);
      this.changed(tx, id, userId, 'REMOVED'); return null;
    });
  }
  async owner(actor: ActorSession, id: string, userId: string) {
    return mutate(this.d.db, actor, async tx => {
      const grant = await this.requireGroup(tx, actor, id);
      if (grant.myRole !== 'OWNER') throw new AppError(403, 'ROLE_REQUIRED', 'Chỉ OWNER chuyển quyền');
      const members = await this.repository.members(tx, id);
      if (!members.some(row => row.user_id === userId)) throw new AppError(404, 'NOT_FOUND', 'Người nhận không phải thành viên');
      if (userId !== actor.userId) {
        // Hạ OWNER cũ trước để partial unique index không gặp hai OWNER giữa transaction.
        await tx.query("UPDATE domain.memberships SET role='ADMIN' WHERE conversation_id=$1 AND user_id=$2", [id, actor.userId]);
        await tx.query("UPDATE domain.memberships SET role='OWNER' WHERE conversation_id=$1 AND user_id=$2", [id, userId]);
        for (const target of [actor.userId, userId]) this.changed(tx, id, target, 'ROLE_CHANGED');
      }
      return { members: await Promise.all((await this.repository.members(tx, id)).filter(row => [actor.userId, userId].includes(row.user_id)).map(row => this.projectMember(actor.userId, row, tx))) };
    });
  }
  async leave(actor: ActorSession, id: string) {
    return mutate(this.d.db, actor, async tx => {
      const grant = await this.requireGroup(tx, actor, id, 'READ');
      const members = await this.repository.members(tx, id);
      if (grant.myRole === 'OWNER' && members.length > 1) throw new AppError(409, 'OWNER_TRANSFER_REQUIRED', 'Chuyển OWNER trước khi rời nhóm');
      await tx.query('UPDATE domain.memberships SET left_at=now() WHERE conversation_id=$1 AND user_id=$2', [id, actor.userId]);
      if (members.length === 1) await tx.query('UPDATE domain.conversations SET archived_at=now() WHERE id=$1', [id]);
      this.changed(tx, id, actor.userId, 'REMOVED'); return null;
    });
  }
}
