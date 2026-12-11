import type { Config } from '../foundation/config.js';
import { AppError } from '../foundation/errors.js';
import { firebaseSender, type PushSender } from './delivery.mjs';

/** Provider module obtains short-lived OAuth tokens; credentials never enter app config/logs. */
export async function loadPushSender(config: Config['push'],
  loadModule: (url: string) => Promise<unknown> = url => import(url)): Promise<PushSender> {
  if (!config || config.mode === 'disabled') return async () => {
    throw new AppError(503, 'SERVICE_UNAVAILABLE', 'Push delivery is disabled');
  };
  try {
    const provider = await loadModule(config.tokenProviderModule) as {
      createAccessTokenProvider?: () => Promise<unknown>;
    };
    if (typeof provider.createAccessTokenProvider !== 'function') throw new Error();
    const getAccessToken = await provider.createAccessTokenProvider();
    if (typeof getAccessToken !== 'function') throw new Error();
    const send = firebaseSender(config.projectId, getAccessToken as () => Promise<string>);
    return async (token, data) => {
      try { await send(token, data); }
      catch (error) {
        // Keep the outward contract redacted, but carry the failure class so the
        // delivery loop can isolate unregistered/transient devices without logging tokens.
        const failure = new AppError(503, 'SERVICE_UNAVAILABLE', 'Push delivery failed') as
          AppError & { pushKind?: string; retryAfterMs?: number };
        const detail = error as { kind?: unknown; retryAfterMs?: unknown } | null;
        if (typeof detail?.kind === 'string') failure.pushKind = detail.kind;
        if (typeof detail?.retryAfterMs === 'number') failure.retryAfterMs = detail.retryAfterMs;
        throw failure;
      }
    };
  } catch {
    throw new Error('FCM token provider could not be initialized');
  }
}
