import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { withTestDatabase } from '../domain/database-host.js';
import { createApp } from '../../src/bootstrap/app.js';
import { integratedMessaging } from '../../src/bootstrap/integrated.js';
import { testConfig } from '../domain/test-host.js';
import type { Session } from '../../src/foundation/dto.js';

test('group room membership, invite, three peers, targeted signaling, replay and removal',async()=>{
 await withTestDatabase(async db=>{
  const config={...testConfig,turnUrls:['turn:127.0.0.1:3478'],turnSecret:'test-only-turn-secret'};
  const {app}=await createApp({config,database:db,logger:false,messagingFactory:integratedMessaging()});
  async function post(path:string,payload:object,session?:Session,status=200){
   const r=await app.inject({method:'POST',url:'/api/v1'+path,payload,headers:session?{authorization:'Bearer '+session.accessToken}:{}});
   assert.equal(r.statusCode,status,r.body);
   return r.json().data;
  }
  const register=(name:string):Promise<Session>=>post('/auth/register',{email:name+'@example.invalid',password:'Integration-test-only',displayName:name},undefined,201);
  try {
   const [a,b,c,d]=await Promise.all([register('amy'),register('bob'),register('cam'),register('dan')]);
   const friend=await post('/friend-requests',{targetUserId:a.user.id},d,201);
   const accepted=await app.inject({method:'PUT',url:'/api/v1/friend-requests/'+friend.id,
     payload:{action:'ACCEPT'},headers:{authorization:'Bearer '+a.accessToken}});
   assert.equal(accepted.statusCode,200);
   const direct=await post('/conversations/direct',{peerId:a.user.id},d);
   const group=await post('/groups',{name:'Room',memberIds:[b.user.id,c.user.id],clientRequestId:randomUUID()},a,201);
   const path='/group-calls/'+group.id;
   const join={action:'join',peer:randomUUID(),seq:1,ack:0,signals:[],video:true};
   await post(path,join,d,404);
   const active=async(session:Session)=>{
     const res=await app.inject({method:'GET',url:'/api/v1'+path,headers:{authorization:'Bearer '+session.accessToken}});
     return res.json().data?.active;
   };
   assert.equal(await active(a),null);
   await post(path,{...join,roomId:randomUUID()},a,410);
   const first=await post(path,join,a);
   assert.equal((await active(b)).roomId,first.roomId);
   assert.equal((await active(b)).caller,'amy');
   assert.equal(await active(d),undefined);
   assert.equal(first.peers.length,1);
   assert.ok(first.ice.iceServers.length);
   const ring={conversationId:direct.id,mode:'AUDIO',clientRequestId:randomUUID()};
   await post('/calls',ring,d,409);
   const second={...join,peer:randomUUID()};
   await post(path,{...second,video:false},b,409);
   await post(path,{...second,roomId:randomUUID()},b,410);
   await post(path,{...second,roomId:first.roomId},b);
   const muted=await post(path,{...second,action:'sync',seq:2,mic:false,camera:false},b);
   assert.equal(muted.peers[1].mic,false);
   assert.equal(muted.peers[1].camera,false);
   assert.equal((await post(path,second,b)).peers[1].mic,false);
   const invites=await db.query("SELECT payload FROM messaging.push_outbox WHERE conversation_id=$1",[group.id]);
   assert.equal(invites.rowCount,2);
   for(const invite of invites.rows) assert.equal(invite.payload.groupMode,'VIDEO');
   const third={...join,peer:randomUUID()};
   assert.equal((await post(path,third,c)).peers.length,3);
   const offer={...join,action:'sync',seq:2,signals:[{to:second.peer,data:'offer'}]};
   await post(path,offer,a);
   await post(path,offer,a);
   assert.equal((await post(path,{...third,action:'sync'},c)).signals.length,0);
   const received=await post(path,{...second,action:'sync'},b);
   assert.deepEqual(received.signals,[{from:join.peer,data:'offer',n:1}]);
   assert.equal((await post(path,{...second,action:'sync',ack:1},b)).signals.length,0);
   const removed=await app.inject({method:'DELETE',url:'/api/v1/groups/'+group.id+'/members/'+b.user.id,headers:{authorization:'Bearer '+a.accessToken}});
   assert.equal(removed.statusCode,200);
   await post(path,{...second,action:'sync'},b,404);
   assert.equal((await post(path,{...join,action:'sync'},a)).peers.length,2);
   await post(path,{...third,action:'leave'},c);
   await post(path,{...third,action:'sync'},c,410);
   await post(path,{...join,action:'leave'},a);
   await post(path,{...join,action:'leave'},a);
   await post('/calls',ring,d,201);
   await post(path,join,a,409);
   const history=await app.inject({method:'GET',url:'/api/v1/conversations/'+group.id+'/messages?limit=12',headers:{authorization:'Bearer '+a.accessToken}});
   const items=history.json().data.items;
   assert.deepEqual(items.map((m:{groupCall:{kind:string}})=>m.groupCall.kind),['START','JOIN','JOIN','LEAVE','END']);
   assert.equal(items[0].id,(await db.query('SELECT message_id FROM messaging.push_outbox WHERE conversation_id=$1',[group.id])).rows[0]?.message_id);
   assert.ok(items.every((m:{groupCall:{roomId:string}})=>m.groupCall.roomId===first.roomId));
   assert.equal(await active(a),null);
   await post(path,{...second,roomId:first.roomId},c,410);
   assert.ok(items.some((row:{text:string})=>row.text.includes('đã kết thúc')));
   const ended=await db.query("SELECT payload FROM messaging.push_outbox WHERE conversation_id=$1 AND payload->>'type'='group.ended'",[group.id]);
   assert.equal(ended.rowCount,1);
   assert.equal(ended.rows[0]?.payload.roomId,first.roomId);
  } finally {await app.close();}
 });
});
