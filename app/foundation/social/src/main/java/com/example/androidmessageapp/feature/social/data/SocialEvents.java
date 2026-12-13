package com.example.androidmessageapp.feature.social.data;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.social.core.EventDeduplicator;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executor;

/** One listener per graph. LiveData invalidations are state, never navigation commands. */
public final class SocialEvents implements AutoCloseable {
    private final RealtimeClient realtime;
    private final Executor delivery;
    private final Subscription subscription;
    private final Map<String, Integer> rooms = new HashMap<>();
    private final Map<String, Subscription> leases = new HashMap<>();
    private final Map<String, Object> roomTokens = new HashMap<>();
    public static final class RoomFailure {
        public final String conversationId; public final ApiError error;
        RoomFailure(String id, ApiError error) { conversationId = id; this.error = error; }
    }
    public final MutableLiveData<RoomFailure> roomFailures = new MutableLiveData<>();
    public final MutableLiveData<Long> reconnects = new MutableLiveData<>(0L);
    private final EventDeduplicator dedup = new EventDeduplicator(2048);
    private final MutableLiveData<JSONObject> changes = new MutableLiveData<>();
    private boolean closed;
    public SocialEvents(RealtimeClient realtime, Executor delivery) {
        this.realtime = realtime; this.delivery = delivery;
        subscription = realtime.addEventListener(envelope -> {
            try {
                if (Json.number(envelope, "version", 1) != 1) return;
                Json.time(envelope, "occurredAt", false); Json.nullableId(envelope, "conversationId");
                String type = Json.text(envelope, "type"); JSONObject data = envelope.getJSONObject("data");
                switch (type) {
                    case "conversation.updated": Json.id(data, "conversationId"); break;
                    case "membership.changed": Json.id(data, "conversationId"); Json.id(data, "userId"); Json.oneOf(data, "action", "ADDED", "REMOVED", "ROLE_CHANGED"); break;
                    case "poll.updated": Json.id(data, "pollId"); Json.number(data, "version", 1); break;
                    case "call.invited": case "call.updated": Json.id(data, "callId"); Json.number(data, "version", 1); break;
                    case "call.signal": Json.id(data, "callId"); Json.id(data, "signalId"); Json.id(data, "negotiationId"); Json.id(data, "fromUserId"); break;
                    case "session.revoked": Json.id(data, "sessionId"); break;
                    case "presence.changed": data.getJSONObject("activity"); break;
                    default: return;
                }
                JSONObject snapshot = new JSONObject(envelope.toString());
                if (dedup.first(Json.id(snapshot, "eventId"))) delivery.execute(() -> { if (!closed) changes.setValue(snapshot); });
            } catch (Exception ignored) { /* Untrusted/unknown malformed event: ignore without logging PII. */ }
        });
    }
    public LiveData<JSONObject> changes() { return changes; }
    public synchronized Subscription watch(String id) {
        if (closed) return Subscription.NONE;
        int count = rooms.containsKey(id) ? rooms.get(id) : 0;
        rooms.put(id, count + 1);
        if (count == 0) {
            RoomFailure previous = roomFailures.getValue();
            if (previous != null && id.equals(previous.conversationId)) roomFailures.setValue(null);
            Object token = new Object(); roomTokens.put(id, token);
            leases.put(id, realtime.subscribe(id, new Callback<Void>() {
                public void onSuccess(Void unused) { }
                public void onError(ApiError error) { delivery.execute(() -> {
                    synchronized (SocialEvents.this) {
                        if (!closed && roomTokens.get(id) == token) roomFailures.setValue(new RoomFailure(id, error));
                    }
                }); }
            }));
        }
        java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();
        return () -> { synchronized (SocialEvents.this) {
            if (!done.compareAndSet(false, true) || closed) return;
            int remaining = rooms.get(id) - 1;
            if (remaining == 0) { rooms.remove(id); roomTokens.remove(id); Subscription lease = leases.remove(id); if (lease != null) lease.close(); } else rooms.put(id, remaining);
        } };
    }
    public synchronized void reconnect() { if (!closed) reconnects.setValue(reconnects.getValue() + 1); }
    @Override public synchronized void close() {
        if (closed) return; closed = true; subscription.close();
        for (Subscription lease : leases.values()) lease.close(); leases.clear();
        rooms.clear(); roomTokens.clear(); roomFailures.setValue(null); dedup.clear(); changes.setValue(null);
    }
}
