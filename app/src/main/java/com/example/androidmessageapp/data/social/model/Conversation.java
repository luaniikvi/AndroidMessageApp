package com.example.androidmessageapp.data.social.model;

import org.json.JSONException;
import org.json.JSONObject;
import com.example.androidmessageapp.data.social.Json;

/** API DTO; deliberately separate from the pre-contract local Room ConversationModel. */
public final class Conversation {
    public final String id, type, title, avatarAttachmentId, myRole, createdAt, contentKey;
    public final UserPublic peer;
    public final boolean stranger;
    public final boolean hasStrangerStatus;
    public final Preferences preferences;
    public final Summary summary;
    public Conversation(JSONObject o) throws JSONException {
        id = Json.id(o, "id"); type = Json.oneOf(o, "type", "DIRECT", "GROUP");
        title = Json.text(o, "title");
        peer = o.get("peer") == JSONObject.NULL ? null : new UserPublic(o.getJSONObject("peer"));
        avatarAttachmentId = peer != null && !peer.profileVisible ? null : Json.nullableId(o, "avatarAttachmentId");
        hasStrangerStatus = peer == null || o.opt("stranger") instanceof Boolean;
        stranger = "DIRECT".equals(type) && o.optBoolean("stranger", false);
        myRole = Json.nullable(o, "myRole");
        if ("DIRECT".equals(type) ? peer == null || myRole != null : peer != null || !Roles.valid(myRole)) throw new JSONException("conversation type");
        preferences = new Preferences(o.getJSONObject("preferences"));
        summary = new Summary(o.getJSONObject("summary"));
        if (!id.equals(summary.conversationId)) throw new JSONException("summary conversationId");
        createdAt = Json.time(o, "createdAt", false); contentKey = o.toString();
    }
    public static final class Preferences {
        public final boolean pinned, hidden, muted;
        public Preferences(JSONObject o) throws JSONException {
            pinned = Json.bool(o, "pinned"); hidden = Json.bool(o, "hidden"); muted = Json.bool(o, "muted");
        }
    }
    public static final class Summary {
        public final String conversationId, lastMessageId, lastMessagePreview, lastMessageAt;
        public final long lastSeq, unreadCount;
        public Summary(JSONObject o) throws JSONException {
            conversationId = Json.id(o, "conversationId"); lastMessageId = Json.nullableId(o, "lastMessageId");
            lastMessagePreview = Json.nullable(o, "lastMessagePreview"); lastMessageAt = Json.time(o, "lastMessageAt", true);
            lastSeq = Json.number(o, "lastSeq", 0); unreadCount = Json.number(o, "unreadCount", 0);
        }
    }
}
