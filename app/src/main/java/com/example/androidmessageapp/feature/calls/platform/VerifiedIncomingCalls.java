package com.example.androidmessageapp.feature.calls.platform;

import android.os.Handler;
import android.os.Looper;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.calls.data.CallRepository;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.data.social.rules.InputRules;
import com.example.androidmessageapp.data.social.SocialEvents;
import com.example.androidmessageapp.data.social.rules.EventDeduplicator;
import androidx.lifecycle.Observer;
import org.json.JSONObject;
import java.time.Instant;
import java.util.*;

/** Socket and push converge here. Never starts a service, camera, microphone or Activity. */
public final class VerifiedIncomingCalls implements IncomingCallHandler, AutoCloseable {
    public interface Notifications {
        void incoming(Call call);
        void missed(Call call);
        void dismiss(String callId);
        void clear();
    }
    private final String actorId;
    private final CallRepository repository;
    private final Notifications notifications;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Verification> verifications = new LinkedHashMap<>();
    private final EventDeduplicator missed = new EventDeduplicator(1024);
    private final Set<String> ringing = new HashSet<>();
    private final SocialEvents events;
    private boolean closed;
    private final Observer<JSONObject> observer = e -> {
        if (e == null || e.optJSONObject("data") == null) return;
        String type = e.optString("type"); JSONObject data = e.optJSONObject("data");
        if (type.equals("call.invited") || type.equals("call.updated")) verify(data.optString("callId"), null, data.optLong("version"));
    };
    public VerifiedIncomingCalls(String actorId, CallRepository repository, Notifications notifications, SocialEvents events) {
        this.actorId = actorId; this.repository = repository; this.notifications = notifications; this.events = events;
        events.changes().observeForever(observer);
    }
    @Override public void handle(Map<String, String> push) { handle(push, () -> {}); }
    public void handle(Map<String, String> push, Runnable done) {
        try {
            if (!"1".equals(push.get("version")) || !("call.incoming".equals(push.get("type")) || "call.ended".equals(push.get("type")))) { done.run(); return; }
            String callId = InputRules.id(push.get("callId")), conversationId = InputRules.id(push.get("conversationId")); InputRules.id(push.get("eventId"));
            main.post(() -> {
                verify(callId, conversationId, 0);
                Verification current = verifications.get(callId);
                if (current == null || (!current.pending && current.retry == null)) done.run();
                else current.completions.add(done);
            });
        } catch (RuntimeException ignored) { done.run(); }
    }
    private void verify(String id, String expectedConversation, long minimumVersion) {
        if (closed) return;
        try { InputRules.id(id); } catch (RuntimeException e) { return; }
        Verification verification = verifications.get(id);
        if (verification == null) {
            // Remember recent versions without retaining an unbounded history or request queue.
            if (verifications.size() >= 256) {
                Iterator<Verification> iterator = verifications.values().iterator();
                while (iterator.hasNext()) {
                    Verification old = iterator.next();
                    if (!old.pending && old.retry == null && old.expiry == null) { iterator.remove(); break; }
                }
                if (verifications.size() >= 256) return;
            }
            verification = new Verification(id); verifications.put(id, verification);
        }
        verification.minimumVersion = Math.max(verification.minimumVersion, minimumVersion);
        verification.expectedConversation = expectedConversation;
        verification.revision++; verification.retries = 0;
        if (verification.retry != null) { main.removeCallbacks(verification.retry); verification.retry = null; }
        if (!verification.pending) fetch(verification);
    }
    private void fetch(Verification verification) {
        if (closed) return;
        verification.pending = true;
        long revision = verification.revision;
        String expectedConversation = verification.expectedConversation;
        Subscription request = repository.getFresh(verification.id, new Callback<Call>() {
            public void onSuccess(Call call) {
                verification.pending = false; verification.request = Subscription.NONE;
                if (closed) return;
                if (revision != verification.revision || call.version < verification.minimumVersion) { reconcile(verification); return; }
                try {
                    if (expectedConversation != null && !expectedConversation.equals(call.conversationId)) return;
                    if (verification.latest != null && verification.latest.ended() && !call.ended()) return;
                    verification.latest = call; verification.minimumVersion = Math.max(verification.minimumVersion, call.version);
                    verification.retries = 0;
                    if (call.calleeId.equals(actorId) && call.canControl && call.state.equals("RINGING") && !call.expired(Instant.now())) {
                        if (ringing.add(call.id)) {
                            notifications.incoming(call);
                            verification.expiry = () -> { verification.expiry = null; dismiss(verification); verify(call.id, call.conversationId, call.version); };
                            main.postDelayed(verification.expiry, CallNotifications.remaining(call));
                        }
                    } else {
                        dismiss(verification);
                        if (call.calleeId.equals(actorId) && call.ended() && "MISSED".equals(call.endReason) && missed.first(call.id)) notifications.missed(call);
                    }
                } finally { verification.complete(); }
            }
            public void onError(ApiError error) {
                verification.pending = false; verification.request = Subscription.NONE;
                if (closed) return;
                if (error.accessLost()) dismiss(verification);
                else if (revision != verification.revision) retry(verification, Math.max(250, error.retryAfterMillis));
                else if (error.httpStatus == 0 || error.httpStatus == 429 || error.httpStatus >= 500) {
                    retry(verification, Math.max(500, error.retryAfterMillis));
                }
                if (verification.retry == null) verification.complete();
            }
        });
        if (verification.pending) verification.request = request; else request.close();
    }
    private void reconcile(Verification verification) {
        // An event during GET invalidates its snapshot, including a versionless ended push.
        retry(verification, 250);
    }
    private void retry(Verification verification, long delay) {
        if (++verification.retries > 3) { dismiss(verification); verification.complete(); return; }
        verification.retry = () -> { verification.retry = null; fetch(verification); };
        main.postDelayed(verification.retry, delay);
    }
    private void dismiss(Verification verification) {
        ringing.remove(verification.id); notifications.dismiss(verification.id);
        if (verification.expiry != null) { main.removeCallbacks(verification.expiry); verification.expiry = null; }
    }
    @Override public void close() {
        closed = true; events.changes().removeObserver(observer); main.removeCallbacksAndMessages(null);
        for (Verification verification : verifications.values()) { verification.request.close(); verification.complete(); }
        verifications.clear(); ringing.clear(); missed.clear(); notifications.clear();
    }
    private static final class Verification {
        final String id;
        long revision, minimumVersion;
        int retries;
        boolean pending;
        String expectedConversation;
        Call latest;
        Subscription request = Subscription.NONE;
        Runnable retry, expiry;
        final List<Runnable> completions = new ArrayList<>();
        void complete() {
            for (Runnable done : completions) done.run();
            completions.clear();
        }
        Verification(String id) { this.id = id; }
    }
}
