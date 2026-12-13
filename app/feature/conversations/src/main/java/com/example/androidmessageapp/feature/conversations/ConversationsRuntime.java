package com.example.androidmessageapp.feature.conversations;

/** Session-scoped feature entry access; contains no app-shell implementation import. */
public final class ConversationsRuntime {
    private static ConversationsHost host;
    private ConversationsRuntime() { }
    public static synchronized ConversationsHost current() { return host; }
    public static synchronized void install(ConversationsHost value) { host = java.util.Objects.requireNonNull(value, "host"); }
    public static synchronized void clear(ConversationsHost value) { if (host == value) host = null; }
}
