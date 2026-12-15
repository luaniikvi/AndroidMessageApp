package com.example.androidmessageapp.social;

import androidx.lifecycle.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.calls.core.CallController;
import com.example.androidmessageapp.feature.calls.data.CallRepository;
import com.example.androidmessageapp.feature.calls.media.MediaEngine;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import com.example.androidmessageapp.feature.conversations.ui.ConversationsViewModel;
import com.example.androidmessageapp.feature.conversations.groups.data.GroupRepository;
import com.example.androidmessageapp.feature.conversations.groups.ui.GroupViewModel;
import com.example.androidmessageapp.data.social.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.webrtc.SurfaceViewRenderer;
import java.io.*;
import java.time.Instant;
import java.util.*;
import static org.junit.Assert.*;

/** Exercises the real repositories/controllers with deliberately late transport callbacks.
 * Media is a test spy: these are lifecycle checks, not an end-to-end WebRTC call. */
@RunWith(AndroidJUnit4.class)
public class SocialRaceInstrumentedTest {
    private static final String ACTOR = "00000000-0000-4000-8000-000000000001";
    private interface Check { void run() throws Exception; }
    private void onMain(Check check) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try { check.run(); } catch (Exception e) { throw new AssertionError(e); }
        });
    }
    private JSONObject fixture() throws Exception {
        try (InputStream input = InstrumentationRegistry.getInstrumentation().getTargetContext().getAssets().open("social/fixtures.json"); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int count; while ((count = input.read(buffer)) != -1) out.write(buffer, 0, count);
            return new JSONObject(out.toString("UTF-8"));
        }
    }
    @Test public void endStopsCaptureBeforeSlowHttpReturnsAndIgnoresOldServiceDestroy() throws Exception {
        JSONObject active = fixture().getJSONArray("callStates").getJSONObject(2);
        onMain(() -> { try (Harness h = new Harness()) {
            h.activate(active); assertTrue(h.controller.mediaReady.getValue());
            h.controller.serviceReady(new Object()); h.controller.serviceStopped(h); assertEquals(0, h.media.closes);
            h.controller.end(); assertEquals(1, h.media.closes); assertFalse(h.controller.mediaReady.getValue());
            assertTrue(h.controller.ending.getValue()); assertNotNull(h.wire.last("/end"));
            // Server state remains ACTIVE until its response. Resume cannot reopen capture.
            h.controller.resumeMedia(); assertEquals(1, h.media.prepares);
            JSONObject ended = new JSONObject(active.toString()).put("state", "ENDED").put("version", 4)
                    .put("endedAt", Instant.now().toString()).put("endReason", "HANGUP");
            h.wire.success(h.wire.last("/end"), ended); assertTrue(h.controller.call.getValue().ended());
        } });
    }
    @Test public void permissionLossImmediatelyStopsCaptureAndUsesContractEndReason() throws Exception {
        JSONObject active = fixture().getJSONArray("callStates").getJSONObject(2);
        onMain(() -> { try (Harness h = new Harness()) {
            h.activate(active); h.controller.permissionDenied(); assertEquals(1, h.media.closes);
            assertFalse(h.controller.hasConsent()); assertEquals("HANGUP", new JSONObject(h.wire.last("/end").request.jsonBody).getString("reason"));
        } });
    }
    @Test public void staleAcceptVerificationCannotStartMediaAfterTerminalUpdate() throws Exception {
        JSONObject ringing = fixture().getJSONArray("callStates").getJSONObject(0)
                .put("callerId", "00000000-0000-4000-8000-000000000002").put("calleeId", ACTOR)
                .put("expiresAt", Instant.now().plusSeconds(45).toString());
        onMain(() -> { Queue delivery = new Queue(); try (Harness h = new Harness(delivery)) {
            String id = ringing.getString("id"); h.controller.open(id); h.wire.success(h.wire.last(id), ringing); delivery.drain();
            h.controller.accept(); Pending verify = h.wire.last(id);
            // Deliver a newer call projection while the original verify is decoding.
            JSONObject ended = new JSONObject(ringing.toString()).put("state", "ENDED").put("version", 3)
                    .put("endedAt", Instant.now().toString()).put("endReason", "MISSED");
            h.wire.success(verify, ringing); // old decoding completes, delivery is delayed
            h.controller.refresh(id); h.wire.success(h.wire.last(id), ended);
            delivery.runLast(); delivery.drain(); // newer terminal projection is delivered first
            assertTrue(h.controller.call.getValue().ended()); assertEquals(0, h.serviceStarts); assertNull(h.wire.last("/accept"));
        } });
    }
    @Test public void revokedConversationCannotReturnFromLatePage() throws Exception {
        JSONObject row = fixture().getJSONArray("conversations").getJSONObject(0);
        onMain(() -> { try (Harness h = new Harness()) {
            ViewModelStore store = new ViewModelStore();
            ConversationsViewModel vm = new ConversationsViewModel(new ConversationRepository(h.api), h.events, h.realtime, new Navigator() {
                public void open(Route route) { }
                public void pickConversation(String id, PickResult result) { }
            }, ACTOR); store.put("list", vm);
            try {
                Pending old = h.wire.last("/conversations?"); h.realtime.emit("membership.changed", Json.object("conversationId", row.getString("id"), "userId", ACTOR, "action", "REMOVED"));
                h.wire.success(old, Json.object("items", new JSONArray().put(row), "nextCursor", null)); assertTrue(vm.items.getValue().isEmpty());
                vm.refresh(); h.wire.success(h.wire.last("/conversations?"), Json.object("items", new JSONArray().put(row), "nextCursor", null)); assertTrue(vm.items.getValue().isEmpty());
            } finally { store.clear(); }
        } });
    }
    @Test public void roomDenialClearsGroupAndLateMembersCannotRestoreIt() throws Exception {
        JSONObject f = fixture(), row = f.getJSONArray("conversations").getJSONObject(0); String id = row.getString("id");
        onMain(() -> { try (Harness h = new Harness()) {
            ViewModelStore store = new ViewModelStore();
            GroupViewModel vm = new GroupViewModel(id, ACTOR, new GroupRepository(h.api, ACTOR), new ConversationRepository(h.api), h.events); store.put("group", vm);
            try {
                h.wire.success(h.wire.last("/conversations/"), row); Pending members = h.wire.last("/members?");
                h.realtime.roomCallback.onError(new ApiError("ACCESS_DENIED", 403, null));
                h.wire.success(members, Json.object("items", f.getJSONObject("members").getJSONArray(id), "nextCursor", null));
                assertTrue(vm.accessLost.getValue()); assertNull(vm.group.getValue()); assertTrue(vm.members.getValue().isEmpty());
            } finally { store.clear(); }
        } });
    }
    @Test public void roomLeasesShareOneSubscriptionAndIgnoreLateDeniedAck() {
        onMain(() -> { try (Harness h = new Harness()) {
            Subscription a = h.events.watch(ACTOR), b = h.events.watch(ACTOR); Callback<Void> old = h.realtime.roomCallback;
            assertEquals(1, h.realtime.subscriptions); a.close(); assertEquals(0, h.realtime.roomCloses);
            b.close(); b.close(); assertEquals(1, h.realtime.roomCloses);
            old.onError(new ApiError("ACCESS_DENIED", 403, null)); assertNull(h.events.roomFailures.getValue());
        } });
    }
    private static final class Pending {
        final HttpTransport.Request request; final Callback<HttpTransport.Response> callback;
        Pending(HttpTransport.Request r, Callback<HttpTransport.Response> c) { request = r; callback = c; }
    }
    private static final class Wire implements HttpTransport {
        final List<Pending> pending = new ArrayList<>();
        public Subscription execute(Request request, SessionPolicy policy, Callback<Response> callback) { pending.add(new Pending(request, callback)); return Subscription.NONE; }
        Pending last(String contains) { for (int i = pending.size() - 1; i >= 0; i--) if (pending.get(i).request.path.contains(contains)) return pending.get(i); return null; }
        void success(Pending p, Object data) { assertNotNull(p); p.callback.onSuccess(new Response(200, Json.object("data", data, "requestId", "qa-request").toString())); }
    }
    private static final class Realtime implements RealtimeClient {
        final MutableLiveData<ConnectionState> state = new MutableLiveData<>(ConnectionState.CONNECTED);
        Listener listener; Callback<Void> roomCallback; int subscriptions, roomCloses;
        public LiveData<ConnectionState> connectionState() { return state; }
        public Subscription addEventListener(Listener value) { listener = value; return () -> listener = null; }
        public Subscription subscribe(String id, Callback<Void> cb) { subscriptions++; roomCallback = cb; return () -> roomCloses++; }
        public Subscription unsubscribe(String id, Callback<Void> cb) { return Subscription.NONE; }
        public Subscription typing(String id, boolean value, Callback<Void> cb) { return Subscription.NONE; }
        public Subscription sendCallSignal(JSONObject signal, Callback<Void> cb) { cb.onSuccess(null); return Subscription.NONE; }
        void emit(String type, JSONObject data) { listener.onEvent(Json.object("eventId", UUID.randomUUID().toString(), "version", 1, "type", type, "occurredAt", Instant.now().toString(), "conversationId", data.opt("conversationId"), "data", data)); }
    }
    private static final class SpyMedia implements MediaEngine {
        int prepares, closes;
        public void prepare(JSONObject config, boolean video, Listener listener) { prepares++; listener.ready(); }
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
    private static final class Harness implements AutoCloseable {
        final Wire wire = new Wire(); final Realtime realtime = new Realtime(); final SpyMedia media = new SpyMedia();
        final SocialApi api; final SocialEvents events = new SocialEvents(realtime, Runnable::run);
        final CallController controller; int serviceStarts;
        Harness() { this(Runnable::run); }
        Harness(java.util.concurrent.Executor delivery) { api = new SocialApi(wire, Runnable::run, delivery); controller = new CallController(ACTOR, new CallRepository(api), realtime, events, () -> media, new CallController.Host() {
            public boolean foreground() { return true; }
            public void startService(String mode) { serviceStarts++; }
            public void stopService() { }
            public void dismissIncoming(String id) { }
        }); }
        void activate(JSONObject call) throws Exception {
            String id = call.getString("id"); controller.open(id); wire.success(wire.last(id), call); controller.resumeMedia(); controller.serviceReady(this);
            wire.success(wire.last("/ice-config"), Json.object("iceServers", new JSONArray(), "expiresAt", Instant.now().plusSeconds(300).toString()));
        }
        public void close() { controller.close(); events.close(); api.close(); }
    }
    private static final class Queue implements java.util.concurrent.Executor {
        final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        public void execute(Runnable task) { tasks.add(task); }
        void runLast() { tasks.removeLast().run(); }
        void drain() { while (!tasks.isEmpty()) tasks.removeFirst().run(); }
    }
}
