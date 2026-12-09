package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.testsupport.Fixtures
import com.ej.rovadiahyosefcalendar.classes.testsupport.J
import com.ej.rovadiahyosefcalendar.classes.testsupport.assertClose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Star nightfall and the haze delay (star-nightfall.js), against the iOS app's fixtures. */
class HazeTest {
    private val fx = Fixtures.json("astro-haze.json")

    private fun series(s: J) = StarNightfall.HazeSeries(s["lat"].d, s["lon"].d, s["t0"].d, s["step"].d, s["aod"].doubles.toDoubleArray())

    private fun hazeData(h: J) = StarNightfall.HazeData(
        series(h["normals"]), if (h["forecast"].isNull) null else series(h["forecast"]), h["blpCdM2"].dOpt, h["forecastFetchedAt"].dOpt?.toLong(),
        Pair(h["normalsRange"][0].s, h["normalsRange"][1].s), h["source"].s, h["forecastSource"].sOpt, h["aodScale"].dOpt)

    @Test
    fun hazeDelay() {
        for (c in fx["delays"].array) {
            val d = LocalDate.parse(c["date"].s)
            val o = StarNightfall.Options(aod = c["aod"].d, blpCdM2 = c["blpCdM2"].dOpt, elevationM = c["elevationM"].d)
            val r = StarNightfall.hazeDelay(d, c["lat"].d, c["lon"].d, o, c["aodRef"].d)
            val what = "${c["lat"].d} ${c["date"].s} aod ${c["aod"].d}/${c["aodRef"].d} blp ${c["blpCdM2"].dOpt ?: 0.0}"
            assertEquals(what, c["delay"]["status"].s, r.status.name.lowercase().replace('_', '-'))
            assertClose(r.ms, c["delay"]["ms"].d, 1.0, "haze delay ms", what)
        }
    }

    @Test
    fun nightfall() {
        for (c in fx["nightfall"].array) {
            val o = c["options"]
            val opts = StarNightfall.Options(
                aod = o["aod"].d, skyAod = o["skyAod"].dOpt, blpCdM2 = o["blpCdM2"].dOpt,
                stars = o["stars"].sOpt?.let { StarNightfall.StarClass.valueOf(it.uppercase()) } ?: StarNightfall.StarClass.MEDIUM,
                together = o["together"].bOpt, nearDeg = o["nearDeg"].dOpt ?: 10.0, elevationM = o["elevationM"].dOpt ?: 0.0, marginMag = o["marginMag"].dOpt)
            val r = StarNightfall.starNightfall(LocalDate.parse(c["date"].s), c["lat"].d, c["lon"].d, opts)
            val what = "${c["lat"].d} ${c["date"].s} $o"
            assertClose(r.ms, c["result"]["ms"].d, 1.0, "nightfall ms", what)
            assertEquals(what, c["result"]["reached"].b, r.reached)
        }
    }

    @Test
    fun pieces() {
        val m = fx["misc"]
        for ((k, h) in listOf(0.0, 500.0, 1500.0, 3000.0).withIndex()) assertClose(StarNightfall.defaultAod(h), m["defaultAod"][k].d, 1e-12, "haze misc", "defaultAod $h")
        val twilight = listOf(Triple(0.0, 0.0, -6.0), Triple(10.0, 30.0, -9.0), Triple(45.0, 100.0, -12.0), Triple(80.0, 170.0, -3.0),
            Triple(90.0, 0.0, -15.0), Triple(5.0, 5.0, 2.0), Triple(100.0, 190.0, -20.0))
        for ((k, a) in twilight.withIndex()) {
            val v = StarNightfall.twilightLuminance(a.first, a.second, a.third)
            val e = m["twilight"][k].d
            assertClose(v / e, 1.0, 1e-12, "haze misc", "twilight $k")
        }
        for (s in m["sunAltAz"].array) {
            val r = StarNightfall.sunAltAz(s["ms"].d, 31.778, 35.235)
            assertClose(r[0], s["v"][0].d, 1e-9, "sun alt/az deg", "alt")
            assertClose(r[1], s["v"][1].d, 1e-9, "sun alt/az deg", "az")
        }
        val date = LocalDate.of(2026, 3, 20)
        for ((k, h) in listOf(-0.833, -7.165, -18.0).withIndex()) assertClose(StarNightfall.eveningSunAt(date, 31.778, 35.235, h), m["evening"][k].d, 1e-3, "haze moment ms", "evening $h")
        for ((k, h) in listOf(-0.833, -16.1).withIndex()) assertClose(StarNightfall.morningSunAt(date, 31.778, 35.235, h), m["morning"][k].d, 1e-3, "haze moment ms", "morning $h")
        val sky = StarNightfall.starsAt(1774026000000.0, 31.778, 35.235, StarNightfall.Options(aod = 0.2))
        for ((k, e) in m["starsAt"].array.withIndex()) {
            assertClose(sky[k].alt, e["alt"].d, 1e-9, "sky star", "alt $k")
            assertClose(sky[k].az, e["az"].d, 1e-9, "sky star", "az $k")
            assertClose(sky[k].mag, e["mag"].d, 0.0, "sky star", "mag $k")
            assertClose(sky[k].limit, e["limit"].d, 1e-9, "sky star", "limit $k")
        }
        assertTrue(sky.size >= m["starsAt"].array.size)
        val haze = hazeData(fx["haze"])
        for (s in fx["seriesAt"].array) assertClose(StarNightfall.hazeSeriesAt(haze.forecast!!, s["ms"].d), s["v"].d, 1e-12, "haze aod", "seriesAt")
        for (c in fx["hazeOn"].array) {
            val h = if (c["gefs"].b) haze.copy(forecastSource = "gefs", aodScale = 20.0) else haze
            val mo = StarNightfall.HazeMoment(c["moment"]["depressionDeg"].d, c["moment"]["rising"].b)
            val r = StarNightfall.hazeOn(h, LocalDate.parse(c["date"].s), mo)
            val what = "${c["date"].s} $mo"
            if (r == null) { assertTrue(what, c["result"].isNull); continue }
            assertClose(r.aod, c["result"]["aod"].d, 1e-9, "haze aod", what)
            assertClose(r.aodRef, c["result"]["aodRef"].d, 1e-9, "haze aod", what)
            assertEquals(what, c["result"]["forecast"].b, r.forecast)
        }
    }
}
