package com.example.androidmessageapp.feature.device.platform;

import com.example.androidmessageapp.feature.chat.ui.ChatSurfaceSession;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Aggregates MAIN and BUBBLE visibility leases without retaining Android owners. */
public final class DeviceChatVisibility implements ChatSurfaceSession.Visibility {
    private final Map<String, String> surfaces = new HashMap<>();
    private final Consumer<Set<String>> sink;
    private boolean closed;

    public DeviceChatVisibility(Consumer<Set<String>> sink) {
        this.sink = java.util.Objects.requireNonNull(sink);
    }

    @Override public synchronized void setVisible(String surfaceId, String conversationId) {
        if (closed) return;
        surfaces.put(uuid(surfaceId), uuid(conversationId));
        publish();
    }

    @Override public synchronized void remove(String surfaceId) {
        if (closed) return;
        surfaces.remove(uuid(surfaceId));
        publish();
    }

    public synchronized void clear() {
        surfaces.clear();
        publish();
    }

    public synchronized void close() {
        if (closed) return;
        surfaces.clear();
        closed = true;
        sink.accept(Collections.emptySet());
    }

    private void publish() { sink.accept(Collections.unmodifiableSet(new HashSet<>(surfaces.values()))); }
    private static String uuid(String value) {
        UUID parsed = UUID.fromString(java.util.Objects.requireNonNull(value));
        if (!parsed.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException("Invalid visibility id");
        return parsed.toString();
    }
}
