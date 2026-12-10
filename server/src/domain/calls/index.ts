import { createModule,actor,body,params } from '../module.js';
import type { PageQuery } from '../../foundation/pagination.js';
import type { CallService } from './service.js';
export function createCallsModule(service:CallService) {
  return createModule('calls',{
    'POST /calls':async(request,reply)=>{const result=await service.create(actor(request),body(request));reply.code(result.created?201:200);return result.call;},
    'GET /calls':request=>service.history(actor(request),request.query as PageQuery),
    'GET /calls/{callId}':request=>service.get(actor(request),params(request).callId!),
    'POST /calls/{callId}/accept':request=>service.command(actor(request),params(request).callId!,'accept'),
    'POST /calls/{callId}/reject':request=>service.command(actor(request),params(request).callId!,'reject',body<{reason:'DECLINED'|'PERMISSION_DENIED'}>(request).reason),
    'POST /calls/{callId}/cancel':request=>service.command(actor(request),params(request).callId!,'cancel'),
    'POST /calls/{callId}/connected':request=>service.command(actor(request),params(request).callId!,'connected'),
    'POST /calls/{callId}/end':request=>service.command(actor(request),params(request).callId!,'end',body<{reason:'HANGUP'|'CONNECTION_FAILED'}>(request).reason),
    'GET /calls/{callId}/ice-config':request=>service.ice(actor(request),params(request).callId!),
  });
}
