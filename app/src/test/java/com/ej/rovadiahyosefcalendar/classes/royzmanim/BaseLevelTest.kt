package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar
import com.kosherjava.zmanim.ZmanimCalendar
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

/**
 * The base level (ROZmanimCalendar's listed and hours' pairs) against the iOS app's ROYZmanimKit, whose base level matches the
 * website's to the millisecond. Standard air (no weather), the terrain horizon of a few vantage points around Jerusalem with the
 * server's base candidates (horizon-jerusalem-base.json, from /v1/horizon?area=auto, cut to the directions of these dates).
 */
class BaseLevelTest {
    private val set = HorizonClient.parseSet(JSONObject(javaClass.classLoader!!.getResource("horizon-jerusalem-base.json")!!.readText()))
    private fun geo() = GeoLocation("Jerusalem", 31.778, 35.235, 754.0, ZoneId.of("Asia/Jerusalem"))
    private fun data(horizon: HorizonSet?) = RefractionRepository.RefractionData(null, horizon, null, null, null, null, false, emptyList())

    /** date: sunrise base, sunset base (m), hours from sunset, then listed sunrise, listed sunset, hours sunrise, hours sunset (epoch ms). */
    private val ios = mapOf(
        "2026-03-20" to doubleArrayOf(569.4920959472656, 0.0, 1.0, 1773978058687.0, 1774022101522.0, 1773977911280.0, 1774022101522.0),
        "2026-06-21" to doubleArrayOf(556.7780029296877, 0.0, 1.0, 1782009090782.0, 1782060775013.0, 1782008927550.0, 1782060775013.0),
        "2026-12-03" to doubleArrayOf(644.0846069335937, 0.0, 1.0, 1796271647753.0, 1796308795912.0, 1796271449218.0, 1796308795912.0),
    )

    @Test
    fun serverBaseCandidatesAreParsed() {
        assertTrue(set.points.any { p -> listOfNotNull(p.sunrise, p.sunset).any { pr -> pr.points.any { (it as? DemHorizonPoint)?.baseCandidates?.isNotEmpty() == true } } })
    }

    @Test
    fun listedAndHoursPairsMatchIos() {
        val cal = ROZmanimCalendar(geo(), data(set))
        assertTrue(cal.isBaseLevelAvailable)
        for ((date, want) in ios) {
            cal.localDate = LocalDate.parse(date)
            val day = cal.baseLevelDay
            assertNotNull(date, day)
            assertEquals("$date sunrise base", want[0], day!!.sunriseBaseM(), 0.1)
            assertEquals("$date sunset base", want[1], day.sunsetBaseM(), 0.1)
            assertEquals("$date hours from sunset", want[2] == 1.0, day.hoursFromSunset())
            assertEquals("$date listed sunrise", want[3], cal.listedSunrise.toEpochMilli().toDouble(), 1.0)
            assertEquals("$date listed sunset", want[4], cal.listedSunset.toEpochMilli().toDouble(), 1.0)
            assertEquals("$date hours sunrise", want[5], cal.sunriseBasedOnElevationSetting.toEpochMilli().toDouble(), 1.0)
            assertEquals("$date hours sunset", want[6], cal.sunsetBasedOnElevationSetting.toEpochMilli().toDouble(), 1.0)
            assertEquals(cal.listedSunrise, cal.sunrise)
            assertEquals(cal.listedSunset, cal.sunset)
            // sunset, candle lighting and fixed-minute tzeit count from the listed sunset
            assertEquals(cal.listedSunset.minus(Duration.ofMinutes(cal.candleLightingOffset.toLong())), cal.candleLighting)
            assertEquals(cal.listedSunset.plus(Duration.ofMinutes(40)), cal.tzaisAteretTorah)
            // the Mishor row: the later of the sea-level and the listed sunrise
            assertEquals(maxOf(cal.seaLevelSunrise, cal.listedSunrise), cal.haNetzFallback)
        }
    }

    @Test
    fun withoutAHorizonTheTimesAreKosherJavas() {
        val cal = ROZmanimCalendar(geo(), data(null))
        cal.localDate = LocalDate.parse("2026-12-03")
        assertFalse(cal.isBaseLevelAvailable)
        assertNull(cal.baseLevelDay)
        val plain = ZmanimCalendar(geo()).apply { astronomicalCalculator = cal.astronomicalCalculator; isUseElevation = true; localDate = cal.localDate }
        assertEquals(plain.sunset, cal.listedSunset)
        assertEquals(plain.sunset, cal.sunsetBasedOnElevationSetting)
        assertEquals(plain.sunrise, cal.listedSunrise)
    }

    @Test
    fun copiesKeepTheBaseLevel() {
        val cal = ROZmanimCalendar(geo(), data(set))
        cal.localDate = LocalDate.parse("2026-12-03")
        val copy = cal.copy
        assertEquals(cal.listedSunset, copy.listedSunset)
        assertEquals(cal.sunriseBasedOnElevationSetting, copy.sunriseBasedOnElevationSetting)
    }
}
