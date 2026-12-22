package com.example.androidmessageapp.feature.calls;

/** Session-scoped access for service/notification lifecycles, installed by the app shell. */
public final class CallsRuntime {
    private static final androidx.lifecycle.MutableLiveData<CallsHost> host = new androidx.lifecycle.MutableLiveData<>();
    public static androidx.lifecycle.LiveData<CallsHost> sessions() { return host; }
    private CallsRuntime() { }
    public static synchronized CallsHost current() { return host.getValue(); }
    public static synchronized void install(CallsHost value) { host.setValue(java.util.Objects.requireNonNull(value, "host")); }
    public static synchronized void clear(CallsHost value) { if (host.getValue() == value) host.setValue(null); }
}
