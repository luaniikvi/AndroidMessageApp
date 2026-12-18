import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { once as onceEvent, EventEmitter } from 'node:events';
function once(socket:Socket,name:string,options:{signal:AbortSignal}) {
 const emitter=new EventEmitter();
 const handler=(...args:unknown[])=>emitter.emit('event',...args);
 socket.once(name,handler);
 return onceEvent(emitter,'event',options).finally(()=>socket.off(name,handler));
}
import { io, type Socket } from 'socket.io-client';
import type { HTTPMethods } from 'fastify';
import { withTestDatabase } from '../domain/database-host.js';
import { createApp } from '../../src/bootstrap/app.js';
import { integratedMessaging } from '../../src/bootstrap/integrated.js';
import { loadConfig } from '../../src/foundation/config.js';
import type { Session, Conversation, Message, Poll, Call, ConversationSummary } from '../../src/foundation/dto.js';
import { loadSpecification } from '../../src/domain/specification.js';
import { Ajv } from 'ajv';
import addFormats from 'ajv-formats';
import type { Tx } from '../../src/foundation/db.js';
import { PollService } from '../../src/domain/polls/service.js';
import type { DomainDependencies } from '../../src/domain/module.js';
import { Pagination } from '../../src/foundation/pagination.js';

test('real N1+N2 PostgreSQL HTTP/socket integration: auth, messages, files, policies, polls, calls, revoke and rollback',async()=>{
 await withTestDatabase(async db=>{
  const config=loadConfig({DATABASE_URL:process.env.TEST_DATABASE_URL,ACCESS_TOKEN_SECRET:'integration-test-secret-32-bytes-only'});
  config.turnUrls=['turn:127.0.0.1:3478'];config.turnSecret='test-only-turn-secret';config.turnTtlSeconds=300;
  const spec=await loadSpecification(), ajv=new Ajv({strict:false});addFormats.default(ajv);ajv.addSchema(spec.common);ajv.addSchema(spec.domain);
  const covered=new Set<string>();
  const push:Record<string,string>[]=[];
  let resetToken='';
  const factory=integratedMessaging({sendPush:async(_token,data)=>{push.push(data);}});
  const host=await createApp({config,database:db,logger:false,messagingFactory:factory,delivery:{async send(input){resetToken=input.token;}}});
  const {app}=host;
  const sockets:Socket[]=[];
  const base=await app.listen({host:'127.0.0.1',port:0});
  async function req<T>(method:HTTPMethods,path:string,payload?:object,session?:Session,status=200):Promise<T>{
   const r=await app.inject({method,url:'/api/v1'+path,payload,headers:session?{authorization:'Bearer '+session.accessToken}:{}});
   assert.equal(r.statusCode,status,`${method} ${path}: ${r.body}`);
   const result=r.json();assert.equal(typeof result.requestId,'string');
   const op=spec.operations.find(op=>op.method===method&&new RegExp('^'+op.path.replace(/\{\w+\}/g,'[^/]+')+'$').test(path.split('?')[0]!));
   if(status<300&&op){assert.ok(ajv.validate({$ref:'https://contracts.androidmessageapp.local/contracts/domain/schema.json#/$defs/'+op.response},result.data),JSON.stringify(ajv.errors));covered.add(op.operationId);}
   return result.data;
  }
  const register=(name:string)=>req<Session>('POST','/auth/register',{email:name+'@example.invalid',password:'Integration-test-only',displayName:name},undefined,201);
  async function connect(session:Session){
   const s=io(base+'/v1',{auth:{accessToken:session.accessToken},reconnection:false});sockets.push(s);
   await once(s,'connect',{signal:AbortSignal.timeout(5000)});return s;
  }
  const command=(s:Socket,name:string,data:object)=>s.timeout(5000).emitWithAck(name,{requestId:randomUUID(),...data});
  try{
   const [a,b,c,d,e]=await Promise.all([register('alice'),register('bob'),register('charlie'),register('dave'),register('eve')]);
   const aSocket=await connect(a),bSocket=await connect(b),cSocket=await connect(c);
   const bad=io(base+'/v1',{auth:{accessToken:'bad'},reconnection:false});sockets.push(bad);
   const denied=await once(bad,'connect_error',{signal:AbortSignal.timeout(5000)});assert.ok(denied[0]);
   await req('GET','/me',undefined,undefined,401);
   const request=await req<{id:string}>('POST','/friend-requests',{targetUserId:b.user.id},a,201);
   await req('PUT','/friend-requests/'+request.id,{action:'ACCEPT'},b);
   assert.equal((await req<{state:string}>('GET','/users/'+b.user.id+'/activity',undefined,a)).state,'ONLINE');
   // Accepting the friendship already created the direct conversation.
   const direct=await req<Conversation>('POST','/conversations/direct',{peerId:b.user.id},a,200);
   assert.equal(direct.stranger,false);
   assert.equal((await req<Conversation>('POST','/conversations/direct',{peerId:b.user.id},a)).id,direct.id);
   assert.equal((await command(cSocket,'conversation.subscribe',{conversationId:direct.id})).ok,false);
   for(const s of [aSocket,bSocket])assert.equal((await command(s,'conversation.subscribe',{conversationId:direct.id})).ok,true);
   await req('PUT','/devices/'+randomUUID(),{platform:'ANDROID',pushToken:'test-device-b',notificationsEnabled:true},b);
   const incoming=once(bSocket,'message.created',{signal:AbortSignal.timeout(5000)});
   const key=randomUUID();const body={type:'TEXT',text:'hello integrated',clientMessageId:key};
   const message=await req<Message>('POST',`/conversations/${direct.id}/messages`,body,a,201);
   assert.equal((await incoming)[0].data.message.id,message.id);
   assert.equal((await req<Message>('POST',`/conversations/${direct.id}/messages`,body,a)).id,message.id);
   await req('POST',`/conversations/${direct.id}/messages`,{...body,text:'changed'},a,409);
   // Push is durable now: the message write only enqueues an outbox job and the worker
   // delivers it asynchronously, so wait for the provider call instead of assuming inline.
   for (let attempt = 0; attempt < 100 && !push.some(x => x.messageId === message.id); attempt++) {
    await new Promise(resolve => setTimeout(resolve, 50));
   }
   assert.ok(push.some(x=>x.messageId===message.id), 'durable outbox worker did not deliver the message push');
   assert.equal((await req<Conversation>('GET','/conversations/'+direct.id,undefined,b)).summary.unreadCount,1);
   const receipt=once(aSocket,'receipt.updated',{signal:AbortSignal.timeout(5000)});
   await req('PUT',`/conversations/${direct.id}/receipts`,{readUpToSeq:message.seq},b);
   assert.equal((await receipt)[0].data.cursor.readUpToSeq,message.seq);
   assert.equal((await req<Conversation>('GET','/conversations/'+direct.id,undefined,b)).summary.unreadCount,0);
   const typing=once(aSocket,'typing.changed',{signal:AbortSignal.timeout(5000)});
   assert.equal((await command(bSocket,'typing.set',{conversationId:direct.id,isTyping:true})).ok,true);await typing;
   const reply=await req<Message>('POST',`/conversations/${direct.id}/messages`,{type:'TEXT',text:'reply',clientMessageId:randomUUID(),replyToMessageId:message.id},b,201);
   assert.equal(reply.replyTo?.messageId,message.id);
   await req('PUT',`/messages/${message.id}/reactions/heart`,{},b);
   await req('PUT',`/conversations/${direct.id}/pins/${message.id}`,{},a);
   const search=await req<{items:Message[]}>('GET',`/conversations/${direct.id}/messages/search?q=hello`,undefined,b);assert.equal(search.items[0]?.id,message.id);
   const page=await req<{items:Message[];nextCursor:string}>('GET',`/conversations/${direct.id}/messages?limit=1`,undefined,b);assert.ok(page.nextCursor);
   assert.equal((await req<{items:Message[]}>('GET',`/conversations/${direct.id}/messages?before=${page.nextCursor}`,undefined,b)).items[0]?.id,message.id);
   const target=await req<Conversation>('POST','/conversations/direct',{peerId:c.user.id},a,201);
   await req('POST',`/messages/${message.id}/forward`,{targetConversationId:target.id,clientMessageId:randomUUID()},a,201);
   const recalled=await req<Message>('POST',`/messages/${message.id}/recall`,{},a);assert.equal(recalled.text,null);assert.equal(recalled.pinned,false);
   const form=new FormData();form.append('file',new Blob(['server file']),'sample.txt');form.append('purpose','CHAT');form.append('conversationId',direct.id);
   const upload=await fetch(base+'/api/v1/attachments',{method:'POST',headers:{authorization:'Bearer '+a.accessToken},body:form});assert.equal(upload.status,201);
   const file: {id:string}=(await upload.json()).data;
   assert.equal((await fetch(base+`/api/v1/attachments/${file.id}/content`,{headers:{authorization:'Bearer '+b.accessToken}})).status,403);
   await req('POST',`/conversations/${direct.id}/messages`,{type:'FILE',attachmentIds:[file.id],clientMessageId:randomUUID()},a,201);
   const preview=async()=> (await req<Conversation>('GET','/conversations/'+direct.id,undefined,b)).summary.lastMessagePreview;
   assert.equal(await preview(),'Tệp đính kèm');
   const audio=await readFile(new URL('../messaging/fixtures/voice-100ms.aac',import.meta.url));
   form.set('file',new Blob([new Uint8Array(audio)],{type:'audio/aac'}),'voice.aac');
   const voice=await fetch(base+'/api/v1/attachments',{method:'POST',headers:{authorization:'Bearer '+a.accessToken},body:form});
   assert.equal(voice.status,201);
   await req('POST',`/conversations/${direct.id}/messages`,{type:'FILE',attachmentIds:[(await voice.json()).data.id],clientMessageId:randomUUID()},a,201);
   assert.equal(await preview(),'Tin nhắn thoại');
   assert.equal(await(await fetch(base+`/api/v1/attachments/${file.id}/content`,{headers:{authorization:'Bearer '+b.accessToken}})).text(),'server file');
   const group=await req<Conversation>('POST','/groups',{name:'Integrated group',memberIds:[b.user.id,c.user.id],clientRequestId:randomUUID()},a,201);
   await command(bSocket,'conversation.subscribe',{conversationId:group.id});
   const pollMessage=once(bSocket,'message.created',{signal:AbortSignal.timeout(5000)});
   const poll=await req<{poll:Poll;message:Message}>('POST',`/conversations/${group.id}/polls`,{question:'When?',options:['AM','PM'],clientMessageId:randomUUID()},a,201);
   assert.equal(poll.message.type,'POLL');assert.equal((await pollMessage)[0].data.message.pollId,poll.poll.id);
   assert.equal((await req<Conversation>('GET','/conversations/'+group.id,undefined,b)).summary.lastMessagePreview,'Bình chọn');
   const voteEvent=once(aSocket,'poll.updated',{signal:AbortSignal.timeout(5000)});
   await req('PUT',`/polls/${poll.poll.id}/vote`,{optionId:poll.poll.options[0]!.id},b);await voteEvent;
   await req('PUT',`/polls/${poll.poll.id}/vote`,{optionId:poll.poll.options[1]!.id},b);
   await req('POST',`/polls/${poll.poll.id}/close`,{},a);
   await req('PUT',`/polls/${poll.poll.id}/vote`,{optionId:poll.poll.options[0]!.id},b,409);
   // Inject a failure only after the real N2 command has written. Both schemas must roll back.
   let modulePorts:DomainDependencies['messaging']|undefined;
   
   // Use the already registered real module via another test composition root, then capture ports.
   const rollbackHost=await createApp({config,database:db,logger:false,messagingFactory:async deps=>{
    const real=await factory(deps);modulePorts=real.ports;return real;
   }});await rollbackHost.app.ready();
   assert.ok(modulePorts);
   const actual=modulePorts.messageCommands;
   const dependencies:DomainDependencies={db,auth:host.auth,access:host.access,config,pagination:new Pagination(config.accessSecret),delivery:{async send(){}},revokeCalls:async()=>{},messaging:{...modulePorts,messageCommands:{async createPollAnnouncement(tx:Tx,input){await actual.createPollAnnouncement(tx,input);throw new Error('forced rollback after real message');}}}};
   const rollbackKey=randomUUID();
   await assert.rejects(new PollService(dependencies).create({userId:a.user.id,sessionId:(await db.query<{id:string}>('SELECT id FROM domain.sessions WHERE user_id=$1',[a.user.id])).rows[0]!.id},group.id,{question:'Rollback',options:['A','B'],clientMessageId:rollbackKey}),/forced rollback/);
   assert.equal((await db.query('SELECT 1 FROM domain.polls WHERE client_message_id=$1',[rollbackKey])).rowCount,0);
   assert.equal((await db.query('SELECT 1 FROM messaging.messages WHERE client_id=$1',[rollbackKey])).rowCount,0);
   await rollbackHost.app.close();
   await req('DELETE',`/groups/${group.id}/members/${b.user.id}`,undefined,a);
   assert.equal((await command(bSocket,'typing.set',{conversationId:group.id,isTyping:true})).ok,false);
   await req('GET',`/conversations/${group.id}/messages`,undefined,b,404);
   await req('PUT','/blocks/'+b.user.id,{},a);
   await req('POST',`/conversations/${direct.id}/messages`,{type:'TEXT',text:'blocked',clientMessageId:randomUUID()},b,403);
   await req('DELETE','/blocks/'+b.user.id,undefined,a);
   const call=await req<Call>('POST','/calls',{conversationId:direct.id,mode:'AUDIO',clientRequestId:randomUUID()},a,201);
   await req('POST',`/calls/${call.id}/accept`,{},b);
   const signal=once(bSocket,'call.signal',{signal:AbortSignal.timeout(5000)});
   const offer={callId:call.id,signalId:randomUUID(),negotiationId:randomUUID(),type:'OFFER',sdp:'v=0'};
   assert.equal((await command(aSocket,'call.signal',offer)).ok,true);assert.equal((await signal)[0].data.fromUserId,a.user.id);
   assert.equal((await command(cSocket,'call.signal',offer)).ok,false);
   await req('POST',`/calls/${call.id}/connected`,{},a);await req('POST',`/calls/${call.id}/connected`,{},b);
   await new Promise(resolve=>setTimeout(resolve,31000));await host.calls.sweep();
   assert.equal((await req<Call>('GET',`/calls/${call.id}`,undefined,a)).state,'ACTIVE','live signaling sessions must refresh N1 call liveness');
   await req('POST',`/calls/${call.id}/end`,{reason:'HANGUP'},a);
   assert.equal((await req<Call>('GET',`/calls/${call.id}`,undefined,b)).state,'ENDED');
   await req('GET','/calls',undefined,b);
   await req('GET','/me',undefined,a);
   await req('PATCH','/me',{bio:'integration bio'},a);
   await req('PATCH','/me/privacy',{activityVisible:false},a);
   await req('GET','/users?q=bob',undefined,a);
   await req('GET','/users/'+b.user.id,undefined,a);
   await req('GET','/users/'+a.user.id+'/activity',undefined,a);
   await req('GET','/friend-requests?direction=incoming',undefined,b);
   await req('GET','/friends',undefined,a);
   await req('DELETE','/friends/'+b.user.id,undefined,a);
   await req('GET','/blocks',undefined,a);
   await req('GET','/conversations',undefined,a);
   await req('PATCH','/conversations/'+direct.id+'/preferences',{muted:true,pinned:true},a);
   await req('PATCH','/groups/'+group.id,{name:'Updated group'},a);
   await req('GET','/groups/'+group.id+'/members',undefined,a);
   await req('POST','/groups/'+group.id+'/members',{userIds:[b.user.id]},a);
   await req('PATCH',`/groups/${group.id}/members/${c.user.id}`,{role:'ADMIN'},a);
   await req('GET','/polls/'+poll.poll.id,undefined,a);
   await req('PUT','/groups/'+group.id+'/owner',{userId:c.user.id},a);
   await req('POST','/groups/'+group.id+'/leave',{},a);
   const declined=await req<Call>('POST','/calls',{conversationId:direct.id,mode:'VIDEO',clientRequestId:randomUUID()},a,201);
   await req('GET',`/calls/${declined.id}/ice-config`,undefined,a);
   await req('POST',`/calls/${declined.id}/reject`,{reason:'DECLINED'},b);
   const cancelled=await req<Call>('POST','/calls',{conversationId:direct.id,mode:'AUDIO',clientRequestId:randomUUID()},a,201);
   await req('POST',`/calls/${cancelled.id}/cancel`,{},a);
   const login=await req<Session>('POST','/auth/login',{email:e.user.email,password:'Integration-test-only'});
   const refreshed=await req<Session>('POST','/auth/refresh',{refreshToken:login.refreshToken});
   await req('PUT','/me/password',{currentPassword:'Integration-test-only',newPassword:'New-password-test-only'},refreshed);
   const disconnect=once(bSocket,'disconnect',{signal:AbortSignal.timeout(5000)});await req('POST','/auth/logout',{},b);await disconnect;
   await req('GET',`/conversations/${direct.id}/messages`,undefined,b,401);
   await req('POST','/auth/password-reset/request',{email:d.user.email});assert.ok(resetToken);
   await req('POST','/auth/password-reset/confirm',{token:resetToken,newPassword:'New-integration-password'});
   await req('GET','/me',undefined,d,401);
   const beforeReconnect=await req<Message>('POST',`/conversations/${target.id}/messages`,{type:'TEXT',text:'offline catch-up',clientMessageId:randomUUID()},a,201);
   cSocket.disconnect();const reconnected=await connect(c);
   assert.equal((await command(reconnected,'conversation.subscribe',{conversationId:target.id})).ok,true);
   assert.equal((await req<{items:Message[]}>('GET',`/conversations/${target.id}/messages?limit=1`,undefined,c)).items[0]?.id,beforeReconnect.id);
   const cActor=await host.auth.authenticate('Bearer '+c.accessToken);
   const shortToken=await host.auth.issue(cActor,1);
   const shortSocket=await connect({...c,accessToken:shortToken});
   await once(shortSocket,'disconnect',{signal:AbortSignal.timeout(5000)});
   assert.ok(e.user.id);
   const summary:ConversationSummary=(await req<Conversation>('GET','/conversations/'+direct.id,undefined,a)).summary;assert.ok(summary.lastSeq>=3);
   assert.deepEqual(spec.operations.filter(op=>!covered.has(op.operationId)).map(op=>op.operationId),[],'46 N1 successful providers must use REAL N2');
   console.log('Integrated provider coverage 46/46 N1 APIs with real N2; PostgreSQL HTTP + Socket.IO');
  }finally{for(const s of sockets)s.disconnect();await app.close();}
 });
});
