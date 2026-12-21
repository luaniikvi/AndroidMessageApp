import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { withTestDatabase } from './database-host.js';
import { createApp } from '../../src/bootstrap/app.js';
import { testConfig } from './test-host.js';
import { runtimePorts } from './runtime-ports.js';
import { providerClient } from './provider-host.js';
import type { Conversation, FriendRequest, Page, Poll, Session, UserPublic } from '../../src/foundation/dto.js';

test('M3 PostgreSQL adversarial security/concurrency/snapshot/rollback and missing production dependencies', async () => {
  await withTestDatabase(async db => {
    let fake!: ReturnType<typeof runtimePorts>;
    const deliveries: { token: string }[] = [];
    const { app, access } = await createApp({ config: testConfig, database: db, logger: false, delivery: { async send(input) { deliveries.push(input); } },
      messagingFactory: async d => { fake = runtimePorts(d.access); return { ports: fake.ports, async register() {}, async close() {} }; } });
    const { request: req } = await providerClient(app);
    try {
      const [a,b,c] = await Promise.all(['A','B','C'].map(name => req<Session>('POST','/auth/register',{email:name+'@example.invalid',password:'test-password',displayName:name},undefined,201))) as [Session,Session,Session];
      const headers = { authorization: `Bearer ${a.accessToken}` };
      const invites = await Promise.all([1,2].map(() => app.inject({method:'POST',url:'/api/v1/friend-requests',payload:{targetUserId:b.user.id},headers})));
      assert.deepEqual(invites.map(r=>r.statusCode).sort(),[201,409]);
      const invite: FriendRequest = invites.find(r=>r.statusCode===201)!.json().data;
      const accepts = await Promise.all([1,2].map(() => app.inject({method:'PUT',url:'/api/v1/friend-requests/'+invite.id,payload:{action:'ACCEPT'},headers:{authorization:`Bearer ${b.accessToken}`}})));
      assert.deepEqual(accepts.map(r=>r.statusCode).sort(),[200,409]);
      const groupInput = {name:'Concurrency',memberIds:[b.user.id,c.user.id],clientRequestId:randomUUID()};
      const groups = await Promise.all([1,2].map(()=>req<Conversation>('POST','/groups',groupInput,a,201)));
      assert.equal(groups[0]!.id,groups[1]!.id);
      const group=groups[0]!;
      const pollInput={question:'Race?',options:['A','B'],clientMessageId:randomUUID()};
      const polls = await Promise.all([1,2].map(()=>req<{poll:Poll}>('POST',`/conversations/${group.id}/polls`,pollInput,a,201)));
      assert.equal(polls[0]!.poll.id,polls[1]!.poll.id);
      const poll=polls[0]!.poll;
      await Promise.all(poll.options.map(o=>req('PUT',`/polls/${poll.id}/vote`,{optionId:o.id},b)));
      assert.equal((await req<Poll>('GET',`/polls/${poll.id}`,undefined,b)).totalVoters,1);
      await Promise.all([
        req('POST',`/polls/${poll.id}/close`,{},a),
        app.inject({method:'PUT',url:`/api/v1/polls/${poll.id}/vote`,payload:{optionId:poll.options[0]!.id},headers:{authorization:`Bearer ${b.accessToken}`}}).then(r=>assert.ok([200,409].includes(r.statusCode),r.body)),
      ]);
      await req('PUT',`/polls/${poll.id}/vote`,{optionId:poll.options[0]!.id},b,409);
      await Promise.all([
        app.inject({method:'PUT',url:`/api/v1/groups/${group.id}/owner`,payload:{userId:b.user.id},headers}),
        app.inject({method:'PUT',url:`/api/v1/groups/${group.id}/owner`,payload:{userId:c.user.id},headers}),
      ]);
      assert.equal((await db.query("SELECT 1 FROM domain.memberships WHERE conversation_id=$1 AND left_at IS NULL AND role='OWNER'",[group.id])).rowCount,1);
      const page:Page<UserPublic>=await req('GET','/users?limit=1',undefined,a);
      await db.query("UPDATE domain.list_snapshots SET expires_at=now()-interval '1 second'");
      await req('GET','/users?cursor='+page.nextCursor,undefined,a,400);
      await req('GET','/users?cursor=',undefined,a,400);
      await req('GET',"/users?q="+encodeURIComponent("' OR 1=1 --"),undefined,a);
      await req('PATCH','/me',{bio:'private'},b);
      await req('PATCH','/me/privacy',{profileVisibility:'FRIENDS',activityVisible:false},b);
      assert.equal((await req<UserPublic>('GET','/users/'+b.user.id,undefined,c)).bio,null);
      assert.equal((await req<UserPublic>('GET','/users/'+b.user.id,undefined,a)).bio,'private');
      await req('POST','/auth/password-reset/request',{email:a.user.email});
      await db.query("UPDATE domain.password_resets SET expires_at=now()-interval '1 second'");
      await req('POST','/auth/password-reset/confirm',{token:deliveries[0]!.token,newPassword:'new-password'},undefined,422);
      const avatarId=randomUUID();
      fake.attachments.set(avatarId,{userId:a.user.id,attachment:{id:avatarId,purpose:'AVATAR',fileName:'test.png',mimeType:'image/png',sizeBytes:10,createdAt:new Date().toISOString()}});
      await req('PATCH','/me',{avatarAttachmentId:avatarId},a);
      await req('PATCH','/me',{avatarAttachmentId:avatarId},b,403);
      await req('PATCH','/me/privacy',{profileVisibility:'FRIENDS'},a);
      assert.equal((await access.getUserPublic(c.user.id,a.user.id)).avatarAttachmentId,null);
      assert.equal((await access.getUserPublic(b.user.id,a.user.id)).avatarAttachmentId,avatarId);
      await req('PATCH','/me/privacy',{profileVisibility:'EVERYONE'},a);
      const direct:Conversation=await req('POST','/conversations/direct',{peerId:c.user.id},a,201);
      fake.state.failSummary=true;
      await req('POST','/conversations/direct',{peerId:c.user.id},b,503);
      fake.state.failSummary=false;
      assert.equal((await db.query('SELECT 1 FROM domain.conversations WHERE direct_pair_key=$1',[[b.user.id,c.user.id].sort().join(':')])).rowCount,0);
      await req('PUT','/blocks/'+c.user.id,{},a);
      assert.equal((await access.getUserPublic(c.user.id,a.user.id)).avatarAttachmentId,null);
      await access.authorize(a.user.id,direct.id,'READ');
      await assert.rejects(access.authorize(a.user.id,direct.id,'SEND'),{code:'USER_BLOCKED'});
      const solo:Conversation=await req('POST','/groups',{name:'Solo',memberIds:[],clientRequestId:randomUUID()},a,201);
      await req('POST',`/groups/${solo.id}/leave`,{},a);
      assert.ok((await db.query('SELECT archived_at FROM domain.conversations WHERE id=$1',[solo.id])).rows[0]!.archived_at);
      const integrated=await createApp({config:testConfig,database:db,logger:false});
      try {
        const response=await integrated.app.inject({method:'GET',url:`/api/v1/conversations/${direct.id}`,headers});
        assert.equal(response.statusCode,503);assert.equal(response.json().error.code,'SERVICE_UNAVAILABLE');
      }finally{await integrated.app.close();}
    }finally{await app.close();}
  });
});
