package com.ej.rovadiahyosefcalendar.notifications;

final class CountdownTiming {
    static final long INTERVAL = 60_000L;

    static long delay(long remaining) {
        return remaining <= 0 ? INTERVAL : Math.min(remaining, INTERVAL);
    }

    static int progress(long remaining, long duration) {
        if (duration <= 0) return 0;
        return (int) Math.min(1000, Math.max(0, 1000.0 * remaining / duration));
    }
}
