package com.ej.rovadiahyosefcalendar.classes.handasi

import android.content.Context
import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository.RefractionData
import com.kosherjava.zmanim.util.GeoLocation

/**
 * Release stand-in for the debug-only "(Geometric Testing)" setting (the real one is in src/debug): it is never on, and every
 * calendar is a [ROZmanimCalendar]. Keep this API the same as the debug one.
 */
object GeometricTesting {
    const val KEY = "geometricTesting"

    @JvmField
    val SETTINGS_KEYS = emptySet<String>()

    @JvmStatic
    val enabled = false

    @JvmStatic
    fun init(context: Context) {}

    @JvmStatic
    fun calendar(location: GeoLocation): ROZmanimCalendar = ROZmanimCalendar(location)

    @JvmStatic
    fun calendar(location: GeoLocation, refractionData: RefractionData?): ROZmanimCalendar = ROZmanimCalendar(location, refractionData)
}
