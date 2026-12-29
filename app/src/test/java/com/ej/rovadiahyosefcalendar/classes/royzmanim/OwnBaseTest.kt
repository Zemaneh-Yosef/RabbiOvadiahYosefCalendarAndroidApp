package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar
import com.ej.rovadiahyosefcalendar.classes.testsupport.DataHarness
import com.ej.rovadiahyosefcalendar.classes.testsupport.FakeTransport
import com.ej.rovadiahyosefcalendar.classes.testsupport.Fixtures
import com.ej.rovadiahyosefcalendar.classes.testsupport.J
import com.ej.rovadiahyosefcalendar.classes.testsupport.TestAir
import com.ej.rovadiahyosefcalendar.classes.testsupport.assertClose
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * The base level from the candidates for a person's own place (/v1/base; own-base-jerusalem.json, as the server sent them, cut to the
 * directions of these dates), against the website's getBaseLevelFromSet with them (astro-ownbase.json), and the elevation switch.
 */
class OwnBaseTest {
    @get:Rule val data = DataHarness()

    private val lat = 31.778
    private val lon = 35.235
    private val eye = 754.0
    private val answer = Fixtures.text("own-base-jerusalem.json")
    /** The area's horizon, as from the same terrain as the answer. */
    private val set = HorizonClient.parseSet(Fixtures.obj("horizon-jerusalem-vantage.json").apply {
        put("terrain", (optJSONObject("terrain") ?: JSONObject()).put("base", JSONObject(answer).getJSONObject("terrain").getString("base")))
    })
    private fun geo(height: Double = eye) = GeoLocation("Jerusalem", lat, lon, height, ZoneId.of("Asia/Jerusalem"))
    private fun serve(status: Int = 200, body: String = answer) = FakeTransport { FakeTransport.response(status, body) }.also { data.transport(it) }

    private fun compare(got: ROYSPACalculator.SetBaseLevel?, e: J, what: String) {
        assertNotNull(what, got)
        assertClose(got!!.baseM, e["baseM"].d, 1e-6, "base level m", "$what baseM")
        assertClose(got.aboveM, e["aboveM"].d, 1e-6, "base level m", "$what aboveM")
        assertClose(got.eyeM, e["eyeM"].d, 0.0, "base level m", "$what eyeM")
        assertClose(got.horizonKm, e["horizonKm"].d, 0.0, "base level km", "$what horizonKm")
        assertClose(got.fromKm, e["fromKm"].d, 1e-12, "base level km", "$what fromKm")
    }

    @Test
    fun matchesTheWebsite() {
        serve()
        assertTrue(OwnBases.load(lat, lon, eye, set))
        val own = OwnBases.find(lat, lon, eye, set)!!
        for (c in Fixtures.json("astro-ownbase.json")["cases"].array) {
            val what = "${c["air"].s} ${c["date"].s} ${c["event"].s}"
            val calc = TestAir.calc(geo(), c["air"].s)
            val event = SolarEvent.entries.first { it.name.equals(c["event"].s, ignoreCase = true) }
            val date = LocalDate.parse(c["date"].s)
            compare(calc.getBaseLevelFromSet(date, geo(), set, event, c["azimuth"].d, own), c["own"], "$what own")
            compare(calc.getBaseLevelFromSet(date, geo(), set, event, c["azimuth"].d), c["vantage"], "$what vantage")
        }
    }

    @Test
    fun keptAcrossLaunchesAndAskedOnce() {
        val net = serve()
        assertTrue(OwnBases.load(lat, lon, eye, set))
        val asked = net.asked.single()
        assertTrue(asked, asked.contains("/v1/base?lat=31.778000&lon=35.235000&height=754") && asked.endsWith("&v=${set.base}"))
        assertFalse(OwnBases.load(lat, lon, eye, set))
        assertFalse("a GPS fix 11 m away", OwnBases.load(lat + 0.0001, lon, eye, set))
        data.relaunch()
        assertNotNull(OwnBases.find(lat, lon, eye, set))
        assertFalse(OwnBases.load(lat, lon, eye, set))
        assertEquals(1, net.asked.size)
        // another height, or a place out of GPS noise: not this one
        assertNull(OwnBases.find(lat, lon, eye + 10, set))
        assertNull(OwnBases.find(lat + 0.001, lon, eye, set))
    }

    /**
     * The own base level can't be had: a horizon that came without its points' candidates is asked for again with them; one kept for
     * another height stands in, and saves that.
     */
    @Test
    fun withoutItTheHorizonIsAskedForWithBaseLevels() {
        val full = Fixtures.obj("horizon-jerusalem-vantage.json").apply {
            put("terrain", (optJSONObject("terrain") ?: JSONObject()).put("base", JSONObject(answer).getJSONObject("terrain").getString("base")))
            put("hasBase", true)
            put("area", JSONObject("""{"id":"jerusalem","name":"Jerusalem","bbox":[31.6,35.0,32.0,35.4]}"""))
        }
        val bare = JSONObject(full.toString()).put("baseLeftOut", true)
        for (i in 0 until bare.getJSONArray("points").length()) for (ev in listOf("sunrise", "sunset"))
            bare.getJSONArray("points").getJSONObject(i).optJSONArray(ev)?.let { es -> for (k in 0 until es.length()) es.getJSONObject(k).remove("baseCandidates") }
        fun server(base: (String) -> String?) = FakeTransport { url ->
            if ("/v1/horizon?" in url) FakeTransport.response(200, (if ("&base=0" in url) bare else full).toString())
            else base(url)?.takeIf { "/v1/base?" in url }?.let { FakeTransport.response(200, it) } ?: FakeTransport.response(500, "{}")
        }.also { data.transport(it) }
        fun horizons(s: FakeTransport) = s.asked.filter { "/v1/horizon?" in it }.map { "&base=0" in it }
        data.setSwitches(weather = false, haze = false)
        val down = server { null }
        val got = RefractionRepository.load(lat, lon, heightM = eye)
        assertEquals(listOf(true, false), horizons(down))
        assertTrue("${got.notes}", got.notes.any { it.startsWith("base level") })
        assertFalse(got.horizon!!.baseLeftOut)
        assertTrue(got.horizon!!.points.any { p -> p.sunrise?.points?.any { !(it as DemHorizonPoint).baseCandidates.isNullOrEmpty() } == true })

        data.clearStorage()
        val onlyThis = server { url -> answer.takeIf { "height=754" in url } }
        RefractionRepository.load(lat, lon, heightM = eye)
        val other = RefractionRepository.load(lat, lon, heightM = eye + 3)
        assertEquals(listOf(true), horizons(onlyThis))
        assertNotNull(OwnBases.standIn(lat, lon, other.horizon!!))
    }

    @Test
    fun aFailureLeavesTheVantagePointAndIsNotRepeatedAtOnce() {
        val net = serve(500, "{}")
        assertFalse(OwnBases.load(lat, lon, eye, set))
        assertFalse(OwnBases.load(lat, lon, eye, set))
        assertEquals(1, net.asked.size)
        assertNull(OwnBases.find(lat, lon, eye, set))
        data.clock.addAndGet(RefractionRepository.RETRY_MS)
        serve()
        assertTrue(OwnBases.load(lat, lon, eye, set))
    }

    /** The calendar takes it as soon as it is here, without new weather or terrain data; the visible sunrise isn't traced again. */
    @Test
    fun theCalendarUsesIt() {
        val refraction = RefractionRepository.RefractionData(null, set, null, null, null, null, false, emptyList())
        val cal = ROZmanimCalendar(geo(), refraction)
        cal.localDate = LocalDate.parse("2026-12-03")
        serve(500, "{}")
        val vantage = cal.baseLevelDay!!.sunriseBaseM()
        val netz = cal.getHaNetz(true)
        data.relaunch()
        serve()
        OwnBases.load(lat, lon, eye, set)
        val case = Fixtures.json("astro-ownbase.json")["cases"].array.first { it["air"].s == "standard" && it["date"].s == "2026-12-03" && it["event"].s == "sunrise" }
        assertEquals(case["vantage"]["baseM"].d, vantage, 0.1)
        assertEquals(case["own"]["baseM"].d, cal.baseLevelDay!!.sunriseBaseM(), 0.1)
        assertNotNull(netz)
        assertTrue(cal.isHaNetzKnown)
        assertEquals(netz, cal.getHaNetz(false))
    }

    /** The elevation switch: sea-level times when off, the same visible sunrise either way, and no new data. */
    @Test
    fun theElevationSwitchLeavesTheVisibleSunriseAlone() {
        serve()
        OwnBases.load(lat, lon, eye, set)
        val refraction = RefractionRepository.RefractionData(null, set, null, null, null, null, false, emptyList())
        val on = ROZmanimCalendar(geo(), refraction).apply { localDate = LocalDate.parse("2026-12-03") }
        val netz = on.getHaNetz(true)
        assertNotNull(netz)
        assertNotNull(on.baseLevelDay)

        RefractionSupport.elevation = false
        val off = ROZmanimCalendar(geo(0.0), refraction).apply { localDate = LocalDate.parse("2026-12-03") }
        assertTrue("traced already", off.isHaNetzKnown)
        assertEquals(netz, off.getHaNetz(false))
        assertNull(off.baseLevelDay)
        assertEquals(off.seaLevelSunset, off.listedSunset)
        assertNull("a calendar made before the switch follows it", on.baseLevelDay)
        assertNotEquals(on.listedSunrise, null)
    }
}
