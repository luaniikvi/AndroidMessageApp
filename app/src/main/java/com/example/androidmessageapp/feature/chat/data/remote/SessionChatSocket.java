package com.example.androidmessageapp.feature.chat.data.remote;

import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.model.ChatValues;
import com.example.androidmessageapp.core.realtime.SocketIoConnection;
import com.example.androidmessageapp.core.network.HttpApi;
import com.example.androidmessageapp.core.network.SessionStore;
import java.net.URI;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONException;
import org.json.JSONObject;

/** One repository activation and one coordinator. Refresh replaces the transport, not the scope.
 * The coordinator owns room leases/catch-up. No command is replayed after refresh/reconnect.
 * Callbacks hold no adapter/store locks; like HTTP, an already executing callback may finish.
 */
public final class SessionChatSocket implements RealtimePorts.Socket, AutoCloseable {
    interface Credentials {
        String sessionId();
        boolean active();
        String token();
        Subscription refresh(ChatApi.Callback<Boolean> callback);
        Subscription cleanup(Runnable close);
        void revoke();
    }
    interface Wire extends AutoCloseable {
        Subscription command(String name, JSONObject body, SocketIoConnection.Reply reply);
        void close();
    }
    interface Factory { Wire open(String token, SocketIoConnection.Listener listener); }
    /** Injectable so reauth backoff is deterministic in tests and cancellable on logout. */
    interface Scheduler extends AutoCloseable {
        Subscription schedule(long delayMillis, Runnable task);
        @Override void close();
    }

    private static final int MAX_REAUTH_ATTEMPTS = 5;
    private static final long MAX_REAUTH_DELAY_MILLIS = 30_000L;
    private final Credentials credentials;
    private final Factory factory;
    private final Scheduler scheduler;
    private final SessionScope scope;
    private final String sessionId;
    private final AtomicBoolean closed = new AtomicBoolean(), started = new AtomicBoolean();
    private final AtomicReference<Attempt> current = new AtomicReference<>();
    private volatile RealtimePorts.Listener listener;
    private volatile Subscription cleanup = Subscription.NONE;
    private volatile boolean refreshed;

    public SessionChatSocket(URI origin, SessionStore store, HttpApi api, SessionScope scope) {
        this(binding(store, api, scope), scope, (token, listener) -> {
            SocketIoConnection connection = new SocketIoConnection(origin, token, listener);
            return new Wire() {
                public Subscription command(String name, JSONObject body, SocketIoConnection.Reply reply) {
                    com.example.androidmessageapp.core.contracts.Subscription handle = connection.command(name, body, reply);
                    return handle::close;
                }
                public void close() { connection.close(); }
            };
        }, defaultScheduler());
    }

    private static Scheduler defaultScheduler() {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "session-socket-reauth");
            thread.setDaemon(true);
            return thread;
        });
        executor.setRemoveOnCancelPolicy(true);
        return new Scheduler() {
            public Subscription schedule(long delayMillis, Runnable task) {
                ScheduledFuture<?> future = executor.schedule(task, delayMillis, TimeUnit.MILLISECONDS);
                return () -> future.cancel(false);
            }
            public void close() { executor.shutdownNow(); }
        };
    }

    private static Credentials binding(SessionStore store, HttpApi api, SessionScope scope) {
        final long identity;
        final String sessionId;
        synchronized (store) {
            if (!scope.userId.equals(store.userId())) throw new IllegalStateException("Inactive session");
            identity = store.identityEpoch();
            sessionId = store.sessionId();
        }
        return new Credentials() {
            public String sessionId() { return sessionId; }
            public boolean active() { return identity == store.identityEpoch(); }
            public String token() { synchronized (store) { return active() ? store.token() : null; } }
            public Subscription refresh(ChatApi.Callback<Boolean> callback) {
                // Acquire refresh identity atomically; never refresh a replacement account.
                synchronized (store) {
                    if (active()) {
                        com.example.androidmessageapp.core.network.Api.Task task = api.refreshOnce((data, error) -> {
                            if (error == null) callback.onSuccess(true);
                            else callback.onFailure(new ChatFailure(error.code));
                        });
                        return task::cancel;
                    }
                }
                callback.onFailure(new ChatFailure("SESSION_REVOKED"));
                return Subscription.NONE;
            }
            public Subscription cleanup(Runnable close) {
                store.addCleanup(close);
                if (!active()) close.run();
                return () -> store.removeCleanup(close);
            }
            public void revoke() { synchronized (store) { if (active()) store.clear(); } }
        };
    }

    SessionChatSocket(Credentials credentials, SessionScope scope, Factory factory) {
        this(credentials, scope, factory, defaultScheduler());
    }

    SessionChatSocket(Credentials credentials, SessionScope scope, Factory factory, Scheduler scheduler) {
        this.credentials = Objects.requireNonNull(credentials);
        this.scheduler = Objects.requireNonNull(scheduler);
        this.scope = Objects.requireNonNull(scope);
        this.sessionId = ChatValues.id(credentials.sessionId());
        this.factory = Objects.requireNonNull(factory);
        Subscription handle = credentials.cleanup(this::close);
        cleanup = handle;
        if (closed.get()) handle.close();
    }

    @Override public Subscription connect(SessionScope session, RealtimePorts.Listener listener) {
        if (session != scope || !active()) throw new IllegalStateException("Inactive session");
        if (!started.compareAndSet(false, true)) throw new IllegalStateException("Coordinator already connected");
        this.listener = Objects.requireNonNull(listener);
        open();
        return this::close;
    }

    private boolean active() { return !closed.get() && credentials.active(); }
    private boolean active(Attempt attempt) { return active() && current.get() == attempt && !attempt.stopped.get(); }

    private void open() {
        if (!active()) { close(); return; }
        Attempt attempt = new Attempt();
        Attempt old = current.getAndSet(attempt);
        if (old != null) old.close();
        if (!active(attempt)) { attempt.close(); return; }
        try {
            String token = credentials.token();
            if (token == null) { close(); return; }
            Wire wire = factory.open(token, new SocketIoConnection.Listener() {
                public void connected() {
                    if (active(attempt) && !attempt.refreshing.get()) { refreshed = false; listener.connected(); }
                }
                public void disconnected(String code) { failed(attempt, code); }
                public void event(JSONObject envelope) {
                    if (!active(attempt) || attempt.refreshing.get()) return;
                    final RealtimePorts.Event event;
                    try { event = ChatEventJson.decode(envelope, sessionId); }
                    catch (IllegalArgumentException invalid) { failed(attempt, "INVALID_RESPONSE"); return; }
                    if (!active(attempt)) return;
                    if (event.data instanceof RealtimePorts.SessionRevoked) {
                        // Clear the real session even when there are no open chat surfaces.
                        try { listener.event(event); }
                        finally { credentials.revoke(); close(); }
                    } else listener.event(event);
                }
            });
            attempt.wire = wire;
            if (!active(attempt) || attempt.refreshing.get()) wire.close();
        } catch (RuntimeException failure) { failed(attempt, "TRANSPORT_FAILURE"); }
    }

    private void failed(Attempt attempt, String code) {
        if (!active(attempt)) return;
        if ("TOKEN_EXPIRED".equals(code) || "SERVER_DISCONNECT".equals(code)) {
            if (!attempt.refreshing.compareAndSet(false, true)) return;
            listener.disconnected(new ChatFailure(code));
            attempt.stopWire();
            if (!active(attempt)) return;
            if (refreshed) { terminate("AUTH_REQUIRED"); return; }
            refreshed = true;
            reauthenticate(attempt);
        } else {
            if (attempt.refreshing.get()) return;
            listener.disconnected(new ChatFailure(code));
            if (new ChatFailure(code).endsSession()) { credentials.revoke(); close(); }
            else if ("INVALID_RESPONSE".equals(code)) close();
        }
    }

    /** Exchange the session token once, then rebuild exactly one wire. A transient refresh
     * failure stays visible and retries with capped backoff; terminal auth/revoke closes. */
    private void reauthenticate(Attempt attempt) {
        if (!active(attempt)) return;
        AtomicBoolean completed = new AtomicBoolean();
        Subscription handle;
        try {
            handle = credentials.refresh(new ChatApi.Callback<Boolean>() {
                public void onSuccess(Boolean ignored) {
                    if (!completed.compareAndSet(false, true)) return;
                    attempt.retries.set(0);
                    if (active(attempt)) open();
                }
                public void onFailure(ChatFailure failure) {
                    if (!completed.compareAndSet(false, true) || !active(attempt)) return;
                    listener.disconnected(failure);
                    if (failure.endsSession()) { terminate(failure.code); return; }
                    if (!retryable(failure)) { terminate(failure.code); return; }
                    scheduleRetry(attempt, failure);
                }
            });
        } catch (RuntimeException failure) {
            ChatFailure transport = new ChatFailure("TRANSPORT_FAILURE");
            listener.disconnected(transport);
            scheduleRetry(attempt, transport);
            return;
        }
        attempt.refresh = handle;
        if (!active(attempt)) handle.close();
    }

    private void scheduleRetry(Attempt attempt, ChatFailure failure) {
        int count = attempt.retries.incrementAndGet();
        if (count > MAX_REAUTH_ATTEMPTS) { terminate(failure.code); return; }
        long delay = Math.min(MAX_REAUTH_DELAY_MILLIS, 1_000L << Math.min(count - 1, 5));
        final Subscription handle;
        try {
            handle = scheduler.schedule(delay, () -> {
                if (active(attempt)) reauthenticate(attempt);
            });
        } catch (RuntimeException rejected) { terminate(failure.code); return; }
        attempt.retry = handle;
        if (!active(attempt)) handle.close();
    }

    private static boolean retryable(ChatFailure failure) {
        return failure.canRetryAt(Instant.now()) || "OFFLINE".equals(failure.code)
                || "TRANSPORT_FAILURE".equals(failure.code);
    }

    private void terminate(String code) {
        if (!active()) return;
        listener.disconnected(new ChatFailure(code));
        if (new ChatFailure(code).endsSession()) credentials.revoke();
        close();
    }

    @Override public Subscription command(String name, String requestId, String conversationId,
            Boolean typing, CallSignal signal, ChatApi.Callback<Boolean> callback) {
        JSONObject body = body(name, requestId, conversationId, typing, signal);
        Attempt attempt = current.get();
        if (attempt == null || !active(attempt) || attempt.refreshing.get() || attempt.wire == null) {
            callback.onFailure(new ChatFailure(active() ? "DISCONNECTED" : "SESSION_REVOKED"));
            return Subscription.NONE;
        }
        AtomicBoolean done = new AtomicBoolean();
        Subscription handle = attempt.wire.command(name, body, (data, error) -> {
            if (!active(attempt) || attempt.refreshing.get() || !done.compareAndSet(false, true)) return;
            if (error != null) {
                try { callback.onFailure(new ChatFailure(error)); }
                finally {
                    if (new ChatFailure(error).endsSession()) { credentials.revoke(); close(); }
                    else if ("TOKEN_EXPIRED".equals(error)) failed(attempt, error);
                }
                return;
            }
            String key = signal == null ? "conversationId" : "signalId";
            String expected = signal == null ? conversationId : signal.signalId;
            if (!(data instanceof JSONObject) || !expected.equals(((JSONObject) data).opt(key)))
                callback.onFailure(new ChatFailure("INVALID_RESPONSE"));
            else callback.onSuccess(true);
        });
        return () -> { done.set(true); handle.close(); };
    }

    static JSONObject body(String name, String requestId, String room, Boolean typing, CallSignal signal) {
        if (requestId == null || requestId.isEmpty() || requestId.length() > 128)
            throw new IllegalArgumentException("Request id required");
        JSONObject value = new JSONObject();
        try {
            value.put("requestId", requestId);
            if ("call.signal".equals(name)) {
                if (signal == null || room != null || typing != null) throw new IllegalArgumentException("Signal required");
                value.put("signalId", signal.signalId).put("callId", signal.callId)
                        .put("negotiationId", signal.negotiationId).put("type", signal.type.name());
                if (signal.candidate == null) value.put("sdp", signal.sdp);
                else {
                    CallSignal.Candidate c = signal.candidate;
                    value.put("candidate", new JSONObject().put("candidate", c.candidate)
                            .put("sdpMid", c.sdpMid == null ? JSONObject.NULL : c.sdpMid)
                            .put("sdpMLineIndex", c.sdpMLineIndex == null ? JSONObject.NULL : c.sdpMLineIndex));
                    if (value.getJSONObject("candidate").toString()
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 4096)
                        throw new IllegalArgumentException("Candidate too large");
                }
            } else {
                if (!("conversation.subscribe".equals(name) || "conversation.unsubscribe".equals(name)
                        || "typing.set".equals(name)) || signal != null
                        || "typing.set".equals(name) != (typing != null))
                    throw new IllegalArgumentException("Invalid room command");
                value.put("conversationId", ChatValues.id(room));
                if (typing != null) value.put("isTyping", typing);
            }
            return value;
        } catch (JSONException invalid) { throw new IllegalArgumentException("Invalid command"); }
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        Attempt attempt = current.getAndSet(null);
        if (attempt != null) attempt.close();
        cleanup.close();
        scheduler.close();
    }

    private static final class Attempt {
        final AtomicBoolean stopped = new AtomicBoolean(), refreshing = new AtomicBoolean();
        final AtomicInteger retries = new AtomicInteger();
        volatile Wire wire;
        volatile Subscription refresh = Subscription.NONE;
        volatile Subscription retry = Subscription.NONE;
        void stopWire() { Wire value = wire; if (value != null) value.close(); }
        void close() { stopped.set(true); stopWire(); refresh.close(); retry.close(); }
    }
}
