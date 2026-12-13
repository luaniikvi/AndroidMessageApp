package com.example.androidmessageapp.feature.calls.model;

import org.json.JSONException;
import org.json.JSONObject;
import java.time.Duration;
import java.time.Instant;
import com.example.androidmessageapp.feature.n4.data.Json;

public final class Call {
    public final String id, conversationId, callerId, calleeId, mode, state, createdAt;
    public final String answeredAt, connectedAt, endedAt, expiresAt, endReason, endedBy, contentKey;
    public final long version;
    public final boolean canControl;
    public Call(JSONObject o) throws JSONException {
        id = Json.id(o, "id"); conversationId = Json.id(o, "conversationId");
        callerId = Json.id(o, "callerId"); calleeId = Json.id(o, "calleeId");
        mode = Json.oneOf(o, "mode", "AUDIO", "VIDEO"); state = Json.oneOf(o, "state", "RINGING", "CONNECTING", "ACTIVE", "ENDED");
        version = Json.number(o, "version", 1); canControl = Json.bool(o, "canControl");
        createdAt = Json.time(o, "createdAt", false); answeredAt = Json.time(o, "answeredAt", true);
        connectedAt = Json.time(o, "connectedAt", true); endedAt = Json.time(o, "endedAt", true);
        expiresAt = Json.time(o, "expiresAt", true); endedBy = Json.nullableId(o, "endedBy"); endReason = Json.nullable(o, "endReason");
        if (endReason != null) Json.oneOf(o, "endReason", "DECLINED", "MISSED", "CANCELLED", "HANGUP", "CONNECTION_FAILED", "DISCONNECTED", "SESSION_REVOKED", "ACCESS_REVOKED", "PERMISSION_DENIED");
        if (("ACTIVE".equals(state) && connectedAt == null) || ("ENDED".equals(state) && (endedAt == null || endReason == null))) throw new JSONException("call timestamps");
        if (("RINGING".equals(state) || "CONNECTING".equals(state)) && expiresAt == null) throw new JSONException("call deadline");
        contentKey = o.toString();
    }
    public boolean ended() { return "ENDED".equals(state); }
    public boolean expired(Instant now) { return expiresAt != null && !now.isBefore(Instant.parse(expiresAt)); }
    /** A lost terminal event must never leave a local ringback playing indefinitely. */
    public long ringbackMillis(String actorId, Instant now) {
        if (!canControl || !"RINGING".equals(state) || !callerId.equals(actorId)) return 0;
        Duration remaining = Duration.between(now, Instant.parse(expiresAt));
        if (remaining.isNegative()) return 0;
        return remaining.getSeconds() >= 45 ? 45_000 : remaining.toMillis();
    }
    public long durationSeconds(Instant now) {
        if (connectedAt == null) return 0;
        return Math.max(0, Duration.between(Instant.parse(connectedAt), endedAt == null ? now : Instant.parse(endedAt)).getSeconds());
    }
    public boolean supersedes(Call old) {
        if (old == null) return true;
        if (!id.equals(old.id) || !conversationId.equals(old.conversationId)
                || !callerId.equals(old.callerId) || !calleeId.equals(old.calleeId)
                || !mode.equals(old.mode) || version <= old.version || old.ended()) return false;
        return rank(state) >= rank(old.state);
    }
    private static int rank(String state) { return "RINGING".equals(state) ? 0 : "CONNECTING".equals(state) ? 1 : "ACTIVE".equals(state) ? 2 : 3; }
}
