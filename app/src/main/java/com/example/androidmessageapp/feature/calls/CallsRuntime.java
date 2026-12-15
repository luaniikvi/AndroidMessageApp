package com.example.androidmessageapp.feature.calls;

/** Session-scoped access for service/notification lifecycles, installed by the app shell. */
public final class CallsRuntime {
    private static CallsHost host;
    private CallsRuntime() { }
    public static synchronized CallsHost current() { return host; }
    public static synchronized void install(CallsHost value) { host = java.util.Objects.requireNonNull(value, "host"); }
    public static synchronized void clear(CallsHost value) { if (host == value) host = null; }
}
