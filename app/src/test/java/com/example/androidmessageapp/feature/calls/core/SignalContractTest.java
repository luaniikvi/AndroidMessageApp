package com.example.androidmessageapp.feature.calls.core;

import static org.junit.Assert.*;
import static com.example.androidmessageapp.data.social.Json.object;
import java.util.*;
import java.time.Instant;
import org.json.*;
import org.junit.Test;

public class SignalContractTest {
    private static String id(int n) { return new UUID(0, n).toString(); }
    private static JSONObject signal(String type) {
        return object("callId", id(1), "negotiationId", id(2), "signalId", id(3), "type", type);
    }
    private static JSONObject ice(Object index, String value) throws JSONException {
        return signal("ICE").put("candidate", object("candidate", value, "sdpMid", null, "sdpMLineIndex", index));
    }
    @Test public void offerAndAnswerLimitUsesUtf8Bytes() throws Exception {
        for (String type : List.of("OFFER", "ANSWER")) {
            String limit = "😀".repeat(16384);
            SignalRules.validate(signal(type).put("sdp", limit));
            for (Object invalid : List.of("", limit + "a", 123, JSONObject.NULL))
                assertThrows(JSONException.class, () -> SignalRules.validate(signal(type).put("sdp", invalid)));
        }
    }
    @Test public void candidateLimitUsesUtf8Bytes() throws Exception {
        String limit = "é".repeat(2048);
        SignalRules.validate(ice(null, limit));
        assertThrows(JSONException.class, () -> SignalRules.validate(ice(0, limit + "x")));
    }
    @Test public void iceIndexMayBeNullButCannotOverflowOrBeFractional() throws Exception {
        for (Object ok : new Object[]{null, 0, Integer.MAX_VALUE}) SignalRules.validate(ice(ok, "candidate"));
        for (Object bad : List.of(-1, 0.5, "1", false, 2147483648L))
            assertThrows(JSONException.class, () -> SignalRules.validate(ice(bad, "candidate")));
    }
    @Test public void mixedIceAndSdpAreRejected() {
        assertThrows(JSONException.class, () -> SignalRules.validate(ice(1, "c").put("sdp", "x")));
        for (String type : List.of("OFFER", "ANSWER"))
            assertThrows(JSONException.class, () -> SignalRules.validate(ice(1, "c").put("type", type).put("sdp", "x")));
    }
    @Test public void missingAndMalformedIdentifiersFailBeforeDelivery() throws Exception {
        for (String key : List.of("callId", "signalId", "negotiationId", "type")) {
            JSONObject broken = ice(0, "c");
            broken.remove(key);
            assertThrows(JSONException.class, () -> SignalRules.validate(broken));
            assertThrows(JSONException.class, () -> SignalRules.validate(broken.put(key, "invalid")));
        }
    }
    @Test public void replayCannotRetireCurrentNegotiation() {
        NegotiationWindow window = new NegotiationWindow();
        for (int i = 1; i <= 34; i++) assertTrue(window.begin(id(i)));
        assertFalse(window.retired(id(1)));
        for (int i = 2; i <= 34; i++) assertFalse(window.begin(id(i)));
        assertThrows(IllegalArgumentException.class, () -> window.begin("bad"));
        assertTrue(window.current(id(34)));
        window.clear();
        assertFalse(window.current(id(34)));
        assertTrue(window.begin(id(2)));
    }
}
