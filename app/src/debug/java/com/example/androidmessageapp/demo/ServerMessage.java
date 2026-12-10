package com.example.androidmessageapp.demo;

import org.json.JSONObject;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.ArrayList;
import java.util.List;

public final class ServerMessage {
    public static final class Attachment {
        public final String id, name, mime;
        public final long size;
        Attachment(JSONObject value) throws JSONException {
            id = value.getString("id"); name = value.getString("fileName");
            mime = value.getString("mimeType"); size = value.getLong("sizeBytes");
        }
    }
    public final String id, clientId, senderId, text, createdAt, type, replyId, replyPreview, reactions, myReaction;
    public final long seq;
    public final int revision, delivered, read;
    public final boolean recalled, pinned, forwarded;
    public final List<Attachment> attachments = new ArrayList<>();
    public ServerMessage(JSONObject value) throws JSONException {
        id = value.getString("id"); clientId = value.getString("clientMessageId");
        senderId = value.getString("senderId"); seq = value.getLong("seq");
        revision = value.getInt("revision"); recalled = value.getBoolean("recalled");
        pinned = value.getBoolean("pinned"); forwarded = value.getBoolean("forwarded");
        createdAt = value.getString("createdAt"); type = value.getString("type");
        JSONObject reply = value.optJSONObject("replyTo");
        replyId = reply == null ? null : reply.getString("messageId");
        replyPreview = reply == null ? null : reply.optBoolean("recalled") ? "Tin nhắn đã thu hồi"
                : reply.optString("textPreview", "[" + reply.optString("type") + "]");
        JSONArray files = value.getJSONArray("attachments");
        for (int i = 0; i < files.length(); i++) attachments.add(new Attachment(files.getJSONObject(i)));
        String body = value.optString("text", "");
        if (type.equals("FILE")) for (Attachment file : attachments) body += "\n📎 " + file.name + " (" + file.size + " B)";
        text = recalled ? "Tin nhắn đã thu hồi" : type.equals("POLL") ? "[Bình chọn]" : body.trim();
        StringBuilder counts = new StringBuilder();
        String mine = null;
        JSONArray reactionList = value.getJSONArray("reactions");
        for (int i = 0; i < reactionList.length(); i++) {
            JSONObject r = reactionList.getJSONObject(i);
            counts.append(r.getString("emoji")).append(" ").append(r.getInt("count"));
            if (r.getBoolean("mine")) { counts.append(" ✓"); mine = r.getString("emoji"); }
            counts.append("  ");
        }
        reactions = counts.toString().trim(); myReaction = mine;
        JSONObject receipt = value.getJSONObject("receiptCounts");
        delivered = receipt.getInt("deliveredCount"); read = receipt.getInt("readCount");
    }
}