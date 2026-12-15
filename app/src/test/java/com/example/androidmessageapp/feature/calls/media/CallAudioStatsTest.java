package com.example.androidmessageapp.feature.calls.media;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;
import org.webrtc.RTCStats;
import org.webrtc.RTCStatsReport;
import static org.junit.Assert.assertEquals;

public class CallAudioStatsTest {
    private final Map<String, RTCStats> stats = new LinkedHashMap<>();

    private void add(String type, Object... pairs) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("kind", "audio");
        for (int i = 0; i < pairs.length; i += 2) fields.put((String) pairs[i], pairs[i + 1]);
        String id = "private-" + stats.size();
        stats.put(id, new RTCStats(0, type, id, fields));
    }

    @Test public void distinguishesSilentCaptureFromReceivedAudioAndIgnoresVideo() {
        add("media-source", "totalAudioEnergy", 0.0);
        add("outbound-rtp", "packetsSent", 110L);
        add("inbound-rtp", "packetsReceived", 93, "totalAudioEnergy", 0.01, "trackIdentifier", "private");
        add("media-playout", "totalSamplesDuration", 1.25);
        add("inbound-rtp", "kind", "video", "packetsReceived", 987);
        add("remote-inbound-rtp", "packetsReceived", 456);
        assertEquals("micSignal=no sent=110 received=93 remoteSignal=yes playoutMs=1250",
                CallAudioStats.summary(new RTCStatsReport(0, stats)));
    }

    @Test public void absentStatsAreDifferentFromZeroPacketsOrSilence() {
        add("media-source", "totalAudioEnergy", 0.4);
        add("inbound-rtp", "packetsReceived", 0);
        assertEquals("micSignal=yes sent=-1 received=0 remoteSignal=unknown playoutMs=-1",
                CallAudioStats.summary(new RTCStatsReport(0, stats)));
    }
}
