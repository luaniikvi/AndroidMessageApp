package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.data.ChatApi;
import com.example.androidmessageapp.feature.chat.data.ChatFailure;
import com.example.androidmessageapp.feature.chat.data.SessionScope;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.MessagePage;
import com.example.androidmessageapp.feature.chat.model.SendTextRequest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Typed contract fake. Deliberately permits delivery after close to test cancellation races. */
final class FakeChatApi implements ChatApi {
    final List<Call<ChatMessage>> sends = new ArrayList<>();
    final List<Call<MessagePage>> history = new ArrayList<>();
    final List<Call<MessagePage>> searches = new ArrayList<>();
    final List<Call<MessagePage>> pins = new ArrayList<>();
    private final Map<String, Saved> saved = new HashMap<>();
    private final Map<String, Long> sequences = new HashMap<>();
    boolean synchronousSend;

    @Override
    public Subscription sendText(SessionScope session, String id, SendTextRequest request,
            Callback<ChatMessage> callback) {
        Call<ChatMessage> call = new Call<>(session, id, null, null, request, callback);
        sends.add(call);
        if (synchronousSend) {
            commit(call, false);
        }
        return call;
    }

    @Override
    public Subscription history(SessionScope session, String id, String before, int limit,
            Callback<MessagePage> callback) {
        checkLimit(limit);
        Call<MessagePage> call = new Call<>(session, id, before, null, null, callback);
        history.add(call);
        return call;
    }

    @Override
    public Subscription pins(SessionScope session, String id, String cursor, int limit,
            Callback<MessagePage> callback) {
        checkLimit(limit);
        Call<MessagePage> call = new Call<>(session, id, cursor, null, null, callback);
        pins.add(call);
        return call;
    }

    @Override
    public Subscription search(SessionScope session, String id, String query, String cursor,
            int limit, Callback<MessagePage> callback) {
        checkLimit(limit);
        Call<MessagePage> call = new Call<>(session, id, cursor, query, null, callback);
        searches.add(call);
        return call;
    }

    /** Models server unique(senderId,clientMessageId), including a timeout AFTER commit. */
    ChatMessage commit(Call<ChatMessage> call, boolean loseResponse) {
        String key = call.session.userId + ":" + call.request.clientMessageId;
        Saved old = saved.get(key);
        if (old != null && (!old.conversationId.equals(call.conversationId)
                || !old.request.text.equals(call.request.text)
                || !Objects.equals(old.request.replyToMessageId, call.request.replyToMessageId))) {
            call.fail("IDEMPOTENCY_CONFLICT");
            return null;
        }
        ChatMessage message;
        if (old == null) {
            long seq = sequences.getOrDefault(call.conversationId, 0L) + 1;
            sequences.put(call.conversationId, seq);
            ChatMessage.ReplyPreview reply = call.request.replyToMessageId == null ? null
                    : new ChatMessage.ReplyPreview(call.request.replyToMessageId,
                            call.session.userId, null, ChatMessage.Type.TEXT, false);
            message = new ChatMessage(UUID.randomUUID().toString(), call.request.clientMessageId,
                    call.conversationId, call.session.userId, seq, ChatMessage.Type.TEXT,
                    call.request.text, Collections.emptyList(), null, reply, false, false,
                    Collections.emptyList(), false, new ChatMessage.ReceiptCounts(1, 0, 0),
                    Instant.parse("2026-12-09T00:00:00Z"), 1);
            saved.put(key, new Saved(call.conversationId, call.request, message));
        } else {
            message = old.message;
        }
        if (loseResponse) {
            call.fail("TIMEOUT");
        } else {
            call.succeed(message);
        }
        return message;
    }

    int savedCount() {
        return saved.size();
    }

    private static void checkLimit(int limit) {
        if (limit < 1 || limit > 100) {
            throw new AssertionError("Contract page limit");
        }
    }

    static final class Call<T> implements Subscription {
        final SessionScope session;
        final String conversationId;
        final String cursor;
        final String query;
        final SendTextRequest request;
        final Callback<T> callback;
        boolean cancelled;

        Call(SessionScope session, String conversationId, String cursor, String query,
                SendTextRequest request, Callback<T> callback) {
            this.session = session;
            this.conversationId = conversationId;
            this.cursor = cursor;
            this.query = query;
            this.request = request;
            this.callback = callback;
        }

        void succeed(T value) {
            callback.onSuccess(value);
        }

        void fail(String code) {
            callback.onFailure(new ChatFailure(code));
        }

        @Override
        public void close() {
            cancelled = true;
        }
    }

    private static final class Saved {
        final String conversationId;
        final SendTextRequest request;
        final ChatMessage message;

        Saved(String conversationId, SendTextRequest request, ChatMessage message) {
            this.conversationId = conversationId;
            this.request = request;
            this.message = message;
        }
    }
}
