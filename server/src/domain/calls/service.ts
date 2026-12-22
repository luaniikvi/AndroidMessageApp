import { randomUUID } from 'node:crypto';
import type { ActorSession } from '../../foundation/auth.js';
import type { Tx } from '../../foundation/db.js';
import type { Call, CallEndReason } from '../../foundation/dto.js';
import { AppError } from '../../foundation/errors.js';
import { mutate, lockUsers, fingerprint, assertSession } from '../../foundation/domain-tx.js';
import { emit, event } from '../../foundation/events.js';
import type { PageQuery } from '../../foundation/pagination.js';
import type { DomainDependencies } from '../module.js';
import { SocialRepository } from '../social/repository.js';
import { CallRepository, type CallRow } from './repository.js';
import { participant, selected, control, stateConflict } from './policy.js';
import { iceConfiguration } from './ice.js';

export class CallService {
  readonly repository=new CallRepository();
  constructor(readonly d:DomainDependencies,readonly clock=()=>Date.now()) {}
  project(row:CallRow,actor:ActorSession):Call {
    participant(row,actor);
    return {id:row.id,conversationId:row.conversation_id,callerId:row.caller_id,calleeId:row.callee_id,mode:row.mode,state:row.state,version:row.version,
      createdAt:row.created_at.toISOString(),answeredAt:row.answered_at?.toISOString()??null,connectedAt:row.connected_at?.toISOString()??null,
      endedAt:row.ended_at?.toISOString()??null,expiresAt:row.expires_at?.toISOString()??null,endReason:row.end_reason,endedBy:row.ended_by,
      canControl:row.state!=='ENDED'&&selected(row,actor,true)};
  }
  async row(tx:Tx,id:string,actor:ActorSession) {
    const row=await this.repository.row(tx,id,true);
    if(!row)throw new AppError(404,'NOT_FOUND','Không tìm thấy cuộc gọi');
    participant(row,actor);return row;
  }
  updated(tx:Tx,row:CallRow) { emit(tx,this.d.messaging.events,event('call.updated',row.conversation_id,{callId:row.id,version:row.version})); }
  async finish(tx:Tx,row:CallRow,reason:CallEndReason,endedBy:string|null=null) {
    if(row.state==='ENDED')return row;
    await tx.query(`UPDATE domain.calls SET state='ENDED',version=version+1,ended_at=$2,end_reason=$3,ended_by=$4,expires_at=NULL WHERE id=$1 AND state<>'ENDED'`,[row.id,new Date(this.clock()),reason,endedBy]);
    // Callback/worker cũ không được xóa lock của call mới cùng user.
    await tx.query('DELETE FROM domain.call_user_locks WHERE call_id=$1',[row.id]);
    await tx.query('DELETE FROM domain.call_signaling_state WHERE call_id=$1',[row.id]);
    const result=(await this.repository.row(tx,row.id))!;this.updated(tx,result);return result;
  }
  async expire(tx:Tx,row:CallRow) {
    if(row.state==='ENDED')return row;
    const sessions=await tx.query(`SELECT id FROM domain.sessions WHERE id=ANY($1::uuid[])
      AND revoked_at IS NULL AND refresh_expires_at>now()`,[[row.caller_session_id,row.callee_session_id].filter(Boolean)]);
    if(sessions.rowCount!==(row.callee_session_id?2:1))return this.finish(tx,row,'SESSION_REVOKED');
    if(await new SocialRepository().blocked(tx,row.caller_id,row.callee_id))return this.finish(tx,row,'ACCESS_REVOKED');
    const members=await tx.query('SELECT user_id FROM domain.memberships WHERE conversation_id=$1 AND user_id=ANY($2::uuid[]) AND left_at IS NULL',[row.conversation_id,[row.caller_id,row.callee_id]]);
    if(members.rowCount!==2)return this.finish(tx,row,'ACCESS_REVOKED');
    if(row.expires_at && row.expires_at.getTime()<=this.clock())return this.finish(tx,row,row.state==='RINGING'?'MISSED':'CONNECTION_FAILED');
    if(row.state==='ACTIVE'&&[row.caller_signaling_seen_at,row.callee_signaling_seen_at].some(value=>!value||this.clock()-value.getTime()>30000))return this.finish(tx,row,'DISCONNECTED');
    return row;
  }
  async sweep() {
    return mutate(this.d.db,null,async tx=>{
      const rows=(await tx.query<CallRow>("SELECT * FROM domain.calls WHERE state<>'ENDED' ORDER BY id FOR UPDATE")).rows;
      for(const row of rows)await this.expire(tx,row);
      // Tự sửa orphan lock sau crash hoặc phiên bản cũ; không xóa lock của call còn sống.
      await tx.query("DELETE FROM domain.call_user_locks l USING domain.calls c WHERE l.call_id=c.id AND c.state='ENDED'");
    });
  }
  async endSessions(tx:Tx,sessionIds:string[]) {
    if(!sessionIds.length)return;
    const rows=(await tx.query<CallRow>("SELECT * FROM domain.calls WHERE state<>'ENDED' AND (caller_session_id=ANY($1::uuid[]) OR callee_session_id=ANY($1::uuid[])) ORDER BY id FOR UPDATE",[sessionIds])).rows;
    for(const row of rows)await this.finish(tx,row,'SESSION_REVOKED');
  }
  async block(tx:Tx,a:string,b:string) {
    const rows=(await tx.query<CallRow>("SELECT * FROM domain.calls WHERE state<>'ENDED' AND ((caller_id=$1 AND callee_id=$2) OR(caller_id=$2 AND callee_id=$1)) ORDER BY id FOR UPDATE",[a,b])).rows;
    for(const row of rows)await this.finish(tx,row,'ACCESS_REVOKED');
  }
  async create(actor:ActorSession,input:{conversationId:string;mode:'AUDIO'|'VIDEO';clientRequestId:string}) {
    return mutate(this.d.db,actor,async tx=>{
      const hash=fingerprint({conversationId:input.conversationId,mode:input.mode});
      const existing=(await tx.query<CallRow>('SELECT * FROM domain.calls WHERE caller_id=$1 AND client_request_id=$2 FOR UPDATE',[actor.userId,input.clientRequestId])).rows[0];
      if(existing) {
        if(existing.payload_fingerprint!==hash)throw new AppError(409,'IDEMPOTENCY_CONFLICT','clientRequestId đã dùng cho payload khác');
        return {created:false,call:this.project(await this.expire(tx,existing),actor)};
      }
      const grant=await this.d.access.authorize(actor.userId,input.conversationId,'CALL',tx);
      if(grant.type!=='DIRECT')throw new AppError(422,'VALIDATION_ERROR','Chỉ gọi trong DIRECT');
      const calleeId=grant.memberIds.find(id=>id!==actor.userId);
      if(!calleeId)throw new AppError(409,'STATE_CONFLICT','DIRECT thiếu peer');
      await lockUsers(tx,[actor.userId,calleeId]);
      if (this.d.inGroupCall?.(actor.userId) || this.d.inGroupCall?.(calleeId))
        throw new AppError(409,'USER_BUSY','Một người đang gọi nhóm');
      const busyRows=(await tx.query<CallRow>(`SELECT c.* FROM domain.calls c JOIN domain.call_user_locks l ON l.call_id=c.id
        WHERE l.user_id=ANY($1::uuid[]) ORDER BY c.id FOR UPDATE OF c`,[[actor.userId,calleeId]])).rows;
      for(const row of busyRows)await this.expire(tx,row);
      if((await tx.query('SELECT 1 FROM domain.call_user_locks WHERE user_id=ANY($1::uuid[])',[[actor.userId,calleeId]])).rowCount)throw new AppError(409,'USER_BUSY','Một người đang bận');
      const id=randomUUID(),createdAt=new Date(this.clock());
      await tx.query(`INSERT INTO domain.calls(id,conversation_id,caller_id,callee_id,caller_session_id,mode,state,client_request_id,payload_fingerprint,created_at,expires_at,caller_signaling_seen_at)
        VALUES($1,$2,$3,$4,$5,$6,'RINGING',$7,$8,$9,$10,$9)`,[id,input.conversationId,actor.userId,calleeId,actor.sessionId,input.mode,input.clientRequestId,hash,createdAt,new Date(this.clock()+45000)]);
      for(const userId of [actor.userId,calleeId].sort())await tx.query('INSERT INTO domain.call_user_locks(user_id,call_id) VALUES($1,$2)',[userId,id]);
      const row=(await this.repository.row(tx,id))!;
      emit(tx,this.d.messaging.events,event('call.invited',row.conversation_id,{callId:id,version:row.version}));this.updated(tx,row);
      return {created:true,call:this.project(row,actor)};
    });
  }
  async get(actor:ActorSession,id:string) {
    return mutate(this.d.db,actor,async tx=>this.project(await this.expire(tx,await this.row(tx,id,actor)),actor));
  }
  async history(actor:ActorSession,query:PageQuery) {
    await this.sweep();
    return this.d.pagination.page(this.d.db,actor.userId,`calls:${query.conversationId??''}`,query,
      ()=>this.repository.history(this.d.db,actor.userId,query.conversationId),async id=>{
        const row=await this.repository.row(this.d.db,id);return row?this.project(row,actor):null;
      });
  }
  async command(actor:ActorSession,id:string,action:'accept'|'reject'|'cancel'|'connected'|'end',reason?:'DECLINED'|'PERMISSION_DENIED'|'HANGUP'|'CONNECTION_FAILED') {
    return mutate(this.d.db,actor,async tx=>{
      let row=await this.expire(tx,await this.row(tx,id,actor));
      // Timeout được commit bằng response trạng thái terminal, tuyệt đối không throw rollback việc expire.
      if(row.state==='ENDED') {
        if(!(row.callee_session_id===null&&actor.userId===row.callee_id&&['accept','reject'].includes(action)))control(row,actor);
        return this.project(row,actor);
      }
      if(action==='accept') {
        if(actor.userId!==row.callee_id)throw new AppError(403,'CALL_NOT_PARTICIPANT','Chỉ callee được accept');
        if(row.callee_session_id) {
          if(row.callee_session_id!==actor.sessionId)throw new AppError(409,'CALL_TAKEN','Session khác đã nhận cuộc gọi');
          return this.project(row,actor);
        }
        if(row.state!=='RINGING')stateConflict();
        await tx.query(`UPDATE domain.calls SET state='CONNECTING',callee_session_id=$2,answered_at=$3,expires_at=$4,
          caller_signaling_seen_at=$3,callee_signaling_seen_at=$3,version=version+1 WHERE id=$1`,[id,actor.sessionId,new Date(this.clock()),new Date(this.clock()+30000)]);
      } else if(action==='reject'||action==='cancel') {
        control(row,actor,action==='reject');
        if(row.state!=='RINGING'||(action==='reject'?actor.userId!==row.callee_id:actor.userId!==row.caller_id))stateConflict();
        row=await this.finish(tx,row,action==='cancel'?'CANCELLED':reason as CallEndReason,actor.userId);return this.project(row,actor);
      } else {
        control(row,actor);
        if(!['CONNECTING','ACTIVE'].includes(row.state))stateConflict();
        if(action==='end')return this.project(await this.finish(tx,row,reason as CallEndReason,actor.userId),actor);
        const caller=actor.userId===row.caller_id;
        if(caller?row.caller_media_connected:row.callee_media_connected)return this.project(row,actor);
        const active=caller?row.callee_media_connected:row.caller_media_connected;
        const field=caller?'caller_media_connected':'callee_media_connected';
        await tx.query(`UPDATE domain.calls SET ${field}=true,version=version+1,
          state=CASE WHEN $2 THEN 'ACTIVE' ELSE state END,connected_at=CASE WHEN $2 THEN $3 ELSE connected_at END,
          expires_at=CASE WHEN $2 THEN NULL ELSE expires_at END WHERE id=$1`,[id,active,new Date(this.clock())]);
      }
      row=(await this.repository.row(tx,id))!;this.updated(tx,row);return this.project(row,actor);
    });
  }
  async ice(actor:ActorSession,id:string) {
    const call=await this.get(actor,id);
    if(call.state==='ENDED')stateConflict();
    return mutate(this.d.db,actor,async tx=>{
      const row=await this.row(tx,id,actor);control(row,actor,true);
      if(row.state==='ENDED')stateConflict();
      await this.d.access.authorize(actor.userId,row.conversation_id,'SEND',tx);
      return iceConfiguration(this.d.config,actor.userId,actor.sessionId,this.clock());
    });
  }
  async heartbeat(actor:ActorSession,id:string) {
    await this.get(actor,id);
    return mutate(this.d.db,actor,async tx=>{
      const row=await this.row(tx,id,actor);
      control(row,actor);if(!['CONNECTING','ACTIVE'].includes(row.state))stateConflict();
      await assertSession(tx,actor);
      const field=actor.userId===row.caller_id?'caller_signaling_seen_at':'callee_signaling_seen_at';
      await tx.query(`UPDATE domain.calls SET ${field}=$2 WHERE id=$1`,[id,new Date(this.clock())]);
    });
  }
}
