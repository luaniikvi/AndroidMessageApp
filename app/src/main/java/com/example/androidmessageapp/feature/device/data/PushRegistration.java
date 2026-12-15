package com.example.androidmessageapp.feature.device.data;

import java.util.Objects;
import java.util.function.Consumer;

/** Serializes device writes so an old rotation cannot overwrite a newer token/account. */
public final class PushRegistration {
    public interface Writer { void register(String token, Consumer<Boolean> done); }
    private final Writer writer;
    private String identity, token, registered;
    private boolean busy;
    public PushRegistration(Writer writer) { this.writer = writer; }
    public synchronized void session(String identity) {
        if (!Objects.equals(this.identity, identity)) { this.identity = identity; registered = null; }
        drain();
    }
    public synchronized void token(String token) {
        if (token == null || token.trim().isEmpty() || token.length() > 4096) return;
        this.token = token; drain();
    }
    public synchronized void retry() { registered = null; drain(); }
    private void drain() {
        if (busy || identity == null || token == null) return;
        String key = identity + ":" + token;
        if (key.equals(registered)) return;
        String expectedIdentity = identity, expectedToken = token;
        busy = true;
        writer.register(token, success -> {
            synchronized (PushRegistration.this) {
                busy = false;
                boolean current = Objects.equals(expectedIdentity, identity) && Objects.equals(expectedToken, token);
                if (success && current) registered = key;
                // Failed current requests retry on the next explicit refresh, never spin offline.
                if (!current) drain();
            }
        });
    }
}
