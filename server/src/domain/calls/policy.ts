import type { ActorSession } from '../../foundation/auth.js';
import type { CallRow } from './repository.js';
import { AppError } from '../../foundation/errors.js';
export function participant(row: CallRow, actor: ActorSession) {
  if (![row.caller_id,row.callee_id].includes(actor.userId)) throw new AppError(404,'NOT_FOUND','Không tìm thấy cuộc gọi');
}
export function selected(row: CallRow, actor: ActorSession, allowRingingCallee = false) {
  participant(row,actor);
  return (actor.userId===row.caller_id && actor.sessionId===row.caller_session_id)
    || (actor.userId===row.callee_id && (actor.sessionId===row.callee_session_id || (allowRingingCallee && row.state==='RINGING')));
}
export function control(row: CallRow, actor: ActorSession, allowRingingCallee = false) {
  if (!selected(row,actor,allowRingingCallee)) throw new AppError(403,'CALL_NOT_PARTICIPANT','Session không được chọn cho cuộc gọi');
}
export function stateConflict(): never { throw new AppError(409,'CALL_STATE_CONFLICT','Thao tác không phù hợp trạng thái cuộc gọi'); }
