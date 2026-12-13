// NET-11 / SEC-05 probes over the public domain: oversized JSON body, oversized upload,
// and rate-limit behaviour. Expects handled errors (4xx JSON), never an HTML page or a
// reset connection without diagnosis.
const BASE = process.env.API_BASE ?? 'https://luaniikvi.online';

async function register(name) {
  const email = `limits.${name}.${Date.now()}@luaniikvi.test`;
  const password = 'Limits-Test-2026!';
  await fetch(`${BASE}/api/v1/auth/register`, {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email, password, displayName: name }),
  });
  const login = await (await fetch(`${BASE}/api/v1/auth/login`, {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email, password }),
  })).json();
  return { token: login.data.accessToken, id: login.data.user.id, email };
}

async function probe(label, expect, run) {
  try {
    const { status, text, contentType } = await run();
    const isJson = (contentType ?? '').includes('json');
    const handled = expect.includes(status) && isJson;
    console.log(`${handled ? 'PASS' : 'FAIL'} ${label}: status=${status} json=${isJson} body=${text.slice(0, 90)}`);
    return handled;
  } catch (error) {
    console.log(`FAIL ${label}: transport error ${error.message}`);
    return false;
  }
}

(async () => {
  const a = await register('A');
  let ok = 0, total = 0;
  const check = async (...args) => { total++; if (await probe(...args)) ok++; };

  // 1 MiB JSON body limit (server default). Send ~1.3 MiB of text.
  await check('oversized JSON (~1.3 MiB)', [413, 400, 422], async () => {
    const res = await fetch(`${BASE}/api/v1/conversations`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', authorization: `Bearer ${a.token}` },
      body: JSON.stringify({ peerId: a.id, junk: 'x'.repeat(1_300_000) }),
    });
    return { status: res.status, text: await res.text(), contentType: res.headers.get('content-type') };
  });

  // Upload of 11 MiB must be rejected by the 10 MiB attachment limit.
  await check('oversized upload (11 MiB)', [413, 400, 422], async () => {
    const form = new FormData();
    form.append('purpose', 'CHAT');
    form.append('file', new Blob([Buffer.alloc(11 * 1024 * 1024, 1)], { type: 'image/png' }), 'big.png');
    const res = await fetch(`${BASE}/api/v1/attachments`, {
      method: 'POST', headers: { authorization: `Bearer ${a.token}` }, body: form,
    });
    return { status: res.status, text: await res.text(), contentType: res.headers.get('content-type') };
  });

  // Unknown fields must be rejected (no silent mass-assignment).
  await check('unknown body field rejected', [400, 422], async () => {
    const res = await fetch(`${BASE}/api/v1/auth/login`, {
      method: 'POST', headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ email: a.email, password: 'wrong', isAdmin: true }),
    });
    return { status: res.status, text: await res.text(), contentType: res.headers.get('content-type') };
  });

  // Malformed UUID must be a handled validation error.
  await check('malformed UUID path', [400, 404, 422], async () => {
    const res = await fetch(`${BASE}/api/v1/users/not-a-uuid`, {
      headers: { authorization: `Bearer ${a.token}` },
    });
    return { status: res.status, text: await res.text(), contentType: res.headers.get('content-type') };
  });

  // Rate limit: burst until a 429 appears; every response must stay JSON.
  total++;
  let saw429 = false, allJson = true, transportErrors = 0;
  for (let i = 0; i < 130; i++) {
    try {
      const res = await fetch(`${BASE}/api/v1/me`);
      if (res.status === 429) saw429 = true;
      if (!(res.headers.get('content-type') ?? '').includes('json')) allJson = false;
      await res.arrayBuffer();
    } catch {
      transportErrors++;
      await new Promise(r => setTimeout(r, 250));
      if (i > 100) break;
    }
    if (saw429) break;
  }
  const ratePass = saw429 && allJson;
  console.log(`${ratePass ? 'PASS' : 'FAIL'} burst requests: 429 seen=${saw429} allJson=${allJson} transportErrors=${transportErrors}`);
  if (ratePass) ok++;

  console.log(`\n== LIMITS: ${ok}/${total} PASS ==`);
  process.exit(ok === total ? 0 : 1);
})().catch(e => { console.error('LIMITS ERROR:', e.message); process.exit(2); });
