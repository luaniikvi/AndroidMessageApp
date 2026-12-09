package com.example.androidmessageapp.foundation.contracts;

import org.json.JSONException;
import org.json.JSONObject;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;

/** Immutable v1 envelope. Each consumer still validates the payload for its event type. */
public final class V1Event {
    public final String eventId;
    public final int version;
    public final String type;
    public final String occurredAt;
    public final String conversationId;
    private final String snapshot;

    private V1Event(JSONObject value) throws JSONException {
        eventId = id(value.get("eventId"));
        Object rawVersion = value.get("version");
        if (!(rawVersion instanceof Number) || ((Number) rawVersion).doubleValue() != 1d) {
            throw new IllegalArgumentException("Event version");
        }
        version = 1;
        Object rawType = value.get("type");
        if (!(rawType instanceof String) || !((String) rawType).matches("[A-Za-z][A-Za-z0-9]*(\\.[A-Za-z][A-Za-z0-9]*)+")) {
            throw new IllegalArgumentException("Event type");
        }
        type = (String) rawType;
        Object rawTime = value.get("occurredAt");
        if (!(rawTime instanceof String)) throw new IllegalArgumentException("Event time");
        occurredAt = (String) rawTime;
        try { Instant.parse(occurredAt); }
        catch (DateTimeParseException e) { throw new IllegalArgumentException("Event time"); }
        Object rawConversation = value.get("conversationId");
        conversationId = rawConversation == JSONObject.NULL ? null : id(rawConversation);
        if (!(value.get("data") instanceof JSONObject)) throw new IllegalArgumentException("Event data");
        snapshot = value.toString();
    }

    public static V1Event parse(JSONObject value) {
        if (value == null) throw new IllegalArgumentException("Event envelope");
        try { return new V1Event(new JSONObject(value.toString())); }
        catch (JSONException e) { throw new IllegalArgumentException("Event envelope"); }
    }

    public JSONObject toJson() {
        try { return new JSONObject(snapshot); }
        catch (JSONException impossible) { throw new IllegalStateException("Event snapshot", impossible); }
    }

    public JSONObject data() {
        try { return toJson().getJSONObject("data"); }
        catch (JSONException impossible) { throw new IllegalStateException("Event data", impossible); }
    }

    private static String id(Object value) {
        if (!(value instanceof String)) throw new IllegalArgumentException("Event id");
        String text = (String) value;
        if (!UUID.fromString(text).toString().equalsIgnoreCase(text)) throw new IllegalArgumentException("Event id");
        return text;
    }
}
