package com.ej.rovadiahyosefcalendar.classes.handasi

import android.app.Activity
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.ej.rovadiahyosefcalendar.activities.ZmanimAppWidget
import com.ej.rovadiahyosefcalendar.activities.ZmanimDetailedWidget
import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar
import com.ej.rovadiahyosefcalendar.notifications.ZmanimNotifications
import com.github.tttt55.materialyoupreferences.preferences.MaterialSwitchPreference

/**
 * The "(Geometric Testing)" switch. This file, [HandasiHazemanCalendar] and [HorizonGlow] are in src/debug only, and nothing in
 * src/main names them: src/debug's manifest starts this provider with the app, and it
 *  - fills in [ROZmanimCalendar.sCopyFactory] while the switch is on, so every copy of a calendar (the zmanim list, the next
 *    zman, the weekly view, the widgets and the notifications all work on copies) is a HandasiHazemanCalendar;
 *  - adds the switch to the Debug section of the settings, under the notification debug log.
 * Release builds have none of it: ROZmanimCalendar.sCopyFactory stays null and getCopy() works as it always has.
 */
class GeometricTesting : ContentProvider() {

    override fun onCreate(): Boolean {
        val app = context!!.applicationContext as Application
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        // after Application.onCreate (the refraction data store must be set up before Jerusalem's haze is read)
        Handler(Looper.getMainLooper()).post { apply(app, prefs, refresh = false) }
        app.registerActivityLifecycleCallbacks(addSwitchToSettings)
        appContext = app
        return true
    }

    private var appContext: Context? = null

    /** Kept as a field: SharedPreferences holds its listeners weakly. */
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == KEY || key == HandasiHazemanCalendar.ELEVATION_KEY) appContext?.let { apply(it, prefs, refresh = key == KEY) }
    }

    private fun apply(context: Context, prefs: SharedPreferences, refresh: Boolean) {
        if (prefs.getBoolean(KEY, false)) {
            HandasiHazemanCalendar.init(context)
            ROZmanimCalendar.sCopyFactory = java.util.function.BiFunction { geo, data -> HandasiHazemanCalendar(geo, data) }
        } else {
            ROZmanimCalendar.sCopyFactory = null
        }
        if (refresh) {// the notifications and the widgets show times from the other calendar now
            context.sendBroadcast(Intent(context, ZmanimNotifications::class.java))
            ZmanimAppWidget.updateAllWidgets(context)
            ZmanimDetailedWidget.updateAllWidgets(context)
        }
    }

    private val addSwitchToSettings = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            (activity as? FragmentActivity)?.supportFragmentManager?.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentCreated(fm: FragmentManager, f: Fragment, savedInstanceState: Bundle?) {
                    if (f is PreferenceFragmentCompat) addSwitch(f)
                }
            }, true)
        }
        override fun onActivityStarted(activity: Activity) {}
        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivityStopped(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }

    /** Under the notification debug log, in the Debug section (the only settings page that has it). */
    private fun addSwitch(fragment: PreferenceFragmentCompat) {
        val anchor = fragment.findPreference<androidx.preference.Preference>(ANCHOR_KEY) ?: return
        val section = anchor.parent ?: return
        if (section.findPreference<androidx.preference.Preference>(KEY) != null) return
        section.addPreference(MaterialSwitchPreference(fragment.requireContext(), null).apply {
            key = KEY
            title = "(Geometric Testing)"
            summary = "Experimental zmanim, for testing only."
            setDefaultValue(false)
            isPersistent = true
            order = anchor.order + 1
            isIconSpaceReserved = anchor.isIconSpaceReserved
        })
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0

    companion object {
        /** Settings key of the switch. */
        const val KEY = "geometricTesting"
        private const val ANCHOR_KEY = "showNotifDebugLog"
    }
}
