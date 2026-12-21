package com.example.androidmessageapp.data.social.model;

import org.json.JSONException;
import org.json.JSONObject;
import com.example.androidmessageapp.data.social.Json;

public final class UserPublic {
    public final String id, displayName, avatarAttachmentId, bio;
    public final boolean blocked, profileVisible;
    public UserPublic(JSONObject o) throws JSONException {
        blocked = o.optBoolean("blocked", false);
        id = Json.id(o, "id"); displayName = Json.text(o, "displayName");
        profileVisible = !blocked && o.optBoolean("profileVisible", true);
        avatarAttachmentId = profileVisible ? Json.nullableId(o, "avatarAttachmentId") : null;
        bio = profileVisible ? Json.nullable(o, "bio") : null;
    }
}
