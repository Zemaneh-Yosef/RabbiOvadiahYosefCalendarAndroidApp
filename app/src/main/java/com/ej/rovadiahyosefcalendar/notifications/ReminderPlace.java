package com.ej.rovadiahyosefcalendar.notifications;

import android.os.Handler;
import android.os.Looper;

import com.ej.rovadiahyosefcalendar.classes.LocationResolver;
import com.kosherjava.zmanim.util.GeoLocation;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * The place to set reminders for, given once. The device's location, its name and its elevation can each take long or never come, and
 * the broadcast that waits for them has to finish within 60 seconds, so after {@link #WAIT_MILLI} the last place the device was at is used.
 */
final class ReminderPlace {

    /** More than the 30 seconds the system looks for a location. */
    private static final long WAIT_MILLI = 40_000;

    private final Consumer<GeoLocation> use;
    private final Runnable finish;
    private final AtomicBoolean answered = new AtomicBoolean();

    ReminderPlace(Consumer<GeoLocation> use, Runnable finish) {
        this.use = use;
        this.finish = finish;
    }

    /**
     * @param showShortName whether the device's location gets its short name, to be shown, and not the full one
     * @param use gets the place, off the main thread if it had to be waited for. Not called if no place is known
     * @param finish runs after it in any case
     */
    static void find(LocationResolver resolver, boolean showShortName, Consumer<GeoLocation> use, Runnable finish) {
        ReminderPlace place = new ReminderPlace(use, finish);
        AtomicBoolean located = new AtomicBoolean();
        GeoLocation saved = resolver.getRealtimeNotificationData(location -> {
            if (!located.compareAndSet(false, true)) {
                return;
            }
            if (location == null) {
                place.answer(resolver.getLastFixGeoLocation());
                return;
            }
            resolver.getFullLocationName(location.getLatitude(), location.getLongitude(), false, name -> {
                if (name == null) {// e.g. offline: the name and elevation it had, if the phone is still there
                    new Thread(() -> place.answer(resolver.getLastFixGeoLocation())).start();
                    return;
                }
                resolver.resolveElevation(() -> {
                    resolver.rememberFixName(location, name);
                    double elevation = resolver.getElevation();// stored under the full name
                    new Thread(() -> place.answer(new GeoLocation(
                            showShortName ? resolver.getLocationAsName(location.getLatitude(), location.getLongitude()) : name,
                            location.getLatitude(), location.getLongitude(), elevation, resolver.getZoneID()))).start();// (the terrain isn't read on the main thread)
                });
            });
        }, false);
        if (!saved.equals(new GeoLocation())) {// else the device's location was asked for
            place.answer(saved);
        } else {
            new Handler(Looper.getMainLooper()).postDelayed(
                    () -> new Thread(() -> place.answer(resolver.getLastFixGeoLocation())).start(), WAIT_MILLI);
        }
    }

    /** Only the first answer counts. */
    void answer(GeoLocation place) {
        if (!answered.compareAndSet(false, true)) {
            return;
        }
        try {
            if (place.getLatitude() != 0 || place.getLongitude() != 0) {// 0, 0: no place was ever known
                use.accept(place);
            }
        } finally {
            finish.run();
        }
    }
}
