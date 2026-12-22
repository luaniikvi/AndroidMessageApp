import type { FastifyInstance } from 'fastify';
import type { MessagingFactory, MessagingFactoryDependencies } from './factories.js';
import { assertSession } from '../foundation/domain-tx.js';
import { PgSessionLookup } from '../foundation/auth.js';
import type { ActorSession } from '../foundation/auth.js';
import type { Tx } from '../foundation/db.js';
import { AppError } from '../foundation/errors.js';
import type { MessagingPorts } from '../foundation/ports.js';
import type { UUID, V1Event } from '../foundation/dto.js';

interface N2Host {
 ports: {
  ChatSummaryPort: MessagingPorts['chatSummary'];
  MessageCommands: MessagingPorts['messageCommands'];
  AttachmentPort: MessagingPorts['attachments'];
  PresencePort: MessagingPorts['presence'];
  EventPublisher: MessagingPorts['events'] & { publish(event:V1Event,targets?:UUID[]):Promise<void> };
  CallPush(userId:UUID,type:'call.incoming'|'call.ended',callId:UUID,conversationId:UUID):Promise<void>;
 };
}
interface N2HostDependencies {
 db:MessagingFactoryDependencies['db'];
 access:MessagingFactoryDependencies['access'];
 callPolicy:MessagingFactoryDependencies['callSignaling'];
 transaction<T>(work:(tx:Tx)=>Promise<T>):Promise<T>;
 assertActor(tx:Tx,actor:ActorSession):Promise<void>;
 authenticate(token:string):Promise<ActorSession>;
 sessionLive(actor:ActorSession):Promise<boolean>;
 conversationUsers(id:UUID):Promise<UUID[]>;
 devicesMuted(actorId:UUID,conversationId:UUID):Promise<boolean>;
 signalingActivity(actor:ActorSession):Promise<void>;
 send(token:string,data:Record<string,string>):Promise<void>;
}
type CreateMessagingHost = (dependencies:N2HostDependencies,app:FastifyInstance,options:{integrated:true})=>Promise<N2Host>;

export interface IntegratedOptions { sendPush?: (token:string,data:Record<string,string>)=>Promise<void> }
/** Composition adapter: N1 owns domain reads and N2 owns all messaging writes. */
export function integratedMessaging(options:IntegratedOptions = {}):MessagingFactory {
 return async (d:MessagingFactoryDependencies) => {
  let host:N2Host | undefined;
  const current=()=>{if(!host)throw new Error('Messaging module is not registered');return host;};
  const sessions=new PgSessionLookup(d.db);
  const participants=async(id:string)=>{
   const result=await d.db.query<{user_id:string}>('SELECT user_id FROM domain.memberships WHERE conversation_id=$1 AND left_at IS NULL ORDER BY user_id',[id]);
   return result.rows.map(row=>row.user_id);
  };
  const publish=async(e:V1Event)=>{
   if(e.type==='call.invited'||e.type==='call.updated') {
    const row=(await d.db.query<{caller_id:string;callee_id:string;state:string}>('SELECT caller_id,callee_id,state FROM domain.calls WHERE id=$1',[e.data.callId])).rows[0];
    if(!row)return;
    await current().ports.EventPublisher.publish(e,[row.caller_id,row.callee_id]);
    if(e.conversationId && e.type==='call.invited')await current().ports.CallPush(row.callee_id,'call.incoming',e.data.callId,e.conversationId);
    if(e.conversationId && e.type==='call.updated' && row.state==='ENDED')for(const userId of [row.caller_id,row.callee_id])
      await current().ports.CallPush(userId,'call.ended',e.data.callId,e.conversationId);
   } else await current().ports.EventPublisher.publish(e);
  };
  return {
   ports:{
    chatSummary:{getMany:(...args)=>current().ports.ChatSummaryPort.getMany(...args)},
    messageCommands:{
      announceGroupCall:(...args)=>current().ports.MessageCommands.announceGroupCall!(...args),
      createPollAnnouncement:(...args)=>current().ports.MessageCommands.createPollAnnouncement(...args)},
    attachments:{assertAssignable:(...args)=>current().ports.AttachmentPort.assertAssignable(...args)},
    presence:{getVisibleActivity:(...args)=>current().ports.PresencePort.getVisibleActivity(...args)},
    events:{publish,revokeConversationAccess:async(...args)=>current().ports.EventPublisher.revokeConversationAccess(...args),revokeSession:async(...args)=>current().ports.EventPublisher.revokeSession(...args)}
   },
   async register(app){
    const moduleUrl=new URL('../messaging/index.mjs',import.meta.url).href;
    const n2=await import(moduleUrl) as unknown as {createMessagingHost:CreateMessagingHost};
    if(typeof n2.createMessagingHost!=='function')throw new Error('N2 module must export createMessagingHost');
    host=await n2.createMessagingHost({db:d.db,access:d.access,callPolicy:d.callSignaling,
     // One transaction implementation: Foundation executes callbacks only after COMMIT/release.
     transaction:work=>d.db.transaction(work),
     assertActor:async(tx,actor)=>{await tx.query('SELECT pg_advisory_xact_lock_shared(713101,2)');await assertSession(tx,actor);},
     authenticate:token=>d.auth.authenticate('Bearer '+token,true),
     sessionLive:actor=>sessions.isActive(actor),conversationUsers:participants,
     devicesMuted:async(actorId,conversationId)=>(await d.db.query<{muted:boolean}>('SELECT muted FROM domain.conversation_preferences WHERE conversation_id=$1 AND user_id=$2',[conversationId,actorId])).rows[0]?.muted??false,
     signalingActivity:async actor=>{
      const calls=await d.db.query<{id:string}>("SELECT id FROM domain.calls WHERE state IN ('CONNECTING','ACTIVE') AND (caller_session_id=$1 OR callee_session_id=$1)",[actor.sessionId]);
      for(const row of calls.rows)await d.signalingActivity?.heartbeat(actor,row.id);
     },
     send:options.sendPush??(async()=>{throw new AppError(503,'SERVICE_UNAVAILABLE','FCM delivery adapter is not configured');})
    },app,{integrated:true});
   },
   async close(){} // Socket.IO disconnect/close is registered on Fastify preClose by N2.
  };
 };
}
