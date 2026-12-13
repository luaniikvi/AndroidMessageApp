package com.example.androidmessageapp.feature.identity.model;

import java.util.Objects;
import org.json.JSONException;
import org.json.JSONObject;

public final class Person {
    public final String id;
    public final String name;
    public final String bio;
    public final String avatar;
    public final String requestId;
    public final String direction;

    public Person(JSONObject object, String direction) throws JSONException {
        JSONObject user = direction == null ? object : object.getJSONObject(direction.equals("incoming") ? "from" : "to");
        this.id = Validation.id(user.getString("id"));
        this.name = Validation.text(user.getString("displayName"), 50, true);
        this.bio = user.isNull("bio") ? null : user.getString("bio");
        this.avatar = user.isNull("avatarAttachmentId") ? null : Validation.id(user.getString("avatarAttachmentId"));
        this.requestId = direction == null ? null : Validation.id(object.getString("id"));
        this.direction = direction;
    }

    public boolean equals(Object other) {
        if (!(other instanceof Person)) {
            return false;
        }
        Person p = (Person)other;
        return this.id.equals(p.id) && this.name.equals(p.name) && Objects.equals(this.bio, p.bio) && Objects.equals(this.requestId, p.requestId) && Objects.equals(this.avatar, p.avatar) && Objects.equals(this.direction, p.direction);
    }

    public int hashCode() {
        return this.id.hashCode();
    }
}

