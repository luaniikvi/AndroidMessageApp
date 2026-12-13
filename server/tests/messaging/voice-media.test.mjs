import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { demoHost, fixture as f } from "./demo-host.mjs";

let h, base;

const adts = (...payloads) =>
  Buffer.concat(
    payloads.map((payload) => {
      const length = 7 + payload.length;
      return Buffer.concat([
        Buffer.from([
          0xff,
          0xf1,
          0x50,
          0x80 | ((length >> 11) & 3),
          (length >> 3) & 0xff,
          ((length & 7) << 5) | ((0x7ff >> 6) & 0x1f),
          (0x7ff & 0x3f) << 2,
        ]),
        payload,
      ]);
    }),
  );

const upload = async (bytes, name, declaredType, purpose, conversationId) => {
  const form = new FormData();
  form.append("file", new Blob([bytes], { type: declaredType }), name);
  form.append("purpose", purpose);
  if (conversationId) form.append("conversationId", conversationId);
  const response = await fetch(base + "/api/v1/attachments", {
    method: "POST",
    headers: { authorization: "Bearer alice" },
    body: form,
  });
  return [response.status, await response.json()];
};

const content = (id, user) =>
  fetch(base + "/api/v1/attachments/" + id + "/content", {
    headers: { authorization: "Bearer " + user },
  });

before(async () => {
  h = await demoHost();
  base = await h.app.listen({ host: "127.0.0.1", port: 0 });
});

after(async () => {
  await h.close();
});

test("ADTS AAC voice upload is sniffed as canonical audio/aac for CHAT", async () => {
  const bytes = readFileSync(new URL("./fixtures/voice-100ms.aac", import.meta.url));
  const [status, body] = await upload(
    bytes,
    "voice.m4a",
    "audio/mp4",
    "CHAT",
    f.conversationId,
  );
  assert.equal(status, 201, JSON.stringify(body));
  assert.equal(body.data.mimeType, "audio/aac");
  assert.equal(body.data.purpose, "CHAT");
  assert.equal(body.data.sizeBytes, bytes.length);

  assert.equal((await content(body.data.id, "bob")).status, 403);
  const sent = await h.app.inject({
    method: "POST",
    url: "/api/v1/conversations/" + f.conversationId + "/messages",
    headers: { authorization: "Bearer alice" },
    payload: {
      type: "FILE",
      clientMessageId: randomUUID(),
      attachmentIds: [body.data.id],
    },
  });
  assert.equal(sent.statusCode, 201, sent.body);
  assert.equal(sent.json().data.attachments[0].mimeType, "audio/aac");

  const read = await content(body.data.id, "bob");
  assert.equal(read.status, 200);
  assert.deepEqual(Buffer.from(await read.arrayBuffer()), bytes);
  assert.equal((await content(body.data.id, "outsider")).status, 403);
});

test("voice acceptance follows content, not declared MIME or file name", async () => {
  const text = Buffer.from("khong phai am thanh");
  const [textStatus, textBody] = await upload(
    text,
    "voice.aac",
    "audio/aac",
    "CHAT",
    f.conversationId,
  );
  assert.equal(textStatus, 201, JSON.stringify(textBody));
  assert.equal(textBody.data.mimeType, "text/plain");

  const bytes = adts(Buffer.alloc(21, 0x33));
  const [sniffedStatus, sniffedBody] = await upload(
    bytes,
    "voice.txt",
    "text/plain",
    "CHAT",
    f.conversationId,
  );
  assert.equal(sniffedStatus, 201, JSON.stringify(sniffedBody));
  assert.equal(sniffedBody.data.mimeType, "audio/aac");

  const [binaryStatus, binaryBody] = await upload(
    Buffer.from([0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07]),
    "voice.aac",
    "audio/aac",
    "CHAT",
    f.conversationId,
  );
  assert.equal(binaryStatus, 415);
  assert.equal(binaryBody.error.code, "UNSUPPORTED_FILE_TYPE");
});

test("audio/aac stays out of avatar purposes and above the 10 MiB limit", async () => {
  const [avatarStatus, avatarBody] = await upload(
    adts(Buffer.alloc(21, 0x44)),
    "voice.aac",
    "audio/aac",
    "AVATAR",
  );
  assert.equal(avatarStatus, 415);
  assert.equal(avatarBody.error.code, "UNSUPPORTED_FILE_TYPE");

  const oversized = Buffer.alloc(10485761, 0x55);
  adts(Buffer.alloc(0)).copy(oversized);
  const [sizeStatus, sizeBody] = await upload(
    oversized,
    "voice.aac",
    "audio/aac",
    "CHAT",
    f.conversationId,
  );
  assert.equal(sizeStatus, 413);
  assert.equal(sizeBody.error.code, "FILE_TOO_LARGE");
  h.app.server.closeAllConnections?.();
});
