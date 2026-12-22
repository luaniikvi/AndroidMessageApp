package com.example.androidmessageapp.feature.calls.media;

import org.webrtc.RTCStats;
import org.webrtc.RTCStatsReport;
import java.util.Map;

/** Prefer intelligible audio. Downgrade promptly, recover only on sustained headroom. */
final class VideoQuality {
    enum Level {
        LOW(320, 240, 15), NORMAL(640, 480, 24), HD(1280, 720, 30);
        final int width, height, fps;
        Level(int w, int h, int f) { width = w; height = h; fps = f; }
    }
    Level level = Level.NORMAL;
    private int good, bad;

    Level sample(double bps, double rtt, double loss) {
        boolean poor = loss >= .08 || rtt >= .45 || (bps >= 0 && bps < (level == Level.HD ? 1050000 : 420000));
        boolean strong = bps >= (level == Level.LOW ? 650000 : 1650000)
                && rtt >= 0 && rtt < .24 && loss < .03;
        bad = poor ? bad + 1 : 0;
        good = strong ? good + 1 : 0;
        if (bad >= 2 || loss >= .18) {
            level = level == Level.HD && loss < .18 ? Level.NORMAL : Level.LOW;
            bad = 0;
        } else if (good >= 4) {
            level = level == Level.LOW ? Level.NORMAL : Level.HD;
            good = 0;
        }
        return level;
    }

    Level read(RTCStatsReport report) {
        double loss = -1, bps = -1, rtt = -1;
        for (RTCStats stat : report.getStatsMap().values()) {
            Map<String,Object> m = stat.getMembers();
            if ("remote-inbound-rtp".equals(stat.getType()) && "video".equals(m.get("kind")))
                loss = Math.max(loss, number(m.get("fractionLost")));
            if ("transport".equals(stat.getType()) && m.get("selectedCandidatePairId") instanceof String) {
                RTCStats pair = report.getStatsMap().get(m.get("selectedCandidatePairId"));
                if (pair == null) continue;
                bps = number(pair.getMembers().get("availableOutgoingBitrate"));
                rtt = number(pair.getMembers().get("currentRoundTripTime"));
            }
        }
        return sample(bps, rtt, loss);
    }
    private static double number(Object n) { return n instanceof Number ? ((Number)n).doubleValue() : -1; }
}
