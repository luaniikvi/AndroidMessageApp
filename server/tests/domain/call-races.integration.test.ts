import {test} from 'node:test';
import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
import {resolve} from 'node:path';
import {withTestDatabase} from './database-host.js';
import {migrate,discoverMigrations} from '../../src/foundation/migrations.js';
import {createApp} from '../../src/bootstrap/app.js';
import {testConfig} from './test-host.js';
import {runtimePorts} from './runtime-ports.js';
import {providerClient} from './provider-host.js';
import type {Call,Conversation,Session} from '../../src/foundation/dto.js';
test('call reverse-create/end/timeout races, restart sweep and signaling rate guard',async()=>{
  await withTestDatabase(async db=>{
    await migrate(db.pool,await discoverMigrations(resolve('migrations')));
    let now=Date.now();
    const {app,auth,calls,callSignaling}=await createApp({config:testConfig,database:db,clock:()=>now,logger:false,
      messagingFactory:async d=>({ports:runtimePorts(d.access).ports,async register(){},async close(){}})});
    const {request:req}=await providerClient(app);
    try{
      const a:Session=await req('POST','/auth/register',{email:'a@example.invalid',password:'test-password',displayName:'A'},undefined,201);
      const b:Session=await req('POST','/auth/register',{email:'b@example.invalid',password:'test-password',displayName:'B'},undefined,201);
      const a2:Session=await req('POST','/auth/login',{email:a.user.email,password:'test-password'});
      const aa=await auth.authenticate('Bearer '+a.accessToken),bb=await auth.authenticate('Bearer '+b.accessToken);
      const direct:Conversation=await req('POST','/conversations/direct',{peerId:b.user.id},a,201);
      const create=(s:Session)=>app.inject({method:'POST',url:'/api/v1/calls',payload:{conversationId:direct.id,mode:'AUDIO',clientRequestId:randomUUID()},headers:{authorization:'Bearer '+s.accessToken}});
      const result=await Promise.all([create(a),create(b)]);
      assert.deepEqual(result.map(r=>r.statusCode).sort(),[201,409]);
      let row:Call=result.find(r=>r.statusCode===201)!.json().data;
      const caller=row.callerId===a.user.id?a:b;
      await req('POST',`/calls/${row.id}/cancel`,{},caller);
      row=(await create(a)).json().data;
      await req('POST',`/calls/${row.id}/cancel`,{},a2,403);
      await req('GET',`/calls/${row.id}/ice-config`,undefined,a,503);
      now+=45000;
      // Timeout vừa tới và accept đua nhau: terminal không được rollback hoặc hồi sinh.
      await Promise.all([calls.sweep(),req('POST',`/calls/${row.id}/accept`,{},b)]);
      assert.equal((await req<Call>('GET','/calls/'+row.id,undefined,b)).state,'ENDED');
      assert.equal((await db.query('SELECT 1 FROM domain.call_user_locks')).rowCount,0);
      row=(await create(a)).json().data;
      await req('POST',`/calls/${row.id}/accept`,{},b);
      const offer={requestId:'signal',signalId:randomUUID(),callId:row.id,negotiationId:randomUUID(),type:'OFFER' as const,sdp:'test raw sdp must not persist'};
      await callSignaling.authorizeAndRoute(aa,offer);
      const stored=(await db.query('SELECT * FROM domain.call_signaling_state WHERE call_id=$1',[row.id])).rows[0]!;
      assert.ok(!JSON.stringify(stored).includes(offer.sdp));
      await db.query('UPDATE domain.call_signaling_state SET rate_count=240 WHERE call_id=$1',[row.id]);
      await assert.rejects(callSignaling.authorizeAndRoute(aa,offer),{code:'RATE_LIMITED'});
      const ends=await Promise.all([calls.command(aa,row.id,'end','HANGUP'),calls.command(bb,row.id,'end','CONNECTION_FAILED')]);
      assert.equal(ends[0]!.endedAt,ends[1]!.endedAt);assert.equal(ends[0]!.endReason,ends[1]!.endReason);
      row=(await create(a)).json().data;
      await db.query('UPDATE domain.sessions SET revoked_at=now() WHERE id=$1',[aa.sessionId]);
      // Worker sau khởi động lại không phụ thuộc timer trong RAM hoặc callback logout trước đó.
      await calls.sweep();
      assert.equal((await req<Call>('GET','/calls/'+row.id,undefined,b)).endReason,'SESSION_REVOKED');
    }finally{await app.close();}
  });
});
