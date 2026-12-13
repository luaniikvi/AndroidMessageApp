// Short soak: keeps light traffic against the public domain and samples server
// resource state (RSS/CPU/handles) from the local process plus DB/queue counts.
// A 15-minute run is evidence for "no leak in a short window"; it is NOT the
// 24-hour DONE-06 soak.
const BASE = process.env.API_BASE ?? 'https://luaniikvi.online';
const MINUTES = Number(process.env.SOAK_MINUTES ?? 15);
const SAMPLE_MS = 60_000;
const { execSync } = require('node:child_process');

function readPid() {
  try { return Number(require('node:fs').readFileSync('ops/server-prod.pid', 'utf8').trim()); }
  catch { return null; }
}

function sampleServer(pid) {
  if (!pid) return null;
  try {
    const out = execSync(`powershell -NoProfile -Command "$p=Get-Process -Id ${pid}; '{0} {1} {2} {3}' -f [int]$p.WorkingSet64, [int]$p.PrivateMemorySize64, [int]$p.HandleCount, [int]($p.CPU*1000)"`,
      { encoding: 'utf8' }).trim();
    const [rss, priv, handles, cpuMs] = out.split(' ').map(Number);
    return { rssMb: Math.round(rss / 1048576), privateMb: Math.round(priv / 1048576), handles, cpuSeconds: Math.round(cpuMs / 1000) };
  } catch { return null; }
}

async function api(method, path, body, token) {
  for (let attempt = 0; attempt < 4; attempt++) {
    try {
      const res = await fetch(`${BASE}/api/v1${path}`, {
        method,
        headers: {
          ...(body ? { 'content-type': 'application/json' } : {}),
          ...(token ? { authorization: `Bearer ${token}` } : {}),
        },
        body: body ? JSON.stringify(body) : undefined,
      });
      return { status: res.status, json: await res.json().catch(() => null) };
    } catch (error) {
      if (attempt === 3) throw error;
      await new Promise(r => setTimeout(r, 500 * (attempt + 1)));
    }
  }
}

(async () => {
  const stamp = Date.now();
  const email = `soak.${stamp}@luaniikvi.test`;
  const password = 'Soak-Test-2026!';
  await api('POST', '/auth/register', { email, password, displayName: 'Soak' });
  const login = await api('POST', '/auth/login', { email, password });
  const token = login.json?.data?.accessToken;
  if (!token) throw new Error('soak login failed');
  const peerEmail = `soak.peer.${stamp}@luaniikvi.test`;
  await api('POST', '/auth/register', { email: peerEmail, password, displayName: 'Peer' });
  const peer = await api('POST', '/auth/login', { email: peerEmail, password });
  const direct = await api('POST', '/conversations/direct', { peerId: peer.json.data.user.id }, token);
  const convId = direct.json?.data?.conversation?.id ?? direct.json?.data?.id;

  const pid = readPid();
  const samples = [];
  const started = Date.now();
  let sends = 0, errors = 0, reads = 0;
  const baseline = sampleServer(pid);

  while (Date.now() - started < MINUTES * 60_000) {
    for (let i = 0; i < 10; i++) {
      const s = await api('POST', `/conversations/${convId}/messages`, { clientMessageId: crypto.randomUUID(), type: 'TEXT', text: `soak ${sends}` }, token);
      if (s.status === 201) sends++; else errors++;
      const r = await api('GET', `/conversations/${convId}/messages?limit=20`, null, token);
      if (r.status === 200) reads++; else errors++;
    }
    const sample = sampleServer(pid);
    samples.push({ minute: Math.round((Date.now() - started) / 60000), ...(sample ?? {}) });
    console.log(`t+${samples.at(-1).minute}m sends=${sends} reads=${reads} errors=${errors} rss=${sample?.rssMb ?? '?'}MB handles=${sample?.handles ?? '?'}`);
    const remaining = MINUTES * 60_000 - (Date.now() - started);
    if (remaining <= 0) break;
    await new Promise(r => setTimeout(r, Math.min(SAMPLE_MS, remaining)));
  }

  const first = samples[0], last = samples.at(-1);
  const report = {
    mode: MINUTES >= 15 ? 'SHORT_SOAK' : 'SMOKE',
    minutes: MINUTES, sends, reads, errors,
    baseline, first, last,
    rssGrowthMb: (last?.rssMb ?? 0) - (first?.rssMb ?? 0),
    handleGrowth: (last?.handles ?? 0) - (first?.handles ?? 0),
    samples,
  };
  console.log('\n' + JSON.stringify(report, null, 2));
  const okRam = report.rssGrowthMb <= 120;
  const okHandles = report.handleGrowth <= 50;
  const okErrors = errors === 0;
  console.log(`\n${okRam && okHandles && okErrors ? 'PASS' : 'FAIL'}: rssGrowth<=120MB, handleGrowth<=50, no errors`);
  process.exit(okRam && okHandles && okErrors ? 0 : 1);
})().catch(e => { console.error('SOAK ERROR:', e.message); process.exit(2); });
