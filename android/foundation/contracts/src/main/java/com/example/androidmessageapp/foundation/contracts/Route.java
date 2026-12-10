package com.example.androidmessageapp.foundation.contracts;

import java.util.UUID;
import java.util.Objects;

public final class Route {
    public enum Name { Auth, Profile, People, Settings, Conversations, GroupDetails, CreatePoll, PollDetails, PickConversation,
        StartCall, Call, CallHistory, Chat }
    public final Name name;
    public final String id;
    public final String mode;
    public Route(Name name, String id, String mode) {
        Objects.requireNonNull(name, "name");
        boolean noId = name == Name.Auth || name == Name.People || name == Name.Settings || name == Name.Conversations;
        if (noId && id != null) throw new IllegalArgumentException("Unexpected id");
        if (!noId && !(name == Name.CallHistory && id == null)) {
            if (id == null) throw new IllegalArgumentException("id");
            if (!UUID.fromString(id).toString().equalsIgnoreCase(id)) throw new IllegalArgumentException("id");
        }
        if (name == Name.StartCall && !"AUDIO".equals(mode) && !"VIDEO".equals(mode)) {
            throw new IllegalArgumentException("mode");
        }
        if (name != Name.StartCall && mode != null) throw new IllegalArgumentException("Unexpected mode");
        this.name = name; this.id = id; this.mode = mode;
    }
    public static Route of(Name name, String id) { return new Route(name, id, null); }
}
