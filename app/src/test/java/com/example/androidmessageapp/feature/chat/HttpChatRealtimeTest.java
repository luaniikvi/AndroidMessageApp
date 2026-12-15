package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.model.*;
import com.example.androidmessageapp.core.contracts.HttpTransport;
import com.example.androidmessageapp.feature.chat.data.remote.ChatRealtime;
import com.example.androidmessageapp.feature.chat.data.remote.CallSignal;
import com.example.androidmessageapp.feature.chat.data.remote.RealtimePorts;
import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static com.example.androidmessageapp.feature.chat.HttpChatApiTest.*;
import static org.junit.Assert.*;

public class HttpChatRealtimeTest {
    final SessionScope scope = new SessionScope(USER, 1);
    final Wire wire = new Wire();
    final Clock clock = Clock.fixed(Instant.parse("2026-12-11T00:00:00Z"), ZoneOffset.UTC);
    final HttpChatApi api = new HttpChatApi(wire, scope, clock);

    static JSONObject conversation() throws Exception {
        try (java.io.InputStream stream = HttpChatRealtimeTest.class.getResourceAsStream("/http.json")) {
            assertNotNull(stream);
            JSONArray fixtures = new JSONArray(new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            for (int i = 0; i < fixtures.length(); i++) {
                JSONObject fixture = fixtures.getJSONObject(i);
                if ("conversations_get__conversations_id_".equals(fixture.getString("operationId"))) {
                    JSONObject data = fixture.getJSONObject("contractSuccess").getJSONObject("body").getJSONObject("data");
                    data.put("id", ROOM); data.getJSONObject("summary").put("conversationId", ROOM);
                    return data;
                }
            }
            throw new AssertionError("Missing conversation fixture");
        }
    }
    JSONObject cursor(long delivered, long read) throws Exception {
        return new JSONObject().put("conversationId", ROOM).put("userId", USER)
                .put("deliveredUpToSeq", delivered).put("readUpToSeq", read)
                .put("updatedAt", clock.instant().toString());
    }
    @Test public void reauthorizesWithFullSharedConversationDecoder() throws Exception {
        Result<Boolean> result = new Result<>();
        api.conversation(scope, ROOM, result);
        assertEquals("GET", wire.request.method);
        assertEquals("/api/v1/conversations/" + ROOM, wire.request.path);
        assertNull(wire.request.jsonBody);
        wire.respond(envelope(conversation())); assertEquals(Boolean.TRUE, result.value);
    }
    @Test public void rejectsForeignAndIncompleteConversationMetadata() throws Exception {
        for (int variant = 0; variant < 3; variant++) {
            JSONObject data = conversation();
            if (variant == 0) data.put("id", USER);
            if (variant == 1) data.remove("preferences");
            if (variant == 2) data.getJSONObject("summary").put("conversationId", USER);
            Result<Boolean> result = new Result<>(); api.conversation(scope, ROOM, result);
            wire.respond(envelope(data)); assertEquals("INVALID_RESPONSE", result.failure.code);
        }
    }
    @Test public void reloadsExactAuthoritativeMessage() throws Exception {
        JSONObject data = message(); String id = data.getString("id");
        Result<ChatMessage> result = new Result<>(); api.message(scope, id, result);
        assertEquals("GET", wire.request.method); assertEquals("/api/v1/messages/" + id, wire.request.path);
        wire.respond(envelope(data)); assertEquals(id, result.value.id);
        assertEquals(data.getLong("revision"), result.value.revision);
        result = new Result<>(); api.message(scope, USER, result); wire.respond(envelope(data));
        assertEquals("INVALID_RESPONSE", result.failure.code);
    }
    @Test public void omitsZeroCursorsAndPreservesServerMonotonicResult() throws Exception {
        long[][] requests = {{7, 0}, {0, 7}, {4, 7}, {7, 4}};
        for (long[] request : requests) {
            Result<RealtimePorts.Receipt> result = new Result<>();
            api.receipts(scope, ROOM, request[0], request[1], result);
            assertEquals("PUT", wire.request.method);
            assertEquals("/api/v1/conversations/" + ROOM + "/receipts", wire.request.path);
            JSONObject body = new JSONObject(wire.request.jsonBody);
            assertEquals(request[0] > 0, body.has("deliveredUpToSeq"));
            assertEquals(request[1] > 0, body.has("readUpToSeq"));
            if (request[0] > 0) assertEquals(request[0], body.getLong("deliveredUpToSeq"));
            if (request[1] > 0) assertEquals(request[1], body.getLong("readUpToSeq"));
            wire.respond(envelope(cursor(10, 8)));
            assertEquals(10, result.value.delivered); assertEquals(8, result.value.read);
        }
    }
    @Test public void rejectsInvalidCursorRequestsBeforeNetwork() {
        long[][] requests = {{0, 0}, {-1, 1}, {1, -1}, {ChatMessage.MAX_SEQ + 1, 1}, {1, ChatMessage.MAX_SEQ + 1}};
        for (long[] request : requests) {
            try { api.receipts(scope, ROOM, request[0], request[1], new Result<>()); fail(); }
            catch (IllegalArgumentException expected) { }
        }
        assertEquals(0, wire.starts);
    }
    @Test public void rejectsWrongActorRoomRegressingAndMalformedReceipt() throws Exception {
        for (int variant = 0; variant < 8; variant++) {
            JSONObject data = cursor(10, 8);
            if (variant == 0) data.put("userId", ROOM);
            if (variant == 1) data.put("conversationId", USER);
            if (variant == 2) data.put("deliveredUpToSeq", 6).put("readUpToSeq", 5);
            if (variant == 3) data.put("readUpToSeq", 6);
            if (variant == 4) data.put("readUpToSeq", 11);
            if (variant == 5) data.put("deliveredUpToSeq", "10");
            if (variant == 6) data.put("readUpToSeq", 7.5);
            if (variant == 7) data.put("updatedAt", "bad");
            Result<RealtimePorts.Receipt> result = new Result<>();
            api.receipts(scope, ROOM, 7, 7, result); wire.respond(envelope(data));
            assertEquals("INVALID_RESPONSE", result.failure.code);
        }
    }
    @Test public void allPortsRejectReplacedScopeWithoutNetwork() {
        SessionScope replacement = new SessionScope(USER, 1);
        Result<Boolean> metadata = new Result<>(); Result<ChatMessage> message = new Result<>();
        Result<RealtimePorts.Receipt> receipt = new Result<>();
        api.conversation(replacement, ROOM, metadata); api.message(replacement, ROOM, message);
        api.receipts(replacement, ROOM, 1, 0, receipt);
        assertEquals("SESSION_REVOKED", metadata.failure.code);
        assertEquals("SESSION_REVOKED", message.failure.code);
        assertEquals("SESSION_REVOKED", receipt.failure.code); assertEquals(0, wire.starts);
    }
    @Test public void closeAndCancellationFenceLateRealtimeResponses() throws Exception {
        Result<Boolean> metadata = new Result<>();
        api.conversation(scope, ROOM, metadata).close(); wire.respond(envelope(conversation()));
        Result<ChatMessage> message = new Result<>(); api.message(scope, ROOM, message);
        var late = wire.callback;
        Result<RealtimePorts.Receipt> receipt = new Result<>(); api.receipts(scope, ROOM, 1, 0, receipt);
        api.close(); wire.respond(envelope(cursor(1, 0))); late.onSuccess(new HttpTransport.Response(200, envelope(message()).toString()));
        assertEquals(3, wire.cancellations);
        assertEquals(0, metadata.calls + message.calls + receipt.calls);
    }
    static class Socket implements RealtimePorts.Socket {
        RealtimePorts.Listener listener; final List<String> commands = new ArrayList<>();
        public Subscription connect(SessionScope scope, RealtimePorts.Listener listener) {
            this.listener = listener; return Subscription.NONE;
        }
        public Subscription command(String name, String requestId, String room, Boolean typing,
                CallSignal signal, ChatApi.Callback<Boolean> callback) {
            commands.add(name); callback.onSuccess(true); return Subscription.NONE;
        }
    }
    @Test public void reconnectReauthorizesAndCatchesUpThroughAdapterWithTwoSurfaces() throws Exception {
        HttpChatApi bound = new HttpChatApi(wire, clock);
        ChatRepository repository = new ChatRepository(bound, Runnable::run, Runnable::run, clock);
        SessionScope active = repository.activateSession(USER); bound.bindSession(active);
        Socket socket = new Socket();
        try (ChatRealtime realtime = new ChatRealtime(repository, active, bound, bound, socket, Runnable::run, clock)) {
            ChatRealtime.Surface first = realtime.open(ROOM), second = realtime.open(ROOM);
            realtime.start(); socket.listener.connected();
            assertEquals("/api/v1/conversations/" + ROOM, wire.request.path);
            wire.respond(envelope(conversation()));
            assertTrue(wire.request.path.endsWith("/messages?limit=30"));
            wire.respond(envelope(new JSONObject().put("items", new JSONArray().put(message())).put("nextCursor", JSONObject.NULL)));
            assertEquals(1, repository.conversation(active, ROOM).snapshot().messages.size());
            wire.respond(envelope(cursor(1, 0)));
            first.close(); assertFalse(socket.commands.contains("conversation.unsubscribe"));
            socket.listener.disconnected(new ChatFailure("NETWORK_ERROR")); socket.listener.connected();
            assertEquals("/api/v1/conversations/" + ROOM, wire.request.path);
            assertEquals(2, Collections.frequency(socket.commands, "conversation.subscribe"));
            var old = wire.callback;
            second.close(); assertEquals(1, Collections.frequency(socket.commands, "conversation.unsubscribe"));
            int starts = wire.starts;
            old.onSuccess(new HttpTransport.Response(200, envelope(conversation()).toString()));
            assertEquals(starts, wire.starts); // No stale metadata response starts another history fetch.
        } finally { repository.close(); bound.close(); }
    }
    @Test public void decodedWireEventsUseExistingDedupLeasesAndRevocation() throws Exception {
        HttpChatApi bound = new HttpChatApi(wire, clock);
        ChatRepository repository = new ChatRepository(bound, Runnable::run, Runnable::run, clock);
        SessionScope active = repository.activateSession(USER); bound.bindSession(active);
        Socket socket = new Socket();
        try (ChatRealtime realtime = new ChatRealtime(repository, active, bound, bound, socket, Runnable::run, clock)) {
            ChatRealtime.Surface first = realtime.open(ROOM), second = realtime.open(ROOM);
            List<RealtimePorts.Event> observed = new ArrayList<>(); realtime.addEventListener(observed::add);
            realtime.start(); socket.listener.connected(); wire.respond(envelope(conversation()));
            wire.respond(envelope(new JSONObject().put("items", new JSONArray()).put("nextCursor", JSONObject.NULL)));
            JSONObject source = ChatEventJsonTest.fixtures().getJSONObject(0);
            socket.listener.event(ChatEventJson.decode(source, ChatEventJsonTest.SESSION));
            assertEquals(1, repository.conversation(active, ROOM).snapshot().messages.size());
            assertTrue(wire.request.path.endsWith("/receipts"));
            int starts = wire.starts;
            socket.listener.event(ChatEventJson.decode(source, ChatEventJsonTest.SESSION));
            assertEquals(starts, wire.starts); assertEquals(1, observed.size());
            first.close(); assertFalse(socket.commands.contains("conversation.unsubscribe"));
            JSONObject revoked = ChatEventJsonTest.envelope("session.revoked", null,
                    new JSONObject().put("sessionId", USER));
            assertThrows(IllegalArgumentException.class,
                    () -> socket.listener.event(ChatEventJson.decode(revoked, ChatEventJsonTest.SESSION)));
            assertTrue(repository.isActive(active));
            revoked.getJSONObject("data").put("sessionId", ChatEventJsonTest.SESSION);
            socket.listener.event(ChatEventJson.decode(revoked, ChatEventJsonTest.SESSION));
            assertFalse(repository.isActive(active)); assertFalse(realtime.isOnline());
            source.put("eventId", USER);
            socket.listener.event(ChatEventJson.decode(source, ChatEventJsonTest.SESSION));
            assertEquals(1, observed.size()); second.close();
        } finally { repository.close(); bound.close(); }
    }
    @Test public void actualMetadataDenialRevokesCachedRoomBeforeCatchUp() throws Exception {
        HttpChatApi bound = new HttpChatApi(wire, clock);
        ChatRepository repository = new ChatRepository(bound, Runnable::run, Runnable::run, clock);
        SessionScope active = repository.activateSession(USER); bound.bindSession(active);
        Socket socket = new Socket();
        try (ChatRealtime realtime = new ChatRealtime(repository, active, bound, bound, socket, Runnable::run, clock)) {
            var chat = repository.conversation(active, ROOM); chat.saveDraft("private");
            realtime.open(ROOM); realtime.start(); socket.listener.connected();
            wire.callback.onSuccess(new HttpTransport.Response(403,
                    "{\"requestId\":\"denied\",\"error\":{\"code\":\"ACCESS_DENIED\"}}"));
            assertFalse(chat.snapshot().active); assertEquals("", chat.snapshot().draft);
            assertEquals(1, wire.starts); // Authorization failure cannot launch catch-up.
        } finally { repository.close(); bound.close(); }
    }
}
