package com.example.androidmessageapp.feature.groups.data;

import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.social.core.InputRules;
import com.example.androidmessageapp.feature.social.data.*;
import com.example.androidmessageapp.feature.social.model.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.List;

public final class GroupRepository {
    private final SocialApi api;
    private final String actorId;
    public GroupRepository(SocialApi api, String actorId) { this.api = api; this.actorId = actorId; }
    public void validate(String name, List<String> ids) { InputRules.group(name, ids, actorId); }
    public Subscription create(String name, List<String> ids, String clientRequestId, Callback<Conversation> callback) {
        InputRules.group(name, ids, actorId);
        return api.request("POST", "/groups", Json.object("name", name.trim(), "memberIds", new JSONArray(ids), "clientRequestId", InputRules.id(clientRequestId)), Conversation::new, callback);
    }
    public Subscription update(String id, JSONObject patch, Callback<Conversation> callback) {
        if (patch.length() == 0) throw new IllegalArgumentException("group patch");
        try { for (java.util.Iterator<String> keys = patch.keys(); keys.hasNext();) {
            String key = keys.next();
            if (key.equals("name")) InputRules.text(Json.text(patch, key), Integer.MAX_VALUE, key);
            else if (key.equals("avatarAttachmentId")) Json.nullableId(patch, key);
            else throw new IllegalArgumentException("group patch");
        } } catch (org.json.JSONException e) { throw new IllegalArgumentException("group patch", e); }
        return api.request("PATCH", path(id), patch, Conversation::new, callback);
    }
    public Subscription members(String id, String cursor, Callback<Page<Member>> callback) {
        return api.request("GET", path(id) + "/members?limit=100" + (cursor == null ? "" : "&cursor=" + SocialApi.query(cursor)), null, o -> new Page<>(o, Member::new), callback);
    }
    public Subscription add(String id, List<String> ids, Callback<Void> callback) {
        if (ids.isEmpty() || ids.size() > 99 || new java.util.HashSet<>(ids).size() != ids.size()) throw new IllegalArgumentException("userIds");
        for (String userId : ids) InputRules.id(userId);
        return api.request("POST", path(id) + "/members", Json.object("userIds", new JSONArray(ids)), o -> { Json.list(o.getJSONArray("members"), Member::new); return null; }, callback);
    }
    public Subscription role(String id, String userId, String role, Callback<Member> callback) {
        if (!"ADMIN".equals(role) && !"MEMBER".equals(role)) throw new IllegalArgumentException("role");
        return api.request("PATCH", path(id) + "/members/" + InputRules.id(userId), Json.object("role", role), Member::new, callback);
    }
    public Subscription remove(String id, String userId, Callback<Void> callback) { return api.request("DELETE", path(id) + "/members/" + InputRules.id(userId), null, null, callback); }
    public Subscription transfer(String id, String userId, Callback<Void> callback) { return api.request("PUT", path(id) + "/owner", Json.object("userId", InputRules.id(userId)), o -> { Json.list(o.getJSONArray("members"), Member::new); return null; }, callback); }
    public Subscription leave(String id, Callback<Void> callback) { return api.request("POST", path(id) + "/leave", Json.object(), null, callback); }
    private String path(String id) { return "/groups/" + InputRules.id(id); }
}
