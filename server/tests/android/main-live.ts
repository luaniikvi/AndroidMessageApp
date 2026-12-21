import { execFileSync, spawn } from 'node:child_process';
import { mkdtemp, readFile, rm, writeFile, mkdir } from 'node:fs/promises';
import { tmpdir, homedir } from 'node:os';
import { resolve, join } from 'node:path';
import { createServer } from 'node:https';
import { request } from 'node:http';
import { randomUUID } from 'node:crypto';
import type { Socket } from 'node:net';
import { once } from 'node:events';
import assert from 'node:assert/strict';
import { withTestDatabase } from '../domain/database-host.js';
import { createApp } from '../../src/bootstrap/app.js';
import { integratedMessaging } from '../../src/bootstrap/integrated.js';
import { loadConfig } from '../../src/foundation/config.js';
import { io } from 'socket.io-client';

// Explicit opt-in harness: missing PostgreSQL, SDK, emulator or openssl fails, never skips.
await withTestDatabase(async database => {
  const serial = process.env.ANDROID_SERIAL;
  if (!serial) throw new Error('ANDROID_SERIAL must select one disposable test emulator');
  const config = loadConfig({ DATABASE_URL: process.env.TEST_DATABASE_URL,
    ACCESS_TOKEN_SECRET: 'isolated-android-session-test-secret' });
  const host = await createApp({ config, database, logger: false, messagingFactory: integratedMessaging() });
  const directory = await mkdtemp(join(tmpdir(), 'android-main-tls-'));
  const sdk = process.env.ANDROID_SDK_ROOT ?? process.env.ANDROID_HOME ?? join(homedir(), 'AppData/Local/Android/Sdk');
  const adb = join(sdk, 'platform-tools', process.platform === 'win32' ? 'adb.exe' : 'adb');
  const adbArgs = ['-s', serial];
  let reversed = false;
  const responses = new Map<string, number>();
  const proxy = createServer();
  let conversationId = '';
  let peerToken = '';
  let peerSocket: ReturnType<typeof io> | undefined;
  let socketBlockedUntil = 0;
  let outages = 0;
  let peerMessages = 0;
  const pollingConnections = new Set<Socket>();
  let rejectLogin = false;
  let rejectedLogins = 0;
  try {
    execFileSync('openssl', ['req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-days', '1',
      '-subj', '/CN=localhost', '-addext', 'subjectAltName=DNS:localhost',
      '-keyout', join(directory, 'key.pem'), '-out', join(directory, 'cert.pem')], { stdio: 'ignore' });
    proxy.setSecureContext({ key: await readFile(join(directory, 'key.pem')), cert: await readFile(join(directory, 'cert.pem')) });
    const base = await host.app.listen({ host: '127.0.0.1', port: 0 });
    proxy.on('request', async (incoming, outgoing) => {
      if (incoming.url === '/__test/peer-typing') {
        try {
          const command = async (event: string, data = {}) => {
            const ack = await peerSocket!.timeout(5_000).emitWithAck(event,
              { requestId: randomUUID(), conversationId, ...data });
            assert.equal(ack.ok, true);
          };
          peerSocket ??= io(new URL('/v1', base).href, { auth: { accessToken: peerToken }, reconnection: false, timeout: 5_000 });
          if (!peerSocket.connected) await new Promise<void>((ready, reject) => {
            peerSocket!.once('connect', ready);
            peerSocket!.once('connect_error', reject);
          });
          await command('conversation.subscribe');
          await command('typing.set', { isTyping: true });
          outgoing.writeHead(204).end();
        } catch {
          outgoing.writeHead(500).end();
        }
        return;
      }
      if (incoming.url === '/__test/peer-media') {
        try {
          const image = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAAC0lEQVR4nGNgAAIAAAUAAXpeqz8AAAAASUVORK5CYII=', 'base64');
          const voice = await readFile(new URL('../messaging/fixtures/voice-100ms.aac', import.meta.url));
          const attachmentIds = [];
          for (const [name, type, bytes] of [['chat-preview.png', 'image/png', image], ['chat-voice.aac', 'audio/aac', voice]] as const) {
            const form = new FormData();
            form.append('purpose', 'CHAT');
            form.append('conversationId', conversationId);
            form.append('file', new Blob([new Uint8Array(bytes)], { type }), name);
            const upload = await fetch(new URL('/api/v1/attachments', base),
              { method: 'POST', headers: { authorization: 'Bearer ' + peerToken }, body: form });
            assert.equal(upload.status, 201);
            attachmentIds.push((await upload.json()).data.id);
          }
          const sent = await host.app.inject({ method: 'POST',
            url: '/api/v1/conversations/' + conversationId + '/messages',
            headers: { authorization: 'Bearer ' + peerToken },
            payload: { type: 'FILE', clientMessageId: randomUUID(), attachmentIds } });
          assert.equal(sent.statusCode, 201);
          outgoing.writeHead(204).end();
        } catch (error) {
          console.error('Failed to seed chat media fixture', error);
          outgoing.writeHead(500).end();
        }
        return;
      }
      if (incoming.url === '/__test/peer-send' || incoming.url === '/__test/socket-outage') {
        const outage = incoming.url.endsWith('socket-outage');
        if (outage) {
          outages++;
          socketBlockedUntil = Date.now() + 5000;
          for (const socket of pollingConnections) socket.destroy();
        }
        const response = await host.app.inject({ method: 'POST',
          url: `/api/v1/conversations/${conversationId}/messages`,
          headers: { authorization: `Bearer ${peerToken}` },
          payload: { type: 'TEXT', text: outage ? 'Peer reconnect message' : 'Peer live message', clientMessageId: randomUUID() } });
        peerMessages++;
        outgoing.writeHead(response.statusCode === 201 ? 204 : 500); outgoing.end(); return;
      }
      if (incoming.url?.startsWith('/socket.io/')) {
        if (!pollingConnections.has(incoming.socket)) {
          pollingConnections.add(incoming.socket);
          incoming.socket.once('close', () => pollingConnections.delete(incoming.socket));
        }
        if (Date.now() < socketBlockedUntil) { outgoing.writeHead(503); outgoing.end(); return; }
      }
      if (incoming.method === 'GET' && incoming.url === '/__test/recover') {
        assert.ok(rejectLogin && rejectedLogins > 0, 'Recovery must follow a failed login');
        rejectLogin = false; outgoing.writeHead(204); outgoing.end(); return;
      }
      if (rejectLogin && incoming.method === 'POST' && incoming.url === '/api/v1/auth/login') {
        rejectedLogins++; incoming.socket.destroy(); return;
      }
      const target = new URL(incoming.url!, base);
      const legacyInbox = target.pathname === '/api/v1/conversations' && incoming.method === 'GET';
      if (legacyInbox) target.searchParams.set('limit', '1');
      const upstream = request(target, { method: incoming.method, headers: incoming.headers }, response => {
        const key = `${incoming.method} ${incoming.url} ${response.statusCode}`;
        responses.set(key, (responses.get(key) ?? 0) + 1);
        if (legacyInbox && response.statusCode === 200) {
          let body = '';
          response.setEncoding('utf8');
          response.on('data', chunk => { body += chunk; });
          response.on('end', () => {
            const envelope = JSON.parse(body);
            for (const row of envelope.data.items) delete row.stranger;
            outgoing.writeHead(200, { 'content-type': 'application/json' }).end(JSON.stringify(envelope));
          });
          return;
        }
        outgoing.writeHead(response.statusCode!, response.headers); response.pipe(outgoing);
      });
      upstream.on('error', () => { outgoing.writeHead(502); outgoing.end(); });
      incoming.on('aborted', () => upstream.destroy()); incoming.pipe(upstream);
    });
    proxy.listen(31443, '127.0.0.1'); await once(proxy, 'listening');
    const existing = execFileSync(adb, [...adbArgs, 'reverse', '--list'], { encoding: 'utf8' });
    if (existing.includes('tcp:31443')) throw new Error('Test reverse port already in use; existing mapping preserved');
    execFileSync(adb, [...adbArgs, 'reverse', 'tcp:31443', 'tcp:31443'], { stdio: 'inherit' }); reversed = true;
    const register = async (email: string, displayName: string) => {
      const response = await host.app.inject({ method: 'POST', url: '/api/v1/auth/register',
        payload: { email, displayName, password: 'Integration-test-only' } });
      assert.equal(response.statusCode, 201);
      return response.json().data;
    };
    const owner = await register('launcher@example.invalid', 'Launcher account');
    const peer = await register('peer@example.invalid', 'Launcher peer');
    const direct = await host.app.inject({ method: 'POST', url: '/api/v1/conversations/direct',
      headers: { authorization: `Bearer ${owner.accessToken}` }, payload: { peerId: peer.user.id } });
    assert.equal(direct.statusCode, 201);
    conversationId = direct.json().data.id; peerToken = peer.accessToken;
    const friend = await register('friend@example.invalid', 'Launcher friend');
    const invitation = await host.app.inject({ method: 'POST', url: '/api/v1/friend-requests',
      headers: { authorization: 'Bearer ' + owner.accessToken }, payload: { targetUserId: friend.user.id } });
    assert.equal(invitation.statusCode, 201);
    const accepted = await host.app.inject({ method: 'PUT', url: '/api/v1/friend-requests/' + invitation.json().data.id,
      headers: { authorization: 'Bearer ' + friend.accessToken }, payload: { action: 'ACCEPT' } });
    assert.equal(accepted.statusCode, 200);
    const cert = (await readFile(join(directory, 'cert.pem'))).toString('base64');
    const args = [':app:assembleDebug', ':app:assembleDebugAndroidTest',
      '-PappApiBaseUrl=https://localhost:31443/api/v1/',
      // Keep the disposable emulator independent of developer Firebase settings.
      '-PappPushProvider=disabled', '-PappFcmApplicationId=', '-PappFcmApiKey=',
      '-PappFcmProjectId=', '-PappFcmSenderId=',
      '--max-workers=2', '--console=plain'];
    const child = process.platform === 'win32'
      ? spawn('cmd.exe', ['/d', '/s', '/c', `gradlew.bat ${args.join(' ')}`], { cwd: resolve('..'), stdio: 'inherit', timeout: 300000 })
      : spawn('bash', ['gradlew', ...args], { cwd: resolve('..'), stdio: 'inherit', timeout: 300000 });
    const [exit] = await once(child, 'exit');
    if (exit !== 0) throw new Error(`Main APK acceptance failed (${exit})`);
    const root = resolve('..');
    const packageName = 'com.example.androidmessageapp';
    const reports = resolve(root, 'app/build/reports/live-main');
    await mkdir(reports, { recursive: true });
    // This harness explicitly requires a disposable emulator; isolate and clean only its app data.
    execFileSync(adb, [...adbArgs, 'install', '-r', resolve(root, 'app/build/outputs/apk/debug/app-debug.apk')], { stdio: 'inherit' });
    execFileSync(adb, [...adbArgs, 'install', '-r', resolve(root, 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk')], { stdio: 'inherit' });
    assert.match(execFileSync(adb, [...adbArgs, 'shell', 'pm', 'clear', packageName], { encoding: 'utf8' }), /Success/);
    const sdkLevel = Number(execFileSync(adb, [...adbArgs, 'shell', 'getprop', 'ro.build.version.sdk'], { encoding: 'utf8' }).trim());
    const signInPermissions = sdkLevel >= 33
      ? ['CAMERA', 'RECORD_AUDIO', 'READ_MEDIA_IMAGES', 'POST_NOTIFICATIONS']
      : ['CAMERA', 'RECORD_AUDIO', 'READ_EXTERNAL_STORAGE'];
    for (const permission of signInPermissions) {
      execFileSync(adb, [...adbArgs, 'shell', 'pm', 'grant', packageName, 'android.permission.' + permission]);
    }
    // Keep the installed package and its encrypted session across host-controlled phases.
    const phase = async (method: string) => {
      const runner = spawn(adb, [...adbArgs, 'shell', 'am', 'instrument', '-w', '-r',
        '-e', 'class', `com.example.androidmessageapp.di.LiveMainApplicationTest#${method}`,
        '-e', 'notAnnotation', 'org.junit.Ignore', '-e', 'sessionTestCertificate', cert,
        '-e', 'peerUsername', peer.user.username,
        `${packageName}.test/androidx.test.runner.AndroidJUnitRunner`], { timeout: 120000 });
      let output = '';
      runner.stdout.on('data', chunk => { output += chunk.toString(); });
      runner.stderr.on('data', chunk => { output += chunk.toString(); });
      const [code] = await once(runner, 'exit');
      await writeFile(join(reports, `${method}.txt`), output);
      assert.equal(code, 0, `Instrumentation process failed: ${method}`);
      assert.match(output, /OK \(1 test\)/, `Expected one passing test: ${method}\n${output}`);
      assert.doesNotMatch(output, /FAILURES|INSTRUMENTATION_FAILED|Process crashed/);
      console.log(`PASS main APK phase: ${method}`);
    };
    try {
      await phase('launcherLoginChatIdentitySettingsAndRelogin');
      for (const name of ['inbox-glass', 'settings-light', 'settings-dark']) {
        execFileSync(adb, [...adbArgs, 'pull', '/sdcard/Android/data/' + packageName + '/files/' + name + '.png',
          resolve(reports, name + '.png')], { stdio: 'ignore' });
      }
      await phase('persistSessionBeforeProcessDeath');
      execFileSync(adb, [...adbArgs, 'shell', 'am', 'force-stop', packageName]);
      const stopped = execFileSync(adb, [...adbArgs, 'shell', `pidof ${packageName} || true`], { encoding: 'utf8' });
      assert.equal(stopped.trim(), '', 'OS process must be gone before restore');
      await new Promise(resolveDelay => setTimeout(resolveDelay, 750));
      const profileCount = responses.get('GET /api/v1/me 200') ?? 0;
      const loginCount = responses.get('POST /api/v1/auth/login 200') ?? 0;
      await phase('restoreSessionAfterProcessDeath');
      assert.equal(responses.get('POST /api/v1/auth/login 200'), loginCount, 'Restore must not log in again');
      assert.ok((responses.get('GET /api/v1/me 200') ?? 0) > profileCount, 'Restored session must reach backend');
      rejectLogin = true;
      await phase('connectionFailureThenRetryLogin');
      assert.ok(rejectedLogins > 0 && !rejectLogin, 'Connection error and explicit recovery must run');
    } finally {
      execFileSync(adb, [...adbArgs, 'shell', 'am', 'force-stop', packageName]);
      execFileSync(adb, [...adbArgs, 'shell', 'pm', 'clear', packageName], { stdio: 'ignore' });
    }
    // A successful Gradle invocation with an empty/misconfigured test filter is not acceptance.
    for (const [key, count] of [
      ['POST /api/v1/auth/login 200', 2], ['GET /api/v1/me 200', 1],
    ] as const) assert.ok((responses.get(key) ?? 0) >= count, `Missing real HTTPS acceptance: ${key}`);
    assert.ok([...responses].some(([key]) => key.startsWith('GET /api/v1/conversations?') && key.endsWith(' 200')));
    assert.ok([...responses].some(([key]) => key.startsWith('POST /api/v1/conversations/') && key.endsWith('/messages 201')));
    for (const path of ['friends', 'users']) {
      assert.ok([...responses.keys()].some(key => key.startsWith(`GET /api/v1/${path}?`) && key.endsWith(' 200')),
        `Missing real HTTPS acceptance: GET /api/v1/${path}`);
    }
    assert.equal(peerMessages, 2); assert.equal(outages, 1);
    assert.ok([...responses].some(([key]) => key.startsWith('GET /socket.io/') && key.endsWith(' 200')));
    console.log('PASS main APK HTTPS: launcher journey/process-death restore/connection failure retry');
  } finally {
    if (reversed) execFileSync(adb, [...adbArgs, 'reverse', '--remove', 'tcp:31443']);
    peerSocket?.close();
    proxy.closeAllConnections();
    if (proxy.listening) await new Promise<void>((done, reject) => proxy.close(error => error ? reject(error) : done()));
    await host.app.close();
    await rm(directory, { recursive: true, force: true });
  }
});
