package com.example.androidmessageapp.feature.chat.platform;

import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceEnvelopeTest {
    @Test public void shortClipPreservesPeaksAndDurationAcrossUpload() {
        VoiceEnvelope envelope = new VoiceEnvelope();
        envelope.add(0);
        envelope.add(32767);
        String name = envelope.uploadName(VoiceRecordingRules.fileName(UUID.randomUUID().toString()), 1320);
        assertEquals("000000000000ffffffffffff", VoiceEnvelope.preview(name));
        assertEquals(1320, VoiceEnvelope.duration(name));
        assertTrue(name.endsWith(".aac"));
        assertTrue(name.length() <= 255);
    }

    @Test public void recentSamplesScrollWhilePreviewIncludesWholeRecording() {
        VoiceEnvelope envelope = new VoiceEnvelope();
        envelope.add(32767);
        for (int i = 0; i < 749; i++) envelope.add(0);
        assertEquals("000000000000000000000000", envelope.bars(true));
        assertEquals("f00000000000000000000000", envelope.bars(false));
    }

    @Test public void ordinaryAudioAndMalformedMetadataRequirePlaybackForDuration() {
        for (String name : new String[] {"voice-old.aac", "sound.aac", "voice-a-9999999999999-0.aac"}) {
            assertEquals("", VoiceEnvelope.preview(name));
            assertEquals(0, VoiceEnvelope.duration(name));
        }
    }
}
