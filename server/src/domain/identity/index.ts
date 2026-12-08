import { createModule, actor, body, type DomainDependencies } from '../module.js';
import { IdentityService, type ProfilePatch } from './service.js';
import type { Privacy } from '../../foundation/dto.js';
export function createIdentityModule(d: DomainDependencies) {
  const service = new IdentityService(d);
  return createModule('identity', {
    'POST /auth/register': request => service.register(body(request)),
    'POST /auth/login': request => service.login(body(request)),
    'POST /auth/refresh': request => service.refresh(body<{ refreshToken: string }>(request).refreshToken),
    'POST /auth/logout': request => service.logout(actor(request)),
    'POST /auth/password-reset/request': request => service.resetRequest(body<{ email: string }>(request).email),
    'POST /auth/password-reset/confirm': request => { const input = body<{ token: string; newPassword: string }>(request); return service.resetConfirm(input.token, input.newPassword); },
    'GET /me': request => service.self(actor(request)),
    'PATCH /me': request => service.profile(actor(request), body<ProfilePatch>(request)),
    'PUT /me/password': request => { const input = body<{ currentPassword: string; newPassword: string }>(request); return service.changePassword(actor(request), input.currentPassword, input.newPassword); },
    'PATCH /me/privacy': request => service.privacy(actor(request), body<Partial<Privacy>>(request)),
  });
}
