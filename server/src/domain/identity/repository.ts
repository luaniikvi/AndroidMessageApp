import type { Sql } from '../../foundation/db.js';
import type { UserSelf } from '../../foundation/dto.js';
import { AppError } from '../../foundation/errors.js';

export class IdentityRepository {
  async self(sql: Sql, id: string): Promise<UserSelf> {
    const { rows } = await sql.query<{
      id: string; email: string; display_name: string; username: string; avatar_attachment_id: string | null; bio: string | null;
      created_at: Date; profile_visibility: 'EVERYONE' | 'FRIENDS'; activity_visible: boolean; allow_stranger_messages: boolean; allow_stranger_calls: boolean;
    }>('SELECT u.*,p.profile_visibility,p.activity_visible,p.allow_stranger_messages,p.allow_stranger_calls FROM domain.users u JOIN domain.user_privacy p ON p.user_id=u.id WHERE u.id=$1', [id]);
    const user = rows[0];
    if (!user) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy tài khoản');
    return { id: user.id, email: user.email, displayName: user.display_name, username: user.username, avatarAttachmentId: user.avatar_attachment_id,
      bio: user.bio, createdAt: user.created_at.toISOString(), privacy: { profileVisibility: user.profile_visibility, activityVisible: user.activity_visible,
        allowStrangerMessages: user.allow_stranger_messages, allowStrangerCalls: user.allow_stranger_calls } };
  }
  async byEmail(sql: Sql, email: string) {
    return (await sql.query<{ id: string; password_hash: string }>(`SELECT u.id,c.password_hash FROM domain.users u
      JOIN domain.credentials c ON c.user_id=u.id WHERE u.email=$1`, [email])).rows[0];
  }
}
