package com.ej.rovadiahyosefcalendar.notifications;

import android.app.AlarmManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;

/**
 * The reminders, and the alarm that sets them again every half hour, are set for a time on the device's clock. When the clock is set
 * back they all wait until it gets there again, so they are set again when it changes.
 */
final class ReminderClock {

    /** The clock minus the time since the device started, when the reminders were last set: only setting the clock changes it. */
    private static final String SET_WITH = "reminderClock";
    /** The network corrects the clock by seconds all the time. */
    private static final long CORRECTION_MILLI = 60_000;

    private ReminderClock() {}

    static void remember(SharedPreferences preferences) {
        preferences.edit().putLong(SET_WITH, System.currentTimeMillis() - SystemClock.elapsedRealtime()).apply();
    }

    /** @return true if this broadcast means that the reminders have to be set again */
    static boolean needsReminders(String action, SharedPreferences preferences) {
        if (Intent.ACTION_TIME_CHANGED.equals(action)) {// also sent when switching between 12 and 24 hours
            long now = System.currentTimeMillis();
            if (preferences.contains(SET_WITH)
                    && !moved(preferences.getLong(SET_WITH, 0), now - SystemClock.elapsedRealtime())) {
                return false;
            }
            preferences.edit().putString(ZmanReminders.NOTIFIED,
                    ZmanReminders.withoutFuture(preferences.getString(ZmanReminders.NOTIFIED, ""), now)).apply();
            return true;
        }
        return Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                // exact alarms were allowed: the ones already set may still come late
                || AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(action);
    }

    static boolean moved(long setWith, long current) {
        return Math.abs(current - setWith) >= CORRECTION_MILLI;
    }
}
