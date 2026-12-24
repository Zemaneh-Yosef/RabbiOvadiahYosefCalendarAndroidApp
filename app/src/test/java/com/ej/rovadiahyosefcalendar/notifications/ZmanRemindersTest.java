package com.ej.rovadiahyosefcalendar.notifications;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ZmanRemindersTest {

    private static final long MINUTE = 60_000;
    private static final long DAY = 1440 * MINUTE;
    private static final long MGA = 1_797_230_024_000L;
    private static final String KEY = "SofZmanShmaMGA";
    private static final String TITLE = "סוף זמן שמע מג\"א";

    @Test
    public void aMovedZmanIsTheSameOneAndKeepsItsNotificationID() {
        String saved = ZmanReminders.save("", KEY, TITLE, MGA, MGA);
        saved = ZmanReminders.save(saved, "SofZmanShmaGRA", "GRA", MGA + 5 * MINUTE, MGA + 5 * MINUTE);// another zman in between
        assertArrayEquals(new long[]{MGA, MGA}, ZmanReminders.find(saved, KEY, TITLE, MGA + 37_000));

        saved = ZmanReminders.save(saved, KEY, TITLE, MGA + 37_000, MGA);
        assertArrayEquals(new long[]{MGA + 37_000, MGA}, ZmanReminders.find(saved, KEY, TITLE, MGA));
        assertTrue(ZmanReminders.find(saved, "SofZmanShmaGRA", "GRA", MGA + 5 * MINUTE) != null);
    }

    @Test
    public void otherZmanimAreNotTheSame() {
        String saved = ZmanReminders.save("", "Shkia", "Sunset", MGA, MGA);
        assertNull(ZmanReminders.find(saved, "Shkia", "Fast Starts", MGA));// shares the key
        assertNull(ZmanReminders.find(saved, "Shkia", "Sunset", MGA + DAY));// the next day
        assertNull(ZmanReminders.find(saved, "Shkia", "Sunset", MGA + 180 * MINUTE));// after a flight
        assertNull(ZmanReminders.find("", "Shkia", "Sunset", MGA));
    }

    @Test
    public void oldZmanimAreForgotten() {
        String saved = "";
        for (int day = 0; day < 10; day++) {
            saved = ZmanReminders.save(saved, KEY, TITLE, MGA + day * DAY, MGA + day * DAY);
        }
        assertNull(ZmanReminders.find(saved, KEY, TITLE, MGA + 6 * DAY));
        assertArrayEquals(new long[]{MGA + 9 * DAY, MGA + 9 * DAY}, ZmanReminders.find(saved, KEY, TITLE, MGA + 9 * DAY));
    }

    @Test
    public void aReminderSkippedOverIsMissedOnlyOnce() {
        long moved = MGA - 37_000;
        long now = MGA - 20 * MINUTE - 21_000;// between the new reminder time and the old one, 20 minutes before
        String scheduled = ZmanReminders.save("", KEY, TITLE, MGA, MGA);
        assertTrue(ZmanReminders.wasMissed(scheduled, "", KEY, TITLE, moved, now));
        assertFalse(ZmanReminders.wasMissed(scheduled, ZmanReminders.save("", KEY, TITLE, moved, moved), KEY, TITLE, moved, now));
        assertFalse(ZmanReminders.wasMissed("", "", KEY, TITLE, moved, now));// never scheduled, e.g. just installed
        assertTrue(ZmanReminders.wasMissed(scheduled, "", KEY, TITLE, moved, MGA - 21_000));// reminder at the zman itself
        assertFalse(ZmanReminders.wasMissed(scheduled, "", KEY, TITLE, moved, MGA + 10 * MINUTE));// the zman is long over
    }
}
