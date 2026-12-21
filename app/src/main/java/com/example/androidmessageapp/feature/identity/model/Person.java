package com.example.androidmessageapp.feature.identity.model;

import com.example.androidmessageapp.data.social.Json;
import java.util.Objects;
import org.json.JSONException;
import org.json.JSONObject;

public final class Person {
    public final String id;
    public final String name;
    public final String username;
    public final String relationship;
    public final String bio;
    public final String avatar;
    public final String requestId;
    public final String direction;

    public Person(String id, String name, String username, String bio, String avatar,
            String requestId, String direction, String relationship) {
        this.id = Validation.id(id);
        this.name = Validation.text(name, 50, true);
        this.username = username;
        this.bio = bio;
        this.avatar = avatar == null ? null : Validation.id(avatar);
        if (direction != null && requestId == null) throw new IllegalArgumentException("Missing request id");
        this.requestId = direction == null ? null : Validation.id(requestId);
        this.direction = direction;
        this.relationship = relationship;
    }

    public Person(JSONObject object, String direction) throws JSONException {
        JSONObject user = direction == null ? object : object.getJSONObject(direction.equals("incoming") ? "from" : "to");
        this.id = Json.id(user, "id");
        this.name = Validation.text(Json.text(user, "displayName"), 50, true);
        this.username = user.isNull("username") ? null : Json.text(user, "username");
        this.relationship = user.isNull("relationship") ? null : Json.oneOf(user, "relationship", "FRIENDS", "INCOMING", "OUTGOING");
        boolean visible = user.optBoolean("profileVisible", true) && !user.optBoolean("blocked");
        this.bio = !visible || user.isNull("bio") ? null : Json.text(user, "bio");
        this.avatar = !visible || user.isNull("avatarAttachmentId") ? null : Json.id(user, "avatarAttachmentId");
        this.requestId = direction == null ? null : Json.id(object, "id");
        this.direction = direction;
    }

    public JSONObject user() {
        return Json.object("id", id, "displayName", name, "username", username, "avatarAttachmentId", avatar, "bio", bio);
    }

    public boolean equals(Object other) {
        if (!(other instanceof Person)) {
            return false;
        }
        Person p = (Person)other;
        return this.id.equals(p.id) && this.name.equals(p.name) && Objects.equals(username, p.username)
                && Objects.equals(relationship, p.relationship) && Objects.equals(this.bio, p.bio)
                && Objects.equals(this.requestId, p.requestId) && Objects.equals(this.avatar, p.avatar)
                && Objects.equals(this.direction, p.direction);
    }

    public int hashCode() {
        return this.id.hashCode();
    }
}

