package com.example.androidmessageapp.social;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.room.Room;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.core.ui.Ui;
import com.example.androidmessageapp.data.local.AppDatabase;
import com.example.androidmessageapp.data.social.Json;
import com.example.androidmessageapp.data.social.SocialApi;
import com.example.androidmessageapp.di.SocialFeature;
import com.example.androidmessageapp.feature.calls.data.CallHistoryCache;
import com.example.androidmessageapp.feature.calls.data.CallRepository;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.calls.model.CallPeer;
import com.example.androidmessageapp.feature.calls.ui.CallHistoryTab;
import com.example.androidmessageapp.feature.calls.ui.CallHistoryViewModel;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import com.example.androidmessageapp.feature.social.demo.SocialDemoActivity;
import com.google.android.material.appbar.MaterialToolbar;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.*;
import static org.junit.Assert.*;

public class CallHistoryOfflineAndroidTest {
    private static final String SERVER = "https://example.test";
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final String database = "call-test-" + UUID.randomUUID() + ".db";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private AppDatabase db;
    private String user, id, title;
    private JSONObject conversation;
    private JSONArray calls;
    private volatile Callback<HttpTransport.Response> delayed;
    private volatile boolean hold, denied;
    private volatile int count = 2;
    private SocialApi api;
    private CallHistoryViewModel model;
    private CallHistoryTab tab;

    @Before public void setUp() throws Exception {
        try (InputStream input = context.getAssets().open("social/fixtures.json")) {
            JSONObject fixture = new JSONObject(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            calls = fixture.getJSONArray("calls");
            conversation = fixture.getJSONArray("conversations").getJSONObject(1);
            id = conversation.getString("id");
            title = conversation.getString("title");
            user = fixture.getJSONArray("users").getJSONObject(0).getString("id");
        }
        db = Room.databaseBuilder(context, AppDatabase.class, database).build();
        api = new SocialApi((request, policy, callback) -> {
            if (denied) callback.onError(new ApiError("ACCESS_DENIED", 403, null));
            else if (hold) delayed = callback;
            else {
                JSONArray rows = new JSONArray();
                for (int i = 0; i < count; i++) rows.put(calls.optJSONObject(i));
                JSONObject data = request.path.contains("/calls?") ? Json.object("items", rows,
                        "nextCursor", null) : conversation;
                callback.onSuccess(new HttpTransport.Response(200,
                        Json.object("requestId", "test", "data", data).toString()));
            }
            return Subscription.NONE;
        }, worker, new Handler(Looper.getMainLooper())::post);
    }

    @After public void tearDown() throws Exception {
        main(SocialFeature::uninstall);
        api.close();
        worker.shutdown();
        assertTrue(worker.awaitTermination(10, TimeUnit.SECONDS));
        db.close();
        context.deleteDatabase(database);
    }

    @Test public void timelineRestoresCallsAndNamesBeforeDelayedHttpAndReplaysOnReopen() throws Exception {
        hold = true;
        CallHistoryCache cache = new CallHistoryCache(db.chatCacheDao(), SERVER, user, worker);
        List<Call> stored = new ArrayList<>();
        for (int i=0; i<calls.length(); i++) {
            Call c = new Call(calls.getJSONObject(i));
            if (c.ended()) stored.add(c);
        }
        assertFalse(stored.isEmpty());
        String direct = stored.get(0).conversationId;
        cache.save(direct, stored, false);
        String group = UUID.randomUUID().toString();
        db.chatCacheDao().save(new com.example.androidmessageapp.data.local.entity.ChatCacheEntity(
                SERVER, user, "names:" + group, new JSONObject().put(user, "Minh").toString()));
        var timeline = new com.example.androidmessageapp.feature.conversations.data.TimelineDetails(
                user, SERVER, db.chatCacheDao(), cache,
                new com.example.androidmessageapp.feature.conversations.groups.data.GroupRepository(api, user),
                new CallRepository(api), worker);
        CountDownLatch loaded = new CountDownLatch(2);
        main(() -> {
            timeline.watch(direct, true, s -> { if (!s.calls.isEmpty()) loaded.countDown(); });
            timeline.watch(group, false, s -> { if ("Minh".equals(s.names.get(user))) loaded.countDown(); });
        });
        assertTrue(loaded.await(5,TimeUnit.SECONDS));
        main(() -> {
            List<String> replay = new ArrayList<>();
            timeline.watch(direct, true, s -> replay.add(s.calls.get(0).id)).close();
            timeline.watch(group, false, s -> replay.add(s.names.get(user))).close();
            assertEquals(Arrays.asList(stored.get(0).id, "Minh"), replay);
            timeline.close();
        });
    }

    private void open(ActivityScenario<SocialDemoActivity> hub) {
        await(() -> SocialFeature.current() != null && !SocialFeature.current().isClosed());
        hub.onActivity(a -> {
            FrameLayout content = new FrameLayout(a);
            Ui.content(a, content);
            model = new ViewModelProvider(a, new ViewModelProvider.Factory() {
                @Override public <T extends ViewModel> T create(Class<T> type) {
                    return type.cast(new CallHistoryViewModel(null, new CallRepository(api),
                            new ConversationRepository(api), SocialFeature.current().events,
                            new CallHistoryCache(db.chatCacheDao(), SERVER, user, worker)));
                }
            }).get(CallHistoryViewModel.class);
            tab = new CallHistoryTab(a, SocialFeature.current(), content);
        });
    }

    private boolean displayed(int count) {
        RecyclerView list = tab.root().findViewById(R.id.list);
        if (list.getAdapter().getItemCount() != count) return false;
        RecyclerView.ViewHolder first = list.findViewHolderForAdapterPosition(0);
        return first != null && title.contentEquals(((TextView) first.itemView.findViewById(R.id.title)).getText());
    }

    @Test public void tabRestoresNamesBeforeNetworkThenRefreshesAndHonorsDenial() throws Exception {
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            open(hub);
            await(() -> displayed(2));
            main(tab::close);
        }
        worker.submit(() -> {}).get(10, TimeUnit.SECONDS);
        db.close();
        db = Room.databaseBuilder(context, AppDatabase.class, database).build();
        hold = true;
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            open(hub);
            await(() -> delayed != null && displayed(2));
            delayed.onError(new ApiError("OFFLINE", 0, null));
            await(() -> Boolean.TRUE.equals(model.offline.getValue()) && displayed(2));
            hub.onActivity(a -> {
                assertEquals(View.GONE, a.findViewById(R.id.error).getVisibility());
                assertEquals(a.getString(R.string.social_offline),
                        ((MaterialToolbar) a.findViewById(R.id.toolbar)).getSubtitle());
                assertNull(model.error.getValue());
                count = 3;
                hold = false;
                SocialFeature.current().events.reconnect();
            });
            await(() -> displayed(3) && !model.offline.getValue());
            denied = true;
            main(model::refresh);
            await(() -> model.error.getValue() != null && model.items.getValue().isEmpty());
            assertNull(load(new CallHistoryCache(db.chatCacheDao(), SERVER, user, worker), null));
            main(tab::close);
        }
    }

    @Test public void offlineFirstUseIsDifferentFromAnEmptySyncedHistory() throws Exception {
        hold = true;
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            open(hub);
            await(() -> delayed != null);
            delayed.onError(new ApiError("OFFLINE", 0, null));
            await(() -> model.error.getValue() != null);
            hub.onActivity(a -> {
                assertEquals(a.getString(R.string.social_error_network),
                        ((TextView) a.findViewById(R.id.error)).getText());
                assertEquals(View.VISIBLE, a.findViewById(R.id.retry).getVisibility());
                count = 0;
                hold = false;
                a.findViewById(R.id.retry).performClick();
            });
            await(() -> !model.loading.getValue() && model.error.getValue() == null);
            main(tab::close);
        }
        hold = true;
        delayed = null;
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            open(hub);
            await(() -> delayed != null);
            delayed.onError(new ApiError("TIMEOUT", 0, null));
            await(() -> model.offline.getValue() && !model.loading.getValue());
            hub.onActivity(a -> {
                assertNull(model.error.getValue());
                assertEquals(View.VISIBLE, a.findViewById(R.id.empty).getVisibility());
                assertEquals(View.GONE, a.findViewById(R.id.retry).getVisibility());
            });
            main(tab::close);
        }
    }

    @Test public void cacheKeepsOlderPagesAndSeparatesAccountsFiltersAndLiveCalls() throws Exception {
        CallHistoryCache cache = new CallHistoryCache(db.chatCacheDao(), SERVER, user, worker);
        Call first = new Call(calls.getJSONObject(0));
        Call second = new Call(calls.getJSONObject(1));
        Call live = new Call(new JSONObject(calls.getJSONObject(2).toString()).put("state", "RINGING")
                .put("endedAt", JSONObject.NULL).put("endReason", JSONObject.NULL)
                .put("expiresAt", "2030-01-01T00:00:00Z"));
        cache.save(null, Arrays.asList(first, second, live), false);
        cache.peer(id, new CallPeer(title, null));
        cache.save(null, Collections.singletonList(first), true);
        CallHistoryCache.Snapshot saved = load(cache, null);
        assertEquals(2, saved.calls.size());
        assertEquals(second.id, saved.calls.get(1).id);
        assertEquals(title, saved.peers.get(id).title);
        assertNull(load(cache, id));
        assertNull(load(new CallHistoryCache(db.chatCacheDao(), SERVER, "other", worker), null));
        assertNull(load(new CallHistoryCache(db.chatCacheDao(), "https://other.test", user, worker), null));
        cache.save(id, Collections.singletonList(second), false);
        cache.peer(id, null);
        assertTrue(load(cache, id).peers.isEmpty());
        cache.save(null, Collections.emptyList(), false);
        assertTrue(load(cache, null).calls.isEmpty());
        db.chatCacheDao().clearAccount(SERVER, user);
        assertNull(load(cache, id));
    }

    private CallHistoryCache.Snapshot load(CallHistoryCache cache, String scope) throws Exception {
        CompletableFuture<CallHistoryCache.Snapshot> result = new CompletableFuture<>();
        cache.load(scope, new Callback<CallHistoryCache.Snapshot>() {
            public void onSuccess(CallHistoryCache.Snapshot value) { result.complete(value); }
            public void onError(ApiError failure) { result.completeExceptionally(new AssertionError(failure.code)); }
        });
        return result.get(10, TimeUnit.SECONDS);
    }

    private static void main(Runnable task) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(task);
    }

    private static void await(BooleanSupplier condition) {
        long deadline = SystemClock.elapsedRealtime() + 10000;
        while (SystemClock.elapsedRealtime() < deadline) {
            boolean[] done = {false};
            main(() -> done[0] = condition.getAsBoolean());
            if (done[0]) return;
            SystemClock.sleep(40);
        }
        fail("Timed out waiting for call history");
    }
}
