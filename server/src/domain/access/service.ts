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
      if (peer && (action === 'MESSAGE' || action === 'CALL')) await this.checkStrangerPolicy(actorId, peer, action, tx);
    } else if (['PIN', 'MANAGE'].includes(action) && !['OWNER', 'ADMIN'].includes(conversation.role ?? '')) {
      throw new AppError(403, 'ROLE_REQUIRED', 'Yêu cầu OWNER hoặc ADMIN');
    }
    return { conversationId, type: conversation.type, memberIds, myRole: conversation.type === 'DIRECT' ? null : conversation.role };
  }
  async checkStrangerPolicy(actorId: string, peerId: string, action: 'MESSAGE' | 'CALL', tx?: Tx) {
    const peer = await this.repository.user(actorId, peerId, tx);
    if (!peer) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy người dùng');
    if (!peer.friends && !(action === 'MESSAGE' ? peer.allow_stranger_messages : peer.allow_stranger_calls)) {
      throw new AppError(403, action === 'MESSAGE' ? 'STRANGER_MESSAGES_DISABLED' : 'STRANGER_CALLS_DISABLED', action === 'MESSAGE'
        ? 'Người này không nhận tin nhắn từ người lạ' : 'Người này không nhận cuộc gọi từ người lạ');
    }
  }
  async getUserPublic(actorId: string, targetId: string, tx?: Tx) {
    const user = await this.repository.user(actorId, targetId, tx);
    if (!user) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy người dùng');
    const blocked = user.blocked_by_me || user.blocked_by_peer;
    const allowed = actorId === targetId || (!blocked
      && (user.profile_visibility === 'EVERYONE' || user.friends));
    return { id: user.id, displayName: user.display_name, username: user.username,
      ...(blocked ? { blocked: true, blockedByMe: user.blocked_by_me } : {}),
      profileVisible: allowed, avatarAttachmentId: allowed ? user.avatar_attachment_id : null, bio: allowed ? user.bio : null };
  }
  async getActivityPolicy(actorId: string, targetId: string, tx?: Tx) {
    const user = await this.repository.user(actorId, targetId, tx);
    if (!user) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy người dùng');
    return { allowed: user.activity_visible && (actorId === targetId
      || ((user.profile_visibility === 'EVERYONE' || user.friends)
        && !user.blocked_by_me && !user.blocked_by_peer)) };
  }
}
