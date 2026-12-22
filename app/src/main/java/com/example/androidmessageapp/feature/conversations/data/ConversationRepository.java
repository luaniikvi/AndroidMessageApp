package com.example.androidmessageapp.feature.conversations.data;

import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.data.social.rules.InputRules;
import com.example.androidmessageapp.data.social.*;
import com.example.androidmessageapp.data.social.model.*;
import org.json.JSONObject;
import org.json.JSONArray;
import com.example.androidmessageapp.feature.chat.data.MessageJson;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import org.json.JSONException;
import com.example.androidmessageapp.data.local.dao.ChatCacheDao;
import com.example.androidmessageapp.data.local.entity.ChatCacheEntity;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ConversationRepository implements ConversationLookup {
    private final SocialApi api;
    private final ChatCacheDao cache;
    private final String server, user;
    private final Executor worker;
    private static final String INBOX = "inbox";
    private volatile long cacheGeneration;
    public TimelineDetails timeline;

    public Subscription cachedPreview(String id, java.util.function.Consumer<java.util.List<ChatMessage>> result) {
        if (cache == null) return Subscription.NONE;
        AtomicBoolean cancelled = new AtomicBoolean();
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        worker.execute(() -> {
            if (cancelled.get()) return;
            try {
                String raw = cache.load(server, user, id);
                if (raw == null) return;
                java.util.List<ChatMessage> items = new java.util.ArrayList<>();
                com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Scope scope =
                        new com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Scope(server, user, id);
                for (com.example.androidmessageapp.feature.chat.data.offline.OfflineChatStore.Message m :
                        com.example.androidmessageapp.feature.chat.data.offline.FileOfflineChatStore.latest(scope, raw, 12))
                    items.add(com.example.androidmessageapp.feature.chat.data.ChatRepository.cachedMessage(id, m));
                main.post(() -> { if (!cancelled.get() && !items.isEmpty()) result.accept(items); });
            } catch (JSONException | IllegalArgumentException | android.database.sqlite.SQLiteException ignored) {}
        });
        return () -> cancelled.set(true);
    }

    public ConversationRepository(SocialApi api) { this(api, null, null, null, null); }
    public ConversationRepository(SocialApi api, ChatCacheDao cache, String server, String user, Executor worker) {
        this.api = api;
        this.cache = cache;
        this.server = server;
        this.user = user;
        this.worker = worker;
    }

    public static final class Inbox {
        public final Page<Conversation> page;
        public final boolean fresh;

        Inbox(JSONObject value) throws JSONException {
            page = new Page<>(value, Conversation::new);
            long age = System.currentTimeMillis() - value.optLong("savedAt", 0);
            fresh = age >= 0 && age < 60_000;
        }
    }

    public Subscription cachedInbox(Callback<Inbox> callback) {
        if (cache == null) {
            callback.onSuccess(null);
            return Subscription.NONE;
        }
        long generation = cacheGeneration;
        AtomicBoolean cancelled = new AtomicBoolean();
        worker.execute(() -> {
            Inbox inbox = null;
            try {
                String payload = cache.load(server, user, INBOX);
                if (payload != null) inbox = new Inbox(new JSONObject(payload));
            } catch (JSONException | android.database.sqlite.SQLiteException invalid) {
                android.util.Log.w("ConversationRepository", "Could not read inbox");
            }
            if (!cancelled.get()) callback.onSuccess(generation == cacheGeneration ? inbox : null);
        });
        return () -> cancelled.set(true);
    }

    /** A history snapshot only. Never open a chat session or advance receipt cursors. */
    public Subscription preview(String id, Callback<Page<ChatMessage>> callback) {
        return api.getFresh("/conversations/" + InputRules.id(id) + "/messages?limit=12",
                value -> new Page<>(value, item -> {
                    if (!id.equals(Json.id(item, "conversationId"))) throw new JSONException("conversationId");
                    if (Json.bool(item, "recalled")) {
                        item.put("text", JSONObject.NULL);
                        item.put("attachments", new JSONArray());
                    }
                    return MessageJson.message(item);
                }), callback);
    }

    public Subscription list(String q, boolean includeHidden, String cursor, Callback<Page<Conversation>> callback) {
        if (q.codePointCount(0, q.length()) > 100) throw new IllegalArgumentException("q");
        String path = "/conversations?q=" + SocialApi.query(q) + "&includeHidden=" + includeHidden + "&limit=30" + (cursor == null ? "" : "&cursor=" + SocialApi.query(cursor));
        if (cache == null || includeHidden || !q.isEmpty()) {
            return api.request("GET", path, null, o -> new Page<>(o, Conversation::new), callback);
        }
        long generation = cacheGeneration;
        AtomicBoolean cancelled = new AtomicBoolean();
        Subscription online = api.request("GET", path, null, o -> {
            Page<Conversation> page = new Page<>(o, Conversation::new);
            try {
                if (generation == cacheGeneration) saveInbox(cursor, page);
            } catch (JSONException | android.database.sqlite.SQLiteException failure) {
                android.util.Log.w("ConversationRepository", "Could not cache inbox");
            }
            return page;
        }, new Callback<Page<Conversation>>() {
            @Override public void onSuccess(Page<Conversation> page) { callback.onSuccess(page); }
            @Override public void onError(ApiError failure) {
                if (failure.accessLost()) invalidateInbox();
                if (cursor != null || !("OFFLINE".equals(failure.code) || "TIMEOUT".equals(failure.code))) {
                    callback.onError(failure);
                    return;
                }
                worker.execute(() -> {
                    if (cancelled.get()) return;
                    if (generation != cacheGeneration) { callback.onError(failure); return; }
                    Page<Conversation> page;
                    try {
                        String payload = cache.load(server, user, INBOX);
                        JSONObject value = payload == null ? null : new JSONObject(payload);
                        if (value != null) value.put("nextCursor", JSONObject.NULL);
                        page = value == null ? null : new Page<>(value, Conversation::new);
                    } catch (JSONException | android.database.sqlite.SQLiteException invalid) { page = null; }
                    if (cancelled.get()) return;
                    if (page == null || generation != cacheGeneration) callback.onError(failure);
                    else callback.onSuccess(page);
                });
            }
        });
        return () -> { cancelled.set(true); online.close(); };
    }

    private void saveInbox(String cursor, Page<Conversation> page) throws JSONException {
        LinkedHashMap<String, JSONObject> items = new LinkedHashMap<>();
        long savedAt = System.currentTimeMillis();
        if (cursor != null) {
            String payload = cache.load(server, user, INBOX);
            if (payload == null) return;
            JSONObject prior = new JSONObject(payload);
            if (!Objects.equals(cursor, prior.optString("nextCursor"))) return;
            savedAt = prior.optLong("savedAt", 0);
            JSONArray priorItems = prior.getJSONArray("items");
            for (int i = 0; i < priorItems.length(); i++) {
                JSONObject item = priorItems.getJSONObject(i);
                items.put(item.getString("id"), item);
            }
        }
        for (Conversation conversation : page.items) items.put(conversation.id, new JSONObject(conversation.contentKey));
        JSONObject snapshot = new JSONObject().put("items", new JSONArray(items.values())).put("savedAt", savedAt)
                .put("nextCursor", page.nextCursor == null ? JSONObject.NULL : page.nextCursor);
        cache.save(new ChatCacheEntity(server, user, INBOX, snapshot.toString()));
    }

    public void invalidateInbox() {
        if (cache == null) return;
        cacheGeneration++;
        worker.execute(() -> {
            try { cache.remove(server, user, INBOX); }
            catch (android.database.sqlite.SQLiteException failure) {
                android.util.Log.w("ConversationRepository", "Could not invalidate inbox");
            }
        });
    }
    public Subscription friends(String cursor, Callback<Page<UserPublic>> callback) {
        String path = "/friends?limit=100" + (cursor == null ? "" : "&cursor=" + SocialApi.query(cursor));
        return api.getFresh(path, value -> new Page<>(value, UserPublic::new), callback);
    }

    public Subscription get(String id, Callback<Conversation> callback) { return api.request("GET", "/conversations/" + InputRules.id(id), null, o -> decode(id, o), callback); }
    public Subscription getFresh(String id, Callback<Conversation> callback) { return api.getFresh("/conversations/" + InputRules.id(id), o -> decode(id, o), callback); }
    private Conversation decode(String id, JSONObject o) throws org.json.JSONException {
        Conversation value = new Conversation(o); if (!id.equals(value.id)) throw new org.json.JSONException("conversation identity"); return value;
    }
    public Subscription direct(String peerId, Callback<Conversation> callback) { return api.request("POST", "/conversations/direct", Json.object("peerId", InputRules.id(peerId)), Conversation::new, callback); }
    public Subscription activity(String userId, Callback<com.example.androidmessageapp.data.social.model.Activity> callback) { return api.request("GET", "/users/" + InputRules.id(userId) + "/activity", null, com.example.androidmessageapp.data.social.model.Activity::new, callback); }
    public Subscription preferences(String id, JSONObject patch, Callback<Conversation.Preferences> callback) {
        if (patch.length() == 0) throw new IllegalArgumentException("preferences");
        try { for (java.util.Iterator<String> keys = patch.keys(); keys.hasNext();) { String key = keys.next(); if (!java.util.Arrays.asList("pinned", "hidden", "muted").contains(key)) throw new IllegalArgumentException("preferences"); Json.bool(patch, key); } }
        catch (org.json.JSONException e) { throw new IllegalArgumentException("preferences", e); }
        return api.request("PATCH", "/conversations/" + InputRules.id(id) + "/preferences", patch, Conversation.Preferences::new, callback);
    }
}
