package com.example.androidmessageapp.data.social.model;

import org.json.JSONException;
import org.json.JSONObject;
import com.example.androidmessageapp.data.social.Json;

public final class UserPublic {
    public final String id, displayName, avatarAttachmentId, bio;
    public final boolean blocked;
    public UserPublic(JSONObject o) throws JSONException {
        blocked = o.optBoolean("blocked", false);
        id = Json.id(o, "id"); displayName = Json.text(o, "displayName");
        avatarAttachmentId = Json.nullableId(o, "avatarAttachmentId"); bio = Json.nullable(o, "bio");
    }
}
