package com.example.androidmessageapp.feature.social.demo;

import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.*;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.social.data.Json;
import org.json.JSONObject;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

public final class FakeRealtimeClient implements RealtimeClient {
    private final MutableLiveData<ConnectionState> state = new MutableLiveData<>(ConnectionState.CONNECTED);
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    public LiveData<ConnectionState> connectionState() { return state; }
    public Subscription addEventListener(Listener listener) { listeners.add(listener); return () -> listeners.remove(listener); }
    public Subscription subscribe(String id, Callback<Void> callback) { callback.onSuccess(null); return Subscription.NONE; }
    public Subscription unsubscribe(String id, Callback<Void> callback) { callback.onSuccess(null); return Subscription.NONE; }
    public Subscription typing(String id, boolean value, Callback<Void> callback) { callback.onSuccess(null); return Subscription.NONE; }
    public Subscription sendCallSignal(JSONObject signal, Callback<Void> callback) { main.post(() -> callback.onSuccess(null)); return Subscription.NONE; }
    public void emit(String type, String conversationId, JSONObject data) {
        JSONObject e = Json.object("eventId", UUID.randomUUID().toString(), "version", 1, "type", type, "occurredAt", Instant.now().toString(), "conversationId", conversationId, "data", data);
        main.post(() -> { for (Listener listener : listeners) listener.onEvent(e); });
    }
}
