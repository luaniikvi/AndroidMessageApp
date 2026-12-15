package com.example.androidmessageapp.feature.conversations.ui;

import androidx.lifecycle.MutableLiveData;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import com.example.androidmessageapp.data.social.*;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.data.social.model.Page;
import com.example.androidmessageapp.core.ui.SocialViewModel;
import android.os.Handler;
import android.os.Looper;
import java.util.*;

public final class ConversationsViewModel extends SocialViewModel {
    public final MutableLiveData<List<Conversation>> items = new MutableLiveData<>(Collections.emptyList());
    public final MutableLiveData<Map<String, String>> activity = new MutableLiveData<>(Collections.emptyMap());
    private final Map<String, String> activityTimes = new LinkedHashMap<>();
    private final Map<String, Object> revoked = new HashMap<>();
    private final Map<String, Object> accessChecks = new HashMap<>();
    private int activityGeneration;
    private final ConversationRepository repository;
    private final Navigator navigator;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable searchTask = this::refresh;
    private String q = "", cursor;
    private boolean hidden, hasMore;
    enum Filter { ALL, UNREAD, GROUPS }
    Filter filter = Filter.ALL;
    // Keep only a scroll anchor, never copies of conversation data across a search.
    String homeId;
    int homeOffset, homeCount;
    public ConversationsViewModel(ConversationRepository repository, SocialEvents events, RealtimeClient realtime, Navigator navigator, String actorId) {
        this.repository = repository; this.navigator = navigator;
        observe("events", events.changes(), e -> {
            if (e == null) return;
            String type = e.optString("type");
            if (type.equals("presence.changed")) {
                try {
                    com.example.androidmessageapp.data.social.model.Activity value = new com.example.androidmessageapp.data.social.model.Activity(e.getJSONObject("data").getJSONObject("activity"));
                    String occurred = e.getString("occurredAt"), old = activityTimes.get(value.userId);
                    if (old == null || !java.time.Instant.parse(occurred).isBefore(java.time.Instant.parse(old))) {
                        activityTimes.put(value.userId, occurred);
                        if (activityTimes.size() > 200) activityTimes.remove(activityTimes.keySet().iterator().next());
                        putActivity(value.userId, value.state);
                    }
                } catch (Exception ignored) { } return;
            }
            if (type.equals("membership.changed") && e.optJSONObject("data") != null) {
                org.json.JSONObject d = e.optJSONObject("data");
                if (actorId.equals(d.optString("userId")) && "REMOVED".equals(d.optString("action"))) {
                    String id = d.optString("conversationId");
                    revoked.put(id, new Object()); cancel("access:" + id); accessChecks.remove(id); cancel("page"); cancel("invalidate");
                    List<Conversation> safe = new ArrayList<>(items.getValue()); safe.removeIf(c -> c.id.equals(d.optString("conversationId"))); items.setValue(safe);
                } else if (actorId.equals(d.optString("userId")) && "ADDED".equals(d.optString("action"))) recheckAccess(d.optString("conversationId"));
            }
            if (type.equals("conversation.updated")) this.<Conversation>readOptional("invalidate", cb -> repository.get(e.optJSONObject("data").optString("conversationId"), cb), c -> scheduleRefresh(), failure -> scheduleRefresh());
            else if (type.equals("membership.changed")) scheduleRefresh();
        });
        boolean[] firstConnection = {true};
        observe("connection", realtime.connectionState(), state -> {
            if (firstConnection[0]) { firstConnection[0] = false; return; }
            activityGeneration++; activity.setValue(Collections.emptyMap()); activityTimes.clear();
            if (state == RealtimeClient.ConnectionState.CONNECTED) scheduleRefresh();
        });
        loading.setValue(true);
        read("page", repository::cachedInbox, inbox -> {
            if (inbox != null) {
                List<Conversation> cached = new ArrayList<>(inbox.page.items);
                cached.removeIf(c -> c.preferences.hidden || revoked.containsKey(c.id));
                items.setValue(Collections.unmodifiableList(cached));
                if (inbox.fresh) {
                    cursor = inbox.page.nextCursor;
                    hasMore = cursor != null;
                    loading.setValue(false);
                    return;
                }
            }
            refresh();
        });
    }
    private void scheduleRefresh() { handler.removeCallbacks(searchTask); handler.postDelayed(searchTask, 150); }
    public void search(String value) {
        if (q.equals(value)) return;
        cancel("page");
        handler.removeCallbacks(searchTask);
        q = value;
        cursor = null;
        hasMore = false;
        loading.setValue(true);
        error.setValue(null);
        items.setValue(Collections.emptyList());
        if (invalidQuery()) {
            error.setValue(new ApiError("VALIDATION_ERROR", 422, null));
            loading.setValue(false);
        } else {
            handler.postDelayed(searchTask, q.isEmpty() ? 0 : 300);
        }
    }
    public void hidden(boolean value) {
        if (hidden == value) return;
        hidden = value;
        homeId = null;
        filter = Filter.ALL;
        loading.setValue(true);
        items.setValue(Collections.emptyList());
        refresh();
    }
    public boolean isHidden() { return hidden; }
    public boolean isSearching() { return !q.isEmpty(); }
    String query() { return q; }
    boolean hasMore() { return hasMore; }
    boolean invalidQuery() { return q.codePointCount(0, q.length()) > 100; }
    public void refresh() {
        handler.removeCallbacks(searchTask);
        cursor = null;
        hasMore = false;
        load(true);
    }
    public void more() { if (hasMore && !Boolean.TRUE.equals(loading.getValue())) load(false); }
    private void load(boolean replace) {
        if (invalidQuery()) {
            error.setValue(new ApiError("VALIDATION_ERROR", 422, null));
            loading.setValue(false);
            return;
        }
        loading.setValue(true); error.setValue(null);
        String requested = cursor;
        this.<Page<Conversation>>read("page", cb -> repository.list(q, hidden, requested, cb), page -> {
            List<Conversation> next = replace ? new ArrayList<>() : new ArrayList<>(items.getValue());
            Set<String> ids = new HashSet<>(); for (Conversation c : next) ids.add(c.id);
            next.removeIf(c -> revoked.containsKey(c.id));
            for (Conversation c : page.items) {
                // A cursor snapshot may predate removal. Verify current access before restoring
                // a row, including when the re-add event was missed while disconnected.
                if (revoked.containsKey(c.id)) { recheckAccess(c.id); continue; }
                if (hidden == c.preferences.hidden && ids.add(c.id)) next.add(c);
            }
            cursor = page.nextCursor;
            hasMore = cursor != null && !cursor.equals(requested);
            items.setValue(Collections.unmodifiableList(next));
            for (Conversation c : next) if (c.peer != null) requestActivity(c.peer.id);
            loading.setValue(false);
        });
    }
    private void recheckAccess(String id) {
        Object token = revoked.get(id);
        if (token == null || accessChecks.get(id) == token) return;
        accessChecks.put(id, token);
        this.<Conversation>readOptional("access:" + id, cb -> repository.getFresh(id, cb), value -> {
            if (revoked.get(id) != token) return;
            accessChecks.remove(id); revoked.remove(id); scheduleRefresh();
        }, failure -> { if (accessChecks.get(id) == token) accessChecks.remove(id); });
    }
    public void open(Conversation c) {
        if (c.preferences.hidden) this.<Conversation.Preferences>write(cb -> repository.preferences(c.id, Json.object("hidden", false), cb), prefs -> navigator.open(Route.of(Route.Name.Chat, c.id)));
        else navigator.open(Route.of(Route.Name.Chat, c.id));
    }
    public void direct(String peerId) { this.<Conversation>write(cb -> repository.direct(peerId, cb), c -> navigator.open(Route.of(Route.Name.Chat, c.id))); }
    public void preference(Conversation c, String key, boolean value) { this.<Conversation.Preferences>write(cb -> repository.preferences(c.id, Json.object(key, value), cb), prefs -> refresh()); }
    private void putActivity(String id, String state) {
        Map<String, String> next = new LinkedHashMap<>(activity.getValue()); next.put(id, state);
        if (next.size() > 200) next.remove(next.keySet().iterator().next()); activity.setValue(Collections.unmodifiableMap(next));
    }
    private void requestActivity(String id) {
        if (activity.getValue().containsKey(id)) return;
        putActivity(id, "UNKNOWN"); int generation = activityGeneration; String seenTime = activityTimes.get(id);
        this.<com.example.androidmessageapp.data.social.model.Activity>readOptional("presence:" + id, cb -> repository.activity(id, cb), value -> {
            if (generation == activityGeneration && Objects.equals(seenTime, activityTimes.get(id))) putActivity(id, value.state);
        }, failure -> { if (generation == activityGeneration) putActivity(id, "UNKNOWN"); });
    }
    @Override protected void onFailure(ApiError failure) { if (failure.accessLost()) items.setValue(Collections.emptyList()); }
    @Override protected void onCleared() { handler.removeCallbacksAndMessages(null); super.onCleared(); }
}
