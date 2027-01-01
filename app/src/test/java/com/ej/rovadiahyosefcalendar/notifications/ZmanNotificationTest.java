package com.ej.rovadiahyosefcalendar.notifications;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class ZmanNotificationTest {

    private static final long SAMPLE_MILLIS = 1_797_230_024_000L;

    @Test
    public void parsesTypedExtrasIncludingTitlesWithColons() {
        ZmanNotification.ParsedZman parsed = ZmanNotification.parseZmanExtras(
                "Candle Lighting: 18 min", SAMPLE_MILLIS, null);
        assertNotNull(parsed);
        assertEquals("Candle Lighting: 18 min", parsed.name);
        assertEquals(SAMPLE_MILLIS, parsed.timeMillis);
    }

    @Test
    public void prefersTypedExtrasOverLegacyString() {
        ZmanNotification.ParsedZman parsed = ZmanNotification.parseZmanExtras(
                "סוף זמן שמע: מג\"א", SAMPLE_MILLIS, "Old Title:1000");
        assertNotNull(parsed);
        assertEquals("סוף זמן שמע: מג\"א", parsed.name);
        assertEquals(SAMPLE_MILLIS, parsed.timeMillis);
    }

    @Test
    public void fallsBackToLegacyColonDelimitedExtraEvenWhenTitleContainsColon() {
        ZmanNotification.ParsedZman parsed = ZmanNotification.parseZmanExtras(
                null, -1L, "Plag HaMincha: Halacha Berurah:" + SAMPLE_MILLIS);
        assertNotNull(parsed);
        assertEquals("Plag HaMincha: Halacha Berurah", parsed.name);
        assertEquals(SAMPLE_MILLIS, parsed.timeMillis);
    }

    @Test
    public void rejectsMissingOrMalformedExtras() {
        assertNull(ZmanNotification.parseZmanExtras(null, -1L, null));
        assertNull(ZmanNotification.parseZmanExtras("", SAMPLE_MILLIS, null));
        assertNull(ZmanNotification.parseZmanExtras("Alot Hashachar", 0L, null));
        assertNull(ZmanNotification.parseZmanExtras(null, -1L, "NoColonHere"));
        assertNull(ZmanNotification.parseZmanExtras(null, -1L, ":12345"));
        assertNull(ZmanNotification.parseZmanExtras(null, -1L, "Alot Hashachar:notANumber"));
    }
}
