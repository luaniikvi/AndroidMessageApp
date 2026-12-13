package com.example.androidmessageapp.feature.calls.data;

import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.social.core.InputRules;
import com.example.androidmessageapp.feature.social.data.*;
import com.example.androidmessageapp.feature.social.model.Page;
import com.example.androidmessageapp.feature.calls.model.Call;
import org.json.JSONObject;

public final class CallRepository {
    private final SocialApi api;
    public CallRepository(SocialApi api) { this.api = api; }
    public Subscription create(String conversationId, String mode, String key, Callback<Call> callback) {
        if (!"AUDIO".equals(mode) && !"VIDEO".equals(mode)) throw new IllegalArgumentException("mode");
        return api.request("POST", "/calls", Json.object("conversationId", InputRules.id(conversationId), "mode", mode, "clientRequestId", InputRules.id(key)), Call::new, callback);
    }
    public Subscription get(String id, Callback<Call> callback) { return api.request("GET", path(id), null, o -> decode(id, o), callback); }
    public Subscription getFresh(String id, Callback<Call> callback) { return api.getFresh(path(id), o -> decode(id, o), callback); }
    public Subscription action(String id, String action, String reason, Callback<Call> callback) {
        if (!java.util.Arrays.asList("accept", "reject", "cancel", "connected", "end").contains(action)) throw new IllegalArgumentException("action");
        if (action.equals("reject") && !"DECLINED".equals(reason) && !"PERMISSION_DENIED".equals(reason)) throw new IllegalArgumentException("reason");
        if (action.equals("end") && !"HANGUP".equals(reason) && !"CONNECTION_FAILED".equals(reason)) throw new IllegalArgumentException("reason");
        return api.request("POST", path(id) + "/" + action, reason == null ? Json.object() : Json.object("reason", reason), o -> decode(id, o), callback);
    }
    public Subscription ice(String id, Callback<JSONObject> callback) { return api.request("GET", path(id) + "/ice-config", null, o -> o, callback); }
    public Subscription history(String conversationId, String cursor, Callback<Page<Call>> callback) {
        return api.request("GET", "/calls?limit=30" + (conversationId == null ? "" : "&conversationId=" + InputRules.id(conversationId)) + (cursor == null ? "" : "&cursor=" + SocialApi.query(cursor)), null, o -> new Page<>(o, Call::new), callback);
    }
    private String path(String id) { return "/calls/" + InputRules.id(id); }
    private Call decode(String id, JSONObject o) throws org.json.JSONException {
        Call value = new Call(o); if (!id.equals(value.id)) throw new org.json.JSONException("call identity"); return value;
    }
}
