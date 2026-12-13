import { AppError } from '../../foundation/errors.js';
export interface ResetDelivery { send(input: { email: string; token: string; expiresAt: string }): Promise<void> }
// Plugin riêng cho email/provider; không thay đổi API public và không log token.
export async function loadResetDelivery(moduleUrl?: string): Promise<ResetDelivery> {
  if (!moduleUrl) return { async send() { throw new AppError(503, 'SERVICE_UNAVAILABLE', 'Reset delivery chưa cấu hình'); } };
  const module = await import(moduleUrl) as { createResetDelivery?: () => Promise<ResetDelivery> };
  if (!module.createResetDelivery) throw new Error('Reset delivery module must export createResetDelivery');
  return module.createResetDelivery();
}
