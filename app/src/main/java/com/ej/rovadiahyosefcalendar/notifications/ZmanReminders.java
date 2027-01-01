package com.ej.rovadiahyosefcalendar.notifications;

/**
 * Remembers which zmanim were scheduled and which were notified. A zman's time changes when the user moves or new weather or
 * elevation data arrive, so the same zman is recognized by its key and title, at a time close to the saved one.
 * Each line of a saved list is a zman: key, title, time, notification ID (the time it was first notified with).
 */
final class ZmanReminders {

    static final String NOTIFIED = "notifiedZmanim";
    static final String SCHEDULED = "scheduledZmanim";
    /** More than the hour a reminder can come before its zman, and than the zman can move. */
    private static final long EARLIEST_MILLI = 2 * 3_600_000L;
    /** Covers driving and new data. After a flight, a zman hours later is notified again. */
    private static final long SAME_ZMAN_MILLI = 30 * 60_000L;
    /** A reminder set for the time of the zman itself is still given if the zman moved to a few minutes ago. */
    private static final long LATE_MILLI = 5 * 60_000L;
    private static final long KEEP_MILLI = 2 * 86_400_000L;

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

    /** @return the list without the zmanim that can't have been notified yet: the clock was ahead when they were */
    static String withoutFuture(String notified, long now) {
        StringBuilder list = new StringBuilder();
        for (String line : notified.split("\n")) {
            String[] zman = line.split("\t");
            if (zman.length == 4 && Long.parseLong(zman[2]) <= now + EARLIEST_MILLI) {
                list.append(list.length() == 0 ? "" : "\n").append(line);
            }
        }
        return list.toString();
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
}
