package com.example.androidmessageapp.feature.chat.demo;

import com.example.androidmessageapp.feature.chat.data.ChatApi;
import com.example.androidmessageapp.feature.chat.data.ChatFailure;
import com.example.androidmessageapp.feature.chat.data.ChatRepository;
import com.example.androidmessageapp.feature.chat.data.SessionScope;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.ChatValues;
import com.example.androidmessageapp.feature.chat.model.MessagePage;
import com.example.androidmessageapp.feature.chat.model.SendTextRequest;
import com.example.androidmessageapp.feature.chat.data.remote.CallSignal;
import com.example.androidmessageapp.feature.chat.data.remote.ChatRealtime;
import com.example.androidmessageapp.feature.chat.data.remote.RealtimePorts;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Explicit fake wiring for a local chat preview. This class is demo/test code only: it has no
 * production registration, credentials, network calls, or fallback path from the real adapters.
 */
public final class ChatDemo {
    private ChatDemo() { }

    public static Harness create(String userId, String conversationId) {
        String user = ChatValues.id(userId);
        String room = ChatValues.id(conversationId);
        FakeChatApi api = new FakeChatApi(user, room);
        ChatRepository repository = new ChatRepository(api, Runnable::run, Runnable::run,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));
        SessionScope scope = repository.activateSession(user);
        FakeSocket socket = new FakeSocket();
        ChatRealtime realtime = new ChatRealtime(repository, scope, api, new FakeHttp(api), socket,
                Runnable::run, Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));
        return new Harness(repository, scope, repository.conversation(scope, room), realtime, api,
                socket);
    }

    public static final class Harness implements AutoCloseable {
        public final ChatRepository repository;
        public final SessionScope session;
        public final ChatRepository.Conversation conversation;
        public final ChatRealtime realtime;
        public final FakeChatApi httpApi;
        public final FakeSocket socket;

        private Harness(ChatRepository repository, SessionScope session,
                ChatRepository.Conversation conversation, ChatRealtime realtime,
                FakeChatApi httpApi, FakeSocket socket) {
            this.repository = repository; this.session = session; this.conversation = conversation;
            this.realtime = realtime; this.httpApi = httpApi; this.socket = socket;
        }

        public void startRealtime() { realtime.start(); }

        @Override public void close() { realtime.close(); repository.close(); }
    }

    /** In-memory durable API fake with the same typed callback boundary as production. */
    public static final class FakeChatApi implements ChatApi {
        private final String userId, conversationId;
        private final List<ChatMessage> messages = new ArrayList<>();
        private final Map<String, SendTextRequest> requests = new HashMap<>();
        private long sequence;

        private FakeChatApi(String userId, String conversationId) {
            this.userId = userId; this.conversationId = conversationId;
        }

        @Override public Subscription sendText(SessionScope session, String id,
                SendTextRequest request, Callback<ChatMessage> callback) {
            if (!session.userId.equals(userId) || !conversationId.equals(id)) {
                callback.onFailure(new ChatFailure("ACCESS_DENIED")); return Subscription.NONE;
            }
            ChatMessage existing = null;
            for (ChatMessage message : messages) {
                if (message.clientMessageId.equals(request.clientMessageId)) existing = message;
            }
            SendTextRequest previous = requests.get(request.clientMessageId);
            if (previous != null && (!previous.text.equals(request.text)
                    || !java.util.Objects.equals(previous.replyToMessageId, request.replyToMessageId))) {
                callback.onFailure(new ChatFailure("IDEMPOTENCY_CONFLICT")); return Subscription.NONE;
            }
            if (existing != null) { callback.onSuccess(existing); return Subscription.NONE; }
            ChatMessage message = new ChatMessage(UUID.randomUUID().toString(),
                    request.clientMessageId, conversationId, userId, ++sequence,
                    ChatMessage.Type.TEXT, request.text, Collections.emptyList(), null, null,
                    false, false, Collections.emptyList(), false,
                    new ChatMessage.ReceiptCounts(1, 0, 0), Instant.parse("2026-01-01T00:00:00Z"), 1);
            requests.put(request.clientMessageId, request);
            messages.add(message); callback.onSuccess(message); return Subscription.NONE;
        }

        public void seedHistory(List<ChatMessage> rows) {
            messages.addAll(rows);
            sequence = messages.size();
        }

        @Override public Subscription history(SessionScope session, String id, String before,
                int limit, Callback<MessagePage> callback) {
            if (!session.userId.equals(userId) || !conversationId.equals(id)) {
                callback.onFailure(new ChatFailure("ACCESS_DENIED")); return Subscription.NONE;
            }
            int end = before == null ? messages.size() : Integer.parseInt(before);
            int start = Math.max(0, end - limit);
            callback.onSuccess(new MessagePage(messages.subList(start, end), start == 0 ? null : String.valueOf(start)));
            return Subscription.NONE;
        }

        @Override public Subscription search(SessionScope session, String id, String query,
                String cursor, int limit, Callback<MessagePage> callback) {
            if (!session.userId.equals(userId) || !conversationId.equals(id)) {
                callback.onFailure(new ChatFailure("ACCESS_DENIED")); return Subscription.NONE;
            }
            List<ChatMessage> result = new ArrayList<>();
            for (ChatMessage message : messages) {
                if (message.text != null && message.text.toLowerCase(java.util.Locale.ROOT)
                        .contains(query.toLowerCase(java.util.Locale.ROOT))) result.add(message);
            }
            Collections.reverse(result);
            callback.onSuccess(new MessagePage(result, null)); return Subscription.NONE;
        }

        public List<ChatMessage> messages() { return Collections.unmodifiableList(messages); }
    }

    /** Fake HTTP catch-up/receipt port used by the preview socket. */
    private static final class FakeHttp implements RealtimePorts.Http {
        private final FakeChatApi api;
        FakeHttp(FakeChatApi api) { this.api = api; }
        @Override public Subscription conversation(SessionScope scope, String id,
                ChatApi.Callback<Boolean> callback) { callback.onSuccess(true); return Subscription.NONE; }
        @Override public Subscription message(SessionScope scope, String id,
                ChatApi.Callback<ChatMessage> callback) {
            for (ChatMessage message : api.messages()) if (message.id.equals(id)) {
                callback.onSuccess(message); return Subscription.NONE;
            }
            callback.onFailure(new ChatFailure("NOT_FOUND")); return Subscription.NONE;
        }
        @Override public Subscription receipts(SessionScope scope, String id, long delivered,
                long read, ChatApi.Callback<RealtimePorts.Receipt> callback) {
            callback.onSuccess(new RealtimePorts.Receipt(id, scope.userId, delivered, read));
            return Subscription.NONE;
        }
    }

    /** Fake Socket.IO-shaped port. Commands are recorded for demo assertions. */
    public static final class FakeSocket implements RealtimePorts.Socket {
        public final List<String> commands = new ArrayList<>();
        private RealtimePorts.Listener listener;
        @Override public Subscription connect(SessionScope scope, RealtimePorts.Listener listener) {
            this.listener = listener; listener.connected();
            return () -> this.listener = null;
        }
        @Override public Subscription command(String name, String requestId, String conversationId,
                Boolean typing, CallSignal signal, ChatApi.Callback<Boolean> callback) {
            commands.add(name); callback.onSuccess(true); return Subscription.NONE;
        }
        public void disconnect() { listener.disconnected(new ChatFailure("OFFLINE")); }
        public void emit(RealtimePorts.Event event) { if (listener != null) listener.event(event); }
        public boolean connected() { return listener != null; }
    }
}
