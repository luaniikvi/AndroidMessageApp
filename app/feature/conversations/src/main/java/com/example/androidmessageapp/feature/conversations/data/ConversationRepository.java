package com.example.androidmessageapp.feature.conversations.data;

import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.social.core.InputRules;
import com.example.androidmessageapp.feature.social.data.*;
import com.example.androidmessageapp.feature.social.model.*;
import org.json.JSONObject;

public final class ConversationRepository implements ConversationLookup {
    private final SocialApi api;
    public ConversationRepository(SocialApi api) { this.api = api; }
    public Subscription list(String q, boolean includeHidden, String cursor, Callback<Page<Conversation>> callback) {
        if (q.codePointCount(0, q.length()) > 100) throw new IllegalArgumentException("q");
        return api.request("GET", "/conversations?q=" + SocialApi.query(q) + "&includeHidden=" + includeHidden + "&limit=30" + (cursor == null ? "" : "&cursor=" + SocialApi.query(cursor)), null,
                o -> new Page<>(o, Conversation::new), callback);
    }
    public Subscription get(String id, Callback<Conversation> callback) { return api.request("GET", "/conversations/" + InputRules.id(id), null, o -> decode(id, o), callback); }
    public Subscription getFresh(String id, Callback<Conversation> callback) { return api.getFresh("/conversations/" + InputRules.id(id), o -> decode(id, o), callback); }
    private Conversation decode(String id, JSONObject o) throws org.json.JSONException {
        Conversation value = new Conversation(o); if (!id.equals(value.id)) throw new org.json.JSONException("conversation identity"); return value;
    }
    public Subscription direct(String peerId, Callback<Conversation> callback) { return api.request("POST", "/conversations/direct", Json.object("peerId", InputRules.id(peerId)), Conversation::new, callback); }
    public Subscription activity(String userId, Callback<com.example.androidmessageapp.feature.social.model.Activity> callback) { return api.request("GET", "/users/" + InputRules.id(userId) + "/activity", null, com.example.androidmessageapp.feature.social.model.Activity::new, callback); }
    public Subscription preferences(String id, JSONObject patch, Callback<Conversation.Preferences> callback) {
        if (patch.length() == 0) throw new IllegalArgumentException("preferences");
        try { for (java.util.Iterator<String> keys = patch.keys(); keys.hasNext();) { String key = keys.next(); if (!java.util.Arrays.asList("pinned", "hidden", "muted").contains(key)) throw new IllegalArgumentException("preferences"); Json.bool(patch, key); } }
        catch (org.json.JSONException e) { throw new IllegalArgumentException("preferences", e); }
        return api.request("PATCH", "/conversations/" + InputRules.id(id) + "/preferences", patch, Conversation.Preferences::new, callback);
    }
}
