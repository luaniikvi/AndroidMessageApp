/**
 * Reset-delivery adapter for `RESET_DELIVERY_MODULE`.
 *
 * `loadResetDelivery()` in `server/src/domain/identity/delivery.ts` imports this
 * module and calls `createResetDelivery()`. Mailjet's SMTP relay is used with Node's
 * built-in `net`/`tls` so the server keeps zero mail dependencies; credentials come
 * from the environment and the reset token is never logged.
 */
import { randomUUID } from 'node:crypto';
import { connect as netConnect } from 'node:net';
import { connect as tlsConnect } from 'node:tls';

const SMTP_HOST = process.env.MAILJET_SMTP_HOST ?? 'in-v3.mailjet.com';
const SMTP_PORT = Number(process.env.MAILJET_SMTP_PORT ?? 587);
const SMTP_USER = process.env.MAILJET_API_KEY ?? '';
const SMTP_PASS = process.env.MAILJET_SECRET_KEY ?? '';
const FROM = process.env.RESET_FROM ?? 'no-reply@luaniikvi.online';
const APP_NAME = process.env.RESET_APP_NAME ?? 'AndroidMessageApp';
const RESET_URL_BASE = process.env.RESET_URL_BASE ?? 'https://luaniikvi.online/reset';

/** Attaches a reply reader to one socket; returns `next()` for the next complete reply. */
function attachReader(socket) {
  let buffer = '';
  const waiters = [];
  const pump = () => {
    for (;;) {
      // A reply is one or more lines: continuations use "250-" and the last uses "250 ".
      const end = /^\d{3} [^\n]*\r?\n/m.exec(buffer);
      if (!end) return;
      const block = buffer.slice(0, end.index + end[0].length);
      buffer = buffer.slice(end.index + end[0].length);
      // Keep the code first so callers can assert startsWith('250').
      waiters.shift()?.(block.replace(/\r?\n$/, '').replace(/\r?\n/g, ' '));
    }
  };
  socket.setEncoding('utf8');
  socket.on('data', chunk => { buffer += chunk; pump(); });
  return () => new Promise(resolve => { waiters.push(resolve); pump(); });
}

/** Sends one command and asserts the reply code. Swaps the live socket on STARTTLS. */
function makeChannel(initial) {
  const state = { socket: initial, read: attachReader(initial) };
  // `label` names the step for errors: command lines can carry credentials, so they
  // must never appear in a thrown message or a log.
  const send = (line, expected, label) => new Promise((resolve, reject) => {
    const pending = state.read();
    state.socket.write(`${line}\r\n`);
    pending.then(text => {
      if (!text.startsWith(expected)) reject(new Error(`SMTP rejected ${label}`));
      else resolve(text);
    }, reject);
  });
  const upgrade = () => new Promise((resolve, reject) => {
    const secured = tlsConnect({ socket: state.socket, servername: SMTP_HOST });
    state.socket.removeAllListeners('data');
    secured.once('error', reject);
    secured.once('secureConnect', () => {
      state.socket = secured;
      state.read = attachReader(secured);
      resolve();
    });
  });
  return { send, upgrade, read: () => state.read(), get socket() { return state.socket; } };
}

async function smtpSend({ to, subject, text }) {
  if (!SMTP_USER || !SMTP_PASS) throw new Error('Mailjet credentials are not configured');
  const initial = SMTP_PORT === 465
    ? tlsConnect({ host: SMTP_HOST, port: SMTP_PORT, servername: SMTP_HOST })
    : netConnect({ host: SMTP_HOST, port: SMTP_PORT });
  const channel = makeChannel(initial);
  try {
    await new Promise((resolve, reject) => {
      initial.once('error', reject);
      initial.once(SMTP_PORT === 465 ? 'secureConnect' : 'connect', resolve);
    });
    // The server greeting arrives unsolicited, so consume it before the dialogue.
    await channel.read();
    await channel.send('EHLO luaniikvi.online', '250', 'EHLO');
    if (SMTP_PORT !== 465) {
      await channel.send('STARTTLS', '220', 'STARTTLS');
      await channel.upgrade();
      await channel.send('EHLO luaniikvi.online', '250', 'EHLO after TLS');
    }
    await channel.send('AUTH LOGIN', '334', 'AUTH');
    await channel.send(Buffer.from(SMTP_USER).toString('base64'), '334', 'username');
    await channel.send(Buffer.from(SMTP_PASS).toString('base64'), '235', 'password');
    await channel.send(`MAIL FROM:<${FROM}>`, '250', 'MAIL FROM');
    await channel.send(`RCPT TO:<${to}>`, '250', 'RCPT TO');
    await channel.send('DATA', '354', 'DATA');
    const body = [
      `From: ${APP_NAME} <${FROM}>`,
      `To: <${to}>`,
      `Subject: ${subject}`,
      `Date: ${new Date().toUTCString()}`,
      `Message-ID: <${randomUUID()}@luaniikvi.online>`,
      'MIME-Version: 1.0',
      'Content-Type: text/plain; charset=utf-8',
      '',
      text,
    ].join('\r\n').replace(/\r\n\./g, '\r\n..');
    await channel.send(`${body}\r\n.`, '250', 'message body');
    await channel.send('QUIT', '221', 'QUIT');
  } finally {
    channel.socket.destroy();
  }
}

export async function createResetDelivery() {
  return {
    async send({ email, token, expiresAt }) {
      const link = `${RESET_URL_BASE}?token=${encodeURIComponent(token)}`;
      const minutes = Math.max(1, Math.round((Date.parse(expiresAt) - Date.now()) / 60000));
      await smtpSend({
        to: email,
        subject: `${APP_NAME}: đặt lại mật khẩu`,
        text: [
          `Mã đặt lại mật khẩu của bạn: ${token}`,
          '',
          `Liên kết (nếu mở bằng trình duyệt): ${link}`,
          `Mã hết hạn sau ${minutes} phút. Nếu bạn không yêu cầu, hãy bỏ qua email này.`,
        ].join('\n'),
      });
    },
  };
}

