package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.model.*;
import com.example.androidmessageapp.core.contracts.HttpTransport;
import com.example.androidmessageapp.core.contracts.Callback;
import com.example.androidmessageapp.core.contracts.ApiError;
import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.androidmessageapp.feature.chat.HttpChatApiTest.*;

public class HttpChatActionsTest {
    final SessionScope scope = new SessionScope(USER, 1);
    final ActionWire wire = new ActionWire();
    final HttpChatApi api = new HttpChatApi(wire, scope, Clock.systemUTC());
    static class ActionWire implements HttpTransport {
        final List<Request> requests = new ArrayList<>();
        final List<Callback<Response>> callbacks = new ArrayList<>();
        final List<Integer> cancelled = new ArrayList<>();
        final Queue<JSONObject> immediate = new ArrayDeque<>();
        public com.example.androidmessageapp.core.contracts.Subscription execute(Request request,
                SessionPolicy policy, Callback<Response> callback) {
            assertEquals(SessionPolicy.AUTHENTICATED, policy);
            int index = requests.size(); requests.add(request); callbacks.add(callback);
            if (!immediate.isEmpty()) respond(index, immediate.remove());
            return () -> cancelled.add(index);
        }
        void respond(int index, JSONObject data) {
            try { callbacks.get(index).onSuccess(new Response(200,
                    new JSONObject().put("requestId", "actions-test").put("data", data).toString())); }
            catch (JSONException invalid) { throw new AssertionError(invalid); }
        }
    }
    ChatActions.Command command(ChatActions.Kind kind) throws Exception {
        return ChatActions.command(kind, MessageJson.message(message()), USER, "heart");
    }
    JSONObject projection(ChatActions.Command command) throws Exception {
        JSONObject data = new JSONObject().put("messageId", command.messageId);
        if (command.kind == ChatActions.Kind.PIN || command.kind == ChatActions.Kind.UNPIN)
            data.put("pinned", command.kind == ChatActions.Kind.PIN);
        else data.put("reactions", new JSONArray().put(new JSONObject()
                .put("emoji", "heart").put("count", 1).put("mine", true)));
        return data;
    }

    @Test public void onlyMyMatchingReactionTogglesOffAndCanBeAddedAgain() throws Exception {
        JSONObject heart = new JSONObject().put("emoji", "heart").put("count", 2).put("mine", true);
        JSONObject like = new JSONObject().put("emoji", "like").put("count", 1).put("mine", false);
        ChatMessage current = MessageJson.message(message().put("reactions", new JSONArray().put(heart).put(like)));
        assertEquals(ChatActions.Kind.REACT, ChatActions.toggleReaction(current, "like").kind);
        assertEquals(ChatActions.Kind.REACT, ChatActions.toggleReaction(current, "laugh").kind);
        ChatActions.Command remove = ChatActions.toggleReaction(current, "heart");
        assertEquals(ChatActions.Kind.UNREACT, remove.kind);
        api.execute(scope, remove, new Result<>());
        assertEquals("DELETE", wire.requests.get(0).method);
        assertEquals("{}", wire.requests.get(0).jsonBody);
        assertTrue(wire.requests.get(0).path.endsWith("/reactions/heart"));
        heart.put("mine", false).put("count", 1);
        ChatMessage remaining = MessageJson.message(message().put("reactions", new JSONArray().put(heart)));
        api.execute(scope, ChatActions.toggleReaction(remaining, "heart"), new Result<>());
        assertEquals("PUT", wire.requests.get(1).method);
    }

    @Test public void recallRequiresClearedServerMessage() throws Exception {
        ChatActions.Command command = command(ChatActions.Kind.RECALL);
        Result<ChatMessage> result = new Result<>();
        api.execute(scope, command, result);
        assertEquals("POST", wire.requests.get(0).method);
        assertEquals("/api/v1/messages/" + command.messageId + "/recall", wire.requests.get(0).path);
        assertEquals("{}", wire.requests.get(0).jsonBody);
        wire.respond(0, message().put("recalled", true).put("text", JSONObject.NULL).put("revision", 2));
        assertTrue(result.value.recalled); assertEquals(2, result.value.revision);
        Result<ChatMessage> invalid = new Result<>(); api.execute(scope, command, invalid);
        wire.respond(1, message()); assertEquals("INVALID_RESPONSE", invalid.failure.code);
    }
    @Test public void forwardPreservesRetryKeyAndValidatesTargetActor() throws Exception {
        ChatActions.Command command = command(ChatActions.Kind.FORWARD);
        Result<ChatMessage> result = new Result<>(); api.execute(scope, command, result);
        HttpTransport.Request request = wire.requests.get(0);
        assertEquals("POST", request.method);
        assertEquals("/api/v1/messages/" + command.messageId + "/forward", request.path);
        JSONObject body = new JSONObject(request.jsonBody);
        assertEquals(2, body.length()); assertEquals(USER, body.getString("targetConversationId"));
        assertEquals(command.clientMessageId, body.getString("clientMessageId"));
        JSONObject forwarded = message().put("conversationId", USER).put("forwarded", true)
                .put("clientMessageId", command.clientMessageId);
        wire.respond(0, forwarded); assertTrue(result.value.forwarded);
        api.execute(scope, command, new Result<>());
        assertEquals(request.jsonBody, wire.requests.get(1).jsonBody);
        for (String field : Arrays.asList("conversationId", "clientMessageId", "senderId", "forwarded")) {
            Result<ChatMessage> invalid = new Result<>(); api.execute(scope, command, invalid);
            JSONObject broken = new JSONObject(forwarded.toString());
            broken.put(field, "forwarded".equals(field) ? false : ROOM);
            wire.respond(wire.requests.size() - 1, broken);
            assertEquals(field, "INVALID_RESPONSE", invalid.failure.code);
        }
    }
    @Test public void allProjectionActionsReloadAuthoritativeRevision() throws Exception {
        for (ChatActions.Kind kind : Arrays.asList(ChatActions.Kind.PIN, ChatActions.Kind.UNPIN,
                ChatActions.Kind.REACT, ChatActions.Kind.UNREACT)) {
            ChatActions.Command command = command(kind); int index = wire.requests.size();
            Result<ChatMessage> result = new Result<>(); api.execute(scope, command, result);
            HttpTransport.Request request = wire.requests.get(index);
            boolean add = kind == ChatActions.Kind.PIN || kind == ChatActions.Kind.REACT;
            assertEquals(add ? "PUT" : "DELETE", request.method);
            assertEquals(kind == ChatActions.Kind.UNPIN ? null : "{}", request.jsonBody);
            assertEquals(kind == ChatActions.Kind.PIN || kind == ChatActions.Kind.UNPIN
                    ? "/api/v1/conversations/" + ROOM + "/pins/" + command.messageId
                    : "/api/v1/messages/" + command.messageId + "/reactions/heart", request.path);
            wire.respond(index, projection(command)); assertEquals(0, result.calls);
            assertEquals("GET", wire.requests.get(index + 1).method);
            assertEquals("/api/v1/messages/" + command.messageId, wire.requests.get(index + 1).path);
            // A concurrent change may already have reversed the pin. Trust GET's revision/state.
            wire.respond(index + 1, message().put("revision", 9));
            assertEquals(9, result.value.revision); assertEquals(1, result.calls);
        }
    }
    @Test public void malformedProjectionNeverStartsReload() throws Exception {
        ChatActions.Command pin = command(ChatActions.Kind.PIN);
        List<JSONObject> invalid = Arrays.asList(projection(pin).put("messageId", USER),
                projection(pin).put("pinned", "true"), projection(pin).put("pinned", false));
        for (JSONObject data : invalid) {
            Result<ChatMessage> result = new Result<>(); int index = wire.requests.size();
            api.execute(scope, pin, result); wire.respond(index, data);
            assertEquals("INVALID_RESPONSE", result.failure.code); assertEquals(index + 1, wire.requests.size());
        }
        ChatActions.Command react = command(ChatActions.Kind.REACT);
        Result<ChatMessage> result = new Result<>(); int index = wire.requests.size();
        api.execute(scope, react, result);
        wire.respond(index, projection(react).put("reactions", new JSONArray().put(new JSONObject()
                .put("emoji", "heart").put("count", "1").put("mine", true))));
        assertEquals("INVALID_RESPONSE", result.failure.code); assertEquals(index + 1, wire.requests.size());
    }
    @Test public void reloadRejectsWrongMessageAndWrongRoom() throws Exception {
        for (String field : Arrays.asList("id", "conversationId")) {
            ChatActions.Command command = command(ChatActions.Kind.PIN); int index = wire.requests.size();
            Result<ChatMessage> result = new Result<>(); api.execute(scope, command, result);
            wire.respond(index, projection(command)); wire.respond(index + 1, message().put(field, USER));
            assertEquals("INVALID_RESPONSE", result.failure.code);
        }
    }
    @Test public void cancellationAndLogoutFenceBothStages() throws Exception {
        ChatActions.Command command = command(ChatActions.Kind.PIN);
        Result<ChatMessage> first = new Result<>(); Subscription cancelled = api.execute(scope, command, first);
        cancelled.close(); cancelled.close(); wire.respond(0, projection(command));
        assertEquals(1, wire.requests.size()); assertEquals(0, first.calls);
        Result<ChatMessage> second = new Result<>(); Subscription reload = api.execute(scope, command, second);
        wire.respond(1, projection(command)); reload.close(); reload.close(); wire.respond(2, message());
        assertEquals(0, second.calls); assertEquals(1, Collections.frequency(wire.cancelled, 2));
        Result<ChatMessage> third = new Result<>(); api.execute(scope, command, third);
        wire.respond(3, projection(command)); api.close(); wire.respond(4, message());
        assertEquals(0, third.calls); assertTrue(wire.cancelled.contains(4));
        Result<ChatMessage> rejected = new Result<>(); api.execute(scope, command, rejected);
        assertEquals("SESSION_REVOKED", rejected.failure.code); assertEquals(5, wire.requests.size());
    }
    @Test public void oldScopeAndDuplicateMutationCannotStartExtraReloads() throws Exception {
        ChatActions.Command command = command(ChatActions.Kind.REACT);
        Result<ChatMessage> stale = new Result<>(); api.execute(new SessionScope(USER, 1), command, stale);
        assertEquals("SESSION_REVOKED", stale.failure.code); assertEquals(0, wire.requests.size());
        Result<ChatMessage> result = new Result<>(); api.execute(scope, command, result);
        wire.respond(0, projection(command)); wire.respond(0, projection(command));
        wire.callbacks.get(0).onError(new ApiError("OFFLINE", 0, null));
        assertEquals(2, wire.requests.size()); assertEquals(0, result.calls);
        wire.respond(1, message()); wire.respond(1, message()); assertEquals(1, result.calls);
    }
    @Test public void synchronousMutationCannotOverwriteReloadCancellationHandle() throws Exception {
        ChatActions.Command command = command(ChatActions.Kind.PIN);
        wire.immediate.add(projection(command));
        Result<ChatMessage> result = new Result<>(); Subscription request = api.execute(scope, command, result);
        assertEquals(2, wire.requests.size()); assertTrue(wire.cancelled.contains(0));
        request.close(); wire.respond(1, message());
        assertTrue(wire.cancelled.contains(1)); assertEquals(0, result.calls);
    }
    @Test public void synchronousBothStagesDeliverExactlyOnce() throws Exception {
        ChatActions.Command command = command(ChatActions.Kind.PIN);
        wire.immediate.add(projection(command)); wire.immediate.add(message().put("revision", 4));
        Result<ChatMessage> result = new Result<>(); api.execute(scope, command, result);
        assertEquals(4, result.value.revision); assertEquals(1, result.calls);
        assertEquals(Arrays.asList(1, 0), wire.cancelled);
    }
    @Test public void mutationAndReloadErrorsPropagateWithoutOptimisticSuccess() throws Exception {
        ChatActions.Command command = command(ChatActions.Kind.PIN);
        Result<ChatMessage> denied = new Result<>(); api.execute(scope, command, denied);
        wire.callbacks.get(0).onSuccess(new HttpTransport.Response(403,
                "{\"requestId\":\"deny\",\"error\":{\"code\":\"ACCESS_DENIED\"}}"));
        assertEquals("ACCESS_DENIED", denied.failure.code); assertEquals(1, wire.requests.size());
        Result<ChatMessage> failed = new Result<>(); api.execute(scope, command, failed);
        wire.respond(1, projection(command));
        wire.callbacks.get(2).onError(new ApiError("SESSION_REVOKED", 0, null));
        assertEquals("SESSION_REVOKED", failed.failure.code); assertEquals(1, failed.calls);
    }
}
