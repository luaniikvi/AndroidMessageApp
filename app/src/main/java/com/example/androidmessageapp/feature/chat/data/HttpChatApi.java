package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.*;
import com.example.androidmessageapp.core.contracts.ApiError;
import com.example.androidmessageapp.core.contracts.HttpTransport;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.feature.chat.data.remote.RealtimePorts;
import java.net.URLEncoder;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** One repository activation. Supply HttpTransportAdapter.forCurrentSession(), never a global
 * current-account transport. Close alongside the repository on logout/replacement/revocation. */
public final class HttpChatApi implements ChatApi, ChatFileApi, ChatActions.Api, RealtimePorts.Http, AutoCloseable {
    private final HttpTransport transport;
    private SessionScope scope;
    private final Clock clock;
    private final Set<Pending<?>> pending = new HashSet<>();
    private boolean closed;

    public HttpChatApi(HttpTransport sessionTransport, SessionScope scope, Clock clock) {
        this(sessionTransport, clock);
        bindSession(scope);
    }

    /** Construct before ChatRepository, then bind its activateSession() result once. */
    public HttpChatApi(HttpTransport sessionTransport, Clock clock) {
        transport = Objects.requireNonNull(sessionTransport);
        this.clock = Objects.requireNonNull(clock);
    }

    public synchronized void bindSession(SessionScope session) {
        if (closed || scope != null) throw new IllegalStateException("Chat session already bound or closed");
        scope = Objects.requireNonNull(session);
    }

    /** Reauthorize on every reconnect; use the shared domain decoder for fresh metadata.
     * ChatRealtime only needs the authorization result, so no second metadata cache is kept. */
    @Override public Subscription conversation(SessionScope session, String id, Callback<Boolean> callback) {
        String room = ChatValues.id(id);
        return start(session, "GET", "/api/v1/conversations/" + room, null, data -> {
            Conversation value = new Conversation(data);
            if (!room.equalsIgnoreCase(value.id)) throw new JSONException("Wrong conversation");
            return true;
        }, callback);
    }

    @Override public Subscription message(SessionScope session, String id, Callback<ChatMessage> callback) {
        String messageId = ChatValues.id(id);
        return start(session, "GET", "/api/v1/messages/" + messageId, null, data -> {
            ChatMessage value = MessageJson.message(data);
            if (!messageId.equals(value.id)) throw new JSONException("Wrong message");
            // ChatRealtime additionally checks the requesting room before applying this projection.
            return value;
        }, callback);
    }

    @Override public Subscription receipts(SessionScope session, String id, long delivered, long read,
            Callback<RealtimePorts.Receipt> callback) {
        String room = ChatValues.id(id);
        if (delivered < 0 || read < 0 || delivered > ChatMessage.MAX_SEQ || read > ChatMessage.MAX_SEQ
                || Math.max(delivered, read) == 0) throw new IllegalArgumentException("Invalid receipt cursor");
        JSONObject body = new JSONObject();
        // The server rejects zero cursors. Omit zero, and let READ raise DELIVERED atomically.
        if (delivered > 0) put(body, "deliveredUpToSeq", delivered);
        if (read > 0) put(body, "readUpToSeq", read);
        return start(session, "PUT", "/api/v1/conversations/" + room + "/receipts", body, data -> {
            RealtimePorts.Receipt value = new RealtimePorts.Receipt(MessageJson.string(data, "conversationId"),
                    MessageJson.string(data, "userId"), MessageJson.number(data, "deliveredUpToSeq"),
                    MessageJson.number(data, "readUpToSeq"));
            Instant.parse(MessageJson.string(data, "updatedAt"));
            if (!room.equals(value.conversationId) || !session.userId.equals(value.userId)
                    || value.delivered < Math.max(delivered, read) || value.read < read)
                throw new JSONException("Wrong receipt cursor");
            return value;
        }, callback);
    }

    @Override public Subscription sendText(SessionScope session, String conversationId,
            SendTextRequest request, Callback<ChatMessage> callback) {
        JSONObject body = body(request.clientMessageId, "TEXT", request.text, request.replyToMessageId);
        return start(session, "POST", messages(conversationId), body, data -> {
            ChatMessage message = inConversation(MessageJson.message(data), conversationId);
            if (!request.clientMessageId.equals(message.clientMessageId) || !scope.userId.equals(message.senderId))
                throw new JSONException("Unexpected send result");
            return message;
        }, callback);
    }

    @Override public Subscription sendFile(SessionScope session, String conversationId,
            SendFileRequest request, Callback<ChatMessage> callback) {
        JSONObject body = body(request.clientMessageId, "FILE", request.text, request.replyToMessageId);
        put(body, "attachmentIds", new JSONArray(request.attachmentIds));
        return start(session, "POST", messages(conversationId), body, data -> {
            ChatMessage message = inConversation(MessageJson.message(data), conversationId);
            if (!request.clientMessageId.equals(message.clientMessageId) || !scope.userId.equals(message.senderId))
                throw new JSONException("Unexpected send result");
            return message;
        }, callback);
    }

    @Override public Subscription history(SessionScope session, String conversationId, String before,
            int limit, Callback<MessagePage> callback) {
        return page(session, conversationId, messages(conversationId) + "?limit=" + limit(limit)
                + query("before", before), callback);
    }

    @Override public Subscription search(SessionScope session, String conversationId, String query,
            String cursor, int limit, Callback<MessagePage> callback) {
        Objects.requireNonNull(query);
        return page(session, conversationId, messages(conversationId) + "/search?q=" + encode(query)
                + "&limit=" + limit(limit) + query("cursor", cursor), callback);
    }

    @Override public Subscription pins(SessionScope session, String conversationId, String cursor,
            int limit, Callback<MessagePage> callback) {
        // Pins ignore the visible window: the server returns the conversation's whole pin list
        // (newest first), so a pin on an older page is still reachable.
        return page(session, conversationId, "/api/v1/conversations/" + ChatValues.id(conversationId)
                + "/pins?limit=" + limit(limit) + query("cursor", cursor), callback, true);
    }

    private Subscription page(SessionScope session, String conversationId, String path, Callback<MessagePage> callback) {
        return page(session, conversationId, path, callback, false);
    }

    private Subscription page(SessionScope session, String conversationId, String path,
            Callback<MessagePage> callback, boolean descending) {
        return start(session, "GET", path, null, data -> {
            MessagePage page = MessageJson.page(data);
            Set<String> ids = new HashSet<>();
            long previous = descending ? ChatMessage.MAX_SEQ + 1 : 0;
            for (ChatMessage message : page.items) {
                inConversation(message, conversationId);
                if (!ids.add(message.id)) throw new JSONException("Duplicate message");
                // Pins/search arrive newest-first; history arrives oldest-first.
                if (descending ? message.seq >= previous : message.seq <= previous) {
                    throw new JSONException("Invalid page order");
                }
                previous = message.seq;
            }
            return page;
        }, callback);
    }

    @Override public Subscription execute(SessionScope session, ChatActions.Command command,
            Callback<ChatMessage> callback) {
        Objects.requireNonNull(command);
        String messagePath = "/api/v1/messages/" + command.messageId;
        if (command.kind == ChatActions.Kind.RECALL) {
            return start(session, "POST", messagePath + "/recall", new JSONObject(), data -> {
                ChatMessage message = actionMessage(data, command);
                if (!message.recalled) throw new JSONException("Expected recall");
                return message;
            }, callback);
        }
        if (command.kind == ChatActions.Kind.FORWARD) {
            JSONObject body = new JSONObject();
            put(body, "targetConversationId", command.targetConversationId);
            put(body, "clientMessageId", command.clientMessageId);
            return start(session, "POST", messagePath + "/forward", body, data -> {
                ChatMessage message = inConversation(MessageJson.message(data), command.targetConversationId);
                if (!command.clientMessageId.equals(message.clientMessageId)
                        || !session.userId.equals(message.senderId) || !message.forwarded)
                    throw new JSONException("Unexpected forward result");
                return message;
            }, callback);
        }
        boolean pin = command.kind == ChatActions.Kind.PIN || command.kind == ChatActions.Kind.UNPIN;
        boolean add = command.kind == ChatActions.Kind.PIN || command.kind == ChatActions.Kind.REACT;
        String path = pin ? "/api/v1/conversations/" + command.conversationId + "/pins/" + command.messageId
                : messagePath + "/reactions/" + command.emoji;
        Pending<ChatMessage> call = open(session, callback);
        if (call == null) return Subscription.NONE;
        // Android can frame an empty DELETE without a media type, which Fastify rejects with 415.
        JSONObject body = add || !pin ? new JSONObject() : null;
        dispatch(call, add ? "PUT" : "DELETE", path, body, data -> {
            if (!command.messageId.equals(MessageJson.string(data, "messageId")))
                throw new JSONException("Wrong action projection");
            if (pin) {
                Object pinned = data.get("pinned");
                if (!(pinned instanceof Boolean) || ((Boolean) pinned) != add)
                    throw new JSONException("Invalid pin projection");
            } else {
                JSONArray reactions = data.getJSONArray("reactions");
                for (int i = 0; i < reactions.length(); i++) MessageJson.reaction(reactions.getJSONObject(i));
            }
            return data;
        }, ignored -> dispatch(call, "GET", messagePath, null,
                data -> actionMessage(data, command), value -> call.finish(value, null)));
        return call;
    }

    private static ChatMessage actionMessage(JSONObject data, ChatActions.Command command) throws JSONException {
        ChatMessage message = inConversation(MessageJson.message(data), command.conversationId);
        if (!command.messageId.equals(message.id)) throw new JSONException("Wrong message");
        return message;
    }

    private <T> Subscription start(SessionScope expected, String method, String path,
            JSONObject body, Decoder<T> decoder, Callback<T> callback) {
        Pending<T> call = open(expected, callback);
        if (call == null) return Subscription.NONE;
        dispatch(call, method, path, body, decoder, value -> call.finish(value, null));
        return call;
    }

    private <T> Pending<T> open(SessionScope expected, Callback<T> callback) {
        Pending<T> call = new Pending<>(callback);
        boolean active;
        synchronized (this) {
            active = !closed && scope != null && scope == expected && scope.valid();
            if (active) pending.add(call);
        }
        if (!active) {
            callback.onFailure(new ChatFailure("SESSION_REVOKED")); return null;
        }
        return call;
    }

    private <T, R> void dispatch(Pending<T> call, String method, String path, JSONObject body,
            Decoder<R> decoder, java.util.function.Consumer<R> success) {
        long stage = call.prepare();
        if (stage == 0) return;
        com.example.androidmessageapp.core.contracts.Subscription handle = transport.execute(
                new HttpTransport.Request(method, path, body == null ? null : body.toString()),
                HttpTransport.SessionPolicy.AUTHENTICATED,
                new com.example.androidmessageapp.core.contracts.Callback<HttpTransport.Response>() {
                    @Override public void onSuccess(HttpTransport.Response response) {
                        if (!call.claim(stage)) return;
                        R value = null;
                        ChatFailure failure = null;
                        try {
                            JSONObject envelope = new JSONObject(response.body);
                            MessageJson.string(envelope, "requestId");
                            if (response.statusCode < 200 || response.statusCode >= 300) {
                                String code = MessageJson.string(envelope.getJSONObject("error"), "code");
                                String retry = null;
                                for (java.util.Map.Entry<String, String> header : response.headers.entrySet())
                                    if ("Retry-After".equalsIgnoreCase(header.getKey())) retry = header.getValue();
                                failure = new ChatFailure(code, retryAt(retry));
                            } else { value = decoder.decode(envelope.getJSONObject("data")); }
                        } catch (Exception invalid) { failure = new ChatFailure("INVALID_RESPONSE"); }
                        if (failure != null) call.finish(null, failure); else success.accept(value);
                    }
                    @Override public void onError(ApiError error) {
                        if (!call.claim(stage)) return;
                        call.finish(null, new ChatFailure("OFFLINE".equals(error.code) ? "NETWORK_ERROR" : error.code,
                                error.retryAfterMillis > 0 ? clock.instant().plusMillis(error.retryAfterMillis) : null));
                    }
                });
        call.install(stage, handle);
    }

    private final class Pending<T> implements Subscription {
        final Callback<T> callback;
        com.example.androidmessageapp.core.contracts.Subscription handle;
        boolean done;
        long stage;
        boolean responded;
        Pending(Callback<T> callback) { this.callback = Objects.requireNonNull(callback); }
        long prepare() {
            synchronized (HttpChatApi.this) {
                if (done || closed) return 0;
                responded = false;
                return ++stage;
            }
        }
        boolean claim(long expectedStage) {
            synchronized (HttpChatApi.this) {
                if (done || closed || stage != expectedStage || responded) return false;
                responded = true;
                return true;
            }
        }
        void install(long expectedStage, com.example.androidmessageapp.core.contracts.Subscription value) {
            boolean cancel;
            com.example.androidmessageapp.core.contracts.Subscription previous = null;
            synchronized (HttpChatApi.this) {
                cancel = done || closed || stage != expectedStage;
                if (!cancel) { previous = handle; handle = value; }
            }
            if (previous != null) previous.close();
            if (cancel) value.close();
        }
        void finish(T value, ChatFailure failure) {
            synchronized (HttpChatApi.this) {
                if (done || closed) return;
                done = true; pending.remove(this);
            }
            // Repository callbacks take their own monitor; never call them under this one.
            if (failure == null) callback.onSuccess(value); else callback.onFailure(failure);
        }
        @Override public void close() {
            com.example.androidmessageapp.core.contracts.Subscription cancel;
            synchronized (HttpChatApi.this) {
                done = true; pending.remove(this);
                cancel = handle; handle = null;
            }
            if (cancel != null) cancel.close();
        }
    }

    @Override public void close() {
        Set<Pending<?>> previous;
        synchronized (this) { closed = true; previous = new HashSet<>(pending); }
        for (Pending<?> call : previous) call.close();
    }

    private Instant retryAt(String header) {
        if (header == null) return null;
        try { return clock.instant().plusSeconds(Math.max(0, Long.parseLong(header.trim()))); }
        catch (RuntimeException invalid) {
            try {
                Instant at = ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                return clock.instant().plus(Duration.between(clock.instant(), at).isNegative() ? Duration.ZERO
                        : Duration.between(clock.instant(), at));
            } catch (RuntimeException ignored) { return null; }
        }
    }
    private interface Decoder<T> { T decode(JSONObject data) throws Exception; }
    private static ChatMessage inConversation(ChatMessage value, String conversationId) throws JSONException {
        if (!value.conversationId.equals(ChatValues.id(conversationId))) throw new JSONException("Wrong conversation");
        return value;
    }
    private static String messages(String id) { return "/api/v1/conversations/" + ChatValues.id(id) + "/messages"; }
    private static String encode(String value) {
        try { return URLEncoder.encode(value, "UTF-8"); }
        catch (java.io.UnsupportedEncodingException impossible) { throw new AssertionError(impossible); }
    }
    private static String query(String key, String value) { return value == null ? "" : "&" + key + "=" + encode(value); }
    private static int limit(int value) {
        if (value < 1 || value > 100) throw new IllegalArgumentException("Invalid page size");
        return value;
    }
    private static JSONObject body(String id, String type, String text, String reply) {
        JSONObject body = new JSONObject();
        put(body, "clientMessageId", id); put(body, "type", type);
        if (text != null) put(body, "text", text);
        if (reply != null) put(body, "replyToMessageId", reply);
        return body;
    }
    private static void put(JSONObject body, String key, Object value) {
        try { body.put(key, value); } catch (JSONException impossible) { throw new IllegalArgumentException("Invalid request"); }
    }
}
