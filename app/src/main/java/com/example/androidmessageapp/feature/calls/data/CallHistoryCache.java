package com.example.androidmessageapp.feature.calls.data;

import android.database.sqlite.SQLiteException;
import android.util.Log;
import com.example.androidmessageapp.core.contracts.Callback;
import com.example.androidmessageapp.core.contracts.Subscription;
import com.example.androidmessageapp.data.local.dao.ChatCacheDao;
import com.example.androidmessageapp.data.local.entity.ChatCacheEntity;
import com.example.androidmessageapp.data.social.Json;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.calls.model.CallPeer;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** All Room work runs on the social session's serial worker. */
public final class CallHistoryCache {
    private static final String TAG = "CallHistoryCache";
    private static final String PEER = "calls:peer:";
    private final ChatCacheDao dao;
    private final String server, user;
    private final Executor worker;

    public CallHistoryCache(ChatCacheDao dao, String server, String user, Executor worker) {
        this.dao = dao;
        this.server = server;
        this.user = user;
        this.worker = worker;
    }

    public static final class Snapshot {
        public final List<Call> calls;
        public final Map<String, CallPeer> peers;
        Snapshot(List<Call> calls, Map<String, CallPeer> peers) {
            this.calls = calls;
            this.peers = peers;
        }
    }

    private static String key(String conversationId) {
        return conversationId == null ? "calls:all" : "calls:conversation:" + conversationId;
    }

    public Subscription load(String conversationId, Callback<Snapshot> callback) {
        AtomicBoolean cancelled = new AtomicBoolean();
        worker.execute(() -> {
            Snapshot result = null;
            try {
                String raw = dao.load(server, user, key(conversationId));
                if (raw != null) {
                    List<Call> calls = Json.list(new JSONArray(raw), Call::new);
                    result = new Snapshot(calls, loadPeers(calls));
                }
            } catch (JSONException | SQLiteException invalid) {
                Log.w(TAG, "Could not read call history");
            }
            if (!cancelled.get()) callback.onSuccess(result);
        });
        return () -> cancelled.set(true);
    }

    private Map<String, CallPeer> loadPeers(List<Call> calls) {
        Set<String> ids = new LinkedHashSet<>();
        for (Call call : calls) ids.add(PEER + call.conversationId);
        List<String> keys = new ArrayList<>(ids);
        Map<String, CallPeer> peers = new LinkedHashMap<>();
        // Keep each IN clause below SQLite's bind parameter limit.
        for (int start = 0; start < keys.size(); start += 500) {
            List<String> batch = keys.subList(start, Math.min(start + 500, keys.size()));
            for (String raw : dao.loadSmallEntries(server, user, batch)) {
                try {
                    JSONObject peer = new JSONObject(raw);
                    peers.put(Json.id(peer, "id"), new CallPeer(Json.text(peer, "title"),
                            Json.nullableId(peer, "avatarAttachmentId")));
                } catch (JSONException invalid) { /* One missing name must not hide the calls. */ }
            }
        }
        return peers;
    }

    public void save(String conversationId, List<Call> calls, boolean hasMore) {
        String key = key(conversationId);
        worker.execute(() -> {
            try {
                // Never restore stale ringing or active calls as actionable sessions.
                LinkedHashMap<String, Call> ended = new LinkedHashMap<>();
                for (Call call : calls) if (call.ended()) ended.put(call.id, call);
                if (hasMore && !ended.isEmpty()) {
                    // Keep older pages only when we can join them to the refreshed prefix.
                    String boundary = calls.get(calls.size() - 1).id;
                    String previous = dao.load(server, user, key);
                    if (previous != null) appendOlder(ended, previous, boundary);
                }
                JSONArray rows = new JSONArray();
                for (Call call : ended.values()) rows.put(new JSONObject(call.contentKey));
                dao.save(new ChatCacheEntity(server, user, key, rows.toString()));
            } catch (JSONException | SQLiteException failure) {
                Log.w(TAG, "Could not save call history");
            }
        });
    }

    private static void appendOlder(Map<String, Call> ended, String raw, String boundary) {
        try {
            boolean found = false;
            for (Call old : Json.list(new JSONArray(raw), Call::new)) {
                if (found) ended.putIfAbsent(old.id, old);
                if (old.id.equals(boundary)) found = true;
            }
        } catch (JSONException invalid) { /* Replace a corrupt snapshot with the fresh page. */ }
    }

    public void peer(String id, CallPeer peer) {
        worker.execute(() -> {
            try {
                if (peer == null) dao.remove(server, user, PEER + id);
                else dao.save(new ChatCacheEntity(server, user, PEER + id,
                        Json.object("id", id, "title", peer.title,
                                "avatarAttachmentId", peer.avatarAttachmentId).toString()));
            } catch (SQLiteException failure) {
                Log.w(TAG, "Could not update call peer");
            }
        });
    }

    public void invalidate(String conversationId) {
        worker.execute(() -> {
            try {
                if (conversationId == null) dao.clearCalls(server, user);
                else dao.remove(server, user, key(conversationId));
            } catch (SQLiteException failure) {
                Log.w(TAG, "Could not remove call history");
            }
        });
    }
}
