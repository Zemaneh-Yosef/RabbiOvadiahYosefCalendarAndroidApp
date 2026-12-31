package com.ej.rovadiahyosefcalendar.activities;

import static android.content.Context.MODE_PRIVATE;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.SHARED_PREF;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.widget.RemoteViews;

import androidx.preference.PreferenceManager;

import com.ej.rovadiahyosefcalendar.R;
import com.ej.rovadiahyosefcalendar.classes.JewishDateInfo;
import com.ej.rovadiahyosefcalendar.classes.LocationResolver;
import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar;
import com.ej.rovadiahyosefcalendar.classes.SecondTreatment;
import com.ej.rovadiahyosefcalendar.classes.Utils;
import com.ej.rovadiahyosefcalendar.classes.ZmanListEntry;
import com.ej.rovadiahyosefcalendar.classes.ZmanListEntryType;
import com.ej.rovadiahyosefcalendar.classes.ZmanimFactory;
import com.ej.rovadiahyosefcalendar.classes.ZmanimNames;
import com.ej.rovadiahyosefcalendar.notifications.NotificationUtils;
import com.ej.rovadiahyosefcalendar.notifications.RefractionRefreshJob;
import com.kosherjava.zmanim.hebrewcalendar.HebrewDateFormatter;
import com.kosherjava.zmanim.util.GeoLocation;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public class ZmanimDetailedWidget extends AppWidgetProvider {

    private static SharedPreferences mSharedPreferences;
    private static SharedPreferences mSettingsPreferences;
    private static LocationResolver mLocationResolver;
    private static JewishDateInfo mJewishDateInfo;
    private static ROZmanimCalendar mROZmanimCalendar;

    static synchronized void updateAppWidget(Context context, AppWidgetManager appWidgetManager, int appWidgetId) {
        mLocationResolver = new LocationResolver(context, null);
        mSharedPreferences = context.getSharedPreferences(SHARED_PREF, MODE_PRIVATE);
        mSettingsPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        mROZmanimCalendar = new ROZmanimCalendar(mLocationResolver.getRealtimeNotificationData(null, true));
        if (mROZmanimCalendar.getGeoLocation().equals(new GeoLocation())) {
            return;
        }

        applyOffsets(mROZmanimCalendar);
        mJewishDateInfo = new JewishDateInfo(mSharedPreferences.getBoolean("inIsrael", false));
        mROZmanimCalendar.setToday(mJewishDateInfo, Instant.now());
        mJewishDateInfo.resetLocale(context);

        boolean isHebrewLocale = Utils.isLocaleHebrew(context);
        ZmanimNames zmanimNames = new ZmanimNames(
                mSharedPreferences.getBoolean("isZmanimInHebrew", false),
                mSharedPreferences.getBoolean("isZmanimEnglishTranslated", false),
                mSharedPreferences.getBoolean("isZmanimAmericanized", false));

        // Gregorian date
        LocalDate today = mROZmanimCalendar.getLocalDate();
        DateTimeFormatter gregorianFormat = DateTimeFormatter.ofPattern("d MMMM", isHebrewLocale ? Locale.forLanguageTag("he") : Locale.getDefault());
        String gregorianDate = today.format(gregorianFormat);

        // Location name
        String locationName = mROZmanimCalendar.getGeoLocation().getLocationName();
        if (locationName == null || locationName.isEmpty()) {
            locationName = mSharedPreferences.getString("name", "");
        }

        // Hebrew date (always in Hebrew format)
        HebrewDateFormatter hebrewDateFormatter = new HebrewDateFormatter();
        hebrewDateFormatter.setHebrewFormat(true);
        hebrewDateFormatter.setUseGershGershayim(false);
        String hebrewDate = hebrewDateFormatter.formatHebrewNumber(mJewishDateInfo.getJewishCalendar().getJewishDayOfMonth())
                + " " + hebrewDateFormatter.formatMonth(mJewishDateInfo.getJewishCalendar());

        // Parasha
        String parasha = mJewishDateInfo.getThisWeeksParsha();
        parasha = Utils.removeNikudAndTaamim(parasha);

        // Tachanun
        String tachanun = mJewishDateInfo.getIsTachanunSaid()
                .replace("No Tachanun today", "No Tachanun")
                .replace("There is Tachanun today", "Tachanun Today")
                .replace("Tachanun only in the morning", "Tachanun AM only");

        // Daf Yomi
        HebrewDateFormatter dafFormatter = new HebrewDateFormatter();
        dafFormatter.setUseGershGershayim(false);
        String dafYomi;
        if (mJewishDateInfo.getJewishCalendar().getDafYomiBavli() != null) {
            dafYomi = mJewishDateInfo.getJewishCalendar().getDafYomiBavli().getMasechta()
                    + " " + dafFormatter.formatHebrewNumber(mJewishDateInfo.getJewishCalendar().getDafYomiBavli().getDaf());
        } else {
            dafYomi = "";
        }

        // Build RemoteViews
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.zmanim_detailed_widget);
        views.setTextViewText(R.id.detailed_gregorian_date, gregorianDate);
        views.setTextViewText(R.id.detailed_location_name, locationName);
        views.setTextViewText(R.id.detailed_hebrew_date, hebrewDate);
        views.setTextViewText(R.id.detailed_parasha, parasha);
        views.setTextViewText(R.id.detailed_tachanun, tachanun);
        views.setTextViewText(R.id.detailed_daf_yomi, dafYomi);

        // The next upcoming zmanim, as many as fit
        mROZmanimCalendar.setAmudehHoraah(mSettingsPreferences.getBoolean("LuachAmudeiHoraah", false));
        int rows = rowsThatFit(appWidgetManager.getAppWidgetOptions(appWidgetId));
        views.removeAllViews(R.id.detailed_zmanim_list);
        for (ZmanListEntry zman : ZmanimFactory.getUpcomingZmanim(mROZmanimCalendar.getLocalDate(), mROZmanimCalendar, mJewishDateInfo, mSettingsPreferences, mSharedPreferences, rows)) {
            RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.zmanim_detailed_widget_row);
            row.setTextViewText(R.id.detailed_zman_title, zman.getTitle()
                    .replace(zmanimNames.getHalachaBerurahString(), zmanimNames.getAbbreviatedHalachaBerurahString())
                    .replace(zmanimNames.getYalkutYosefString(), zmanimNames.getAbbreviatedYalkutYosefString()));
            row.setTextViewText(R.id.detailed_zman_time, Utils.formatZmanTime(context, zman, mROZmanimCalendar.getGeoLocation().getZoneId()));
            views.addView(R.id.detailed_zmanim_list, row);
        }

        // Apply theme-aware colors
        applyDynamicColors(context, views);

        // Click to open app
        views.setOnClickPendingIntent(R.id.detailed_widget_container,
                PendingIntent.getActivity(context, 0,
                        new Intent(context, MainFragmentManagerActivity.class),
                        PendingIntent.FLAG_IMMUTABLE));

        appWidgetManager.updateAppWidget(appWidgetId, views);
    }

    private static void applyDynamicColors(Context context, RemoteViews views) {
        boolean nightMode = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        int locationColor;
        int secondaryTextColor;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            locationColor = context.getColor(nightMode
                    ? android.R.color.system_accent1_200
                    : android.R.color.system_accent1_600);
            secondaryTextColor = context.getColor(nightMode
                    ? android.R.color.system_accent2_200
                    : android.R.color.system_accent2_600);
        } else {
            // Before Android 12 the widget theme (Theme.DeviceDefault) is always dark
            locationColor = 0xFF64B5F6;
            secondaryTextColor = 0xFF9E8FA5;
        }

        views.setTextColor(R.id.detailed_location_name, locationColor);
        views.setTextColor(R.id.detailed_daf_yomi, secondaryTextColor);
    }

    // Approximate heights of the parts of the layout, in dp
    private static final int FIXED_CONTENT_HEIGHT_DP = 125;
    private static final int ZMAN_ROW_HEIGHT_DP = 25;
    private static final int DEFAULT_HEIGHT_DP = 180;
    private static final int MAX_ZMAN_ROWS = 12;

    private static int rowsThatFit(Bundle options) {
        // In portrait, launchers report the widget's height as the max height
        int heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
        if (heightDp <= 0) {
            heightDp = DEFAULT_HEIGHT_DP;
        }
        int rows = (heightDp - FIXED_CONTENT_HEIGHT_DP) / ZMAN_ROW_HEIGHT_DP;
        return Math.max(0, Math.min(MAX_ZMAN_ROWS, rows));
    }

    private static void applyOffsets(ROZmanimCalendar calendar) {
        String candles = mSettingsPreferences.getString("CandleLightingOffset", "20");
        calendar.setCandleLightingOffset(Utils.parseDoubleOrDefault(candles, 20));
        String shabbat = mSettingsPreferences.getString("EndOfShabbatOffset",
                mSharedPreferences.getBoolean("inIsrael", false) ? "30" : "40");
        calendar.setAteretTorahSunsetOffset(Utils.parseDoubleOrDefault(shabbat,
                mSharedPreferences.getBoolean("inIsrael", false) ? 30 : 40));
        if (mSharedPreferences.getBoolean("inIsrael", false) && shabbat.equals("40")) {
            calendar.setAteretTorahSunsetOffset(30);
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        final PendingResult pendingResult = goAsync();

        new Thread(() -> {
            try {
                for (int appWidgetId : appWidgetIds) {
                    updateAppWidget(context, appWidgetManager, appWidgetId);
                }
                scheduleUpdates(context);
                refreshRefractionData(context);
            } finally {
                pendingResult.finish();
            }
        }).start();
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager, int appWidgetId, Bundle newOptions) {
        final PendingResult pendingResult = goAsync();
        new Thread(() -> {
            try {
                updateAppWidget(context, appWidgetManager, appWidgetId);
            } finally {
                pendingResult.finish();
            }
        }).start();
    }

    private static void refreshRefractionData(Context context) {
        if (mROZmanimCalendar == null) return;
        GeoLocation geo = mROZmanimCalendar.getGeoLocation();
        if (!geo.equals(new GeoLocation())) {
            RefractionRefreshJob.schedule(context, geo.getLatitude(), geo.getLongitude());
        }
    }

    public static void updateAllWidgets(Context context) {
        int[] ids = AppWidgetManager.getInstance(context)
                .getAppWidgetIds(new ComponentName(context, ZmanimDetailedWidget.class));
        if (ids.length > 0) {
            context.sendBroadcast(new Intent(context, ZmanimDetailedWidget.class)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids));
        }
    }

    @Override
    public void onEnabled(Context context) {
        super.onEnabled(context);
    }

    @Override
    public void onDisabled(Context context) {
        super.onDisabled(context);
        cancelUpdates(context);
    }

    @Override
    public void onDeleted(Context context, int[] appWidgetIds) {
        super.onDeleted(context, appWidgetIds);
        scheduleUpdates(context);
    }

    private int[] getActiveWidgetIds(Context context) {
        return AppWidgetManager.getInstance(context)
                .getAppWidgetIds(new ComponentName(context, ZmanimDetailedWidget.class));
    }

    private void scheduleUpdates(Context context) {
        int[] activeWidgetIds = getActiveWidgetIds(context);
        if (activeWidgetIds.length > 0) {
            PendingIntent pendingIntent = getUpdatePendingIntent(context);
            AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (alarmManager != null) {
                ZmanListEntry nextZman = getNextUpcomingZman(context);
                if (nextZman != null && nextZman.getZman() != null) {
                    NotificationUtils.setExactAndAllowWhileIdle(alarmManager,
                            nextZman.getZman().toEpochMilli() + 100,
                            pendingIntent);
                }
            }
        }
    }

    private ZmanListEntry getNextUpcomingZman(Context context) {
        if (mROZmanimCalendar == null || mJewishDateInfo == null) {
            mLocationResolver = new LocationResolver(context, null);
            mSharedPreferences = context.getSharedPreferences(SHARED_PREF, MODE_PRIVATE);
            mSettingsPreferences = PreferenceManager.getDefaultSharedPreferences(context);
            mROZmanimCalendar = new ROZmanimCalendar(mLocationResolver.getRealtimeNotificationData(null, true));
            applyOffsets(mROZmanimCalendar);
            mJewishDateInfo = new JewishDateInfo(mSharedPreferences.getBoolean("inIsrael", false));
        }
        if (mSettingsPreferences == null || mSharedPreferences == null) {
            mSharedPreferences = context.getSharedPreferences(SHARED_PREF, MODE_PRIVATE);
            mSettingsPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        }
        ZmanListEntry nextZman = ZmanimFactory.getNextUpcomingZman(mROZmanimCalendar.getLocalDate(), mROZmanimCalendar, mJewishDateInfo, mSettingsPreferences, mSharedPreferences);
        if (nextZman == null || nextZman.getZman() == null) {
            nextZman = new ZmanListEntry("", Instant.now().plusSeconds(300), SecondTreatment.ROUND_EARLIER, ZmanListEntryType.UNSPECIFIED, "");
        }
        return nextZman;
    }

    private PendingIntent getUpdatePendingIntent(Context context) {
        int[] widgetIds = getActiveWidgetIds(context);
        Intent updateIntent = new Intent(context, ZmanimDetailedWidget.class)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, widgetIds);
        int requestCode = ZmanimDetailedWidget.class.getName().hashCode();
        return PendingIntent.getBroadcast(context, requestCode, updateIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void cancelUpdates(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            alarmManager.cancel(getUpdatePendingIntent(context));
        }
    }
}
