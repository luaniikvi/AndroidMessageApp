export type PushKind = 'unregistered' | 'auth' | 'retryable' | 'permanent';
export type PushSender = (token: string, data: Record<string, string>) => Promise<void>;
export class PushError extends Error {
  constructor(kind: PushKind, message: string, retryAfterMs?: number);
  readonly kind: PushKind;
  readonly retryAfterMs: number;
}
export const MAX_PUSH_ATTEMPTS: number;
export function firebaseSender(projectId: string, getAccessToken: () => Promise<string>,
  options?: { http?: typeof fetch; timeoutMs?: number }): PushSender;

export interface PushDevice {
  installation_id: string;
  token: string;
  session_id: string;
  enabled: boolean;
}
export interface PushTransaction {
  query(sql: string, params?: unknown[]): Promise<{ rows: PushDevice[] }>;
}
export interface PushServiceDeps {
  tx: <T>(fn: (t: PushTransaction) => Promise<T>) => Promise<T>;
  access: { authorize(userId: string, conversationId: string, permission: string): Promise<void> };
  sessionLive(input: { userId: string; sessionId: string }): Promise<boolean>;
  devicesMuted(userId: string, conversationId: string): Promise<boolean>;
  conversationUsers(conversationId: string): Promise<string[]>;
  send: PushSender;
  clock?: () => number;
}
export interface PushService {
  message(conversationId: string, senderId: string, messageId: string): Promise<void>;
  call(userId: string, type: string, callId: string, conversationId: string): Promise<void>;
  enqueue(t: PushTransaction, conversationId: string, senderId: string, messageId: string): Promise<void>;
  processDue(options?: { batch?: number }): Promise<number>;
}
export function pushService(deps: PushServiceDeps): PushService;

export interface PushOutboxWorker {
  start(): void;
  drain(): Promise<unknown>;
  stop(): Promise<void>;
}
export function createPushOutboxWorker(push: Pick<PushService, 'processDue'>,
  options?: { intervalMs?: number; batch?: number; onError?: (error: unknown) => void }): PushOutboxWorker;