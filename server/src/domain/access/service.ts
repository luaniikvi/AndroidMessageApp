import { AppError } from '../../foundation/errors.js';
import type { AccessAction, AccessPort, DomainPort } from '../../foundation/ports.js';
import type { Tx } from '../../foundation/db.js';
import { AccessRepository } from './repository.js';

export class AccessService implements AccessPort, DomainPort {
  constructor(private readonly repository: AccessRepository) {}
  async authorize(actorId: string, conversationId: string, action: AccessAction, tx?: Tx) {
    const conversation = await this.repository.conversation(actorId, conversationId, tx);
    if (!conversation) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy hội thoại');
    const memberIds = await this.repository.members(conversationId, tx);
    if (conversation.type === 'DIRECT') {
      if (action === 'MANAGE') throw new AppError(403, 'ROLE_REQUIRED', 'Yêu cầu quyền quản trị nhóm');
      const peer = memberIds.find(id => id !== actorId);
      if (action !== 'READ' && peer && await this.repository.blocked(actorId, peer, tx)) {
        throw new AppError(403, 'USER_BLOCKED', 'Không được tương tác riêng khi bị chặn');
      }
    } else if (['PIN', 'MANAGE'].includes(action) && !['OWNER', 'ADMIN'].includes(conversation.role ?? '')) {
      throw new AppError(403, 'ROLE_REQUIRED', 'Yêu cầu OWNER hoặc ADMIN');
    }
    return { conversationId, type: conversation.type, memberIds, myRole: conversation.type === 'DIRECT' ? null : conversation.role };
  }
  async getUserPublic(actorId: string, targetId: string, tx?: Tx) {
    const user = await this.repository.user(actorId, targetId, tx);
    if (!user) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy người dùng');
    const allowed = actorId === targetId || (!await this.repository.blocked(actorId, targetId, tx)
      && (user.profile_visibility === 'EVERYONE' || user.friends));
    return { id: user.id, displayName: user.display_name, username: user.username, avatarAttachmentId: user.avatar_attachment_id, bio: allowed ? user.bio : null };
  }
  async getActivityPolicy(actorId: string, targetId: string, tx?: Tx) {
    const user = await this.repository.user(actorId, targetId, tx);
    if (!user) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy người dùng');
    return { allowed: user.activity_visible && (actorId === targetId
      || ((user.profile_visibility === 'EVERYONE' || user.friends)
        && !await this.repository.blocked(actorId, targetId, tx))) };
  }
}
