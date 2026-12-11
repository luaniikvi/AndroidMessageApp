package com.example.androidmessageapp.feature.calls.media;

import java.util.Map;
import org.webrtc.PeerConnection;
import org.webrtc.RTCStats;
import org.webrtc.RTCStatsReport;

/** Debug-harness support only. Never expose raw candidates, addresses or credentials in logs or UI. */
public final class IceDiagnostics {
    private IceDiagnostics() { }

    /** Apply an explicit relay-only policy to an existing engine configuration. */
    public static void relayOnly(PeerConnection.RTCConfiguration configuration, boolean enabled) {
        if (configuration != null && enabled) configuration.iceTransportsType = PeerConnection.IceTransportsType.RELAY;
    }

    /** Extract the selected pair without candidate addresses, SDP or TURN credentials. */
    public static CandidatePair selectedCandidatePair(RTCStatsReport report) {
        if (report == null || report.getStatsMap() == null) return CandidatePair.unavailable();
        Map<String, RTCStats> stats = report.getStatsMap();
        RTCStats pair = selectedByTransport(stats);
        if (pair == null) pair = explicitlySelectedPair(stats);
        if (pair == null) return CandidatePair.unavailable();

        Map<String, Object> members = pair.getMembers();
        RTCStats local = stats.get(text(members, "localCandidateId"));
        RTCStats remote = stats.get(text(members, "remoteCandidateId"));
        String localType = candidateType(local), remoteType = candidateType(remote);
        return new CandidatePair(true, true, bool(members, "nominated"),
                "succeeded".equals(text(members, "state"))
                        && ("relay".equals(localType) || "relay".equals(remoteType)), localType, remoteType,
                candidateText(local, "protocol"), candidateText(remote, "protocol"),
                candidateText(local, "relayProtocol"), candidateText(remote, "relayProtocol"),
                text(members, "state"), number(members, "currentRoundTripTime"),
                integer(members, "bytesSent"), integer(members, "bytesReceived"));
    }

    private static RTCStats selectedByTransport(Map<String, RTCStats> stats) {
        for (RTCStats item : stats.values()) {
            if (!"transport".equals(item.getType())) continue;
            RTCStats pair = stats.get(text(item.getMembers(), "selectedCandidatePairId"));
            if (pair != null && "candidate-pair".equals(pair.getType())) return pair;
        }
        return null;
    }

    private static RTCStats explicitlySelectedPair(Map<String, RTCStats> stats) {
        for (RTCStats item : stats.values()) {
            if ("candidate-pair".equals(item.getType()) && bool(item.getMembers(), "selected")) return item;
        }
        return null;
    }

    private static String candidateType(RTCStats candidate) {
        return candidate == null ? null : candidateText(candidate, "candidateType");
    }

    private static String candidateText(RTCStats candidate, String key) {
        return candidate == null ? null : text(candidate.getMembers(), key);
    }

    private static String text(Map<String, Object> members, String key) {
        Object value = members == null ? null : members.get(key);
        return value instanceof String ? (String) value : null;
    }

    private static boolean bool(Map<String, Object> members, String key) {
        Object value = members == null ? null : members.get(key);
        return value instanceof Boolean ? (Boolean) value : "true".equals(value);
    }

    private static double number(Map<String, Object> members, String key) {
        Object value = members == null ? null : members.get(key);
        return value instanceof Number ? ((Number) value).doubleValue() : 0;
    }

    private static long integer(Map<String, Object> members, String key) {
        Object value = members == null ? null : members.get(key);
        return value instanceof Number ? ((Number) value).longValue() : 0;
    }

    /** Address-free evidence for one selected pair. Relay means at least one selected candidate used TURN. */
    public static final class CandidatePair {
        public final boolean available, selected, nominated, relayed;
        public final String localCandidateType, remoteCandidateType;
        public final String localProtocol, remoteProtocol, localRelayProtocol, remoteRelayProtocol;
        public final String state;
        public final double currentRoundTripTimeSeconds;
        public final long bytesSent, bytesReceived;

        private CandidatePair(boolean available, boolean selected, boolean nominated, boolean relayed,
                              String localCandidateType, String remoteCandidateType,
                              String localProtocol, String remoteProtocol,
                              String localRelayProtocol, String remoteRelayProtocol,
                              String state, double currentRoundTripTimeSeconds, long bytesSent, long bytesReceived) {
            this.available = available; this.selected = selected; this.nominated = nominated; this.relayed = relayed;
            this.localCandidateType = localCandidateType; this.remoteCandidateType = remoteCandidateType;
            this.localProtocol = localProtocol; this.remoteProtocol = remoteProtocol;
            this.localRelayProtocol = localRelayProtocol; this.remoteRelayProtocol = remoteRelayProtocol;
            this.state = state; this.currentRoundTripTimeSeconds = currentRoundTripTimeSeconds;
            this.bytesSent = bytesSent; this.bytesReceived = bytesReceived;
        }

        static CandidatePair unavailable() {
            return new CandidatePair(false, false, false, false, null, null, null, null, null, null, null, 0, 0, 0);
        }
    }
}
