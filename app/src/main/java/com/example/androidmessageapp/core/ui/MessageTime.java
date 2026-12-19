package com.example.androidmessageapp.core.ui;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Shared by the conversation timeline and the read-only preview. */
public final class MessageTime {
    private static final Duration GAP = Duration.ofMinutes(15);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT);

    private MessageTime() { }

    public static boolean startsGroup(Instant previous, Instant current, ZoneId zone) {
        return previous == null || Duration.between(previous, current).compareTo(GAP) >= 0
                || !current.atZone(zone).toLocalDate().equals(previous.atZone(zone).toLocalDate());
    }

    public static String label(Instant instant, ZoneId zone, LocalDate today, String yesterday) {
        ZonedDateTime local = instant.atZone(zone);
        LocalDate date = local.toLocalDate();
        String time = TIME.format(local);
        if (date.equals(today)) return time;
        String day = date.equals(today.minusDays(1)) ? yesterday
                : (date.getYear() == today.getYear() ? DAY : DATE).format(date);
        return day + " · " + time;
    }
}
