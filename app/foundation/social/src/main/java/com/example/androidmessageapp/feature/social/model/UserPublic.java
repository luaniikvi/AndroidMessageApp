package com.example.androidmessageapp.feature.social.model;

import org.json.JSONException;
import org.json.JSONObject;
import com.example.androidmessageapp.feature.social.data.Json;

public final class UserPublic {
    public final String id, displayName, avatarAttachmentId, bio;
    public UserPublic(JSONObject o) throws JSONException {
        id = Json.id(o, "id"); displayName = Json.text(o, "displayName");
        avatarAttachmentId = Json.nullableId(o, "avatarAttachmentId"); bio = Json.nullable(o, "bio");
    }
}
