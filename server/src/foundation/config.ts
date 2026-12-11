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
}

function seconds(value: string | undefined, fallback: number): number {
  const result = Number(value ?? fallback);
  if (!Number.isSafeInteger(result) || result < 1) throw new Error('Invalid positive integer config');
  return result;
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
  if (!env.DATABASE_URL) throw new Error('DATABASE_URL is required');
  const url = new URL(env.DATABASE_URL);
  if (!['postgres:', 'postgresql:'].includes(url.protocol)) throw new Error('PostgreSQL URL required');
  if (!env.ACCESS_TOKEN_SECRET || Buffer.byteLength(env.ACCESS_TOKEN_SECRET) < 32) {
    throw new Error('ACCESS_TOKEN_SECRET must contain at least 32 bytes');
  }
  const port = seconds(env.PORT, 3101);
  if (port > 65535) throw new Error('Invalid PORT');
  return {
    port, host: env.HOST ?? '127.0.0.1', databaseUrl: env.DATABASE_URL,
    accessSecret: env.ACCESS_TOKEN_SECRET,
    accessLifetimeSeconds: seconds(env.ACCESS_LIFETIME_SECONDS, 900),
    refreshLifetimeSeconds: seconds(env.REFRESH_LIFETIME_SECONDS, 2592000),
    resetLifetimeSeconds: seconds(env.RESET_LIFETIME_SECONDS, 900),
    messagingFactoryModule: env.MESSAGING_FACTORY_MODULE,
    resetDeliveryModule: env.RESET_DELIVERY_MODULE,
    push: pushMode === 'fcm' ? { mode: 'fcm', projectId: env.FCM_PROJECT_ID!.trim(),
      tokenProviderModule: env.FCM_TOKEN_PROVIDER_MODULE!.trim() } : { mode: 'disabled' },
    turnUrls: env.TURN_URLS?.split(',').map(value=>value.trim()).filter(Boolean),
    turnSecret: env.TURN_SECRET,
    turnTtlSeconds: Math.min(seconds(env.TURN_TTL_SECONDS,300),600),
  };
}
