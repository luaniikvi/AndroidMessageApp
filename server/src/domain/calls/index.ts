import { createStubModule, type DomainDependencies } from '../stub.js';
import type { CallSignalingPort } from '../../foundation/ports.js';
import { unavailable } from '../../foundation/errors.js';
export const createCallsModule = (_dependencies: DomainDependencies) => createStubModule('calls');
export const createCallSignalingStub = (): CallSignalingPort => ({
  // Fail closed cho mọi signal cho đến khi Mốc 4 được tích hợp và kiểm thử.
  async authorizeAndRoute() { return unavailable('calls'); },
});
