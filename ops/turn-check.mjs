/**
 * Verifies a real TURN allocation against coturn using the same credential scheme
 * the server signs (RFC 5766 long-term credential + TURN REST API timestamp user).
 *
 * Usage: node --env-file=ops/.env ops/turn-check.mjs
 * Env: TURN_URLS (defaults to TURN_EXTERNAL_IP on UDP 3478), TURN_SECRET (from ops/.env)
 */
import { createHmac, randomBytes, createHash } from 'node:crypto';
import { createSocket } from 'node:dgram';

const url = process.env.TURN_URLS || `turn:${process.env.TURN_EXTERNAL_IP || '127.0.0.1'}:${process.env.TURN_PORT || 3478}`;
const secret = process.env.TURN_SECRET ?? '';
const [, host, portText] = /^turn:([^:]+):(\d+)/.exec(url) ?? [];
if (!host) throw new Error(`TURN_URLS must look like turn:host:port, got ${url}`);
if (!secret && !(process.env.TURN_USERNAME && process.env.TURN_CREDENTIAL)) {
  throw new Error('TURN_SECRET or server-issued TURN_USERNAME/TURN_CREDENTIAL is required');
}
const port = Number(portText);

const MAGIC = 0x2112a442;
const BIND = 0x0001, ALLOCATE = 0x0003, REFRESH = 0x0004, SEND = 0x0006;
const SUCCESS = 0x0101, ALLOCATE_SUCCESS = 0x0103, ERROR = 0x0111, ALLOCATE_ERROR = 0x0113;
const ATTR_USERNAME = 0x0006, ATTR_MESSAGE_INTEGRITY = 0x0008;
const ATTR_XOR_MAPPED = 0x0020, ATTR_LIFETIME = 0x000d, ATTR_XOR_RELAYED = 0x0016;
const ATTR_REQUESTED_TRANSPORT = 0x0019, ATTR_ERROR_CODE = 0x0009;
const ATTR_REALM = 0x0014, ATTR_NONCE = 0x0015;
const ATTR_FINGERPRINT = 0x8028;
const ERROR_TYPES = [ERROR, ALLOCATE_ERROR];

/** Username is `expiry:label`, credential is base64 HMAC-SHA1(secret, username). */
function credentials() {
  // provider-check passes the server-issued values so the relay validates exactly
  // what an Android client would receive.
  if (process.env.TURN_USERNAME && process.env.TURN_CREDENTIAL) {
    return { username: process.env.TURN_USERNAME, credential: process.env.TURN_CREDENTIAL };
  }
  const username = `${Math.floor(Date.now() / 1000) + 3600}:android`;
  const credential = createHmac('sha1', secret).update(username).digest('base64');
  return { username, credential };
}

function message(type, transaction, attributes = Buffer.alloc(0)) {
  const header = Buffer.alloc(20);
  header.writeUInt16BE(type, 0);
  header.writeUInt16BE(attributes.length, 2);
  header.writeUInt32BE(MAGIC, 4);
  transaction.copy(header, 8);
  return Buffer.concat([header, attributes]);
}

/**
 * TURN MESSAGE-INTEGRITY: HMAC-SHA1 over the message with the length field set to
 * include the attribute, computed before the attribute itself is appended.
 */
function withIntegrity(packet, key) {
  const body = Buffer.from(packet.subarray(20));
  // Pad the attribute area to a 4-byte boundary first, then declare the new length.
  const padLength = (4 - (body.length % 4)) % 4;
  const padded = padLength ? Buffer.concat([body, Buffer.alloc(padLength)]) : body;
  const lengthWithIntegrity = padded.length + 24;
  const header = Buffer.from(packet.subarray(0, 20));
  header.writeUInt16BE(lengthWithIntegrity, 2);
  const digest = createHmac('sha1', key).update(Buffer.concat([header, padded])).digest();
  const attribute = Buffer.alloc(24);
  attribute.writeUInt16BE(ATTR_MESSAGE_INTEGRITY, 0);
  attribute.writeUInt16BE(20, 2);
  digest.copy(attribute, 4);
  return withFingerprint(Buffer.concat([header, padded, attribute]));
}

/**
 * FINGERPRINT is CRC-32 of the message with the length already including the
 * 8-byte attribute, XORed with 0x5354554e. coturn is started with --fingerprint,
 * so it rejects authenticated requests that omit it.
 */
function withFingerprint(packet) {
  const bodyLength = packet.length - 20 + 8;
  const header = Buffer.from(packet.subarray(0, 20));
  header.writeUInt16BE(bodyLength, 2);
  const crc = (crc32(Buffer.concat([header, packet.subarray(20)])) ^ 0x5354554e) >>> 0;
  const attribute = Buffer.alloc(8);
  attribute.writeUInt16BE(ATTR_FINGERPRINT, 0);
  attribute.writeUInt16BE(4, 2);
  attribute.writeUInt32BE(crc, 4);
  return Buffer.concat([header, packet.subarray(20), attribute]);
}

let crcTable;
function crc32(buffer) {
  if (!crcTable) {
    crcTable = new Uint32Array(256);
    for (let index = 0; index < 256; index++) {
      let value = index;
      for (let bit = 0; bit < 8; bit++) value = value & 1 ? 0xedb88320 ^ (value >>> 1) : value >>> 1;
      crcTable[index] = value >>> 0;
    }
  }
  let crc = 0xffffffff;
  for (const byte of buffer) crc = crcTable[(crc ^ byte) & 0xff] ^ (crc >>> 8);
  return (crc ^ 0xffffffff) >>> 0;
}

function attribute(type, value) {
  const pad = (4 - (value.length % 4)) % 4;
  const header = Buffer.alloc(4);
  header.writeUInt16BE(type, 0);
  header.writeUInt16BE(value.length, 2);
  return Buffer.concat([header, value, Buffer.alloc(pad)]);
}

function parse(packet) {
  const type = packet.readUInt16BE(0);
  const length = packet.readUInt16BE(2);
  const found = [];
  let offset = 20;
  while (offset + 4 <= 20 + length) {
    const attrType = packet.readUInt16BE(offset);
    const attrLength = packet.readUInt16BE(offset + 2);
    found.push({ type: attrType, value: packet.subarray(offset + 4, offset + 4 + attrLength) });
    offset += 4 + attrLength + ((4 - (attrLength % 4)) % 4);
  }
  return { type, attributes: found };
}

async function exchange(socket, request, expectTypes, { allowError = false } = {}) {
  await new Promise(resolve => socket.send(request, port, host, resolve));
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('no TURN response within 5s')), 5000);
    socket.once('message', data => {
      clearTimeout(timer);
      const reply = parse(data);
      if (process.env.TURN_DEBUG === '1') {
        console.log(`debug reply type=0x${reply.type.toString(16)} length=${data.readUInt16BE(2)} bytes=${data.length}`);
        for (const a of reply.attributes) console.log(`  attr 0x${a.type.toString(16)} len=${a.value.length}`);
      }
      if (ERROR_TYPES.includes(reply.type)) {
        // A 401 challenge is part of the long-term credential flow, not a failure.
        if (allowError) { resolve(reply); return; }
        const raw = reply.attributes.find(a => a.type === ATTR_ERROR_CODE)?.value;
        const cls = raw ? raw.readUInt8(2) & 0x7 : 0;
        const num = raw ? raw.readUInt8(3) : 0;
        const reason = raw ? raw.subarray(4).toString() : 'unknown';
        reject(new Error(`TURN error ${cls * 100 + num} ${reason}`));
        return;
      }
      if (!expectTypes.includes(reply.type)) reject(new Error(`unexpected TURN reply 0x${reply.type.toString(16)}`));
      else resolve(reply);
    });
    socket.once('error', error => { clearTimeout(timer); reject(error); });
  });
}

const socket = createSocket('udp4');
const { username, credential } = credentials();
try {
  await new Promise(resolve => socket.bind(0, '0.0.0.0', resolve));

  // 1. Unauthenticated BIND proves the relay answers and speaks TURN.
  const bind = await exchange(socket, message(BIND, randomBytes(12)), [SUCCESS]);
  const mapped = bind.attributes.find(a => a.type === ATTR_XOR_MAPPED);
  console.log(`bind ok mapped_port=${mapped ? mapped.value.readUInt16BE(2) ^ (MAGIC >>> 16) : 'n/a'}`);

  // 2. ALLOCATE is challenged first: coturn replies 401 with REALM + NONCE, and the
  //    authenticated retry must echo both while carrying MESSAGE-INTEGRITY.
  const transport = Buffer.alloc(4);
  transport.writeUInt8(17, 0); // UDP
  const base = Buffer.concat([
    attribute(ATTR_REQUESTED_TRANSPORT, transport),
    attribute(ATTR_USERNAME, Buffer.from(username)),
  ]);
  const challenge = await exchange(
    socket,
    message(ALLOCATE, randomBytes(12), attribute(ATTR_REQUESTED_TRANSPORT, transport)),
    [SUCCESS],
    { allowError: true },
  );
  const realm = challenge.attributes.find(a => a.type === ATTR_REALM)?.value.toString() ?? '';
  const nonce = challenge.attributes.find(a => a.type === ATTR_NONCE)?.value ?? Buffer.alloc(0);
  console.log(`challenge ok realm=${realm} nonce=${nonce.length}B`);

  const allocate = withIntegrity(message(ALLOCATE, randomBytes(12), Buffer.concat([
    base,
    attribute(ATTR_REALM, Buffer.from(realm)),
    attribute(ATTR_NONCE, nonce),
  // RFC 5389 long-term credential key: MD5(username ":" realm ":" password). The
  // HMAC key is that digest's raw 16 bytes, not the printable credential.
  ])), createHash('md5').update(`${username}:${realm}:${credential}`).digest());
  if (process.env.TURN_DEBUG === '1') {
    console.log(`debug allocate bytes=${allocate.length} declared=${allocate.readUInt16BE(2)} user=${username}`);
  }
  const allocated = await exchange(socket, allocate, [SUCCESS, ALLOCATE_SUCCESS]);
  const lifetime = allocated.attributes.find(a => a.type === ATTR_LIFETIME);
  const relayed = allocated.attributes.find(a => a.type === ATTR_XOR_RELAYED);
  console.log(`allocate ok lifetime=${lifetime ? lifetime.value.readUInt32BE(0) : 'n/a'}s relayed=${Boolean(relayed)}`);
  console.log('RESULT turn=ok');
} catch (error) {
  console.log(`RESULT turn=failed reason=${String(error.message).slice(0, 80)}`);
  process.exitCode = 1;
} finally {
  socket.close();
}
