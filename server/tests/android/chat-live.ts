import { execFileSync, spawn } from 'node:child_process';
import { mkdtemp, readFile, rm } from 'node:fs/promises';
import { tmpdir, homedir } from 'node:os';
import { resolve, join } from 'node:path';
import { createServer } from 'node:https';
import { request } from 'node:http';
import { once } from 'node:events';
import type { Socket } from 'node:net';
import assert from 'node:assert/strict';
import { withTestDatabase } from '../domain/database-host.js';
import { migrate, discoverMigrations } from '../../src/foundation/migrations.js';
import { createApp } from '../../src/bootstrap/app.js';
import { integratedMessaging } from '../../src/bootstrap/integrated.js';
import { loadConfig } from '../../src/foundation/config.js';

// Explicit opt-in harness: missing PostgreSQL, SDK, emulator or openssl fails, never skips.
await withTestDatabase(async database => {
  const serial = process.env.ANDROID_SERIAL;
  if (!serial) throw new Error('ANDROID_SERIAL must select one disposable test emulator');
  await migrate(database.pool, await discoverMigrations(resolve('migrations')));
  const config = loadConfig({ DATABASE_URL: process.env.TEST_DATABASE_URL,
    ACCESS_TOKEN_SECRET: 'isolated-android-session-test-secret' });
  const host = await createApp({ config, database, logger: false, messagingFactory: integratedMessaging() });
  const directory = await mkdtemp(join(tmpdir(), 'android-chat-tls-'));
  const sdk = process.env.ANDROID_SDK_ROOT ?? process.env.ANDROID_HOME ?? join(homedir(), 'AppData/Local/Android/Sdk');
  const adb = join(sdk, 'platform-tools', process.platform === 'win32' ? 'adb.exe' : 'adb');
  const adbArgs = ['-s', serial];
  let reversed = false;
  const responses = new Map<string, number>();
  const proxy = createServer();
  let socketBlockedUntil = 0;
  const pollingConnections = new Set<Socket>();
  try {
    execFileSync('openssl', ['req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-days', '1',
      '-subj', '/CN=localhost', '-addext', 'subjectAltName=DNS:localhost',
      '-keyout', join(directory, 'key.pem'), '-out', join(directory, 'cert.pem')], { stdio: 'ignore' });
    proxy.setSecureContext({ key: await readFile(join(directory, 'key.pem')), cert: await readFile(join(directory, 'cert.pem')) });
    const base = await host.app.listen({ host: '127.0.0.1', port: 0 });
    proxy.on('request', (incoming, outgoing) => {
      if (incoming.url === '/__test/socket-outage') {
        socketBlockedUntil = Date.now() + 5000;
        // Terminate pending polling responses so the real transport observes the outage.
        for (const socket of pollingConnections) socket.destroy();
        outgoing.writeHead(204); outgoing.end(); return;
      }
      if (incoming.url?.startsWith('/socket.io/')) {
        if (!pollingConnections.has(incoming.socket)) {
          pollingConnections.add(incoming.socket);
          incoming.socket.once('close', () => pollingConnections.delete(incoming.socket));
        }
        if (Date.now() < socketBlockedUntil) { outgoing.writeHead(503); outgoing.end(); return; }
      }
      const upstream = request(new URL(incoming.url!, base), { method: incoming.method, headers: incoming.headers }, response => {
        const key = `${incoming.method} ${incoming.url} ${response.statusCode}`;
        responses.set(key, (responses.get(key) ?? 0) + 1);
        outgoing.writeHead(response.statusCode!, response.headers); response.pipe(outgoing);
      });
      upstream.on('error', () => { outgoing.writeHead(502); outgoing.end(); });
      incoming.on('aborted', () => upstream.destroy()); incoming.pipe(upstream);
    });
    proxy.listen(31443, '127.0.0.1'); await once(proxy, 'listening');
    const existing = execFileSync(adb, [...adbArgs, 'reverse', '--list'], { encoding: 'utf8' });
    if (existing.includes('tcp:31443')) throw new Error('Test reverse port already in use; existing mapping preserved');
    execFileSync(adb, [...adbArgs, 'reverse', 'tcp:31443', 'tcp:31443'], { stdio: 'inherit' }); reversed = true;
    const cert = (await readFile(join(directory, 'cert.pem'))).toString('base64');
    const args = [':app:connectedDebugAndroidTest',
      '-Pandroid.testInstrumentationRunnerArguments.class=com.example.androidmessageapp.core.network.LiveChatIntegrationTest',
      '-Pandroid.testInstrumentationRunnerArguments.notAnnotation=org.junit.Ignore',
      `-Pandroid.testInstrumentationRunnerArguments.sessionTestCertificate=${cert}`,
      '--max-workers=2', '--console=plain'];
    // Only fixed Gradle arguments and a base64 public certificate enter the Windows command line.
    const child = process.platform === 'win32'
      ? spawn('cmd.exe', ['/d', '/s', '/c', `gradlew.bat ${args.join(' ')}`], { cwd: resolve('..'), stdio: 'inherit', timeout: 300000 })
      : spawn('./gradlew', args, { cwd: resolve('..'), stdio: 'inherit', timeout: 300000 });
    const [exit] = await once(child, 'exit');
    if (exit !== 0) throw new Error(`Android chat acceptance failed (${exit})`);
    // A successful Gradle invocation with an empty/misconfigured test filter is not acceptance.
    for (const [key, count] of [
      ['POST /api/v1/auth/register 201', 2], ['POST /api/v1/auth/login 200', 1],
      ['POST /api/v1/conversations/direct 201', 1],
    ] as const) assert.ok((responses.get(key) ?? 0) >= count, `Missing real HTTPS acceptance: ${key}`);
    assert.ok([...responses].some(([key, count]) => key.startsWith('POST /api/v1/conversations/') && key.endsWith('/messages 201') && count >= 4));
    assert.ok([...responses].some(([key]) => key.startsWith('GET /socket.io/') && key.endsWith(' 200')));
    console.log('PASS Android HTTPS chat: two accounts/text/files/shared leases/reconnect catch-up/logout/new session');
  } finally {
    if (reversed) execFileSync(adb, [...adbArgs, 'reverse', '--remove', 'tcp:31443']);
    proxy.closeAllConnections();
    if (proxy.listening) await new Promise<void>((done, reject) => proxy.close(error => error ? reject(error) : done()));
    await host.app.close();
    await rm(directory, { recursive: true, force: true });
  }
});
