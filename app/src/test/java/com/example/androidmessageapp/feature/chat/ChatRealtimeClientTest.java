package com.example.androidmessageapp.feature.chat;

import androidx.arch.core.executor.ArchTaskExecutor;
import androidx.arch.core.executor.TaskExecutor;
import androidx.lifecycle.Observer;
import com.example.androidmessageapp.feature.chat.data.ChatApi;
import com.example.androidmessageapp.feature.chat.data.ChatFailure;
import com.example.androidmessageapp.feature.chat.data.ChatRepository;
import com.example.androidmessageapp.feature.chat.data.SessionScope;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.MessagePage;
import com.example.androidmessageapp.feature.chat.model.SendTextRequest;
import com.example.androidmessageapp.core.contracts.ApiError;
import com.example.androidmessageapp.core.contracts.Callback;
import com.example.androidmessageapp.core.contracts.RealtimeClient;
import com.example.androidmessageapp.core.contracts.V1Event;
import com.example.androidmessageapp.feature.chat.data.remote.CallSignal;
import com.example.androidmessageapp.feature.chat.data.remote.ChatRealtime;
import com.example.androidmessageapp.feature.chat.data.remote.ChatRealtimeClient;
import com.example.androidmessageapp.feature.chat.data.remote.RealtimePorts;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChatRealtimeClientTest {
    private static final String USER = id(), ROOM = id();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-11T00:00:00Z"), ZoneOffset.UTC);
    private final Api api = new Api();
    private final Http http = new Http();
    private final Socket socket = new Socket();
    private ChatRepository repository;
    private ChatRealtime coordinator;
    private ChatRealtimeClient client;
    private final List<Runnable> mainQueue = new ArrayList<>();
    private final Executor main = action -> { mainQueue.add(action); drainMain(); };

    @Before public void setUp() {
        ArchTaskExecutor.getInstance().setDelegate(new TaskExecutor() {
            public void executeOnDiskIO(Runnable runnable) { runnable.run(); }
            public void postToMainThread(Runnable runnable) { runnable.run(); }
            public boolean isMainThread() { return true; }
        });
        repository = new ChatRepository(api, Runnable::run, Runnable::run, clock);
        SessionScope scope = repository.activateSession(USER);
        coordinator = new ChatRealtime(repository, scope, api, http, socket, Runnable::run, clock);
        client = new ChatRealtimeClient(coordinator, main, true);
        socket.listener.connected();
    }

    @After public void tearDown() {
        if (client != null) client.close();
        if (repository != null) repository.close();
        ArchTaskExecutor.getInstance().setDelegate(null);
    }

    @Test public void connectionAndValidatedImmutableEventsShareCoordinator() throws Exception {
        List<RealtimeClient.ConnectionState> states = new ArrayList<>();
        Observer<RealtimeClient.ConnectionState> observer = states::add;
        client.connectionState().observeForever(observer);
        assertEquals(Collections.singletonList(RealtimeClient.ConnectionState.CONNECTED), states);

        List<JSONObject> events = new ArrayList<>();
        com.example.androidmessageapp.core.contracts.Subscription listener =
                client.addEventListener(events::add);
        JSONObject envelope = new JSONObject().put("eventId", id()).put("version", 1)
                .put("type", "conversation.updated").put("occurredAt", clock.instant().toString())
                .put("conversationId", ROOM).put("data", new JSONObject()
                        .put("conversationId", ROOM).put("version", 2));
        V1Event validated = V1Event.parse(envelope);
        socket.listener.event(new RealtimePorts.Event(validated,
                new RealtimePorts.Invalidated(RealtimePorts.Invalidated.Kind.CONVERSATION, ROOM, 2)));
        assertEquals(1, events.size());
        events.get(0).getJSONObject("data").put("version", 88);
        assertEquals(2, validated.data().getInt("version"));
        listener.close();
        V1Event second = V1Event.parse(new JSONObject(envelope.toString()).put("eventId", id()));
        socket.listener.event(new RealtimePorts.Event(second,
                new RealtimePorts.Invalidated(RealtimePorts.Invalidated.Kind.CONVERSATION, ROOM, 2)));
        assertEquals(1, events.size());

        socket.listener.disconnected(new ChatFailure("OFFLINE"));
        assertEquals(Arrays.asList(RealtimeClient.ConnectionState.CONNECTED,
                RealtimeClient.ConnectionState.DISCONNECTED), states);
        client.connectionState().removeObserver(observer);
    }

    @Test public void eachCallerOwnsOneLogicalRoomLeaseAndUnsubscribeReleasesOnlyOne() {
        Completion first = new Completion(), second = new Completion();
        com.example.androidmessageapp.core.contracts.Subscription a = client.subscribe(ROOM, first);
        com.example.androidmessageapp.core.contracts.Subscription b = client.subscribe(ROOM, second);
        assertEquals(1, first.success); assertEquals(1, second.success);
        assertEquals(Collections.singletonList("conversation.subscribe"), socket.commands);
        a.close();
        assertEquals(Collections.singletonList("conversation.subscribe"), socket.commands);

        Completion released = new Completion();
        client.unsubscribe(ROOM, released);
        assertEquals(1, released.success); // This removes b; closed a is not selected again.
        assertEquals(Arrays.asList("conversation.subscribe", "conversation.unsubscribe"), socket.commands);
        b.close(); // Idempotent after unsubscribe.
        assertEquals(1, Collections.frequency(socket.commands, "conversation.unsubscribe"));
    }

    @Test public void typingAndCallSignalUseCoordinatorAckAndStrictSignalDecoder() throws Exception {
        Completion ready = new Completion();
        com.example.androidmessageapp.core.contracts.Subscription lease = client.subscribe(ROOM, ready);
        assertEquals(1, ready.success);
        Completion typed = new Completion();
        client.typing(ROOM, true, typed);
        assertEquals(1, typed.success);
        assertEquals("typing.set", socket.commands.get(socket.commands.size() - 1));

        JSONObject offer = new JSONObject().put("requestId", id()).put("signalId", id())
                .put("callId", id()).put("negotiationId", id()).put("type", "OFFER").put("sdp", "offer");
        Completion signaled = new Completion(); client.sendCallSignal(offer, signaled);
        assertEquals(1, signaled.success); assertEquals("call.signal", socket.commands.get(socket.commands.size() - 1));
        assertEquals("offer", socket.signal.sdp); assertEquals(CallSignal.Type.OFFER, socket.signal.type);

        Completion malformed = new Completion();
        client.sendCallSignal(new JSONObject(offer.toString()).put("candidate", JSONObject.NULL), malformed);
        assertEquals(0, malformed.success); assertEquals(Collections.singletonList(422), malformed.statuses);
        assertEquals(1, Collections.frequency(socket.commands, "call.signal"));
        lease.close();
    }

    @Test public void rejectedRoomAndCancelledListenerDoNotLeakLeaseOrCallbacks() {
        Completion invalid = new Completion(); client.subscribe("not-an-id", invalid);
        assertEquals(Collections.singletonList(422), invalid.statuses);
        assertTrue(socket.commands.isEmpty());
        Completion room = new Completion();
        com.example.androidmessageapp.core.contracts.Subscription lease = client.subscribe(ROOM, room);
        assertEquals(1, room.success);
        Completion absent = new Completion(); client.typing(id(), true, absent);
        assertEquals(Collections.singletonList(403), absent.statuses);
        lease.close();
        assertEquals(Collections.singletonList("conversation.unsubscribe"), socket.commands.subList(1, 2));
    }

    @Test public void closeBeforeSubscribeAckCompensatesWithoutLateReadiness() {
        socket.deferSubscribe = true;
        Completion ready = new Completion();
        com.example.androidmessageapp.core.contracts.Subscription lease = client.subscribe(ROOM, ready);
        assertEquals(0, ready.success);
        lease.close();
        socket.subscribeAcks.get(0).onSuccess(true);
        assertEquals(0, ready.success);
        assertEquals(Arrays.asList("conversation.subscribe", "conversation.unsubscribe"), socket.commands);
    }

    @Test public void cancellingTypingSuppressesADeferredAckCallback() {
        Completion ready = new Completion();
        com.example.androidmessageapp.core.contracts.Subscription lease = client.subscribe(ROOM, ready);
        assertEquals(1, ready.success);
        socket.deferTyping = true;
        Completion typed = new Completion();
        com.example.androidmessageapp.core.contracts.Subscription pending = client.typing(ROOM, true, typed);
        pending.close();
        socket.typingAcks.get(0).onSuccess(true);
        assertEquals(0, typed.success); assertTrue(typed.statuses.isEmpty());
        lease.close();
    }

    @Test public void closedClientRejectsCommandsAsRevokedSession() throws Exception {
        client.close();
        Completion typed = new Completion(); client.typing(ROOM, true, typed);
        assertEquals(Collections.singletonList(401), typed.statuses);
        Completion signaled = new Completion();
        client.sendCallSignal(new JSONObject().put("requestId", id()).put("signalId", id())
                .put("callId", id()).put("negotiationId", id()).put("type", "OFFER").put("sdp", "s"), signaled);
        assertEquals(Collections.singletonList(401), signaled.statuses);
        assertTrue(socket.commands.isEmpty());
    }

    private void drainMain() { while (!mainQueue.isEmpty()) mainQueue.remove(0).run(); }
    private static String id() { return UUID.randomUUID().toString(); }

    private static final class Completion implements Callback<Void> {
        int success;
        final List<Integer> statuses = new ArrayList<>();
        public void onSuccess(Void ignored) { success++; }
        public void onError(ApiError error) { statuses.add(error.httpStatus); }
    }
    private static final class Api implements ChatApi {
        public Subscription sendText(SessionScope session, String id, SendTextRequest request, Callback<ChatMessage> callback) { return Subscription.NONE; }
        public Subscription history(SessionScope session, String id, String cursor, int limit, Callback<MessagePage> callback) {
            callback.onSuccess(new MessagePage(Collections.emptyList(), null)); return Subscription.NONE;
        }
        public Subscription search(SessionScope session, String id, String query, String cursor, int limit, Callback<MessagePage> callback) { return Subscription.NONE; }
    }
    private static final class Http implements RealtimePorts.Http {
        public Subscription conversation(SessionScope session, String id, ChatApi.Callback<Boolean> callback) {
            callback.onSuccess(true); return Subscription.NONE;
        }
        public Subscription message(SessionScope session, String id, ChatApi.Callback<ChatMessage> callback) { return Subscription.NONE; }
        public Subscription receipts(SessionScope session, String id, long delivered, long read, ChatApi.Callback<RealtimePorts.Receipt> callback) { return Subscription.NONE; }
    }
    private static final class Socket implements RealtimePorts.Socket {
        RealtimePorts.Listener listener;
        final List<String> commands = new ArrayList<>();
        final List<ChatApi.Callback<Boolean>> subscribeAcks = new ArrayList<>(), typingAcks = new ArrayList<>();
        boolean deferSubscribe, deferTyping;
        CallSignal signal;
        public Subscription connect(SessionScope scope, RealtimePorts.Listener listener) { this.listener = listener; return Subscription.NONE; }
        public Subscription command(String name, String requestId, String room, Boolean typing, CallSignal value, ChatApi.Callback<Boolean> callback) {
            commands.add(name); if (value != null) signal = value;
            if (deferSubscribe && "conversation.subscribe".equals(name)) { subscribeAcks.add(callback); return Subscription.NONE; }
            if (deferTyping && "typing.set".equals(name)) { typingAcks.add(callback); return Subscription.NONE; }
            callback.onSuccess(true); return Subscription.NONE;
        }
    }
}
