package com.example.androidmessageapp.social;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import com.example.androidmessageapp.data.social.model.*;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.calls.core.SignalRules;
import com.example.androidmessageapp.feature.calls.core.NegotiationWindow;
import com.example.androidmessageapp.data.social.Json;
import java.time.Instant;

public class ModelConsumerContractTest {
    @Test public void onlyTheControllingCallerHearsRingbackUntilAnswerOrExpiry() throws Exception {
        JSONObject fixtures = Fixtures.load();
        JSONObject raw = fixtures.getJSONArray("callStates").getJSONObject(0);
        Instant now = Instant.parse("2026-12-13T10:00:00Z");
        raw.put("canControl", true).put("expiresAt", now.plusSeconds(20).toString());
        for (String mode : new String[]{"AUDIO", "VIDEO"}) {
            Call call = new Call(raw.put("mode", mode));
            assertEquals(20_000, call.ringbackMillis(call.callerId, now));
            assertEquals(0, call.ringbackMillis(call.calleeId, now));
            assertEquals(0, call.ringbackMillis(call.callerId, now.plusSeconds(20)));
            assertEquals(45_000, call.ringbackMillis(call.callerId, now.minusSeconds(90)));
        }
        Call otherSession = new Call(raw.put("canControl", false));
        assertEquals(0, otherSession.ringbackMillis(otherSession.callerId, now));
        for (int i = 1; i < fixtures.getJSONArray("callStates").length(); i++) {
            Call later = new Call(fixtures.getJSONArray("callStates").getJSONObject(i));
            assertEquals(0, later.ringbackMillis(later.callerId, now));
        }
    }
    @Test public void higherVersionCannotReplaceImmutableCallParticipantsOrMode() throws Exception {
        JSONObject raw = Fixtures.load().getJSONArray("callStates").getJSONObject(1); Call current = new Call(raw);
        for (String field : new String[]{"conversationId", "callerId", "calleeId"}) {
            assertFalse(new Call(new JSONObject(raw.toString()).put("version", current.version + 1).put(field, Fixtures.id(999))).supersedes(current));
        }
        assertFalse(new Call(new JSONObject(raw.toString()).put("version", current.version + 1).put("mode", current.mode.equals("AUDIO") ? "VIDEO" : "AUDIO")).supersedes(current));
    }
    @Test public void pollCannotMoveToDifferentConversationOrCreatorAtHigherVersion() throws Exception {
        JSONObject raw = Fixtures.load().getJSONArray("polls").getJSONObject(0); Poll current = new Poll(raw);
        for (String field : new String[]{"conversationId", "creatorId"})
            assertFalse(new Poll(new JSONObject(raw.toString()).put("version", current.version + 1).put(field, Fixtures.id(999))).supersedes(current, 1));
    }
    @Test public void readsEveryDomainFixtureWithoutLocalRoomAssumptions() throws Exception {
        JSONObject f = Fixtures.load(); for (int i = 0; i < f.getJSONArray("conversations").length(); i++) new Conversation(f.getJSONArray("conversations").getJSONObject(i));
        for (int i = 0; i < f.getJSONArray("polls").length(); i++) new Poll(f.getJSONArray("polls").getJSONObject(i));
        for (int i = 0; i < f.getJSONArray("callStates").length(); i++) new Call(f.getJSONArray("callStates").getJSONObject(i));
        JSONObject groups = f.getJSONObject("members"); for (java.util.Iterator<String> keys = groups.keys(); keys.hasNext();) { JSONArray members = groups.getJSONArray(keys.next()); for (int i = 0; i < members.length(); i++) new Member(members.getJSONObject(i)); }
    }
    @Test public void requiredNullableFieldCannotBeAbsent() throws Exception { JSONObject c = Fixtures.load().getJSONArray("conversations").getJSONObject(0); c.remove("avatarAttachmentId"); assertThrows(JSONException.class, () -> new Conversation(c)); }
    @Test public void cursorIsOpaqueAndOrderingAndUnreadArePreserved() throws Exception {
        JSONArray rows = Fixtures.load().getJSONArray("conversations"); Page<Conversation> page = new Page<>(Json.object("items", rows, "nextCursor", "opaque/+== cursor"), Conversation::new);
        assertEquals(Fixtures.id(100), page.items.get(0).id); assertEquals(5, page.items.get(0).summary.unreadCount); assertEquals("opaque/+== cursor", page.nextCursor);
        assertThrows(UnsupportedOperationException.class, () -> page.items.clear());
    }
    @Test public void numberAndBooleanTypesAreNotCoerced() throws Exception { JSONObject c = Fixtures.load().getJSONArray("conversations").getJSONObject(0); c.getJSONObject("summary").put("unreadCount", "5"); assertThrows(JSONException.class, () -> new Conversation(c)); assertThrows(JSONException.class, () -> Json.bool(Json.object("pinned", "true"), "pinned")); }
    @Test public void groupRoleMatrixDoesNotGrantAdminOwnerPowers() throws Exception {
        JSONArray rows = Fixtures.load().getJSONObject("members").getJSONArray(Fixtures.id(100)); Member owner = new Member(rows.getJSONObject(0)), admin = new Member(rows.getJSONObject(1)), member = new Member(rows.getJSONObject(2));
        assertFalse(Roles.remove("ADMIN", Fixtures.id(1), admin)); assertTrue(Roles.remove("ADMIN", Fixtures.id(2), member)); assertTrue(Roles.remove("OWNER", Fixtures.id(1), admin)); assertFalse(Roles.remove("OWNER", Fixtures.id(1), owner)); assertFalse(Roles.manage("MEMBER")); assertTrue(Roles.closePoll("MEMBER", Fixtures.id(1), Fixtures.id(1)));
    }
    @Test public void terminalCallCannotResurrectOrMoveBackwards() throws Exception {
        JSONObject f = Fixtures.load(); Call ended = new Call(f.getJSONArray("calls").getJSONObject(1)); JSONObject active = new JSONObject(f.getJSONArray("callStates").getJSONObject(2).toString()); active.put("id", ended.id).put("version", ended.version + 1);
        assertFalse(new Call(active).supersedes(ended)); JSONObject stale = new JSONObject(ended.contentKey).put("version", ended.version - 1); assertFalse(new Call(stale).supersedes(ended)); assertFalse(ended.supersedes(ended));
    }
    @Test public void durationStartsAtConnectedAtOnly() throws Exception {
        JSONObject f = Fixtures.load(); Call ringing = new Call(f.getJSONArray("callStates").getJSONObject(0)); Call connecting = new Call(f.getJSONArray("callStates").getJSONObject(1)); Call ended = new Call(f.getJSONArray("calls").getJSONObject(1));
        assertEquals(0, ringing.durationSeconds(Instant.parse("2026-12-07T10:00:00Z"))); assertEquals(0, connecting.durationSeconds(Instant.now())); assertEquals(120, ended.durationSeconds(Instant.now()));
    }
    @Test public void zeroVotesHasZeroProgress() throws Exception { JSONObject p = Fixtures.load().getJSONArray("polls").getJSONObject(0); p.put("totalVoters", 0); for (int i = 0; i < p.getJSONArray("options").length(); i++) p.getJSONArray("options").getJSONObject(i).put("voteCount", 0); Poll poll = new Poll(p); assertEquals(0, poll.percent(poll.options.get(0))); }
    @Test public void signalUnionAndUtf8LimitsAreEnforced() throws Exception {
        JSONObject offer = Json.object("callId", Fixtures.id(300), "signalId", Fixtures.id(400), "negotiationId", Fixtures.id(500), "type", "OFFER", "sdp", "v=0\r\n"); SignalRules.validate(offer);
        offer.put("sdp", "😀".repeat(16385)); assertThrows(JSONException.class, () -> SignalRules.validate(offer)); offer.put("sdp", "v=0").put("candidate", Json.object()); assertThrows(JSONException.class, () -> SignalRules.validate(offer));
        JSONObject ice = Json.object("callId", Fixtures.id(300), "signalId", Fixtures.id(401), "negotiationId", Fixtures.id(500), "type", "ICE", "candidate", Json.object("candidate", "a".repeat(4097), "sdpMid", null, "sdpMLineIndex", null)); assertThrows(JSONException.class, () -> SignalRules.validate(ice));
    }
    @Test public void pollInvalidationAndOldResponsesCannotOverwriteNewVersion() throws Exception {
        JSONObject raw = Fixtures.load().getJSONArray("polls").getJSONObject(0); Poll current = new Poll(raw);
        Poll stale = new Poll(new JSONObject(raw.toString()).put("version", 2)); assertFalse(stale.supersedes(current, 1));
        Poll next = new Poll(new JSONObject(raw.toString()).put("version", 4)); assertTrue(next.supersedes(current, 4)); assertFalse(next.supersedes(current, 5));
        Poll closed = new Poll(new JSONObject(raw.toString()).put("version", 5).put("closed", true)); assertFalse(new Poll(new JSONObject(raw.toString()).put("version", 6)).supersedes(closed, 1));
    }
    @Test public void oldNegotiationCannotBeRevivedByReorderedOffer() {
        NegotiationWindow window = new NegotiationWindow(); assertTrue(window.begin(Fixtures.id(1))); assertFalse(window.begin(Fixtures.id(1))); assertTrue(window.begin(Fixtures.id(2))); assertFalse(window.begin(Fixtures.id(1))); assertTrue(window.current(Fixtures.id(2)));
    }
    @Test public void endedCallKeepsOriginalReasonEvenWithLaterVersion() throws Exception {
        Call ended = new Call(Fixtures.load().getJSONArray("calls").getJSONObject(1));
        assertFalse(new Call(new JSONObject(ended.contentKey).put("version", ended.version + 1).put("endReason", "MISSED")).supersedes(ended));
    }
    @Test public void privatePresenceDoesNotLeakLastSeen() throws Exception {
        Activity unknown = new Activity(Json.object("userId", Fixtures.id(2), "state", "UNKNOWN", "lastSeenAt", null)); assertNull(unknown.lastSeenAt);
        assertThrows(JSONException.class, () -> new Activity(Json.object("userId", Fixtures.id(2), "state", "UNKNOWN", "lastSeenAt", "2026-12-07T08:30:00Z")));
    }
    @Test public void expiredOrNonIceConfigurationIsRejectedBeforeMediaStartup() throws Exception {
        JSONObject config = Json.object("iceServers", new JSONArray().put(Json.object("urls", new JSONArray().put("turns:relay.example.test:443"), "username", "test-user", "credential", "test-only")), "expiresAt", "2026-12-08T01:00:00Z");
        new com.example.androidmessageapp.feature.calls.model.IceConfiguration(config, Instant.parse("2026-12-08T00:59:59Z"));
        assertThrows(JSONException.class, () -> new com.example.androidmessageapp.feature.calls.model.IceConfiguration(config, Instant.parse("2026-12-08T01:00:00Z")));
        config.getJSONArray("iceServers").getJSONObject(0).put("urls", new JSONArray().put("https://invalid.example.test"));
        assertThrows(JSONException.class, () -> new com.example.androidmessageapp.feature.calls.model.IceConfiguration(config, Instant.parse("2026-12-08T00:00:00Z")));
    }
}
