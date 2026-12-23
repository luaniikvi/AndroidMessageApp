import Fastify from "fastify";
import multipart from "@fastify/multipart";
import { Server } from "socket.io";

import { readFileSync } from "node:fs";
import { transactionRunner, check, uuid, fault } from "./db.mjs";
import { messages } from "./messages.mjs";
import { media } from "./media.mjs";
import { gateway } from "../realtime/gateway.mjs";
import { pushService, createPushOutboxWorker } from "../push/delivery.mjs";
export const api = JSON.parse(
  readFileSync(
    new URL("../../../contracts/messaging/openapi.json", import.meta.url),
  ),
);
export async function createMessagingHost(
  deps,
  app = Fastify({ ajv: { customOptions: { removeAdditional: false } } }),
  { integrated = false } = {},
) {
  const tx = transactionRunner(deps.db),
    io = new Server(app.server, { maxHttpBufferSize: 100000 });
  const gw = gateway(io, deps),
    push = pushService({ ...deps, tx }),
    pushWorker = createPushOutboxWorker(push),
    msg = messages({ ...deps, emit: gw.emit, push: push.enqueue }),
    files = media(deps.access);
  const run = (t, fn) => (t ? fn(t) : tx(fn));
  const assertActor =
    typeof deps.assertActor === "function"
      ? deps.assertActor
      : async (_t, actor) => {
          if (!(await deps.sessionLive(actor))) fault("AUTH_REQUIRED", 401);
        };

  const ports = {
    ChatSummaryPort: {
      getMany: (u, ids, t) => run(t, (t) => msg.summaries(t, u, ids)),
    },
    MessageCommands: {
      async announceGroupCall(t, user, conversation, clientMessageId, groupCall) {
        const mode = groupCall.video ? "video" : "thoại";
        const seconds = groupCall.seconds ?? 0;
        const text = {
          START: `📞 Cuộc gọi ${mode} nhóm`,
          JOIN: "Đã tham gia cuộc gọi",
          LEAVE: "Đã rời cuộc gọi",
          VIDEO: "Đã bắt đầu chia sẻ video",
          END: `Cuộc gọi ${mode} nhóm đã kết thúc · ${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, "0")}`,
        }[groupCall.kind];
        const result = await msg.create(t, user, conversation, {
          type: "TEXT", clientMessageId, text,
        }, { groupCall, silent: !["START","END"].includes(groupCall.kind),
          groupMode: groupCall.kind === "END" ? {ended:groupCall.roomId} : groupCall.video ? "VIDEO" : "AUDIO" });
        return result.data.id;
      },
      createPollAnnouncement: async (
        t,
        { actorId, conversationId, pollId, clientMessageId },
      ) =>
        (
          await msg.create(
            t,
            actorId,
            conversationId,
            { type: "POLL", clientMessageId },
            { poll: pollId },
          )
        ).data,
    },
    AttachmentPort: {
      assertAssignable: (u, id, p, c, t) =>
        run(t, (t) => files.assign(t, u, id, p, c)),
    },
    PresencePort: { getVisibleActivity: gw.getVisibleActivity },
    EventPublisher: gw,
    CallPush: push.call,
  };
  await app.register(
    async (apiApp) => {
      await apiApp.register(multipart, {
        limits: { fileSize: 10485760, files: 1, fields: 2, parts: 3 },
      });
      apiApp.setErrorHandler((e, r, reply) => {
        const status = e.status ?? (e.validation ? 422 : (e.statusCode ?? 500));
        const code = e.status
          ? e.code
          : e.validation
            ? "VALIDATION_ERROR"
            : status === 413
              ? "FILE_TOO_LARGE"
              : status === 429
                ? "RATE_LIMITED"
                : status >= 500
                  ? "INTERNAL_ERROR"
                  : "INVALID_REQUEST";
        if (status >= 500) r.log.error({ code: "MESSAGING_REQUEST_FAILED" }, "Messaging request failed");
        return reply
          .code(status)
          .send({
            error: { code, message: code, fields: null },
            requestId: r.id,
          });
      });
      apiApp.addHook("onRequest", async (r) => {
        const match = /^Bearer (\S+)$/i.exec(r.headers.authorization ?? "");
        if (!match) fault("AUTH_REQUIRED", 401);
        r.actor = await deps.authenticate(match[1]);
        if (!r.actor || !(await deps.sessionLive(r.actor)))
          fault("AUTH_REQUIRED", 401);
      });
      for (const [url, ops] of Object.entries(api.paths))
        for (const [method, op] of Object.entries(ops)) {
          const body = op.requestBody?.content["application/json"]?.schema;
          apiApp.route({
            url: url.replace(/\{(\w+)\}/g, ":$1"),
            method: method.toUpperCase(),
            schema: body ? { body } : {},
            handler: async (r, reply) => {
              const id = op.operationId,
                u = r.actor.userId,
                p = r.params,
                q = r.query,
                b = r.body ?? {},
                c = p.id,
                mid = p.messageId;
              for (const [k, v] of Object.entries(p))
                if (k !== "emojiKey") check(uuid(v));
              let status = 200,
                upload;
              if (id === "upload") {
                const fields = {};
                for await (const part of r.parts()) {
                  if (part.type === "file") {
                    check(part.fieldname === "file" && !upload);
                    upload = {
                      bytes: await part.toBuffer(),
                      name: part.filename,
                    };
                    if (part.file.truncated) fault("FILE_TOO_LARGE", 413);
                  } else {
                    check(
                      ["purpose", "conversationId"].includes(part.fieldname) &&
                        !(part.fieldname in fields),
                    );
                    fields[part.fieldname] = part.value;
                  }
                }
                check(
                  upload &&
                    fields.purpose &&
                    (!fields.conversationId || uuid(fields.conversationId)),
                );
                Object.assign(upload, fields);
              }
              const data = await tx(async (t) => {
                if (method.toUpperCase() !== "GET") await assertActor(t, r.actor);
                switch (id) {
                  case "send":
                  case "forward": {
                    const result =
                      id === "send"
                        ? await msg.create(t, u, c, b)
                        : await msg.forward(t, u, mid, b);
                    status = result.status;
                    return result.data;
                  }
                  case "get":
                    return msg.get(t, u, mid);
                  case "history":
                  case "search":
                  case "pins":
                    return msg.list(
                      t,
                      u,
                      c,
                      id,
                      id === "search" ? q.q : null,
                      Number(q.limit ?? 30),
                      id === "history" ? q.before : q.cursor,
                    );
                  case "recall":
                    return msg.mutate(t, u, mid, "recall");
                  case "addReaction":
                  case "removeReaction":
                    return msg.mutate(
                      t,
                      u,
                      mid,
                      "reaction",
                      p.emojiKey,
                      id === "addReaction",
                    );
                  case "addPin":
                  case "removePin":
                    return msg.mutate(
                      t,
                      u,
                      mid,
                      "pin",
                      null,
                      id === "addPin",
                      c,
                    );
                  case "receipts":
                    return msg.receipts(t, u, c, b);
                  case "upload":
                    status = 201;
                    return files.upload(
                      t,
                      u,
                      upload.conversationId,
                      upload.purpose,
                      upload.bytes,
                      upload.name,
                    );
                  case "download":
                    return files.download(t, u, c);
                  case "registerDevice":
                    await t.query(
                      "DELETE FROM messaging.device_tokens WHERE token=$1 AND installation_id<>$2",
                      [b.pushToken, p.installationId],
                    );
                    await t.query(
                      "INSERT INTO messaging.device_tokens VALUES($1,$2,$3,$4,$5) ON CONFLICT(installation_id) DO UPDATE SET user_id=excluded.user_id,session_id=excluded.session_id,token=excluded.token,enabled=excluded.enabled",
                      [
                        p.installationId,
                        u,
                        r.actor.sessionId,
                        b.pushToken,
                        b.notificationsEnabled,
                      ],
                    );
                    return {
                      installationId: p.installationId,
                      registered: true,
                    };
                  case "unregisterDevice":
                    await t.query(
                      "DELETE FROM messaging.device_tokens WHERE installation_id=$1 AND user_id=$2 AND session_id=$3",
                      [p.installationId, u, r.actor.sessionId],
                    );
                    return null;
                  default:
                    throw Error("Unimplemented operation " + id);
                }
              });
              if (id === "download")
                return reply
                  .type(data.mime)
                  .header("X-Content-Type-Options", "nosniff")
                  .header(
                    "Content-Disposition",
                    "attachment; filename*=UTF-8''" +
                      encodeURIComponent(data.name),
                  )
                  .send(Buffer.from(data.bytes));
              return reply.code(status).send({ data, requestId: r.id });
            },
          });
        }
    },
    { prefix: "/api/v1" },
  );
  app.addHook("onReady", async () => {
    pushWorker.start();
  });
  app.addHook("preClose", async () => {
    await pushWorker.stop();
    await gw.close();
    // Server.close visits every namespace, including /v1, and clears socket timers.
    await new Promise((resolve) => io.close(resolve));
  });
  // The integrated host still needs to install its lifecycle hooks.
  if (!integrated) await app.ready();
  return { app, ports, io, tx, push, pushWorker };
}
