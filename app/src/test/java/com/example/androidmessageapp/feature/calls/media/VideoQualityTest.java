package com.example.androidmessageapp.feature.calls.media;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.androidmessageapp.feature.calls.media.VideoQuality.Level.*;

public class VideoQualityTest {
    private final VideoQuality q = new VideoQuality();
    @Test public void ignoresTransientCongestion() {
        assertEquals(NORMAL, q.sample(100000, .6, .1));
        assertEquals(NORMAL, q.sample(-1, -1, -1));
        assertEquals(NORMAL, q.sample(100000, .6, .1));
        assertEquals(LOW, q.sample(100000, .6, .1));
    }
    @Test public void recoversOneStepAtATime() {
        assertEquals(LOW, q.sample(-1, -1, .2));
        for (int i = 0; i < 7; i++) assertEquals(i < 3 ? LOW : NORMAL, q.sample(2000000, .08, .01));
        assertEquals(HD, q.sample(2000000, .08, .01));
        q.sample(800000, .08, .01);
        assertEquals(NORMAL, q.sample(800000, .08, .01));
    }
}
