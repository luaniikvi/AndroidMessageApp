package com.example.androidmessageapp.feature.social.core;

import java.util.UUID;

/** A timeout keeps the exact payload/key. Editing requires an explicit new operation. */
public final class IdempotentOperation {
    private String key, payload;
    public String begin(String serializedPayload) {
        if (key == null) { key = UUID.randomUUID().toString(); payload = serializedPayload; }
        else if (!payload.equals(serializedPayload)) throw new IllegalStateException("IDEMPOTENCY_CONFLICT");
        return key;
    }
    public void restore(String key, String payload) { this.key = InputRules.id(key); this.payload = payload; }
    public String key() { return key; }
    public String payload() { return payload; }
    public void completed() { key = null; payload = null; }
}
