package com.example.androidmessageapp.feature.calls.model;

import static org.junit.Assert.*;
import static com.example.androidmessageapp.data.social.Json.object;
import java.util.*;
import java.time.Instant;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

@RunWith(Parameterized.class)
public class CallTransitionTest {
    private static final String[] STATES = {"RINGING", "CONNECTING", "ACTIVE", "ENDED"};
    static final Instant START = Instant.parse("2026-01-01T23:59:55Z");
    @Parameterized.Parameters(name="{0} -> {1}, version {2} vs 2")
    public static List<Object[]> transitions() {
        List<Object[]> cases = new ArrayList<>();
        for (String from : STATES) for (String to : STATES) for (int version : new int[]{1, 2, 3})
            cases.add(new Object[]{from, to, version});
        return cases;
    }
    @Parameterized.Parameter(0) public String from;
    @Parameterized.Parameter(1) public String to;
    @Parameterized.Parameter(2) public int version;
    static String id(int n) { return new UUID(0, n).toString(); }
    static JSONObject payload(String state, int version) {
        boolean connected = state.equals("ACTIVE") || state.equals("ENDED");
        boolean ended = state.equals("ENDED");
        return object("id", id(1), "callerId", id(2), "calleeId", id(3), "conversationId", id(4),
                "mode", "AUDIO", "state", state, "canControl", !ended, "version", version,
                "createdAt", START.toString(), "answeredAt", state.equals("RINGING") ? null : START.toString(),
                "connectedAt", connected ? START.plusSeconds(2).toString() : null,
                "endedAt", ended ? START.plusSeconds(12).toString() : null,
                "endedBy", ended ? id(2) : null, "endReason", ended ? "HANGUP" : null,
                "expiresAt", connected ? null : START.plusSeconds(45).toString());
    }
    @Test public void lateEventsCannotRegressOrResurrectACall() throws Exception {
        Set<String> reachable;
        switch (from) {
            case "RINGING": reachable = Set.of(STATES); break;
            case "CONNECTING": reachable = Set.of("CONNECTING", "ACTIVE", "ENDED"); break;
            case "ACTIVE": reachable = Set.of("ACTIVE", "ENDED"); break;
            default: reachable = Collections.emptySet();
        }
        assertEquals(version == 3 && reachable.contains(to),
                new Call(payload(to, version)).supersedes(new Call(payload(from, 2))));
    }
}
