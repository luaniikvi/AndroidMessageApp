package com.example.androidmessageapp.feature.chat.platform;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Compact preview for the existing attachment transport. Legacy AAC names have no preview. */
public final class VoiceEnvelope {
    private static final int BARS = 24;
    private static final Pattern NAME = Pattern.compile(
            "voice-[a-f0-9-]{36}-([0-9]{1,5})-([a-f0-9]{24})[.]aac");
    private final int[] peaks = new int[VoiceRecordingRules.MAX_DURATION_MS / VoiceRecordingRules.TICK_MS + 1];
    private int count;

    public void add(int amplitude) {
        if (count < peaks.length) {
            peaks[count++] = Math.round(15f * (float) Math.sqrt(Math.min(32767, Math.max(0, amplitude)) / 32767f));
        }
    }

    public String bars(boolean live) {
        StringBuilder result = new StringBuilder(BARS);
        for (int i = 0; i < BARS; i++) {
            int peak = 0;
            if (live) {
                int index = count - BARS + i;
                if (index >= 0) peak = peaks[index];
            } else if (count > 0) {
                int start = i * count / BARS;
                int end = Math.max(start + 1, (i + 1) * count / BARS);
                for (int j = start; j < end; j++) peak = Math.max(peak, peaks[j]);
            }
            result.append(Character.forDigit(peak, 16));
        }
        return result.toString();
    }

    public String uploadName(String name, long elapsedMs) {
        return name.substring(0, name.length() - VoiceRecordingRules.EXTENSION.length())
                + "-" + elapsedMs + "-" + bars(false) + VoiceRecordingRules.EXTENSION;
    }

    public static String preview(String name) {
        Matcher match = NAME.matcher(name);
        return match.matches() ? match.group(2) : "";
    }

    public static int duration(String name) {
        Matcher match = NAME.matcher(name);
        return match.matches() ? Integer.parseInt(match.group(1)) : 0;
    }
}
