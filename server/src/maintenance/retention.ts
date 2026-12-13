import type { Sql } from '../foundation/db.js';

export const RETENTION_DEFAULTS = {
  batchSize: 200,
  maxBatchesPerRun: 20,
  deadlineMs: 8_000,
  intervalMs: 15 * 60_000,
  unusedUploadHours: 24,
  orphanedAttachmentHours: 7 * 24,
  passwordResetHours: 7 * 24,
  sessionHours: 30 * 24,
} as const;

export interface RetentionOptions {
  batchSize?: number;
  maxBatchesPerRun?: number;
  deadlineMs?: number;
  intervalMs?: number;
  unusedUploadHours?: number;
  orphanedAttachmentHours?: number;
  passwordResetHours?: number;
  sessionHours?: number;
}

export interface RetentionSummary {
  attachments: number;
  passwordResets: number;
  sessions: number;
  deviceTokens: number;
  batches: number;
  stoppedEarly: boolean;
}

type Category = 'attachments' | 'passwordResets' | 'sessions' | 'deviceTokens';

const ATTACHMENT_BATCH = `
WITH doomed AS (
  SELECT a.id
  FROM messaging.attachments a
  WHERE (
      (NOT a.used AND a.created_at < now() - make_interval(hours => $1::int))
      OR a.created_at < now() - make_interval(hours => $2::int)
    )
    AND NOT EXISTS (SELECT 1 FROM messaging.message_attachments m WHERE m.attachment_id = a.id)
    AND NOT EXISTS (SELECT 1 FROM domain.users u WHERE u.avatar_attachment_id = a.id)
    AND NOT EXISTS (SELECT 1 FROM domain.conversations c WHERE c.avatar_attachment_id = a.id)
  ORDER BY a.created_at, a.id
  LIMIT $3::int
  FOR UPDATE SKIP LOCKED
)
DELETE FROM messaging.attachments a USING doomed d WHERE a.id = d.id
RETURNING a.id`;

const PASSWORD_RESET_BATCH = `
WITH doomed AS (
  SELECT r.id
  FROM domain.password_resets r
  WHERE (r.used_at IS NOT NULL OR r.expires_at < now())
    AND r.created_at < now() - make_interval(hours => $1::int)
  ORDER BY r.created_at, r.id
  LIMIT $2::int
  FOR UPDATE SKIP LOCKED
)
DELETE FROM domain.password_resets r USING doomed d WHERE r.id = d.id
RETURNING r.id`;

const SESSION_BATCH = `
WITH doomed AS (
  SELECT s.id
  FROM domain.sessions s
  WHERE (s.revoked_at IS NOT NULL OR s.refresh_expires_at < now())
    AND s.created_at < now() - make_interval(hours => $1::int)
    AND NOT EXISTS (
      SELECT 1 FROM domain.calls c
      WHERE c.caller_session_id = s.id OR c.callee_session_id = s.id
    )
    AND NOT EXISTS (SELECT 1 FROM messaging.device_tokens d WHERE d.session_id = s.id)
  ORDER BY s.created_at, s.id
  LIMIT $2::int
  FOR UPDATE SKIP LOCKED
)
DELETE FROM domain.sessions s USING doomed d WHERE s.id = d.id
RETURNING s.id`;

// A device token is stale when its session is gone, revoked or expired. Live sessions are
// never touched, so an active device on a still-valid session keeps receiving pushes.
const DEVICE_TOKEN_BATCH = `
WITH doomed AS (
  SELECT d.installation_id
  FROM messaging.device_tokens d
  WHERE NOT EXISTS (
      SELECT 1 FROM domain.sessions s
      WHERE s.id = d.session_id
        AND s.revoked_at IS NULL
        AND s.refresh_expires_at > now()
    )
  ORDER BY d.installation_id
  LIMIT $1::int
  FOR UPDATE SKIP LOCKED
)
DELETE FROM messaging.device_tokens d USING doomed t
WHERE d.installation_id = t.installation_id
RETURNING d.installation_id`;

export class RetentionWorker {
  private readonly options: { [K in keyof typeof RETENTION_DEFAULTS]: number };
  private stopped = false;
  private inFlight?: Promise<RetentionSummary>;

  constructor(private readonly db: Sql, options: RetentionOptions = {}) {
    this.options = { ...RETENTION_DEFAULTS, ...options };
  }

  get intervalMs(): number {
    return this.options.intervalMs;
  }

  sweep(): Promise<RetentionSummary> {
    this.inFlight ??= this.run().finally(() => { this.inFlight = undefined; });
    return this.inFlight;
  }

  async close(): Promise<void> {
    this.stopped = true;
    if (this.inFlight) {
      try { await this.inFlight; } catch { /* The runtime logs sweep failures. */ }
    }
  }

  private async run(): Promise<RetentionSummary> {
    const startedAt = Date.now();
    const summary: RetentionSummary = {
      attachments: 0, passwordResets: 0, sessions: 0, deviceTokens: 0, batches: 0, stoppedEarly: false,
    };
    const expired = () => Date.now() - startedAt >= this.options.deadlineMs;
    const drain = async (sql: string, hours: number[], category: Category) => {
      for (let batch = 0; batch < this.options.maxBatchesPerRun; batch++) {
        if (this.stopped || expired()) { summary.stoppedEarly = true; return; }
        const result = await this.db.query<{ id: string }>(sql, [...hours, this.options.batchSize]);
        const deleted = result.rowCount ?? 0;
        summary[category] += deleted;
        summary.batches++;
        if (deleted < this.options.batchSize) return;
      }
      summary.stoppedEarly = true;
    };
    await drain(ATTACHMENT_BATCH, [this.options.unusedUploadHours, this.options.orphanedAttachmentHours], 'attachments');
    await drain(PASSWORD_RESET_BATCH, [this.options.passwordResetHours], 'passwordResets');
    // Device tokens first: a session sweep can only delete sessions no device points at.
    const deviceDrain = async () => {
      for (let batch = 0; batch < this.options.maxBatchesPerRun; batch++) {
        if (this.stopped || expired()) { summary.stoppedEarly = true; return; }
        const result = await this.db.query<{ installation_id: string }>(DEVICE_TOKEN_BATCH,
          [this.options.batchSize]);
        const deleted = result.rowCount ?? 0;
        summary.deviceTokens += deleted;
        summary.batches++;
        if (deleted < this.options.batchSize) return;
      }
      summary.stoppedEarly = true;
    };
    await deviceDrain();
    await drain(SESSION_BATCH, [this.options.sessionHours], 'sessions');
    return summary;
  }
}