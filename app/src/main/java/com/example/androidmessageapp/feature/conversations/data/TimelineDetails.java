package com.example.androidmessageapp.feature.conversations.data;

import android.os.Handler;
import android.os.Looper;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.data.local.dao.ChatCacheDao;
import com.example.androidmessageapp.data.local.entity.ChatCacheEntity;
import com.example.androidmessageapp.data.social.model.*;
import com.example.androidmessageapp.feature.calls.data.*;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.conversations.groups.data.GroupRepository;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.json.JSONObject;

/** One instance per signed-in account. All listeners and snapshots belong to the main thread. */
public final class TimelineDetails {
    public static final class Snapshot {
        public final boolean direct;
        public final Map<String,String> names;
        public final List<Call> calls;
        Snapshot(boolean direct, Map<String,String> names, List<Call> calls) {
            this.direct = direct;
            this.names = Collections.unmodifiableMap(names);
            this.calls = Collections.unmodifiableList(calls);
        }
    }
    private final class Entry {
        final String id;
        final boolean direct;
        final Set<Consumer<Snapshot>> listeners = new HashSet<>();
        Snapshot value;
        int version;
        boolean reading, restored, blocked;
        Subscription request = Subscription.NONE;
        Entry(String id, boolean direct) { this.id = id; this.direct = direct; }

        void publish(Snapshot next) {
            value = next;
            for (Consumer<Snapshot> listener : new ArrayList<>(listeners)) listener.accept(next);
        }

        void refresh() {
            if (reading || closed) return;
            reading = true;
            int token = ++version;
            if (!restored && dao != null) {
                restored = true;
                if (direct) cache.load(id, new Callback<CallHistoryCache.Snapshot>() {
                    public void onSuccess(CallHistoryCache.Snapshot saved) {
                        if (saved != null) main.post(() -> restore(new Snapshot(true, Collections.emptyMap(), saved.calls)));
                    }
                    public void onError(ApiError ignored) {}
                });
                else worker.execute(() -> {
                    try {
                        String raw = dao.load(server, actor, "names:" + id);
                        if (raw == null) return;
                        JSONObject json = new JSONObject(raw);
                        Map<String,String> names = new HashMap<>();
                        for (Iterator<String> keys = json.keys(); keys.hasNext();) {
                            String key = keys.next();
                            names.put(key, json.getString(key));
                        }
                        main.post(() -> restore(new Snapshot(false, names, Collections.emptyList())));
                    } catch (org.json.JSONException | android.database.sqlite.SQLiteException ignored) {}
                });
            }
            if (direct) request = calls.history(id, null, new Callback<Page<Call>>() {
                public void onSuccess(Page<Call> page) {
                    if (!current(token)) return;
                    reading = false;
                    if (cache != null) cache.save(id, page.items, page.nextCursor != null);
                    publish(new Snapshot(true, Collections.emptyMap(), page.items));
                }
                public void onError(ApiError error) { failed(token, error); }
            });
            else members(null, new HashMap<>(), token);
        }

        boolean current(int token) { return !closed && entries.get(id) == this && version == token; }
        void restore(Snapshot saved) {
            if (!closed && entries.get(id) == this && value == null) publish(saved);
        }
        void failed(int token, ApiError error) {
            if (!current(token)) return;
            reading = false;
            if (error.accessLost()) forget(id);
        }
        void members(String cursor, Map<String,String> names, int token) {
            request = groups.members(id, cursor, new Callback<Page<Member>>() {
                public void onSuccess(Page<Member> page) {
                    if (!current(token)) return;
                    for (Member m : page.items) names.put(m.user.id, m.user.displayName);
                    if (page.nextCursor != null && !page.nextCursor.equals(cursor)) {
                        members(page.nextCursor, names, token);
                        return;
                    }
                    reading = false;
                    if (dao != null) worker.execute(() -> {
                        try { dao.save(new ChatCacheEntity(server, actor, "names:" + id, new JSONObject(names).toString())); }
                        catch (android.database.sqlite.SQLiteException ignored) {}
                    });
                    publish(new Snapshot(false, names, Collections.emptyList()));
                }
                public void onError(ApiError error) { failed(token, error); }
            });
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String,Entry> entries = new LinkedHashMap<>(32, .75f, true);
    private final String actor, server;
    private final ChatCacheDao dao;
    private final CallHistoryCache cache;
    private final GroupRepository groups;
    private final CallRepository calls;
    private final Executor worker;
    private boolean closed;

    public TimelineDetails(String actor, String server, ChatCacheDao dao, CallHistoryCache cache,
            GroupRepository groups, CallRepository calls, Executor worker) {
        this.actor = actor; this.server = server; this.dao = dao; this.cache = cache;
        this.groups = groups; this.calls = calls; this.worker = worker;
    }

    public void remember(List<Conversation> conversations) {
        int index = 0;
        for (Conversation c : conversations) {
            Entry e = entries.computeIfAbsent(c.id, id -> new Entry(id, c.peer != null));
            e.blocked = c.peer != null && c.peer.blocked;
            if (index++ < 4 && e.value == null && !e.restored) e.refresh();
            if (index >= 64) break;
        }
        Iterator<Entry> it = entries.values().iterator();
        while (entries.size() > 96 && it.hasNext()) {
            Entry e = it.next();
            if (e.listeners.isEmpty() && !e.reading) it.remove();
        }
    }

    public boolean canCallBack(String id) {
        Entry e = entries.get(id);
        return e != null && e.direct && !e.blocked;
    }

    public void warm(Conversation c) {
        if (closed) return;
        Entry e = entries.computeIfAbsent(c.id, id -> new Entry(id, c.peer != null));
        e.blocked = c.peer != null && c.peer.blocked;
        if (!e.restored && e.value == null) e.refresh();
    }

    /** A null snapshot revokes current access. A null subscription means type is still unknown. */
    public Subscription watch(String id, Boolean direct, Consumer<Snapshot> listener) {
        Entry e = entries.get(id);
        if (e == null && direct == null) return null;
        if (e == null) {
            e = new Entry(id, direct);
            entries.put(id, e);
        }
        Entry subscribed = e;
        e.listeners.add(listener);
        if (e.value != null) listener.accept(e.value);
        e.refresh();
        return () -> subscribed.listeners.remove(listener);
    }

    public void changed(String id) {
        Entry e = entries.get(id);
        if (e == null) return;
        e.request.close();
        e.version++;
        e.reading = false;
        e.refresh();
    }

    public void forget(String id) {
        Entry e = entries.remove(id);
        if (e != null) {
            e.request.close();
            e.publish(null);
            e.listeners.clear();
        }
        if (dao != null) worker.execute(() -> {
            try { dao.remove(server, actor, "names:" + id); }
            catch (android.database.sqlite.SQLiteException ignored) {}
        });
        if (cache != null) cache.invalidate(id);
    }
    public void close() {
        closed = true;
        for (Entry e : entries.values()) e.request.close();
        entries.clear();
    }
}
