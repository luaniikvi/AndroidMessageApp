import type { FastifyError, FastifyInstance } from 'fastify';
import type { ActorSession, Authenticator } from './auth.js';
import { AppError } from './errors.js';

declare module 'fastify' {
  interface FastifyContextConfig { public?: boolean }
  interface FastifyRequest { actor: ActorSession | null }
}
export function installHttpFoundation(app: FastifyInstance, auth: Authenticator) {
  app.decorateRequest('actor', null);
  app.addHook('preValidation', async request => {
    if (request.routeOptions.config.public !== true) request.actor = await auth.authenticate(request.headers.authorization);
  });
  app.setNotFoundHandler((_request, _reply) => { throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy endpoint'); });
  app.setErrorHandler<FastifyError>((error, request, reply) => {
    let normalized: AppError;
    if (error instanceof AppError) normalized = error;
    else if ('status' in error && typeof error.status === 'number' && typeof error.code === 'string'
      && error.status >= 400 && error.status < 500) normalized = new AppError(error.status, error.code, error.code);
    else if (error.validation) {
      const cursorInvalid=error.validationContext==='querystring'&&error.validation.some(detail=>detail.instancePath==='/cursor');
      if(cursorInvalid){
        reply.code(400).send({error:{code:'INVALID_CURSOR',message:'Cursor không hợp lệ',fields:null},requestId:request.id});
        return;
      }
      const fields: Record<string, string[]> = {};
      for (const detail of error.validation) {
        const key = detail.instancePath.replace(/^\//, '').replaceAll('/', '.')
          || String(detail.params.missingProperty ?? detail.params.additionalProperty ?? error.validationContext ?? 'request');
        (fields[key] ??= []).push(detail.message ?? 'Không hợp lệ');
      }
      normalized = new AppError(422, 'VALIDATION_ERROR', 'Nội dung không hợp lệ', fields);
    } else if (error.statusCode === 429) normalized = new AppError(429, 'RATE_LIMITED', 'Quá nhiều yêu cầu');
    else if (error.statusCode === 413) normalized = new AppError(413, 'FILE_TOO_LARGE', 'Request quá lớn');
    else if (error.statusCode && error.statusCode >= 400 && error.statusCode < 500) normalized = new AppError(400, 'INVALID_REQUEST', 'Request không hợp lệ');
    else {
      // Không log error/query/body/token: lỗi driver có thể chứa giá trị nhạy cảm.
      app.log.error({ requestId: request.id, code: 'INTERNAL_ERROR' }, 'Request failed');
      normalized = new AppError(500, 'INTERNAL_ERROR', 'Lỗi nội bộ');
    }
    reply.code(normalized.status).send({ error: { code: normalized.code, message: normalized.message, fields: normalized.fields }, requestId: request.id });
  });
}
export const success = <T>(data: T, requestId: string) => ({ data, requestId });
