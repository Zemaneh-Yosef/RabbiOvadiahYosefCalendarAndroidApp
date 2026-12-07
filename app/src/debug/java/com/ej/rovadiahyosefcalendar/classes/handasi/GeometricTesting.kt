package com.ej.rovadiahyosefcalendar.classes.handasi

import android.content.Context
import androidx.preference.PreferenceManager
import com.ej.rovadiahyosefcalendar.BuildConfig
import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository.RefractionData
import com.kosherjava.zmanim.util.GeoLocation

/**
 * The debug-only "(Geometric Testing)" setting: while it is on, every calendar the app builds is a [HandasiHazemanCalendar]
 * instead of a [ROZmanimCalendar]. This file, HandasiHazemanCalendar and HorizonGlow exist only in debug builds (src/debug);
 * release builds get the stand-in in src/release, which always builds ROZmanimCalendar. Keep the two APIs the same.
 */
object GeometricTesting {
    /** Settings key of the switch (debug section of the settings). */
    const val KEY = "geometricTesting"

    /** Settings whose change means [init] must run again. */
    @JvmField
    val SETTINGS_KEYS = setOf(KEY, HandasiHazemanCalendar.ELEVATION_KEY)

    /** Whether the calendars built now are HandasiHazemanCalendar. */
    @JvmStatic
    @Volatile
    var enabled = false
        private set

    /** Reads the setting (when the app starts and when it changes). */
    @JvmStatic
    fun init(context: Context) {
        enabled = BuildConfig.DEBUG && PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY, false)
        if (enabled) HandasiHazemanCalendar.init(context)
    }

    /** A calendar for [location]: HandasiHazemanCalendar while testing, else ROZmanimCalendar. */
    @JvmStatic
    fun calendar(location: GeoLocation): ROZmanimCalendar =
        if (enabled) HandasiHazemanCalendar(location) else ROZmanimCalendar(location)

    /** A calendar for [location] with its refraction data: HandasiHazemanCalendar while testing, else ROZmanimCalendar. */
    @JvmStatic
    fun calendar(location: GeoLocation, refractionData: RefractionData?): ROZmanimCalendar =
        if (enabled) HandasiHazemanCalendar(location, refractionData) else ROZmanimCalendar(location, refractionData)
}
