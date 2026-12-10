package com.example.androidmessageapp.chat.data;

import com.example.androidmessageapp.chat.models.*;
import com.example.androidmessageapp.foundation.contracts.ApiError;
import com.example.androidmessageapp.foundation.contracts.HttpTransport;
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
public final class HttpChatApi implements ChatApi, ChatFileApi, AutoCloseable {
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

    private Subscription page(SessionScope session, String conversationId, String path, Callback<MessagePage> callback) {
        return start(session, "GET", path, null, data -> {
            MessagePage page = MessageJson.page(data);
            Set<String> ids = new HashSet<>();
            for (ChatMessage message : page.items) {
                inConversation(message, conversationId);
                if (!ids.add(message.id)) throw new JSONException("Duplicate message");
            }
            return page;
        }, callback);
    }

    private <T> Subscription start(SessionScope expected, String method, String path,
            JSONObject body, Decoder<T> decoder, Callback<T> callback) {
        Pending<T> call = new Pending<>(callback);
        boolean active;
        synchronized (this) {
            active = !closed && scope != null && scope == expected;
            if (active) pending.add(call);
        }
        if (!active) {
            callback.onFailure(new ChatFailure("SESSION_REVOKED")); return Subscription.NONE;
        }
        com.example.androidmessageapp.foundation.contracts.Subscription handle = transport.execute(
                new HttpTransport.Request(method, path, body == null ? null : body.toString()),
                HttpTransport.SessionPolicy.AUTHENTICATED,
                new com.example.androidmessageapp.foundation.contracts.Callback<HttpTransport.Response>() {
                    @Override public void onSuccess(HttpTransport.Response response) {
                        T value = null;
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
                        call.finish(value, failure);
                    }
                    @Override public void onError(ApiError error) {
                        call.finish(null, new ChatFailure("OFFLINE".equals(error.code) ? "NETWORK_ERROR" : error.code,
                                error.retryAfterMillis > 0 ? clock.instant().plusMillis(error.retryAfterMillis) : null));
                    }
                });
        call.install(handle);
        return call;
    }

    private final class Pending<T> implements Subscription {
        final Callback<T> callback;
        com.example.androidmessageapp.foundation.contracts.Subscription handle;
        boolean done;
        Pending(Callback<T> callback) { this.callback = Objects.requireNonNull(callback); }
        void install(com.example.androidmessageapp.foundation.contracts.Subscription value) {
            boolean cancel;
            synchronized (HttpChatApi.this) { cancel = done; if (!cancel) handle = value; }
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
            com.example.androidmessageapp.foundation.contracts.Subscription cancel;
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
