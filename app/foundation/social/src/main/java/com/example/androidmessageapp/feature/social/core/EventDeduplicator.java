package com.example.androidmessageapp.feature.social.core;

import java.util.LinkedHashSet;

/** Bounded to avoid leaking every event seen during a long-lived session. */
public final class EventDeduplicator {
    private final LinkedHashSet<String> seen = new LinkedHashSet<>();
    private final int capacity;
    public EventDeduplicator(int capacity) { if (capacity < 1) throw new IllegalArgumentException(); this.capacity = capacity; }
    public synchronized boolean first(String eventId) {
        InputRules.id(eventId);
        if (!seen.add(eventId)) return false;
        if (seen.size() > capacity) seen.remove(seen.iterator().next());
        return true;
    }
    public synchronized void clear() { seen.clear(); }
}
