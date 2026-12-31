package com.ej.rovadiahyosefcalendar.activities.ui.zmanim

import android.content.Context
import androidx.preference.PreferenceManager
import androidx.test.platform.app.InstrumentationRegistry
import com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity
import com.ej.rovadiahyosefcalendar.classes.DailyEntriesBuilder
import com.ej.rovadiahyosefcalendar.classes.JewishDateInfo
import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WeekBuilderTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val date = LocalDate.of(2026, 12, 31)
    private val makams = JSONArray(List(64) { "makam" })

    private fun calendar() = ROZmanimCalendar(GeoLocation("", 40.7, -74.0, 0.0, ZoneId.of("America/New_York"))).apply { localDate = date }
    private fun dateInfo() = JewishDateInfo(false).apply { resetLocale(context); setLocalDate(date) }

    @Before fun preferences() {
        MainFragmentManagerActivity.sSharedPreferences =
            context.getSharedPreferences(MainFragmentManagerActivity.SHARED_PREF, Context.MODE_PRIVATE)
        MainFragmentManagerActivity.sSettingsPreferences = PreferenceManager.getDefaultSharedPreferences(context)
    }

    @Test fun weekHoldsEachDaysOwnTimesAndLeavesTheSharedDateAlone() {
        val shownDate = MainFragmentManagerActivity.sROZmanimCalendar.localDate
        val shownJewishDay = MainFragmentManagerActivity.sJewishDateInfo.jewishCalendar.localDate
        val week = checkNotNull(WeekBuilder.build(context, calendar(), dateInfo(), date, makams) { false })
        assertEquals(LocalDate.of(2026, 12, 27), week.sunday)
        assertEquals((0L..6L).map { week.sunday.plusDays(it) }, week.days.map { it.date })
        val zone = ZoneId.of("America/New_York")
        for (day in week.days) {
            val alone = calendar().apply { localDate = day.date }
            assertTrue("${day.date}: its own sunset", day.zmanim.any { it.time == alone.listedSunset })
            assertEquals(day.date, day.zmanim.first { it.time != null }.time!!.atZone(zone).toLocalDate())
        }
        assertTrue(week.monthYear, week.monthYear.contains("2026 / 2027"))
        assertEquals(shownDate, MainFragmentManagerActivity.sROZmanimCalendar.localDate)
        assertEquals(shownJewishDay, MainFragmentManagerActivity.sJewishDateInfo.jewishCalendar.localDate)
    }

    @Test fun aWeekThatIsNotNeededAnymoreStops() {
        var asked = 0
        assertNull(WeekBuilder.build(context, calendar(), dateInfo(), date, makams) { ++asked == 3 })
        assertEquals(3, asked)
    }

    @Test fun aDayIsBuiltFromTheCopiesItIsGiven() {
        val calendar = calendar()
        val dateInfo = dateInfo()
        val entries = DailyEntriesBuilder.build(context, calendar, dateInfo, date, false)
        assertTrue(entries.any { it.zman != null && it.zman == calendar.listedSunset })
        assertEquals(date, calendar.localDate)
        assertEquals(date, dateInfo.jewishCalendar.localDate)
    }
}
