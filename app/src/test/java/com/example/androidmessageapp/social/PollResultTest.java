package com.example.androidmessageapp.social;

import com.example.androidmessageapp.data.social.model.Poll;
import static org.junit.Assert.*;
import static com.example.androidmessageapp.data.social.Json.object;
import java.util.*;
import java.time.Instant;
import org.json.*;
import org.junit.Test;

public class PollResultTest {
    private static String id(int n) { return new UUID(0, n).toString(); }
    private static JSONObject option(int n, long votes) {
        return object("id", id(n), "text", "Option " + n, "voteCount", votes);
    }
    private static JSONObject poll(long total, JSONArray options) {
        return object("id", id(1), "creatorId", id(2), "conversationId", id(3), "question", "Choose",
                "version", 1, "options", options, "closed", false, "totalVoters", total,
                "myOptionId", null, "createdAt", Instant.EPOCH.toString());
    }
    @Test public void zeroVotersReturnsZeroWithoutDivisionByZero() throws Exception {
        Poll result = new Poll(poll(0, new JSONArray().put(option(4, 0)).put(option(5, 0))));
        for (Poll.Option choice : result.options) assertEquals(0, result.percent(choice));
        assertThrows(UnsupportedOperationException.class, result.options::clear);
    }
    @Test public void roundsLargeVoteCountsWithoutIntegerOverflow() throws Exception {
        Poll result = new Poll(poll(6000000000L, new JSONArray().put(option(4, 2000000000L)).put(option(5, 4000000000L))));
        assertEquals(33, result.percent(result.options.get(0)));
        assertEquals(67, result.percent(result.options.get(1)));
    }
    @Test public void rejectsMissingOrDuplicatedChoiceIds() {
        JSONArray choices = new JSONArray().put(option(4, 1)).put(option(5, 0));
        assertThrows(JSONException.class, () -> new Poll(poll(1, choices).put("myOptionId", id(99))));
        choices.put(option(4, 0));
        assertThrows(JSONException.class, () -> new Poll(poll(1, choices)));
    }
    @Test public void rejectsNegativeAndExcessVotes() {
        for (long votes : new long[]{-1, 11}) {
            JSONArray choices = new JSONArray().put(option(4, votes)).put(option(5, 0));
            assertThrows(JSONException.class, () -> new Poll(poll(10, choices)));
        }
    }
    @Test public void optionCountBoundsApplyToResponsesToo() throws Exception {
        JSONArray choices = new JSONArray();
        for (int n = 0; n <= 11; n++) {
            JSONObject wire = poll(0, choices);
            if (n < 2 || n > 10) assertThrows(JSONException.class, () -> new Poll(wire));
            else assertEquals(n, new Poll(wire).options.size());
            choices.put(option(n + 10, 0));
        }
    }
}
