package com.example.androidmessageapp.core.realtime;

import com.example.androidmessageapp.core.contracts.Subscription;
import com.example.androidmessageapp.core.contracts.V1Event;
import com.example.androidmessageapp.core.network.ConnectionDiagnostics;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONException;
import org.json.JSONObject;

/** One authenticated Socket.IO namespace connection. The owner fences session identity
 * and may renew credentials for that same session without losing subscriptions.
 * Callbacks run serially on a private worker without holding a caller's locks. Close/cancel
 * suppress queued delivery; a callback already executing may finish. Commands are never retried.
 * Room leases, refresh and catch-up belong to the shared session coordinator above this layer.
 */
public final class SocketIoConnection implements AutoCloseable {
    public interface Listener {
        void connected();
        void disconnected(String code);
        void event(JSONObject envelope);
    }
    public interface Reply { void complete(Object data, String errorCode); }
    interface Engine {
        interface Events {
            void connected();
            void disconnected(String code);
            void event(String name, Object value);
        }
        void start(Events events);
        void emit(String name, JSONObject body, java.util.function.Consumer<Object[]> ack,
                java.util.function.Consumer<String> failure);
        void close();
    }

    private final Engine engine;
    private final Listener listener;
    private final ScheduledThreadPoolExecutor worker;
    private final long timeoutMillis;
    private final AtomicBoolean closed = new AtomicBoolean();
    // Accessed only by the worker.
    private final Map<String, Pending> pending = new HashMap<>();
    private boolean online;

    public SocketIoConnection(URI origin, String accessToken, Listener listener) {
        this(new JavaSocketIoEngine(namespace(origin), token(accessToken)), listener, 10_000);
    }

    static URI namespace(URI origin) {
        if (origin == null || !"https".equalsIgnoreCase(origin.getScheme()) || origin.getHost() == null
                || origin.getRawUserInfo() != null || origin.getRawQuery() != null
                || origin.getRawFragment() != null
                || !(origin.getRawPath().isEmpty() || "/".equals(origin.getRawPath())))
            throw new IllegalArgumentException("HTTPS origin required");
        return origin.resolve("/v1");
    }

    private static String token(String value) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException("Access token required");
        return value;
    }

    SocketIoConnection(Engine engine, Listener listener, long timeoutMillis) {
        this.engine = Objects.requireNonNull(engine);
        this.listener = Objects.requireNonNull(listener);
        if (timeoutMillis < 1) throw new IllegalArgumentException("ACK timeout required");
        this.timeoutMillis = timeoutMillis;
        worker = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "session-socket");
            thread.setDaemon(true);
            return thread;
        });
        worker.setRemoveOnCancelPolicy(true);
        worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        execute(() -> {
            try { engine.start(new Engine.Events() {
                public void connected() { execute(() -> { online = true; listener.connected(); }); }
                public void disconnected(String code) { execute(() -> disconnect(code)); }
                public void event(String name, Object value) {
                    // Snapshot on the engine callback thread before the producer can mutate JSON.
                    String snapshot = value instanceof JSONObject ? value.toString() : null;
                    execute(() -> receive(name, snapshot));
                }
            }); }
            catch (RuntimeException failure) { disconnect("TRANSPORT_FAILURE"); }
        });
    }

    /** Cancelling an ACK wait does not undo a command the server already accepted. */
    public Subscription command(String name, JSONObject body, Reply reply) {
        Objects.requireNonNull(reply);
        final JSONObject copy;
        final String requestId;
        try {
            copy = new JSONObject(Objects.requireNonNull(body).toString());
            Object id = copy.get("requestId");
            if (!(id instanceof String) || ((String) id).isEmpty() || ((String) id).length() > 128)
                throw new IllegalArgumentException("Request id required");
            requestId = (String) id;
        } catch (JSONException invalid) { throw new IllegalArgumentException("Command payload"); }
        if (!isCommand(name)) throw new IllegalArgumentException("Unsupported command");
        Pending request = new Pending(requestId, reply);
        execute(() -> {
            if (request.cancelled.get()) return;
            if (!online) { request.deliver(null, "DISCONNECTED"); return; }
            if (pending.containsKey(requestId)) { request.deliver(null, "DUPLICATE_REQUEST"); return; }
            pending.put(requestId, request);
            request.timer = worker.schedule(() -> request.finish(null, "ACK_TIMEOUT"), timeoutMillis, TimeUnit.MILLISECONDS);
            try {
                engine.emit(name, copy, args -> {
                    String snapshot = args != null && args.length == 1 && args[0] instanceof JSONObject
                            ? args[0].toString() : null;
                    execute(() -> request.ack(snapshot));
                }, code -> execute(() -> request.finish(null, safeCode(code, "TRANSPORT_FAILURE"))));
            } catch (RuntimeException failure) { request.finish(null, "TRANSPORT_FAILURE"); }
        });
        return () -> {
            request.cancelled.set(true);
            execute(request::remove);
        };
    }

    private static boolean isCommand(String name) {
        return "conversation.subscribe".equals(name) || "conversation.unsubscribe".equals(name)
                || "typing.set".equals(name) || "call.signal".equals(name) || "auth.refresh".equals(name);
    }

    private void receive(String name, String snapshot) {
        if (!online) return;
        final V1Event event;
        try {
            event = V1Event.parse(snapshot == null ? null : new JSONObject(snapshot));
            if (!event.type.equals(name)) throw new IllegalArgumentException("Event name");
        } catch (JSONException | IllegalArgumentException invalid) {
            // Fail this connection explicitly; the owner decides whether to create a new one.
            disconnect("INVALID_RESPONSE");
            close();
            return;
        }
        listener.event(event.toJson());
    }

    private void disconnect(String code) {
        online = false;
        String safe = safeCode(code, "DISCONNECTED");
        for (Pending request : pending.values().toArray(new Pending[0])) request.finish(null, safe);
        if (!closed.get()) listener.disconnected(safe);
    }

    private static String safeCode(String value, String fallback) {
        return value != null && value.matches("[A-Z][A-Z0-9_]{0,63}") ? value : fallback;
    }

    private void execute(Runnable action) {
        if (closed.get()) return;
        try { worker.execute(() -> { if (!closed.get()) action.run(); }); }
        catch (RejectedExecutionException ignored) { /* close won the race */ }
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        worker.execute(() -> {
            for (Pending request : pending.values().toArray(new Pending[0])) request.remove();
            online = false;
            engine.close();
        });
        worker.shutdown();
    }

    private final class Pending {
        final String id;
        final Reply reply;
        final AtomicBoolean cancelled = new AtomicBoolean();
        ScheduledFuture<?> timer;
        Pending(String id, Reply reply) { this.id = id; this.reply = reply; }
        void ack(String snapshot) {
            if (pending.get(id) != this) return;
            try {
                if (snapshot == null) throw new IllegalArgumentException();
                JSONObject ack = new JSONObject(snapshot);
                if (!id.equals(ack.get("requestId")) || !(ack.get("ok") instanceof Boolean))
                    throw new IllegalArgumentException();
                if (ack.getBoolean("ok")) {
                    Object data = ack.get("data");
                    finish(data == JSONObject.NULL ? null : data, null);
                } else {
                    Object rawCode = ack.getJSONObject("error").get("code");
                    if (!(rawCode instanceof String)
                            || !rawCode.equals(safeCode((String) rawCode, null))) throw new IllegalArgumentException();
                    ConnectionDiagnostics.log("socket.io ack server=" + ConnectionDiagnostics.serverCode((String) rawCode));
                    finish(null, (String) rawCode);
                }
            } catch (JSONException | IllegalArgumentException invalid) { finish(null, "INVALID_RESPONSE"); }
        }
        void finish(Object data, String code) {
            if (pending.get(id) != this) return;
            if ("ACK_TIMEOUT".equals(code)) ConnectionDiagnostics.log("socket.io cause=ACK_TIMEOUT");
            remove();
            deliver(data, code);
        }
        void remove() {
            if (pending.get(id) == this) pending.remove(id);
            if (timer != null) timer.cancel(false);
        }
        void deliver(Object data, String code) {
            if (!closed.get() && !cancelled.get()) reply.complete(data, code);
        }
    }
}
