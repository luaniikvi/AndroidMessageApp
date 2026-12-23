import { randomUUID } from 'node:crypto';
import type { GroupCallEvent } from '../../foundation/dto.js';
import type { Tx } from '../../foundation/db.js';
import type { FastifyInstance } from 'fastify';
import { actor, type DomainDependencies } from '../module.js';
import { success } from '../../foundation/http.js';
import { AppError } from '../../foundation/errors.js';
import { iceConfiguration } from './ice.js';
import { assertSession, lockUsers } from '../../foundation/domain-tx.js';

interface Signal { to: string; data: string }
interface Input {
  action: 'join' | 'sync' | 'leave'; peer: string; video: boolean;
  roomId?: string; mic?: boolean; camera?: boolean; refreshIce?: boolean; roster?: string;
  seq: number; ack: number; signals: Signal[];
}
interface Peer {
  id: string; user: string; session: string; seen: number; name: string; seq: number;
  mic: boolean; camera: boolean; shared: boolean;
  inbox: { from: string; data: string; n: number }[];
}
interface Room {
  id: string; messageId: string; creator: string; started: number; video: boolean; peers: Peer[]; serial: number }

const uuid = { type: 'string', format: 'uuid' };
const counter = { type: 'integer', minimum: 0, maximum: Number.MAX_SAFE_INTEGER };
const schema = {
  params: {type:'object', properties:{id:uuid}, required:['id']},
  body: { type:'object', additionalProperties:false,
    required:['action','peer','video','seq','ack','signals'],
    properties:{ action:{type:'string', enum:['join','sync','leave']}, peer:uuid,
      roomId:uuid, roster:{type:'string',maxLength:160}, mic:{type:'boolean'}, camera:{type:'boolean'}, refreshIce:{type:'boolean'},
      video:{type:'boolean'}, seq:counter, ack:counter,
      signals:{type:'array', maxItems:32, items:{type:'object', required:['to','data'],
        additionalProperties:false, properties:{to:uuid,data:{type:'string',maxLength:32000}} } } } }
};

const TTL = 18000;
const live = (peer: Peer) => peer.seen > Date.now() - TTL;
const ended = () => new AppError(410, 'CALL_ENDED', 'This call has ended');

// One API process owns the media rendezvous. Never persist SDP, ICE or session identifiers in chat.
export function registerGroupCalls(app: FastifyInstance, d: DomainDependencies) {
  const rooms = new Map<string,Room>();
  d.inGroupCall = user => {
    for (const room of rooms.values())
      if (room.peers.some(p => p.user === user && live(p))) return true;
    return false;
  };
  const announce = (tx: Tx, id: string, room: Room, user: string, kind: GroupCallEvent['kind']) =>
    d.messaging.messageCommands.announceGroupCall!(tx, user, id, randomUUID(), {
      kind, roomId: room.id, video: room.video,
      ...(kind === 'END' ? {seconds: Math.floor((Date.now()-room.started)/1000)} : {}),
    });
  // Reap idle rooms under the same lock as joins. A delayed timer cannot remove a newer room.
  let sweeping = false;
  async function sweep() {
    if (sweeping) return;
    sweeping = true;
    try {
      for (const [id, room] of rooms) {
        if (room.peers.some(live)) continue;
        await d.db.transaction(async tx => {
          await tx.query('SELECT pg_advisory_xact_lock_shared(713101,2)');
          await tx.query('SELECT pg_advisory_xact_lock(713102,hashtext($1))',[id]);
          if (rooms.get(id) !== room || room.peers.some(live)) return;
          tx.afterCommit(() => { if (rooms.get(id) === room) rooms.delete(id); });
          const members = await tx.query('SELECT user_id FROM domain.memberships WHERE conversation_id=$1 AND left_at IS NULL AND user_id=ANY($2::uuid[])',
            [id,room.peers.map(p => p.user)]);
          if (members.rows[0]) await announce(tx,id,room,members.rows[0].user_id,'END');
        });
      }
    } catch (error) { app.log.error({err:error}, 'Group call expiry failed'); }
    finally { sweeping = false; }
  }
  const timer = setInterval(() => void sweep(), 4000);
  timer.unref();
  app.addHook('onClose', async () => { clearInterval(timer); rooms.clear(); });

  app.get<{Params:{id:string}}>('/api/v1/group-calls/:id', {
    schema: {params:schema.params},
  }, async (request,reply) => {
    const a = actor(request), id = request.params.id;
    reply.header('Cache-Control','private, no-store');
    const data = await d.db.transaction(async tx => {
      const grant = await d.access.authorize(a.userId,id,'CALL',tx);
      const room = rooms.get(id);
      if (!room || grant.type !== 'GROUP') return null;
      const peers = room.peers.filter(p => live(p) && grant.memberIds.includes(p.user));
      if (!peers.length) return null;
      const blocked = await tx.query('SELECT 1 FROM domain.blocks WHERE (actor_id=$1 AND target_id=ANY($2::uuid[])) OR (target_id=$1 AND actor_id=ANY($2::uuid[])) LIMIT 1',
        [a.userId, peers.map(p=>p.user)]);
      if (blocked.rowCount) return null;
      return {roomId:room.id, messageId:room.messageId, video:room.video, count:peers.length,
        joined:peers.some(p=>p.user===a.userId), caller:room.creator, age:Date.now()-room.started};
    });
    return success({active:data},request.id);
  });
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
      const previous = rooms.get(id);
      const alive = previous?.peers.filter(p => live(p) && grant.memberIds.includes(p.user)) ?? [];
      const existing = previous && alive.length ? previous : undefined;
      if (input.roomId && existing?.id !== input.roomId) throw ended();
      // The inbox entries are immutable. Copy the bounded arrays, never deep-copy large SDP strings.
      const room: Room = existing ? {...existing, peers:alive.map(p=>({...p,inbox:p.inbox.slice()}))}
        : {id:randomUUID(),messageId:'',creator:'',started:Date.now(),video:input.video,peers:[],serial:0};
      let me = room.peers.find(p => p.user===a.userId && p.session===a.sessionId && p.id===input.peer);
      const save = () => {
        if (room.peers.length) rooms.set(id,room);
        else rooms.delete(id);
      };
      if (input.action==='leave') {
        if (!me) return {};
        room.peers = room.peers.filter(p => p!==me);
        tx.afterCommit(save);
        await announce(tx,id,room,a.userId,room.peers.length ? 'LEAVE' : 'END');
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
      const ice = input.action==='join' || input.refreshIce ? iceConfiguration(d.config,a.userId,a.sessionId,Date.now()) : undefined;
      const joining = !me;
      if (!me) {
        if (room.peers.length>=4 || room.peers.some(p=>p.user===a.userId || p.id===input.peer))
          throw new AppError(409,'USER_BUSY','Room full or already joined');
        const profile = await tx.query<{display_name:string}>('SELECT display_name FROM domain.users WHERE id=$1',[a.userId]);
        me = {user:a.userId,session:a.sessionId,id:input.peer,name:profile.rows[0]!.display_name,
          mic:true,camera:input.video,shared:input.video,seen:Date.now(),seq:-1,inbox:[]};
        room.peers.push(me);
      }
      me.seen = Date.now();
      me.inbox = me.inbox.filter(s=>s.n>input.ack && room.peers.some(p=>p.id===s.from));
      let sharing = false;
      if (input.seq>me.seq) {
        me.mic = input.mic ?? me.mic;
        me.camera = input.camera ?? me.camera;
        sharing = me.camera && !me.shared;
        if (sharing) me.shared = true;
        for (const s of input.signals) {
          const target = room.peers.find(p=>p.id===s.to && p!==me);
          if (!target) continue;
          if (target.inbox.length>=64) throw new AppError(429,'RATE_LIMITED','Signal queue full');
          target.inbox.push({from:me.id,data:s.data,n:++room.serial});
        }
        me.seq = input.seq;
      }
      tx.afterCommit(save);
      if (joining && !existing) {
        if (previous) {
          const last = previous.peers.find(p=>grant.memberIds.includes(p.user));
          if (last) await announce(tx,id,previous,last.user,'END');
        }
        room.creator = me.name;
        room.messageId = await announce(tx,id,room,a.userId,'START');
      } else if (joining) await announce(tx,id,room,a.userId,'JOIN');
      if (sharing) await announce(tx,id,room,a.userId,'VIDEO');
      const avatars = new Map<string,string|null>();
      if (input.action==='join' || input.roster !== room.peers.map(p=>p.id).join(',') || input.refreshIce) {
        for (const peer of room.peers) {
          const profile = await d.access.getUserPublic(a.userId,peer.user,tx);
          avatars.set(peer.id,profile.avatarAttachmentId);
        }
      }
      return {ice, roomId:room.id, seconds:Math.floor((Date.now()-room.started)/1000),
        peers:room.peers.map(p=>({id:p.id,name:p.name,mic:p.mic,camera:p.camera,avatar:avatars.get(p.id)})),
        signals:me.inbox};
    });
    return success(data,request.id);
  });
}
