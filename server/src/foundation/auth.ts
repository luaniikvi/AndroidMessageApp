import { SignJWT, jwtVerify, errors } from 'jose';
import type { Sql } from './db.js';
import { AppError } from './errors.js';

export interface ActorSession { userId: string; sessionId: string; expiresAt?: string }
export interface SessionLookup { isActive(actor: ActorSession): Promise<boolean> }

export class PgSessionLookup implements SessionLookup {
  constructor(private readonly sql: Sql) {}
  async isActive(actor: ActorSession): Promise<boolean> {
    const result = await this.sql.query(
      `SELECT 1 FROM domain.sessions WHERE id=$1 AND user_id=$2
       AND revoked_at IS NULL AND refresh_expires_at > now()`, [actor.sessionId, actor.userId]);
    return result.rowCount === 1;
  }
}

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
export class Authenticator {
  private readonly key: Uint8Array;
  constructor(secret: string, private readonly sessions: SessionLookup) {
    this.key = new TextEncoder().encode(secret);
  }
  async issue(actor: ActorSession, lifetimeSeconds: number): Promise<string> {
    return new SignJWT({ sid: actor.sessionId }).setProtectedHeader({ alg: 'HS256' })
      .setSubject(actor.userId).setIssuer('android-message-app').setAudience('android-message-app-v1')
      .setIssuedAt().setExpirationTime(`${lifetimeSeconds}s`).sign(this.key);
  }
  async authenticate(header: string | undefined, includeExpiry = false): Promise<ActorSession> {
    if (!header?.startsWith('Bearer ')) throw new AppError(401, 'AUTH_REQUIRED', 'Cần đăng nhập');
    let actor: ActorSession;
    try {
      const { payload } = await jwtVerify(header.slice(7), this.key, {
        algorithms: ['HS256'], issuer: 'android-message-app', audience: 'android-message-app-v1', requiredClaims: ['exp', 'iat', 'sub', 'sid'],
      });
      if (typeof payload.sub !== 'string' || typeof payload.sid !== 'string'
        || !uuid.test(payload.sub) || !uuid.test(payload.sid)) throw new Error('Invalid claims');
      actor = { userId: payload.sub, sessionId: payload.sid, ...(includeExpiry ? {expiresAt: new Date(payload.exp! * 1000).toISOString()} : {}) };
    } catch (error) {
      if (error instanceof errors.JWTExpired) throw new AppError(401, 'TOKEN_EXPIRED', 'Token hết hạn');
      throw new AppError(401, 'AUTH_REQUIRED', 'Token không hợp lệ');
    }
    // Luôn kiểm tra DB: token chưa hết hạn vẫn mất hiệu lực ngay khi session bị thu hồi.
    if (!await this.sessions.isActive(actor)) throw new AppError(401, 'SESSION_REVOKED', 'Phiên đã bị thu hồi');
    return actor;
  }
}
