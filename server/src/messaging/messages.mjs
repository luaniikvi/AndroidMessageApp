import { randomUUID, createHash } from "node:crypto";
import { rows, one, fault, check, uuid, date } from "./db.mjs";

const message = (t, id) =>
  one(t, "SELECT * FROM messaging.messages WHERE id=$1", [id]).then(
    (x) => x ?? fault("NOT_FOUND", 404),
  );
export const attachment = (a) => ({
  id: a.id,
  purpose: a.purpose,
  fileName: a.name,
  mimeType: a.mime,
  sizeBytes: Number(a.size),
  createdAt: date(a.created_at),
});
async function view(t, x, u) {
  const p = [x.id],
    r = x.reply_id && !x.recalled ? await message(t, x.reply_id) : null;
  const files = x.recalled
    ? []
    : await rows(
        t,
        "SELECT a.id,a.purpose,a.name,a.mime,a.created_at,octet_length(a.bytes) AS size FROM messaging.attachments a JOIN messaging.message_attachments l ON a.id=l.attachment_id WHERE l.message_id=$1 ORDER BY l.position",
        p,
      );
  const reactions = await rows(
    t,
    "SELECT emoji,count(*)::int AS count,bool_or(user_id=$2) AS mine FROM messaging.reactions WHERE message_id=$1 GROUP BY emoji ORDER BY emoji",
    [x.id, u],
  );
  const count = async (table) =>
    Number(
      (
        await one(
          t,
          "SELECT count(*) AS n FROM messaging." +
            table +
            " WHERE conversation_id=$1 AND user_id=ANY($2::uuid[]) AND seq >= $3",
          [x.conversation_id, x.recipients, x.seq],
        )
      ).n,
    );
  return {
    id: x.id,
    ...(!x.recalled && x.group_call ? { groupCall: x.group_call } : {}),
    clientMessageId: x.client_id,
    conversationId: x.conversation_id,
    senderId: x.sender_id,
    seq: Number(x.seq),
    type: x.type,
    text: x.body,
    attachments: files.map(attachment),
    pollId: x.poll_id,
    replyTo: r
      ? {
          messageId: r.id,
          senderId: r.sender_id,
          textPreview: r.body,
          type: r.type,
          recalled: r.recalled,
        }
      : null,
    forwarded: x.forwarded,
    recalled: x.recalled,
    reactions,
    pinned: !!(await one(
      t,
      "SELECT 1 FROM messaging.message_pins WHERE message_id=$1",
      p,
    )),
    receiptCounts: {
      recipientCount: x.recipients.length,
      deliveredCount: await count("delivery_cursors"),
      readCount: await count("read_cursors"),
    },
    createdAt: date(x.created_at),
    revision: x.revision,
  };
}
export function messages({ access, emit, push }) {
  const auth = (t, u, c, a) => access.authorize(u, c, a, t);
  const announce = (t, type, c, data) =>
    t.afterCommit(() => emit(type, c, data));
  const updated = (t, c) =>
    announce(t, "conversation.updated", c, { conversationId: c });
  async function locked(t, id, u, action = "READ") {
    const x = await one(
      t,
      "SELECT * FROM messaging.messages WHERE id=$1 FOR UPDATE",
      [id],
    );
    if (!x) fault("NOT_FOUND", 404);
    await auth(t, u, x.conversation_id, action);
    return x;
  }
  async function create(t, u, c, b, { source = null, poll = null, groupCall = null, groupMode = null, silent = false } = {}) {
    const { memberIds } = await auth(t, u, c, "MESSAGE");
    check(uuid(b.clientMessageId));
    const hash = createHash("sha256")
      .update(
        JSON.stringify([
          c,
          source?.id ?? null,
          poll,
          b.type,
          b.text ?? null,
          b.attachmentIds ?? [],
          b.replyToMessageId ?? null,
        ]),
      )
      .digest("hex");
    await t.query("SELECT pg_advisory_xact_lock(hashtext($1))", [
      u + b.clientMessageId,
    ]);
    const old = await one(
      t,
      "SELECT * FROM messaging.messages WHERE sender_id=$1 AND client_id=$2",
      [u, b.clientMessageId],
    );
    if (old) {
      if (old.fingerprint !== hash) fault("IDEMPOTENCY_CONFLICT", 409);
      return { data: await view(t, old, u), status: 200 };
    }
    const type = source?.type ?? b.type,
      body = source?.body ?? b.text ?? null;
    let ids = b.attachmentIds ?? [];
    if (source) {
      check(!source.recalled && source.type !== "POLL");
      ids = (
        await rows(
          t,
          "SELECT attachment_id FROM messaging.message_attachments WHERE message_id=$1 ORDER BY position",
          [source.id],
        )
      ).map((a) => a.attachment_id);
    }
    if (type === "TEXT")
      check(
        typeof body === "string" &&
          body.trim() &&
          [...body].length <= 4000 &&
          !ids.length,
      );
    else if (type === "FILE")
      check(
        ids.length >= 1 &&
          ids.length <= 5 &&
          new Set(ids).size === ids.length &&
          ids.every(uuid) &&
          (body === null ||
            (typeof body === "string" && [...body].length <= 4000)),
      );
    else check(type === "POLL" && poll);
    if (b.replyToMessageId)
      check((await message(t, b.replyToMessageId)).conversation_id === c);
    const id = randomUUID(),
      { last_seq } = await one(
        t,
        "INSERT INTO messaging.conversation_sequences VALUES($1,1) ON CONFLICT(conversation_id) DO UPDATE SET last_seq=messaging.conversation_sequences.last_seq+1 RETURNING last_seq",
        [c],
      );
    const x = await one(
      t,
      "INSERT INTO messaging.messages(id,conversation_id,sender_id,client_id,fingerprint,seq,type,body,poll_id,reply_id,forwarded,recipients,group_call) VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13) RETURNING *",
      [
        id,
        c,
        u,
        b.clientMessageId,
        hash,
        last_seq,
        type,
        body,
        poll,
        b.replyToMessageId ?? null,
        !!source,
        memberIds.filter((v) => v !== u),
        groupCall,
      ],
    );
    for (const [i, a] of ids.entries()) {
      if (!source)
        check(
          await one(
            t,
            "UPDATE messaging.attachments SET used=true WHERE id=$1 AND owner_id=$2 AND conversation_id=$3 AND purpose='CHAT' AND NOT used RETURNING id",
            [a, u, c],
          ),
        );
      await t.query(
        "INSERT INTO messaging.message_attachments VALUES($1,$2,$3)",
        [id, a, i],
      );
    }
    await t.query(
      "INSERT INTO messaging.conversation_summaries VALUES($1,$2) ON CONFLICT(conversation_id) DO UPDATE SET last_message_id=excluded.last_message_id",
      [c, id],
    );
    const data = await view(t, x, u);
    announce(t, "message.created", c, { message: data });
    updated(t, c);
    if (!silent) await push(t, c, u, id, groupMode);
    return { data, status: 201 };
  }
  async function list(t, u, c, kind, q, limit, cursor) {
    await auth(t, u, c, "READ");
    check(Number.isInteger(limit) && limit >= 1 && limit <= 100);
    if (kind === "search")
      check(typeof q === "string" && q.trim() && [...q].length <= 100);
    const scope = JSON.stringify([u, c, kind, q]);
    let marker = null;
    if (cursor) {
      try {
        const [s, n] = JSON.parse(Buffer.from(cursor, "base64url"));
        if (s !== scope || !Number.isSafeInteger(n) || n < 1) throw 0;
        marker = n;
      } catch {
        fault("INVALID_CURSOR", 400);
      }
    }
    const key = kind === "pins" ? "p.created_at" : "x.seq";
    const sql =
      "SELECT x.* FROM messaging.messages x " +
      (kind === "pins"
        ? "JOIN messaging.message_pins p ON p.message_id=x.id "
        : "") +
      "WHERE x.conversation_id=$1 AND ($2::bigint IS NULL OR " +
      (kind === "pins"
        ? "(p.created_at,x.seq)<(SELECT p2.created_at,x2.seq FROM messaging.message_pins p2 JOIN messaging.messages x2 ON x2.id=p2.message_id WHERE x2.conversation_id=$1 AND x2.seq=$2)"
        : "x.seq<$2") +
      ") AND ($3::text IS NULL OR (NOT x.recalled AND strpos(lower(x.body),lower($3))>0)) ORDER BY " +
      key +
      " DESC,x.seq DESC LIMIT $4";
    const xs = await rows(t, sql, [c, marker, q, limit + 1]),
      page = xs.slice(0, limit);
    const nextCursor =
      xs.length > limit
        ? Buffer.from(
            JSON.stringify([scope, Number(page.at(-1).seq)]),
          ).toString("base64url")
        : null;
    return {
      items: await Promise.all(
        (kind === "history" ? page.reverse() : page).map((x) => view(t, x, u)),
      ),
      nextCursor,
    };
  }
  async function mutate(t, u, id, kind, key, on, c) {
    let x = await locked(t, id, u, kind === "pin" ? "PIN" : "SEND");
    const cid = x.conversation_id;
    if (c && c !== cid) fault("NOT_FOUND", 404);
    if (x.group_call && kind === "recall") fault("ACCESS_DENIED", 403);
    if (kind === "recall") {
      if (x.sender_id !== u) fault("ACCESS_DENIED", 403);
      if (!x.recalled) {
        await t.query(
          "DELETE FROM messaging.message_pins WHERE message_id=$1",
          [id],
        );
        await t.query("DELETE FROM messaging.reactions WHERE message_id=$1", [
          id,
        ]);
        await t.query(
          "UPDATE messaging.messages SET recalled=true,body=NULL,poll_id=NULL,reply_id=NULL,revision=revision+1 WHERE id=$1",
          [id],
        );
        x = await message(t, id);
        announce(t, "message.recalled", cid, { message: await view(t, x, u) });
        updated(t, cid);
      }
      return view(t, x, u);
    }
    if (x.recalled && on) fault("STATE_CONFLICT", 409);
    let changed;
    if (kind === "reaction") {
      check(
        ["like", "heart", "laugh", "surprise", "sad", "angry"].includes(key),
      );
      changed = await rows(
        t,
        on
          ? "INSERT INTO messaging.reactions VALUES($1,$2,$3) ON CONFLICT(message_id,user_id) DO UPDATE SET emoji=excluded.emoji WHERE messaging.reactions.emoji<>excluded.emoji RETURNING 1"
          : "DELETE FROM messaging.reactions WHERE message_id=$1 AND user_id=$2 AND emoji=$3 RETURNING 1",
        [id, u, key],
      );
    } else
      changed = await rows(
        t,
        on
          ? "INSERT INTO messaging.message_pins(conversation_id,message_id) VALUES($1,$2) ON CONFLICT DO NOTHING RETURNING 1"
          : "DELETE FROM messaging.message_pins WHERE conversation_id=$1 AND message_id=$2 RETURNING 1",
        [cid, id],
      );
    if (changed.length) {
      const { revision } = await one(
        t,
        "UPDATE messaging.messages SET revision=revision+1 WHERE id=$1 RETURNING revision",
        [id],
      );
      announce(
        t,
        kind === "pin" ? "message.pinChanged" : "message.reactionChanged",
        cid,
        { messageId: id, revision, ...(kind === "pin" ? { pinned: on } : {}) },
      );
    }
    return kind === "pin"
      ? { messageId: id, pinned: on }
      : { messageId: id, reactions: (await view(t, x, u)).reactions };
  }
  async function receipts(t, u, c, b) {
    await auth(t, u, c, "READ");
    const d = b.deliveredUpToSeq,
      r = b.readUpToSeq;
    check(d !== undefined || r !== undefined);
    for (const n of [d, r].filter((n) => n !== undefined)) {
      check(
        Number.isSafeInteger(n) &&
          n > 0 &&
          (await one(
            t,
            "SELECT 1 FROM messaging.messages WHERE conversation_id=$1 AND seq=$2",
            [c, n],
          )),
      );
    }
    const advance = async (table, n) => {
      const changed = await one(
        t,
        "INSERT INTO messaging." +
          table +
          " VALUES($1,$2,$3) ON CONFLICT(conversation_id,user_id) DO UPDATE SET seq=greatest(messaging." +
          table +
          ".seq,excluded.seq) WHERE messaging." +
          table +
          ".seq<excluded.seq RETURNING seq",
        [c, u, n],
      );
      const current = await one(
        t,
        "SELECT seq FROM messaging." +
          table +
          " WHERE conversation_id=$1 AND user_id=$2",
        [c, u],
      );
      return {
        seq: Number(current.seq),
        advanced: changed !== undefined && Number(changed.seq) > 0,
      };
    };
    const delivered = await advance(
        "delivery_cursors",
        Math.max(d ?? 0, r ?? 0),
      ),
      read = await advance("read_cursors", r ?? 0);
    const cursor = {
      conversationId: c,
      userId: u,
      deliveredUpToSeq: delivered.seq,
      readUpToSeq: read.seq,
      updatedAt: new Date().toISOString(),
    };
    if (delivered.advanced || read.advanced) {
      announce(t, "receipt.updated", c, { cursor });
      updated(t, c);
    }
    return cursor;
  }
  async function summaries(t, u, ids) {
    const unique = [...new Set(ids)];
    // Keep the access port's locks and policy checks for every requested ID.
    for (const c of unique) await auth(t, u, c, "READ");
    if (!unique.length) return new Map();
    const values = await rows(t, `
      SELECT requested.conversation_id, x.id, x.seq, x.recalled, x.body,
        x.type, x.created_at, unread.n,
        CASE WHEN x.type='FILE' AND NOT x.recalled AND x.body IS NULL THEN (
          SELECT a.mime FROM messaging.message_attachments ma
          JOIN messaging.attachments a ON a.id=ma.attachment_id
          WHERE ma.message_id=x.id ORDER BY ma.position LIMIT 1
        ) END AS attachment_mime
      FROM unnest($1::uuid[]) WITH ORDINALITY AS requested(conversation_id, position)
      LEFT JOIN messaging.conversation_summaries s USING (conversation_id)
      LEFT JOIN messaging.messages x ON x.id=s.last_message_id
      LEFT JOIN messaging.read_cursors r
        ON r.conversation_id=requested.conversation_id AND r.user_id=$2
      CROSS JOIN LATERAL (
        SELECT count(*)::int AS n FROM messaging.messages m
        WHERE m.conversation_id=requested.conversation_id AND m.sender_id<>$2
          AND NOT m.recalled AND m.seq>coalesce(r.seq,0)
      ) unread ORDER BY requested.position`, [unique, u]);
    return new Map(values.map(x => [x.conversation_id, {
      conversationId: x.conversation_id,
      lastMessageId: x.id ?? null,
      lastSeq: Number(x.seq ?? 0),
      lastMessagePreview: !x.id ? null
        : x.recalled ? "Tin nhắn đã thu hồi"
        : x.body ?? (x.type === "POLL" ? "Bình chọn"
          : x.attachment_mime === "audio/aac" ? "Tin nhắn thoại"
          : x.attachment_mime?.startsWith("image/") ? "Hình ảnh"
          : "Tệp đính kèm"),
      lastMessageAt: x.id ? date(x.created_at) : null,
      unreadCount: x.n,
    }]));
  }
  async function summary(t, u, c) {
    return (await summaries(t, u, [c])).get(c);
  }

  return {
    create,
    get: async (t, u, id) => view(t, await locked(t, id, u), u),
    list,
    mutate,
    receipts,
    summary,
    summaries,
    forward: async (t, u, id, b) =>
      create(
        t,
        u,
        b.targetConversationId,
        { clientMessageId: b.clientMessageId },
        { source: await locked(t, id, u) },
      ),
  };
}
