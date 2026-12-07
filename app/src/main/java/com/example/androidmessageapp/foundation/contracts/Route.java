package com.example.androidmessageapp.foundation.contracts;

import java.util.UUID;

public final class Route {
    public enum Name { Conversations, GroupDetails, CreatePoll, PollDetails, PickConversation,
        StartCall, Call, CallHistory, Chat }
    public final Name name;
    public final String id;
    public final String mode;
    public Route(Name name, String id, String mode) {
        if (name != Name.Conversations && !(name == Name.CallHistory && id == null)) {
            if (!UUID.fromString(id).toString().equalsIgnoreCase(id)) throw new IllegalArgumentException("id");
        }
        if (name == Name.StartCall && !"AUDIO".equals(mode) && !"VIDEO".equals(mode)) {
            throw new IllegalArgumentException("mode");
        }
        this.name = name; this.id = id; this.mode = mode;
    }
    public static Route of(Name name, String id) { return new Route(name, id, null); }
}
