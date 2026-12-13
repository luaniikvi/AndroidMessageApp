import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawn, spawnSync } from 'node:child_process';
import { once, EventEmitter } from 'node:events';
import { cp, mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { randomUUID } from 'node:crypto';
import { createServer } from 'node:net';
import { io, type Socket } from 'socket.io-client';
import { withTestDatabase } from '../domain/database-host.js';
import { discoverMigrations, migrate } from '../../src/foundation/migrations.js';

function socketEvent(socket: Socket, name: string) {
  const emitter = new EventEmitter();
  const handler = (...args: unknown[]) => emitter.emit('event', ...args);
  socket.once(name, handler);
  return once(emitter, 'event', { signal: AbortSignal.timeout(5000) })
    .finally(() => socket.off(name, handler));
}

test('production runtime artifact supports auth, messaging and Socket.IO outside source checkout', { timeout: 180000 }, async () => {
  await withTestDatabase(async db => {
    await migrate(db.pool, await discoverMigrations(resolve('migrations')));
    const staging = await mkdtemp(join(tmpdir(), 'message-runtime-'));
    let child: ReturnType<typeof spawn> | undefined;
    const sockets: ReturnType<typeof io>[] = [];
    try {
      // Only the intended runtime layout, no source tree, dev dependencies or parent node_modules.
      for (const name of ['dist/server/src', 'dist/contracts', 'package.json', 'package-lock.json']) {
        await cp(resolve(name), join(staging, name), { recursive: true });
      }
      for (const prefix of [staging, join(staging, 'dist/server/src/messaging')]) {
        const npm = process.platform === 'win32' ? 'npm.cmd' : 'npm';
        const install = spawnSync(npm, ['ci', '--omit=dev', '--no-audit', '--no-fund'], {
          cwd: prefix, shell: process.platform === 'win32', encoding: 'utf8', timeout: 90000,
        });
        assert.equal(install.status, 0, 'production dependency installation must succeed');
      }
      const reservation = createServer();
      reservation.listen(0, '127.0.0.1');
      await once(reservation, 'listening');
      const port = (reservation.address() as { port: number }).port;
      await new Promise<void>(resolve => reservation.close(() => resolve()));
      child = spawn(process.execPath, ['--input-type=module', '--eval', `
        await import('./dist/server/src/bootstrap/main.js');
        if (process.exitCode) process.exit(process.exitCode);
        // Windows terminates children for child.kill(); emit the Node signal handler instead.
        process.on('message', () => { process.emit('SIGTERM'); process.disconnect(); });
        process.send({ url: 'http://127.0.0.1:' + process.env.PORT });
      `], { cwd: staging, env: { ...process.env, NODE_ENV: 'production',
        HOST: '127.0.0.1', PORT: String(port),
        DATABASE_URL: db.pool.options.connectionString,
        ACCESS_TOKEN_SECRET: 'artifact-test-only-secret-32-bytes-minimum' },
        stdio: ['ignore', 'ignore', 'pipe', 'ipc'] });
      const [message] = await Promise.race([
        once(child, 'message', { signal: AbortSignal.timeout(15000) }),
        once(child, 'exit').then(([code]) => { throw new Error(`Runtime exited before listening (${code})`); }),
      ]);
      const base = (message as { url: string }).url;
      async function request(path: string, body: object, token?: string, status = 200) {
        const response = await fetch(base + '/api/v1' + path, { method: 'POST',
          headers: { 'content-type': 'application/json', ...(token ? { authorization: 'Bearer ' + token } : {}) },
          body: JSON.stringify(body) });
        assert.equal(response.status, status, path);
        return (await response.json()).data;
      }
      const register = (name: string) => request('/auth/register', {
        email: name + '@example.invalid', password: 'Artifact-test-password', displayName: name,
      }, undefined, 201);
      const a = await register('artifact-alice'), b = await register('artifact-bob');
      const socket = io(base + '/v1', { auth: { accessToken: b.accessToken }, reconnection: false });
      sockets.push(socket);
      await socketEvent(socket, 'connect');
      const conversation = await request('/conversations/direct', { peerId: b.user.id }, a.accessToken, 201);
      const denied = await fetch(base + `/api/v1/conversations/${conversation.id}/messages`);
      assert.equal(denied.status, 401, 'packaged messaging must enforce authentication');
      const ack = await socket.timeout(5000).emitWithAck('conversation.subscribe', {
        requestId: randomUUID(), conversationId: conversation.id,
      });
      assert.equal(ack.ok, true);
      const incoming = socketEvent(socket, 'message.created');
      const sent = await request(`/conversations/${conversation.id}/messages`, {
        type: 'TEXT', text: 'packaged runtime', clientMessageId: randomUUID(),
      }, a.accessToken, 201);
      assert.equal((await incoming)[0].data.message.id, sent.id);
      const read = await fetch(base + `/api/v1/conversations/${conversation.id}/messages`, {
        headers: { authorization: 'Bearer ' + b.accessToken },
      });
      assert.equal(read.status, 200);
      assert.equal((await read.json()).data.items[0].id, sent.id);
      const exited = once(child, 'exit', { signal: AbortSignal.timeout(10000) });
      child.send('close');
      assert.equal((await exited)[0], 0, 'runtime must close sockets and database pool');
    } finally {
      for (const socket of sockets) socket.disconnect();
      if (child && child.exitCode === null) {
        const exited = once(child, 'exit');
        child.kill();
        await exited;
      }
      await rm(staging, { recursive: true, force: true });
    }
  });
});
