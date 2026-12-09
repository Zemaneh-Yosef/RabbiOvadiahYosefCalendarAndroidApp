package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar
import com.ej.rovadiahyosefcalendar.classes.testsupport.Fixtures
import com.ej.rovadiahyosefcalendar.classes.testsupport.J
import com.ej.rovadiahyosefcalendar.classes.testsupport.TestAir
import com.ej.rovadiahyosefcalendar.classes.testsupport.assertClose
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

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

    // ---- the iOS app's BaseLevelTests (fixtures astro-baselevel.json, from the website's getBaseLevel) ----

    private val fx = Fixtures.json("astro-baselevel.json")

    private fun compare(got: ROYSPACalculator.SetBaseLevel?, e: J, what: String) {
        if (got == null) { assertTrue("$what: expected $e, got null", e.isNull); return }
        assertFalse("$what: expected null", e.isNull)
        assertClose(got.baseM, e["baseM"].d, 1e-6, "base level m", "$what baseM")
        assertClose(got.aboveM, e["aboveM"].d, 1e-6, "base level m", "$what aboveM")
        assertClose(got.eyeM, e["eyeM"].d, 0.0, "base level m", "$what eyeM")
        assertClose(got.horizonKm, e["horizonKm"].d, 0.0, "base level km", "$what horizonKm")
        assertClose(got.apparentDeg, e["apparentDeg"].d, 1e-6, "base level deg", "$what apparentDeg")
        assertClose(got.fromKm, e["fromKm"].d, 1e-12, "base level km", "$what fromKm")
    }

    /**
     * The sea-level event's epoch ms, as the calculator gives it. ROYSPACalculator has getSunrises only, so the sunset comes from
     * getUTCSunset, put on the day (a whole number of days from the fixture's) nearest the fixture's own instant.
     */
    private fun seaLevelMs(calc: ROYSPACalculator, geo: GeoLocation, d: LocalDate, ev: SolarEvent, nearMs: Double): Double {
        if (ev == SolarEvent.SUNRISE) return calc.getSunrises(d, geo)[0]
        val base = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() + calc.getUTCSunset(d, geo, 90.0, false) * 3_600_000.0
        return base + Math.round((nearMs - base) / 86_400_000.0) * 86_400_000.0
    }

    @Test
    fun fromSet() {
        val sets = mapOf("vantage" to HorizonClient.parseSet(Fixtures.obj("horizon-jerusalem-vantage.json")),
            "coast" to HorizonClient.parseSet(Fixtures.obj("horizon-telaviv-coast.json")))
        val places = mapOf("Jerusalem" to Triple(31.778, 35.235, "Asia/Jerusalem"), "Tel Aviv" to Triple(32.08, 34.768, "Asia/Jerusalem"))
        for (r in fx["fromSet"].array) {
            val (lat, lon, tz) = places[r["place"].s]!!
            val geo = GeoLocation(r["place"].s, lat, lon, r["elevation"].d, ZoneId.of(tz))
            val calc = TestAir.calc(geo, r["air"].s)
            val d = TestAir.date(r["date"].s)
            val ev = SolarEvent.valueOf(r["event"].s.uppercase())
            val what = "${r["set"].s} ${r["elevation"].d} ${r["air"].s} ${r["date"].s} $ev"
            val sea = seaLevelMs(calc, geo, d, ev, r["seaLevelMs"].d)
            assertClose(sea, r["seaLevelMs"].d, 1.0, "epoch ms", what)
            // The instant the base level is looked up at is the fixture's, rounded to the millisecond (as the iOS test rounds its own):
            // the Sun's azimuth moves ~4e-6 deg per ms, so an instant a few microseconds off the fixture's (the solver's convergence)
            // could round to the next millisecond and miss the 1e-6 deg tolerance; `sea` itself is held to 1 ms above.
            val at = Instant.ofEpochMilli(Math.round(r["seaLevelMs"].d))
            val az = calc.getSolarAzimuth(at, geo)
            assertClose(az, r["azimuth"].d, 1e-6, "base level deg", "$what azimuth")
            val b = calc.baseLevel(d, geo, sets[r["set"].s]!!, ev, at)
            compare(b, r["base"], what)
            if (b != null && !r["listedUtc"].isNull) {
                // as ROZmanimCalendar's elevatedAt: the eye and the base below sea level raise both by the same amount
                val lift = maxOf(0.0, -minOf(b.eyeM, b.baseM))
                val g = GeoLocation(geo.locationName, geo.latitude, geo.longitude, b.eyeM + lift, geo.zoneId)
                g.setHorizonElevationAtSunrise(minOf(b.baseM, b.eyeM) + lift)
                g.setHorizonElevationAtSunset(minOf(b.baseM, b.eyeM) + lift)
                val utc = if (ev == SolarEvent.SUNRISE) calc.getUTCSunrise(d, g, 90.0, true) else calc.getUTCSunset(d, g, 90.0, true)
                assertClose(utc * 3600, r["listedUtc"].d * 3600, 1.0, "base-level elevated time s", what)
            }
        }
    }

    @Test
    fun direct() {
        val cands = fx["candidates"].array.map { set -> set.array.map { p -> p.doubles.toDoubleArray() } }
        for (r in fx["direct"].array) {
            val eye = r["eye"].d
            val geo = GeoLocation("Jerusalem", 31.778, 35.235, maxOf(0.0, eye), ZoneId.of("Asia/Jerusalem"))
            val calc = TestAir.calc(geo, r["air"].s)
            val b = calc.getBaseLevel(TestAir.date("2026-03-20"), geo, cands[r["candidates"].i], SolarEvent.SUNRISE, eye, r["ground"].d)
            val e = r["base"]
            val what = "cands ${r["candidates"].i} ${r["air"].s} eye $eye"
            if (b == null) { assertTrue(what, e.isNull); continue }
            assertFalse(what, e.isNull)
            assertClose(b.baseM, e["baseM"].d, 1e-6, "base level m", "$what baseM")
            assertClose(b.aboveM, e["aboveM"].d, 1e-6, "base level m", "$what aboveM")
            assertClose(b.horizonKm, e["horizonKm"].d, 0.0, "base level km", "$what horizonKm")
            assertClose(b.apparentDeg, e["apparentDeg"].d, 1e-6, "base level deg", "$what apparentDeg")
        }
    }
}
