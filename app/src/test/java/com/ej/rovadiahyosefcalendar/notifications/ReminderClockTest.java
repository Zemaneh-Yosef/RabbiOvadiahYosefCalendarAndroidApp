package com.ej.rovadiahyosefcalendar.notifications;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReminderClockTest {

    @Test
    public void whatWasNotifiedWhileTheClockWasAheadIsForgotten() {
        long now = 1_797_230_024_000L, hour = 3_600_000;
        String notified = ZmanReminders.save("", "Chatzot", "Noon", now - hour, now - hour);
        notified = ZmanReminders.save(notified, "Shkia", "Sunset", now + hour, now + hour);// its reminder came an hour before it
        notified = ZmanReminders.save(notified, "Alot", "Dawn", now + 24 * hour, now + 24 * hour);
        String left = ZmanReminders.withoutFuture(notified, now);
        assertNotNull(ZmanReminders.find(left, "Chatzot", "Noon", now - hour));
        assertNotNull(ZmanReminders.find(left, "Shkia", "Sunset", now + hour));
        assertNull(ZmanReminders.find(left, "Alot", "Dawn", now + 24 * hour));
        assertEquals("", ZmanReminders.withoutFuture("", now));
    }

    @Test
    public void onlySettingTheClockCountsAsAChange() {
        assertFalse(ReminderClock.moved(1_000_000, 1_000_000));// e.g. 12 or 24 hours
        assertFalse(ReminderClock.moved(1_000_000, 1_004_000));
        assertTrue(ReminderClock.moved(1_000_000, 1_000_000 - 3_600_000));
        assertTrue(ReminderClock.moved(1_000_000, 1_000_000 + 3_600_000));
    }
}
