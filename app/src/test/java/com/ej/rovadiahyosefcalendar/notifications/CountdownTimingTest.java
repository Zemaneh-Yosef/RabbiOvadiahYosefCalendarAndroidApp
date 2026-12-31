package com.ej.rovadiahyosefcalendar.notifications;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class CountdownTimingTest {
    @Test public void minuteUpdatesStopAtRollover() {
        long remaining = 1_800_123;
        int posts = 0;
        while (remaining > 0 && posts < 100) {
            remaining -= CountdownTiming.delay(remaining);
            posts++;
        }
        assertEquals(31, posts);
        assertEquals(0, remaining);
        assertEquals(60_000, CountdownTiming.delay(0));
    }

    @Test public void clockChangesCannotOverflowProgress() {
        assertEquals(500, CountdownTiming.progress(5_000_000_000L, 10_000_000_000L));
        assertEquals(1000, CountdownTiming.progress(120, 60));
        assertEquals(0, CountdownTiming.progress(-1, 60));
        assertEquals(0, CountdownTiming.progress(1, 0));
    }
}
