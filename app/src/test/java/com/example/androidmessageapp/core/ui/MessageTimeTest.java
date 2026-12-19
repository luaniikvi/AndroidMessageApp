package com.example.androidmessageapp.core.ui;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.Test;
import static org.junit.Assert.*;

public class MessageTimeTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 19);

    @Test public void firstMessageAndFifteenMinuteGapStartGroups() {
        Instant start = Instant.parse("2026-12-19T01:32:00.500Z");
        assertTrue(MessageTime.startsGroup(null, start, ZONE));
        assertFalse(MessageTime.startsGroup(start, start.plusMillis(899999), ZONE));
        assertTrue(MessageTime.startsGroup(start, start.plusSeconds(900), ZONE));
    }

    @Test public void midnightUsesDeviceTimeAndSplitsEvenShortGaps() {
        Instant before = Instant.parse("2026-12-18T16:59:59Z");
        Instant after = before.plusSeconds(1);
        assertTrue(MessageTime.startsGroup(before, after, ZONE));
        assertFalse(MessageTime.startsGroup(before, after, ZoneId.of("UTC")));
        assertEquals("Hôm qua · 23:59", label(before));
        assertEquals("00:00", label(after));
    }

    @Test public void onlyOlderDatesNeedCalendarLabels() {
        assertEquals("08:32", label(Instant.parse("2026-12-19T01:32:00Z")));
        assertEquals("17/12 · 08:32", label(Instant.parse("2026-12-17T01:32:00Z")));
        assertEquals("17/12/2025 · 08:32", label(Instant.parse("2025-12-17T01:32:00Z")));
    }

    private static String label(Instant value) {
        return MessageTime.label(value, ZONE, TODAY, "Hôm qua");
    }
}
