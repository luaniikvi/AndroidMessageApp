package com.example.androidmessageapp.feature.calls.model;

import com.example.androidmessageapp.feature.social.data.Json;
import org.json.*;
import java.time.Instant;
import java.util.*;

/** In-memory, short-lived configuration. Never serialize or log credentials. */
public final class IceConfiguration {
    public final List<Server> servers;
    public IceConfiguration(JSONObject value, Instant now) throws JSONException {
        if (!Instant.parse(Json.time(value, "expiresAt", false)).isAfter(now)) throw new JSONException("expired ICE config");
        List<Server> parsed = new ArrayList<>(); JSONArray array = value.getJSONArray("iceServers");
        for (int i = 0; i < array.length(); i++) parsed.add(new Server(array.getJSONObject(i)));
        if (parsed.isEmpty()) throw new JSONException("ICE servers"); servers = Collections.unmodifiableList(parsed);
    }
    public static final class Server {
        public final List<String> urls;
        public final String username, credential;
        Server(JSONObject value) throws JSONException {
            List<String> values = new ArrayList<>(); JSONArray array = value.getJSONArray("urls");
            for (int i = 0; i < array.length(); i++) {
                Object raw = array.get(i); if (!(raw instanceof String)) throw new JSONException("ICE URL"); String url = (String) raw;
                if (!(url.startsWith("stun:") || url.startsWith("stuns:") || url.startsWith("turn:") || url.startsWith("turns:"))) throw new JSONException("ICE scheme"); values.add(url);
            }
            if (values.isEmpty()) throw new JSONException("ICE URLs"); urls = Collections.unmodifiableList(values);
            username = value.has("username") ? Json.text(value, "username") : null;
            credential = value.has("credential") ? Json.text(value, "credential") : null;
        }
    }
}
