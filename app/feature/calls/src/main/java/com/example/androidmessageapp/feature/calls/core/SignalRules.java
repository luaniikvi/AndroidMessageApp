package com.example.androidmessageapp.feature.calls.core;

import com.example.androidmessageapp.feature.social.data.Json;
import org.json.*;
import java.nio.charset.StandardCharsets;

public final class SignalRules {
    private SignalRules() { }
    public static void validate(JSONObject signal) throws JSONException {
        Json.id(signal, "callId"); Json.id(signal, "signalId"); Json.id(signal, "negotiationId");
        String type = Json.oneOf(signal, "type", "OFFER", "ANSWER", "ICE");
        if (type.equals("ICE")) {
            if (signal.has("sdp")) throw new JSONException("ICE sdp");
            JSONObject c = signal.getJSONObject("candidate");
            String value = Json.text(c, "candidate");
            if (value.getBytes(StandardCharsets.UTF_8).length > 4096) throw new JSONException("candidate size");
            Json.nullable(c, "sdpMid"); if (c.get("sdpMLineIndex") != JSONObject.NULL && Json.number(c, "sdpMLineIndex", 0) > Integer.MAX_VALUE) throw new JSONException("sdpMLineIndex");
        } else {
            if (signal.has("candidate")) throw new JSONException("SDP candidate");
            String sdp = Json.text(signal, "sdp");
            if (sdp.isEmpty() || sdp.getBytes(StandardCharsets.UTF_8).length > 65536) throw new JSONException("SDP size");
        }
    }
}
