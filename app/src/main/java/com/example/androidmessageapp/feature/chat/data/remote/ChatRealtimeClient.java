package com.example.androidmessageapp.feature.chat.data.remote;

import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.androidmessageapp.feature.chat.data.ChatFailure;
import com.example.androidmessageapp.feature.chat.data.ChatApi;
import com.example.androidmessageapp.feature.chat.model.ChatValues;
import com.example.androidmessageapp.core.contracts.ApiError;
import com.example.androidmessageapp.core.contracts.Callback;
import com.example.androidmessageapp.core.contracts.RealtimeClient;
import com.example.androidmessageapp.core.contracts.Subscription;
import com.example.androidmessageapp.core.contracts.V1Event;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONException;
import org.json.JSONObject;

/** Contracts adapter over the session's existing ChatRealtime coordinator. It creates no socket
 * and keeps no room protocol of its own: one returned subscription owns one coordinator surface. */
public final class ChatRealtimeClient implements RealtimeClient, AutoCloseable {
    private final ChatRealtime coordinator;
    private final Executor main;
    private final MutableLiveData<ConnectionState> state =
            new MutableLiveData<>(ConnectionState.DISCONNECTED);
    private final Map<String, Deque<Lease>> leases = new HashMap<>();
    private final Set<EventListener> listeners = new HashSet<>();
    private final Subscription stateSubscription;
    private final Subscription eventSubscription;
    private boolean closed;

    /** Production adapter. The coordinator is session-owned and is closed with this client. */
    public ChatRealtimeClient(ChatRealtime coordinator) {
        this(coordinator, mainExecutor(), true);
    }

    /** Executor seam for deterministic contract tests; production callers use the main looper. */
    public ChatRealtimeClient(ChatRealtime coordinator, Executor main, boolean startImmediately) {
        this.coordinator = Objects.requireNonNull(coordinator);
        this.main = Objects.requireNonNull(main);
        stateSubscription = foundation(coordinator.addConnectionListener(this::publishState));
        eventSubscription = foundation(coordinator.addEventListener(this::publishEvent));
        if (startImmediately) coordinator.start();
    }

    @Override public LiveData<ConnectionState> connectionState() { return state; }

    @Override public Subscription addEventListener(Listener listener) {
        EventListener record = new EventListener(Objects.requireNonNull(listener));
        synchronized (this) {
            if (closed) throw new IllegalStateException("Realtime session closed");
            listeners.add(record);
        }
        return record;
    }

    @Override public Subscription subscribe(String conversationId, Callback<Void> callback) {
        Objects.requireNonNull(callback);
        final String room;
        try { room = ChatValues.id(conversationId); }
        catch (IllegalArgumentException invalid) {
            callback.onError(new ApiError("VALIDATION_ERROR", 422, null));
            return Subscription.NONE;
        }
        Lease lease = new Lease(room, callback);
        boolean unavailable;
        synchronized (this) {
            unavailable = closed;
            if (!unavailable) leases.computeIfAbsent(room, ignored -> new ArrayDeque<>()).addLast(lease);
        }
        if (unavailable) {
            callback.onError(new ApiError("SESSION_REVOKED", 401, null));
            return Subscription.NONE;
        }
        try {
            ChatRealtime.Surface surface = coordinator.open(room, new ChatApi.Callback<Boolean>() {
                @Override public void onSuccess(Boolean ignored) { lease.complete(null); }
                @Override public void onFailure(ChatFailure failure) { lease.complete(error(failure)); }
            });
            lease.attach(surface);
        } catch (RuntimeException inactiveSession) {
            lease.failBeforeAttach(new ApiError("SESSION_REVOKED", 401, null));
        }
        return lease;
    }

    /** Releases one lease acquired by this adapter. The callback confirms local release; the
     * coordinator serializes any required wire unsubscribe and preserves uncertain ACK ordering. */
    @Override public Subscription unsubscribe(String conversationId, Callback<Void> callback) {
        Objects.requireNonNull(callback);
        final String room;
        try { room = ChatValues.id(conversationId); }
        catch (IllegalArgumentException invalid) {
            callback.onError(new ApiError("VALIDATION_ERROR", 422, null));
            return Subscription.NONE;
        }
        Lease selected = null;
        synchronized (this) {
            Deque<Lease> owned = leases.get(room);
            while (owned != null && !owned.isEmpty() && selected == null) {
                Lease candidate = owned.removeFirst();
                if (!candidate.isClosed()) selected = candidate;
            }
            if (owned != null && owned.isEmpty()) leases.remove(room);
        }
        if (selected != null) selected.close();
        AtomicBoolean cancelled = new AtomicBoolean();
        main.execute(() -> { if (!cancelled.get()) callback.onSuccess(null); });
        return () -> cancelled.set(true);
    }

    @Override public Subscription typing(String conversationId, boolean value, Callback<Void> callback) {
        Objects.requireNonNull(callback);
        if (isClosed()) {
            callback.onError(new ApiError("SESSION_REVOKED", 401, null));
            return Subscription.NONE;
        }
        String room;
        try { room = ChatValues.id(conversationId); }
        catch (IllegalArgumentException invalid) {
            callback.onError(new ApiError("VALIDATION_ERROR", 422, null));
            return Subscription.NONE;
        }
        Lease lease = findLease(room);
        if (lease == null) {
            callback.onError(new ApiError("ACCESS_DENIED", 403, null));
            return Subscription.NONE;
        }
        AtomicBoolean cancelled = new AtomicBoolean();
        AtomicReference<Subscription> pending = new AtomicReference<>(Subscription.NONE);
        Subscription operation = lease.typing(value, new ChatApi.Callback<Boolean>() {
            @Override public void onSuccess(Boolean ignored) {
                if (!cancelled.get()) callback.onSuccess(null);
            }
            @Override public void onFailure(ChatFailure failure) {
                if (!cancelled.get()) callback.onError(error(failure));
            }
        });
        pending.set(operation);
        if (cancelled.get()) operation.close();
        return () -> { cancelled.set(true); pending.get().close(); };
    }

    @Override public Subscription sendCallSignal(JSONObject value, Callback<Void> callback) {
        Objects.requireNonNull(callback);
        if (isClosed()) {
            callback.onError(new ApiError("SESSION_REVOKED", 401, null));
            return Subscription.NONE;
        }
        final CallSignal signal;
        try { signal = decodeSignal(value); }
        catch (IllegalArgumentException invalid) {
            callback.onError(new ApiError("VALIDATION_ERROR", 422, null));
            return Subscription.NONE;
        }
        AtomicBoolean cancelled = new AtomicBoolean();
        AtomicReference<Subscription> pending = new AtomicReference<>(Subscription.NONE);
        Subscription operation = foundation(coordinator.sendCallSignal(signal, new ChatApi.Callback<Boolean>() {
            @Override public void onSuccess(Boolean ignored) {
                if (!cancelled.get()) callback.onSuccess(null);
            }
            @Override public void onFailure(ChatFailure failure) {
                if (!cancelled.get()) callback.onError(error(failure));
            }
        }));
        pending.set(operation);
        if (cancelled.get()) operation.close();
        return () -> { cancelled.set(true); pending.get().close(); };
    }

    private synchronized Lease findLease(String room) {
        Deque<Lease> owned = leases.get(room);
        if (owned == null) return null;
        for (Lease lease : owned) if (!lease.isClosed()) return lease;
        return null;
    }

    private synchronized boolean isClosed() { return closed; }

    private void publishState(ConnectionState value) {
        main.execute(() -> {
            synchronized (ChatRealtimeClient.this) { if (closed) return; }
            state.setValue(value);
        });
    }

    private void publishEvent(RealtimePorts.Event value) {
        V1Event envelope = value.envelope();
        if (envelope == null) return; // Only validated server envelopes cross the shared contract.
        ArrayList<EventListener> snapshot;
        synchronized (this) {
            if (closed) return;
            snapshot = new ArrayList<>(listeners);
        }
        for (EventListener listener : snapshot) listener.deliver(envelope);
    }

    private static Executor mainExecutor() {
        Handler handler = new Handler(Looper.getMainLooper());
        return command -> {
            if (!handler.post(command)) throw new IllegalStateException("Main thread unavailable");
        };
    }

    private static ApiError error(ChatFailure failure) {
        if (failure == null) return new ApiError("INVALID_RESPONSE", 0, null);
        int status = "ACCESS_DENIED".equals(failure.code) ? 403
                : "NOT_FOUND".equals(failure.code) ? 404
                : "SESSION_REVOKED".equals(failure.code) || "AUTH_REQUIRED".equals(failure.code) ? 401 : 0;
        return new ApiError(failure.code, status, null,
                failure.retryAt == null ? 0 : Math.max(0, failure.retryAt.toEpochMilli() - System.currentTimeMillis()));
    }

    private static Subscription foundation(com.example.androidmessageapp.feature.chat.data.Subscription value) {
        return value == null ? Subscription.NONE : value::close;
    }

    private static CallSignal decodeSignal(JSONObject value) {
        if (value == null) throw new IllegalArgumentException("Signal required");
        String requestId = string(value, "requestId");
        if (requestId.isEmpty() || requestId.length() > 128) throw new IllegalArgumentException("Request id");
        String signalId = id(value, "signalId"), callId = id(value, "callId");
        String negotiationId = id(value, "negotiationId");
        CallSignal.Type type;
        try { type = CallSignal.Type.valueOf(string(value, "type")); }
        catch (RuntimeException invalid) { throw new IllegalArgumentException("Signal type"); }
        if (type == CallSignal.Type.ICE) {
            exactKeys(value, "requestId", "signalId", "callId", "negotiationId", "type", "candidate");
            JSONObject source = object(value, "candidate");
            exactKeys(source, "candidate", "sdpMid", "sdpMLineIndex");
            String candidate = string(source, "candidate");
            String mid = nullableString(source, "sdpMid");
            Integer line = nullableInteger(source, "sdpMLineIndex");
            return new CallSignal(signalId, callId, negotiationId, type, null,
                    new CallSignal.Candidate(candidate, mid, line));
        }
        exactKeys(value, "requestId", "signalId", "callId", "negotiationId", "type", "sdp");
        return new CallSignal(signalId, callId, negotiationId, type, string(value, "sdp"), null);
    }

    private static String id(JSONObject value, String key) { return ChatValues.id(string(value, key)); }
    private static String string(JSONObject value, String key) {
        Object raw = get(value, key);
        if (!(raw instanceof String)) throw new IllegalArgumentException("Signal field");
        return (String) raw;
    }
    private static String nullableString(JSONObject value, String key) {
        Object raw = get(value, key);
        if (raw == JSONObject.NULL) return null;
        if (!(raw instanceof String)) throw new IllegalArgumentException("Signal field");
        return (String) raw;
    }
    private static Integer nullableInteger(JSONObject value, String key) {
        Object raw = get(value, key);
        if (raw == JSONObject.NULL) return null;
        if (!(raw instanceof Number)) throw new IllegalArgumentException("Signal field");
        try { return new BigDecimal(raw.toString()).intValueExact(); }
        catch (ArithmeticException invalid) { throw new IllegalArgumentException("Signal field"); }
    }
    private static JSONObject object(JSONObject value, String key) {
        Object raw = get(value, key);
        if (!(raw instanceof JSONObject)) throw new IllegalArgumentException("Signal field");
        return (JSONObject) raw;
    }
    private static Object get(JSONObject value, String key) {
        try { return value.get(key); }
        catch (JSONException invalid) { throw new IllegalArgumentException("Signal field"); }
    }
    private static void exactKeys(JSONObject value, String... allowed) {
        Set<String> keys = new HashSet<>();
        for (String key : allowed) keys.add(key);
        java.util.Iterator<String> iterator = value.keys();
        while (iterator.hasNext()) if (!keys.remove(iterator.next())) throw new IllegalArgumentException("Signal field");
        if (!keys.isEmpty()) throw new IllegalArgumentException("Signal field");
    }

    @Override public void close() {
        ArrayList<Lease> owned = new ArrayList<>();
        synchronized (this) {
            if (closed) return;
            closed = true;
            for (Deque<Lease> group : leases.values()) owned.addAll(group);
            leases.clear();
            for (EventListener listener : listeners) listener.deactivate();
            listeners.clear();
        }
        stateSubscription.close(); eventSubscription.close();
        for (Lease lease : owned) lease.closeSurfaceOnly();
        coordinator.close();
        main.execute(() -> state.setValue(ConnectionState.DISCONNECTED));
    }

    private final class Lease implements Subscription {
        final String room;
        final Callback<Void> callback;
        ChatRealtime.Surface surface;
        ApiError readyError;
        boolean ready, readyDelivered, ended;

        Lease(String room, Callback<Void> callback) { this.room = room; this.callback = callback; }

        void attach(ChatRealtime.Surface value) {
            ApiError failure;
            boolean deliver;
            boolean reject;
            synchronized (ChatRealtimeClient.this) {
                reject = ended || closed;
                if (reject) { deliver = false; failure = null; }
                else {
                    surface = value;
                    deliver = ready && !readyDelivered;
                    failure = readyError;
                    if (deliver) readyDelivered = true;
                }
            }
            if (reject) { value.close(); return; }
            if (deliver) deliverReady(failure);
        }

        void complete(ApiError failure) {
            boolean deliver;
            synchronized (ChatRealtimeClient.this) {
                if (ended || ready) return;
                ready = true; readyError = failure;
                deliver = surface != null && !readyDelivered;
                if (deliver) readyDelivered = true;
            }
            if (deliver) deliverReady(failure);
        }

        void failBeforeAttach(ApiError failure) {
            synchronized (ChatRealtimeClient.this) {
                if (ended || closed) return;
                ended = true; ready = true; readyError = failure; readyDelivered = true;
                Deque<Lease> owned = leases.get(room);
                if (owned != null) { owned.remove(this); if (owned.isEmpty()) leases.remove(room); }
            }
            main.execute(() -> callback.onError(failure));
        }

        void deliverReady(ApiError failure) {
            main.execute(() -> {
                synchronized (ChatRealtimeClient.this) { if (ended || closed) return; }
                try {
                    if (failure == null) callback.onSuccess(null); else callback.onError(failure);
                } finally {
                    if (failure != null && failure.accessLost()) close();
                }
            });
        }

        Subscription typing(boolean value, ChatApi.Callback<Boolean> callback) {
            ChatRealtime.Surface current;
            synchronized (ChatRealtimeClient.this) { current = !ended ? surface : null; }
            if (current == null) { callback.onFailure(new ChatFailure("ACCESS_DENIED")); return Subscription.NONE; }
            return foundation(current.typing(value, callback));
        }

        boolean isClosed() { synchronized (ChatRealtimeClient.this) { return ended; } }

        @Override public void close() {
            ChatRealtime.Surface current;
            synchronized (ChatRealtimeClient.this) {
                if (ended) return;
                ended = true; current = surface; surface = null;
                Deque<Lease> owned = leases.get(room);
                if (owned != null) { owned.remove(this); if (owned.isEmpty()) leases.remove(room); }
            }
            if (current != null) current.close();
        }

        void closeSurfaceOnly() {
            ChatRealtime.Surface current;
            synchronized (ChatRealtimeClient.this) { ended = true; current = surface; surface = null; }
            if (current != null) current.close();
        }
    }

    private final class EventListener implements Subscription {
        final Listener listener;
        final AtomicBoolean active = new AtomicBoolean(true);
        EventListener(Listener listener) { this.listener = listener; }
        void deliver(V1Event event) {
            main.execute(() -> {
                synchronized (ChatRealtimeClient.this) { if (closed || !active.get()) return; }
                try { listener.onEvent(event.toJson()); } catch (RuntimeException ignored) { }
            });
        }
        void deactivate() { active.set(false); }
        @Override public void close() {
            deactivate();
            synchronized (ChatRealtimeClient.this) { listeners.remove(this); }
        }
    }
}
