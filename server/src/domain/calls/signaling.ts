import { createHash } from 'node:crypto';
import { Ajv } from 'ajv';
import addFormats from 'ajv-formats';
import type { ActorSession } from '../../foundation/auth.js';
import type { CallSignal } from '../../foundation/dto.js';
import type { CallSignalingPort } from '../../foundation/ports.js';
import { AppError } from '../../foundation/errors.js';
import { mutate } from '../../foundation/domain-tx.js';
import { loadSpecification } from '../specification.js';
import { control, stateConflict } from './policy.js';
import type { CallService } from './service.js';

export async function createCallSignaling(calls:CallService):Promise<CallSignalingPort> {
  const spec=await loadSpecification(),ajv=new Ajv({strict:false});addFormats.default(ajv);ajv.addSchema(spec.common);ajv.addSchema(spec.domain);
  const validate=ajv.compile({$ref:'https://contracts.androidmessageapp.local/contracts/domain/schema.json#/$defs/CallSignal'});
  return {async authorizeAndRoute(actor:ActorSession,signal:CallSignal) {
    if(!validate(signal))throw new AppError(422,'VALIDATION_ERROR','Signal schema không hợp lệ');
    if(('sdp' in signal && Buffer.byteLength(signal.sdp??'','utf8')>65536)||('candidate' in signal && Buffer.byteLength(signal.candidate?.candidate??'','utf8')>4096))throw new AppError(422,'VALIDATION_ERROR','Signal vượt giới hạn byte');
    // get() chốt timeout/revocation trước để lỗi signal không rollback trạng thái terminal.
    await calls.get(actor,signal.callId);
    return mutate(calls.d.db,actor,async tx=>{
      const row=await calls.row(tx,signal.callId,actor);control(row,actor);
      if(!['CONNECTING','ACTIVE'].includes(row.state))stateConflict();
      const caller=actor.userId===row.caller_id;
      if(signal.type==='OFFER'&&!caller||signal.type==='ANSWER'&&caller)throw new AppError(403,'CALL_NOT_PARTICIPANT','Sai vai trò signaling');
      const state=await calls.repository.signaling(tx,row.id);
      const now=calls.clock();
      if(now-state.rate_window_at.getTime()>=60000){state.rate_window_at=new Date(now);state.rate_count=0;}
      if(state.rate_count>=240)throw new AppError(429,'RATE_LIMITED','Quá nhiều signal trong một phút');
      state.rate_count++;
      const payloadHash=createHash('sha256').update(JSON.stringify({actor,signal})).digest('hex');
      const previous=state.signal_fingerprints[signal.signalId];
      if(previous&&previous!==payloadHash)throw new AppError(409,'IDEMPOTENCY_CONFLICT','signalId bị dùng cho payload khác');
      if(state.retired_negotiation_ids.includes(signal.negotiationId))throw new AppError(409,'CALL_SIGNAL_STALE','Negotiation đã cũ');
      if(signal.type==='OFFER') {
        if(state.negotiation_id!==signal.negotiationId) {
          if(state.negotiation_id)state.retired_negotiation_ids.push(state.negotiation_id);
          if(state.retired_negotiation_ids.length>100)throw new AppError(429,'RATE_LIMITED','Quá nhiều negotiation');
          state.negotiation_id=signal.negotiationId;state.answered=false;
        } else if(!previous)throw new AppError(409,'CALL_SIGNAL_STALE','OFFER mới cần negotiationId mới');
      } else if(state.negotiation_id!==signal.negotiationId)throw new AppError(409,'CALL_SIGNAL_STALE','Negotiation không hiện hành');
      if(signal.type==='ANSWER') {
        if(state.answered&&!previous)throw new AppError(409,'CALL_SIGNAL_STALE','ANSWER đã có');
        state.answered=true;
      }
      if(Object.keys(state.signal_fingerprints).length>=5000&&!previous)throw new AppError(429,'RATE_LIMITED','Quá nhiều signal trong call');
      state.signal_fingerprints[signal.signalId]=payloadHash;
      await tx.query('UPDATE domain.call_signaling_state SET negotiation_id=$2,retired_negotiation_ids=$3,signal_fingerprints=$4,answered=$5,rate_window_at=$6,rate_count=$7 WHERE call_id=$1',
        [row.id,state.negotiation_id,state.retired_negotiation_ids,JSON.stringify(state.signal_fingerprints),state.answered,state.rate_window_at,state.rate_count]);
      const field=caller?'caller_signaling_seen_at':'callee_signaling_seen_at';
      await tx.query(`UPDATE domain.calls SET ${field}=$2 WHERE id=$1`,[row.id,new Date(calls.clock())]);
      const peerSessionId=caller?row.callee_session_id:row.caller_session_id;
      if(!peerSessionId)stateConflict();
      return {peerSessionId,normalizedSignal:signal};
    });
  }};
}

// Đề xuất IR-09: gateway gọi heartbeat mỗi <=10s cho session được chọn còn socket hợp lệ.
// Chưa là public HTTP/socket contract; N2 cần review, không thêm relay trong N1.
export interface SignalingActivity {
  heartbeat(actor:ActorSession,callId:string):Promise<void>;
}
