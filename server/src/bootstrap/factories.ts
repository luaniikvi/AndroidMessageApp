import type { FastifyInstance } from 'fastify';
import type { Authenticator } from '../foundation/auth.js';
import type { Database } from '../foundation/db.js';
import type { AccessPort, CallSignalingPort, DomainPort, MessagingPorts } from '../foundation/ports.js';
import type { SignalingActivity } from '../domain/calls/signaling.js';

export interface MessagingFactoryDependencies {
  db: Database; auth: Authenticator; access: AccessPort; domain: DomainPort; callSignaling: CallSignalingPort;
  signalingActivity?: SignalingActivity;
}
export interface MessagingModule {
  ports: MessagingPorts;
  register(app: FastifyInstance): Promise<void>;
  close(): Promise<void>;
}
export type MessagingFactory = (dependencies: MessagingFactoryDependencies) => Promise<MessagingModule>;

export async function loadMessagingFactory(moduleUrl: string): Promise<MessagingFactory> {
  // Đường dẫn module chỉ do cấu hình triển khai chọn, tuyệt đối không lấy từ HTTP request.
  const module = await import(moduleUrl) as { createMessagingModule?: MessagingFactory };
  if (typeof module.createMessagingModule !== 'function') throw new Error('N2 module must export createMessagingModule');
  return module.createMessagingModule;
}
