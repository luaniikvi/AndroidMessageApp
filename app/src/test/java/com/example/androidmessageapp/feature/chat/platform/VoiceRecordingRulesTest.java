package com.example.androidmessageapp.feature.chat.platform;

import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceRecordingRulesTest {
    @Test public void durationAndSizeLimitsAreExact() {
        assertFalse(VoiceRecordingRules.isRecordingTooLong(59_999));
        assertTrue(VoiceRecordingRules.isRecordingTooLong(60_000));
        assertFalse(VoiceRecordingRules.isRecordingTooLarge(10L * 1024 * 1024));
        assertTrue(VoiceRecordingRules.isRecordingTooLarge(10L * 1024 * 1024 + 1));
        assertFalse(VoiceRecordingRules.isValidRecordingSize(0));
        assertTrue(VoiceRecordingRules.isValidRecordingSize(1));
    }

    @Test public void fileNameCannotEscapePrivateStorage() {
        assertEquals("voice-abc123.aac", VoiceRecordingRules.fileName("abc123"));
        assertThrows(IllegalArgumentException.class, () -> VoiceRecordingRules.fileName("../x"));
        assertThrows(IllegalArgumentException.class, () -> VoiceRecordingRules.fileName("a/b"));
        assertThrows(IllegalArgumentException.class, () -> VoiceRecordingRules.fileName("a.b"));
        assertThrows(IllegalArgumentException.class, () -> VoiceRecordingRules.fileName(""));
    }

    @Test public void elapsedFormattingIsStable() {
        assertEquals("0:00", VoiceRecordingRules.formatElapsed(0));
        assertEquals("0:07", VoiceRecordingRules.formatElapsed(7_900));
        assertEquals("1:00", VoiceRecordingRules.formatElapsed(60_000));
    }
}