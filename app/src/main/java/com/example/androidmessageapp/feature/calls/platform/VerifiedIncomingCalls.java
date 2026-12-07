package com.example.androidmessageapp.feature.calls.platform;

import android.os.Handler;
import android.os.Looper;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.calls.data.CallRepository;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.n4.core.InputRules;
import com.example.androidmessageapp.feature.n4.data.N4Events;
import androidx.lifecycle.Observer;
import org.json.JSONObject;
import java.time.Instant;
import java.util.*;

/** Socket and push converge here. Never starts a service, camera, microphone or Activity. */
public final class VerifiedIncomingCalls implements IncomingCallHandler, AutoCloseable {
    private final String actorId;
    private final CallRepository repository;
    private final CallNotifications notifications;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Subscription> requests = new HashMap<>();
    private final Set<String> ringing = new HashSet<>();
    private final N4Events events;
    private boolean closed;
    private final Observer<JSONObject> observer = e -> {
        if (e == null || e.optJSONObject("data") == null) return;
        String type = e.optString("type"); JSONObject data = e.optJSONObject("data");
        if (type.equals("call.invited") || type.equals("call.updated")) verify(data.optString("callId"), null);
    };
    public VerifiedIncomingCalls(String actorId, CallRepository repository, CallNotifications notifications, N4Events events) {
        this.actorId = actorId; this.repository = repository; this.notifications = notifications; this.events = events;
        events.changes().observeForever(observer);
    }
    @Override public void handle(Map<String, String> push) {
        try {
            if (!"1".equals(push.get("version")) || !("call.incoming".equals(push.get("type")) || "call.ended".equals(push.get("type")))) return;
            String callId = InputRules.id(push.get("callId")), conversationId = InputRules.id(push.get("conversationId")); InputRules.id(push.get("eventId"));
            main.post(() -> verify(callId, conversationId));
        } catch (RuntimeException ignored) { }
    }
    private void verify(String id, String expectedConversation) {
        if (closed || requests.containsKey(id)) return;
        try { InputRules.id(id); } catch (RuntimeException e) { return; }
        requests.put(id, Subscription.NONE);
        Subscription request = repository.get(id, new Callback<Call>() {
            public void onSuccess(Call call) {
                requests.remove(id); if (closed || (expectedConversation != null && !expectedConversation.equals(call.conversationId))) return;
                if (call.calleeId.equals(actorId) && call.canControl && call.state.equals("RINGING") && !call.expired(Instant.now())) {
                    if (ringing.add(id)) {
                        notifications.incoming(call);
                        main.postDelayed(() -> { ringing.remove(id); notifications.dismiss(id); verify(id, call.conversationId); }, CallNotifications.remaining(call));
                    }
                } else { ringing.remove(id); notifications.dismiss(id); }
            }
            public void onError(ApiError error) { requests.remove(id); if (error.accessLost()) { ringing.remove(id); notifications.dismiss(id); } }
        });
        if (requests.containsKey(id)) requests.put(id, request);
    }
    @Override public void close() {
        closed = true; events.changes().removeObserver(observer); main.removeCallbacksAndMessages(null);
        for (Subscription request : requests.values()) request.close(); requests.clear(); ringing.clear(); notifications.clear();
    }
}
