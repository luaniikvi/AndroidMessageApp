package com.example.androidmessageapp.feature.chat.data.remote;

import com.example.androidmessageapp.feature.chat.data.*;
import com.example.androidmessageapp.feature.chat.model.ChatValues;
import com.example.androidmessageapp.core.realtime.SocketIoConnection;
import com.example.androidmessageapp.core.network.HttpApi;
import com.example.androidmessageapp.core.network.ConnectionDiagnostics;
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

/** One repository activation and one coordinator. Renew a live wire before the access deadline.
 * The coordinator owns room leases/catch-up. No command is replayed after refresh/reconnect.
 * Callbacks hold no adapter/store locks; like HTTP, an already executing callback may finish.
 * Every transport failure is recoverable: a dropped wire is rebuilt with capped backoff until a
 * CONNECT is observed, so only an authentication/revocation failure ends this socket.
 * Reachability reported by the platform is advisory only: an unreachable network tells the owner
 * to expect a drop immediately, while a restored network re-opens the wire without waiting for a
 * ping timeout that a lost radio cannot deliver.
 */
public final class SessionChatSocket implements RealtimePorts.Socket, AutoCloseable {
    /** Platform network reachability, injected so this class keeps no Android dependency. */
    public interface Networks extends AutoCloseable {
        void watch(java.util.function.Consumer<Boolean> listener);
        default boolean foreground() { return true; }
        @Override void close();
    }
    interface Credentials {
        String sessionId();
        boolean active();
        String token();
        default long expiresAtMillis() { return Long.MAX_VALUE; }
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

    private static final long MAX_REAUTH_DELAY_MILLIS = 30_000L;
    /** A transport that never reports CONNECTED within this window is assumed dead. */
    private static final long TRANSPORT_RECOVERY_DELAY_MILLIS = 4_000L;
    private static final long MAX_TRANSPORT_RECOVERY_DELAY_MILLIS = 30_000L;
    private final Credentials credentials;
    private final Factory factory;
    private final Scheduler scheduler;
    private final Networks networks;
    private final SessionScope scope;
    private final String sessionId;
    private final AtomicBoolean closed = new AtomicBoolean(), started = new AtomicBoolean();
    private final AtomicReference<Attempt> current = new AtomicReference<>();
    /** Consecutive transport rebuilds without a successful CONNECT; drives capped backoff. */
    private final AtomicInteger recoveryStreak = new AtomicInteger();
    private volatile RealtimePorts.Listener listener;
    private volatile Subscription cleanup = Subscription.NONE;
    private volatile boolean refreshed;
    /** Reachability of the last CONNECT/callback; false makes the UI banner while the wire lives. */
    private volatile boolean networkReachable = true;

    public SessionChatSocket(URI origin, SessionStore store, HttpApi api, SessionScope scope) {
        this(origin, store, api, scope, null);
    }

    /** {@code context} supplies platform reachability; null keeps the socket to ping-timeout only. */
    public SessionChatSocket(URI origin, SessionStore store, HttpApi api, SessionScope scope,
            android.content.Context context) {
        this(binding(store, api, scope), scope, (token, listener) -> {
            SocketIoConnection connection = new SocketIoConnection(origin, token, listener);
            return new Wire() {
                public Subscription command(String name, JSONObject body, SocketIoConnection.Reply reply) {
                    com.example.androidmessageapp.core.contracts.Subscription handle = connection.command(name, body, reply);
                    return handle::close;
                }
                public void close() { connection.close(); }
            };
        }, defaultScheduler(), context == null ? null : new AndroidNetworks(context));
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
            public long expiresAtMillis() { return store.accessExpiresAtMillis(); }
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
        this(credentials, scope, factory, defaultScheduler(), null);
    }

    SessionChatSocket(Credentials credentials, SessionScope scope, Factory factory, Scheduler scheduler) {
        this(credentials, scope, factory, scheduler, null);
    }

    SessionChatSocket(Credentials credentials, SessionScope scope, Factory factory, Scheduler scheduler,
            Networks networks) {
        this.credentials = Objects.requireNonNull(credentials);
        this.scheduler = Objects.requireNonNull(scheduler);
        this.scope = Objects.requireNonNull(scope);
        this.networks = networks;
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
        if (networks != null) networks.watch(this::reachable);
        open(null);
        return this::close;
    }

    /**
     * Platform reachability. Losing the network must surface immediately: a lost radio cannot
     * deliver the server ping, so relying on ping timeout left the screen claiming to be online
     * for up to a minute. A restored network re-opens the wire at once instead of waiting for the
     * recovery watchdog, and an existing live wire is left alone because reachability is advisory.
     *
     * <p>Handsets report {@code onAvailable}/{@code onLost} on every Wi-Fi flap, so this signal is
     * not a reliable predictor of a dead socket. A restored network must therefore also retract the
     * banner it caused: previously the socket stayed "offline" for the rest of the screen's life
     * even though the transport had never dropped (messages kept arriving behind the banner).
     */
    private void reachable(boolean reachable) {
        Attempt attempt = current.get();
        boolean restored = reachable && !networkReachable;
        networkReachable = reachable;
        if (attempt == null || !active(attempt)) return;
        if (restored) ConnectionDiagnostics.log("android network=RESTORED");
        // A missing wire is expected during refresh. Never reconnect with the expired
        // bearer or cancel an in-flight refresh on a capabilities update.
        if (attempt.refreshing.get()) {
            if (restored) retryNetworkRefresh(attempt);
            return;
        }
        if (reachable) {
            if (attempt.wire != null && !attempt.connected) {
                // A network capability update is not a transport CONNECT. Keep the
                // watchdog armed unless a restored network can rebuild a dropped wire.
                if (restored && attempt.dropped) open(attempt);
                return;
            }
            attempt.cancelRecovery();
            recoveryStreak.set(0);
            if (attempt.wire == null) { if (attempt.dropped) open(attempt); return; }
            // The wire was never torn down for an advisory drop, so tell the surface it is live
            // again; otherwise a two-second Wi-Fi flap pins the offline banner until the next
            // real transport event. Only the confirmed CONNECT is reported, never a guess.
            if (restored && attempt.connected) {
                listener.connected();
            }
            return;
        }
        if (attempt.wire == null) return;
        // Do not tear the wire down: it may still be delivering. Only report the expected drop.
        attempt.cancelRecovery();
        ConnectionDiagnostics.log("android network=UNAVAILABLE");
        listener.disconnected(new ChatFailure("OFFLINE"));
        scheduleRecovery(attempt);
    }

    private boolean active() { return !closed.get() && credentials.active(); }
    private boolean active(Attempt attempt) { return active() && current.get() == attempt && !attempt.stopped.get(); }

    /** Resume a dropped connection without disturbing live calls or an in-flight handshake. */
    public void foreground() {
        Attempt attempt = current.get();
        if (attempt == null || !active(attempt)) return;
        if (attempt.deferred.compareAndSet(true, false)) {
            refreshed = true;
            resumeRefresh(attempt);
        } else if (attempt.refreshing.get()) {
            retryNetworkRefresh(attempt);
        } else if (attempt.dropped) {
            recoveryStreak.set(0);
            open(attempt);
        } else if (attempt.connected && (attempt.renewAt <= System.currentTimeMillis()
                || !Objects.equals(attempt.token, credentials.token()))) {
            renew(attempt);
        }
    }

    private boolean foregroundAllowed() { return networks == null || networks.foreground(); }

    private void planRenewal(Attempt attempt) {
        long expiry = credentials.expiresAtMillis();
        if (expiry == Long.MAX_VALUE) return;
        long remaining = expiry - System.currentTimeMillis();
        long lead = Math.min(120_000L, Math.max(0, remaining / 4));
        attempt.renewAt = expiry - lead;
        scheduleRenewal(attempt, Math.max(1000L, remaining - lead));
    }

    private void scheduleRenewal(Attempt attempt, long delay) {
        attempt.renewTimer.close();
        if (!active(attempt) || !attempt.connected || attempt.refreshing.get()) return;
        try {
            attempt.renewTimer = scheduler.schedule(delay, () -> {
                if (active(attempt) && foregroundAllowed()) renew(attempt);
            });
            if (!active(attempt)) attempt.renewTimer.close();
        } catch (java.util.concurrent.RejectedExecutionException ignored) { /* closed */ }
    }

    // Keep serving messages while HTTP rotates credentials and the server acknowledges them.
    private void renew(Attempt attempt) {
        if (!active(attempt) || !attempt.connected || attempt.refreshing.get()
                || !attempt.renewing.compareAndSet(false, true)) return;
        attempt.renewTimer.close();
        if (!Objects.equals(credentials.token(), attempt.token)) { updateWire(attempt); return; }
        try {
            attempt.renewRequest = credentials.refresh(new ChatApi.Callback<Boolean>() {
                public void onSuccess(Boolean ignored) { updateWire(attempt); }
                public void onFailure(ChatFailure error) {
                    if (!active(attempt) || attempt.refreshing.get()) return;
                    attempt.renewing.set(false);
                    if (error.endsSession()) { terminate(error.code); return; }
                    ConnectionDiagnostics.log("socket.io renewal deferred");
                    scheduleRenewal(attempt, 15_000L);
                }
            });
            if (!active(attempt)) attempt.renewRequest.close();
        } catch (RuntimeException rejected) {
            attempt.renewing.set(false);
            scheduleRenewal(attempt, 15_000L);
        }
    }

    private void updateWire(Attempt attempt) {
        if (!active(attempt) || attempt.refreshing.get()) return;
        Wire wire = attempt.wire;
        String token = credentials.token();
        if (!attempt.connected || wire == null || token == null) {
            attempt.renewing.set(false);
            return;
        }
        try {
            JSONObject body = new JSONObject().put("requestId", java.util.UUID.randomUUID().toString())
                    .put("accessToken", token);
            attempt.renewAck = wire.command("auth.refresh", body, (data, error) -> {
                if (!active(attempt) || attempt.refreshing.get()) return;
                if ("SESSION_REVOKED".equals(error)) { terminate(error); return; }
                if (error != null || !(data instanceof JSONObject)
                        || ((JSONObject) data).optString("expiresAt").isEmpty()) {
                    // Old gateways and lost ACKs need one new handshake with the rotated token.
                    reconnectRenewed(attempt);
                    return;
                }
                attempt.token = token;
                planRenewal(attempt);
                attempt.renewing.set(false);
                ConnectionDiagnostics.log("socket.io session renewed");
            });
            if (!active(attempt)) attempt.renewAck.close();
        } catch (JSONException | RuntimeException error) { reconnectRenewed(attempt); }
    }

    private void reconnectRenewed(Attempt attempt) {
        if (!active(attempt) || !attempt.refreshing.compareAndSet(false, true)) return;
        listener.disconnected(new ChatFailure("OFFLINE"));
        open(attempt);
    }

    private void resumeRefresh(Attempt attempt) {
        if (!active(attempt)) return;
        if (!foregroundAllowed()) { attempt.deferred.set(true); return; }
        if (!Objects.equals(attempt.token, credentials.token())) open(attempt);
        else reauthenticate(attempt);
    }

    private void retryNetworkRefresh(Attempt attempt) {
        if (attempt.networkRetry.compareAndSet(true, false)) {
            attempt.retry.close();
            resumeRefresh(attempt);
        }
    }

    private void open(Attempt expected) {
        if (!active()) { close(); return; }
        Attempt attempt = new Attempt();
        // Foreground, network restoration and the watchdog may race for the same attempt.
        if (!current.compareAndSet(expected, attempt)) return;
        if (expected != null) expected.close();
        if (!active(attempt)) { attempt.close(); return; }
        try {
            String token = credentials.token();
            if (token == null) { close(); return; }
            attempt.token = token;
            // A restored session can be days old. Refresh before sending an expired handshake.
            if (!refreshed && credentials.expiresAtMillis() <= System.currentTimeMillis()) {
                attempt.refreshing.set(true);
                if (!foregroundAllowed()) { attempt.deferred.set(true); return; }
                refreshed = true;
                resumeRefresh(attempt);
                return;
            }
            Wire wire = factory.open(token, new SocketIoConnection.Listener() {
                public void connected() {
                    if (!active(attempt) || attempt.refreshing.get()) return;
                    // The transport came back on its own: the watchdog must not rebuild it.
                    attempt.cancelRecovery();
                    attempt.dropped = false;
                    attempt.connected = true;
                    recoveryStreak.set(0);
                    refreshed = false;
                    planRenewal(attempt);
                    listener.connected();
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
        attempt.connected = false;
        attempt.renewTimer.close();
        attempt.dropped = true;
        if ("TOKEN_EXPIRED".equals(code) || "SERVER_DISCONNECT".equals(code)) {
            if (!attempt.refreshing.compareAndSet(false, true)) return;
            attempt.cancelRecovery();
            listener.disconnected(new ChatFailure(code));
            attempt.stopWire();
            if (!active(attempt)) return;
            if (!foregroundAllowed()) { attempt.deferred.set(true); return; }
            if (refreshed) { terminate("AUTH_REQUIRED"); return; }
            refreshed = true;
            resumeRefresh(attempt);
        } else {
            if (attempt.refreshing.get()) return;
            listener.disconnected(new ChatFailure(code));
            if (new ChatFailure(code).endsSession()) { credentials.revoke(); close(); return; }
            // A malformed/foreign frame is untrusted: drop that wire, never the session. Closing
            // the coordinator here used to strand an authenticated app until process death.
            if ("INVALID_RESPONSE".equals(code)) attempt.stopWire();
            // A transport drop is our own problem to repair. socket.io does not reconnect once
            // its manager has been destroyed, so the watchdog verifies recovery and rebuilds the
            // wire only when the transport never reports CONNECTED again.
            scheduleRecovery(attempt);
        }
    }

    /**
     * Rebuild the wire unless the transport reports CONNECTED first, then retry with capped
     * backoff. Without this a dropped transport stays dead for the life of the process: the
     * cached graph is reused by {@code ChatSession.open}, so only a restart cleared it before.
     */
    private void scheduleRecovery(Attempt attempt) {
        if (!active(attempt) || attempt.refreshing.get()) return;
        // Socket.IO may report errors faster than the deadline. Keep the earliest retry.
        if (!attempt.recoveryPending.compareAndSet(false, true)) return;
        // The streak lives on the socket, not the attempt: a rebuild creates a new attempt and
        // would otherwise restart the backoff at the first rung forever.
        int count = recoveryStreak.incrementAndGet();
        long delay = Math.min(MAX_TRANSPORT_RECOVERY_DELAY_MILLIS,
                TRANSPORT_RECOVERY_DELAY_MILLIS << Math.min(count - 1, 3));
        final Subscription handle;
        try {
            handle = scheduler.schedule(delay, () -> {
                if (!attempt.recoveryPending.compareAndSet(true, false)
                        || !active(attempt) || attempt.refreshing.get()) return;
                // The wire never dropped; only the platform's reachability report did. Rebuilding
                // it would discard live subscriptions and a connected socket, so confirm the
                // existing transport instead (ChatRealtime resubscribes and clears the banner).
                if (attempt.connected && attempt.wire != null) {
                    listener.connected();
                    return;
                }
                open(attempt);
            });
        } catch (RuntimeException rejected) { close(); return; }
        attempt.recovery = handle;
        if (!active(attempt)) handle.close();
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
                    if (active(attempt)) open(attempt);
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
        // A long outage must not permanently close the session-scoped socket.
        boolean networkFailure = "OFFLINE".equals(failure.code) || "NETWORK_ERROR".equals(failure.code)
                || "TRANSPORT_FAILURE".equals(failure.code) || "TIMEOUT".equals(failure.code);
        long delay = Math.min(MAX_REAUTH_DELAY_MILLIS, 1_000L << Math.min(count - 1, 5));
        final Subscription handle;
        try {
            attempt.networkRetry.set(networkFailure);
            handle = scheduler.schedule(delay, () -> {
                if (networkFailure && !attempt.networkRetry.compareAndSet(true, false)) return;
                resumeRefresh(attempt);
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
        if (networks != null) networks.close();
        cleanup.close();
        scheduler.close();
    }

    private static final class Attempt {
        final AtomicBoolean renewing = new AtomicBoolean(), deferred = new AtomicBoolean();
        volatile long renewAt = Long.MAX_VALUE;
        volatile String token;
        volatile Subscription renewTimer = Subscription.NONE, renewRequest = Subscription.NONE, renewAck = Subscription.NONE;
        final AtomicBoolean stopped = new AtomicBoolean(), refreshing = new AtomicBoolean();
        final AtomicInteger retries = new AtomicInteger();
        volatile Wire wire;
        /** The transport reported CONNECT on this attempt; only then may a restore report it. */
        volatile boolean connected, dropped;
        final AtomicBoolean networkRetry = new AtomicBoolean();
        volatile Subscription refresh = Subscription.NONE;
        volatile Subscription retry = Subscription.NONE;
        final AtomicBoolean recoveryPending = new AtomicBoolean();
        volatile Subscription recovery = Subscription.NONE;
        void stopWire() { Wire value = wire; wire = null; if (value != null) value.close(); }
        void cancelRecovery() { recoveryPending.set(false); Subscription value = recovery; recovery = Subscription.NONE; value.close(); }
        void close() {
            stopped.set(true); cancelRecovery(); renewTimer.close(); renewRequest.close(); renewAck.close();
            stopWire(); refresh.close(); retry.close();
        }
    }
}
