package com.ej.rovadiahyosefcalendar.notifications;

import static android.content.Context.ALARM_SERVICE;
import static android.content.Context.MODE_PRIVATE;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.SHARED_PREF;
import static com.ej.rovadiahyosefcalendar.classes.ZmanimFactory.addLastNight;
import static com.ej.rovadiahyosefcalendar.classes.ZmanimFactory.addZmanim;
import static com.ej.rovadiahyosefcalendar.notifications.NotificationUtils.setExactAndAllowWhileIdle;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.Location;

import androidx.preference.PreferenceManager;

import com.ej.rovadiahyosefcalendar.classes.JewishDateInfo;
import com.ej.rovadiahyosefcalendar.classes.LocationResolver;
import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar;
import com.ej.rovadiahyosefcalendar.classes.Utils;
import com.ej.rovadiahyosefcalendar.classes.ZmanListEntry;
import com.kosherjava.zmanim.util.GeoLocation;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public class ZmanimNotifications extends BroadcastReceiver implements Consumer<Location> {

    private SharedPreferences mSharedPreferences;
    private SharedPreferences mSettingsPreferences;
    private LocationResolver mLocationResolver;
    private Context context;
    private PendingResult mPendingResult;
    private final AtomicBoolean mFinished = new AtomicBoolean();
    private final AtomicBoolean mGotLocation = new AtomicBoolean();
    private boolean mWaitingForLocation;

    @Override
    public void onReceive(Context context, Intent intent) {
        mPendingResult = goAsync();

        new Thread(() -> {
            try {
                this.context = context;
                mSharedPreferences = context.getSharedPreferences(SHARED_PREF, MODE_PRIVATE);
                ReminderClock.remember(mSharedPreferences);
                mSettingsPreferences = PreferenceManager.getDefaultSharedPreferences(context);
                mLocationResolver = new LocationResolver(context, null);

                if (mSharedPreferences.getBoolean("isSetup", false) &&
                        mSettingsPreferences.getBoolean("zmanim_notifications", true)) {

                    ROZmanimCalendar zmanimCalendar = getROZmanimCalendar();

                    if (!zmanimCalendar.getGeoLocation().equals(new GeoLocation())) {// if equal, we will get the user's location in the accept method
                        JewishDateInfo jDateInfo = new JewishDateInfo(mSharedPreferences.getBoolean("inIsrael", false));


                        String candles = mSettingsPreferences.getString("CandleLightingOffset", "20");

                        zmanimCalendar.setCandleLightingOffset(Utils.parseDoubleOrDefault(candles, 20));

                        String shabbat = mSettingsPreferences.getString(
                                "EndOfShabbatOffset",
                                mSharedPreferences.getBoolean("inIsrael", false) ? "30" : "40"
                        );

                        zmanimCalendar.setAteretTorahSunsetOffset(Utils.parseDoubleOrDefault(shabbat, mSharedPreferences.getBoolean("inIsrael", false) ? 30 : 40));

                        if (mSharedPreferences.getBoolean("inIsrael", false) && shabbat.equals("40")) {
                            zmanimCalendar.setAteretTorahSunsetOffset(30);
                        }

                        mSharedPreferences.edit()
                                .putString("locationNameFN", zmanimCalendar.getGeoLocation().getLocationName())
                                .apply();

                        setAlarms(zmanimCalendar, jDateInfo);
                    } else {
                        mWaitingForLocation = true;
                    }
                }

            } finally {
                if (!mWaitingForLocation) {
                    finishBroadcast();
                }
            }
        }).start();
    }

    private void finishBroadcast() {
        if (mFinished.compareAndSet(false, true)) {
            mPendingResult.finish(); // REQUIRED TO AVOID ANR
        }
    }

    private ROZmanimCalendar getROZmanimCalendar() {
        return new ROZmanimCalendar(mLocationResolver.getRealtimeNotificationData(this, false));// we will continue in the accept method
    }

    /**
     * This method will set all the alarms/notifications for the upcoming zmanim. This method is
     * called everytime the app starts and everyday by the {@link DailyNotifications} class. If
     * there are zmanim already set to be notified, it removes them all and reschedules them.
     */
    private void setAlarms(ROZmanimCalendar c, JewishDateInfo jDateInfo) {
        jDateInfo.setLocalDate(LocalDate.now(c.getGeoLocation().getZoneId()).minusDays(1));
        c.setLocalDate(jDateInfo.getJewishCalendar().getLocalDate());// set the calendars to the previous day
        ArrayList<ZmanListEntry> zmanimOver3Days = new ArrayList<>();
        addLastNight(zmanimOver3Days, mSettingsPreferences, mSharedPreferences, c, jDateInfo);

        jDateInfo.setLocalDate(jDateInfo.getJewishCalendar().getLocalDate().plusDays(1));
        c.setLocalDate(jDateInfo.getJewishCalendar().getLocalDate());// set the calendars to the current day
        addZmanim(zmanimOver3Days, false, mSettingsPreferences, mSharedPreferences, c, jDateInfo, false);

        jDateInfo.setLocalDate(jDateInfo.getJewishCalendar().getLocalDate().plusDays(1));
        c.setLocalDate(jDateInfo.getJewishCalendar().getLocalDate());// set the calendars to the next day
        addZmanim(zmanimOver3Days, false, mSettingsPreferences, mSharedPreferences, c, jDateInfo, false);

        AlarmManager am = (AlarmManager) context.getSystemService(ALARM_SERVICE);
        if (am == null) { return; }

        int max = 5;
        for (int i = 0; i < max; i++) {// since we only set a max of 5 zmanim every half an hour, we only need to cancel 5 intents every time
            PendingIntent zmanPendingIntent = PendingIntent.getBroadcast(
                    context.getApplicationContext(),
                    i,
                    new Intent(context, ZmanNotification.class).setAction(String.valueOf(i)),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_ONE_SHOT);
            am.cancel(zmanPendingIntent);
        }

        long now = System.currentTimeMillis();
        String lastScheduled = mSharedPreferences.getString(ZmanReminders.SCHEDULED, "");
        String notified = mSharedPreferences.getString(ZmanReminders.NOTIFIED, "");
        String scheduled = "";
        int set = 0;// only set 5 zmanim an hour
        for (ZmanListEntry entry : zmanimOver3Days) {
            if (set == max) {
                break;
            }
            if (entry.getZman() == null || entry.getNotificationKey().isEmpty()) {
                continue;
            }
            int delay = entry.getNotificationDelay(mSettingsPreferences);
            if (delay == -1) {// only notify if the user wants to be notified i.e. anything greater than -1
                continue;
            }
            long zman = entry.getZman().toEpochMilli();
            long notifyAt = zman - (60_000L * delay);
            if (notifyAt <= now) {
                if (!ZmanReminders.wasMissed(lastScheduled, notified, entry.getNotificationKey(), entry.getTitle(), zman, now)) {
                    continue;
                }
                notifyAt = now;
            }
            PendingIntent zmanPendingIntent = PendingIntent.getBroadcast(
                    context.getApplicationContext(),
                    set,
                    new Intent(context, ZmanNotification.class)
                            .setAction(String.valueOf(set))
                            .putExtra(ZmanNotification.EXTRA_ZMAN_NAME, entry.getTitle())
                            .putExtra(ZmanNotification.EXTRA_ZMAN_TIME, zman)
                            .putExtra(ZmanNotification.EXTRA_ZMAN_KEY, entry.getNotificationKey())
                            .putExtra(ZmanNotification.EXTRA_SECONDS_TREATMENT, entry.getSecondTreatment().getValue()),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_ONE_SHOT);
            setExactAndAllowWhileIdle(am, notifyAt, zmanPendingIntent);
            scheduled = ZmanReminders.save(scheduled, entry.getNotificationKey(), entry.getTitle(), zman, zman);
            set++;
        }
        mSharedPreferences.edit().putString(ZmanReminders.SCHEDULED, scheduled).apply();

        PendingIntent schedulePendingIntent = PendingIntent.getBroadcast(
                context.getApplicationContext(),
                0,
                new Intent(context, ZmanimNotifications.class),
                PendingIntent.FLAG_IMMUTABLE);

        setExactAndAllowWhileIdle(am, new Date().getTime() + 1_800_000, schedulePendingIntent);//every half hour

        // The alarms above use the weather data already downloaded. When they are stale, download new ones in a job (waiting for
        // them here could cause an ANR); the alarms are set again with them when they arrive (see ZemanehYosefApplication).
        RefractionRefreshJob.schedule(context, c.getGeoLocation().getLatitude(), c.getGeoLocation().getLongitude());

        // HaNetz was set at the sea-level time (or an estimate) for a day whose visible sunrise isn't computed yet: compute it in a job
        // (waiting for it here could cause an ANR), which sets the notifications again with it. c is on tomorrow now.
        boolean haNetzMissing = !c.isHaNetzKnown();
        c.setLocalDate(c.getLocalDate().minusDays(1));
        haNetzMissing |= !c.isHaNetzKnown();
        c.setLocalDate(c.getLocalDate().plusDays(1));
        if (haNetzMissing) {
            VisibleSunriseJob.schedule(context, c.getGeoLocation());
        }
    }

    @Override
    public void accept(Location location) {
        if (!mGotLocation.compareAndSet(false, true)) {
            return;
        }
        if (location != null) {
            mLocationResolver.getFullLocationName(location.getLatitude(), location.getLongitude(), false, locationName ->
                    mLocationResolver.resolveElevation(() -> {
                ROZmanimCalendar zmanimCalendar = new ROZmanimCalendar(new GeoLocation(
                        locationName,
                        location.getLatitude(),
                        location.getLongitude(),
                        mLocationResolver.getElevation(),
                        mLocationResolver.getZoneID()));
                String candles = mSettingsPreferences.getString("CandleLightingOffset", "20");
                zmanimCalendar.setCandleLightingOffset(Utils.parseDoubleOrDefault(candles, 20));
                String shabbat = mSettingsPreferences.getString("EndOfShabbatOffset", mSharedPreferences.getBoolean("inIsrael", false) ? "30" : "40");
                zmanimCalendar.setAteretTorahSunsetOffset(Utils.parseDoubleOrDefault(shabbat, mSharedPreferences.getBoolean("inIsrael", false) ? 30 : 40));
                if (mSharedPreferences.getBoolean("inIsrael", false) && shabbat.equals("40")) {
                    zmanimCalendar.setAteretTorahSunsetOffset(30);
                }
                mSharedPreferences.edit().putString("locationNameFN", zmanimCalendar.getGeoLocation().getLocationName()).apply();
                setAlarms(zmanimCalendar, new JewishDateInfo(mSharedPreferences.getBoolean("inIsrael", false)));
                finishBroadcast();
            }));
        } else {
            ROZmanimCalendar zmanimCalendar = new ROZmanimCalendar(mLocationResolver.getLastKnownGeoLocation());
            String candles = mSettingsPreferences.getString("CandleLightingOffset", "20");
            zmanimCalendar.setCandleLightingOffset(Utils.parseDoubleOrDefault(candles, 20));
            String shabbat = mSettingsPreferences.getString("EndOfShabbatOffset", mSharedPreferences.getBoolean("inIsrael", false) ? "30" : "40");
            zmanimCalendar.setAteretTorahSunsetOffset(Utils.parseDoubleOrDefault(shabbat, mSharedPreferences.getBoolean("inIsrael", false) ? 30 : 40));
            if (mSharedPreferences.getBoolean("inIsrael", false) && shabbat.equals("40")) {
                zmanimCalendar.setAteretTorahSunsetOffset(30);
            }
            mSharedPreferences.edit().putString("locationNameFN", zmanimCalendar.getGeoLocation().getLocationName()).apply();
            setAlarms(zmanimCalendar, new JewishDateInfo(mSharedPreferences.getBoolean("inIsrael", false)));
            finishBroadcast();
        }
    }
}
