package com.zemanehyosef.time;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Immutable formatters shared by phone and watch. The caller supplies the current place on every use. */
public final class ZmanTime {
    private static volatile ZmanTime recent;
    private final Locale locale;
    private final boolean hebrew;
    private final DateTimeFormatter minutes;
    private final DateTimeFormatter seconds;

    private ZmanTime(Locale locale, boolean hebrew) {
        this.locale = locale;
        this.hebrew = hebrew;
        minutes = DateTimeFormatter.ofPattern(pattern(hebrew, false), locale);
        seconds = DateTimeFormatter.ofPattern(pattern(hebrew, true), locale);
    }

    public static String pattern(boolean hebrew, boolean seconds) {
        return (hebrew ? "H:mm" : "h:mm") + (seconds ? ":ss" : "") + (hebrew ? "" : " a");
    }

    public static ZmanTime forLocale(Locale locale, boolean hebrew) {
        ZmanTime current = recent;
        if (current == null || !current.locale.equals(locale) || current.hebrew != hebrew) {
            current = new ZmanTime(locale, hebrew);
            recent = current;
        }
        return current;
    }

    public String format(Instant instant, ZoneId zone, boolean showSeconds, boolean roundLater) {
        ZonedDateTime local = instant.atZone(zone);
        if (showSeconds) return seconds.format(local);
        // Preserve the calendar's strict 20/40-second cutoffs, including across DST transitions.
        return minutes.format(local.getSecond() > (roundLater ? 20 : 40) ? local.plusMinutes(1) : local);
    }
}
