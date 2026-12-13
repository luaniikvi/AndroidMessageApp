package com.example.androidmessageapp.feature.calls.core;

import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.*;
import androidx.lifecycle.Observer;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.calls.data.CallRepository;
import com.example.androidmessageapp.feature.calls.media.MediaEngine;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.n4.core.EventDeduplicator;
import com.example.androidmessageapp.feature.n4.data.*;
import org.json.JSONObject;
import org.webrtc.SurfaceViewRenderer;
import java.time.Instant;
import java.util.*;

/** Session-scoped owner; never owned by an Activity or recreated on rotation. All methods run on main. */
public final class CallController implements AutoCloseable {
    public interface Host {
        boolean foreground();
        void startService(String mode);
        void stopService();
        void dismissIncoming(String callId);
    }
    public final MutableLiveData<Call> call = new MutableLiveData<>();
    public final MutableLiveData<ApiError> error = new MutableLiveData<>();
    public final MutableLiveData<Boolean> busy = new MutableLiveData<>(false);
    public final MutableLiveData<Boolean> micEnabled = new MutableLiveData<>(true);
    public final MutableLiveData<Boolean> cameraEnabled = new MutableLiveData<>(true);
    public final MutableLiveData<Boolean> speakerEnabled = new MutableLiveData<>(false);
    public final MutableLiveData<Boolean> mediaReady = new MutableLiveData<>(false);
    public final MutableLiveData<Boolean> remoteVideoReady = new MutableLiveData<>(false);
    public final MutableLiveData<Boolean> ending = new MutableLiveData<>(false);
    private final CallRepository repository;
    private final RealtimeClient realtime;
    private final MediaEngine.Factory mediaFactory;
    private final Host host;
    private final String actorId;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final EventDeduplicator signals = new EventDeduplicator(1024);
    private final Map<String, Subscription> requests = new HashMap<>();
    private final LiveData<JSONObject> eventSource;
    private final Observer<JSONObject> eventObserver = this::event;
    private final Observer<RealtimeClient.ConnectionState> connectionObserver = this::connection;
    private MediaEngine media, preview;
    private boolean consent, ready, connectedReported, mediaConnected, descriptionAcknowledged, closed, serviceReady;
    private int connectedRetries;
    private Runnable connectedRetry;
    private String negotiationId;
    private final NegotiationWindow negotiations = new NegotiationWindow();
    private long minimumVersion;
    private int reconcileAttempts, deadlineChecks;
    private long mediaGeneration;
    private boolean signalingConnected = true;
    private boolean refreshingIce;
    private Object serviceOwner;
    private final Map<String, Subscription> signalRequests = new HashMap<>();
    private final List<JSONObject> pendingSignals = new ArrayList<>(), outboundIce = new ArrayList<>();
    private SurfaceViewRenderer localRenderer, remoteRenderer;
    private final Runnable disconnectTimeout = this::failMedia;
    private final Runnable expiryCheck = () -> { Call c = call.getValue(); if (c != null && !c.ended()) refresh(c.id); };
    public CallController(String actorId, CallRepository repository, RealtimeClient realtime, N4Events events, MediaEngine.Factory mediaFactory, Host host) {
        this.actorId = actorId; this.repository = repository; this.realtime = realtime; this.mediaFactory = mediaFactory; this.host = host;
        eventSource = events.changes(); eventSource.observeForever(eventObserver); realtime.connectionState().observeForever(connectionObserver);
    }
    public void start(String conversationId, String mode, String key, Callback<Call> callback) {
        Call existing = call.getValue();
        if (closed) { callback.onError(new ApiError("SESSION_REVOKED", 401, null)); return; }
        if (Boolean.TRUE.equals(busy.getValue())) { callback.onError(new ApiError("CALL_STATE_CONFLICT", 409, null)); return; }
        if (existing != null && !existing.ended()) { callback.onError(new ApiError("USER_BUSY", 409, null)); return; }
        if (existing != null) call.setValue(null);
        ending.setValue(false);
        if (!authorizeMedia(mode)) { callback.onError(new ApiError("PERMISSION_DENIED", 403, null)); return; }
        busy.setValue(true); error.setValue(null);
        request("create", cb -> repository.create(conversationId, mode, key, cb), new Callback<Call>() {
            public void onSuccess(Call value) { busy.setValue(false); minimumVersion = 0; apply(value); callback.onSuccess(value); }
            public void onError(ApiError failure) { busy.setValue(false); stopMedia(); error.setValue(failure); callback.onError(failure); }
        });
    }
    public void open(String id) {
        Call current = call.getValue();
        if (current != null && !current.id.equals(id) && !current.ended()) { error.setValue(new ApiError("USER_BUSY", 409, null)); return; }
        if (current == null || !current.id.equals(id)) minimumVersion = 0;
        refresh(id);
    }
    public void refresh(String id) { request("get", cb -> repository.get(id, cb), new Callback<Call>() {
        public void onSuccess(Call value) { apply(value); }
        public void onError(ApiError failure) { error.setValue(failure); if (failure.accessLost()) { stopMedia(); call.setValue(null); } }
    }); }
    public void accept() {
        Call c = call.getValue();
        if (c == null || !c.calleeId.equals(actorId) || !c.state.equals("RINGING") || !c.canControl || Boolean.TRUE.equals(busy.getValue())) return;
        // Verify projection again before granting media authority; a different device may have won.
        busy.setValue(true);
        request("verify", cb -> repository.get(c.id, cb), new Callback<Call>() {
            public void onSuccess(Call latest) {
                apply(latest); busy.setValue(false); Call current = call.getValue();
                if (current == null || !current.id.equals(latest.id) || current.version != latest.version
                        || !current.state.equals("RINGING") || !current.canControl || current.expired(Instant.now())) { refresh(latest.id); return; }
                if (authorizeMedia(current.mode)) action("accept", null);
            }
            public void onError(ApiError failure) { busy.setValue(false); error.setValue(failure); }
        });
    }
    public void resumeMedia() {
        Call c = call.getValue();
        if (c != null && c.canControl && !c.ended() && !Boolean.TRUE.equals(ending.getValue()) && authorizeMedia(c.mode)) maybePrepare();
    }
    private boolean authorizeMedia(String mode) {
        if (!host.foreground()) return false;
        try { consent = true; host.startService(mode); return true; }
        catch (RuntimeException e) { consent = false; error.setValue(new ApiError("PERMISSION_DENIED", 403, null)); return false; }
    }
    public void serviceReady(Object owner) { serviceOwner = owner; serviceReady = true; maybePrepare(); }
    public void serviceStopped(Object owner) { if (serviceOwner == owner) { serviceReady = false; stopMedia(); } }
    public boolean hasConsent() { return consent && !closed; }
    public void permissionDenied() {
        Call c = call.getValue(); stopMedia();
        if (c != null && c.canControl && !c.ended()) {
            if (c.state.equals("RINGING")) action(c.calleeId.equals(actorId) ? "reject" : "cancel", c.calleeId.equals(actorId) ? "PERMISSION_DENIED" : null);
            else action("end", "HANGUP");
        }
        error.setValue(new ApiError("PERMISSION_DENIED", 403, null));
    }
    public void reject() { action("reject", "DECLINED"); }
    public void end() {
        Call c = call.getValue();
        if (c == null || !c.canControl || c.ended()) return;
        // The local user ended capture. A slow/offline HTTP request must not keep devices open.
        ending.setValue(true); stopMedia();
        action(c.state.equals("RINGING") ? (c.callerId.equals(actorId) ? "cancel" : "reject") : "end", c.state.equals("RINGING") ? (c.callerId.equals(actorId) ? null : "DECLINED") : "HANGUP");
    }
    private void action(String action, String reason) {
        Call c = call.getValue(); if (c == null || !c.canControl || Boolean.TRUE.equals(busy.getValue())) return;
        busy.setValue(true); error.setValue(null);
        request("action", cb -> repository.action(c.id, action, reason, cb), new Callback<Call>() {
            public void onSuccess(Call latest) { busy.setValue(false); apply(latest); }
            public void onError(ApiError failure) {
                busy.setValue(false); error.setValue(failure);
                if (failure.accessLost()) { stopMedia(); call.setValue(null); return; }
                // Reconcile an ambiguous timeout; do not repeat a control action blindly.
                refresh(c.id);
            }
        });
    }
    private void apply(Call value) {
        if (closed) return;
        if (!actorId.equals(value.callerId) && !actorId.equals(value.calleeId)) {
            stopMedia(); call.setValue(null); error.setValue(new ApiError("ACCESS_DENIED", 403, null)); return;
        }
        if (value.version < minimumVersion) {
            if (++reconcileAttempts <= 3) handler.postDelayed(() -> refresh(value.id), 250);
            else { stopMedia(); error.setValue(new ApiError("STATE_CONFLICT", 409, null)); }
            return;
        }
        reconcileAttempts = 0;
        Call old = call.getValue();
        if (old != null && old.id.equals(value.id) && !value.supersedes(old)) {
            // A timeout worker can lag behind its deadline. Re-read a bounded number of
            // times without inventing a terminal server state or reopening capture.
            if (value.version == old.version && old.expired(Instant.now()) && !old.ended()) {
                handler.removeCallbacks(expiryCheck);
                if (++deadlineChecks <= 3) handler.postDelayed(expiryCheck, 1000);
                else { stopMedia(); error.setValue(new ApiError("STATE_CONFLICT", 409, null)); }
            }
            return;
        }
        if (old != null && !old.id.equals(value.id)) { if (!old.ended()) return; stopMedia(); }
        deadlineChecks = 0; call.setValue(value);
        handler.removeCallbacks(expiryCheck);
        if (value.expiresAt != null && !value.ended()) {
            long delay = Math.max(1000, java.time.Duration.between(Instant.now(), Instant.parse(value.expiresAt)).toMillis());
            handler.postDelayed(expiryCheck, Math.min(delay, 45000));
        }
        if (value.ended() || !value.canControl) { host.dismissIncoming(value.id); stopMedia(); if (value.ended()) ending.setValue(false); return; }
        if (!value.state.equals("RINGING")) host.dismissIncoming(value.id);
        maybePrepare();
    }
    private void maybePrepare() {
        Call c = call.getValue();
        if (c == null || c.ended() || !c.canControl || Boolean.TRUE.equals(ending.getValue()) || !consent || !serviceReady || media != null) return;
        if (c.state.equals("RINGING")) {
            if (preview == null && localRenderer != null && c.callerId.equals(actorId) && c.mode.equals("VIDEO")) {
                MediaEngine camera = mediaFactory.create();
                preview = camera;
                camera.attach(localRenderer, remoteRenderer);
                camera.preview(() -> {
                    if (preview == camera) {
                        closePreview();
                        error.setValue(new ApiError("CAMERA_UNAVAILABLE", 0, null));
                    } else if (media == camera) failMedia();
                });
            }
            return;
        }
        if (!signalingConnected || requests.containsKey("ice")) return;
        String callId = c.id;
        requestJson("ice", cb -> repository.ice(callId, cb), new Callback<JSONObject>() {
            public void onSuccess(JSONObject config) {
                Call current = call.getValue(); if (current == null || !current.id.equals(callId) || current.ended() || !current.canControl || !consent || !signalingConnected || media != null) return;
                if (preview != null) {
                    media = preview;
                    preview = null;
                } else {
                    media = mediaFactory.create();
                    if (localRenderer != null) media.attach(localRenderer, remoteRenderer);
                }
                media.prepare(config, current.mode.equals("VIDEO"), listener(callId, ++mediaGeneration));
            }
            public void onError(ApiError failure) { error.setValue(failure); failMedia(); }
        });
    }
    private MediaEngine.Listener listener(String id, long generation) { return new MediaEngine.Listener() {
        private boolean valid() { Call c = call.getValue(); return !closed && generation == mediaGeneration && media != null && c != null && c.id.equals(id) && !c.ended() && c.canControl; }
        public void ready() {
            if (!valid()) return; ready = true; mediaReady.setValue(true); Call c = call.getValue();
            if (!signalingConnected) return; refreshingIce = false;
            if (c.callerId.equals(actorId)) negotiate(false);
            List<JSONObject> queue = new ArrayList<>(pendingSignals); pendingSignals.clear(); for (JSONObject signal : queue) receive(signal);
        }
        public void description(String type, String sdp) { if (valid() && negotiationId != null) send(type, "sdp", sdp); }
        public void remoteVideoReady() { if (valid()) remoteVideoReady.setValue(true); }
        public void candidate(JSONObject candidate) {
            if (!valid() || negotiationId == null) return;
            if (descriptionAcknowledged) send("ICE", "candidate", candidate);
            else if (outboundIce.size() < 128) outboundIce.add(candidate); else failMedia();
        }
        public void connected() {
            if (!valid()) return;
            mediaConnected = true;
            if (signalingConnected) handler.removeCallbacks(disconnectTimeout);
            reportConnected(id, generation);
        }
        public void disconnected() { if (valid()) { mediaConnected = false; connectedReported = false; cancelConnectedRetry(); cancel("connected"); handler.removeCallbacks(disconnectTimeout); handler.postDelayed(disconnectTimeout, 30000); } }
        public void failed() { if (valid()) failMedia(); }
    }; }
    private boolean currentMedia(String id, long generation) {
        Call c = call.getValue();
        return !closed && generation == mediaGeneration && media != null && consent && c != null && id.equals(c.id) && !c.ended() && c.canControl && !Boolean.TRUE.equals(ending.getValue());
    }
    private void reportConnected(String id, long generation) {
        if (!currentMedia(id, generation) || !mediaConnected || !signalingConnected || connectedReported || connectedRetry != null) return;
        if ("ACTIVE".equals(call.getValue().state)) { connectedReported = true; return; }
        connectedReported = true;
        request("connected", cb -> repository.action(id, "connected", null, cb), new Callback<Call>() {
            public void onSuccess(Call value) { if (currentMedia(id, generation)) { connectedRetries = 0; error.setValue(null); apply(value); } }
            public void onError(ApiError failure) {
                if (!currentMedia(id, generation)) return;
                connectedReported = false; error.setValue(failure);
                if (failure.accessLost() || "CALL_TAKEN".equals(failure.code)) { stopMedia(); call.setValue(null); return; }
                refresh(id);
                // This endpoint is idempotent. A stable PeerConnection need not emit CONNECTED again.
                if ((failure.httpStatus == 0 || failure.httpStatus == 429 || failure.httpStatus >= 500) && ++connectedRetries <= 3 && mediaConnected) {
                    long delay = Math.max(failure.retryAfterMillis, 500L << (connectedRetries - 1));
                    connectedRetry = () -> { connectedRetry = null; reportConnected(id, generation); };
                    handler.postDelayed(connectedRetry, delay);
                }
            }
        });
    }
    private void cancelConnectedRetry() { if (connectedRetry != null) { handler.removeCallbacks(connectedRetry); connectedRetry = null; } }
    private void negotiate(boolean restart) {
        if (!ready || media == null) return;
        cancelConnectedRetry(); cancel("connected"); connectedRetries = 0; mediaConnected = false;
        negotiationId = UUID.randomUUID().toString(); negotiations.begin(negotiationId); descriptionAcknowledged = false; outboundIce.clear(); connectedReported = false; media.offer(restart);
    }
    private void send(String type, String field, Object payload) {
        Call c = call.getValue(); if (c == null || !c.canControl || c.ended() || negotiationId == null) return;
        JSONObject signal = Json.object("requestId", UUID.randomUUID().toString(), "signalId", UUID.randomUUID().toString(), "callId", c.id,
                "negotiationId", negotiationId, "type", type, field, payload);
        try { SignalRules.validate(signal); } catch (Exception e) { failMedia(); return; }
        String negotiation = negotiationId;
        String signalId = signal.optString("signalId");
        if (signalRequests.size() >= 128) { failMedia(); return; }
        signalRequests.put(signalId, Subscription.NONE);
        Subscription request = realtime.sendCallSignal(signal, new Callback<Void>() {
            public void onSuccess(Void unused) { handler.post(() -> {
                if (signalRequests.remove(signalId) == null) return;
                if (closed || !negotiation.equals(negotiationId)) return;
                if (!type.equals("ICE")) { descriptionAcknowledged = true; List<JSONObject> queue = new ArrayList<>(outboundIce); outboundIce.clear(); for (JSONObject ice : queue) send("ICE", "candidate", ice); }
            }); }
            public void onError(ApiError failure) { handler.post(() -> {
                if (signalRequests.remove(signalId) == null || closed || !negotiation.equals(negotiationId)) return;
                if (failure.accessLost() || "CALL_TAKEN".equals(failure.code)) { stopMedia(); call.setValue(null); }
                error.setValue(failure); if (!failure.accessLost()) refresh(c.id);
            }); }
        });
        if (signalRequests.containsKey(signalId)) signalRequests.put(signalId, request); else request.close();
    }
    private void event(JSONObject envelope) {
        if (envelope == null || closed) return;
        JSONObject data = envelope.optJSONObject("data"); if (data == null) return;
        Call c = call.getValue(); if (c == null || !c.id.equals(data.optString("callId"))) return;
        if (envelope.optString("type").equals("call.updated")) { long version = data.optLong("version"); if (version > minimumVersion) { minimumVersion = version; reconcileAttempts = 0; } refresh(c.id); }
        else if (envelope.optString("type").equals("call.signal")) receive(data);
    }
    private void receive(JSONObject signal) {
        Call c = call.getValue(); if (c == null || c.ended() || !c.canControl || !consent || !c.id.equals(signal.optString("callId"))) return;
        try {
            SignalRules.validate(signal);
            String peer = c.callerId.equals(actorId) ? c.calleeId : c.callerId;
            if (!peer.equals(Json.id(signal, "fromUserId"))) return;
            if (!ready || refreshingIce || c.state.equals("RINGING")) { if (pendingSignals.size() < 128) pendingSignals.add(signal); return; }
            String type = Json.text(signal, "type"), negotiation = Json.id(signal, "negotiationId");
            if (type.equals("OFFER")) {
                if (c.callerId.equals(actorId)) return;
                if (!signals.first(Json.id(signal, "signalId"))) return;
                if (!negotiations.begin(negotiation)) return;
                negotiationId = negotiation; descriptionAcknowledged = false; outboundIce.clear(); connectedReported = false;
                cancelConnectedRetry(); cancel("connected"); connectedRetries = 0; mediaConnected = false;
                media.remoteDescription(type, Json.text(signal, "sdp"));
                List<JSONObject> early = new ArrayList<>(pendingSignals); pendingSignals.clear();
                for (JSONObject candidate : early) if (negotiation.equals(candidate.optString("negotiationId"))) receive(candidate);
            } else {
                if (!negotiation.equals(negotiationId)) {
                    if (type.equals("ICE") && !negotiations.retired(negotiation) && !c.callerId.equals(actorId) && pendingSignals.size() < 128) pendingSignals.add(signal);
                    return;
                }
                if (!signals.first(Json.id(signal, "signalId"))) return;
                if (type.equals("ANSWER") && c.callerId.equals(actorId)) media.remoteDescription(type, Json.text(signal, "sdp"));
                else if (type.equals("ICE")) media.remoteCandidate(signal.getJSONObject("candidate"));
            }
        } catch (Exception ignored) { /* Invalid/stale peer input cannot acquire media authority. */ }
    }
    private void connection(RealtimeClient.ConnectionState state) {
        if (closed) return; signalingConnected = state == RealtimeClient.ConnectionState.CONNECTED; Call c = call.getValue(); if (c == null || c.ended()) return;
        if (state == RealtimeClient.ConnectionState.CONNECTED) {
            handler.removeCallbacks(disconnectTimeout);
            request("get", cb -> repository.get(c.id, cb), new Callback<Call>() {
                public void onSuccess(Call latest) {
                    apply(latest); Call current = call.getValue();
                    if (current == null || current.ended() || !current.canControl) return;
                    if (ready && media != null) refreshIce(current); else maybePrepare();
                }
                public void onError(ApiError failure) { error.setValue(failure); if (failure.accessLost()) stopMedia(); }
            });
        } else { refreshingIce = media != null; handler.removeCallbacks(disconnectTimeout); handler.postDelayed(disconnectTimeout, 30000); }
    }
    private void refreshIce(Call current) {
        refreshingIce = true; MediaEngine target = media; long generation = mediaGeneration;
        requestJson("ice-refresh", cb -> repository.ice(current.id, cb), new Callback<JSONObject>() {
            public void onSuccess(JSONObject config) {
                if (closed || target != media || generation != mediaGeneration || !signalingConnected) return;
                target.updateIceConfig(config, () -> {
                    if (closed || target != media || generation != mediaGeneration) return;
                    refreshingIce = false; if (current.callerId.equals(actorId)) negotiate(true);
                    List<JSONObject> queue = new ArrayList<>(pendingSignals); pendingSignals.clear(); for (JSONObject signal : queue) receive(signal);
                });
            }
            public void onError(ApiError failure) { error.setValue(failure); failMedia(); }
        });
    }
    private void failMedia() {
        Call c = call.getValue(); error.setValue(new ApiError("CONNECTION_FAILED", 0, null));
        stopMedia(); if (c != null && c.canControl && !c.ended() && !c.state.equals("RINGING")) action("end", "CONNECTION_FAILED");
    }
    public void microphone(boolean enabled) { if (ready && media != null) { media.microphone(enabled); micEnabled.setValue(enabled); } }
    public void camera(boolean enabled) { if (ready && media != null) { media.camera(enabled); cameraEnabled.setValue(enabled); } }
    public void speaker(boolean enabled) { if (ready && media != null) { media.speaker(enabled); speakerEnabled.setValue(enabled); } }
    public void switchCamera() { if (ready && media != null) media.switchCamera(); }
    public void attach(SurfaceViewRenderer local, SurfaceViewRenderer remote) {
        localRenderer = local; remoteRenderer = remote;
        if (media != null) media.attach(local, remote);
        else if (preview != null) preview.attach(local, remote);
        else maybePrepare();
    }
    private void closePreview() {
        if (preview != null) { preview.close(); preview = null; }
    }
    public void detach() { closePreview(); if (media != null) media.detach(); localRenderer = null; remoteRenderer = null; }
    public void detach(SurfaceViewRenderer expected) { if (localRenderer == expected) detach(); }
    private void stopMedia() {
        mediaGeneration++;
        closePreview();
        remoteVideoReady.setValue(false);
        for (Subscription request : signalRequests.values()) request.close(); signalRequests.clear();
        cancel("ice"); cancel("ice-refresh"); cancel("connected"); cancelConnectedRetry(); connectedRetries = 0; refreshingIce = false; handler.removeCallbacks(disconnectTimeout);
        consent = false; ready = false; connectedReported = false; mediaConnected = false; negotiationId = null; negotiations.clear(); pendingSignals.clear(); outboundIce.clear(); signals.clear();
        if (media != null) { media.close(); media = null; } serviceReady = false; serviceOwner = null; mediaReady.setValue(false); host.stopService();
        micEnabled.setValue(true); cameraEnabled.setValue(true); speakerEnabled.setValue(false);
    }
    private interface Task<T> { Subscription start(Callback<T> callback); }
    private void request(String key, Task<Call> task, Callback<Call> callback) { run(key, task, callback); }
    private void requestJson(String key, Task<JSONObject> task, Callback<JSONObject> callback) { run(key, task, callback); }
    private <T> void run(String key, Task<T> task, Callback<T> callback) {
        cancel(key); if (closed) return;
        final boolean[] cancelled = {false}, completed = {false}; final Subscription[] inner = {Subscription.NONE};
        requests.put(key, () -> { cancelled[0] = true; inner[0].close(); });
        inner[0] = task.start(new Callback<T>() {
            public void onSuccess(T value) { if (!closed && !cancelled[0] && !completed[0]) { completed[0] = true; requests.remove(key); callback.onSuccess(value); } }
            public void onError(ApiError failure) { if (!closed && !cancelled[0] && !completed[0]) { completed[0] = true; requests.remove(key); callback.onError(failure); } }
        });
    }
    private void cancel(String key) { Subscription old = requests.remove(key); if (old != null) old.close(); }
    @Override public void close() {
        if (closed) return; closed = true; handler.removeCallbacksAndMessages(null);
        eventSource.removeObserver(eventObserver); realtime.connectionState().removeObserver(connectionObserver);
        for (Subscription request : requests.values()) request.close(); requests.clear(); stopMedia(); call.setValue(null);
    }
}
