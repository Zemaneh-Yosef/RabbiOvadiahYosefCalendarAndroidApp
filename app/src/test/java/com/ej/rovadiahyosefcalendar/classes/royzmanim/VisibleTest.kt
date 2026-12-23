package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.testsupport.Fixtures
import com.ej.rovadiahyosefcalendar.classes.testsupport.J
import com.ej.rovadiahyosefcalendar.classes.testsupport.TestAir
import com.ej.rovadiahyosefcalendar.classes.testsupport.assertClose
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Visible sunrise / sunset over horizon sets and plain profiles, thresholds and the refraction view, against the iOS app's fixtures (the website's numbers). */
class VisibleTest {
    private val fx = Fixtures.json("astro-visible.json")
    private val sets: Map<String, HorizonSet> by lazy {
        mapOf(
            "point" to HorizonClient.parseSet(Fixtures.obj("horizon-jerusalem.json")),
            "vantage" to HorizonClient.parseSet(Fixtures.obj("horizon-jerusalem-vantage.json")),
            "coast" to HorizonClient.parseSet(Fixtures.obj("horizon-telaviv-coast.json")),
        )
    }
    private val places: Map<String, J> by lazy {
        val m = Fixtures.json("astro-riseset.json")["places"].array.associateBy { it["name"].s }.toMutableMap()
        m["Tel Aviv"] = fx["tlv"]
        m
    }

    private fun options(o: J) = VisibleOptions(
        limbPoints = o["limbPoints"].dOpt?.toInt() ?: 24, stepSeconds = o["stepSeconds"].dOpt ?: 10.0, maxGapDeg = o["maxGapDeg"].dOpt,
        inversionCorrection = o["inversionCorrection"].bOpt ?: false, limb = o["limb"].sOpt?.let { Limb.valueOf(it.uppercase()) } ?: Limb.ANY,
        observerHeightM = o["observerHeightM"].dOpt)

    /** A plain profile of the fixture's points, through the server-horizon parser (a one-point set with just a sunrise). */
    private fun profileOf(points: J): HorizonProfile {
        val set = JSONObject().put("points", JSONArray().put(JSONObject().put("lat", 0.0).put("lon", 0.0).put("sunrise", points.arr)))
        return HorizonClient.parseSet(set).points[0].sunrise!!
    }

    @Test
    fun horizonSets() {
        for (c in fx["cases"].array) {
            val geo = TestAir.geo(places[c["place"].s]!!)
            val calc = TestAir.calc(geo, c["air"].s, c["settings"])
            val set = sets[c["set"].s]!!
            val d = TestAir.date(c["date"].s)
            val o = options(c["options"])
            val what = "${c["set"].s} ${c["air"].s} ${c["date"].s} ${c["options"]} ${c["settings"]}"
            assertClose(calc.getVisibleSunrise(d, geo, set, o), c["sunrise"].d, 1000.0, "visible ms", "$what sunrise")
            assertClose(calc.getVisibleSunset(d, geo, set, o), c["sunset"].d, 1000.0, "visible ms", "$what sunset")
        }
    }

    @Test
    fun plainProfiles() {
        val deadSea = profileOf(fx["deadSeaProfile"])
        val observed = profileOf(fx["observedProfile"])
        for (c in fx["plain"].array) {
            val isDead = c["profile"].s == "deadsea"
            val geo = TestAir.geo(places[if (isDead) "Dead Sea" else "Jerusalem"]!!)
            val calc = TestAir.calc(geo, c["air"].s)
            val d = TestAir.date(c["date"].s)
            val o = options(c["options"])
            val profile = if (isDead) deadSea else observed
            val what = "${c["profile"].s} ${c["air"].s} ${c["date"].s}"
            assertClose(calc.getVisibleSunrise(d, geo, profile, o), c["sunrise"].d, 1000.0, "visible ms", "$what sunrise")
            assertClose(calc.getVisibleSunset(d, geo, profile, o), c["sunset"].d, 1000.0, "visible ms", "$what sunset")
            if (!c["thresholds"].isNull) {
                val ev = if (isDead) SolarEvent.SUNRISE else SolarEvent.SUNSET
                val th = calc.getHorizonThresholds(d, geo, profile, ev, o.observerHeightM)
                compare(th, c["thresholds"], what)
            }
        }
    }

    private fun compare(th: ROYSPACalculator.Thresholds, e: J, what: String) {
        assertEquals(what, e["azimuthDeg"].array.size, th.azimuthDeg.size)
        for (k in 0 until minOf(th.azimuthDeg.size, e["azimuthDeg"].array.size)) {
            assertClose(th.azimuthDeg[k], e["azimuthDeg"][k].d, 1e-9, "threshold deg", "$what az $k")
            assertClose(th.apparentDeg[k], e["apparentDeg"][k].d, 1e-6, "threshold deg", "$what app $k")
            assertClose(th.thresholdDeg[k], e["thresholdDeg"][k].d, 1e-6, "threshold deg", "$what thr $k")
        }
    }

    @Test
    fun visibleEventsAndRefractionView() {
        val geo = TestAir.geo(places["Jerusalem"]!!)
        val calc = TestAir.calc(geo, "standard")
        val events = calc.getVisibleEvents(TestAir.date("2026-03-20"), geo, sets["vantage"]!!, SolarEvent.SUNRISE)
        val expected = fx["events"].array
        assertEquals(expected.size, events.size)
        for ((k, pair) in events.zip(expected).withIndex()) {
            val (got, e) = pair
            assertClose(got.epochMs, e["epochMs"].d, 1000.0, "visible ms", "event $k")
            assertEquals(e["lat"].d, got.lat, 0.0)
            assertEquals(e["lon"].d, got.lon, 0.0)
            assertEquals(e["height"].d, got.height, 0.0)
        }
        val point = sets["point"]!!.points[0]
        for (v in fx["view"].array) {
            val c = TestAir.calc(geo, v["air"].s)
            val d = TestAir.date("2026-03-20")
            val r = c.getRefractionFor(d, geo, SolarEvent.SUNRISE)
            for ((k, t) in listOf(-1.0, -0.5, 0.0, 0.3, 2.0, 7.0).withIndex()) assertClose(r.apparentOf(t), v["apparentOf"][k].d, 1e-6, "refraction view deg", "${v["air"].s} app $t")
            for ((k, a) in listOf(-0.6, -0.2, 0.0, 0.5, 3.0, 8.0).withIndex()) assertClose(r.trueOf(a), v["trueOf"][k].d, 1e-6, "refraction view deg", "${v["air"].s} true $a")
            for ((k, hd) in listOf(900.0 to 15000.0, 700.0 to 2000.0, 1100.0 to 60000.0).withIndex()) {
                assertClose(r.elevationOf(hd.first, hd.second), v["elevationOf"][k].d, 1e-6, "refraction view deg", "${v["air"].s} elev $k")
            }
            val th = c.getHorizonThresholds(d, geo, point.sunrise!!, SolarEvent.SUNRISE, point.height, point.ground)
            compare(th, v["thresholds"], "view ${v["air"].s}")
        }
    }

    /**
     * The rays of a visible sunrise are shared out among the cores, each with its own copy of the air: the thresholds, and so
     * the times, are exactly those of one core.
     */
    @Test
    fun thresholdsAreTheSameOnAnyNumberOfCores() {
        val geo = TestAir.geo(places["Jerusalem"]!!)
        val d = TestAir.date("2026-03-20")
        var traced = 0
        for (air in listOf("inversion", "warmPath", "standard")) for (setName in listOf("vantage", "coast")) for (p in sets[setName]!!.points) {
            val profile = p.sunrise?.takeIf { it.points.size >= 2 } ?: continue
            val spot = GeoLocation("", p.lat, p.lon, maxOf(0.0, p.height), geo.zoneId)
            val one = TestAir.calc(geo, air).apply { parallelism = 1 }.getHorizonThresholds(d, spot, profile, SolarEvent.SUNRISE, p.height, p.ground)
            val many = TestAir.calc(geo, air).apply { parallelism = 6 }.getHorizonThresholds(d, spot, profile, SolarEvent.SUNRISE, p.height, p.ground)
            val what = "$air $setName ${p.lat},${p.lon}"
            assertTrue(what, one.azimuthDeg.contentEquals(many.azimuthDeg))
            assertTrue(what, one.apparentDeg.contentEquals(many.apparentDeg))
            assertTrue(what, one.thresholdDeg.contentEquals(many.thresholdDeg))
            traced++
        }
        assertTrue(traced > 3)
        val events1 = TestAir.calc(geo, "inversion").apply { parallelism = 1 }.getVisibleEvents(d, geo, sets["vantage"]!!, SolarEvent.SUNRISE)
        val events6 = TestAir.calc(geo, "inversion").apply { parallelism = 6 }.getVisibleEvents(d, geo, sets["vantage"]!!, SolarEvent.SUNRISE)
        assertEquals(events1.map { it.epochMs }, events6.map { it.epochMs })
    }

    /** A path air's copies (for the other cores) answer exactly as it does. */
    @Test
    fun pathAirSiblingsAnswerTheSame() {
        val p = Fixtures.json("astro-primitives.json")["paths"].array.first { it["name"].s == "inversion" }
        val m = Refraction.createPathAtmosphere(ServerPathAtmosphere.parseProfiles(p["profiles"].arr), null)
        assertSame(m, m.sibling(0))
        val s = m.sibling(2)!!
        assertSame(s, m.sibling(2))
        for (fl in listOf(0.0, 50.0, 300.0)) assertEquals(m.seaHorizon(800.0, 6371008.8, fl), s.seaHorizon(800.0, 6371008.8, fl), 0.0)
        assertEquals(m.refraction(800.0, 0.2, 6371008.8, 0.0), s.refraction(800.0, 0.2, 6371008.8, 0.0), 0.0)
    }

    /** The refraction view's ridgeOf reduces a server point exactly as the thresholds do (the horizon view's ridge). */
    @Test
    fun ridgeOfMatchesThresholds() {
        val geo = TestAir.geo(places["Jerusalem"]!!)
        val d = TestAir.date("2026-03-20")
        for (setName in listOf("point", "vantage")) {
            for (p in sets[setName]!!.points) {
                for (ev in listOf(SolarEvent.SUNRISE, SolarEvent.SUNSET)) {
                    val profile = p.profile(ev)?.takeIf { it.points.size >= 2 } ?: continue
                    val c = TestAir.calc(geo, "standard")
                    val spot = GeoLocation("", p.lat, p.lon, maxOf(0.0, p.height), geo.zoneId)
                    val view = c.getRefractionFor(d, spot, ev, p.height, p.ground)
                    val th = c.getHorizonThresholds(d, spot, profile, ev, p.height, p.ground)
                    fun norm(az: Double) = ((az % 360) + 360) % 360
                    val ordered = profile.points.withIndex().sortedWith(compareBy({ norm(it.value.azimuthDeg) }, { it.index }))
                    assertEquals(ordered.size, th.apparentDeg.size)
                    for ((k, e) in ordered.withIndex()) {
                        val pt = e.value as? DemHorizonPoint ?: continue
                        assertClose(view.ridgeOf(pt), th.apparentDeg[k], 1e-9, "ridge deg", "$setName $ev az ${pt.azimuthDeg}")
                    }
                }
            }
        }
        assertFalse(TestAir.calc(geo, "standard").getRefractionFor(d, geo, SolarEvent.SUNRISE).provided)
    }

    /**
     * Hills of 700-900 m over low land in the east under a strong inversion: just above the sea horizon the true altitude a ray leads
     * to falls as it is aimed higher, so a spot with a higher ridge can see the Sun sooner. These sets (found by trying random ones)
     * gave a sunrise 26 to 33 s late while spots were left out as if a higher ridge always hid the Sun longer.
     */
    @Test
    fun skippingSpotsOverAnInversionKeepsTheTime() {
        val hs = doubleArrayOf(2.0, 25.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 3000.0, 9000.0)
        fun column(km: Double, vararg t: Double) = PathProfile(km, levels = hs.indices.map { ProfileLevel(hs[it], t[it], 1016 * Math.exp(-hs[it] / 8200)) })
        val air = PathAir(listOf(column(0.0, 4.0, 6.0, 8.0, 9.5, 10.0, 8.0, 5.0, -8.0, -47.0), column(40.0, 5.5, 7.5, 9.5, 11.0, 11.5, 9.5, 6.5, -6.5, -45.5)), key = "hills")
        val geo = GeoLocation("hills", 31.78, 35.2, 0.0, java.time.ZoneId.of("Asia/Jerusalem"))
        // the random numbers' start, the highest ridge (m) and the spot that is first in standard air
        for ((start, highest, winner) in listOf(Triple(5001301L, 60, 2), Triple(5096329L, 60, 3), Triple(3886928L, 120, 1))) {
            var seed = start
            fun random(): Double { seed = seed * 48271 % 2147483647; return seed / 2147483647.0 }
            val spots = List(4) { k ->
                val ground = 700 + 200 * random()
                val lat = 31.75 + 0.08 * random()
                val lon = 35.15 + 0.05 * random()
                val ridges = List(40) { DemHorizonPoint(89.1 + it / 10.0, 60 + 50 * random(), highest * random(), floorM = 0.0) }
                HorizonSetPoint(lat, lon, ground, ground + 1.8, HorizonProfile(ridges), null, if (k == winner) mapOf(SolarEvent.SUNRISE to listOf(doubleArrayOf(89.1, 93.0))) else emptyMap())
            }
            val set = HorizonSet("vantage", spots, fullHorizons = true)
            fun first(skip: Boolean) = ROYSPACalculator().run {
                configureForLocation(geo)
                setAtmosphereProvider { _, _, _ -> air }
                skipSpots = skip
                getVisibleEvents(TestAir.date("2027-03-19"), geo, set, SolarEvent.SUNRISE, VisibleOptions(inversionCorrection = true)).first().epochMs
            }
            assertEquals("set $start", first(false), first(true), 0.0)
        }
    }
}
