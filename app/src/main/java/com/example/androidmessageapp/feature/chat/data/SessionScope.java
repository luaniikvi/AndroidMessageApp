package com.example.androidmessageapp.feature.chat.data;

/** Identity of one activation, not a bearer token. Same-user login creates a new scope. */
public final class SessionScope {
    public final String userId;
    public final long generation;
    private volatile boolean valid = true;

    boolean valid() { return valid; }
    void invalidate() { valid = false; }

    /** The scope carries no credential; adapters may construct a test scope. */
    public SessionScope(String userId, long generation) {
        this.userId = com.example.androidmessageapp.feature.chat.model.ChatValues.id(userId);
        this.generation = generation;
    }
}
