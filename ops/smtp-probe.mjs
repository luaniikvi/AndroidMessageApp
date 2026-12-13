/**
 * Probes Mailjet SMTP auth without printing secrets. Reports reply codes only.
 *
 * Usage: node ops/smtp-probe.cjs [--send to@example.com]
 * Reads MAILJET_API_KEY / MAILJET_SECRET_KEY (or --user/--pass) from the environment.
 */
import { connect as netConnect } from 'node:net';
import { connect as tlsConnect } from 'node:tls';

const args = process.argv.slice(2);
const flag = name => { const i = args.indexOf(name); return i >= 0 ? args[i + 1] : undefined; };
const host = process.env.MAILJET_SMTP_HOST ?? 'in-v3.mailjet.com';
const port = Number(process.env.MAILJET_SMTP_PORT ?? 587);
const user = flag('--user') ?? process.env.MAILJET_API_KEY ?? '';
const pass = flag('--pass') ?? process.env.MAILJET_SECRET_KEY ?? '';
const sendTo = flag('--send');

let buffer = '';
const replies = [];
const waiters = [];

function pump() {
  for (;;) {
    // A reply is one or more lines; continuation lines use "250-" and the last uses "250 ".
    const end = /^\d{3} [^\n]*\r?\n/m.exec(buffer);
    if (!end) return;
    const block = buffer.slice(0, end.index + end[0].length);
    buffer = buffer.slice(end.index + end[0].length);
    const code = block.slice(0, 3);
    const lines = block.split(/\r?\n/).filter(Boolean).map(line => line.slice(4));
    // Keep the code as the first token so callers can assert `startsWith('250')`.
    const payload = [code, ...lines].join(' ');
    const waiter = waiters.shift();
    if (waiter) waiter(payload);
    else replies.push(payload);
  }
}

function attach(socket) {
  buffer = '';
  socket.setEncoding('utf8');
  socket.on('data', chunk => { buffer += chunk; pump(); });
}

/** Resolves with the next reply, replaying any that arrived before we asked. */
const next = () => (replies.length ? Promise.resolve(replies.shift()) : new Promise(r => waiters.push(r)));

async function run() {
  const socket = netConnect({ host, port });
  attach(socket);
  await new Promise((res, rej) => { socket.once('error', rej); socket.once('connect', res); });
  const greeting = await next();
  console.log('connect', greeting.slice(0, 60));

  const step = async (label, line, expect) => {
    const p = next();
    socket.write(line + '\r\n');
    const text = await p;
    console.log(label, text.slice(0, 60));
    if (!text.startsWith(expect)) throw new Error(label + ' failed');
    return text;
  };

  await step('ehlo', 'EHLO luaniikvi.online', '250');
  await step('starttls', 'STARTTLS', '220');

  const secure = tlsConnect({ socket, servername: host });
  await new Promise((res, rej) => { secure.once('error', rej); secure.once('secureConnect', res); });
  socket.removeAllListeners('data');
  attach(secure);
  console.log('tls', 'established');

  const sec = async (label, line, expect) => {
    const p = next();
    secure.write(line + '\r\n');
    const text = await p;
    console.log(label, text.slice(0, 60));
    if (!text.startsWith(expect)) throw new Error(label + ' failed');
    return text;
  };

  await sec('ehlo2', 'EHLO luaniikvi.online', '250');
  await sec('auth', 'AUTH LOGIN', '334');
  await sec('user', Buffer.from(user).toString('base64'), '334');
  await sec('pass', Buffer.from(pass).toString('base64'), '235');

  if (sendTo) {
    await sec('from', 'MAIL FROM:<no-reply@luaniikvi.online>', '250');
    await sec('rcpt', 'RCPT TO:<' + sendTo + '>', '250');
    await sec('data', 'DATA', '354');
    const body = [
      'From: AndroidMessageApp <no-reply@luaniikvi.online>',
      'To: <' + sendTo + '>',
      'Subject: AndroidMessageApp SMTP probe',
      'Date: ' + new Date().toUTCString(),
      'MIME-Version: 1.0',
      'Content-Type: text/plain; charset=utf-8',
      '',
      'Probe from ops/smtp-probe.cjs. No reset token included.',
    ].join('\r\n');
    await sec('body', body + '\r\n.', '250');
    await sec('quit', 'QUIT', '221');
  } else {
    await sec('quit', 'QUIT', '221');
  }
  console.log('RESULT auth=ok sent=' + Boolean(sendTo));
}

run().then(() => process.exit(0), error => {
  console.log('RESULT auth=failed reason=' + String(error.message).slice(0, 80));
  process.exit(1);
});
