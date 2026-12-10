package com.example.androidmessageapp.foundation.contracts;

import androidx.lifecycle.LiveData;
import org.json.JSONObject;

/** N5 owns the one Socket.IO connection. All callbacks may arrive on a worker thread. */
public interface RealtimeClient {
    enum ConnectionState { CONNECTED, CONNECTING, DISCONNECTED }
    LiveData<ConnectionState> connectionState();
    Subscription addEventListener(Listener listener);
    /** Additive adapter: existing N5 JSON implementations keep their original signature. */
    default Subscription addTypedEventListener(TypedListener listener) {
        java.util.Objects.requireNonNull(listener, "listener");
        return addEventListener(envelope -> {
            V1Event event;
            try { event = V1Event.parse(envelope); }
            catch (IllegalArgumentException malformed) { return; }
            listener.onEvent(event);
        });
    }
    /** Logical room lease. N5 ref-counts across features, restores leases on reconnect,
     * and releases only this caller's lease when close() is invoked. */
    Subscription subscribe(String conversationId, Callback<Void> callback);
    Subscription unsubscribe(String conversationId, Callback<Void> callback);
    Subscription typing(String conversationId, boolean value, Callback<Void> callback);
    Subscription sendCallSignal(JSONObject signal, Callback<Void> callback);
    interface Listener { void onEvent(JSONObject envelope); }
    interface TypedListener { void onEvent(V1Event envelope); }
}
