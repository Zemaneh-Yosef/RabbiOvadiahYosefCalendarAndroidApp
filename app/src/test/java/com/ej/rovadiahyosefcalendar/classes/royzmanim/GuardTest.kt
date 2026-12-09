package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.testsupport.Fixtures
import com.ej.rovadiahyosefcalendar.classes.testsupport.J
import com.ej.rovadiahyosefcalendar.classes.testsupport.TestAir
import com.ej.rovadiahyosefcalendar.classes.testsupport.assertClose
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** atmosphere-guard.js verdicts, climate-envelope.js, monthlyClimate / chainProviders, sunset-air.js, against the iOS app's fixtures. */
class GuardTest {
    private val fx = Fixtures.json("astro-guard.json")
    private val jerusalem = GeoLocation("J", 31.778, 35.235, 754.0, ZoneId.of("Asia/Jerusalem"))

    /** The fixture's spec (the website's JSON shape): path air when it has a path, else surface air. */
    private fun specOf(j: J): AtmosphereSpec =
        if (!j["path"].isNull) PathAir(ServerPathAtmosphere.parseProfiles(j["path"].arr), j["key"].sOpt, j["source"].sOpt)
        else SurfaceAir(j["temperatureC"].d, j["pressureMb"].dOpt, j["heightM"].dOpt, j["dewPointC"].dOpt, j["relativeHumidity"].dOpt, j["source"].sOpt, j["key"].sOpt)

    private fun normalsOf(j: J, pressureMb: Double? = null, sunriseDew: DoubleArray? = null, sunsetDew: DoubleArray? = null) =
        Refraction.MonthlyNormals(j["minC"].doubles.toDoubleArray(), j["meanC"].doubles.toDoubleArray(), pressureMb ?: j["pressureMb"].dOpt, j["heightM"].dOpt, sunriseDew, sunsetDew)

    /** The climate envelopes are held for the process (no way to remove one): take this test's out again. */
    private fun clearEnvelopes() {
        val f = ClimateEnvelope::class.java.getDeclaredField("loaded")
        f.isAccessible = true
        (f.get(ClimateEnvelope) as MutableMap<*, *>).clear()
    }

    @Test
    fun specs() {
        for (c in fx["specs"].array) {
            val spec = specOf(c["spec"])
            val p = AtmosphereGuard.specProblem(spec)
            assertEquals("${c["spec"].toString().take(160)}: ${p ?: "null"} vs ${c["problem"].s}", c["problem"].isNull, p == null)
        }
        for (c in fx["ground"].array) {
            val spec = specOf(c["spec"])
            assertClose(AtmosphereGuard.groundTemperature(spec), c["t"].d, 0.0, "guard", "groundT")
            assertClose(AtmosphereGuard.groundHeight(spec, jerusalem), c["h"].d, 0.0, "guard", "groundH")
        }
        for (c in fx["aods"].array) assertEquals("aod ${c["v"].d}", c["ok"].isNull, AtmosphereGuard.plausibleAod(c["v"].d) == null)
        for (c in fx["series"].array) {
            val s = c["values"].doubles.mapIndexed { i, v -> AtmosphereGuard.Interval(i * 3600L, (i + 1) * 3600L, v) }
            val kept = AtmosphereGuard.cleanSeries(s, AtmosphereGuard.SeriesKind.valueOf(c["kind"].s.uppercase())).map { it.value }
            assertEquals(c["kind"].s, c["kept"].doubles, kept)
        }
    }

    @Test
    fun horizonVerdicts() {
        fun point() = Fixtures.obj("horizon-jerusalem.json")
        fun coast() = Fixtures.obj("horizon-telaviv-coast.json")
        fun area(id: String, name: String, bbox: List<Double>) = JSONObject().put("id", id).put("name", name).put("bbox", JSONArray(bbox))
        class Case(val set: JSONObject, val lat: Double, val lon: Double)
        val far = point().also { val p = it.getJSONArray("points").getJSONObject(0); p.put("lat", p.getDouble("lat") + 0.1) }
        val steep = point().also {
            val e = it.getJSONArray("points").getJSONObject(0).getJSONArray("sunrise").getJSONObject(3)
            e.put("heightM", 4000.0); e.put("distanceKm", 1.0)
        }
        val inArea = point().put("area", area("x", "Area", listOf(31.7, 35.1, 31.85, 35.3)))
        val outArea = point().put("area", area("y", "Elsewhere", listOf(32.7, 35.1, 32.85, 35.3)))
        val cases = mapOf("point" to Case(point(), 31.778, 35.235), "coast" to Case(coast(), 32.08, 34.768), "far" to Case(far, 31.778, 35.235),
            "steep" to Case(steep, 31.778, 35.235), "inArea" to Case(inArea, 31.778, 35.235), "outArea" to Case(outArea, 31.778, 35.235),
            "wrongPlace" to Case(point(), 32.08, 34.768))
        for (c in fx["horizons"].array) {
            val k = cases[c["name"].s]!!
            val p = AtmosphereGuard.horizonProblem(k.set, k.lat, k.lon)
            assertEquals("${c["name"].s}: ${p ?: "null"} vs ${c["problem"].s}", c["problem"].isNull, p == null)
        }
    }

    @Test
    fun envelopeAndAnomalies() {
        val march = LocalDate.of(2026, 3, 15)
        for (c in fx["anomaliesNormal"].array) {
            val p = AtmosphereGuard.anomalyProblem(specOf(c["spec"]), march, jerusalem, c["normal"].d)
            assertEquals("normal ${c["normal"].d}: ${p ?: "null"}", c["problem"].isNull, p == null)
        }
        for (c in fx["cells"].array) assertEquals(c["id"].s, ClimateEnvelope.cellId(c["lat"].d, c["lon"].d))
        ClimateEnvelope.set(ClimateEnvelope.parse(fx["envelope"].obj)!!)
        try {
            for (c in fx["anomaliesEnvelope"].array) {
                val p = AtmosphereGuard.anomalyProblem(specOf(c["spec"]), LocalDate.of(2026, c["month"].i, 15), jerusalem)
                assertEquals("envelope ${c["month"].i}: ${p ?: "null"} vs ${c["problem"].s}", c["problem"].isNull, p == null)
            }
            for (c in fx["envelopeAt"].array) {
                val a = c["args"].doubles
                val r = ClimateEnvelope.at(a[0], a[1], a[2].toInt(), a[3])
                if (c["range"].isNull) assertNull(r) else {
                    assertClose(r?.get(0), c["range"][0].d, 1e-12, "guard", "envelope lo")
                    assertClose(r?.get(1), c["range"][1].d, 1e-12, "guard", "envelope hi")
                }
            }
        } finally { clearEnvelopes() }
    }

    @Test
    fun providers() {
        val normals = normalsOf(fx["normals"])
        val withDew = normalsOf(fx["normals"], 925.0, doubleArrayOf(2.0, 2.0, 3.0, 5.0, 8.0, 11.0, 14.0, 15.0, 13.0, 10.0, 6.0, 3.0),
            doubleArrayOf(4.0, 4.0, 5.0, 6.0, 9.0, 12.0, 15.0, 16.0, 14.0, 11.0, 7.0, 5.0))
        val mc = Refraction.monthlyClimate(withDew)
        for (c in fx["monthly"].array) {
            val s = mc.airFor(LocalDate.parse(c["date"].s), SolarEvent.valueOf(c["event"].s.uppercase()), jerusalem) as SurfaceAir
            val e = specOf(c["spec"]) as SurfaceAir
            assertClose(s.temperatureC, e.temperatureC, 1e-12, "provider", "T ${c["date"].s}")
            assertClose(s.dewPointC, e.dewPointC, 1e-12, "provider", "Td ${c["date"].s}")
            assertEquals(e.pressureMb, s.pressureMb)
            assertEquals(e.heightM, s.heightM)
            assertEquals(e.source, s.source)
        }
        val pathInversion = TestAir.specs["inversion"]!!
        val bad = AtmosphereProvider { _, _, _ -> SurfaceAir(400.0) }
        val anomalous = AtmosphereProvider { _, _, _ -> SurfaceAir(58.0, source = "forecast") }
        val nothing = AtmosphereProvider { _, _, _ -> null }
        val mcPlain = Refraction.monthlyClimate(normals)
        val chains = mapOf(
            "forecast first" to Refraction.chainProviders(AtmosphereProvider { _, _, _ -> SurfaceAir(14.0, source = "forecast") }, mcPlain),
            "bad then normals" to Refraction.chainProviders(bad, mcPlain),
            "anomalous then normals" to Refraction.chainProviders(nothing, anomalous, mcPlain),
            "anomalous with envelope" to Refraction.chainProviders(anomalous),
            "path then normals" to Refraction.chainProviders(AtmosphereProvider { _, _, _ -> pathInversion }, mcPlain),
            "all bad" to Refraction.chainProviders(bad, nothing),
        )
        // the generator loaded its envelope before the chains
        ClimateEnvelope.set(ClimateEnvelope.parse(fx["envelope"].obj)!!)
        try {
            for (c in fx["chains"].array) {
                val p = chains[c["name"].s]!!
                for ((key, date, ev) in listOf(Triple("sunrise", "2026-03-20", SolarEvent.SUNRISE), Triple("sunset", "2026-07-20", SolarEvent.SUNSET))) {
                    val got = p.airFor(LocalDate.parse(date), ev, jerusalem)
                    val e = c[key]
                    if (e.isNull) { assertNull(c["name"].s, got); continue }
                    val exp = specOf(e)
                    assertEquals(c["name"].s, exp is PathAir, got is PathAir)
                    if (exp is SurfaceAir) assertClose((got as? SurfaceAir)?.temperatureC, exp.temperatureC, 1e-12, "provider", c["name"].s)
                }
            }
        } finally { clearEnvelopes() }
    }

    @Test
    fun sunsetAir() {
        for (c in fx["sunsetAir"].array) {
            val prof = ServerPathAtmosphere.parseProfiles(JSONArray().put(c["profile"].obj))[0]
            val out = SunsetAir.correctColumn(prof, c["model"].s)
            val e = ServerPathAtmosphere.parseProfiles(JSONArray().put(c["out"].obj))[0]
            assertEquals("${c["model"].s} ${c["i"].i}", e.levels.size, out.levels.size)
            for ((a, b) in out.levels.zip(e.levels)) {
                assertClose(a.h, b.h, 1e-12, "sunset air", "h")
                assertClose(a.t, b.t, 1e-12, "sunset air", "t")
                assertClose(a.p, b.p, 1e-9, "sunset air", "p")
            }
        }
    }
}
