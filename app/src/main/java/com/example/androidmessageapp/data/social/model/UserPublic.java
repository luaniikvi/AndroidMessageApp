package com.example.androidmessageapp.data.social.model;

import org.json.JSONException;
import org.json.JSONObject;
import com.example.androidmessageapp.data.social.Json;

public final class UserPublic {
    public final String id, displayName, avatarAttachmentId, bio, relationship;
    public final boolean blocked, profileVisible;
    public UserPublic(JSONObject o) throws JSONException {
        blocked = o.optBoolean("blocked", false);
        id = Json.id(o, "id"); displayName = Json.text(o, "displayName");
        // Older conversation/profile payloads omit relationship. Treat that as
        // unknown so existing model consumers remain compatible.
        relationship = o.has("relationship") && !o.isNull("relationship") ? o.optString("relationship", null) : null;
        profileVisible = !blocked && o.optBoolean("profileVisible", true);
        avatarAttachmentId = profileVisible ? Json.nullableId(o, "avatarAttachmentId") : null;
        bio = profileVisible ? Json.nullable(o, "bio") : null;
    }
}
