package com.example.androidmessageapp.feature.n4.model;

import org.json.*;
import com.example.androidmessageapp.feature.n4.data.Json;

public final class Activity {
    public final String userId, state, lastSeenAt;
    public Activity(JSONObject value) throws JSONException {
        userId = Json.id(value, "userId"); state = Json.oneOf(value, "state", "ONLINE", "OFFLINE", "UNKNOWN"); lastSeenAt = Json.time(value, "lastSeenAt", true);
        if (state.equals("UNKNOWN") && lastSeenAt != null) throw new JSONException("private activity");
    }
}
