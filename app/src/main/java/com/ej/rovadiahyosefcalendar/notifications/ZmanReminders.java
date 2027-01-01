package com.ej.rovadiahyosefcalendar.notifications;

import com.ej.rovadiahyosefcalendar.classes.ZmanListEntry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Remembers which zmanim were scheduled and which were notified. A zman's time changes when the user moves or new weather or
 * elevation data arrive, so the same zman is recognized by its key and title, at a time close to the saved one.
 * Each line of a saved list is a zman: key, title, time, notification ID (the time it was first notified with).
 */
final class ZmanReminders {

    static final String NOTIFIED = "notifiedZmanim";
    static final String SCHEDULED = "scheduledZmanim";
    /** Covers driving and new data. After a flight, a zman hours later is notified again. */
    private static final long SAME_ZMAN_MILLI = 30 * 60_000L;
    /** A reminder set for the time of the zman itself is still given if the zman moved to a few minutes ago. */
    private static final long LATE_MILLI = 5 * 60_000L;
    private static final long KEEP_MILLI = 2 * 86_400_000L;
    private static final int USUAL = 5;
    /** No day has this many zmanim within {@link #COVER_MILLI}; also how many alarms may be there to cancel. */
    static final int MOST = 24;
    /** The alarms are set again every half hour; twice that, in case it is late. */
    private static final long COVER_MILLI = 60 * 60_000L;

    private ZmanReminders() {}

    /** @return the time and notification ID saved for this zman, or null if it isn't in the list */
    static long[] find(String saved, String zmanKey, String title, long time) {
        for (String line : saved.split("\n")) {
            String[] zman = line.split("\t");
            if (zman.length == 4 && zman[0].equals(zmanKey) && zman[1].equals(title)
                    && Math.abs(Long.parseLong(zman[2]) - time) <= SAME_ZMAN_MILLI) {
                return new long[]{Long.parseLong(zman[2]), Long.parseLong(zman[3])};
            }
        }
        return null;
    }

    /** @return the list with this zman added (replacing its earlier time), without the zmanim of past days */
    static String save(String saved, String zmanKey, String title, long time, long notificationID) {
        StringBuilder list = new StringBuilder();
        for (String line : saved.split("\n")) {
            String[] zman = line.split("\t");
            if (zman.length == 4 && Long.parseLong(zman[2]) > time - KEEP_MILLI && find(line, zmanKey, title, time) == null) {
                list.append(line).append("\n");
            }
        }
        return list.append(zmanKey).append("\t").append(title).append("\t").append(time).append("\t").append(notificationID).toString();
    }

    /**
     * @return true if this zman, whose reminder time has passed, was scheduled but never notified: it moved earlier, so its reminder
     * time was skipped over
     */
    static boolean wasMissed(String scheduled, String notified, String zmanKey, String title, long time, long now) {
        return time > now - LATE_MILLI
                && find(scheduled, zmanKey, title, time) != null
                && find(notified, zmanKey, title, time) == null;
    }

    /** A zman's reminder, and when it rings. */
    static final class Reminder {
        final ZmanListEntry entry;
        final long zman;
        final long notifyAt;

        Reminder(ZmanListEntry entry, long zman, long notifyAt) {
            this.entry = entry;
            this.zman = zman;
            this.notifyAt = notifyAt;
        }
    }

    /**
     * The zmanim come in the order of the list, but how long before its zman a reminder rings is set for each zman on its own, so a
     * later zman's reminder may ring before an earlier one's.
     * @param delay the minutes before the zman its reminder rings, or -1 if the user doesn't want one
     * @return the reminders to set now, by when they ring: the next {@link #USUAL}, and any others that ring before the alarms are
     * surely set again. A missed one rings now.
     */
    static List<Reminder> next(List<ZmanListEntry> zmanim, ToIntFunction<ZmanListEntry> delay, String scheduled, String notified, long now) {
        List<Reminder> reminders = new ArrayList<>();
        for (ZmanListEntry entry : zmanim) {
            if (entry.getZman() == null || entry.getNotificationKey().isEmpty()) {
                continue;
            }
            int minutes = delay.applyAsInt(entry);
            if (minutes == -1) {// only notify if the user wants to be notified i.e. anything greater than -1
                continue;
            }
            long zman = entry.getZman().toEpochMilli();
            long notifyAt = zman - 60_000L * minutes;
            if (notifyAt <= now) {
                if (!wasMissed(scheduled, notified, entry.getNotificationKey(), entry.getTitle(), zman, now)) {
                    continue;
                }
                notifyAt = now;
            }
            reminders.add(new Reminder(entry, zman, notifyAt));
        }
        reminders.sort(Comparator.comparingLong(reminder -> reminder.notifyAt));// those at the same time stay in the list's order
        int count = 0;
        while (count < Math.min(reminders.size(), MOST)
                && (count < USUAL || reminders.get(count).notifyAt <= now + COVER_MILLI)) {
            count++;
        }
        return reminders.subList(0, count);
    }
}
