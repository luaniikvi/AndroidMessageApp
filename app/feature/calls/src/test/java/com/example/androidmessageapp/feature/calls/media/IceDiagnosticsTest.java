package com.example.androidmessageapp.feature.calls.media;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;
import org.webrtc.PeerConnection;
import org.webrtc.RTCStats;
import org.webrtc.RTCStatsReport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class IceDiagnosticsTest {
    @Test public void relayOnlyChangesOnlyDiagnosticConfiguration() {
        PeerConnection.RTCConfiguration rtc = new PeerConnection.RTCConfiguration(Collections.emptyList());
        rtc.iceTransportsType = PeerConnection.IceTransportsType.NOHOST;
        IceDiagnostics.relayOnly(rtc, false);
        assertEquals(PeerConnection.IceTransportsType.NOHOST, rtc.iceTransportsType);
        IceDiagnostics.relayOnly(rtc, true);
        assertEquals(PeerConnection.IceTransportsType.RELAY, rtc.iceTransportsType);
    }

    @Test public void transportSelectedPairReportsRelayWithoutAddresses() {
        Map<String, RTCStats> stats = new LinkedHashMap<>();
        stats.put("transport", stat("transport", "transport", map("selectedCandidatePairId", "pair")));
        stats.put("pair", stat("candidate-pair", "pair", map(
                "localCandidateId", "local", "remoteCandidateId", "remote", "state", "succeeded",
                "currentRoundTripTime", 0.042, "bytesSent", 1200L, "bytesReceived", 3400L)));
        stats.put("local", stat("local-candidate", "local", map(
                "candidateType", "relay", "protocol", "udp", "relayProtocol", "udp")));
        stats.put("remote", stat("remote-candidate", "remote", map(
                "candidateType", "relay", "protocol", "udp")));

        IceDiagnostics.CandidatePair pair = IceDiagnostics.selectedCandidatePair(new RTCStatsReport(0, stats));
        assertTrue(pair.available);
        assertTrue(pair.selected);
        assertTrue(pair.relayed);
        assertEquals("relay", pair.localCandidateType);
        assertEquals("relay", pair.remoteCandidateType);
        assertEquals("udp", pair.localRelayProtocol);
        assertEquals("succeeded", pair.state);
        assertEquals(0.042, pair.currentRoundTripTimeSeconds, 0.0001);
        assertEquals(1200L, pair.bytesSent);
        assertEquals(3400L, pair.bytesReceived);
    }

    @Test public void nominatedSucceededPairAloneDoesNotProveSelection() {
        Map<String, RTCStats> stats = new LinkedHashMap<>();
        stats.put("pair", stat("candidate-pair", "pair", map(
                "localCandidateId", "local", "remoteCandidateId", "remote",
                "state", "succeeded", "nominated", true)));
        stats.put("local", stat("local-candidate", "local", map("candidateType", "host")));
        stats.put("remote", stat("remote-candidate", "remote", map("candidateType", "relay")));

        IceDiagnostics.CandidatePair pair = IceDiagnostics.selectedCandidatePair(new RTCStatsReport(0, stats));
        assertFalse(pair.available);
        assertFalse(pair.relayed);
    }

    @Test public void explicitlySelectedLegacyPairIsSupported() {
        Map<String, RTCStats> stats = new LinkedHashMap<>();
        stats.put("pair", stat("candidate-pair", "pair", map(
                "localCandidateId", "local", "state", "succeeded", "selected", true)));
        stats.put("local", stat("local-candidate", "local", map("candidateType", "relay")));
        IceDiagnostics.CandidatePair pair = IceDiagnostics.selectedCandidatePair(new RTCStatsReport(0, stats));
        assertTrue(pair.selected);
        assertTrue(pair.relayed);
    }

    @Test public void selectedPairStillCheckingDoesNotProveRelayTraffic() {
        Map<String, RTCStats> stats = new LinkedHashMap<>();
        stats.put("pair", stat("candidate-pair", "pair", map(
                "localCandidateId", "local", "state", "in-progress", "selected", true)));
        stats.put("local", stat("local-candidate", "local", map("candidateType", "relay")));
        IceDiagnostics.CandidatePair pair = IceDiagnostics.selectedCandidatePair(new RTCStatsReport(0, stats));
        assertTrue(pair.available);
        assertFalse(pair.relayed);
    }

    @Test public void noPairIsReportedAsUnavailable() {
        IceDiagnostics.CandidatePair pair = IceDiagnostics.selectedCandidatePair(null);
        assertFalse(pair.available);
        assertFalse(pair.relayed);
        assertEquals(null, pair.localCandidateType);
    }

    private static RTCStats stat(String type, String id, Map<String, Object> members) {
        return new RTCStats(0, type, id, members);
    }

    private static Map<String, Object> map(Object... values) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int index = 0; index < values.length; index += 2) {
            result.put((String) values[index], values[index + 1]);
        }
        return result;
    }
}
