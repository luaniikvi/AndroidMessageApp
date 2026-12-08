import { randomUUID } from 'node:crypto';
import type { ActorSession } from '../../foundation/auth.js';
import type { Sql, Tx } from '../../foundation/db.js';
import type { Poll } from '../../foundation/dto.js';
import { AppError } from '../../foundation/errors.js';
import { mutate, fingerprint } from '../../foundation/domain-tx.js';
import { emit, event } from '../../foundation/events.js';
import type { DomainDependencies } from '../module.js';
import { PollRepository } from './repository.js';
export class PollService {
  readonly repository = new PollRepository();
  constructor(private readonly d: DomainDependencies) {}
  async project(actorId: string, id: string, sql: Sql = this.d.db, tx?: Tx): Promise<Poll> {
    if(!tx)return this.d.db.transaction(async readTx=>{
      await readTx.query('SELECT pg_advisory_xact_lock_shared(713101,2)');
      return this.project(actorId,id,readTx,readTx);
    });
    const row = await this.repository.row(sql, id);
    if (!row) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy bình chọn');
    await this.d.access.authorize(actorId, row.conversation_id, 'READ', tx);
    const options = await this.repository.options(sql, id);
    return { id, conversationId: row.conversation_id, creatorId: row.creator_id, question: row.question,
      options: options.map(option => ({ id: option.id, text: option.text, voteCount: option.vote_count })),
      myOptionId: await this.repository.ownVote(sql, id, actorId), totalVoters: options.reduce((sum, option) => sum + option.vote_count, 0),
      closed: row.closed, version: row.version, createdAt: row.created_at.toISOString() };
  }
  changed(tx: Tx, poll: Poll) { emit(tx, this.d.messaging.events, event('poll.updated', poll.conversationId, { pollId: poll.id, version: poll.version })); }
  async create(actor: ActorSession, conversationId: string, input: { question: string; options: string[]; clientMessageId: string }) {
    const hash = fingerprint({ conversationId, question: input.question, options: input.options });
    return mutate(this.d.db, actor, async tx => {
      const grant = await this.d.access.authorize(actor.userId, conversationId, 'SEND', tx);
      if (grant.type !== 'GROUP') throw new AppError(422, 'VALIDATION_ERROR', 'Poll chỉ thuộc GROUP');
      let row = (await tx.query<{ id: string; payload_fingerprint: string }>('SELECT id,payload_fingerprint FROM domain.polls WHERE creator_id=$1 AND client_message_id=$2', [actor.userId, input.clientMessageId])).rows[0];
      if (row && row.payload_fingerprint !== hash) throw new AppError(409, 'IDEMPOTENCY_CONFLICT', 'clientMessageId đã dùng cho nội dung khác');
      if (!row) {
        row = { id: randomUUID(), payload_fingerprint: hash };
        await tx.query('INSERT INTO domain.polls(id,conversation_id,creator_id,client_message_id,payload_fingerprint,question) VALUES($1,$2,$3,$4,$5,$6)', [row.id, conversationId, actor.userId, input.clientMessageId, hash, input.question]);
        for (const [position, text] of input.options.entries()) await tx.query('INSERT INTO domain.poll_options(id,poll_id,text,position) VALUES($1,$2,$3,$4)', [randomUUID(), row.id, text, position]);
      }
      // Nếu adapter N2 lỗi, poll/options và callback event đều rollback cùng transaction này.
      const message = await this.d.messaging.messageCommands.createPollAnnouncement(tx, { actorId: actor.userId, conversationId, pollId: row.id, clientMessageId: input.clientMessageId });
      const poll = await this.project(actor.userId, row.id, tx, tx);
      return { poll, message };
    });
  }
  async vote(actor: ActorSession, id: string, optionId: string) {
    return mutate(this.d.db, actor, async tx => {
      const row = await this.repository.row(tx, id, true);
      if (!row) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy poll');
      await this.d.access.authorize(actor.userId, row.conversation_id, 'SEND', tx);
      if (row.closed) throw new AppError(409, 'POLL_CLOSED', 'Bình chọn đã đóng');
      if (!(await this.repository.options(tx, id)).some(option => option.id === optionId)) throw new AppError(422, 'VALIDATION_ERROR', 'Option không thuộc poll', { optionId: ['Không hợp lệ'] });
      if (await this.repository.ownVote(tx, id, actor.userId) !== optionId) {
        await tx.query('INSERT INTO domain.poll_votes(poll_id,user_id,option_id) VALUES($1,$2,$3) ON CONFLICT(poll_id,user_id) DO UPDATE SET option_id=$3,updated_at=now()', [id, actor.userId, optionId]);
        await this.repository.bump(tx, id);
        const poll = await this.project(actor.userId, id, tx, tx); this.changed(tx, poll); return poll;
      }
      return this.project(actor.userId, id, tx, tx);
    });
  }
  async close(actor: ActorSession, id: string) {
    return mutate(this.d.db, actor, async tx => {
      const row = await this.repository.row(tx, id, true);
      if (!row) throw new AppError(404, 'NOT_FOUND', 'Không tìm thấy poll');
      const grant = await this.d.access.authorize(actor.userId, row.conversation_id, 'READ', tx);
      if (row.creator_id !== actor.userId && !['OWNER','ADMIN'].includes(grant.myRole ?? '')) throw new AppError(403, 'ROLE_REQUIRED', 'Không có quyền đóng poll');
      if (!row.closed) { await tx.query('UPDATE domain.polls SET closed=true,version=version+1 WHERE id=$1', [id]); const poll = await this.project(actor.userId, id, tx, tx); this.changed(tx, poll); return poll; }
      return this.project(actor.userId, id, tx, tx);
    });
  }
}
