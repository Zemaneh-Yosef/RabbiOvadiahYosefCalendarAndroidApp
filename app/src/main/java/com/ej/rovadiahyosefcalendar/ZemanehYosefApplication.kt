package com.ej.rovadiahyosefcalendar

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.preference.PreferenceManager
import java.time.LocalDate
import com.google.android.material.color.DynamicColors
import com.ej.rovadiahyosefcalendar.classes.DpadSupport
import com.ej.rovadiahyosefcalendar.classes.ElevationSetting
import com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity
import com.ej.rovadiahyosefcalendar.activities.ZmanimAppWidget
import com.ej.rovadiahyosefcalendar.activities.ZmanimDetailedWidget
import com.ej.rovadiahyosefcalendar.classes.WatchZmanimSync
import com.ej.rovadiahyosefcalendar.classes.netz.TerrainTiles
import com.ej.rovadiahyosefcalendar.notifications.ZmanimNotifications
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionSupport

/**
 * Installs D-pad support and sets up the refraction data store before any calendar is built (activities, widgets, notifications and boot receivers all
 * build ROZmanimCalendar objects, which read the stored weather / terrain / haze data for their place).
 */
class ZemanehYosefApplication : Application() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Retain warm results on a brief switch to another screen. Reclaim them when the process is expendable.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            TerrainTiles.releaseDecodedTiles()
            RefractionSupport.releaseUnusedMemory()
        }
    }

    override fun onCreate() {
        super.onCreate()
        DynamicColors.applyToActivitiesIfAvailable(this)
        DpadSupport.install(this)// D-pad focus ring and TV keyboard, in every screen
        RefractionRepository.init(this)
        RefractionRepository.preloadLastUsed()// in the background: the first screen then finds the data in memory
        WatchZmanimSync.init(this)
        // New data for a place: the watch gets the times they change (building its table computes its visible sunrises itself),
        // the zman notifications are set again and the widget is redrawn with them (they move the times both show)
        RefractionRepository.addDataListener { _, _ ->
            WatchZmanimSync.requestSync(this, false)
            scheduleNotificationsAndWidgetUpdate()
        }
        // A visible sunrise finished computing: only one the notifications or the widget use (yesterday to tomorrow) sets them
        // again. One for another date, e.g. a day the user went to in the app, changes nothing there.
        RefractionSupport.addVisibleSunriseListener { geo, date ->
            val today = LocalDate.now(geo.zoneId)
            if (!date.isBefore(today.minusDays(1)) && !date.isAfter(today.plusDays(1))) scheduleNotificationsAndWidgetUpdate()
        }
        val settings = PreferenceManager.getDefaultSharedPreferences(this)
        RefractionSupport.weather = settings.getBoolean(PREF_REFRACTION, true)
        ElevationSetting.removeRetiredKeys(this)// the old elevation and terrain switches are reset: not read any more
        RefractionSupport.elevation = ElevationSetting.isEnabled(this)
        RefractionSupport.hazeTzet = settings.getBoolean(PREF_HAZE_TZET, true)
        RefractionSupport.humidity = settings.getBoolean(PREF_HUMIDITY, false)
        settings.registerOnSharedPreferenceChangeListener(settingsListener)
        // the elevation setting's default follows whether the user is in Israel, and whether the refraction server can be reached
        getSharedPreferences(MainFragmentManagerActivity.SHARED_PREF, android.content.Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(appPrefsListener)
        ElevationSetting.addDefaultListener { handler.post { elevationSettingMayHaveChanged() } }
        // a location's elevation replaced in the background (the server's height for AWS's stand-in): the times move with it
        ElevationSetting.addElevationListener { name -> handler.post { elevationChanged(name) } }
        registerActivityLifecycleCallbacks(foreground)
    }

    // While any screen is showing, the weather is refreshed when it goes stale (every 3 hours), not only when a screen opens:
    // someone can leave the Netz countdown or the zmanim open all night. The screens listening to RefractionRepository redraw.
    private val handler = Handler(Looper.getMainLooper())

    /** Several data updates in a row (e.g. the visible sunrise of each day finishing) make one update. */
    private val updateNotificationsAndWidget = Runnable {
        sendBroadcast(Intent(this, ZmanimNotifications::class.java))
        ZmanimAppWidget.updateAllWidgets(this)
        ZmanimDetailedWidget.updateAllWidgets(this)
    }
    private fun scheduleNotificationsAndWidgetUpdate() {
        handler.post {
            handler.removeCallbacks(updateNotificationsAndWidget)
            handler.postDelayed(updateNotificationsAndWidget, 3000)
        }
    }

    private var startedActivities = 0
    private val refreshTick = object : Runnable {
        override fun run() {
            handler.postDelayed(this, RefractionRepository.refreshLastPlace())
        }
    }
    private val foreground = object : ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
            if (startedActivities++ == 0) handler.post(refreshTick)
        }
        override fun onActivityStopped(activity: Activity) {
            if (--startedActivities == 0) handler.removeCallbacks(refreshTick)
        }
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }

    /** Kept as a field: SharedPreferences holds its listeners weakly. */
    private val settingsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        when (key) {
            PREF_REFRACTION -> RefractionSupport.weather = prefs.getBoolean(PREF_REFRACTION, true)
            PREF_HAZE_TZET -> RefractionSupport.hazeTzet = prefs.getBoolean(PREF_HAZE_TZET, true)
            PREF_HUMIDITY -> RefractionSupport.humidity = prefs.getBoolean(PREF_HUMIDITY, false)
        }
        if (key == ElevationSetting.KEY) {
            elevationSettingMayHaveChanged()
        } else if (key == PREF_REFRACTION || key == PREF_HAZE_TZET || key == PREF_HUMIDITY) {
            RefractionRepository.settingsChanged()
            settingsChangedTimes()
        }
    }

    /** Kept as a field: SharedPreferences holds its listeners weakly. In Israel or not decides the elevation setting's fallback. */
    private val appPrefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "inIsrael") elevationSettingMayHaveChanged()
    }

    /**
     * The elevation setting (or its default) may have changed: the elevated times follow it. The data don't depend on it, so nothing is
     * downloaded or read again, and the visible sunrise stays as it is.
     */
    private fun elevationSettingMayHaveChanged() {
        val enabled = ElevationSetting.isEnabled(this)
        if (RefractionSupport.elevation == enabled) return
        RefractionSupport.elevation = enabled
        val stored = if (!enabled) null else getSharedPreferences(MainFragmentManagerActivity.SHARED_PREF, android.content.Context.MODE_PRIVATE)
            .getString("elevation" + MainFragmentManagerActivity.sCurrentLocationName, null)
        MainFragmentManagerActivity.sElevation = com.ej.rovadiahyosefcalendar.classes.Utils.parseDoubleOrDefault(stored ?: "0", 0.0)
        RefractionRepository.notifyListeners(MainFragmentManagerActivity.sLatitude, MainFragmentManagerActivity.sLongitude)
        settingsChangedTimes()
    }

    /**
     * A location's stored elevation changed after its times were shown (the refraction server answered after AWS stood in). If it
     * is the current location's, the shared elevation takes it and the zmanim screens (and Netz) recompute, as when new refraction
     * data land; the watch, the notifications and the widget get the new times too.
     */
    private fun elevationChanged(name: String) {
        if (name != MainFragmentManagerActivity.sCurrentLocationName || !ElevationSetting.isEnabled(this)) return
        val stored = getSharedPreferences(MainFragmentManagerActivity.SHARED_PREF, android.content.Context.MODE_PRIVATE).getString("elevation$name", null)
        MainFragmentManagerActivity.sElevation = com.ej.rovadiahyosefcalendar.classes.Utils.parseDoubleOrDefault(stored, MainFragmentManagerActivity.sElevation)
        RefractionRepository.notifyListeners(MainFragmentManagerActivity.sLatitude, MainFragmentManagerActivity.sLongitude)
        settingsChangedTimes()
    }

    /** A switch changed the times: the watch, the notifications and the widget get them. */
    private fun settingsChangedTimes() {
        WatchZmanimSync.requestSync(this, false)
        handler.removeCallbacks(updateNotificationsAndWidget)
        updateNotificationsAndWidget.run()// the switches change the times the notifications and the widget show
    }

    companion object {
        /** Settings: use the weather for the zmanim (the website's refraction data). */
        const val PREF_REFRACTION = "useRefractionData"
        /** Settings: move Tzet by degrees by the evening's haze (its haze data are downloaded only while on). */
        const val PREF_HAZE_TZET = "useHazeTzet"
        /** Settings: water vapour in the refraction (the website's refrHumidity; its dew points are downloaded only while on). */
        const val PREF_HUMIDITY = "refrHumidity"
    }
}
