package com.EJ.ROvadiahYosefCalendar.classes;

import static android.content.Context.MODE_PRIVATE;
import static com.EJ.ROvadiahYosefCalendar.presentation.MainActivity.SHARED_PREF;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.media.RingtoneManager;
import android.os.Build;
import android.service.notification.StatusBarNotification;

import androidx.core.app.NotificationCompat;

import com.EJ.ROvadiahYosefCalendar.R;
import com.EJ.ROvadiahYosefCalendar.presentation.MainActivity;
import com.kosherjava.zmanim.hebrewcalendar.JewishCalendar;

import java.time.LocalDate;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;

public class ZmanNotification extends BroadcastReceiver {

    private static final long MINUTE_MILLI = 60_000;
    private SharedPreferences mSharedPreferences;

    @Override
    public void onReceive(Context context, Intent intent) {
        mSharedPreferences = context.getSharedPreferences(SHARED_PREF, MODE_PRIVATE);
        if (mSharedPreferences.getBoolean("zmanim_notifications", false)) {
            JewishCalendar jewishCalendar = new JewishCalendar();
            jewishCalendar.setInIsrael(mSharedPreferences.getBoolean("inIsrael", false));
            notifyUser(context, jewishCalendar, intent.getStringExtra("zman"), intent.getStringExtra("zmanKey"), intent.getIntExtra("secondsTreatment", 0));
        }
    }

    private void notifyUser(Context context, JewishCalendar jewishCalendar, String zman, String zmanKey, int secondsTreatment) {
        NotificationManager notificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel channel = new NotificationChannel("Zmanim", "Daily Zmanim Notifications", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("This notification will display when zmanim are about to begin.");
        channel.enableLights(true);
        channel.enableVibration(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            channel.setAllowBubbles(true);
        }
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        channel.setLightColor(Color.BLUE);
        channel.setImportance(NotificationManager.IMPORTANCE_HIGH);
        notificationManager.createNotificationChannel(channel);

        notificationManager.deleteNotificationChannel("ZmanimAlarms");// the old alarm channel, replaced by ZmanAlarmService

        Intent notificationIntent = new Intent(context, MainActivity.class);

        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0,
                notificationIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        try {
            String[] zmanSeparated = zman.split(":");//zman is in the format "zmanName:zmanTime" e.g. "Alot Hashachar:538383388"
            String zmanName = zmanSeparated[0];
            String zmanTime = zmanSeparated[1];

            Date zmanAsDate = new Date(Long.parseLong(zmanTime));
            boolean notifyOnShabbatYomTov = mSharedPreferences.getBoolean("zmanim_notifications_on_shabbat", false);
            boolean afterShabbatYomTovZman = "RT".equals(zmanKey) || "ShabbatEnd".equals(zmanKey) || "NightChatzot".equals(zmanKey);
            boolean nightZman = afterShabbatYomTovZman || "TzeitHacochavim".equals(zmanKey) || "TzeitHacochavimLChumra".equals(zmanKey);

            ZoneId zone = LocationResolver.getLastGeoLocation(mSharedPreferences).getZoneId();
            jewishCalendar.setGregorianDate(LocalDate.now(zone));
            if ("NightChatzot".equals(zmanKey)) {// chatzot layla after 00:00 belongs to the night before
                jewishCalendar.setGregorianDate(Instant.ofEpochMilli(Long.parseLong(zmanTime) - 43_200_000L)
                        .atZone(zone));
            }
            if ((jewishCalendar.isAssurBemelacha() && !afterShabbatYomTovZman && !notifyOnShabbatYomTov)) {
                return;//if the user does not want to be notified on shabbat/yom tov, then return
            }
            jewishCalendar.plusDays(1);
            if ((jewishCalendar.isAssurBemelacha() && !notifyOnShabbatYomTov)) {
                //if tomorrow is shabbat/yom tov, then return if the zman is Tzait, Rabbeinu Tam, or Chatzot Layla (since they are obviously after shabbat/yom tov has started)
                if (nightZman) {
                    return;
                }
            }
            //no need to reset the jewish calendar since we are only using it to check if tomorrow is shabbat/yom tov, but keep in mind that the date is set to tomorrow

            Instant zmanAsInstant = Instant.ofEpochMilli(Long.parseLong(zmanTime));
            String time = Utils.formatZmanTime(context, zmanAsInstant, SecondTreatment.values()[secondsTreatment]);
            String displayedText;
            if (mSharedPreferences.getBoolean("isZmanimInHebrew", false)) {
                displayedText = String.format("%s : %s", time, zmanName);
            } else {
                displayedText = zmanName + " is at " + time;
            }

            long zmanMillis = Long.parseLong(zmanTime);
            String notified = mSharedPreferences.getString(ZmanReminders.NOTIFIED, "");
            long[] earlier = ZmanReminders.find(notified, zmanKey, zmanName, zmanMillis);
            if (earlier != null && earlier[0] == zmanMillis) {
                return;// just in case, so we don't get two of the same zman
            }
            long notificationID = earlier != null ? earlier[1] : zmanMillis;//the notification ID is the time the zman was first notified with
            //the notification ID cannot be a long so we convert it to an int
            //however, the notification ID will lose precision if it is too large
            //so we make sure that the notification ID is not too large by modding it by the max int value
            int id = (int) (notificationID % Integer.MAX_VALUE);
            mSharedPreferences.edit().putString(ZmanReminders.NOTIFIED,
                    ZmanReminders.save(notified, zmanKey, zmanName, zmanMillis, notificationID)).apply();

            // already notified, and its time changed since (e.g. the user moved): only correct the notification, if it is still there
            Notification showing = earlier != null ? getShowing(notificationManager, id) : null;
            if (earlier != null && showing == null) {
                return;
            }
            long when = showing != null ? showing.when : System.currentTimeMillis();

            if (mSharedPreferences.getBoolean("zmanim_alarm_mode", false)) {
                if (showing != null) {
                    return;// alarm mode was turned on after the notification: don't ring for a correction
                }
                // rings and vibrates like an alarm clock until dismissed (a notification can't, on Wear OS)
                Bundle extras = new Bundle();
                extras.putString("zmanName", zmanName);
                extras.putString("zmanTime", zmanTime);
                extras.putInt("secondsTreatment", secondsTreatment);
                extras.putString("text", displayedText);
                ZmanAlarmService.start(context, extras);
                return;
            }

            PendingIntent contentIntent = PendingIntent.getActivity(context, 0,
                    new Intent(context, MainActivity.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, "Zmanim")
                    .setLargeIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
                    .setSmallIcon(R.drawable.baseline_av_timer_24)
                    .setContentTitle(zmanName)
                    .setContentText(displayedText)
                    .setStyle(new NotificationCompat.BigTextStyle()
                            .setBigContentTitle(zmanName)
                            .setSummaryText(mSharedPreferences.getString("locationNameFN", ""))
                            .bigText(displayedText))
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
                    .setColor(0xFFC6AA14)
                    .setAutoCancel(true)
                    .setWhen(when)
                    .setOnlyAlertOnce(showing != null)
                    .extend(new NotificationCompat.WearableExtender()
                            .setDismissalId(zmanName + ":" + notificationID + notificationID))
                    .setContentIntent(contentIntent);
            if (mSharedPreferences.getInt("autoDismissNotifications", -1) != -1) {
                long timeout = (mSharedPreferences.getInt("autoDismissNotifications", -1) * MINUTE_MILLI) + 3000; // add 3 seconds because 0 milliseconds doesn't do anything
                builder.setTimeoutAfter(Math.max(1, when + timeout - System.currentTimeMillis()));// a correction doesn't start the time over
            }
            notificationManager.notify(id, builder.build());
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** @return the notification with this ID if the user hasn't dismissed it, otherwise null */
    private static Notification getShowing(NotificationManager notificationManager, int id) {
        for (StatusBarNotification showing : notificationManager.getActiveNotifications()) {
            if (showing.getId() == id) {
                return showing.getNotification();
            }
        }
        return null;
    }
}
