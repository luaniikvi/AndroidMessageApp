export interface Config {
  port: number;
  host: string;
  databaseUrl: string;
  accessSecret: string;
  accessLifetimeSeconds: number;
  refreshLifetimeSeconds: number;
  resetLifetimeSeconds: number;
  messagingFactoryModule?: string;
  resetDeliveryModule?: string;
  push?: { mode: 'disabled' } | { mode: 'fcm'; projectId: string; tokenProviderModule: string };
  turnUrls?: string[];
  turnSecret?: string;
  turnTtlSeconds?: number;
  trustedProxies: string[];
  dbStatementTimeoutMs: number;
  dbLockTimeoutMs: number;
  dbIdleInTransactionTimeoutMs: number;
  /** Requests allowed per authenticated credential (or address) per minute. */
  rateLimitMax: number;
}

const DEFAULT_TRUSTED_PROXIES = '127.0.0.1/32,::1/128';

function seconds(value: string | undefined, fallback: number): number {
  const result = Number(value ?? fallback);
  if (!Number.isSafeInteger(result) || result < 1) throw new Error('Invalid positive integer config');
  return result;
}

function milliseconds(value: string | undefined, fallback: number): number {
  const result = Number(value ?? fallback);
  if (!Number.isSafeInteger(result) || result < 1) throw new Error('Invalid positive millisecond config');
  return result;
}

function proxyList(value: string | undefined): string[] {
  const raw = value ?? DEFAULT_TRUSTED_PROXIES;
  if (raw.trim().toLowerCase() === 'none') return [];
  const entries = raw.split(',').map(entry => entry.trim()).filter(Boolean);
  if (!entries.length) throw new Error('TRUSTED_PROXY_CIDRS must list at least one address or subnet');
  return entries;
}

// Compose supplies raw credentials separately so punctuation in passwords is safe.
export function databaseUrl(env: NodeJS.ProcessEnv): string {
  if (env.DATABASE_URL) return env.DATABASE_URL;
  if (!env.PGHOST || !env.PGUSER || !env.PGPASSWORD || !env.PGDATABASE) {
    throw new Error('DATABASE_URL is required');
  }
  return `postgresql://${encodeURIComponent(env.PGUSER)}:${encodeURIComponent(env.PGPASSWORD)}@${env.PGHOST}:5432/${encodeURIComponent(env.PGDATABASE)}`;
}

export function loadConfig(env: NodeJS.ProcessEnv = process.env): Config {
  const pushMode = env.PUSH_PROVIDER ?? 'disabled';
  if (!['disabled', 'fcm'].includes(pushMode)) throw new Error('Invalid PUSH_PROVIDER');
  if (pushMode === 'fcm' && (!env.FCM_PROJECT_ID?.trim() || !env.FCM_TOKEN_PROVIDER_MODULE?.trim())) {
    throw new Error('FCM requires FCM_PROJECT_ID and FCM_TOKEN_PROVIDER_MODULE');
  }
  if (pushMode === 'disabled' && (env.FCM_PROJECT_ID || env.FCM_TOKEN_PROVIDER_MODULE)) {
    throw new Error('FCM configuration requires PUSH_PROVIDER=fcm');
  }
  const connection = databaseUrl(env);
  const url = new URL(connection);
  if (!['postgres:', 'postgresql:'].includes(url.protocol)) throw new Error('PostgreSQL URL required');
  if (!env.ACCESS_TOKEN_SECRET || Buffer.byteLength(env.ACCESS_TOKEN_SECRET) < 32) {
    throw new Error('ACCESS_TOKEN_SECRET must contain at least 32 bytes');
  }
  const port = seconds(env.PORT, 3101);
  if (port > 65535) throw new Error('Invalid PORT');
  return {
    port, host: env.HOST ?? '127.0.0.1', databaseUrl: connection,
    accessSecret: env.ACCESS_TOKEN_SECRET,
    accessLifetimeSeconds: seconds(env.ACCESS_LIFETIME_SECONDS, 900),
    refreshLifetimeSeconds: seconds(env.REFRESH_LIFETIME_SECONDS, 90 * 24 * 60 * 60),
    resetLifetimeSeconds: seconds(env.RESET_LIFETIME_SECONDS, 900),
    messagingFactoryModule: env.MESSAGING_FACTORY_MODULE,
    resetDeliveryModule: env.RESET_DELIVERY_MODULE,
    push: pushMode === 'fcm' ? { mode: 'fcm', projectId: env.FCM_PROJECT_ID!.trim(),
      tokenProviderModule: env.FCM_TOKEN_PROVIDER_MODULE!.trim() } : { mode: 'disabled' },
    turnUrls: env.TURN_URLS?.split(',').map(value=>value.trim()).filter(Boolean),
    turnSecret: env.TURN_SECRET,
    turnTtlSeconds: Math.min(seconds(env.TURN_TTL_SECONDS,300),600),
    trustedProxies: proxyList(env.TRUSTED_PROXY_CIDRS),
    dbStatementTimeoutMs: milliseconds(env.DB_STATEMENT_TIMEOUT_MS, 15000),
    dbLockTimeoutMs: milliseconds(env.DB_LOCK_TIMEOUT_MS, 5000),
    dbIdleInTransactionTimeoutMs: milliseconds(env.DB_IDLE_IN_TRANSACTION_TIMEOUT_MS, 15000),
    // One chat screen legitimately polls a few endpoints per message (inbox invalidation,
    // presence, receipts); 100/min left no headroom and surfaced as "Thao tác quá nhanh".
    rateLimitMax: seconds(env.RATE_LIMIT_MAX, 300),
  };
}
