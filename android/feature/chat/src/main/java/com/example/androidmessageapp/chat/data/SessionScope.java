package com.example.androidmessageapp.chat.data;

/** Identity of one activation, not a bearer token. Same-user login creates a new scope. */
public final class SessionScope {
    public final String userId;
    public final long generation;

    /** The scope carries no credential; adapters may construct a test scope. */
    public SessionScope(String userId, long generation) {
        this.userId = com.example.androidmessageapp.chat.models.ChatValues.id(userId);
        this.generation = generation;
    }
}
