// API matrix runner: exercises REST operations through the public domain with
// fresh accounts. Negative checks included (IDOR/revocation). No tokens printed.
const BASE = process.env.API_BASE ?? 'https://luaniikvi.online';
const results = [];

function record(id, ok, detail) {
  results.push({ id, ok, detail });
  if (!ok) console.log(`FAIL ${id}: ${detail}`);
}

async function api(method, path, { token, body, attempts = 4 } = {}) {
  let lastError;
  for (let i = 0; i < attempts; i++) {
    try {
      const res = await fetch(`${BASE}/api/v1${path}`, {
        method,
        headers: {
          ...(body !== undefined ? { 'content-type': 'application/json' } : {}),
          ...(token ? { authorization: `Bearer ${token}` } : {}),
        },
        body: body !== undefined ? JSON.stringify(body) : undefined,
      });
      const text = await res.text();
      let json;
      try { json = text ? JSON.parse(text) : null; } catch { json = { raw: text.slice(0, 120) }; }
      return { status: res.status, json };
    } catch (error) {
      lastError = error;
      await new Promise(r => setTimeout(r, 400 * (i + 1)));
    }
  }
  throw new Error(`${method} ${path} network failed: ${lastError?.message}`);
}

const uuid = () => globalThis.crypto.randomUUID();
const stamp = Date.now();
const NAME = (n) => `matrix.${n}.${stamp}`;

async function register(name) {
  const email = `${NAME(name)}@luaniikvi.test`;
  const password = 'Matrix-Test-2026!';
  const reg = await api('POST', '/auth/register', { body: { email, password, displayName: name } });
  if (reg.status !== 201 && reg.status !== 200) throw new Error(`register ${name}: ${reg.status}`);
  const login = await api('POST', '/auth/login', { body: { email, password } });
  if (!login.json?.data?.accessToken) throw new Error(`login ${name}: ${login.status}`);
  return { email, password, token: login.json.data.accessToken, id: login.json.data.user.id, login };
}

(async () => {
  // --- Identity (API-01..10) ---
  const a = await register('MatrixA');
  const b = await register('MatrixB');
  record('API-01 register', true, 'both accounts created');
  record('API-02 login', true, 'both tokens issued');

  const refreshToken = a.login.json.data.refreshToken;
  const refresh = await api('POST', '/auth/refresh', { body: { refreshToken } });
  record('API-03 refresh', refresh.status === 200 && !!refresh.json?.data?.accessToken, `status=${refresh.status}`);
  const refreshReplay = await api('POST', '/auth/refresh', { body: { refreshToken } });
  record('API-03b refresh rotate', refreshReplay.status >= 400, `replay status=${refreshReplay.status}`);

  const badLogin = await api('POST', '/auth/login', { body: { email: a.email, password: 'wrong-password' } });
  record('API-02b wrong password', badLogin.status === 401 || badLogin.status === 400, `status=${badLogin.status}`);
  const dupRegister = await api('POST', '/auth/register', { body: { email: a.email, password: 'Matrix-Test-2026!', displayName: 'Dup' } });
  record('API-01b duplicate email', dupRegister.status >= 400, `status=${dupRegister.status}`);

  const me = await api('GET', '/me', { token: a.token });
  record('API-07 GET /me', me.status === 200 && (me.json?.data?.user?.id === a.id || me.json?.data?.id === a.id), `status=${me.status}`);

  const patch = await api('PATCH', '/me', { token: a.token, body: { displayName: 'Matrix A2', bio: 'Bio tieng Viet' } });
  record('API-08 PATCH /me', patch.status === 200 || patch.status === 204, `status=${patch.status}`);

  const newPass = 'Matrix-New-2026!';
  const pw = await api('PUT', '/me/password', { token: a.token, body: { currentPassword: a.password, newPassword: newPass } });
  record('API-09 PUT /me/password', pw.status === 200 || pw.status === 204, `status=${pw.status}`);
  const relogin = await api('POST', '/auth/login', { body: { email: a.email, password: newPass } });
  record('API-09b login new password', !!relogin.json?.data?.accessToken, `status=${relogin.status}`);
  const oldPwLogin = await api('POST', '/auth/login', { body: { email: a.email, password: a.password } });
  record('API-09c old password rejected', oldPwLogin.status >= 400, `status=${oldPwLogin.status}`);

  const priv = await api('PATCH', '/me/privacy', { token: a.token, body: { activityVisible: false } });
  record('API-10 PATCH /me/privacy', priv.status === 200 || priv.status === 204, `status=${priv.status}`);

  // logout a dedicated second session, keep A's main token
  const login2 = await api('POST', '/auth/login', { body: { email: a.email, password: newPass } });
  const t2 = login2.json?.data?.accessToken;
  const logout = await api('POST', '/auth/logout', { token: t2, body: {} });
  record('API-04 logout', logout.status === 200 || logout.status === 204, `status=${logout.status}`);
  const meAfterLogout = await api('GET', '/me', { token: t2 });
  record('API-04b token revoked after logout', meAfterLogout.status === 401, `status=${meAfterLogout.status}`);

  await socialSection({ api, record, uuid, register, a, b, tok: a.token, stamp });
})().catch(e => { console.error('RUNNER ERROR:', e.message); process.exit(2); });

async function socialSection({ api, record, uuid, register, a, b, tok, stamp }) {
  const users = await api('GET', '/users?limit=5', { token: tok });
  record('API-11 GET /users', users.status === 200 && Array.isArray(users.json?.data?.items), `status=${users.status}`);
  const other = await api('GET', `/users/${b.id}`, { token: tok });
  record('API-12 GET /users/{id}', other.status === 200, `status=${other.status}`);
  const activity = await api('GET', `/users/${b.id}/activity`, { token: tok });
  record('API-13 activity', activity.status === 200 || activity.status === 403, `status=${activity.status}`);
  const fr = await api('POST', '/friend-requests', { token: tok, body: { targetUserId: b.id } });
  record('API-14 POST /friend-requests', fr.status === 200 || fr.status === 201, `status=${fr.status}`);
  const frList = await api('GET', '/friend-requests?direction=incoming', { token: b.token });
  record('API-15 GET /friend-requests', frList.status === 200, `status=${frList.status}`);
  const frItem = (frList.json?.data?.items ?? []).find(x => (x.requestId ?? x.id));
  const requestId = frItem?.requestId ?? frItem?.id;
  if (requestId) {
    const accept = await api('PUT', `/friend-requests/${requestId}`, { token: b.token, body: { action: 'ACCEPT' } });
    record('API-16 PUT /friend-requests/{id}', accept.status === 200 || accept.status === 204, `status=${accept.status}`);
  } else record('API-16 PUT /friend-requests/{id}', false, 'no incoming request found');
  const friends = await api('GET', '/friends', { token: tok });
  record('API-17 GET /friends', friends.status === 200 && JSON.stringify(friends.json).includes(b.id), `status=${friends.status}`);
  const blocks = await api('GET', '/blocks', { token: tok });
  record('API-19 GET /blocks', blocks.status === 200, `status=${blocks.status}`);

  const direct = await api('POST', '/conversations/direct', { token: tok, body: { peerId: b.id } });
  const directId = direct.json?.data?.conversation?.id ?? direct.json?.data?.id;
  record('API-22 POST /conversations/direct', !!directId, `status=${direct.status}`);
  const convs = await api('GET', '/conversations', { token: tok });
  record('API-23 GET /conversations', convs.status === 200 && JSON.stringify(convs.json).includes(directId), `status=${convs.status}`);
  const convOne = await api('GET', `/conversations/${directId}`, { token: tok });
  record('API-24 GET /conversations/{id}', convOne.status === 200, `status=${convOne.status}`);
  const prefs = await api('PATCH', `/conversations/${directId}/preferences`, { token: tok, body: { pinned: true, muted: false } });
  record('API-25 preferences', prefs.status === 200 || prefs.status === 204, `status=${prefs.status}`);

  const c = await register(`MatrixC.${stamp % 100000}`);
  const x = await register(`MatrixX.${stamp % 100000}`);
  await groupSection({ api, record, uuid, tok, b, c, x, directId });
}

async function groupSection({ api, record, uuid, tok, b, c, x, directId }) {
  const group = await api('POST', '/groups', { token: tok, body: { name: 'Matrix Group', memberIds: [b.id, c.id], clientRequestId: uuid() } });
  const groupId = group.json?.data?.conversation?.id ?? group.json?.data?.id ?? group.json?.data?.groupId;
  record('API-26 POST /groups', !!groupId, `status=${group.status}`);
  const rename = await api('PATCH', `/groups/${groupId}`, { token: tok, body: { name: 'Matrix Group 2' } });
  record('API-27 PATCH /groups/{id}', rename.status === 200 || rename.status === 204, `status=${rename.status}`);
  const members = await api('GET', `/groups/${groupId}/members`, { token: tok });
  record('API-28 members', members.status === 200 && JSON.stringify(members.json).includes(c.id), `status=${members.status}`);
  const addMember = await api('POST', `/groups/${groupId}/members`, { token: tok, body: { userIds: [x.id] } });
  record('API-29 add member', addMember.status === 200 || addMember.status === 201 || addMember.status === 204, `status=${addMember.status}`);
  const role = await api('PATCH', `/groups/${groupId}/members/${x.id}`, { token: tok, body: { role: 'ADMIN' } });
  record('API-30 set role', role.status === 200 || role.status === 204, `status=${role.status}`);
  const transfer = await api('PUT', `/groups/${groupId}/owner`, { token: tok, body: { userId: b.id } });
  record('API-32 transfer owner', transfer.status === 200 || transfer.status === 204, `status=${transfer.status}`);
  await pollSection({ api, record, uuid, tok, b, c, groupId, directId, x });
  const leave = await api('POST', `/groups/${groupId}/leave`, { token: tok, body: {} });
  record('API-33 leave', leave.status === 200 || leave.status === 204, `status=${leave.status}`);
  const delMember = await api('DELETE', `/groups/${groupId}/members/${x.id}`, { token: b.token });
  record('API-31 remove member', [200, 204, 403, 404].includes(delMember.status), `status=${delMember.status}`);
  const outsiderPatch = await api('PATCH', `/groups/${groupId}`, { token: x.token, body: { name: 'hijack' } });
  record('IDOR group patch by removed member', outsiderPatch.status === 403 || outsiderPatch.status === 404, `status=${outsiderPatch.status}`);
  await messagingSection({ api, record, uuid, tok, b, x, directId });
}

async function pollSection({ api, record, uuid, tok, b, c, groupId, directId, x }) {
  const poll = await api('POST', `/conversations/${groupId}/polls`, {
    token: tok, body: { question: 'Chon mau?', options: ['Do', 'Xanh'], clientMessageId: uuid() },
  });
  const pollId = poll.json?.data?.poll?.id ?? poll.json?.data?.pollId ?? poll.json?.data?.message?.pollId;
  record('API-34 create poll', !!pollId, `status=${poll.status}`);
  if (pollId) {
    const options = poll.json?.data?.poll?.options ?? poll.json?.data?.options ?? [];
    const firstOption = options[0]?.id ?? options[0]?.optionId;
    const vote = await api('PUT', `/polls/${pollId}/vote`, { token: b.token, body: { optionId: firstOption } });
    record('API-36 vote', vote.status === 200 || vote.status === 204, `status=${vote.status}`);
    const pollGet = await api('GET', `/polls/${pollId}`, { token: tok });
    record('API-35 GET /polls/{id}', pollGet.status === 200, `status=${pollGet.status}`);
    const close = await api('POST', `/polls/${pollId}/close`, { token: tok, body: {} });
    record('API-37 close', close.status === 200 || close.status === 204, `status=${close.status}`);
    const voteClosed = await api('PUT', `/polls/${pollId}/vote`, { token: c.token, body: { optionId: firstOption } });
    record('API-37b vote on closed denied', voteClosed.status >= 400, `status=${voteClosed.status}`);
  }
}

async function messagingSection({ api, record, uuid, tok, b, x, directId }) {
  const send = await api('POST', `/conversations/${directId}/messages`, { token: tok, body: { clientMessageId: uuid(), type: 'TEXT', text: 'matrix text' } });
  const messageId = send.json?.data?.message?.id ?? send.json?.data?.id;
  record('API-47 send text', !!messageId, `status=${send.status}`);
  const hist = await api('GET', `/conversations/${directId}/messages?limit=10`, { token: b.token });
  record('API-48 history', hist.status === 200 && JSON.stringify(hist.json).includes('matrix text'), `status=${hist.status}`);
  const search = await api('GET', `/conversations/${directId}/messages/search?q=matrix`, { token: tok });
  record('API-49 search', search.status === 200, `status=${search.status}`);
  const one = await api('GET', `/messages/${messageId}`, { token: b.token });
  record('API-50 GET /messages/{id}', one.status === 200, `status=${one.status}`);
  const react = await api('PUT', `/messages/${messageId}/reactions/like`, { token: b.token, body: {} });
  record('API-53 react', react.status === 200 || react.status === 204, `status=${react.status} ${JSON.stringify(react.json).slice(0, 80)}`);
  const unreact = await api('DELETE', `/messages/${messageId}/reactions/like`, { token: b.token });
  record('API-54 unreact', unreact.status === 200 || unreact.status === 204, `status=${unreact.status} ${JSON.stringify(unreact.json).slice(0, 80)}`);
  const pin = await api('PUT', `/conversations/${directId}/pins/${messageId}`, { token: tok, body: {} });
  record('API-55 pin', pin.status === 200 || pin.status === 201 || pin.status === 204, `status=${pin.status}`);
  const pins = await api('GET', `/conversations/${directId}/pins`, { token: tok });
  record('API-57 pins list', pins.status === 200 && JSON.stringify(pins.json).includes(messageId), `status=${pins.status}`);
  const unpin = await api('DELETE', `/conversations/${directId}/pins/${messageId}`, { token: tok });
  record('API-56 unpin', unpin.status === 200 || unpin.status === 204, `status=${unpin.status}`);
  const receipt = await api('PUT', `/conversations/${directId}/receipts`, { token: b.token, body: { readUpToSeq: 1 } });
  record('API-58 receipts', receipt.status === 200 || receipt.status === 204, `status=${receipt.status}`);
  const fwd = await api('POST', `/messages/${messageId}/forward`, { token: tok, body: { targetConversationId: directId, clientMessageId: uuid() } });
  record('API-52 forward', fwd.status === 200 || fwd.status === 201, `status=${fwd.status}`);
  const recall = await api('POST', `/messages/${messageId}/recall`, { token: tok, body: {} });
  record('API-51 recall', recall.status === 200 || recall.status === 204, `status=${recall.status}`);
  const send2 = await api('POST', `/conversations/${directId}/messages`, { token: tok, body: { clientMessageId: uuid(), type: 'TEXT', text: 'second' } });
  const msg2 = send2.json?.data?.message?.id ?? send2.json?.data?.id;
  const recallForeign = await api('POST', `/messages/${msg2}/recall`, { token: b.token, body: {} });
  record('IDOR recall by peer', recallForeign.status === 403 || recallForeign.status === 404 || recallForeign.status === 409, `status=${recallForeign.status}`);
  const convForbidden = await api('GET', `/conversations/${directId}`, { token: x.token });
  record('IDOR conv by outsider', convForbidden.status === 403 || convForbidden.status === 404, `status=${convForbidden.status}`);
  await callsSection({ api, record, results, uuid, tok, b, x, directId });
}

async function callsSection({ api, record, results, uuid, tok, b, x, directId }) {
  const origin = process.env.API_BASE ?? 'https://luaniikvi.online';
  const png = Buffer.from('89504e470d0a1a0a0000000d4948445200000001000000010806000000', 'hex');
  const form = new FormData();
  form.append('purpose', 'CHAT');
  form.append('conversationId', directId);
  form.append('file', new Blob([png], { type: 'image/png' }), 't.png');
  const up = await fetch(`${origin}/api/v1/attachments`, { method: 'POST', headers: { authorization: `Bearer ${tok}` }, body: form });
  const upJson = await up.json().catch(() => null);
  const attId = upJson?.data?.attachment?.id ?? upJson?.data?.id;
  record('API-59 upload', !!attId, `status=${up.status} ${JSON.stringify(upJson).slice(0, 120)}`);
  if (attId) {
    const dl = await fetch(`${origin}/api/v1/attachments/${attId}/content`, { headers: { authorization: `Bearer ${tok}` } });
    record('API-60 download', dl.status === 200, `status=${dl.status}`);
    const dlForeign = await fetch(`${origin}/api/v1/attachments/${attId}/content`, { headers: { authorization: `Bearer ${x.token}` } });
    record('IDOR attachment by outsider', dlForeign.status === 403 || dlForeign.status === 404, `status=${dlForeign.status}`);
  }
  const installationId = uuid();
  const pushToken = await api('PUT', `/devices/${installationId}`, { token: tok, body: { platform: 'ANDROID', pushToken: `fcm-test-${uuid()}`, notificationsEnabled: true } });
  record('API-61 register device', [200, 201, 204].includes(pushToken.status), `status=${pushToken.status} ${JSON.stringify(pushToken.json).slice(0, 80)}`);
  const unreg = await api('DELETE', `/devices/${installationId}`, { token: tok });
  record('API-62 unregister device', unreg.status === 200 || unreg.status === 204, `status=${unreg.status}`);

  const call = await api('POST', '/calls', { token: tok, body: { conversationId: directId, mode: 'AUDIO', clientRequestId: uuid() } });
  const callId = call.json?.data?.call?.id ?? call.json?.data?.id;
  record('API-38 create call', !!callId, `status=${call.status}`);
  if (callId) {
    const get = await api('GET', `/calls/${callId}`, { token: tok });
    record('API-40 GET /calls/{id}', get.status === 200, `status=${get.status}`);
    const list = await api('GET', '/calls?limit=5', { token: tok });
    record('API-39 GET /calls', list.status === 200, `status=${list.status}`);
    const accept = await api('POST', `/calls/${callId}/accept`, { token: b.token, body: {} });
    record('API-41 accept', accept.status === 200 || accept.status === 204, `status=${accept.status}`);
    const conn = await api('POST', `/calls/${callId}/connected`, { token: tok, body: {} });
    record('API-43 connected', conn.status === 200 || conn.status === 204, `status=${conn.status}`);
    const ice = await api('GET', `/calls/${callId}/ice-config`, { token: b.token });
    record('API-46 ice-config', ice.status === 200 || ice.status === 503, `status=${ice.status} (TURN unset allows 503)`);
    const end = await api('POST', `/calls/${callId}/end`, { token: tok, body: { reason: 'HANGUP' } });
    record('API-45 end', end.status === 200 || end.status === 204, `status=${end.status}`);
    const iceForeign = await api('GET', `/calls/${callId}/ice-config`, { token: x.token });
    record('IDOR ice-config outsider', iceForeign.status === 403 || iceForeign.status === 404, `status=${iceForeign.status}`);
  }
  const resetReq = await api('POST', '/auth/password-reset/request', { body: { email: 'matrix.definitely.missing@luaniikvi.test' } });
  record('API-05 reset request neutral', resetReq.status === 200 || resetReq.status === 202, `status=${resetReq.status}`);
  const resetConfirm = await api('POST', '/auth/password-reset/confirm', { body: { token: 'not-a-real-token', newPassword: 'X-123456789!' } });
  record('API-06 confirm fake token rejected', resetConfirm.status >= 400, `status=${resetConfirm.status}`);

  const failed = results.filter(r => !r.ok);
  console.log(`\n== MATRIX: ${results.length - failed.length}/${results.length} PASS ==`);
  if (failed.length) console.log('Failed:', failed.map(f => f.id).join(', '));
  process.exit(failed.length ? 1 : 0);
}

