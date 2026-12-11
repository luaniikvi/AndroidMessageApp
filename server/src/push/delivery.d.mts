export type PushSender = (token: string, data: Record<string, string>) => Promise<void>;
export function firebaseSender(projectId: string, getAccessToken: () => Promise<string>,
  options?: { http?: typeof fetch; timeoutMs?: number }): PushSender;
