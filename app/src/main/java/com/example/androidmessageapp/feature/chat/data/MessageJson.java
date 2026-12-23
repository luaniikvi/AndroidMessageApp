package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.MessagePage;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Strict v1 projections shared by HTTP and realtime; never synthesizes server revisions. */
public final class MessageJson {
    private MessageJson() { }

    public static List<ChatMessage.Attachment> attachments(JSONObject value) throws JSONException {
        List<ChatMessage.Attachment> attachments = new ArrayList<>();
        JSONArray files = value.getJSONArray("attachments");
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.getJSONObject(i);
            attachments.add(new ChatMessage.Attachment(string(file, "id"),
                    ChatMessage.Purpose.valueOf(string(file, "purpose")), string(file, "fileName"),
                    string(file, "mimeType"), number(file, "sizeBytes"),
                    Instant.parse(string(file, "createdAt"))));
        }
        return java.util.Collections.unmodifiableList(attachments);
    }

    public static ChatMessage.GroupEvent groupEvent(JSONObject event) throws JSONException {
        if (event == null) return null;
        return new ChatMessage.GroupEvent(string(event, "roomId"), bool(event, "video"),
                ChatMessage.GroupEvent.Kind.valueOf(string(event, "kind")), event.has("seconds") ? number(event, "seconds") : 0);
    }

    public static ChatMessage message(JSONObject value) throws JSONException {
        List<ChatMessage.Attachment> attachments = attachments(value);
        List<ChatMessage.ReactionCount> reactions = new ArrayList<>();
        JSONArray counts = value.getJSONArray("reactions");
        for (int i = 0; i < counts.length(); i++) {
            JSONObject count = counts.getJSONObject(i);
            reactions.add(reaction(count));
        }
        ChatMessage.ReplyPreview reply = null;
        Object rawReply = value.get("replyTo");
        if (rawReply != JSONObject.NULL) {
            if (!(rawReply instanceof JSONObject)) throw new JSONException("Invalid reply");
            JSONObject r = (JSONObject) rawReply;
            reply = new ChatMessage.ReplyPreview(string(r, "messageId"), string(r, "senderId"),
                    nullable(r, "textPreview"), ChatMessage.Type.valueOf(string(r, "type")), bool(r, "recalled"));
        }
        JSONObject receipt = value.getJSONObject("receiptCounts");
        return new ChatMessage(string(value, "id"), string(value, "clientMessageId"),
                string(value, "conversationId"), string(value, "senderId"), number(value, "seq"),
                ChatMessage.Type.valueOf(string(value, "type")), nullable(value, "text"), attachments,
                nullable(value, "pollId"), reply, bool(value, "forwarded"), bool(value, "recalled"),
                reactions, bool(value, "pinned"), new ChatMessage.ReceiptCounts(
                        Math.toIntExact(number(receipt, "recipientCount")),
                        Math.toIntExact(number(receipt, "deliveredCount")),
                        Math.toIntExact(number(receipt, "readCount"))),
                Instant.parse(string(value, "createdAt")), number(value, "revision"), groupEvent(value.optJSONObject("groupCall")));
    }

    public static MessagePage page(JSONObject value) throws JSONException {
        List<ChatMessage> messages = new ArrayList<>();
        JSONArray items = value.getJSONArray("items");
        for (int i = 0; i < items.length(); i++) messages.add(message(items.getJSONObject(i)));
        return new MessagePage(messages, nullable(value, "nextCursor"));
    }

    static ChatMessage.ReactionCount reaction(JSONObject count) throws JSONException {
        return new ChatMessage.ReactionCount(string(count, "emoji"),
                Math.toIntExact(number(count, "count")), bool(count, "mine"));
    }

    static String string(JSONObject value, String key) throws JSONException {
        Object field = value.get(key);
        if (!(field instanceof String)) throw new JSONException("Expected string");
        return (String) field;
    }
    static String nullable(JSONObject value, String key) throws JSONException {
        return value.get(key) == JSONObject.NULL ? null : string(value, key);
    }
    private static boolean bool(JSONObject value, String key) throws JSONException {
        Object field = value.get(key);
        if (!(field instanceof Boolean)) throw new JSONException("Expected boolean");
        return (Boolean) field;
    }
    static long number(JSONObject value, String key) throws JSONException {
        Object field = value.get(key);
        if (!(field instanceof Number)) throw new JSONException("Expected integer");
        try {
            long result = new java.math.BigDecimal(field.toString()).longValueExact();
            if (result < 0 || result > ChatMessage.MAX_SEQ) throw new ArithmeticException();
            return result;
        } catch (ArithmeticException invalid) { throw new JSONException("Invalid integer"); }
    }
}
