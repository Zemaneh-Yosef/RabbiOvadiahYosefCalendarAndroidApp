package com.ej.rovadiahyosefcalendar.classes

import com.ej.rovadiahyosefcalendar.classes.royzmanim.AtmosphereProvider
import com.ej.rovadiahyosefcalendar.classes.royzmanim.EventNormals
import com.ej.rovadiahyosefcalendar.classes.royzmanim.Refraction
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository
import com.ej.rovadiahyosefcalendar.classes.royzmanim.SurfaceAir
import com.ej.rovadiahyosefcalendar.classes.testsupport.DataHarness
import com.kosherjava.zmanim.util.GeoLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The degree-based dawn and nightfall count from 17 March in the place's monthly average air, and haze never moves tzet past solar
 * midnight (the website's _tests/core/equinox-reference.test.mjs; app/CALCULATION-INVARIANTS.md).
 */
class EquinoxReferenceTest {
    @get:Rule val data = DataHarness()

    private val newYork = GeoLocation("test", 40.71, -74.0, 0.0, ZoneId.of("America/New_York"))
    private val june = LocalDate.of(2027, 6, 1)

    private fun normals(c: Double) = EventNormals(DoubleArray(12) { c }, DoubleArray(12) { c + 5 }, 0.0, 2011 to 2025, "test")

    /** A forecast for every day, at 15 degrees but on 17 March. */
    private fun forecast(march: Double) = AtmosphereProvider { d, _, _ -> SurfaceAir(if (d.monthValue == 3 && d.dayOfMonth == 17) march else 15.0) }

    private fun calendar(march: Double, normals: EventNormals?, date: LocalDate): ROZmanimCalendar {
        val provider = Refraction.chainProviders(forecast(march), normals?.provider())
        return ROZmanimCalendar(newYork, RefractionRepository.RefractionData(provider, null, null, normals, null, 1L, true, emptyList())).also {
            it.isUseElevation = false
            it.setAmudehHoraah(true)
            it.localDate = date
        }
    }

    private fun times(c: ROZmanimCalendar): List<Instant> = listOf(c.alotHashachar!!, c.tzeit!!)

    @Test
    fun marchWeatherDoesNotMoveTheYearButItsAverageDoes() {
        val mild = times(calendar(15.0, normals(8.0), june))
        assertEquals(mild, times(calendar(-5.0, normals(8.0), june)))
        assertNotEquals(mild, times(calendar(15.0, normals(-8.0), june)))
        // no averages at hand: standard air, not that day's weather
        assertEquals(times(calendar(15.0, null, june)), times(calendar(-5.0, null, june)))
    }

    @Test
    fun theDaysOwnSunsetKeepsItsWeather() {
        val march = LocalDate.of(2027, 3, 17)
        val cold = calendar(-5.0, normals(8.0), march)
        times(cold)
        assertNotEquals(calendar(15.0, normals(8.0), march).seaLevelSunset, cold.seaLevelSunset)
        assertEquals(march, cold.localDate)
    }

    @Test
    fun aDateHasTheSameTimesHoweverTheCalendarGotToIt() {
        val reused = calendar(-5.0, normals(8.0), LocalDate.of(2026, 12, 25))
        for (date in listOf(LocalDate.of(2027, 1, 1), june, LocalDate.of(2028, 2, 29), LocalDate.of(2026, 7, 1))) {
            reused.localDate = date
            assertEquals("$date", times(calendar(-5.0, normals(8.0), date)), times(reused))
        }
    }

    @Test
    fun hazeNeverMovesTzetPastSolarMidnight() {
        val north = GeoLocation("test", 59.4, 25.7, 0.0, ZoneId.of("Europe/Helsinki"))
        var delay = Duration.ZERO
        val calendar = object : ROZmanimCalendar(north, null) { override fun getHazeDelay(degree: Double): Duration = delay }
        calendar.localDate = june
        val plain = calendar.getDegreeTzetWithHaze(7.165)
        val midnight = calendar.solarMidnight
        val room = Duration.between(plain, midnight)
        assertTrue("$room", room > Duration.ofMinutes(1))
        delay = room.plusMinutes(5)
        assertEquals(midnight, calendar.getDegreeTzetWithHaze(7.165))
        delay = Duration.ofMinutes(1) // a delay with room is unchanged
        assertEquals(plain.plus(delay), calendar.getDegreeTzetWithHaze(7.165))
        delay = Duration.ofMinutes(-1)
        assertEquals(plain.plus(delay), calendar.getDegreeTzetWithHaze(7.165))
    }
}
