package com.ej.rovadiahyosefcalendar.classes;

import com.zemanehyosef.time.ZmanTime;

import org.junit.Test;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class ZmanTimeTest {
    @Test public void reusesFormattersWithoutPinningTheLocation() {
        ZmanTime time = ZmanTime.forLocale(Locale.US, false);
        assertSame(time, ZmanTime.forLocale(Locale.US, false));
        Instant now = Instant.parse("2026-12-31T22:30:00Z");
        assertEquals("5:30 PM", time.format(now, ZoneId.of("America/New_York"), false, false));
        assertEquals("12:30 AM", time.format(now, ZoneId.of("Asia/Jerusalem"), false, false));
        assertEquals("0:30:00", ZmanTime.forLocale(Locale.US, true)
                .format(now, ZoneId.of("Asia/Jerusalem"), true, true));
    }

    @Test public void preservesLegacyRoundingAcrossClockChanges() {
        ZoneId zone = ZoneId.of("America/New_York");
        for (String minute : new String[]{"2026-03-08T06:59:00Z", "2026-11-01T05:59:00Z", "2027-01-01T04:59:00Z"}) {
            for (int second : new int[]{0, 20, 21, 40, 41, 59}) {
                Instant instant = Instant.parse(minute).plusSeconds(second);
                for (boolean later : new boolean[]{false, true}) {
                    for (boolean seconds : new boolean[]{false, true}) {
                        for (Locale locale : new Locale[]{Locale.US, Locale.forLanguageTag("he")}) {
                            boolean hebrew = !locale.equals(Locale.US);
                            String pattern = (hebrew ? "H" : "h") + ":mm" + (seconds ? ":ss" : "") + (hebrew ? "" : " a");
                            Instant expected = !seconds && (second > 40 || (later && second > 20))
                                    ? instant.plusSeconds(60) : instant;
                            assertEquals(DateTimeFormatter.ofPattern(pattern, locale).withZone(zone).format(expected),
                                    ZmanTime.forLocale(locale, hebrew).format(instant, zone, seconds, later));
                        }
                    }
                }
            }
        }
    }
}
