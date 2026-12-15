package com.example.androidmessageapp.social;

import android.os.SystemClock;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.calls.core.CallController;
import com.example.androidmessageapp.feature.calls.ui.CallStartViewModel;
import com.example.androidmessageapp.feature.calls.data.CallRepository;
import com.example.androidmessageapp.feature.calls.media.MediaEngine;
import com.example.androidmessageapp.feature.calls.media.WebRtcMediaEngine;
import com.example.androidmessageapp.navigation.ShellActivity;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.calls.platform.VerifiedIncomingCalls;
import com.example.androidmessageapp.data.social.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.webrtc.SurfaceViewRenderer;
import java.time.Instant;
import java.util.*;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.*;

/** Delayed HTTP/event regression tests. The media spy never opens a microphone or camera. */
@RunWith(AndroidJUnit4.class)
public class SocialCallRecoveryInstrumentedTest {
    private static final String ACTOR = "00000000-0000-4000-8000-000000000001";
    private static final String PEER = "00000000-0000-4000-8000-000000000002";
    private static final String CALL = "00000000-0000-4000-8000-000000000300";
    private static final String CONVERSATION = "00000000-0000-4000-8000-000000000100";
    private interface Check { void run() throws Exception; }
    private void onMain(Check check) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try { check.run(); } catch (Exception error) { throw new AssertionError(error); }
        });
    }
    private void await(BooleanSupplier check) {
        long deadline = SystemClock.elapsedRealtime() + 4000;
        while (SystemClock.elapsedRealtime() < deadline) {
            boolean[] ready = {false}; onMain(() -> ready[0] = check.getAsBoolean());
            if (ready[0]) return;
            SystemClock.sleep(20);
        }
        fail("Call recovery did not finish before the test deadline");
    }
    private JSONObject projection(String state, int version, boolean incoming) {
        String now = Instant.now().toString();
        return Json.object("id", CALL, "conversationId", CONVERSATION,
                "callerId", incoming ? PEER : ACTOR, "calleeId", incoming ? ACTOR : PEER,
                "mode", "AUDIO", "state", state, "version", version, "canControl", true,
                "createdAt", now, "answeredAt", state.equals("RINGING") ? null : now,
                "connectedAt", state.equals("ACTIVE") ? now : null,
                "endedAt", state.equals("ENDED") ? now : null,
                "expiresAt", state.equals("ENDED") || state.equals("ACTIVE") ? null : Instant.now().plusSeconds(30).toString(),
                "endReason", state.equals("ENDED") ? "MISSED" : null, "endedBy", null);
    }
    @Test public void outgoingVideoPreviewsOnlyWhileVisibleAndReusesCameraAfterAnswer() {
        onMain(() -> {
            try (Harness h = new Harness()) {
                android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
                SurfaceViewRenderer local = new SurfaceViewRenderer(context), remote = new SurfaceViewRenderer(context);
                h.controller.open(CALL);
                h.wire.success(h.wire.last("GET", "/calls/" + CALL), projection("RINGING", 1, false).put("mode", "VIDEO"));
                h.controller.attach(local, remote);
                assertEquals(0, h.media.previews);
                h.controller.resumeMedia();
                assertEquals(0, h.media.previews);
                h.controller.serviceReady(this);
                assertEquals(1, h.media.previews);
                assertEquals(0, h.media.prepares);
                assertEquals(0, h.wire.count("GET", "/ice-config"));
                h.controller.detach(local);
                assertEquals(1, h.media.closes);
                h.controller.attach(local, remote);
                assertEquals(2, h.media.previews);
                h.controller.refresh(CALL);
                h.wire.success(h.wire.last("GET", "/calls/" + CALL), projection("CONNECTING", 2, false).put("mode", "VIDEO"));
                h.wire.success(h.wire.last("GET", "/ice-config"), Json.object("iceServers", new JSONArray()));
                assertEquals(1, h.media.prepares);
                assertEquals(2, h.engines);
                h.controller.end();
                assertEquals(2, h.media.closes);
            }
        });
    }
    /** Explicit device opt-in only. Count frames delivered to the local surface, never store images. */
    @Test public void localCameraDisplaysFramesWithoutPeerOrMicrophone() throws Exception {
        org.junit.Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("socialCameraPreview")));
        java.util.concurrent.CountDownLatch frames = new java.util.concurrent.CountDownLatch(10);
        java.util.concurrent.atomic.AtomicBoolean failed = new java.util.concurrent.atomic.AtomicBoolean();
        WebRtcMediaEngine[] engine = new WebRtcMediaEngine[1];
        try (ActivityScenario<ShellActivity> scenario = ActivityScenario.launch(ShellActivity.class)) {
            try {
                scenario.onActivity(activity -> {
                    assertEquals(android.content.pm.PackageManager.PERMISSION_GRANTED,
                            activity.checkSelfPermission(android.Manifest.permission.CAMERA));
                    SurfaceViewRenderer local = new SurfaceViewRenderer(activity) {
                        @Override public void onFrame(org.webrtc.VideoFrame frame) {
                            super.onFrame(frame);
                            if (frame.getRotatedWidth() > 0 && frame.getRotatedHeight() > 0) frames.countDown();
                        }
                    };
                    activity.addContentView(local, new android.widget.FrameLayout.LayoutParams(
                            360, 480, android.view.Gravity.CENTER));
                    engine[0] = new WebRtcMediaEngine(activity);
                    engine[0].attach(local, new SurfaceViewRenderer(activity));
                    engine[0].preview(() -> failed.set(true));
                });
                assertTrue("Local renderer did not receive 10 camera frames",
                        frames.await(12, java.util.concurrent.TimeUnit.SECONDS));
                assertFalse(failed.get());
            } finally {
                onMain(() -> { if (engine[0] != null) engine[0].close(); });
            }
        }
    }
    @Test public void minimizedDialStaysControllableUntilExplicitCancelAndAllowsNextCall() {
        onMain(() -> {
            try (Harness h = new Harness()) {
                CallStartViewModel dial = new CallStartViewModel(h.controller, new androidx.lifecycle.SavedStateHandle());
                dial.start(CONVERSATION, "AUDIO");
                h.wire.success(h.wire.last("POST", "/calls"), projection("RINGING", 1, false));
                assertEquals(CALL, dial.created.getValue());
                assertEquals(0, h.wire.count("POST", "/cancel"));
                assertTrue(h.controller.hasConsent());
                h.controller.end();
                assertEquals(1, h.wire.count("POST", "/cancel"));
                assertFalse(h.controller.hasConsent());
                assertEquals(0, h.engines);
                h.wire.success(h.wire.last("POST", "/cancel"), projection("ENDED", 2, false).put("endReason", "CANCELLED"));
                new CallStartViewModel(h.controller, new androidx.lifecycle.SavedStateHandle()).start(CONVERSATION, "VIDEO");
                assertEquals(3, h.wire.count("POST", "/calls"));
                assertTrue(h.controller.busy.getValue());
            }
        });
    }
    @Test public void newerTerminalEventInvalidatesInflightRingingBeforeNotification() {
        Harness[] test = new Harness[1];
        try {
            onMain(() -> {
                Harness h = test[0] = new Harness();
                h.realtime.emit("call.invited", 1);
                Pending old = h.wire.last("GET", "/calls/" + CALL);
                h.realtime.emit("call.updated", 2);
                h.wire.success(old, projection("RINGING", 1, true));
                assertEquals(0, h.notifications.incoming);
            });
            await(() -> test[0].wire.count("GET", "/calls/" + CALL) == 2);
            onMain(() -> {
                Harness h = test[0]; h.wire.success(h.wire.last("GET", "/calls/" + CALL), projection("ENDED", 2, true));
                assertEquals(0, h.notifications.incoming); assertEquals(1, h.notifications.missed);
                assertFalse(h.controller.hasConsent()); assertEquals(0, h.media.prepares);
            });
        } finally { onMain(() -> { if (test[0] != null) test[0].close(); }); }
    }
    @Test public void missedNotificationDeduplicatesSocketAndEndedPushAndCleansUp() {
        Harness[] test = new Harness[1];
        try {
            onMain(() -> {
                Harness h = test[0] = new Harness();
                h.realtime.emit("call.invited", 1);
                h.wire.success(h.wire.last("GET", "/calls/" + CALL), projection("RINGING", 1, true));
                assertEquals(1, h.notifications.incoming);
                h.realtime.emit("call.updated", 2);
                h.wire.success(h.wire.last("GET", "/calls/" + CALL), projection("ENDED", 2, true));
                assertEquals(1, h.notifications.missed); assertFalse(h.notifications.ringing);
                Map<String, String> push = new HashMap<>();
                push.put("version", "1"); push.put("type", "call.ended"); push.put("callId", CALL);
                push.put("conversationId", CONVERSATION); push.put("eventId", UUID.randomUUID().toString());
                h.incoming.handle(push);
            });
            await(() -> test[0].wire.count("GET", "/calls/" + CALL) == 3);
            onMain(() -> {
                Harness h = test[0]; h.wire.success(h.wire.last("GET", "/calls/" + CALL), projection("ENDED", 2, true));
                h.realtime.emit("call.updated", 2);
                h.wire.success(h.wire.last("GET", "/calls/" + CALL), projection("ENDED", 2, true));
                assertEquals(1, h.notifications.missed); assertEquals(1, h.notifications.incoming);
                h.close(); assertEquals(1, h.notifications.clears);
            });
        } finally { onMain(() -> { if (test[0] != null) test[0].close(); }); }
    }
    @Test public void connectedConfirmationRecoversWithoutAnotherIceCallback() {
        Harness[] test = new Harness[1];
        try {
            onMain(() -> {
                Harness h = test[0] = new Harness(); h.activate(); h.media.listener.connected();
                h.wire.failure(h.wire.last("POST", "/connected"), new ApiError("TRANSPORT_ERROR", 0, null));
                h.wire.success(h.wire.last("GET", "/calls/" + CALL), projection("CONNECTING", 2, false));
                assertEquals(1, h.wire.count("POST", "/connected"));
            });
            await(() -> test[0].wire.count("POST", "/connected") == 2);
            onMain(() -> {
                Harness h = test[0]; h.wire.success(h.wire.last("POST", "/connected"), projection("ACTIVE", 3, false));
                assertEquals("ACTIVE", h.controller.call.getValue().state);
                assertEquals(1, h.media.prepares); assertEquals(0, h.media.closes);
                h.media.listener.connected(); assertEquals(2, h.wire.count("POST", "/connected"));
            });
        } finally { onMain(() -> { if (test[0] != null) test[0].close(); }); }
    }
    @Test public void loneEndedPushRetriesTransientVerificationAndNotifiesMissedOnce() {
        Harness[] test = new Harness[1];
        try {
            onMain(() -> {
                Harness h = test[0] = new Harness();
                Map<String, String> push = new HashMap<>();
                push.put("version", "1"); push.put("type", "call.ended"); push.put("callId", CALL);
                push.put("conversationId", CONVERSATION); push.put("eventId", UUID.randomUUID().toString());
                h.incoming.handle(push);
            });
            await(() -> test[0].wire.count("GET", "/calls/" + CALL) == 1);
            onMain(() -> {
                Harness h = test[0]; h.wire.failure(h.wire.last("GET", "/calls/" + CALL), new ApiError("TRANSPORT_ERROR", 0, null));
                assertEquals(0, h.notifications.missed);
            });
            await(() -> test[0].wire.count("GET", "/calls/" + CALL) == 2);
            onMain(() -> {
                Harness h = test[0]; h.wire.success(h.wire.last("GET", "/calls/" + CALL), projection("ENDED", 2, true));
                h.realtime.emit("call.updated", 2);
                h.wire.success(h.wire.last("GET", "/calls/" + CALL), projection("ENDED", 2, true));
                assertEquals(1, h.notifications.missed); assertEquals(0, h.notifications.incoming);
                assertFalse(h.controller.hasConsent()); assertEquals(0, h.media.prepares);
            });
        } finally { onMain(() -> { if (test[0] != null) test[0].close(); }); }
    }
    @Test public void endingCallCancelsPendingConnectedRetry() {
        Harness[] test = new Harness[1];
        try {
            onMain(() -> {
                Harness h = test[0] = new Harness(); h.activate(); h.media.listener.connected();
                h.wire.failure(h.wire.last("POST", "/connected"), new ApiError("TRANSPORT_ERROR", 0, null));
                h.controller.end(); assertEquals(1, h.media.closes);
            });
            SystemClock.sleep(800);
            onMain(() -> { assertEquals(1, test[0].wire.count("POST", "/connected")); assertTrue(test[0].controller.ending.getValue()); });
        } finally { onMain(() -> { if (test[0] != null) test[0].close(); }); }
    }
    @Test public void connectedRetryHonorsRetryAfterAndDisconnectCancelsIt() {
        Harness[] test = new Harness[1];
        try {
            onMain(() -> {
                Harness h = test[0] = new Harness(); h.activate(); h.media.listener.connected();
                h.wire.failure(h.wire.last("POST", "/connected"), new ApiError("RATE_LIMITED", 429, null, 1500));
                h.wire.success(h.wire.last("GET", "/calls/" + CALL), projection("CONNECTING", 2, false));
            });
            SystemClock.sleep(700);
            onMain(() -> { assertEquals(1, test[0].wire.count("POST", "/connected")); test[0].media.listener.disconnected(); });
            SystemClock.sleep(1000);
            onMain(() -> assertEquals(1, test[0].wire.count("POST", "/connected")));
        } finally { onMain(() -> { if (test[0] != null) test[0].close(); }); }
    }
    private static final class Pending {
        final HttpTransport.Request request; final Callback<HttpTransport.Response> callback;
        Pending(HttpTransport.Request request, Callback<HttpTransport.Response> callback) { this.request = request; this.callback = callback; }
    }
    private static final class Wire implements HttpTransport {
        final List<Pending> pending = new ArrayList<>();
        public Subscription execute(Request request, SessionPolicy policy, Callback<Response> callback) { pending.add(new Pending(request, callback)); return Subscription.NONE; }
        Pending last(String method, String part) { for (int i = pending.size() - 1; i >= 0; i--) { Pending p = pending.get(i); if (p.request.method.equals(method) && p.request.path.contains(part)) return p; } return null; }
        int count(String method, String part) { int count = 0; for (Pending p : pending) if (p.request.method.equals(method) && p.request.path.contains(part)) count++; return count; }
        void success(Pending p, JSONObject data) { assertNotNull(p); p.callback.onSuccess(new Response(200, Json.object("data", data, "requestId", "call-recovery-test").toString())); }
        void failure(Pending p, ApiError error) { assertNotNull(p); p.callback.onError(error); }
    }
    private static final class Realtime implements RealtimeClient {
        final MutableLiveData<ConnectionState> state = new MutableLiveData<>(ConnectionState.CONNECTED);
        Listener listener;
        public LiveData<ConnectionState> connectionState() { return state; }
        public Subscription addEventListener(Listener value) { listener = value; return () -> listener = null; }
        public Subscription subscribe(String id, Callback<Void> cb) { cb.onSuccess(null); return Subscription.NONE; }
        public Subscription unsubscribe(String id, Callback<Void> cb) { cb.onSuccess(null); return Subscription.NONE; }
        public Subscription typing(String id, boolean value, Callback<Void> cb) { return Subscription.NONE; }
        public Subscription sendCallSignal(JSONObject signal, Callback<Void> cb) { cb.onSuccess(null); return Subscription.NONE; }
        void emit(String type, int version) { listener.onEvent(Json.object("eventId", UUID.randomUUID().toString(), "version", 1, "type", type,
                "occurredAt", Instant.now().toString(), "conversationId", null, "data", Json.object("callId", CALL, "version", version))); }
    }
    private static final class Notifications implements VerifiedIncomingCalls.Notifications {
        int incoming, missed, clears; boolean ringing;
        public void incoming(Call call) { incoming++; ringing = true; }
        public void missed(Call call) { missed++; }
        public void dismiss(String id) { ringing = false; }
        public void clear() { clears++; ringing = false; }
    }
    private static final class Media implements MediaEngine {
        Listener listener; int previews, prepares, closes;
        public void preview(Runnable failed) { previews++; }
        public void prepare(JSONObject config, boolean video, Listener listener) { this.listener = listener; prepares++; listener.ready(); }
        public void updateIceConfig(JSONObject config, Runnable ready) { ready.run(); }
        public void offer(boolean restart) { }
        public void remoteDescription(String type, String sdp) { }
        public void remoteCandidate(JSONObject candidate) { }
        public void microphone(boolean enabled) { }
        public void camera(boolean enabled) { }
        public void speaker(boolean enabled) { }
        public void switchCamera() { }
        public void attach(SurfaceViewRenderer local, SurfaceViewRenderer remote) { }
        public void detach() { }
        public void close() { closes++; }
    }
    private final class Harness implements AutoCloseable {
        final Wire wire = new Wire(); final Realtime realtime = new Realtime(); final Media media = new Media();
        final Notifications notifications = new Notifications();
        final SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run);
        final SocialEvents events = new SocialEvents(realtime, Runnable::run);
        final CallRepository repository = new CallRepository(api);
        int engines;
        final CallController controller = new CallController(ACTOR, repository, realtime, events, () -> { engines++; return media; }, new CallController.Host() {
            public boolean foreground() { return true; }
            public void startService(String mode) { }
            public void stopService() { }
            public void dismissIncoming(String id) { }
        });
        final VerifiedIncomingCalls incoming = new VerifiedIncomingCalls(ACTOR, repository, notifications, events);
        boolean closed;
        void activate() {
            controller.open(CALL); wire.success(wire.last("GET", "/calls/" + CALL), projection("CONNECTING", 2, false));
            controller.resumeMedia(); controller.serviceReady(this);
            wire.success(wire.last("GET", "/ice-config"), Json.object("iceServers", new JSONArray(), "expiresAt", Instant.now().plusSeconds(300).toString()));
        }
        public void close() { if (closed) return; closed = true; incoming.close(); controller.close(); events.close(); api.close(); }
    }
}
