package com.example.androidmessageapp.feature.chat.ui;

import com.example.androidmessageapp.feature.chat.data.Subscription;
import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Per-view visibility lease. MAIN and BUBBLE never share this instance.
 * Calls are serialized on the host UI thread. A lease ends on stop, not just destroy. */
public final class ChatSurfaceSession implements Subscription {
    public enum Host { MAIN, BUBBLE }
    public interface Visibility {
        void setVisible(String surfaceId, String conversationId);
        void remove(String surfaceId);
    }
    public interface Lease extends Subscription {
        void visibleMessages(Collection<String> ids);
        void typing(boolean value);
        default java.util.Set<String> typingUsers() { return Collections.emptySet(); }
        /** Offline/subscribe failure to surface, or null when synced. */
        default com.example.androidmessageapp.feature.chat.data.ChatFailure syncFailure() { return null; }
        /** Explicit user retry of subscribe/catch-up; never retries a denied room. */
        default void retrySync() { }
    }
    public interface Leases { Lease open(String conversationId); }

    public final Host host;
    public final String surfaceId = UUID.randomUUID().toString();
    private final String conversationId;
    private final Visibility tracker;
    private final Leases leases;
    private final BooleanSupplier active;
    private Lease lease;
    private boolean closed;

    public ChatSurfaceSession(String conversationId, Host host, Visibility tracker,
            Leases leases, BooleanSupplier active) {
        this.conversationId = com.example.androidmessageapp.feature.chat.model.ChatValues.id(conversationId);
        this.host = Objects.requireNonNull(host);
        this.tracker = Objects.requireNonNull(tracker);
        this.leases = Objects.requireNonNull(leases);
        this.active = Objects.requireNonNull(active);
    }

    public void start() {
        if (closed || lease != null || !active.getAsBoolean()) return;
        lease = Objects.requireNonNull(leases.open(conversationId));
        tracker.setVisible(surfaceId, conversationId);
    }

    /** Only fully/partly visible server message IDs from the view's current layout. */
    public void visibleMessages(Collection<String> ids) {
        if (!active.getAsBoolean()) { stop(); return; }
        if (lease != null) lease.visibleMessages(ids);
    }

    public void typing(boolean value) {
        if (!active.getAsBoolean()) { stop(); return; }
        if (lease != null) lease.typing(value);
    }

    public java.util.Set<String> typingUsers() {
        return lease != null && active.getAsBoolean() ? lease.typingUsers() : Collections.emptySet();
    }

    /** Sync failure for the visible offline/retry affordance, or null when healthy. */
    public com.example.androidmessageapp.feature.chat.data.ChatFailure syncFailure() {
        if (!active.getAsBoolean() || lease == null) return null;
        return lease.syncFailure();
    }

    /** Explicit retry; the coordinator reconciles the lease instead of stacking a new one. */
    public void retrySync() {
        if (!active.getAsBoolean() || lease == null) return;
        lease.retrySync();
    }

    public void stop() {
        if (lease != null) {
            Lease previous = lease;
            lease = null;
            try {
                previous.visibleMessages(Collections.emptyList());
                previous.typing(false);
            } finally {
                try { previous.close(); }
                finally { tracker.remove(surfaceId); }
            }
        }
    }

    @Override public void close() { closed = true; stop(); }
}
