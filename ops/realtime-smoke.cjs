// Public-domain realtime smoke: register two users over HTTPS, connect both to the
// /v1 namespace through the tunnel, send a TEXT message over HTTP and assert the
// peer receives message.created. No tokens are printed.
const { io } = require('../server/node_modules/socket.io-client');

const BASE = 'https://luaniikvi.online';
const stamp = Date.now();

async function api(path, options = {}) {
  const res = await fetch(`${BASE}/api/v1${path}`, {
    ...options,
    headers: { 'content-type': 'application/json', ...(options.headers ?? {}) },
  });
  const body = await res.json();
  if (!res.ok) throw new Error(`${path} -> ${res.status} ${JSON.stringify(body).slice(0, 200)}`);
  return body;
}

async function register(name) {
  const email = `rt.${name}.${stamp}@luaniikvi.test`;
  const password = 'Realtime-Smoke-2026!';
  await api('/auth/register', { method: 'POST', body: JSON.stringify({ email, password, displayName: name }) });
  const login = await api('/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) });
  return { token: login.data.accessToken, id: login.data.user.id };
}

function connect(token) {
  return new Promise((resolve, reject) => {
    const socket = io(`${BASE}/v1`, {
      transports: ['polling', 'websocket'],
      auth: { accessToken: token },
      reconnection: false,
      timeout: 20000,
    });
    socket.on('connect', () => resolve(socket));
    socket.on('connect_error', reject);
  });
}

(async () => {
  const a = await register('RealtimeA');
  const b = await register('RealtimeB');
  const direct = await api('/conversations/direct', {
    method: 'POST', headers: { authorization: `Bearer ${a.token}` },
    body: JSON.stringify({ peerId: b.id }),
  });
  const conversationId = direct.data.conversation?.id ?? direct.data.id;
  if (!conversationId) throw new Error(`direct response shape: ${JSON.stringify(direct).slice(0, 300)}`);
  console.log('conversation', conversationId);

  const socketA = await connect(a.token);
  const socketB = await connect(b.token);
  console.log('sockets connected', socketA.id, socketB.id);

  const joined = new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('join ack timeout')), 15000);
    socketB.emit('conversation.subscribe', { requestId: crypto.randomUUID(), conversationId }, ack => {
      clearTimeout(timer);
      if (!ack || ack.ok !== true) reject(new Error(`subscribe ack: ${JSON.stringify(ack)}`));
      else resolve(ack);
    });
  });
  await joined;
  console.log('B subscribed');

  const received = new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('message.created not received in 20s')), 20000);
    socketB.on('message.created', event => {
      if (event?.data?.message?.conversationId === conversationId) {
        clearTimeout(timer);
        resolve(event.data.message);
      }
    });
  });

  const sent = await api(`/conversations/${conversationId}/messages`, {
    method: 'POST',
    headers: { authorization: `Bearer ${a.token}` },
    body: JSON.stringify({ clientMessageId: crypto.randomUUID(), type: 'TEXT', text: 'Realtime qua tunnel' }),
  });
  const sentMessage = sent.data.message ?? sent.data;
  console.log('HTTP sent seq', sentMessage.seq);

  const message = await received;
  console.log('PEER RECEIVED via public WebSocket:', message.text, 'seq', message.seq);
  if (message.text !== 'Realtime qua tunnel') throw new Error('payload mismatch');
  console.log('SMOKE PASS');
  socketA.close(); socketB.close();
  process.exit(0);
})().catch(error => {
  console.error('SMOKE FAIL:', error.message);
  process.exit(1);
});
