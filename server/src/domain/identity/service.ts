import { randomUUID } from 'node:crypto';
import type { ActorSession } from '../../foundation/auth.js';
import type { Tx } from '../../foundation/db.js';
import type { Privacy, Session } from '../../foundation/dto.js';
import { AppError } from '../../foundation/errors.js';
import { mutate, lockUsers } from '../../foundation/domain-tx.js';
import { emit, event } from '../../foundation/events.js';
import { hashPassword, verifyPassword, newOpaqueToken, hashToken } from '../../foundation/security.js';
import type { DomainDependencies } from '../module.js';
import { IdentityRepository } from './repository.js';

export interface ProfilePatch { displayName?: string; username?: string; bio?: string | null; avatarAttachmentId?: string | null }
export class IdentityService {
  readonly repository = new IdentityRepository();
  private readonly dummyHash = hashPassword('internal-dummy-password');
  constructor(private readonly d: DomainDependencies) {}
  private async session(tx: Tx, userId: string, sessionId: string = randomUUID()): Promise<Session> {
    const refreshToken = newOpaqueToken();
    const refreshExpiresAt = new Date(Date.now() + this.d.config.refreshLifetimeSeconds * 1000).toISOString();
    await tx.query(`INSERT INTO domain.sessions(id,user_id,refresh_token_hash,refresh_expires_at) VALUES($1,$2,$3,$4)
      ON CONFLICT(id) DO UPDATE SET refresh_token_hash=$3, refresh_expires_at=$4`, [sessionId, userId, hashToken(refreshToken), refreshExpiresAt]);
    const accessToken = await this.d.auth.issue({ userId, sessionId }, this.d.config.accessLifetimeSeconds);
    return { user: await this.repository.self(tx, userId), accessToken,
      accessExpiresAt: new Date(Date.now() + this.d.config.accessLifetimeSeconds * 1000).toISOString(), refreshToken, refreshExpiresAt };
  }
  private async checkUsername(tx: Tx, id: string, username?: string) {
    if (username && (await tx.query('SELECT 1 FROM domain.users WHERE username=$1 AND id<>$2', [username.toLowerCase(), id])).rowCount) {
      const message = 'Tên người dùng đã được sử dụng';
      throw new AppError(409, 'ALREADY_EXISTS', message, { username: [message] });
    }
  }
  async register(input: { email: string; password: string; displayName: string; username?: string }) {
    const passwordHash = await hashPassword(input.password);
    return mutate(this.d.db, null, async tx => {
      const id = randomUUID();
      await this.checkUsername(tx, id, input.username);
      const values = [id, input.email.trim().toLowerCase(), input.displayName];
      if (input.username) values.push(input.username.toLowerCase());
      const result = await tx.query(`INSERT INTO domain.users(id,email,display_name,username)
        VALUES($1,$2,$3,${input.username ? '$4' : 'DEFAULT'}) ON CONFLICT(email) DO NOTHING RETURNING id`, values);
      if (!result.rowCount) throw new AppError(409, 'ALREADY_EXISTS', 'Email đã được sử dụng');
      await tx.query('INSERT INTO domain.credentials(user_id,password_hash) VALUES($1,$2)', [id, passwordHash]);
      await tx.query('INSERT INTO domain.user_privacy(user_id) VALUES($1)', [id]);
      return this.session(tx, id);
    });
  }
  async login(input: { email: string; password: string }) {
    const user = await this.repository.byEmail(this.d.db, input.email.trim().toLowerCase());
    if (!await verifyPassword(input.password, user?.password_hash ?? await this.dummyHash) || !user) throw new AppError(401, 'AUTH_REQUIRED', 'Thông tin đăng nhập không đúng');
    return mutate(this.d.db, null, async tx => {
      await lockUsers(tx, [user.id]);
      // Password có thể vừa bị reset trong lúc scrypt chạy ngoài transaction.
      const current = await this.repository.byEmail(tx, input.email.trim().toLowerCase());
      if (current?.password_hash !== user.password_hash) throw new AppError(401, 'AUTH_REQUIRED', 'Thông tin đăng nhập đã thay đổi');
      return this.session(tx, user.id);
    });
  }
  async refresh(token: string) {
    return mutate(this.d.db, null, async tx => {
      const session = (await tx.query<{ id: string; user_id: string }>(`SELECT id,user_id FROM domain.sessions
        WHERE refresh_token_hash=$1 AND revoked_at IS NULL AND refresh_expires_at > now() FOR UPDATE`, [hashToken(token)])).rows[0];
      if (!session) throw new AppError(401, 'AUTH_REQUIRED', 'Refresh token không hợp lệ');
      return this.session(tx, session.user_id, session.id);
    });
  }
  async revoke(tx: Tx, userId: string, except?: string, only?: string) {
    const result = await tx.query<{ id: string }>(`UPDATE domain.sessions SET revoked_at=now() WHERE user_id=$1 AND revoked_at IS NULL
      AND ($2::uuid IS NULL OR id<>$2) AND ($3::uuid IS NULL OR id=$3) RETURNING id`, [userId, except ?? null, only ?? null]);
    const ids = result.rows.map(row => row.id);
    await this.d.revokeCalls(tx, ids);
    for (const sessionId of ids) {
      emit(tx, this.d.messaging.events, event('session.revoked', null, { sessionId }));
      tx.afterCommit(() => this.d.messaging.events.revokeSession(sessionId));
    }
  }
  async logout(actor: ActorSession) {
    return mutate(this.d.db, actor, async tx => { await this.revoke(tx, actor.userId, undefined, actor.sessionId); return null; });
  }
  async resetRequest(email: string) {
    const normalized = email.trim().toLowerCase();
    await mutate(this.d.db, null, async tx => {
      const user = await this.repository.byEmail(tx, normalized);
      if (!user) return;
      const token = newOpaqueToken(), expiresAt = new Date(Date.now() + this.d.config.resetLifetimeSeconds * 1000).toISOString();
      await tx.query('INSERT INTO domain.password_resets(id,user_id,token_hash,expires_at) VALUES($1,$2,$3,$4)', [randomUUID(), user.id, hashToken(token), expiresAt]);
      // Delivery là tác dụng phụ sau commit; response không tiết lộ email có tồn tại hoặc delivery thành công.
      tx.afterCommit(() => this.d.delivery.send({ email: normalized, token, expiresAt }));
    });
    return { accepted: true as const };
  }
  async resetConfirm(token: string, password: string) {
    const passwordHash = await hashPassword(password);
    return mutate(this.d.db, null, async tx => {
      const reset = (await tx.query<{ id: string; user_id: string }>(`SELECT id,user_id FROM domain.password_resets
        WHERE token_hash=$1 AND used_at IS NULL AND expires_at > now() FOR UPDATE`, [hashToken(token)])).rows[0];
      if (!reset) throw new AppError(422, 'VALIDATION_ERROR', 'Reset token sai, đã dùng hoặc hết hạn', { token: ['Không hợp lệ'] });
      await lockUsers(tx, [reset.user_id]);
      await tx.query('UPDATE domain.credentials SET password_hash=$2,updated_at=now() WHERE user_id=$1', [reset.user_id, passwordHash]);
      await tx.query('UPDATE domain.password_resets SET used_at=now() WHERE user_id=$1 AND used_at IS NULL', [reset.user_id]);
      await this.revoke(tx, reset.user_id);
      return null;
    });
  }
  async changePassword(actor: ActorSession, currentPassword: string, newPassword: string) {
    const passwordHash = await hashPassword(newPassword);
    return mutate(this.d.db, actor, async tx => {
      await lockUsers(tx, [actor.userId]);
      const row = (await tx.query<{ password_hash: string }>('SELECT password_hash FROM domain.credentials WHERE user_id=$1', [actor.userId])).rows[0]!;
      if (!await verifyPassword(currentPassword, row.password_hash)) throw new AppError(422, 'VALIDATION_ERROR', 'Mật khẩu hiện tại không đúng', { currentPassword: ['Không đúng'] });
      await tx.query('UPDATE domain.credentials SET password_hash=$2,updated_at=now() WHERE user_id=$1', [actor.userId, passwordHash]);
      await this.revoke(tx, actor.userId, actor.sessionId);
      return null;
    });
  }
  self(actor: ActorSession) { return this.repository.self(this.d.db, actor.userId); }
  async profile(actor: ActorSession, input: ProfilePatch) {
    return mutate(this.d.db, actor, async tx => {
      if (input.avatarAttachmentId) await this.d.messaging.attachments.assertAssignable(actor.userId, input.avatarAttachmentId, 'AVATAR', undefined, tx);
      const old = await this.repository.self(tx, actor.userId);
      await this.checkUsername(tx, actor.userId, input.username);
      await tx.query('UPDATE domain.users SET display_name=$2,bio=$3,avatar_attachment_id=$4,username=COALESCE($5,username) WHERE id=$1',
        [actor.userId, input.displayName ?? old.displayName, input.bio === undefined ? old.bio : input.bio, input.avatarAttachmentId === undefined ? old.avatarAttachmentId : input.avatarAttachmentId, input.username?.toLowerCase()]);
      return this.repository.self(tx, actor.userId);
    });
  }
  async privacy(actor: ActorSession, input: Partial<Privacy>) {
    return mutate(this.d.db, actor, async tx => {
      await tx.query('UPDATE domain.user_privacy SET profile_visibility=COALESCE($2,profile_visibility),activity_visible=COALESCE($3,activity_visible), allow_stranger_messages=COALESCE($4,allow_stranger_messages), allow_stranger_calls=COALESCE($5,allow_stranger_calls) WHERE user_id=$1',
        [actor.userId, input.profileVisibility, input.activityVisible, input.allowStrangerMessages, input.allowStrangerCalls]);
      return (await this.repository.self(tx, actor.userId)).privacy;
    });
  }
}
