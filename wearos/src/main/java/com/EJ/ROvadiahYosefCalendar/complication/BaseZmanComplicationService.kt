package com.EJ.ROvadiahYosefCalendar.complication

import android.content.Context
import android.content.SharedPreferences
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import com.EJ.ROvadiahYosefCalendar.classes.JewishDateInfo
import com.EJ.ROvadiahYosefCalendar.classes.LocationResolver
import com.EJ.ROvadiahYosefCalendar.classes.ROZmanimCalendar
import com.EJ.ROvadiahYosefCalendar.classes.SecondTreatment
import com.EJ.ROvadiahYosefCalendar.classes.Utils
import com.EJ.ROvadiahYosefCalendar.classes.ZmanListEntry
import com.EJ.ROvadiahYosefCalendar.classes.ZmanimFactory
import com.EJ.ROvadiahYosefCalendar.presentation.MainActivity
import com.kosherjava.zmanim.util.GeoLocation
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Calendar
import java.util.Date
import java.util.Locale

abstract class BaseZmanComplicationService : SuspendingTimelineComplicationDataSourceService() {

    protected lateinit var sharedPref: SharedPreferences
    protected var mROZmanimCalendar = ROZmanimCalendar(GeoLocation(), null)
    protected var mJewishDateInfo = JewishDateInfo(false)

    /** Every zman still to come today and tomorrow, soonest first. */
    protected fun getUpcomingZmanim(context: Context?): List<ZmanListEntry> {
        if (context != null) {
            sharedPref = context.getSharedPreferences(MainActivity.SHARED_PREF, MODE_PRIVATE)
        }
        mROZmanimCalendar = ROZmanimCalendar(LocationResolver.getLastGeoLocation(sharedPref), sharedPref)
        mROZmanimCalendar.candleLightingOffset =
            sharedPref.getString("CandleLightingOffset", "20")?.toDoubleOrNull() ?: 20.0
        mROZmanimCalendar.ateretTorahSunsetOffset =
            sharedPref.getString("EndOfShabbatOffset", null)?.toDoubleOrNull()
                ?: if (sharedPref.getBoolean("inIsrael", false)) 30.0 else 40.0
        if (sharedPref.getBoolean("inIsrael", false) &&
            sharedPref.getString("EndOfShabbatOffset", "40") == "40") {
            mROZmanimCalendar.ateretTorahSunsetOffset = 30.0
        }

        var sUserIsOffline = false
        var elevation: Double
        if (mROZmanimCalendar.geoLocation.locationName.contains("Lat:") &&
            mROZmanimCalendar.geoLocation.locationName.contains("Long:") &&
            sharedPref.getBoolean("SetElevationToLastKnownLocation", false)) {
            sUserIsOffline = true
            elevation = sharedPref.getString("elevation" + sharedPref.getString("name", ""), "0")
                ?.toDoubleOrNull() ?: 0.0
        } else {
            elevation = sharedPref.getString("elevation${mROZmanimCalendar.geoLocation.locationName}", "0")
                ?.toDoubleOrNull() ?: 0.0
        }
        if (!sUserIsOffline && sharedPref.getBoolean("useGroundAndHorizonElevation", true) &&
            !sharedPref.getBoolean("LuachAmudeiHoraah", false)) {
            elevation = sharedPref.getString("elevation${mROZmanimCalendar.geoLocation.locationName}", "0")
                ?.toDoubleOrNull() ?: 0.0
        }
        if (!sharedPref.getBoolean("useGroundAndHorizonElevation", true)) elevation = 0.0
        mROZmanimCalendar.geoLocation.elevation = elevation.coerceAtLeast(0.0) //GeoLocation.setElevation rejects negative values

        mJewishDateInfo.resetLocale(baseContext)
        mJewishDateInfo.jewishCalendar.inIsrael = sharedPref.getBoolean("inIsrael", false)

        return ZmanimFactory.getUpcomingZmanim(LocalDate.now(mROZmanimCalendar.geoLocation.zoneId), mROZmanimCalendar, mJewishDateInfo, sharedPref)
    }

    /**
     * The next zman now, then each later one from the moment the one before it passes,
     * so the watch face moves on by itself instead of waiting for an update.
     */
    protected fun timelineOf(zmanim: List<ZmanListEntry>, build: (ZmanListEntry, Boolean) -> ComplicationData?): ComplicationDataTimeline? {
        val first = build(zmanim.firstOrNull() ?: return null, true) ?: return null
        val entries = zmanim.zipWithNext { previous, zman ->
            if (!zman.zman.isAfter(previous.zman)) null // two zmanim at the same moment: the first already covers it
            else build(zman, false)?.let { TimelineEntry(TimeInterval(previous.zman, zman.zman), it) }
        }.filterNotNull()
        return ComplicationDataTimeline(first, entries)
    }

    fun shortenTitle(raw: String): String {
        var s = raw
            .replace("סוף זמן ", "")
            .replace("עלות השחר",   "עלות")
            .replace("ברכות שמע",   "ב. שמע")
            .replace("צאת הכוכבים", "צאת הכו׳")
            .replace("מנחה גדולה",  "מנחה ג׳")
            .replace("מנחה קטנה",   "מנחה ק׳")
            .replace("פלג המנחה",   "פלג")
            .replace("חצות הלילה",  "חצות ל׳")
            .replace("הדלקת נרות",  "הדלקה")
            .replace("רבינו תם",   "ר\"ת")
            .replace("הלכה ברורה",   "ה\"ב")
            .replace("ילקוט יוסף",   "י\"י")
            .replace("Earliest ", "")
            .replace("Sof Zeman ", "")
            .replace("Latest ", "")
            .replace("Alot HaShachar",   "Alot")
            .replace("Mincha Gedola",    "Min. G.")
            .replace("Minḥa Gedola",    "Min. G.")
            .replace("Mincha Ketana",    "Min. K.")
            .replace("Minḥa Ketana",    "Min. K.")
            .replace("Pelag HaMincha",    "Pelag")
            .replace("Halacha Berura",    "H\"B")
            .replace("Yalkut Yosef",    "Y\"Y")
            .replace("Candle Lighting",  "Candles")
            .replace("Ha'Kokhavim", "")
            .replace("Ha'Kochavim", "")
            .replace("Rabbenu Tam",   "R.T.")
            .trim()

        if (s.length > 10) s = s.take(10).trimEnd()
        return s
    }
}