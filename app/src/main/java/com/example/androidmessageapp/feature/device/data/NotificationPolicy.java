package com.example.androidmessageapp.feature.device.data;

import java.util.LinkedHashSet;
import java.util.Set;

public final class NotificationPolicy {
    private final LinkedHashSet<String> seen = new LinkedHashSet<>();

    public synchronized boolean claim(String messageId) {
        if (!this.seen.add(messageId)) {
            return false;
        }
        while (this.seen.size() > 512) {
            this.seen.remove(this.seen.iterator().next());
        }
        return true;
    }

    public synchronized Set<String> snapshot() {
        return new LinkedHashSet<String>(this.seen);
    }

    public synchronized void restore(Set<String> ids) {
        this.seen.clear();
        for (String id2 : ids) {
            this.claim(id2);
        }
    }

    public synchronized void clear() {
        this.seen.clear();
    }
}

