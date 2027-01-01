package com.ej.rovadiahyosefcalendar.notifications;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.ej.rovadiahyosefcalendar.classes.SecondTreatment;
import com.ej.rovadiahyosefcalendar.classes.ZmanListEntry;
import com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType;

import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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

    /** The evening of January 8 2027 in New York, reminders at the zmanim themselves but an hour before the last. */
    private static final long PLAG = 1_799_441_209_000L;// 15:46:49
    private static final String[] EVENING = {"PlagHaMinchaHB", "PlagHaMinchaYY", "CandleLighting", "Shkia", "TzeitHacochavim", "TzeitHacochavimLChumra"};
    private static final long[] EVENING_TIMES = {PLAG, PLAG + 636_000, PLAG + 2_336_000, PLAG + 3_536_000, PLAG + 4_173_000, PLAG + 4_480_000};

    private static ZmanListEntry zman(String key, long time) {
        return new ZmanListEntry(key, Instant.ofEpochMilli(time), SecondTreatment.ALWAYS_DISPLAY, ZmanListEntryType.UNSPECIFIED, key);
    }

    private static List<ZmanListEntry> evening() {
        List<ZmanListEntry> zmanim = new ArrayList<>();
        for (int i = 0; i < EVENING.length; i++) {
            zmanim.add(zman(EVENING[i], EVENING_TIMES[i]));
        }
        return zmanim;
    }

    private static List<String> keys(List<ZmanReminders.Reminder> reminders) {
        List<String> keys = new ArrayList<>();
        for (ZmanReminders.Reminder reminder : reminders) {
            keys.add(reminder.entry.getNotificationKey());
        }
        return keys;
    }

    private static int hourBeforeTheLast(ZmanListEntry entry) {
        return entry.getNotificationKey().equals("TzeitHacochavimLChumra") ? 60 : 0;
    }

    @Test
    public void aLaterZmanWhoseReminderRingsFirstIsNotLeftOut() {
        long now = PLAG - 109_000;// 15:45
        List<ZmanReminders.Reminder> next = ZmanReminders.next(evening(), ZmanRemindersTest::hourBeforeTheLast, "", "", now);
        assertEquals(Arrays.asList("PlagHaMinchaHB", "PlagHaMinchaYY", "TzeitHacochavimLChumra", "CandleLighting", "Shkia"), keys(next));
        assertEquals(EVENING_TIMES[5], next.get(2).zman);
        assertEquals(EVENING_TIMES[5] - 60 * MINUTE, next.get(2).notifyAt);// 16:01:29
    }

    @Test
    public void allThatRingBeforeTheNextRefreshAreSet() {
        List<ZmanListEntry> zmanim = new ArrayList<>();
        for (int i = 1; i <= 9; i++) {
            zmanim.add(zman("zman" + i, MGA + i * 10 * MINUTE));
        }
        assertEquals(6, ZmanReminders.next(zmanim, entry -> 0, "", "", MGA).size());// up to an hour from now
        assertEquals(5, ZmanReminders.next(zmanim, entry -> 0, "", "", MGA - DAY).size());// none soon: the usual five

        zmanim.clear();
        for (int i = 0; i < 40; i++) {
            zmanim.add(zman("zman" + i, MGA + (40 - i) * MINUTE));
        }
        List<ZmanReminders.Reminder> most = ZmanReminders.next(zmanim, entry -> 0, "", "", MGA);
        assertEquals(ZmanReminders.MOST, most.size());
        assertEquals("zman39", most.get(0).entry.getNotificationKey());
    }

    @Test
    public void unwantedAndPastRemindersAreSkippedAndAMissedOneRingsNow() {
        long now = EVENING_TIMES[1] + MINUTE;
        String scheduled = ZmanReminders.save("", EVENING[1], EVENING[1], EVENING_TIMES[1], EVENING_TIMES[1]);
        List<ZmanListEntry> zmanim = evening();
        zmanim.add(0, new ZmanListEntry("a title"));// no time
        List<ZmanReminders.Reminder> next = ZmanReminders.next(zmanim, entry -> entry.getNotificationKey().equals("Shkia") ? -1 : 0, scheduled, "", now);
        assertEquals(Arrays.asList("PlagHaMinchaYY", "CandleLighting", "TzeitHacochavim", "TzeitHacochavimLChumra"), keys(next));
        assertEquals(now, next.get(0).notifyAt);
    }
}
