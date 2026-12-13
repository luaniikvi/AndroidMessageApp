package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.data.ChatEventJson;
import com.example.androidmessageapp.feature.chat.data.remote.CallSignal;
import com.example.androidmessageapp.feature.chat.data.remote.RealtimePorts.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChatEventJsonTest {
    static final String SESSION = "00000000-0000-4000-8000-000000000099";
    static final String ROOM = "00000000-0000-4000-8000-000000000010";
    static final String USER = "00000000-0000-4000-8000-000000000001";
    static final String TIME = "2026-12-08T08:00:00Z";
    static JSONArray fixtures() throws Exception {
        try (java.io.InputStream stream = ChatEventJsonTest.class.getResourceAsStream("/events.json")) {
            assertNotNull(stream);
            return new JSONArray(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
    static JSONObject envelope(String type, String room, JSONObject data) throws Exception {
        return new JSONObject().put("eventId", SESSION).put("version", 1).put("type", type)
                .put("occurredAt", TIME).put("conversationId", room == null ? JSONObject.NULL : room)
                .put("data", data);
    }
    static JSONObject ids() throws Exception {
        return new JSONObject().put("callId", SESSION).put("signalId", ROOM)
                .put("negotiationId", USER).put("fromUserId", USER);
    }
    static Event decode(JSONObject value) { return ChatEventJson.decode(value, SESSION); }
    static void reject(JSONObject value) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> decode(value));
        assertEquals("Invalid realtime event", error.getMessage());
        assertNull(error.getCause());
    }
    @Test public void decodesEveryMessagingFixtureWithoutLosingProjection() throws Exception {
        JSONArray values = fixtures();
        assertEquals(8, values.length());
        Class<?>[] types = {Message.class, Message.class, MessageChanged.class, MessageChanged.class,
                Receipt.class, Typing.class, Presence.class, Invalidated.class};
        for (int i = 0; i < values.length(); i++) {
            Event event = decode(values.getJSONObject(i));
            assertEquals(types[i], event.data.getClass());
            assertEquals(values.getJSONObject(i).getString("eventId"), event.eventId);
            assertEquals(TIME, event.occurredAt.toString());
        }
        Message created = (Message) decode(values.getJSONObject(0)).data;
        Message recalled = (Message) decode(values.getJSONObject(1)).data;
        assertFalse(created.message.recalled); assertTrue(recalled.message.recalled);
        assertEquals(1, created.message.revision); assertEquals(2, recalled.message.revision);
        assertEquals(ROOM, created.message.conversationId);
        assertEquals(1, ((Receipt) decode(values.getJSONObject(4)).data).read);
    }
    @Test public void rejectsMismatchedRoomsForAllRoomPayloads() throws Exception {
        JSONArray values = fixtures();
        for (int i : new int[]{0, 1, 4, 5, 7}) {
            JSONObject value = values.getJSONObject(i);
            value.put("conversationId", USER); reject(value);
        }
    }
    @Test public void requiresRoomForRoomEvents() throws Exception {
        JSONArray values = fixtures();
        for (int i : new int[]{0, 1, 2, 3, 4, 5, 7}) {
            JSONObject value = values.getJSONObject(i);
            value.put("conversationId", JSONObject.NULL); reject(value);
        }
        for (String type : new String[]{"poll.updated", "call.invited", "call.updated"})
            reject(envelope(type, null, new JSONObject().put("pollId", USER).put("callId", USER).put("version", 1)));
    }
    @Test public void rejectsMalformedEnvelopeAndUnsupportedType() throws Exception {
        for (String key : new String[]{"eventId", "version", "type", "occurredAt", "conversationId", "data"}) {
            JSONObject value = fixtures().getJSONObject(0); value.remove(key); reject(value);
        }
        JSONObject value = fixtures().getJSONObject(0);
        value.put("version", 2); reject(value);
        value.put("version", 1).put("type", "message.future"); reject(value);
        value.put("type", "message.created").put("occurredAt", "private-invalid-time"); reject(value);
        reject(null);
    }
    @Test public void rejectsCoercedBooleansAndInconsistentRecall() throws Exception {
        JSONObject pin = fixtures().getJSONObject(2);
        pin.getJSONObject("data").put("pinned", "true"); reject(pin);
        JSONObject typing = fixtures().getJSONObject(5);
        typing.getJSONObject("data").put("isTyping", 1); reject(typing);
        JSONObject recalled = fixtures().getJSONObject(1);
        recalled.put("type", "message.created"); reject(recalled);
        JSONObject created = fixtures().getJSONObject(0);
        created.put("type", "message.recalled"); reject(created);
    }
    @Test public void rejectsUnsafeRevisionsAndReceipts() throws Exception {
        for (Object revision : new Object[]{0, -1, 1.5, "2", 9007199254740992L}) {
            JSONObject value = fixtures().getJSONObject(3);
            value.getJSONObject("data").put("revision", revision); reject(value);
        }
        JSONObject value = fixtures().getJSONObject(4);
        value.getJSONObject("data").getJSONObject("cursor").put("readUpToSeq", 2); reject(value);
        value = fixtures().getJSONObject(4);
        value.getJSONObject("data").getJSONObject("cursor").put("updatedAt", "invalid"); reject(value);
    }
    @Test public void decodesMembershipPollAndCallInvalidations() throws Exception {
        for (Membership.Action action : Membership.Action.values()) {
            Membership payload = (Membership) decode(envelope("membership.changed", ROOM,
                    new JSONObject().put("conversationId", ROOM).put("userId", USER).put("action", action.name()))).data;
            assertEquals(action, payload.action); assertEquals(USER, payload.userId);
        }
        Invalidated poll = (Invalidated) decode(envelope("poll.updated", ROOM,
                new JSONObject().put("pollId", USER).put("version", 8))).data;
        assertEquals(Invalidated.Kind.POLL, poll.kind); assertEquals(8, poll.version);
        for (String type : new String[]{"call.invited", "call.updated"}) {
            CallChanged call = (CallChanged) decode(envelope(type, ROOM,
                    new JSONObject().put("callId", USER).put("version", 4))).data;
            assertEquals(type.equals("call.invited"), call.invited); assertEquals(4, call.version);
        }
    }
    @Test public void correlatesRevocationWithExactBoundSession() throws Exception {
        JSONObject value = envelope("session.revoked", null, new JSONObject().put("sessionId", SESSION));
        assertTrue(decode(value).data instanceof SessionRevoked);
        value.getJSONObject("data").put("sessionId", USER); reject(value);
        value.getJSONObject("data").put("sessionId", SESSION); value.put("conversationId", ROOM); reject(value);
    }
    @Test public void normalizesUnknownPresenceAndRejectsInvalidGlobalPayload() throws Exception {
        JSONObject value = fixtures().getJSONObject(6);
        JSONObject activity = value.getJSONObject("data").getJSONObject("activity");
        activity.put("state", "UNKNOWN").put("lastSeenAt", TIME);
        assertNull(((Presence) decode(value).data).lastSeenAt);
        activity.put("lastSeenAt", 42); reject(value);
        activity.put("lastSeenAt", JSONObject.NULL).put("state", "AWAY"); reject(value);
        activity.put("state", "ONLINE"); value.put("conversationId", ROOM); reject(value);
    }
    @Test public void decodesOfferAnswerAndIceWithoutInventingFields() throws Exception {
        for (String type : new String[]{"OFFER", "ANSWER"}) {
            IncomingSignal result = (IncomingSignal) decode(envelope("call.signal", null,
                    ids().put("type", type).put("sdp", "private-sdp"))).data;
            assertEquals(USER, result.fromUserId); assertEquals("private-sdp", result.signal.sdp);
            assertNull(result.signal.candidate); assertEquals(CallSignal.Type.valueOf(type), result.signal.type);
        }
        JSONObject ice = ids().put("type", "ICE").put("candidate", new JSONObject()
                .put("candidate", "private-ice").put("sdpMid", JSONObject.NULL).put("sdpMLineIndex", 0));
        CallSignal result = ((IncomingSignal) decode(envelope("call.signal", null, ice)).data).signal;
        assertNull(result.sdp); assertNull(result.candidate.sdpMid);
        assertEquals(Integer.valueOf(0), result.candidate.sdpMLineIndex);
    }
    @Test public void rejectsSignalUnionSizeAndNumericCoercion() throws Exception {
        JSONObject offer = ids().put("type", "OFFER").put("sdp", "private-sdp").put("candidate", JSONObject.NULL);
        reject(envelope("call.signal", null, offer));
        offer.remove("candidate"); offer.put("sdp", "x".repeat(65537)); reject(envelope("call.signal", null, offer));
        JSONObject candidate = new JSONObject().put("candidate", "private-ice").put("sdpMid", "0").put("sdpMLineIndex", 1.5);
        JSONObject ice = ids().put("type", "ICE").put("candidate", candidate);
        reject(envelope("call.signal", null, ice));
        candidate.put("sdpMLineIndex", 0).put("candidate", "x".repeat(4097)); reject(envelope("call.signal", null, ice));
        candidate.put("candidate", "private-ice"); ice.put("sdp", JSONObject.NULL); reject(envelope("call.signal", null, ice));
        ice.remove("sdp"); reject(envelope("call.signal", ROOM, ice));
    }
    @Test public void outputIsImmutableAfterWireMutation() throws Exception {
        JSONObject source = fixtures().getJSONObject(0);
        Event event = decode(source);
        source.getJSONObject("data").getJSONObject("message").put("text", "later-mutation");
        assertNotEquals("later-mutation", ((Message) event.data).message.text);
    }
    @Test public void retainsEveryWireFieldAsIndependentSnapshot() throws Exception {
        JSONArray values = fixtures();
        for (int i = 0; i < values.length(); i++) {
            JSONObject source = values.getJSONObject(i);
            String original = source.toString();
            Event event = decode(source);
            assertNotNull(event.envelope());
            assertEquals(original, event.envelope().toJson().toString());
            source.put("data", new JSONObject());
            event.envelope().toJson().put("data", new JSONObject());
            event.envelope().data().put("consumerMutation", true);
            assertEquals(original, event.envelope().toJson().toString());
        }
    }
}
