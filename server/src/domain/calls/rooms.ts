import { randomUUID } from 'node:crypto';
import type { FastifyInstance } from 'fastify';
import { actor, type DomainDependencies } from '../module.js';
import { success } from '../../foundation/http.js';
import { AppError } from '../../foundation/errors.js';
import { iceConfiguration } from './ice.js';
import { assertSession, lockUsers } from '../../foundation/domain-tx.js';

interface Signal { to: string; data: string }
interface Input {
  action: 'join' | 'sync' | 'leave'; peer: string; video: boolean;
  seq: number; ack: number; signals: Signal[];
}
interface Peer {
  id: string; user: string; session: string; seen: number; name: string; seq: number;
  inbox: { from: string; data: string; n: number }[];
}
interface Room { started: number; video: boolean; peers: Peer[]; serial: number }

const uuid = { type: 'string', format: 'uuid' };
const counter = { type: 'integer', minimum: 0, maximum: Number.MAX_SAFE_INTEGER };
const schema = {
  params: {type:'object', properties:{id:uuid}, required:['id']},
  body: { type:'object', additionalProperties:false,
    required:['action','peer','video','seq','ack','signals'],
    properties:{ action:{type:'string', enum:['join','sync','leave']}, peer:uuid,
      video:{type:'boolean'}, seq:counter, ack:counter,
      signals:{type:'array', maxItems:32, items:{type:'object', required:['to','data'],
        additionalProperties:false, properties:{to:uuid,data:{type:'string',maxLength:32000}} } } } }
};

// Single VPS process. Only the invitation persists in chat. SDP and ICE expire with the peer.
export function registerGroupCalls(app: FastifyInstance, d: DomainDependencies) {
  const rooms = new Map<string,Room>();
  d.inGroupCall = user => {
    const cutoff = Date.now()-18000;
    for (const room of rooms.values())
      if (room.peers.some(p => p.user===user && p.seen>cutoff)) return true;
    return false;
  };
  const sweep = () => {
    for (const [id,room] of rooms) {
      room.peers = room.peers.filter(p => p.seen > Date.now()-18000);
      if (!room.peers.length) rooms.delete(id);
    }
  };
  const timer = setInterval(sweep, 10000);
  timer.unref();
  app.addHook('onClose', async () => { clearInterval(timer); rooms.clear(); });
  app.post<{Params:{id:string};Body:Input}>('/api/v1/group-calls/:id', {
    schema, bodyLimit: 128*1024,
  }, async request => {
    const a = actor(request), id = request.params.id, input = request.body;
    const data = await d.db.transaction(async tx => {
      await assertSession(tx,a);
      const grant = await d.access.authorize(a.userId,id,'CALL',tx);
      if (grant.type !== 'GROUP') throw new AppError(422,'VALIDATION_ERROR','Group required');
      if (input.action==='join') await lockUsers(tx,[a.userId]);
      await tx.query('SELECT pg_advisory_xact_lock(713102,hashtext($1))',[id]);
      sweep();
      const room: Room = structuredClone(rooms.get(id) ?? {started:Date.now(),video:input.video,peers:[],serial:0});
      room.peers = room.peers.filter(p => grant.memberIds.includes(p.user));
      let me = room.peers.find(p => p.user===a.userId && p.session===a.sessionId && p.id===input.peer);
      const save = () => {
        if (room.peers.length) rooms.set(id,room);
        else rooms.delete(id);
      };
      if (input.action==='leave') {
        room.peers = room.peers.filter(p => p!==me);
        tx.afterCommit(save);
        if (me && !room.peers.length) {
          const seconds = Math.floor((Date.now()-room.started)/1000);
          await d.messaging.messageCommands.announceGroupCall!(tx,a.userId,id,randomUUID(),room.video,seconds);
        }
        return {};
      }
      if (!me && input.action!=='join') throw new AppError(410,'CALL_ENDED','Peer expired');
      if (room.video!==input.video) throw new AppError(409,'MODE_MISMATCH','Use the active call mode');
      const ids = [...new Set([...room.peers.map(p=>p.user),a.userId])];
      if (input.action==='join' && !me) {
        const busy = await tx.query('SELECT 1 FROM domain.call_user_locks WHERE user_id=$1',[a.userId]);
        if (busy.rowCount || d.inGroupCall?.(a.userId))
          throw new AppError(409,'USER_BUSY','Already in a call');
      }
      const blocked = await tx.query('SELECT 1 FROM domain.blocks WHERE actor_id=ANY($1::uuid[]) AND target_id=ANY($1::uuid[]) LIMIT 1',[ids]);
      if (blocked.rowCount) throw new AppError(403,'USER_BLOCKED','Call unavailable');
      const ice = input.action==='join' ? iceConfiguration(d.config,a.userId,a.sessionId,Date.now()) : undefined;
      if (!me) {
        if (room.peers.length>=4 || room.peers.some(p=>p.user===a.userId || p.id===input.peer))
          throw new AppError(409,'USER_BUSY','Room full or already joined');
        const profile = await tx.query<{display_name:string}>('SELECT display_name FROM domain.users WHERE id=$1',[a.userId]);
        me = {user:a.userId,session:a.sessionId,id:input.peer,name:profile.rows[0]!.display_name,
          seen:Date.now(),seq:-1,inbox:[]};
        room.peers.push(me);
      }
      me.seen = Date.now();
      me.inbox = me.inbox.filter(s=>s.n>input.ack && room.peers.some(p=>p.id===s.from));
      if (input.seq>me.seq) {
        for (const s of input.signals) {
          const target = room.peers.find(p=>p.id===s.to && p!==me);
          if (!target) continue;
          if (target.inbox.length>=64) throw new AppError(429,'RATE_LIMITED','Signal queue full');
          target.inbox.push({from:me.id,data:s.data,n:++room.serial});
        }
        me.seq = input.seq;
      }
      tx.afterCommit(save);
      if (!rooms.has(id) && input.action==='join')
        await d.messaging.messageCommands.announceGroupCall!(tx,a.userId,id,randomUUID(),room.video);
      return {ice, peers:room.peers.map(p=>({id:p.id,name:p.name})), signals:me.inbox};
    });
    return success(data,request.id);
  });
}
