package com.example.androidmessageapp.chat;

import com.example.androidmessageapp.chat.data.*;
import com.example.androidmessageapp.chat.models.*;
import com.example.androidmessageapp.foundation.contracts.HttpTransport;
import com.example.androidmessageapp.foundation.contracts.ApiError;
import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class HttpChatApiTest {
    static final String USER = "00000000-0000-4000-8000-000000000001";
    static final String ROOM = "00000000-0000-4000-8000-000000000010";
    final SessionScope scope = new SessionScope(USER, 1);
    final Wire wire = new Wire();
    final Instant now = Instant.parse("2026-12-11T00:00:00Z");
    final HttpChatApi api = new HttpChatApi(wire, scope, Clock.fixed(now, ZoneOffset.UTC));
    static class Result<T> implements ChatApi.Callback<T> {
        T value; ChatFailure failure; int calls;
        public void onSuccess(T value) { this.value = value; calls++; }
        public void onFailure(ChatFailure failure) { this.failure = failure; calls++; }
    }
    static class Wire implements HttpTransport {
        Request request;
        com.example.androidmessageapp.foundation.contracts.Callback<Response> callback;
        int starts, cancellations;
        boolean synchronous;
        public com.example.androidmessageapp.foundation.contracts.Subscription execute(Request request,
                SessionPolicy policy, com.example.androidmessageapp.foundation.contracts.Callback<Response> callback) {
            assertEquals(SessionPolicy.AUTHENTICATED, policy);
            this.request = request; this.callback = callback; starts++;
            if (synchronous) callback.onError(new ApiError("SESSION_REVOKED", 0, null));
            return () -> cancellations++;
        }
        void respond(JSONObject body) { callback.onSuccess(new Response(200, body.toString())); }
    }
    static JSONArray fixtures() throws Exception {
        try (java.io.InputStream stream = HttpChatApiTest.class.getResourceAsStream("/responses.json")) {
            assertNotNull(stream);
            return new JSONArray(new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        }
    }
    static JSONObject message() throws Exception { return fixtures().getJSONObject(0).getJSONObject("body").getJSONObject("data"); }
    static JSONObject envelope(JSONObject data) throws Exception { return new JSONObject().put("requestId", "test").put("data", data); }
    static JSONObject page(JSONObject message) throws Exception {
        return envelope(new JSONObject().put("items", new JSONArray().put(message)).put("nextCursor", " x+/? "));
    }

    @Test public void decodesPublishedMessageAndPageFixtures() throws Exception {
        JSONArray fixtures = fixtures(); int messages = 0, pages = 0;
        for (int i = 0; i < fixtures.length(); i++) {
            JSONObject fixture = fixtures.getJSONObject(i);
            if (fixture.getInt("status") >= 300) continue;
            JSONObject data = fixture.getJSONObject("body").optJSONObject("data");
            if (data == null) continue; // Device deletion returns data:null, not a Message.
            if (data.has("clientMessageId")) { MessageJson.message(data); messages++; }
            if (data.has("items")) { MessageJson.page(data); pages++; }
        }
        assertEquals(7, messages); assertEquals(4, pages);
    }
    @Test public void sendsExactTextAndFileBodies() throws Exception {
        JSONObject message = message(); String client = message.getString("clientMessageId");
        Result<ChatMessage> result = new Result<>();
        api.sendText(scope, ROOM, new SendTextRequest(client, "hello", null), result);
        assertEquals("POST", wire.request.method);
        assertEquals("/api/v1/conversations/" + ROOM + "/messages", wire.request.path);
        JSONObject body = new JSONObject(wire.request.jsonBody);
        assertEquals(3, body.length()); assertEquals("hello", body.getString("text"));
        wire.respond(envelope(message)); assertEquals(client, result.value.clientMessageId);
        api.sendFile(scope, ROOM, new SendFileRequest(client, Collections.singletonList(ROOM), null, ROOM), new Result<>());
        body = new JSONObject(wire.request.jsonBody);
        assertEquals("FILE", body.getString("type")); assertFalse(body.has("text"));
        assertEquals(ROOM, body.getString("replyToMessageId"));
        assertEquals(ROOM, body.getJSONArray("attachmentIds").getString(0));
    }
    @Test public void encodesOpaqueCursorsAndUnicodeSearch() throws Exception {
        Result<MessagePage> result = new Result<>();
        api.history(scope, ROOM, " x+/? ", 30, result);
        assertTrue(wire.request.path.endsWith("?limit=30&before=+x%2B%2F%3F+"));
        wire.respond(page(message())); assertEquals(" x+/? ", result.value.nextCursor);
        api.search(scope, ROOM, "a & đ", "?+", 1, new Result<>());
        assertTrue(wire.request.path.endsWith("/search?q=a+%26+%C4%91&limit=1&cursor=%3F%2B"));
    }
    @Test public void rejectsMalformedAndCrossConversationResponses() throws Exception {
        Object[] invalid = {"1", 1.5, 9007199254740992L, JSONObject.NULL};
        for (Object seq : invalid) {
            Result<MessagePage> result = new Result<>();
            api.history(scope, ROOM, null, 30, result);
            wire.respond(page(message().put("seq", seq)));
            assertEquals("INVALID_RESPONSE", result.failure.code);
        }
        Result<MessagePage> result = new Result<>();
        api.history(scope, ROOM, null, 30, result);
        wire.respond(page(message().put("conversationId", USER)));
        assertEquals("INVALID_RESPONSE", result.failure.code);
        Result<ChatMessage> send = new Result<>();
        api.sendText(scope, ROOM, new SendTextRequest(ROOM, "hello", null), send);
        wire.respond(envelope(message())); assertEquals("INVALID_RESPONSE", send.failure.code);
    }
    @Test public void preservesRateLimitAndTransportErrorsWithoutPrivateMessages() throws Exception {
        Result<MessagePage> result = new Result<>();
        api.history(scope, ROOM, null, 30, result);
        wire.callback.onSuccess(new HttpTransport.Response(429,
                "{\"requestId\":\"rate\",\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"private\"}}",
                Collections.singletonMap("retry-after", "9")));
        assertEquals("RATE_LIMITED", result.failure.code); assertEquals(now.plusSeconds(9), result.failure.retryAt);
        Result<MessagePage> offline = new Result<>();
        api.history(scope, ROOM, null, 30, offline);
        wire.callback.onError(new ApiError("OFFLINE", 0, null));
        assertEquals("NETWORK_ERROR", offline.failure.code); assertTrue(offline.failure.canRetryAt(now));
    }
    @Test public void cancelsAndFencesLateDuplicateCallbacks() throws Exception {
        Result<MessagePage> result = new Result<>();
        Subscription request = api.history(scope, ROOM, null, 30, result);
        request.close(); request.close(); wire.respond(page(message()));
        assertEquals(1, wire.cancellations); assertEquals(0, result.calls);
        api.history(scope, ROOM, null, 30, result);
        wire.respond(page(message())); wire.respond(page(message()));
        assertEquals(1, result.calls);
    }
    @Test public void rejectsOldScopeAndClosesInFlightRequests() throws Exception {
        Result<MessagePage> result = new Result<>();
        api.history(new SessionScope(USER, 1), ROOM, null, 30, result);
        assertEquals("SESSION_REVOKED", result.failure.code); assertEquals(0, wire.starts);
        Result<MessagePage> pending = new Result<>();
        api.history(scope, ROOM, null, 30, pending); api.close(); api.close();
        wire.respond(page(message())); assertEquals(0, pending.calls); assertEquals(1, wire.cancellations);
        api.history(scope, ROOM, null, 30, result); assertEquals(1, wire.starts);
    }
    @Test public void handlesSynchronousFailureBeforeHandleInstallation() {
        wire.synchronous = true;
        Result<MessagePage> result = new Result<>();
        api.history(scope, ROOM, null, 30, result);
        assertEquals("SESSION_REVOKED", result.failure.code); assertEquals(1, result.calls);
        assertEquals(1, wire.cancellations);
    }
    @Test public void bindsRepositoryActivationOnceWithoutConstructionCycle() throws Exception {
        Clock clock = Clock.fixed(now, ZoneOffset.UTC);
        HttpChatApi adapter = new HttpChatApi(wire, clock);
        ChatRepository repository = new ChatRepository(adapter, Runnable::run, Runnable::run, clock);
        SessionScope active = repository.activateSession(USER);
        adapter.bindSession(active);
        Result<MessagePage> result = new Result<>();
        adapter.history(active, ROOM, null, 30, result);
        wire.respond(page(message())); assertNotNull(result.value);
        try { adapter.bindSession(repository.activateSession(USER)); fail(); }
        catch (IllegalStateException expected) { }
        repository.close(); adapter.close();
    }
}
