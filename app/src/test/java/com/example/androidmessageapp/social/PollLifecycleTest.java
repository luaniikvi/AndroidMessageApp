package com.example.androidmessageapp.social;

import com.example.androidmessageapp.data.social.model.Poll;
import static org.junit.Assert.*;
import static com.example.androidmessageapp.data.social.Json.object;
import java.util.*;
import java.time.Instant;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

@RunWith(Parameterized.class)
public class PollLifecycleTest {
    private static String id(int n) { return new UUID(0, n).toString(); }
    private static JSONObject poll(int version, boolean closed) {
        JSONArray choices = new JSONArray().put(object("id", id(4), "text", "A", "voteCount", 1))
                .put(object("id", id(5), "text", "B", "voteCount", 2));
        return object("id", id(1), "creatorId", id(2), "conversationId", id(3), "question", "Đi đâu?",
                "version", version, "options", choices, "closed", closed, "totalVoters", 3,
                "myOptionId", id(5), "createdAt", Instant.EPOCH.toString());
    }
    @Parameterized.Parameters(name="closed {0} -> {1}, version {2} vs 2, minimum {3}")
    public static List<Object[]> cases() {
        List<Object[]> cases = new ArrayList<>();
        for (boolean old : new boolean[]{true, false}) for (boolean closed : new boolean[]{true, false})
            for (int version : new int[]{1, 2, 3, 4}) for (int floor : new int[]{1, 4})
                cases.add(new Object[]{old, closed, version, floor});
        return cases;
    }
    @Parameterized.Parameter(0) public boolean wasClosed;
    @Parameterized.Parameter(1) public boolean closed;
    @Parameterized.Parameter(2) public int version;
    @Parameterized.Parameter(3) public int floor;
    @Test public void socketAndRefreshRespectWatermarkAndFinalClosure() throws Exception {
        Poll before = new Poll(poll(2, wasClosed));
        Poll next = new Poll(poll(version, closed));
        boolean accepted = version > 2 && version >= floor && !(wasClosed && !closed);
        assertEquals(accepted, next.supersedes(before, floor));
        assertEquals(version >= floor, next.supersedes(null, floor));
        for (String identity : List.of("creatorId", "conversationId", "id"))
            assertFalse(new Poll(poll(version, closed).put(identity, id(42))).supersedes(before, floor));
    }
}
