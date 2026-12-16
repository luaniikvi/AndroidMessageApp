import { fileTypeFromBuffer } from "file-type";
import { randomUUID } from "node:crypto";
import { one, rows, fault, check } from "./db.mjs";
import { attachment } from "./messages.mjs";
const mime = {
  jpg: "image/jpeg",
  aac: "audio/aac",
  png: "image/png",
  pdf: "application/pdf",
  txt: "text/plain",
  docx: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  xlsx: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
  pptx: "application/vnd.openxmlformats-officedocument.presentationml.presentation",
  zip: "application/zip",
};
export function media(access) {
  return {
    async upload(t, u, c, p, file, name) {
      check(["CHAT", "AVATAR", "GROUP_AVATAR"].includes(p));
      if (p !== "AVATAR")
        await access.authorize(u, c, p === "CHAT" ? "MESSAGE" : "MANAGE", t);
      else check(!c);
      if (file.length > 10485760) fault("FILE_TOO_LARGE", 413);
      let ext;
      try {
        ext = (await fileTypeFromBuffer(file))?.ext;
        if (!ext && !file.some((b) => b < 32 && ![9, 10, 13].includes(b))) {
          new TextDecoder("utf-8", { fatal: true }).decode(file);
          ext = "txt";
        }
      } catch {}
      if (!mime[ext] || (p !== "CHAT" && !["jpg", "png"].includes(ext)))
        fault("UNSUPPORTED_FILE_TYPE", 415);
      const a = await one(
        t,
        "INSERT INTO messaging.attachments(id,owner_id,conversation_id,purpose,name,mime,bytes) VALUES($1,$2,$3,$4,$5,$6,$7) RETURNING *,octet_length(bytes) AS size",
        [randomUUID(), u, c ?? null, p, name, mime[ext], file],
      );
      return attachment(a);
    },
    async assign(t, u, id, p, c) {
      const a = await one(
        t,
        "SELECT *,octet_length(bytes) AS size FROM messaging.attachments WHERE id=$1",
        [id],
      );
      check(
        a &&
          a.purpose === p &&
          a.owner_id === u &&
          a.conversation_id === (c ?? null),
      );
      await t.query("UPDATE messaging.attachments SET used=true WHERE id=$1", [
        id,
      ]);
      return attachment(a);
    },
    async download(t, u, id) {
      const a = await one(
        t,
        "SELECT * FROM messaging.attachments WHERE id=$1",
        [id],
      );
      if (!a) fault("NOT_FOUND", 404);
      if (!a.used) {
        if (a.owner_id !== u) fault("ACCESS_DENIED", 403);
      } else if (a.purpose === "CHAT") {
        let ok = false;
        for (const x of await rows(
          t,
          "SELECT DISTINCT x.conversation_id FROM messaging.messages x JOIN messaging.message_attachments l ON x.id=l.message_id WHERE l.attachment_id=$1 AND NOT x.recalled",
          [id],
        )) {
          try {
            await access.authorize(u, x.conversation_id, "READ", t);
            ok = true;
            break;
          } catch {}
        }
        if (!ok) fault("ACCESS_DENIED", 403);
      } else if (a.purpose === "GROUP_AVATAR")
        await access.authorize(u, a.conversation_id, "READ", t);
      else {
        const profile = await access.getUserPublic(u, a.owner_id, t);
        if (profile.avatarAttachmentId !== id) fault("NOT_FOUND", 404);
      }
      return a;
    },
  };
}
