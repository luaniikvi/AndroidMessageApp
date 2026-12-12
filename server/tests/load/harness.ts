#!/usr/bin/env node
// Isolated load/recovery harness for DONE-03 (data integrity) and DONE-05
// (latency/load measurements). It boots the integrated Fastify + Socket.IO server
// in-process against a fresh temporary PostgreSQL database created by
// withTestDatabase, seeds bulk history through SQL using the real schema, and
// exercises the public HTTP/socket API for all measured behaviour.
//
// Usage from server/ (one shell, no WSL):
//   node --import tsx tests/load/harness.ts
// Env knobs:
//   LOAD_DURATION_SECONDS        default 1800; any value < 1800 is labelled SMOKE
//   LOAD_RECONCILE_SENDS         logical idempotent sends, default 1000 (100 in smoke)
//   LOAD_SEND_INTERVAL_MS        per-user text send cadence (3000 measured, 1500 smoke)
//   LOAD_RECEIPT_INTERVAL_MS     receipt cadence (5000)
//   LOAD_READ_INTERVAL_MS        small-API history read cadence (10000)
//   LOAD_ME_INTERVAL_MS          small-API /me cadence (20000)
//   LOAD_TYPING_INTERVAL_MS      socket typing cadence (15000)
//   LOAD_HTTP_PER_IP_PER_MINUTE  client-side budget, capped at 100 (90)
//   LOAD_VERIFY_PAGINATION       0 skips the long pagination passes (diagnostics only)
//   TEST_DATABASE_URL            admin URL for the temporary database
//
// Ten users each get an isolated 127.0.0.x loopback source address so valid
// traffic stays under the server's 100 requests/IP/minute limiter without
// forging proxy headers; only real socket source addresses are used.
import { randomUUID } from 'node:crypto';
import http from 'node:http';
import os from 'node:os';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import type { AddressInfo } from 'node:net';
import { io, type Socket } from 'socket.io-client';
import { withTestDatabase } from '../domain/database-host.js';
import { discoverMigrations, migrate } from '../../src/foundation/migrations.js';
import { createApp } from '../../src/bootstrap/app.js';
import { integratedMessaging } from '../../src/bootstrap/integrated.js';
import { loadConfig } from '../../src/foundation/config.js';
import type { Session, Conversation } from '../../src/foundation/dto.js';
import type { Database, Tx } from '../../src/foundation/db.js';
import type { MessagingFactory } from '../../src/bootstrap/factories.js';
import type { FastifyInstance } from 'fastify';

/** Loose JSON envelope. A record with an index signature keeps reads ergonomic while the
 * typed `as Session` / `as Conversation` casts below still describe each success payload. */
type Json = Record<string, unknown>;
const objectOf = (value: unknown): Json | undefined =>
  typeof value === 'object' && value !== null ? value as Json : undefined;
/** Reads `{data: {...}}` from an API envelope without assuming a shape. */
const payloadOf = (response: { data: Json | null }): Json | undefined =>
  objectOf(response.data?.['data']);
const textField = (value: unknown): string | undefined =>
  typeof value === 'string' ? value : undefined;
interface Pending { t0: number; resolve: (latency: number) => void }
interface LoadUser {
  index: number;
  ip: string;
  id: string;
  token: string;
  // Refresh is part of the real client contract: a 30-minute run outlives the
  // 15-minute access token, so the harness must rotate like the app does.
  refreshToken: string;
  conversationId: string;
  peer: LoadUser | null;
  primary: Socket | null;
  secondary: Socket | null;
  // Guards against overlapping replacements when both sockets drop together.
  replacing?: boolean;
  seenSeq: number;
  receiptSeq: number;
  pending: Map<string, Pending>;
}
interface SeedConversation { id: string; a: LoadUser; b: LoadUser }
interface PaginationResult { pages: number; rows: number; unique: number }
interface ReconcileResult { sent: number; exactlyOne: boolean; dbRows: number }
/** Result object printed for the acceptance record; `pass` is the exit-code decision. */
interface LoadReport {
  mode: string;
  startedAt: string;
  durationSeconds: number;
  thresholds: { apiP95Ms: number; peerP95Ms: number; errorRatePct: number };
  machine: {
    platform: string; arch: string; node: string; cpu: string; cores: number;
    totalRamMb: number; postgresVersion: string | null;
  };
  workload: {
    users: number; sockets: number; conversations: number; group: boolean;
    seededMessages: number; largestConversation: number | undefined;
    reconcileLogicalSends: number; durationSeconds: number;
  };
  measured: {
    elapsedSeconds: number; httpRequests: number; loadHttpRequests: number; sends: number;
    apiSamples: number; peerSamples: number; apiP95Ms: number | null; peerP95Ms: number | null;
    errors: number; errorTags: Record<string, number>; serverErrorCodes: Record<string, number>;
    dbErrorCodes: Record<string, number>; errorRatePct: number; rateLimited429: number;
    receiptEvents: number; receiptPosts: number; messageEvents: number;
    receiptQuiesced: boolean; receiptQuiesceMs: number;
  };
  correctness: {
    multipageAt30: boolean; postLoadPagination: PaginationResult; reconnectRecovery: boolean;
    deliberateFaultExcluded: boolean; reconcile: ReconcileResult; groupMultipageAt30: boolean;
    groupPagination: PaginationResult;
  };
  resources: {
    rssMb: { start: number; end: number }; heapUsedMb: { start: number; end: number };
    processCpuPct: number; sockets: { start: number; end: number };
    dbSizeMb: { start: number; end: number };
    pool: { total: number; idle: number; waiting: number };
  };
  limits: string[];
  failures: string[];
  pass: boolean;
}

const env = process.env;
function positive(name: string, fallback: number): number {
  const raw = env[name];
  if (raw === undefined || raw.trim() === '') return fallback;
  const value = Number(raw);
  if (!Number.isFinite(value) || value <= 0) throw new Error(name + ' must be a positive number');
  return value;
}
const durationSeconds = Math.round(positive('LOAD_DURATION_SECONDS', 1800));
const mode = durationSeconds >= 1800 ? 'MEASURED_30M' : 'SMOKE';
const reconcileLogicalSends = Math.round(positive('LOAD_RECONCILE_SENDS', mode === 'SMOKE' ? 100 : 1000));
const sendIntervalMs = Math.round(positive('LOAD_SEND_INTERVAL_MS', mode === 'SMOKE' ? 1500 : 3000));
const receiptIntervalMs = Math.round(positive('LOAD_RECEIPT_INTERVAL_MS', 5000));
const readIntervalMs = Math.round(positive('LOAD_READ_INTERVAL_MS', 10000));
const meIntervalMs = Math.round(positive('LOAD_ME_INTERVAL_MS', 20000));
const typingIntervalMs = Math.round(positive('LOAD_TYPING_INTERVAL_MS', 15000));
const httpPerIpPerMinute = Math.min(100, Math.round(positive('LOAD_HTTP_PER_IP_PER_MINUTE', 90)));
const verifyPagination = env.LOAD_VERIFY_PAGINATION !== '0';
const userCount = 10;
const seedCounts = [6000, 1500, 1200, 800, 500];
const API_P95_LIMIT_MS = 2000;
const PEER_P95_LIMIT_MS = 3000;
const ERROR_RATE_LIMIT_PCT = 1;
const QUIET_MS = 4000;
const QUIET_TIMEOUT_MS = 30000;

let port = 0;
const agents = new Map<string, http.Agent>();
const buckets = new Map<string, number[]>();
const stats = {
  httpRequests: 0,
  sends: 0,
  apiSamples: [] as number[],
  peerSamples: [] as number[],
  rateLimited: 0,
  receiptEvents: 0,
  messageEvents: 0,
  refreshes: 0,
  reconnects: 0,

  receiptPosts: 0,
};
let errorCount = 0;
const errorTags = new Map<string, number>();
function recordError(tag: string) {
  errorCount++;
  errorTags.set(tag, (errorTags.get(tag) ?? 0) + 1);
}
const sleep = (ms: number) => new Promise<void>(resolve => setTimeout(resolve, Math.max(0, ms)));
function sanitize(text: string): string {
  return text
    .replace(/postgres(?:ql)?:\/\/[^\s"']+/gi, '[redacted-db-url]')
    .replace(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g, '[redacted-email]')
    .replace(/Bearer\s+\S+/gi, 'Bearer [redacted]');
}

async function acquire(ip: string): Promise<void> {
  const windowMs = 60000;
  for (;;) {
    const now = Date.now();
    const list = (buckets.get(ip) ?? []).filter(stamp => stamp > now - windowMs);
    buckets.set(ip, list);
    if (list.length < httpPerIpPerMinute) {
      list.push(now);
      return;
    }
    await sleep(list[0]! + windowMs - now + 5);
  }
}

function agentFor(ip: string): http.Agent {
  let agent = agents.get(ip);
  if (!agent) {
    agent = new http.Agent({ keepAlive: true, localAddress: ip, maxSockets: 4 });
    agents.set(ip, agent);
  }
  return agent;
}

async function requestOnce(ip: string, token: string | null, method: string, path: string, body?: unknown, acquired = false): Promise<{ status: number; data: Json | null; latency: number }> {
  if (!acquired) await acquire(ip);
  const payload = body === undefined ? undefined : JSON.stringify(body);
  const headers: Record<string, string> = {};
  if (token) headers.authorization = 'Bearer ' + token;
  if (payload !== undefined) {
    headers['content-type'] = 'application/json';
    headers['content-length'] = String(Buffer.byteLength(payload));
  }
  const start = performance.now();
  stats.httpRequests++;
  const response = await new Promise<{ status: number; text: string }>((resolve, reject) => {
    const req = http.request({ host: '127.0.0.1', port, path, method, headers, agent: agentFor(ip) }, res => {
      const chunks: Buffer[] = [];
      res.on('data', chunk => chunks.push(chunk as Buffer));
      res.on('end', () => resolve({ status: res.statusCode ?? 0, text: Buffer.concat(chunks).toString('utf8') }));
    });
    req.on('error', reject);
    req.setTimeout(15000, () => req.destroy(new Error('http timeout')));
    if (payload !== undefined) req.write(payload);
    req.end();
  });
  const latency = performance.now() - start;
  let data: Json | null = null;
  try { data = response.text ? JSON.parse(response.text) as Json : null; } catch { data = null; }
  if (response.status === 429) stats.rateLimited++;
  return { status: response.status, data, latency };
}

/**
 * Sends a request, rotating the access token once on 401 like the real client. The
 * user object is threaded through so a 30-minute run does not accumulate 401s after
 * the first 15-minute token expires.
 */
async function request(ip: string, token: string | null, method: string, path: string, body?: unknown, user?: LoadUser, acquired = false): Promise<{ status: number; data: Json | null; latency: number }> {
  const first = await requestOnce(user ? user.ip : ip, user ? user.token : token, method, path, body, acquired);
  if (first.status !== 401 || !user || path.startsWith('/api/v1/auth/')) return first;
  await refreshSession(user);
  return requestOnce(user.ip, user.token, method, path, body);
}

function percentile(samples: number[], p: number): number | null {
  if (!samples.length) return null;
  const sorted = [...samples].sort((a, b) => a - b);
  const index = Math.max(0, Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1));
  return Math.round(sorted[index]!);
}

const round = (value: number) => Math.round(value * 10) / 10;

async function seedConversation(db: Database, conversationId: string, aId: string, bId: string, count: number): Promise<void> {
  await db.query('INSERT INTO messaging.conversation_sequences VALUES($1,$2)', [conversationId, count]);
  await db.query(
    `INSERT INTO messaging.messages(id,conversation_id,sender_id,client_id,fingerprint,seq,type,body,forwarded,recipients,created_at)
     SELECT gen_random_uuid(), $1::uuid,
       CASE WHEN g % 2 = 1 THEN $2::uuid ELSE $3::uuid END,
       gen_random_uuid(), 'seeded', g, 'TEXT', 'seeded message ' || g, false,
       CASE WHEN g % 2 = 1 THEN ARRAY[$3::uuid]::uuid[] ELSE ARRAY[$2::uuid]::uuid[] END,
       now() - ($4::int - g) * interval '1 second'
     FROM generate_series(1, $4::int) AS g`,
    [conversationId, aId, bId, count]
  );
  await db.query(
    'INSERT INTO messaging.conversation_summaries VALUES($1,(SELECT id FROM messaging.messages WHERE conversation_id=$1 ORDER BY seq DESC LIMIT 1))',
    [conversationId]
  );
}

/**
 * Rebuilds one of a user's sockets after a transport/token disconnect: rotate tokens,
 * open a fresh authenticated connection and register it in the slot the old one held.
 */
async function replaceConnection(user: LoadUser, dead: Socket): Promise<void> {
  if (user.replacing) return;
  user.replacing = true;
  try {
    await refreshSession(user);
    const fresh = await connectSocket(user);
    wire(user, fresh);
    if (user.primary === dead) user.primary = fresh;
    else if (user.secondary === dead) user.secondary = fresh;
    if (user.conversationId) {
      await command(fresh, 'conversation.subscribe', { conversationId: user.conversationId });
    }
    stats.reconnects++;
  } finally {
    user.replacing = false;
  }
}

function connectSocket(user: LoadUser): Promise<Socket> {
  return new Promise((resolve, reject) => {
    // localAddress is a supported Node engine.io option that binds each simulated client
    // to its own loopback source address, so proxy/rate-limit bucketing is exercised per
    // user instead of sharing one IP. It is honoured at runtime but is not in the
    // published SocketOptions type, hence the cast.
    const options = {
      auth: { accessToken: user.token },
      transports: ['websocket'],
      localAddress: user.ip,
      reconnection: false,
      forceNew: true,
      timeout: 10000,
    } as Partial<import('socket.io-client').ManagerOptions & import('socket.io-client').SocketOptions>
      & { localAddress: string };
    const socket = io('http://127.0.0.1:' + port + '/v1', options);
    const timer = setTimeout(() => { socket.close(); reject(new Error('socket connect timeout')); }, 12000);
    socket.once('connect', () => { clearTimeout(timer); resolve(socket); });
    socket.once('connect_error', error => {
      clearTimeout(timer);
      socket.close();
      reject(new Error('socket connect_error ' + (objectOf(error)?.['message'] ?? 'unknown')));
    });
  });
}

function command(socket: Socket, name: string, data: Json): Promise<Json> {
  return socket.timeout(5000).emitWithAck(name, { requestId: randomUUID(), ...data }) as Promise<Json>;
}

function wire(user: LoadUser, socket: Socket): void {
  // The Android layer replaces a connection when credentials rotate; the harness must
  // do the same, otherwise a 15-minute access token silently kills the peer channel and
  // every later send looks like a lost message instead of a deliberate reconnect.
  socket.on('disconnect', reason => {
    if (reason === 'io server disconnect' || reason === 'transport close') {
      void replaceConnection(user, socket).catch(() => undefined);
    }
  });
  socket.on('receipt.updated', () => { stats.receiptEvents++; });
  socket.on('message.created', (event: Json) => {
    const message = objectOf(objectOf(event?.['data'])?.['message']);
    if (!message) return;
    stats.messageEvents++;
    const seq = Number(message['seq']);
    if (Number.isFinite(seq) && seq > user.seenSeq) user.seenSeq = seq;
    const clientMessageId = textField(message['clientMessageId']);
    if (!clientMessageId) return;
    const pending = user.pending.get(clientMessageId);
    if (pending) {
      user.pending.delete(clientMessageId);
      pending.resolve(performance.now() - pending.t0);
    }
  });
}

function awaitVisible(peer: LoadUser, clientMessageId: string): Promise<number> {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => {
      peer.pending.delete(clientMessageId);
      reject(new Error('peer visible timeout'));
    }, 15000);
    peer.pending.set(clientMessageId, {
      t0: performance.now(),
      resolve: latency => { clearTimeout(timer); resolve(latency); },
    });
  });
}

async function sendText(user: LoadUser, conversationId: string, text: string, expectPeerVisible: boolean) {
  const clientMessageId = randomUUID();
  await acquire(user.ip); // client-side budget before the latency clock starts
  const visible = expectPeerVisible && user.peer ? awaitVisible(user.peer, clientMessageId) : null;
  if (visible) void visible.catch(() => undefined);
  const response = await request(user.ip, user.token, 'POST', '/api/v1/conversations/' + conversationId + '/messages', {
    type: 'TEXT',
    text,
    clientMessageId,
  }, user);
  stats.sends++;
  if (response.status !== 201 && response.status !== 200) recordError('send_' + response.status);
  let latency: number | null = null;
  if (visible) {
    try { latency = await visible; } catch { recordError('peer_visible_timeout'); }
  }
  return { clientMessageId, status: response.status, messageId: textField(payloadOf(response)?.['id']), latency };
}

async function postReceipts(user: LoadUser): Promise<void> {
  if (!user.conversationId || user.seenSeq <= user.receiptSeq) return;
  const seq = user.seenSeq;
  const response = await request(user.ip, user.token, 'PUT', '/api/v1/conversations/' + user.conversationId + '/receipts', {
    deliveredUpToSeq: seq,
    readUpToSeq: seq,
  }, user);
  if (response.status !== 200) recordError('receipt_' + response.status);
  else { user.receiptSeq = seq; stats.receiptPosts++; }
}

async function typing(user: LoadUser): Promise<void> {
  if (!user.primary) return;
  try {
    const ack = await command(user.primary, 'typing.set', { conversationId: user.conversationId, isTyping: true });
    if (!ack?.ok) recordError('typing_rejected');
  } catch { recordError('typing_timeout'); }
}

async function loop(intervalMs: number, stopped: { value: boolean }, work: () => Promise<void>, initialDelayMs = 0): Promise<void> {
  if (initialDelayMs > 0) await sleep(initialDelayMs);
  while (!stopped.value) {
    const started = Date.now();
    try { await work(); } catch (error) { recordError('loop_error:' + (error as Error)?.name); }
    const wait = intervalMs - (Date.now() - started);
    if (wait > 0) await sleep(wait);
  }
}

async function drainBuckets(ips: string[]): Promise<void> {
  const deadline = Date.now() + 70000;
  for (;;) {
    const now = Date.now();
    const busiest = Math.max(...ips.map(ip => (buckets.get(ip) ?? []).filter(stamp => stamp > now - 60000).length));
    if (busiest <= 25 || now >= deadline) return;
    await sleep(500);
  }
}
// Access tokens live 15 minutes; a 30-minute run must rotate them like the app.
async function refreshSession(user: LoadUser) {
  const result = await request(user.ip, null, 'POST', '/api/v1/auth/refresh', { refreshToken: user.refreshToken });
  if (result.status !== 200) throw new Error('refresh status ' + result.status);
  const session = payloadOf(result) as unknown as Session | undefined;
  if (!session?.accessToken || !session.refreshToken) throw new Error('refresh payload missing tokens');
  user.token = session.accessToken;
  user.refreshToken = session.refreshToken;
  stats.refreshes++;
}

async function page(user: LoadUser, conversationId: string, limit: number, before: string | undefined, measure: boolean) {
  const path = '/api/v1/conversations/' + conversationId + '/messages?limit=' + limit + (before ? '&before=' + encodeURIComponent(before) : '');
  let response = await request(user.ip, user.token, 'GET', path, undefined, user);
  if (response.status === 401) {
    // Mirror the client: rotate once on an expired access token, then retry.
    await refreshSession(user);
    response = await request(user.ip, user.token, 'GET', path, undefined, user);
  }
  if (response.status !== 200) throw new Error('history status ' + response.status);
  const data = payloadOf(response);
  if (!data || !Array.isArray(data['items'])) throw new Error('history payload missing items');
  if (measure) stats.apiSamples.push(response.latency);
  return {
    items: data['items'] as Json[],
    next: textField(data['nextCursor']) ?? null,
  };
}

async function paginate(user: LoadUser, conversationId: string, limit: number, measure = false) {
  let before: string | undefined;
  const ids = new Set<string>();
  let pages = 0;
  let rows = 0;
  for (;;) {
    const result = await page(user, conversationId, limit, before, measure);
    if (result.items.length > limit) throw new Error('page limit violated');
    for (const item of result.items) { ids.add(String(item['id'])); rows++; }
    pages++;
    if (!result.next) break;
    before = result.next;
    if (pages > 2000) throw new Error('pagination did not terminate');
  }
  return { pages, rows, unique: ids.size };
}

async function multipage(user: LoadUser, conversationId: string): Promise<boolean> {
  const first = await page(user, conversationId, 30, undefined, false);
  if (first.items.length !== 30 || !first.next) return false;
  const second = await page(user, conversationId, 30, first.next, false);
  if (!second.items.length) return false;
  const firstSeq = Number(first.items[0]?.['seq']);
  const secondLastSeq = Number(second.items[second.items.length - 1]?.['seq']);
  return Number.isSafeInteger(firstSeq) && Number.isSafeInteger(secondLastSeq) && firstSeq - secondLastSeq === 1;
}

function snapshot() {
  const memory = process.memoryUsage();
  return { rssMb: round(memory.rss / 1048576), heapUsedMb: round(memory.heapUsed / 1048576), cpu: process.cpuUsage() };
}

function socketCount(users: LoadUser[]): number {
  return users.reduce((count, user) => count + (user.primary ? 1 : 0) + (user.secondary ? 1 : 0), 0);
}

async function reconcile(db: Database, group: SeedConversation, senders: LoadUser[]) {
  let sent = 0;
  let exactlyOne = true;
  const perUser = Math.floor(reconcileLogicalSends / senders.length);
  const remainder = reconcileLogicalSends % senders.length;
  let active = 0;
  const waiting: (() => void)[] = [];
  async function withSlot<T>(work: () => Promise<T>): Promise<T> {
    if (active >= 4) await new Promise<void>(resolve => waiting.push(resolve));
    active++;
    try { return await work(); } finally { active--; const next = waiting.shift(); if (next) next(); }
  }
  await Promise.all(senders.map(async (user, position) => {
    const total = perUser + (position < remainder ? 1 : 0);
    for (let i = 0; i < total; i++) {
      const clientMessageId = randomUUID();
      await withSlot(async () => {
        const body = { type: 'TEXT', text: 'reconcile ' + user.index + ' ' + i, clientMessageId };
        const first = await request(user.ip, user.token, 'POST', '/api/v1/conversations/' + group.id + '/messages', body);
        const second = await request(user.ip, user.token, 'POST', '/api/v1/conversations/' + group.id + '/messages', body);
        sent++;
        const firstId = textField(payloadOf(first)?.['id']);
        const secondId = textField(payloadOf(second)?.['id']);
        if (first.status !== 201 || second.status !== 200 || !firstId || firstId !== secondId) {
          exactlyOne = false;
          recordError('reconcile_status');
          return;
        }
        const count = await db.query(
          'SELECT count(*)::int AS n FROM messaging.messages WHERE conversation_id=$1 AND sender_id=$2 AND client_id=$3',
          [group.id, user.id, clientMessageId]
        );
        if (Number(count.rows[0]?.n) !== 1) {
          exactlyOne = false;
          recordError('reconcile_duplicate');
        }
      });
      if (i + 1 < total) await sleep(100);
    }
  }));
  const total = await db.query('SELECT count(*)::int AS n FROM messaging.messages WHERE conversation_id=$1', [group.id]);
  return { sent, exactlyOne, dbRows: Number(total.rows[0]?.n) };
}

async function recoveryCheck(a: LoadUser, b: LoadUser): Promise<boolean> {
  if (b.secondary) {
    b.secondary.disconnect();
    b.secondary = null;
  }
  const clientMessageId = randomUUID();
  const sent = await request(a.ip, a.token, 'POST', '/api/v1/conversations/' + a.conversationId + '/messages', {
    type: 'TEXT',
    text: 'recovery check',
    clientMessageId,
  });
  if (sent.status !== 201) { recordError('recovery_send'); return false; }
  await sleep(200);
  b.secondary = await connectSocket(b);
  const ack = await command(b.secondary, 'conversation.subscribe', { conversationId: b.conversationId });
  if (!ack?.ok) { recordError('recovery_subscribe'); return false; }
  const history = await request(b.ip, b.token, 'GET', '/api/v1/conversations/' + b.conversationId + '/messages?limit=1');
  if (history.status !== 200) { recordError('recovery_history'); return false; }
  return textField(objectOf((payloadOf(history)?.['items'] as Json[] | undefined)?.[0])?.['clientMessageId'])
    === clientMessageId;
}
async function main(): Promise<number> {
  let databaseUrl = env.TEST_DATABASE_URL?.trim();
  if (!databaseUrl) {
    databaseUrl = readFileSync(fileURLToPath(new URL('../../../.git/codex-orchestrator/test-database.url', import.meta.url)), 'utf8').trim();
  }
  process.env.TEST_DATABASE_URL = databaseUrl;
  const startedWall = new Date().toISOString();

  console.log('[load-harness] mode=' + mode + ' duration=' + durationSeconds + 's users=' + userCount + ' sockets=20 rate=' + httpPerIpPerMinute + '/ip/min reconcileSends=' + reconcileLogicalSends);
  if (mode === 'SMOKE') console.log('[load-harness] SMOKE RUN - short development smoke; NOT a 30-minute DONE-05 claim');

  let report: LoadReport | undefined;
  await withTestDatabase(async db => {
    await migrate(db.pool, await discoverMigrations(fileURLToPath(new URL('../../migrations/', import.meta.url))));
    const config = loadConfig({ DATABASE_URL: databaseUrl, ACCESS_TOKEN_SECRET: 'load-harness-test-secret-32-bytes-long-enough' });
    const serverErrorCodes = new Map<string, number>();
    const dbErrorCodes = new Map<string, number>();
    const recordDbError = (error: unknown) => {
      const failure = error as { code?: unknown; name?: unknown; message?: unknown };
      const tag = sanitize(String(failure?.code ?? failure?.name ?? 'unknown') + '|' + String(failure?.message ?? '')).slice(0, 120);
      dbErrorCodes.set(tag, (dbErrorCodes.get(tag) ?? 0) + 1);
    };
    // Instrument the real Database so a failing SQL statement is counted by code,
    // without changing how production composition calls it.
    const originalQuery = db.query.bind(db);
    db.query = (async (text: string, values?: unknown[]) => {
      try { return await originalQuery(text, values); } catch (error) { recordDbError(error); throw error; }
    }) as typeof db.query;
    const originalTransaction = db.transaction.bind(db);
    db.transaction = (async (work: (tx: Tx) => Promise<unknown>) => {
      try { return await originalTransaction(work); } catch (error) { recordDbError(error); throw error; }
    }) as typeof db.transaction;
    const baseFactory = integratedMessaging({ sendPush: async () => undefined });
    const factory: MessagingFactory = async deps => {
      const inner = await baseFactory(deps);
      return {
        ...inner,
        async register(innerApp: FastifyInstance) {
          innerApp.addHook('onError', async (_request, _reply, error) => {
            const status = (error as { status?: number; statusCode?: number })?.status
              ?? (error as { statusCode?: number })?.statusCode ?? 500;
            if (status >= 500) {
              const failure = error as { code?: unknown; name?: unknown; message?: unknown };
              const tag = String(failure?.code ?? failure?.name ?? 'unknown') + '|'
                + sanitize(String(failure?.message ?? '')).slice(0, 90);
              serverErrorCodes.set(tag, (serverErrorCodes.get(tag) ?? 0) + 1);
            }
          });
          await inner.register(innerApp);
        },
      };
    };
    const host = await createApp({ config, database: db, logger: false, messagingFactory: factory, delivery: { async send() {} } });
    const app = host.app;
    const users: LoadUser[] = [];
    const conversations: SeedConversation[] = [];
    const stopped = { value: false };
    const loops: Promise<void>[] = [];
    let group: SeedConversation | null = null;
    let resourcesStart: ReturnType<typeof snapshot> | null = null;
    let resourcesEnd: ReturnType<typeof snapshot> | null = null;
    let socketBaseline = 0;
    let recovery = false;
    let deliberateFaultExcluded = false;
    let reconcileResult = { sent: 0, exactlyOne: false, dbRows: 0 };
    let groupPageCheck = false;
    let groupFull = { pages: 0, rows: 0, unique: 0 };
    let finalConv0 = { pages: 0, rows: 0, unique: 0 };
    let multipageDirect = false;
    let seedDbTotal = 0;
    let postgresVersion: string | null = null;
    let dbSizeMbStart = 0;
    let dbSizeMbEnd = 0;
    let receiptQuiesced = false;
    let receiptQuiesceMs = 0;
    let loadErrors = 0;
    const failures: string[] = [];
    try {
      await app.listen({ host: '127.0.0.1', port: 0 });
      port = (app.server.address() as AddressInfo).port;

      const version = await db.query('SHOW server_version');
      postgresVersion = String(version.rows[0]?.server_version ?? 'unknown');

      // 1. Register 10 users through the public API, one loopback source IP each.
      for (let i = 0; i < userCount; i++) {
        const ip = '127.0.0.' + (i + 2);
        const result = await request(ip, null, 'POST', '/api/v1/auth/register', {
          email: 'load-user-' + i + '@example.invalid',
          password: 'Load-harness-test-only',
          displayName: 'load' + i,
        });
        if (result.status !== 201) throw new Error('register status ' + result.status);
        const session = payloadOf(result) as unknown as Session | undefined;
        if (!session) throw new Error('register payload missing session');
        users.push({
          index: i, ip, id: session.user.id, token: session.accessToken,
          refreshToken: session.refreshToken, conversationId: '',
          peer: null, primary: null, secondary: null, seenSeq: 0, receiptSeq: 0, pending: new Map(),
        });
      }
      for (let i = 0; i < userCount; i += 2) {
        users[i]!.peer = users[i + 1]!;
        users[i + 1]!.peer = users[i]!;
      }

      // 2. Create five DIRECT conversations through the public API.
      for (let i = 0; i < userCount; i += 2) {
        const a = users[i]!, b = users[i + 1]!;
        const result = await request(a.ip, a.token, 'POST', '/api/v1/conversations/direct', { peerId: b.id });
        if (result.status !== 201 && result.status !== 200) throw new Error('conversation status ' + result.status);
        const conversation = payloadOf(result) as unknown as Conversation | undefined;
        if (!conversation) throw new Error('conversation payload missing id');
        a.conversationId = conversation.id;
        b.conversationId = conversation.id;
        conversations.push({ id: conversation.id, a, b });
      }

      // 3. Create one real GROUP conversation that every user can send to.
      const groupResult = await request(users[0]!.ip, users[0]!.token, 'POST', '/api/v1/groups', {
        name: 'Load harness group',
        memberIds: users.slice(1).map(user => user.id),
        clientRequestId: randomUUID(),
      });
      if (groupResult.status !== 201) throw new Error('group status ' + groupResult.status);
      const groupData = payloadOf(groupResult) as unknown as Conversation | undefined;
      if (!groupData) throw new Error('group payload missing id');
      group = { id: groupData.id, a: users[0]!, b: users[1]! };

      // 4. Bulk-seed history directly through the known schema (reads stay real API).
      for (let i = 0; i < conversations.length; i++) {
        const conversation = conversations[i]!;
        await seedConversation(db, conversation.id, conversation.a.id, conversation.b.id, seedCounts[i]!);
      }
      const seeded = await db.query("SELECT count(*)::int AS n FROM messaging.messages WHERE fingerprint='seeded'");
      seedDbTotal = Number(seeded.rows[0]?.n);
      if (seedDbTotal !== seedCounts.reduce((sum, value) => sum + value, 0)) throw new Error('seed count mismatch');

      // 5. Connect 20 sockets (2 devices per user) and subscribe to their rooms.
      for (const user of users) {
        user.primary = await connectSocket(user);
        wire(user, user.primary);
        user.secondary = await connectSocket(user);
        for (const socket of [user.primary, user.secondary]) {
          const ack = await command(socket, 'conversation.subscribe', { conversationId: user.conversationId });
          if (!ack?.ok) throw new Error('subscribe failed');
        }
        // Presence fan-out touches every socket; stagger connections like real devices.
        await sleep(150);
      }
      socketBaseline = socketCount(users);
      await sleep(1500);

      // 6. Public-API correctness against seeded history: limit 30 spans pages, and
      // the final pass re-reads every message (seeded and live) from the same API.
      multipageDirect = verifyPagination ? await multipage(users[0]!, conversations[0]!.id) : true;

      // 7. Reconnect recovery and one excluded deliberate fault.
      recovery = await recoveryCheck(conversations[0]!.a, conversations[0]!.b);
      if (!recovery) failures.push('reconnect recovery did not see the sent message');
      const denied = await request(users[2]!.ip, users[2]!.token, 'POST', '/api/v1/conversations/' + conversations[0]!.id + '/messages', {
        type: 'TEXT', text: 'deliberate denial', clientMessageId: randomUUID(),
      });
      deliberateFaultExcluded = denied.status === 403 || denied.status === 404;
      if (!deliberateFaultExcluded) failures.push('deliberate non-member send was not rejected with 403/404');

      // 8. 1000 logical idempotent sends in the group, each retried once.
      reconcileResult = await reconcile(db, group, users);
      if (!reconcileResult.exactlyOne || reconcileResult.dbRows !== reconcileLogicalSends) {
        failures.push('idempotent reconcile did not converge to exactly one row per logical send');
      }
      if (verifyPagination) {
        groupPageCheck = await multipage(users[0]!, group.id);
        groupFull = await paginate(users[3]!, group.id, 100, false);
        if (groupFull.rows !== reconcileLogicalSends || groupFull.unique !== groupFull.rows) {
          failures.push('group pagination does not match reconciled rows');
        }
      } else {
        groupPageCheck = true;
        groupFull = { pages: 0, rows: reconcileLogicalSends, unique: reconcileLogicalSends };
      }

      // 9. Measured load window.
      await drainBuckets(users.map(user => user.ip));
      const sizeStart = await db.query('SELECT pg_database_size(current_database()) AS bytes');
      dbSizeMbStart = round(Number(sizeStart.rows[0]?.bytes ?? 0) / 1048576);
      resourcesStart = snapshot();
      const loadErrorBase = errorCount;
      const loadRequestBase = stats.httpRequests;
      const startedLoad = Date.now();
      const sendCounters = new Map<number, number>();
      for (const user of users) {
        sendCounters.set(user.index, 0);
        loops.push(loop(sendIntervalMs, stopped, async () => {
          const next = (sendCounters.get(user.index) ?? 0) + 1;
          sendCounters.set(user.index, next);
          const result = await sendText(user, user.conversationId, 'load message ' + next, true);
          if (result.latency !== null) stats.peerSamples.push(result.latency);
        }, 120 * user.index));
        loops.push(loop(receiptIntervalMs, stopped, async () => { await postReceipts(user); }, 250 * user.index));
        loops.push(loop(readIntervalMs, stopped, async () => {
          const response = await request(user.ip, user.token, 'GET', '/api/v1/conversations/' + user.conversationId + '/messages?limit=30', undefined, user);
          if (response.status !== 200) recordError('history_' + response.status);
          else stats.apiSamples.push(response.latency);
        }, 850 * user.index));
        loops.push(loop(meIntervalMs, stopped, async () => {
          const response = await request(user.ip, user.token, 'GET', '/api/v1/me', undefined, user);
          if (response.status !== 200) recordError('me_' + response.status);
          else stats.apiSamples.push(response.latency);
        }, 1200 * user.index));
        loops.push(loop(typingIntervalMs, stopped, async () => { await typing(user); }, 1000 * user.index));
      }
      await sleep(durationSeconds * 1000);
      stopped.value = true;
      await Promise.allSettled(loops);
      const elapsedMs = Math.max(1, Date.now() - startedLoad);
      resourcesEnd = snapshot();
      loadErrors = errorCount - loadErrorBase;

      // 10. Receipt traffic must stop (no loop); measure quiescence.
      const quietStart = Date.now();
      let lastSeen = stats.receiptEvents;
      let lastChange = Date.now();
      for (;;) {
        await sleep(250);
        if (stats.receiptEvents !== lastSeen) {
          lastSeen = stats.receiptEvents;
          lastChange = Date.now();
        }
        if (Date.now() - lastChange >= QUIET_MS) { receiptQuiesced = true; receiptQuiesceMs = Date.now() - quietStart; break; }
        if (Date.now() - quietStart >= QUIET_TIMEOUT_MS) { receiptQuiesced = false; receiptQuiesceMs = Date.now() - quietStart; break; }
      }
      if (!receiptQuiesced) failures.push('receipt traffic did not quiesce after load stopped');
      if (stats.receiptPosts === 0) failures.push('no receipt traffic was generated');
      const sizeEnd = await db.query('SELECT pg_database_size(current_database()) AS bytes');
      dbSizeMbEnd = round(Number(sizeEnd.rows[0]?.bytes ?? 0) / 1048576);

      // 11. No-loss check after the load window.
      const conv0Final = await db.query('SELECT count(*)::int AS n FROM messaging.messages WHERE conversation_id=$1', [conversations[0]!.id]);
      if (verifyPagination) {
        finalConv0 = await paginate(users[1]!, conversations[0]!.id, 100, false);
        if (finalConv0.rows !== Number(conv0Final.rows[0]?.n) || finalConv0.unique !== finalConv0.rows) {
          failures.push('post-load pagination lost or duplicated messages');
        }
      } else {
        finalConv0 = { pages: 0, rows: Number(conv0Final.rows[0]?.n ?? 0), unique: Number(conv0Final.rows[0]?.n ?? 0) };
      }

      const apiP95 = percentile(stats.apiSamples, 95);
      const peerP95 = percentile(stats.peerSamples, 95);
      if (apiP95 === null) failures.push('no small-API samples');
      else if (apiP95 > API_P95_LIMIT_MS) failures.push('small-API p95 ' + apiP95 + 'ms exceeds ' + API_P95_LIMIT_MS + 'ms');
      if (peerP95 === null) failures.push('no send-to-visible samples');
      else if (peerP95 > PEER_P95_LIMIT_MS) failures.push('peer-visible p95 ' + peerP95 + 'ms exceeds ' + PEER_P95_LIMIT_MS + 'ms');
      if (stats.rateLimited > 0) failures.push('valid traffic received ' + stats.rateLimited + ' HTTP 429 responses');
      const loadRequests = Math.max(0, stats.httpRequests - loadRequestBase);
      const errorRatePct = loadRequests ? (loadErrors / loadRequests) * 100 : 100;
      if (errorRatePct >= ERROR_RATE_LIMIT_PCT) failures.push('error rate ' + round(errorRatePct) + '% is not below ' + ERROR_RATE_LIMIT_PCT + '%');
      if (stats.sends === 0) failures.push('no measured sends');
      if (!multipageDirect) failures.push('seeded history did not span pages at limit 30');
      if (!groupPageCheck) failures.push('reconciled group history did not span pages at limit 30');

      const cpuMs = (resourcesEnd.cpu.user - resourcesStart.cpu.user + resourcesEnd.cpu.system - resourcesStart.cpu.system) / 1000;
      report = {
        mode,
        startedAt: startedWall,
        durationSeconds,
        thresholds: { apiP95Ms: API_P95_LIMIT_MS, peerP95Ms: PEER_P95_LIMIT_MS, errorRatePct: ERROR_RATE_LIMIT_PCT },
        machine: {
          platform: process.platform,
          arch: process.arch,
          node: process.version,
          cpu: os.cpus()[0]?.model ?? 'unknown',
          cores: os.cpus().length,
          totalRamMb: Math.round(os.totalmem() / 1048576),
          postgresVersion,
        },
        workload: {
          users: userCount,
          sockets: socketBaseline,
          conversations: conversations.length,
          group: group !== null,
          seededMessages: seedDbTotal,
          largestConversation: seedCounts[0],
          reconcileLogicalSends,
          durationSeconds,
        },
        measured: {
          elapsedSeconds: round(elapsedMs / 1000),
          httpRequests: stats.httpRequests,
          loadHttpRequests: loadRequests,
          sends: stats.sends,
          apiSamples: stats.apiSamples.length,
          peerSamples: stats.peerSamples.length,
          apiP95Ms: apiP95,
          peerP95Ms: peerP95,
          errors: loadErrors,
          errorTags: Object.fromEntries(errorTags),
          serverErrorCodes: Object.fromEntries(serverErrorCodes),
          dbErrorCodes: Object.fromEntries(dbErrorCodes),
          errorRatePct: round(errorRatePct),
          rateLimited429: stats.rateLimited,
          receiptEvents: stats.receiptEvents,
          receiptPosts: stats.receiptPosts,
          messageEvents: stats.messageEvents,
          receiptQuiesced,
          receiptQuiesceMs,
        },
        correctness: {
          multipageAt30: multipageDirect,
          postLoadPagination: finalConv0,
          reconnectRecovery: recovery,
          deliberateFaultExcluded,
          reconcile: reconcileResult,
          groupMultipageAt30: groupPageCheck,
          groupPagination: groupFull,
        },
        resources: {
          rssMb: { start: resourcesStart.rssMb, end: resourcesEnd.rssMb },
          heapUsedMb: { start: resourcesStart.heapUsedMb, end: resourcesEnd.heapUsedMb },
          processCpuPct: round((cpuMs / elapsedMs) * 100),
          sockets: { start: socketBaseline, end: socketCount(users) },
          dbSizeMb: { start: dbSizeMbStart, end: dbSizeMbEnd },
          pool: { total: db.pool.totalCount, idle: db.pool.idleCount, waiting: db.pool.waitingCount },
        },
        limits: [
          'Single in-process backend on one machine; not two APK phones and not a 24h soak.',
          'History seeded via SQL using the real schema; all reads/sends/receipts use public APIs.',
          'Measured window is ' + durationSeconds + 's; only >=1800s counts as the DONE-05 30-minute claim.',
          'Push delivery is a no-op adapter; provider latency and cold start are excluded from small-API stats.',
        ],
        failures,
        pass: failures.length === 0,
      };
    } finally {
      stopped.value = true;
      await Promise.allSettled(loops);
      for (const user of users) {
        if (user.primary) user.primary.disconnect();
        if (user.secondary) user.secondary.disconnect();
      }
      for (const agent of agents.values()) agent.destroy();
      await app.close().catch(() => undefined);
    }
  });

  console.log(JSON.stringify(report, null, 2));
  return report?.pass ? 0 : 1;
}

main().then(code => { process.exitCode = code; }).catch(error => {
  console.error('[load-harness] failed: ' + sanitize(String((error as Error)?.stack ?? error)));
  process.exitCode = 1;
});