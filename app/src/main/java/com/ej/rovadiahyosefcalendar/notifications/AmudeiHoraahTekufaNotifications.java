package com.ej.rovadiahyosefcalendar.notifications;

import static android.content.Context.MODE_PRIVATE;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.SHARED_PREF;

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
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import com.ej.rovadiahyosefcalendar.R;
import com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity;
import com.ej.rovadiahyosefcalendar.classes.JewishDateInfo;
import com.ej.rovadiahyosefcalendar.classes.SecondTreatment;
import com.ej.rovadiahyosefcalendar.classes.Utils;
import com.kosherjava.zmanim.hebrewcalendar.HebrewDateFormatter;

import java.time.Duration;
import java.time.Instant;
import com.ej.rovadiahyosefcalendar.classes.LocationResolver;
import java.time.LocalDate;

public class AmudeiHoraahTekufaNotifications extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        SharedPreferences sp = context.getSharedPreferences(SHARED_PREF, MODE_PRIVATE);
        JewishDateInfo jewishDateInfo = new JewishDateInfo(sp.getBoolean("inIsrael", false));

        NotificationManager notificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);

        NotificationChannel channel = new NotificationChannel("Amudei Horaah Tekufa Notifications",
                "Amudei Horaah Tekufa Notifications",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("This notification will check daily if the seasons change and will show a notification to the user at an hour and a half before.");
        channel.enableLights(true);
        channel.enableVibration(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            channel.setAllowBubbles(true);
        }
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        channel.setLightColor(Color.BLUE);
        notificationManager.createNotificationChannel(channel);

        Intent notificationIntent = new Intent(context, MainFragmentManagerActivity.class);
        notificationIntent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);

        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0,
                notificationIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Uri alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);

        java.time.ZoneId zone = new LocationResolver(context, null).getZoneID();
        Instant tekufaTime = findTekufaTime(jewishDateInfo, LocalDate.now(zone));
        if (tekufaTime == null) {return;} //it should never be null, but just in case

        Duration HALF_HOUR = Duration.ofMinutes(30);
        Instant halfHourBefore = tekufaTime.minus(HALF_HOUR);
        Instant halfHourAfter = tekufaTime.plus(HALF_HOUR);

        NotificationCompat.Builder mNotifyBuilder;
        String contentText;
        String contentTitle;

        if (Utils.isLocaleHebrew(context)) {
            contentText = "התקופות משתנות היום ב " + Utils.formatZmanTime(context, tekufaTime, SecondTreatment.ROUND_LATER, zone) + ". " +
                    "נא לא לשתות מים מ- " +
                    Utils.formatZmanTime(context, halfHourBefore, SecondTreatment.ROUND_EARLIER, zone) + " - " + Utils.formatZmanTime(context, halfHourAfter, SecondTreatment.ROUND_LATER, zone);
            contentTitle = "התקופות משתנות";
        } else {
            contentText = "The tekufas (seasons) change today at " + Utils.formatZmanTime(context, tekufaTime, SecondTreatment.ROUND_LATER, zone) + ". Preferably, do not drink water from " +
                    Utils.formatZmanTime(context, halfHourBefore, SecondTreatment.ROUND_EARLIER, zone) + " - " + Utils.formatZmanTime(context, halfHourAfter, SecondTreatment.ROUND_LATER, zone);
            contentTitle = "Tekufa/Season Change";
        }
        HebrewDateFormatter hebrewDateFormatter = new HebrewDateFormatter();
        hebrewDateFormatter.setHebrewFormat(Utils.isLocaleHebrew(context));
        mNotifyBuilder = new NotificationCompat.Builder(context,
                "Amudei Horaah Tekufa Notifications")
                .setLargeIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
                .setSmallIcon(getSeasonalIcon(hebrewDateFormatter.formatTekufaName(jewishDateInfo.getJewishCalendar())
                        .replace("Tekufas ", "")
                        .replace("Teves", "Tevet")
                        .replace("תקופת ", "")))
                .setContentTitle(contentTitle)
                .setContentText(contentText)
                .setStyle(new NotificationCompat.BigTextStyle()
                        .setBigContentTitle(contentTitle)
                        .setSummaryText(sp.getString("name", ""))
                        .bigText(contentText))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setSound(alarmSound)
                .setColor(Utils.getNotificationAccentColor(context))
                .setAutoCancel(true)
                .setWhen(tekufaTime.toEpochMilli())
                .setTimeoutAfter(259_200_000)// remove the notification after 3 days (259,200,000 milliseconds)
                .setContentIntent(pendingIntent);
        notificationManager.notify(51, mNotifyBuilder.build());
    }

    private int getSeasonalIcon(String tekufaName) {
        return switch (tekufaName) {
            case "Tevet", "טבת" -> R.drawable.winter;
            case "Nissan", "ניסן" -> R.drawable.spring;
            case "Tammuz", "תמוז" -> R.drawable.summer;
            default -> R.drawable.autumn;
        };
    }

    private Instant findTekufaTime(JewishDateInfo jewishDateInfo, LocalDate today) {
        // this code should be called on the day that the tekufa falls out, however, since the tekufa could be on a different gregorian date, go back 2 days and keep going forward until you find the tekufa.
        jewishDateInfo.setLocalDate(today.minusDays(2));
        Instant result = jewishDateInfo.getJewishCalendar().getTekufaAsInstant(true);
        while (result == null) {
            jewishDateInfo.setLocalDate(jewishDateInfo.getJewishCalendar().getLocalDate().plusDays(1));
            result = jewishDateInfo.getJewishCalendar().getTekufaAsInstant(true);
        }// Do not reset the date
        return result;
    }
}
