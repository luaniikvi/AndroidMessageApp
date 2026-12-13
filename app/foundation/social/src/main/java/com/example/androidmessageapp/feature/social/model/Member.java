package com.example.androidmessageapp.feature.social.model;

import org.json.JSONException;
import org.json.JSONObject;
import com.example.androidmessageapp.feature.social.data.Json;

public final class Member {
    public final UserPublic user;
    public final String role, joinedAt, contentKey;
    public Member(JSONObject o) throws JSONException {
        user = new UserPublic(o.getJSONObject("user")); role = Json.oneOf(o, "role", "OWNER", "ADMIN", "MEMBER");
        joinedAt = Json.time(o, "joinedAt", false); contentKey = o.toString();
    }
}
