import { test } from 'node:test';
import assert from 'node:assert/strict';
import { execFile, spawnSync } from 'node:child_process';
import { promisify } from 'node:util';
import { randomUUID } from 'node:crypto';
import { setTimeout as delay } from 'node:timers/promises';
import { resolve } from 'node:path';
import { io } from 'socket.io-client';
import { withTestDatabase } from '../domain/database-host.js';
import { discoverMigrations, migrate } from '../../src/foundation/migrations.js';

function docker(...args: string[]) {
  const result = spawnSync('docker', args, { encoding: 'utf8', timeout: 30000 });
  // Arguments can include DB credentials; never include them or stderr in assertion errors.
  assert.equal(result.status, 0, `Docker ${args[0]} must succeed`);
  return result.stdout.trim();
}

test('Docker default CMD serves integrated auth/messages/socket and exits cleanly on SIGTERM',
  { timeout: 90000 }, async () => {
    await withTestDatabase(async db => {
      await migrate(db.pool, await discoverMigrations(resolve('migrations')));
      const name = 'message-runtime-test-' + randomUUID();
      const database = new URL(db.pool.options.connectionString!);
      assert.ok(['127.0.0.1', 'localhost'].includes(database.hostname), 'Docker smoke expects local test PostgreSQL');
      database.hostname = 'host.docker.internal';
      let socket: ReturnType<typeof io> | undefined;
      try {
        docker('run', '-d', '--name', name, '--add-host', 'host.docker.internal:host-gateway',
          '-p', '127.0.0.1::3101', '-e', 'DATABASE_URL=' + database.href,
          '-e', 'ACCESS_TOKEN_SECRET=docker-test-only-secret-at-least-32-bytes',
          process.env.RUNTIME_DOCKER_IMAGE ?? 'android-message-runtime:test');
        const binding = docker('port', name, '3101/tcp');
        assert.match(binding, /^127\.0\.0\.1:\d+$/);
        const base = 'http://' + binding;
        const deadline = Date.now() + 15000;
        while (true) {
          try {
            if ((await fetch(base + '/ready', { signal: AbortSignal.timeout(1000) })).ok) break;
          } catch { /* Wait only for this new container. */ }
          assert.ok(Date.now() < deadline, 'default CMD must become ready');
          await delay(100);
        }
        async function post(path: string, body: object, token?: string, status = 200) {
          const response = await fetch(base + '/api/v1' + path, { method: 'POST',
            headers: { 'content-type': 'application/json', ...(token ? { authorization: 'Bearer ' + token } : {}) },
            body: JSON.stringify(body) });
          assert.equal(response.status, status, path);
          return (await response.json()).data;
        }
        const register = (name: string) => post('/auth/register', {
          email: name + '@example.invalid', displayName: name, password: 'Docker-test-password',
        }, undefined, 201);
        const a = await register('docker-alice'), b = await register('docker-bob');
        socket = io(base + '/v1', { auth: { accessToken: b.accessToken }, reconnection: false });
        const event = (name: string) => new Promise<{ data: { message: { id: string } } }>((resolve, reject) => {
          const timer = setTimeout(() => reject(new Error('Socket timeout')), 5000);
          socket!.once(name, data => { clearTimeout(timer); resolve(data); });
        });
        await event('connect');
        const c = await post('/conversations/direct', { peerId: b.user.id }, a.accessToken, 201);
        assert.equal((await fetch(base + `/api/v1/conversations/${c.id}/messages`)).status, 401);
        assert.equal((await socket.timeout(5000).emitWithAck('conversation.subscribe', {
          requestId: randomUUID(), conversationId: c.id,
        })).ok, true);
        const incoming = event('message.created');
        const sent = await post(`/conversations/${c.id}/messages`, {
          type: 'TEXT', text: 'Docker default CMD', clientMessageId: randomUUID(),
        }, a.accessToken, 201);
        assert.equal((await incoming).data.message.id, sent.id);
        // Keep the socket connected: shutdown must close Socket.IO as well as HTTP/PG.
        // Keep this client's event loop free to answer the WebSocket close handshake.
        await promisify(execFile)('docker', ['stop', '--time', '10', name], { timeout: 20000 });
        const exit = docker('inspect', '--format', '{{.State.ExitCode}}', name);
        if (exit !== '0') {
          // Report fixed lifecycle messages only; never echo connection strings or request data.
          const logs = docker('logs', name);
          console.error(logs.split('\n').flatMap(line => {
            try {
              const { msg } = JSON.parse(line);
              return typeof msg === 'string' && msg.startsWith('Server shutdown') ? [msg] : [];
            } catch { return []; }
          }).join('\n'));
        }
        assert.equal(exit, '0');
      } finally {
        socket?.disconnect();
        docker('rm', '-f', name);
      }
    });
  });
