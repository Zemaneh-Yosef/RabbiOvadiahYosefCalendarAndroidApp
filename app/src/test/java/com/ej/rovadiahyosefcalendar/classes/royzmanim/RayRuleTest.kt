package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.testsupport.Fixtures
import com.ej.rovadiahyosefcalendar.classes.testsupport.J
import com.ej.rovadiahyosefcalendar.classes.testsupport.TestAir
import com.ej.rovadiahyosefcalendar.classes.testsupport.assertClose
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Rays a duct holds, the three-second rule of the visible sunrise, its fallback to average air, and vantage points left out, against the
 * website's solver (astro-rays.json, from the iOS app's generate-rays.mjs). The rules are in CALCULATION-INVARIANTS.md.
 */
class RayRuleTest {
    private val fx = Fixtures.json("astro-rays.json")
    private val earthM = fx["earthM"].d
    private val date = TestAir.date("2026-12-27")
    /** 0.01 ms of sunrise: the Sun climbs at most 15" a second */
    private val agreesDeg = 1e-5 * 15 / 3600

    @After fun usualSteps() { Refraction.mostRaySteps = Refraction.RAY_MOST_STEPS }

    /** The website's duct-air.mjs: warmer by [rise] C from 25 to 200 m than at 2 m, the same all along the path. */
    private fun duct(rise: Double): List<PathProfile> {
        val hs = doubleArrayOf(2.0, 25.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 3000.0, 9000.0)
        val ts = doubleArrayOf(4.0, 4 + rise, 4 + rise, 4 + rise, 4 + rise, 6.0, 3.0, -9.0, -47.0)
        var p = 1013.25
        val levels = hs.indices.map { i ->
            if (i > 0) p *= exp(-9.80665 * (hs[i] - hs[i - 1]) / (287.053 * (273.15 + (ts[i - 1] + ts[i]) / 2)))
            ProfileLevel(hs[i], ts[i], p)
        }
        return listOf(0.0, 10.0, 25.0, 50.0, 100.0, 200.0, 400.0).map { PathProfile(it, levels = levels) }
    }
    private fun medium(path: List<PathProfile>) = Refraction.createPathAtmosphere(path, null, surfaceLayer = false, latitudeDeg = 45.0)
    private fun pathOf(j: J) = ServerPathAtmosphere.parseProfiles(j.arr)
    private fun place(eyeM: Double) = GeoLocation("made up", 45.0, 12.0, eyeM, ZoneId.of("Europe/Rome"))
    private fun flat(deg: Double, from: Double = 105.0) = HorizonProfile(List(9) { ObservedHorizonPoint(from + 5 * it, deg) })
    private fun provider(rise: Double, monthly: Boolean = false): AtmosphereProvider {
        val spec = PathAir(duct(rise), "duct$rise")
        val forecast = AtmosphereProvider { _, _, _ -> spec }
        if (!monthly) return forecast
        val a = fx["averages"]
        return Refraction.chainProviders(forecast, Refraction.monthlyClimate(Refraction.MonthlyNormals(a["minC"].doubles.toDoubleArray(), a["meanC"].doubles.toDoubleArray())))
    }
    private fun calculator(provider: AtmosphereProvider?, cores: Int? = null) = ROYSPACalculator().apply {
        configureForLocation(place(0.0))
        setAtmosphereProvider(provider)
        if (cores != null) parallelism = cores
    }
    private fun set(height: Double, elevations: List<Double>) = HorizonSet("vantage", elevations.mapIndexed { i, e ->
        HorizonSetPoint(45 + i / 1000.0, 12.0, 0.0, height, HorizonProfile(List(200) { ObservedHorizonPoint(100 + it / 5.0, e) }), null)
    }, fullHorizons = true)

    // ---- rays ----

    @Test
    fun rays() {
        for (c in fx["rays"].array) {
            val m = medium(pathOf(c["path"]))
            for (r in c["rays"].array)
                assertClose(m.refraction(r["eye"].d, r["deg"].d, earthM), r["refraction"].d, 1e-6, "held ray deg", "${c["air"].s} ${r["eye"].d} m ${r["deg"].d} deg")
        }
        for (a in fx["along"].array) assertClose(medium(duct(3.0)).heightAt(2.0, 0.0, earthM, a["km"].d * 1000), a["height"].d, 1e-6, "along level m", "${a["km"].d} km")
    }

    @Test
    fun anEyeAHairFromTheLevelIsHeldInFewSteps() {
        Refraction.mostRaySteps = 600_000
        for (rise in listOf(3.0, 5.0)) for (off in listOf(1e-14, 1e-12, 1e-10, 1e-8, 1e-6, 1e-4)) for (side in listOf(1, -1))
            assertTrue("${side * off} m, $rise C", medium(duct(rise)).refraction(2 + side * off, 0.0, earthM).isNaN())
    }

    /** The same air with one more, equal column farther than the ray goes never comes to the lookup: each ray is traced to the end. */
    @Test
    fun theSkyLookupGivesWhatTracingGives() {
        val hs = listOf(2.0, 110.0, 320.0, 760.0, 1500.0, 3000.0)
        val ts = listOf(4.0, 9.0, 8.0, 6.0, 2.0, -8.0)
        val levels = hs.indices.map { ProfileLevel(hs[it], ts[it], 1016 * exp(-hs[it] / 8200), rh = 60.0) }
        val r = 6371000.0
        for (humidity in listOf(false, true)) {
            fun air(vararg kms: Double) = Refraction.createPathAtmosphere(kms.map { PathProfile(it, levels = levels) }, null, surfaceLayer = false, humidity = humidity)
            val looked = air(0.0, 50.0, 150.0); val traced = air(0.0, 50.0, 150.0, 5000.0)
            val here = air(0.0); val hereTraced = air(0.0, 5000.0)
            var compared = 0
            for (eye in listOf(2.0, 40.0, 800.0, 3500.0)) {
                var a = -0.2
                while (a < 12) {
                    val want = traced.refraction(eye, a, r)
                    assertClose(looked.refraction(eye, a, r), want, agreesDeg, "sky lookup deg", "$eye m, $a deg")
                    if (want.isFinite()) compared++
                    a += if (a < 2) 0.07 else 0.9
                }
            }
            assertTrue(compared > 100)
            for (eye in listOf(2.0, 2999.999, 3500.0)) for (i in 0 until 100) {
                val a = 89 + i / 100.0
                assertClose(here.refraction(eye, a, r), hereTraced.refraction(eye, a, r), agreesDeg, "sky lookup deg", "$eye m, $a deg")
            }
        }
    }

    @Test
    fun aBoundingRayStaysWithinItsSlack() {
        for (rise in listOf(-0.2, 0.5, 1.0, 1.5)) {
            val m = medium(duct(rise))
            for (ho in listOf(2.0, 30.0, 120.0, 900.0)) for (i in 0..12) {
                val a = (1 - i / 10.0) * -sqrt(2 * ho / earthM) * 180 / PI
                assertClose(m.boundRefraction(ho, a, earthM, -ho / 2), m.refraction(ho, a, earthM, -ho / 2), 0.01 / 5, "bounding ray deg", "$rise C, $ho m, $a deg")
            }
        }
    }

    // ---- failures (a failed sunrise tried once more and not stored: ProviderTest) ----

    @Test
    fun runningOutOfStepsFailsTheSunriseAndNothingIsKept() {
        val whole = calculator(provider(1.0)).getVisibleSunrise(date, place(1.8), flat(0.2))
        assertTrue(whole.isFinite())
        val c = calculator(provider(1.0))
        Refraction.mostRaySteps = 5
        assertThrows(RayWorkException::class.java) { c.getVisibleSunrise(date, place(1.8), flat(0.2)) }
        Refraction.mostRaySteps = Refraction.RAY_MOST_STEPS
        assertEquals(whole, c.getVisibleSunrise(date, place(1.8), flat(0.2)), 0.0)
    }

    @Test
    fun aVantagePointThatRanOutFailsThePlaceOnAnyCores() {
        Refraction.mostRaySteps = 5
        for (cores in listOf(1, 4))
            assertThrows(RayWorkException::class.java) { calculator(provider(1.0), cores).getVisibleSunrise(date, place(1.8), set(1.8, List(5) { 0.2 })) }
    }

    @Test
    fun theListedSunriseFallsBackToTheStandardHorizon() {
        Refraction.mostRaySteps = 5
        assertEquals(calculator(null).getSunrises(date, place(0.0))[0], calculator(provider(1.0)).getSunrises(date, place(0.0))[0], 0.0)
    }

    // ---- the visible sunrise ----

    @Test
    fun sunrisesOverAPlainHorizon() {
        for (c in fx["plain"].array) {
            val o = c["options"]
            val geo = place(c["eye"].d)
            val horizon = flat(c["angle"].d)
            val options = VisibleOptions(inversionCorrection = o["inversionCorrection"].b, limb = o["limb"].sOpt?.let { Limb.valueOf(it.uppercase()) } ?: Limb.ANY,
                observerHeightM = o["observerHeightM"].dOpt, eyeAboveGroundM = o["eyeAboveGroundM"].dOpt)
            val calc = calculator(provider(c["rise"].d, c["monthly"].b))
            val what = "${c["rise"].d} C, ${c["angle"].d} deg, ${c["eye"].d} m, $o"
            val listed = calc.getSunrises(date, geo)[0]
            assertClose(calc.getVisibleSunrise(date, geo, horizon, options), c["sunrise"].d, 1000.0, "rule sunrise ms", what)
            assertEquals("the forecast is back after it", listed, calc.getSunrises(date, geo)[0], 0.0)
            assertClose(calc.getVisibleSunset(date, geo, flat(c["angle"].d, 215.0), options), c["sunset"].d, 1000.0, "duct sunset ms", what)
            val asIs = options.copy(averageIfHeld = false)
            assertClose(calc.getVisibleSunrise(date, geo, horizon, asIs), c["sharp"].d, 1000.0, "sharp sunrise ms", what)
            val average = calculator(if (c["monthly"].b) provider(0.0, true).monthly else null)
            assertClose(average.getVisibleSunrise(date, geo, horizon, asIs), c["average"].d, 1000.0, "average sunrise ms", what)
        }
    }

    @Test
    fun sunrisesOverAPlace() {
        for (c in fx["sets"].array) for (cores in listOf(1, 4))
            assertClose(calculator(provider(c["rise"].d, true), cores).getVisibleSunrise(date, place(1.8), set(c["height"].d, c["elevations"].doubles), VisibleOptions(inversionCorrection = true)),
                c["sunrise"].d, 1000.0, "rule sunrise ms", "place of ${c["height"].d} m, ${c["elevations"]}, ${c["rise"].d} C")
    }

    /** The screens read times from the same calculator while the sunrise is computed: they never see the air of one of its readings. */
    @Test
    fun otherThreadsKeepTheForecastMeanwhile() {
        val calc = calculator(provider(2.4, true))
        val want = calc.getSunrises(date, place(0.0))[0]
        val worker = Thread { calc.getVisibleSunrise(date, place(1.8), flat(0.0)) }
        worker.start()
        var asked = 0
        while (worker.isAlive || asked == 0) { calc.clearResultCache(); assertEquals(want, calc.getSunrises(date, place(0.0))[0], 0.0); asked++ }
        worker.join()
    }

    @Test
    fun aSunNotSeenForAnotherReasonStaysNotSeen() {
        assertTrue(calculator(provider(1.0, true)).getVisibleSunrise(date, place(1.8), flat(0.5, 280.0), VisibleOptions(maxGapDeg = 5.0)).isNaN())
    }

    @Test
    fun vantagePointsLeftOutChangeNoTime() {
        val parsed = HorizonClient.parseSet(JSONObject().put("mode", "vantage").put("points", fx["points"].arr))
        val set = HorizonSet("vantage", parsed.points, fullHorizons = true)
        val geo = GeoLocation("test", 40.8, -73.7, 0.0, ZoneId.of("America/New_York"))
        for (c in fx["vantage"].array) {
            val name = c["air"].s
            val spec = if (name == "standard") null else PathAir(pathOf(fx["airs"][name]), name)
            fun calculator(skip: Boolean) = ROYSPACalculator().apply {
                configureForLocation(geo)
                if (spec != null) setAtmosphereProvider { _, _, _ -> spec }
                skipSpots = skip
            }
            val d = TestAir.date(c["day"].s)
            val what = "$name ${c["day"].s} ${c["limb"].s}"
            val options = VisibleOptions(inversionCorrection = true, limb = Limb.valueOf(c["limb"].s.uppercase()))
            val calc = calculator(true)
            assertClose(calc.getVisibleSunrise(d, geo, set, options), c["sunrise"].d, 1000.0, "rule sunrise ms", what)
            assertClose(calc.getVisibleSunset(d, geo, set, options), c["sunset"].d, 1000.0, "duct sunset ms", what)
            val asIs = options.copy(averageIfHeld = false)
            val sharp = calc.getVisibleSunrise(d, geo, set, asIs)
            assertClose(sharp, c["sharp"].d, 1000.0, "sharp sunrise ms", what)
            assertEquals(what, sharp, calculator(false).getVisibleSunrise(d, geo, set, asIs), 0.0)
        }
    }

    @Test
    fun noPointHasALongerNightThanTheOneUsedForThePlace() {
        val c = ROYSPACalculator()
        for (lat in listOf(-52.0, 0.0, 31.8, 40.6, 60.0, 66.0)) for (k in 0 until 16) {
            val day = TestAir.date("2026-09-05").plusDays(24L * k)
            val geos = listOf(0.0 to 0.0, 0.12 to 0.2, -0.1 to -0.2, 0.05 to 0.3, -0.02 to -0.3).map { GeoLocation("", lat + it.first, 12 + it.second, 30.0, ZoneId.of("UTC")) }
            val most = c.longestNight(day, geos)
            for (g in geos) assertFalse("$lat $day", c.nightHours(day, g) > most)
        }
    }

    // ---- the rule itself ----

    @Test
    fun theRuleAsksForWhatTheWebsitesDoes() {
        for (c in fx["rule"].array) {
            val script = c["script"].array
            val eye = c["eye"].d
            val angle = c["angle"].d
            val what = "${c["name"].s} eye $eye, $angle deg"
            var n = 0
            val answer = SunriseRule.time(PathAir(pathOf(c["path"]), "k"), c["high"].b) { request ->
                val asked = c["asked"][n]
                val ms = script[minOf(n, script.size - 1)].dOpt
                n++
                when (request) {
                    is SunriseRule.Request.Forecast -> assertEquals(what, "forecast", asked.sOpt)
                    is SunriseRule.Request.Average -> { assertEquals(what, "average", asked.sOpt); return@time SunriseRule.Reading(5000.0, false, eye, angle) }
                    is SunriseRule.Request.Version -> {
                        assertEquals(what, asked["key"].s, request.air.key)
                        val columns = request.air.path.map { it.levels }
                        if (asked["columns"].isNull) assertEquals(what, asked["counts"].doubles.map { it.toInt() }, columns.map { it.size })
                        else asked["columns"].array.forEachIndexed { i, want ->
                            assertEquals(what, want.array.size, columns[i].size)
                            want.array.forEachIndexed { j, w ->
                                val l = columns[i][j]
                                for ((got, k) in listOf(l.h to "h", l.t to "t", l.p to "p", l.rh to "rh")) assertClose(got, w[k].d, 1e-9, "rule level $k", what)
                            }
                        }
                    }
                }
                SunriseRule.Reading(ms ?: Double.NaN, ms == null, eye, angle)
            }
            assertEquals(what, c["asked"].array.size, n)
            assertClose(answer, c["answer"].d, 1e-6, "rule answer ms", what)
        }
        for (h in fx["heights"].array) assertClose(SunriseRule.low(h["eye"].d, h["angle"].d), h["low"].d, 1e-9, "rule height m", "${h["eye"].d}")
        for (w in fx["weights"].array) assertClose(SunriseRule.weight(w["m"].d), w["weight"].d, 1e-12, "rule weight", "${w["m"].d}")
    }

    @Test
    fun aChainKnowsItsAverageAir() {
        assertNull(provider(1.0).monthly)
        val chain = provider(1.0, true)
        assertTrue(chain.monthly is ClimatologyProvider)
        assertEquals(chain.monthly, Refraction.chainProviders(null, chain).monthly)
    }
}
