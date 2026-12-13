import {test} from 'node:test';
import assert from 'node:assert/strict';
import type {DomainDependencies} from '../../src/domain/module.js';
import type {Tx} from '../../src/foundation/db.js';
import {IdentityService} from '../../src/domain/identity/service.js';
import {ConversationService} from '../../src/domain/conversations/service.js';
import {SocialService} from '../../src/domain/social/service.js';
import {GroupService} from '../../src/domain/groups/service.js';
import {PollService} from '../../src/domain/polls/service.js';
const actor={userId:'actor',sessionId:'session'};
function dependencies():DomainDependencies {
  const tx:Tx={async query(){return {rows:[{id:'session'}],rowCount:1,command:'SELECT',oid:0,fields:[]};},afterCommit(){}} as Tx;
  return {db:{transaction:async<T>(work:(tx:Tx)=>Promise<T>)=>work(tx)},access:{authorize:async()=>({conversationId:'g',type:'GROUP',memberIds:['actor'],myRole:'MEMBER'})},
    messaging:{attachments:{async assertAssignable(){throw Object.assign(new Error('deny'),{code:'ACCESS_DENIED'});}}}} as unknown as DomainDependencies;
}
test('identity reset request for missing email keeps accepted response without invoking delivery',async()=>{
  const d=dependencies(),service=new IdentityService(d);
  service.repository.byEmail=async()=>undefined;
  assert.deepEqual(await service.resetRequest('missing@example.invalid'),{accepted:true});
});
test('DIRECT and social self-interaction guards reject before DB access',async()=>{
  const d=dependencies();
  await assert.rejects(new ConversationService(d).direct(actor,actor.userId),{code:'VALIDATION_ERROR'});
  const social=new SocialService(d);
  await assert.rejects(social.send(actor,actor.userId),{code:'VALIDATION_ERROR'});
  await assert.rejects(social.block(actor,actor.userId,true),{code:'VALIDATION_ERROR'});
});
test('activity privacy denies before reading presence adapter',async()=>{
  const d=dependencies();d.access.getActivityPolicy=async()=>({allowed:false});
  assert.deepEqual(await new SocialService(d).activity(actor,'target'),{userId:'target',state:'UNKNOWN',lastSeenAt:null});
});
test('group owner guards cannot be bypassed by self promotion or owner leave',async()=>{
  const d=dependencies(),service=new GroupService(d);
  service.repository.lock=async()=>({id:'g'});
  await assert.rejects(service.role(actor,'g','target','ADMIN'),{code:'ROLE_REQUIRED'});
  await assert.rejects(service.create(actor,{name:'g',memberIds:['actor'],clientRequestId:'key'}),{code:'VALIDATION_ERROR'});
  await assert.rejects(service.remove(actor,'g','actor'),{code:'VALIDATION_ERROR'});
  d.access.authorize=async()=>({conversationId:'g',type:'GROUP',memberIds:['actor','target'],myRole:'OWNER'});
  service.repository.members=async()=>[{user_id:'actor',role:'OWNER',joined_at:new Date()},{user_id:'target',role:'MEMBER',joined_at:new Date()}];
  await assert.rejects(service.leave(actor,'g'),{code:'OWNER_TRANSFER_REQUIRED'});
});
test('poll rejects closed vote before option write or message creation',async()=>{
  const d=dependencies(),service=new PollService(d);
  service.repository.row=async()=>({id:'poll',conversation_id:'g',creator_id:'actor',question:'q',closed:true,version:1,created_at:new Date(),client_message_id:'key',payload_fingerprint:'hash'});
  await assert.rejects(service.vote(actor,'poll','option'),{code:'POLL_CLOSED'});
});
