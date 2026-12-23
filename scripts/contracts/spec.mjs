const obj = (properties, required = Object.keys(properties)) => ({
    type: "object",
    properties,
    required,
    additionalProperties: false,
  }),
  s = { type: "string" },
  u = { ...s, format: "uuid" },
  d = { ...s, format: "date-time" },
  b = { type: "boolean" },
  i = { type: "integer", minimum: 0 },
  n = { type: "null" },
  nu = (x) => ({ anyOf: [x, n] }),
  arr = (items) => ({ type: "array", items }),
  en = (...xs) => ({ enum: xs }),
  ref = (x) => ({ $ref: "#/components/schemas/" + x });
const purpose = en("CHAT", "AVATAR", "GROUP_AVATAR"),
  ty = en("TEXT", "FILE", "POLL"),
  reaction = obj({ emoji: s, count: i, mine: b }),
  attachment = obj({
    id: u,
    purpose,
    fileName: s,
    mimeType: s,
    sizeBytes: i,
    createdAt: d,
  }),
  cursor = obj({
    conversationId: u,
    userId: u,
    readUpToSeq: i,
    deliveredUpToSeq: i,
    updatedAt: d,
  }),
  message = obj({
    id: u,
    clientMessageId: u,
    conversationId: u,
    senderId: u,
    seq: i,
    type: ty,
    text: nu(s),
    attachments: arr(ref("Attachment")),
    pollId: nu(u),
    replyTo: nu(
      obj({
        messageId: u,
        senderId: u,
        textPreview: nu(s),
        type: ty,
        recalled: b,
      }),
    ),
    forwarded: b,
    recalled: b,
    reactions: arr(reaction),
    pinned: b,
    receiptCounts: obj({ recipientCount: i, deliveredCount: i, readCount: i }),
    createdAt: d,
    revision: i,
  });
// Older messages and ordinary chat messages do not have a call event.
message.properties.groupCall = obj({
  roomId: u, video: b, kind: { ...s, ...en("START", "JOIN", "LEAVE", "VIDEO", "END") }, seconds: i,
}, ["roomId", "video", "kind"]);
const paths = {},
  schemas = {
    Message: message,
    Attachment: attachment,
    ReceiptCursor: cursor,
    Page: obj({ items: arr(ref("Message")), nextCursor: nu(s) }),
    Error: obj({
      error: obj({ code: s, message: s, fields: nu({ type: "object" }) }),
      requestId: s,
    }),
  };
const json = (x) => ({ "application/json": { schema: x } }),
  c = "/conversations/{id}/",
  m = "/messages/{messageId}",
  msg = ref("Message"),
  page = ref("Page"),
  ems = en("like", "heart", "laugh", "surprise", "sad", "angry");
function add(method, path, operationId, body, result, qs = [], status = [200]) {
  const parameters = [...path.matchAll(/{(\w+)}/g)]
    .map(([, name]) => ({
      name,
      in: "path",
      required: true,
      schema: name === "emojiKey" ? ems : u,
    }))
    .concat(
      qs.map((name) => ({
        name,
        in: "query",
        required: name === "q",
        schema:
          name === "limit" ? { type: "integer", minimum: 1, maximum: 100 } : s,
      })),
    );
  (paths[path] ??= {})[method] = {
    operationId,
    parameters,
    ...(body
      ? {
          requestBody: {
            required: true,
            content: body.form
              ? { "multipart/form-data": { schema: body.form } }
              : json(body),
          },
        }
      : {}),
    responses: {
      ...Object.fromEntries(
        status.map((code) => [
          code,
          {
            description: "Success",
            content:
              result === "bytes"
                ? {
                    "application/octet-stream": {
                      schema: { type: "string", format: "binary" },
                    },
                  }
                : json(obj({ data: result, requestId: s })),
          },
        ]),
      ),
      default: {
        description: "Application error",
        content: json(ref("Error")),
      },
    },
  };
}
add(
  "post",
  c + "messages",
  "send",
  {
    oneOf: [
      obj(
        {
          type: en("TEXT"),
          text: { ...s, minLength: 1, maxLength: 4000 },
          clientMessageId: u,
          replyToMessageId: u,
        },
        ["type", "text", "clientMessageId"],
      ),
      obj(
        {
          type: en("FILE"),
          attachmentIds: {
            ...arr(u),
            minItems: 1,
            maxItems: 5,
            uniqueItems: true,
          },
          clientMessageId: u,
          replyToMessageId: u,
          text: nu({ ...s, maxLength: 4000 }),
        },
        ["type", "clientMessageId", "attachmentIds"],
      ),
    ],
  },
  msg,
  [],
  [200, 201],
);
add("get", c + "messages", "history", null, page, ["before", "limit"]);
add("get", c + "messages/search", "search", null, page, [
  "q",
  "cursor",
  "limit",
]);
add("get", m, "get", null, msg);
add("post", m + "/recall", "recall", obj({}), msg);
add(
  "post",
  m + "/forward",
  "forward",
  obj({ targetConversationId: u, clientMessageId: u }),
  msg,
  [],
  [200, 201],
);
for (const [method, prefix] of [
  ["put", "add"],
  ["delete", "remove"],
]) {
  add(
    method,
    m + "/reactions/{emojiKey}",
    prefix + "Reaction",
    method === "put" ? obj({}) : null,
    obj({ messageId: u, reactions: arr(reaction) }),
  );
  add(
    method,
    c + "pins/{messageId}",
    prefix + "Pin",
    method === "put" ? obj({}) : null,
    obj({ messageId: u, pinned: b }),
  );
}
add("get", c + "pins", "pins", null, page, ["cursor", "limit"]);
add(
  "put",
  c + "receipts",
  "receipts",
  { ...obj({ deliveredUpToSeq: i, readUpToSeq: i }, []), minProperties: 1 },
  ref("ReceiptCursor"),
);
add(
  "post",
  "/attachments",
  "upload",
  {
    form: obj(
      { file: { ...s, format: "binary" }, purpose, conversationId: u },
      ["file", "purpose"],
    ),
  },
  ref("Attachment"),
  [],
  [201],
);
add("get", "/attachments/{id}/content", "download", null, "bytes");
add(
  "put",
  "/devices/{installationId}",
  "registerDevice",
  obj({
    platform: en("ANDROID"),
    pushToken: { ...s, minLength: 1, maxLength: 4096 },
    notificationsEnabled: b,
  }),
  obj({ installationId: u, registered: b }),
);
add("delete", "/devices/{installationId}", "unregisterDevice", null, n);
export const api = {
  openapi: "3.1.0",
  info: { title: "Messaging API", version: "1.0.0" },
  servers: [{ url: "/api/v1" }],
  security: [{ bearer: [] }],
  components: {
    securitySchemes: { bearer: { type: "http", scheme: "bearer" } },
    schemas,
  },
  paths,
};
const events = {
  "message.created": obj({ message }),
  "message.recalled": obj({ message }),
  "message.reactionChanged": obj({ messageId: u, revision: i }),
  "message.pinChanged": obj({ messageId: u, revision: i, pinned: b }),
  "receipt.updated": obj({ cursor }),
  "conversation.updated": obj({ conversationId: u }),
  "typing.changed": obj({
    conversationId: u,
    userId: u,
    isTyping: b,
    expiresAt: d,
  }),
  "presence.changed": obj({
    activity: obj({
      userId: u,
      state: en("ONLINE", "OFFLINE", "UNKNOWN"),
      lastSeenAt: nu(d),
    }),
  }),
};
export const eventSchema = JSON.parse(
  JSON.stringify({
    $defs: { Attachment: attachment },
    oneOf: Object.entries(events).map(([type, data]) =>
      obj({
        eventId: u,
        version: { const: 1 },
        type: { const: type },
        occurredAt: d,
        conversationId: nu(u),
        data,
      }),
    ),
  }).replaceAll("#/components/schemas/Attachment", "#/$defs/Attachment"),
);
