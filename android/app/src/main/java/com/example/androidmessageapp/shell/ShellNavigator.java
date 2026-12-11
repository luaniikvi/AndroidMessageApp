package com.example.androidmessageapp.shell;

import com.example.androidmessageapp.foundation.contracts.Navigator;
import com.example.androidmessageapp.foundation.contracts.Route;
import com.example.androidmessageapp.foundation.contracts.RouteRegistry;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Executor;

/** Application-scoped routing, with an explicit fallback for every missing feature entry. */
public final class ShellNavigator implements Navigator, RouteRegistry, AutoCloseable {
    public interface Picker { void open(String requestId, PickResult callback); }
    private final Map<Route.Name, Entry> entries = new EnumMap<>(Route.Name.class);
    private final Entry missing;
    private final Executor delivery;
    private Picker picker;
    private boolean authenticated;
    private boolean closed;
    private long scope;

    public ShellNavigator(Entry missing, Executor delivery) {
        this.missing = Objects.requireNonNull(missing, "missing");
        this.delivery = Objects.requireNonNull(delivery, "delivery");
    }

    @Override public synchronized void register(Route.Name name, Entry entry) {
        Objects.requireNonNull(name, "name"); Objects.requireNonNull(entry, "entry");
        if (closed) throw new IllegalStateException("Shell closed");
        if (entries.containsKey(name)) throw new IllegalStateException("Route already registered: " + name);
        entries.put(name, entry);
    }

    /** Pending navigation from an older account cannot execute after a session change. */
    public synchronized void sessionChanged(boolean authenticated) {
        this.authenticated = authenticated;
        picker = null;
        scope++;
    }

    public synchronized void picker(Picker value) { if (!closed) picker = value; }

    public synchronized boolean hasEntry(Route.Name name) { return entries.containsKey(name); }

    @Override public void open(Route route) {
        Objects.requireNonNull(route, "route");
        final long expected;
        synchronized (this) { if (closed) return; expected = scope; }
        delivery.execute(() -> {
            Entry entry; Route target;
            synchronized (ShellNavigator.this) {
                if (closed || scope != expected) return;
                target = authenticated || route.name == Route.Name.Auth ? route : Route.of(Route.Name.Auth, null);
                entry = entries.get(target.name);
                if (entry == null) entry = missing;
            }
            entry.open(target);
        });
    }

    @Override public void pickConversation(String requestId, PickResult callback) {
        pickConversation(requestId, callback, () -> false);
    }

    /** Check cancellation before the queued picker registers its result callback. */
    public void pickConversation(String requestId, PickResult callback,
                                 java.util.function.BooleanSupplier cancelled) {
        Route request = Route.of(Route.Name.PickConversation, requestId);
        Objects.requireNonNull(callback, "callback");
        Objects.requireNonNull(cancelled, "cancelled");
        final long expected;
        synchronized (this) { expected = scope; }
        delivery.execute(() -> {
            if (cancelled.getAsBoolean()) return;
            Picker value;
            synchronized (ShellNavigator.this) {
                value = !closed && authenticated && scope == expected ? picker : null;
            }
            if (value == null) { callback.complete(null); return; }
            java.util.concurrent.atomic.AtomicBoolean completed = new java.util.concurrent.atomic.AtomicBoolean();
            value.open(request.id, result -> {
                if (!completed.compareAndSet(false, true)) return;
                synchronized (ShellNavigator.this) {
                    if (closed || !authenticated || scope != expected) { callback.complete(null); return; }
                }
                callback.complete(result);
            });
        });
    }

    @Override public synchronized void close() {
        closed = true; scope++; picker = null; entries.clear();
    }
}
