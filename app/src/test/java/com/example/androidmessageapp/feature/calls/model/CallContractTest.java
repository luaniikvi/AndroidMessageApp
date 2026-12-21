package com.example.androidmessageapp.feature.calls.model;

import static org.junit.Assert.*;
import static com.example.androidmessageapp.data.social.Json.object;
import java.util.*;
import java.time.Instant;
import org.json.*;
import org.junit.Test;
import static com.example.androidmessageapp.feature.calls.model.CallTransitionTest.*;

public class CallContractTest {
    @Test public void expiryIncludesExactDeadline() throws Exception {
        for (String state : new String[]{"RINGING", "CONNECTING"}) {
            Call call = new Call(payload(state, 1));
            Instant deadline = START.plusSeconds(45);
            assertFalse(call.expired(deadline.minusNanos(1)));
            assertTrue(call.expired(deadline));
            assertTrue(call.expired(deadline.plusSeconds(1)));
            assertEquals(0, call.durationSeconds(deadline));
        }
    }
    @Test public void durationHandlesClockSkewAndMidnight() throws Exception {
        Call active = new Call(payload("ACTIVE", 1));
        assertEquals(0, active.durationSeconds(START));
        assertEquals(9, active.durationSeconds(START.plusSeconds(12).minusNanos(1)));
        assertFalse(active.expired(START.plusSeconds(3600)));
        assertEquals(10, new Call(payload("ENDED", 3)).durationSeconds(START.plusSeconds(9999)));
    }
    @Test public void missedCallNeverAccumulatesDuration() throws Exception {
        Call missed = new Call(payload("ENDED", 2).put("connectedAt", JSONObject.NULL)
                .put("answeredAt", JSONObject.NULL).put("endReason", "MISSED"));
        assertEquals(0, missed.durationSeconds(START.plusSeconds(99)));
    }
    @Test public void newerVersionCannotChangeParticipantsOrMode() throws Exception {
        Call old = new Call(payload("RINGING", 1));
        for (String key : new String[]{"id", "callerId", "calleeId", "conversationId", "mode"}) {
            JSONObject change = payload("ACTIVE", 2).put(key, key.equals("mode") ? "VIDEO" : id(99));
            assertFalse(key, new Call(change).supersedes(old));
        }
    }
    @Test public void missingWireFieldsAreNotEquivalentToNull() {
        Iterator<String> keys = payload("RINGING", 1).keys();
        while (keys.hasNext()) {
            String key = keys.next();
            JSONObject broken = payload("RINGING", 1);
            broken.remove(key);
            assertThrows(key, JSONException.class, () -> new Call(broken));
        }
    }
    @Test public void rejectsInconsistentState() {
        for (String[] pair : new String[][]{{"RINGING","expiresAt"},{"CONNECTING","expiresAt"},
                {"ACTIVE","connectedAt"},{"ENDED","endedAt"},{"ENDED","endReason"}})
            assertThrows(JSONException.class, () -> new Call(payload(pair[0], 2).put(pair[1], JSONObject.NULL)));
    }
    @Test public void rejectsBadVersionAndControlFlag() {
        for (Object version : new Object[]{0, -1, 1.5, "1", true, 9007199254740992L})
            assertThrows(JSONException.class, () -> new Call(payload("ACTIVE", 2).put("version", version)));
        assertThrows(JSONException.class, () -> new Call(payload("ACTIVE", 2).put("canControl", "true")));
    }
}
