package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.ChatValues;
import com.example.androidmessageapp.core.contracts.V1Event;
import com.example.androidmessageapp.feature.chat.data.remote.CallSignal;
import com.example.androidmessageapp.feature.chat.data.remote.RealtimePorts.*;
import java.time.Instant;
import org.json.JSONException;
import org.json.JSONObject;

/** Wire boundary for the session socket. No payload, SDP or credential enters error messages.
 * The socket must fence session lifetime before delivery; this decoder also correlates revocation.
 * Unknown event types fail explicitly so they cannot masquerade as a known invalidation.
 */
public final class ChatEventJson {
    private ChatEventJson() { }

    public static Event decode(JSONObject envelope, String sessionId) {
        try {
            String boundSession = ChatValues.id(sessionId);
            V1Event event = V1Event.parse(envelope);
            JSONObject data = event.data();
            String room = event.conversationId == null ? null : ChatValues.id(event.conversationId);
            Payload payload;
            switch (event.type) {
                case "message.created":
                case "message.recalled": {
                    ChatMessage message = MessageJson.message(data.getJSONObject("message"));
                    sameRoom(room, message.conversationId);
                    if (message.recalled != event.type.equals("message.recalled")) invalid();
                    payload = new Message(message);
                    break;
                }
                case "message.pinChanged":
                    bool(data, "pinned");
                    // The authoritative viewer projection is reloaded by ChatRealtime.
                case "message.reactionChanged":
                    requireRoom(room);
                    payload = new MessageChanged(id(data, "messageId"), number(data, "revision"));
                    break;
                case "receipt.updated": {
                    JSONObject cursor = data.getJSONObject("cursor");
                    sameRoom(room, id(cursor, "conversationId"));
                    time(cursor, "updatedAt");
                    payload = new Receipt(room, id(cursor, "userId"),
                            number(cursor, "deliveredUpToSeq"), number(cursor, "readUpToSeq"));
                    break;
                }
                case "typing.changed":
                    sameRoom(room, id(data, "conversationId"));
                    payload = new Typing(id(data, "userId"), bool(data, "isTyping"), time(data, "expiresAt"));
                    break;
                case "presence.changed": {
                    global(room);
                    JSONObject activity = data.getJSONObject("activity");
                    Instant lastSeen = activity.get("lastSeenAt") == JSONObject.NULL
                            ? null : time(activity, "lastSeenAt");
                    payload = new Presence(id(activity, "userId"),
                            Presence.State.valueOf(string(activity, "state")), lastSeen);
                    break;
                }
                case "conversation.updated":
                    sameRoom(room, id(data, "conversationId"));
                    payload = new Invalidated(Invalidated.Kind.CONVERSATION, room, 0);
                    break;
                case "membership.changed":
                    sameRoom(room, id(data, "conversationId"));
                    payload = new Membership(id(data, "userId"),
                            Membership.Action.valueOf(string(data, "action")));
                    break;
                case "poll.updated":
                    requireRoom(room);
                    payload = new Invalidated(Invalidated.Kind.POLL, id(data, "pollId"), number(data, "version"));
                    break;
                case "call.invited":
                case "call.updated":
                    requireRoom(room);
                    payload = new CallChanged(id(data, "callId"), number(data, "version"),
                            event.type.equals("call.invited"));
                    break;
                case "session.revoked":
                    global(room);
                    if (!boundSession.equals(id(data, "sessionId"))) invalid();
                    payload = new SessionRevoked();
                    break;
                case "call.signal":
                    global(room);
                    payload = new IncomingSignal(id(data, "fromUserId"), signal(data));
                    break;
                default: throw new IllegalArgumentException("Unsupported realtime event");
            }
            return new Event(event, payload);
        } catch (JSONException | RuntimeException malformed) {
            // Do not retain exceptions whose messages may contain private wire input.
            throw new IllegalArgumentException("Invalid realtime event");
        }
    }

    private static CallSignal signal(JSONObject data) throws JSONException {
        CallSignal.Type type = CallSignal.Type.valueOf(string(data, "type"));
        String sdp = null;
        CallSignal.Candidate candidate = null;
        if (type == CallSignal.Type.ICE) {
            if (data.has("sdp")) invalid();
            JSONObject value = data.getJSONObject("candidate");
            Integer line = value.get("sdpMLineIndex") == JSONObject.NULL
                    ? null : Math.toIntExact(number(value, "sdpMLineIndex"));
            candidate = new CallSignal.Candidate(string(value, "candidate"),
                    MessageJson.nullable(value, "sdpMid"), line);
        } else {
            if (data.has("candidate")) invalid();
            sdp = string(data, "sdp");
        }
        return new CallSignal(id(data, "signalId"), id(data, "callId"), id(data, "negotiationId"),
                type, sdp, candidate);
    }
    private static String id(JSONObject data, String key) throws JSONException {
        return ChatValues.id(string(data, key));
    }
    private static String string(JSONObject data, String key) throws JSONException {
        return MessageJson.string(data, key);
    }
    private static long number(JSONObject data, String key) throws JSONException {
        return MessageJson.number(data, key);
    }
    private static Instant time(JSONObject data, String key) throws JSONException {
        return Instant.parse(string(data, key));
    }
    private static boolean bool(JSONObject data, String key) throws JSONException {
        Object value = data.get(key);
        if (!(value instanceof Boolean)) throw new JSONException("Expected boolean");
        return (Boolean) value;
    }
    private static void sameRoom(String room, String other) {
        requireRoom(room);
        if (!room.equals(other)) invalid();
    }
    private static void requireRoom(String room) { if (room == null) invalid(); }
    private static void global(String room) { if (room != null) invalid(); }
    private static void invalid() { throw new IllegalArgumentException("Invalid realtime event"); }
}
