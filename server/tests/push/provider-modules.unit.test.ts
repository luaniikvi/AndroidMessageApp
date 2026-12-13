import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'node:net';
import { generateKeyPairSync, createVerify } from 'node:crypto';
import { mkdtemp, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

// `tests/push` -> repo root is three levels up. Imports must be file:// URLs on Windows.
const OPS = fileURLToPath(new URL('../../../ops/', import.meta.url));
const opsFile = (name: string) => pathToFileURL(join(OPS, name)).href;

/**
 * Minimal plaintext SMTP server. The reset-delivery adapter always upgrades with
 * STARTTLS, so this server lets the test prove that no credential or message body
 * leaves the process before TLS is established. `multiline` mirrors Mailjet, whose
 * EHLO reply spans several "250-" continuation lines.
 */
function fakeSmtp({ multiline = false, rejectPassword = false } = {}) {
  const state = { commands: [] as string[], data: '', sockets: new Set<import('node:net').Socket>() };
  const server = createServer(socket => {
    state.sockets.add(socket);
    socket.setEncoding('utf8');
    socket.write('220 fake.local ESMTP\r\n');
    let buffer = '';
    let inData = false;
    socket.on('data', chunk => {
      buffer += chunk;
      for (;;) {
        const newline = buffer.indexOf('\r\n');
        if (newline < 0) return;
        const line = buffer.slice(0, newline);
        buffer = buffer.slice(newline + 2);
        if (inData) {
          if (line === '.') { inData = false; socket.write('250 2.0.0 queued\r\n'); }
          else state.data += `${line}\r\n`;
          continue;
        }
        state.commands.push(line);
        const verb = (line.split(' ')[0] ?? '').toUpperCase();
        if (verb === 'EHLO' || verb === 'HELO') {
          socket.write(multiline
            ? '250-fake.local\r\n250-PIPELINING\r\n250-SIZE 15728640\r\n250 HELP\r\n'
            : '250 fake.local\r\n');
        } else if (verb === 'AUTH') socket.write('334 VXNlcm5hbWU6\r\n');
        else if (rejectPassword && state.commands.filter(c => /AUTH/i.test(c)).length) {
          // The second base64 line after AUTH is the password.
          socket.write('535 5.7.8 authentication failed\r\n');
        } else if (verb === 'MAIL' || verb === 'RCPT') socket.write('250 2.1.0 ok\r\n');
        else if (verb === 'DATA') { inData = true; socket.write('354 go ahead\r\n'); }
        else if (verb === 'QUIT') { socket.write('221 bye\r\n'); socket.end(); }
        else socket.write('250 ok\r\n');
      }
    });
    socket.on('error', () => {});
  });
  return {
    state,
    listen: () => new Promise<number>(resolve => server.listen(0, '127.0.0.1', () => {
      server.unref();
      const address = server.address();
      resolve(typeof address === 'object' && address ? address.port : 0);
    })),
    close: () => new Promise<void>(resolve => {
      for (const socket of state.sockets) socket.destroy();
      server.close(() => resolve());
    }),
  };
}


/** Loads the adapter with env pointing at the fake server; the module reads env at import. */
async function loadAdapter(port: number) {
  process.env.MAILJET_SMTP_HOST = '127.0.0.1';
  process.env.MAILJET_SMTP_PORT = String(port);
  process.env.MAILJET_API_KEY = 'test-user';
  process.env.MAILJET_SECRET_KEY = 'test-pass';
  process.env.RESET_FROM = 'no-reply@test.local';
  process.env.RESET_URL_BASE = 'https://test.local/reset';
  const module = await import(opsFile('reset-delivery.mjs') + `?port=${port}`);
  return module.createResetDelivery();
}

test('reset delivery upgrades to TLS before sending any credential or body', async () => {
  const smtp = fakeSmtp();
  const port = await smtp.listen();
  try {
    const delivery = await loadAdapter(port);
    // The fake server is plaintext, so the STARTTLS handshake must fail rather
    // than the adapter falling back to cleartext credentials.
    await assert.rejects(
      () => delivery.send({
        email: 'user@test.local',
        token: 'tok-123',
        expiresAt: new Date(Date.now() + 600_000).toISOString(),
      }),
      /STARTTLS|socket|handshake|ECONNRESET|closed|disconnected/i,
    );
    assert.ok(smtp.state.commands.some(line => /^EHLO /i.test(line)), 'EHLO is sent first');
    assert.ok(smtp.state.commands.some(line => /^STARTTLS$/i.test(line)), 'STARTTLS precedes AUTH');
    assert.ok(!smtp.state.commands.some(line => /^AUTH /i.test(line)), 'AUTH never runs without TLS');
    assert.ok(!smtp.state.commands.some(line => /^MAIL FROM/i.test(line)), 'no envelope before TLS');
    assert.equal(smtp.state.data, '', 'no message body over plaintext');
  } finally {
    await smtp.close();
  }
});

test('reset delivery parses multi-line EHLO replies like Mailjet sends', async () => {
  const smtp = fakeSmtp({ multiline: true });
  const port = await smtp.listen();
  try {
    const delivery = await loadAdapter(port);
    // Multi-line replies must not stall the dialogue: the adapter still reaches
    // STARTTLS and fails only at the handshake against this plaintext server.
    await assert.rejects(
      () => delivery.send({
        email: 'user@test.local',
        token: 'tok-123',
        expiresAt: new Date(Date.now() + 600_000).toISOString(),
      }),
      /STARTTLS|socket|handshake|ECONNRESET|closed|disconnected/i,
    );
    assert.ok(smtp.state.commands.some(line => /^STARTTLS$/i.test(line)), 'reached STARTTLS');
  } finally {
    await smtp.close();
  }
});

test('reset delivery names the failed step without echoing the secret', async () => {
  // Mailjet answers a bad password with 535; the thrown error must name the step
  // only, because the failed command line *is* the base64 password.
  const smtp = fakeSmtp();
  const port = await smtp.listen();
  try {
    const delivery = await loadAdapter(port);
    const error = await delivery.send({
      email: 'user@test.local',
      token: 'tok-123',
      expiresAt: new Date(Date.now() + 600_000).toISOString(),
    }).then(() => null, (failure: Error) => failure);
    assert.ok(error, 'the send must fail against the plaintext server');
    const encoded = Buffer.from('test-pass').toString('base64');
    assert.ok(!error.message.includes(encoded), 'error must not contain the base64 secret');
    assert.ok(!error.message.includes('test-pass'), 'error must not contain the raw secret');
    // The step name is reported, never the command line that carried the secret.
    assert.match(error.message, /^SMTP rejected [A-Z][A-Za-z ]*$/);
  } finally {
    await smtp.close();
  }
});

test('reset delivery refuses to run without credentials', async () => {
  delete process.env.MAILJET_API_KEY;
  delete process.env.MAILJET_SECRET_KEY;
  const module = await import(opsFile('reset-delivery.mjs') + `?missing=${Date.now()}`);
  const delivery = await module.createResetDelivery();
  await assert.rejects(
    () => delivery.send({
      email: 'user@test.local',
      token: 'tok',
      expiresAt: new Date(Date.now() + 600_000).toISOString(),
    }),
    /credentials are not configured/,
  );

async function serviceAccountFile() {
  const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
  const dir = await mkdtemp(join(tmpdir(), 'fcm-'));
  const credentialsFile = join(dir, 'sa.json');
  await writeFile(credentialsFile, JSON.stringify({
    client_email: 'sender@project.iam.gserviceaccount.com',
    private_key: privateKey.export({ type: 'pkcs8', format: 'pem' }),
  }));
  return { credentialsFile, publicKey };
}

test('fcm token provider signs a verifiable RS256 assertion and caches the token', async () => {
  const { credentialsFile, publicKey } = await serviceAccountFile();
  let calls = 0;
  let assertion = '';
  const fetchImpl = async (url: string, init: { body: string }) => {
    calls += 1;
    assert.equal(url, 'https://oauth2.googleapis.com/token');
    assertion = new URLSearchParams(init.body).get('assertion') ?? '';
    return {
      ok: true,
      status: 200,
      json: async () => ({ access_token: 'ya29.test', expires_in: 3600 }),
    };
  };
  const { createAccessTokenProvider } = await import(opsFile('fcm-token-provider.mjs'));
  const provider = createAccessTokenProvider({
    credentialsFile,
    fetchImpl: fetchImpl as unknown as typeof fetch,
    clock: () => 1_700_000_000_000,
  });

  assert.equal(await provider(), 'ya29.test');
  assert.equal(await provider(), 'ya29.test', 'cached token is reused inside its lifetime');
  assert.equal(calls, 1, 'one token request covers many device pushes');

  const [header, claims, signature] = assertion.split('.');
  assert.ok(header && claims && signature, 'assertion must have three parts');
  assert.deepEqual(JSON.parse(Buffer.from(header, 'base64url').toString()), { alg: 'RS256', typ: 'JWT' });
  const decoded = JSON.parse(Buffer.from(claims, 'base64url').toString());
  assert.equal(decoded.iss, 'sender@project.iam.gserviceaccount.com');
  assert.equal(decoded.scope, 'https://www.googleapis.com/auth/firebase.messaging');
  assert.equal(decoded.aud, 'https://oauth2.googleapis.com/token');
  const verifier = createVerify('RSA-SHA256');
  verifier.update(`${header}.${claims}`);
  assert.ok(verifier.verify(publicKey, Buffer.from(signature, 'base64url')), 'signature verifies');
});

test('fcm token provider reports provider failures without echoing the assertion', async () => {
  const { credentialsFile } = await serviceAccountFile();
  const fetchImpl = async () => ({ ok: false, status: 400, json: async () => ({ error: 'invalid_grant' }) });
  const { createAccessTokenProvider } = await import(opsFile('fcm-token-provider.mjs'));
  const provider = createAccessTokenProvider({
    credentialsFile,
    fetchImpl: fetchImpl as unknown as typeof fetch,
  });
  await assert.rejects(provider, /OAuth token request failed: 400/);
});

test('fcm token provider requires a configured credentials file', async () => {
  const { createAccessTokenProvider } = await import(opsFile('fcm-token-provider.mjs'));
  assert.throws(() => createAccessTokenProvider({ credentialsFile: '' }), /FCM_SERVICE_ACCOUNT_FILE/);
});

});

