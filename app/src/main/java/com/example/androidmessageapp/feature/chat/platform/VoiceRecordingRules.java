package com.example.androidmessageapp.feature.chat.platform;

import java.util.Locale;

/** Pure limits and naming rules for one AAC_ADTS voice message. */
public final class VoiceRecordingRules {
    public static final String MIME = "audio/aac";
    public static final String EXTENSION = ".aac";
    public static final int MAX_DURATION_MS = 60_000;
    public static final long MAX_BYTES = 10L * 1024 * 1024;
    public static final int TICK_MS = 250;

    private VoiceRecordingRules() { }

    public static boolean isRecordingTooLong(long elapsedMs) {
        return elapsedMs >= MAX_DURATION_MS;
    }

    public static boolean isRecordingTooLarge(long bytes) {
        return bytes > MAX_BYTES;
    }

    public static boolean isValidRecordingSize(long bytes) {
        return bytes > 0 && bytes <= MAX_BYTES;
    }

    public static String fileName(String id) {
        if (id == null || id.isEmpty() || id.length() > 60 || id.contains("/")
                || id.contains("\\") || id.contains(".") || id.indexOf('\u0000') >= 0) {
            throw new IllegalArgumentException("Invalid recording id");
        }
        return "voice-" + id + EXTENSION;
    }

    public static String formatElapsed(long elapsedMs) {
        long seconds = Math.max(0, elapsedMs) / 1000;
        return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }
}