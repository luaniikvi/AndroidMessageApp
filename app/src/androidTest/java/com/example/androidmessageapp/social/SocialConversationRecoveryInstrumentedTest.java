package com.example.androidmessageapp.social;

import android.os.SystemClock;
import androidx.lifecycle.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import com.example.androidmessageapp.feature.conversations.ui.ConversationsViewModel;
import com.example.androidmessageapp.feature.conversations.groups.data.GroupRepository;
import com.example.androidmessageapp.feature.conversations.groups.ui.GroupViewModel;
import com.example.androidmessageapp.data.social.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Executor;
import static org.junit.Assert.*;

/** Exercises membership recovery and metadata invalidations through the real Social repositories. */
@RunWith(AndroidJUnit4.class)
public class SocialConversationRecoveryInstrumentedTest {
    private static final String ACTOR = "00000000-0000-4000-8000-000000000001";
    private interface Check { void run() throws Exception; }

    @Test public void reconnectRestoresGroupWhenReaddEventWasMissedOffline() throws Exception {
        JSONObject row = fixture().getJSONArray("conversations").getJSONObject(0);
        Harness[] holder = new Harness[1]; int[] after = new int[1];
        onMain(() -> {
            Harness h = holder[0] = new Harness(); ConversationsViewModel vm = h.list();
            h.wire.success(h.wire.last("/conversations?"), page(row)); assertEquals(1, vm.items.getValue().size());
            h.realtime.membership(row.getString("id"), "REMOVED", Instant.now());
            assertTrue(vm.items.getValue().isEmpty());
            h.realtime.state.setValue(RealtimeClient.ConnectionState.DISCONNECTED);
            after[0] = h.wire.pending.size();
            // The server re-adds this user while disconnected. No ADDED event is replayed.
            h.realtime.state.setValue(RealtimeClient.ConnectionState.CONNECTED);
        });
        Harness h = holder[0];
        try {
            Pending refreshed = awaitRequest(h, "/conversations?", after[0]);
            onMain(() -> {
                h.wire.success(refreshed, page(row)); assertTrue(h.list.items.getValue().isEmpty());
                after[0] = h.wire.pending.size();
                h.wire.success(h.wire.last("/conversations/" + row.getString("id")), row);
            });
            Pending restored = awaitRequest(h, "/conversations?", after[0]);
            onMain(() -> { h.wire.success(restored, page(row)); assertEquals(row.getString("id"), h.list.items.getValue().get(0).id); });
        } finally { onMain(h::close); }
    }

    @Test public void reorderedRemovalIsReconciledAgainstCurrentServerAccess() throws Exception {
        JSONObject row = fixture().getJSONArray("conversations").getJSONObject(0);
        Harness[] holder = new Harness[1]; int[] after = new int[1];
        onMain(() -> {
            Harness h = holder[0] = new Harness(); ConversationsViewModel vm = h.list();
            h.wire.success(h.wire.last("/conversations?"), page(row));
            Instant now = Instant.now();
            h.realtime.membership(row.getString("id"), "ADDED", now);
            h.realtime.membership(row.getString("id"), "REMOVED", now.minusSeconds(1));
            assertTrue(vm.items.getValue().isEmpty());
            vm.refresh(); h.wire.success(h.wire.last("/conversations?"), page(row));
            after[0] = h.wire.pending.size();
            h.wire.success(h.wire.last("/conversations/" + row.getString("id")), row);
        });
        Harness h = holder[0];
        try {
            Pending restored = awaitRequest(h, "/conversations?", after[0]);
            onMain(() -> { h.wire.success(restored, page(row)); assertEquals(1, h.list.items.getValue().size()); });
        } finally { onMain(h::close); }
    }

    @Test public void latePageAndVerifiedResponseCannotRestoreAfterNewRemoval() throws Exception {
        JSONObject row = fixture().getJSONArray("conversations").getJSONObject(0);
        onMain(() -> {
            Queue delivery = new Queue();
            try (Harness h = new Harness(delivery)) {
                ConversationsViewModel vm = h.list(); Pending oldPage = h.wire.last("/conversations?");
                h.realtime.membership(row.getString("id"), "REMOVED", Instant.now());
                h.wire.success(oldPage, page(row)); delivery.drain(); assertTrue(vm.items.getValue().isEmpty());
                vm.refresh(); h.wire.success(h.wire.last("/conversations?"), page(row)); delivery.drain();
                Pending oldCheck = h.wire.last("/conversations/" + row.getString("id"));
                h.wire.success(oldCheck, row); // Decoded success is waiting on the delivery executor.
                h.realtime.membership(row.getString("id"), "REMOVED", Instant.now().plusSeconds(1));
                delivery.drain(); assertTrue(vm.items.getValue().isEmpty());
                vm.refresh(); h.wire.success(h.wire.last("/conversations?"), page(row)); delivery.drain();
                Pending currentCheck = h.wire.last("/conversations/" + row.getString("id"));
                assertNotSame(oldCheck, currentCheck);
                currentCheck.callback.onError(new ApiError("ACCESS_DENIED", 403, null)); delivery.drain();
                assertTrue(vm.items.getValue().isEmpty());
            }
        });
    }

    @Test public void staleAddedEventCannotRestoreAccessDeniedGroup() throws Exception {
        JSONObject row = fixture().getJSONArray("conversations").getJSONObject(0);
        onMain(() -> {
            try (Harness h = new Harness()) {
                ConversationsViewModel vm = h.list(); h.wire.success(h.wire.last("/conversations?"), page(row));
                Instant now = Instant.now();
                h.realtime.membership(row.getString("id"), "REMOVED", now);
                h.realtime.membership(row.getString("id"), "ADDED", now.minusSeconds(1));
                Pending check = h.wire.last("/conversations/" + row.getString("id")); assertNotNull(check);
                check.callback.onError(new ApiError("ACCESS_DENIED", 403, null));
                assertTrue(vm.items.getValue().isEmpty());
            }
        });
    }

    @Test public void openGroupReloadsRemoteTitleAndAvatarOnlyForMatchingInvalidation() throws Exception {
        JSONObject f = fixture(), row = f.getJSONArray("conversations").getJSONObject(0); String id = row.getString("id");
        JSONObject changed = new JSONObject(row.toString()).put("title", "Tên nhóm do quản trị viên khác sửa")
                .put("avatarAttachmentId", "00000000-0000-4000-8000-000000009999");
        onMain(() -> {
            try (Harness h = new Harness()) {
                GroupViewModel vm = h.group(id); h.wire.success(h.wire.last("/conversations/"), row);
                h.wire.success(h.wire.last("/members?"), Json.object("items", f.getJSONObject("members").getJSONArray(id), "nextCursor", null));
                int before = h.wire.pending.size();
                h.realtime.emit("conversation.updated", Json.object("conversationId", "00000000-0000-4000-8000-000000009998"), Instant.now());
                assertEquals(before, h.wire.pending.size());
                h.realtime.emit("conversation.updated", Json.object("conversationId", id), Instant.now());
                assertEquals(before + 1, h.wire.pending.size());
                h.wire.success(h.wire.last("/conversations/" + id), changed);
                assertEquals(changed.getString("title"), vm.group.getValue().title);
                assertEquals(changed.getString("avatarAttachmentId"), vm.group.getValue().avatarAttachmentId);
                h.realtime.membership(id, "REMOVED", Instant.now());
                h.wire.success(h.wire.last("/members?"), Json.object("items", f.getJSONObject("members").getJSONArray(id), "nextCursor", null));
                assertTrue(vm.accessLost.getValue()); assertNull(vm.group.getValue()); assertTrue(vm.members.getValue().isEmpty());
            }
        });
    }

    private static JSONObject page(JSONObject row) { return Json.object("items", new JSONArray().put(row), "nextCursor", null); }
    private static void onMain(Check check) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try { check.run(); } catch (Exception e) { throw new AssertionError(e); }
        });
    }
    private static JSONObject fixture() throws Exception {
        try (InputStream input = InstrumentationRegistry.getInstrumentation().getTargetContext().getAssets().open("social/fixtures.json"); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int count; while ((count = input.read(buffer)) != -1) out.write(buffer, 0, count);
            return new JSONObject(out.toString("UTF-8"));
        }
    }
    private static Pending awaitRequest(Harness h, String path, int after) {
        long deadline = SystemClock.elapsedRealtime() + 5000;
        while (SystemClock.elapsedRealtime() < deadline) {
            Pending[] result = new Pending[1]; onMain(() -> result[0] = h.wire.lastAfter(path, after));
            if (result[0] != null) return result[0]; SystemClock.sleep(20);
        }
        throw new AssertionError("Expected request after invalidation: " + path);
    }
    private static final class Pending {
        final HttpTransport.Request request; final Callback<HttpTransport.Response> callback;
        Pending(HttpTransport.Request request, Callback<HttpTransport.Response> callback) { this.request = request; this.callback = callback; }
    }
    private static final class Wire implements HttpTransport {
        final List<Pending> pending = new ArrayList<>();
        public Subscription execute(Request request, SessionPolicy policy, Callback<Response> callback) { pending.add(new Pending(request, callback)); return Subscription.NONE; }
        Pending last(String path) { return lastAfter(path, 0); }
        Pending lastAfter(String path, int after) { for (int i = pending.size() - 1; i >= after; i--) if (pending.get(i).request.path.contains(path)) return pending.get(i); return null; }
        void success(Pending value, Object data) { assertNotNull(value); value.callback.onSuccess(new Response(200, Json.object("data", data, "requestId", "recovery-test").toString())); }
    }
    private static final class Realtime implements RealtimeClient {
        final MutableLiveData<ConnectionState> state = new MutableLiveData<>(ConnectionState.CONNECTED);
        Listener listener;
        public LiveData<ConnectionState> connectionState() { return state; }
        public Subscription addEventListener(Listener value) { listener = value; return () -> listener = null; }
        public Subscription subscribe(String id, Callback<Void> cb) { cb.onSuccess(null); return Subscription.NONE; }
        public Subscription unsubscribe(String id, Callback<Void> cb) { return Subscription.NONE; }
        public Subscription typing(String id, boolean value, Callback<Void> cb) { return Subscription.NONE; }
        public Subscription sendCallSignal(JSONObject signal, Callback<Void> cb) { return Subscription.NONE; }
        void membership(String id, String action, Instant occurred) { emit("membership.changed", Json.object("conversationId", id, "userId", ACTOR, "action", action), occurred); }
        void emit(String type, JSONObject data, Instant occurred) { listener.onEvent(Json.object("eventId", UUID.randomUUID().toString(), "version", 1, "type", type, "occurredAt", occurred.toString(), "conversationId", data.opt("conversationId"), "data", data)); }
    }
    private static final class Harness implements AutoCloseable {
        final Wire wire = new Wire(); final Realtime realtime = new Realtime(); final SocialApi api;
        final SocialEvents events = new SocialEvents(realtime, Runnable::run); final ViewModelStore store = new ViewModelStore();
        ConversationsViewModel list;
        Harness() { this(Runnable::run); }
        Harness(Executor delivery) { api = new SocialApi(wire, Runnable::run, delivery); }
        ConversationsViewModel list() {
            list = new ConversationsViewModel(new ConversationRepository(api), events, realtime, new Navigator() {
                public void open(Route route) { }
                public void pickConversation(String id, PickResult result) { }
            }, ACTOR); store.put("list", list); return list;
        }
        GroupViewModel group(String id) {
            GroupViewModel vm = new GroupViewModel(id, ACTOR, new GroupRepository(api, ACTOR), new ConversationRepository(api), events);
            store.put("group", vm); return vm;
        }
        public void close() { store.clear(); events.close(); api.close(); }
    }
    private static final class Queue implements Executor {
        final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        public void execute(Runnable task) { tasks.add(task); }
        void drain() { while (!tasks.isEmpty()) tasks.removeFirst().run(); }
    }
}
