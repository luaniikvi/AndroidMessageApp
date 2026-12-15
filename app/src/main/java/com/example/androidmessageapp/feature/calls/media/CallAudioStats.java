package com.example.androidmessageapp.feature.calls.media;

import java.util.Map;
import org.webrtc.RTCStats;
import org.webrtc.RTCStatsReport;

/** Debug-only counters. Never include raw reports, audio samples, peer IDs or network addresses. */
final class CallAudioStats {
    private CallAudioStats() { }

    static String summary(RTCStatsReport report) {
        long sent = -1, received = -1;
        double mic = -1, remote = -1, playout = -1;
        if (report != null && report.getStatsMap() != null) {
            for (RTCStats stat : report.getStatsMap().values()) {
                Map<String, Object> fields = stat.getMembers();
                if (!"audio".equals(fields.get("kind"))) continue;
                switch (stat.getType()) {
                    case "media-source":
                        mic = Math.max(mic, number(fields, "totalAudioEnergy").doubleValue());
                        break;
                    case "outbound-rtp":
                        sent = Math.max(sent, number(fields, "packetsSent").longValue());
                        break;
                    case "inbound-rtp":
                        received = Math.max(received, number(fields, "packetsReceived").longValue());
                        remote = Math.max(remote, number(fields, "totalAudioEnergy").doubleValue());
                        break;
                    case "media-playout":
                        playout = Math.max(playout, number(fields, "totalSamplesDuration").doubleValue());
                        break;
                }
            }
        }
        return "micSignal=" + signal(mic) + " sent=" + sent + " received=" + received
                + " remoteSignal=" + signal(remote) + " playoutMs=" + (playout < 0 ? -1 : (long) (playout * 1000));
    }

    private static Number number(Map<String, Object> fields, String key) {
        Object value = fields.get(key);
        return value instanceof Number ? (Number) value : -1;
    }

    private static String signal(double energy) {
        return energy < 0 ? "unknown" : energy > 0 ? "yes" : "no";
    }
}
