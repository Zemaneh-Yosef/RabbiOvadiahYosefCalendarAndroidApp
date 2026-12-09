package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.testsupport.Fixtures
import com.ej.rovadiahyosefcalendar.classes.testsupport.J
import com.ej.rovadiahyosefcalendar.classes.testsupport.TestAir
import com.ej.rovadiahyosefcalendar.classes.testsupport.assertClose
import com.kosherjava.zmanim.util.GeoLocation
import org.junit.Test

/**
 * Sea-level and elevated sunrise / sunset under standard air and synthetic atmospheres, against the iOS app's fixtures (the website's
 * numbers). The iOS test's getSunsets epoch check has no counterpart here: ROYSPACalculator has getSunrises only (the sunset
 * times themselves are checked through getUTCSunset).
 */
class RiseSetTest {
    private val fx = Fixtures.json("astro-riseset.json")

    /** UTC hours compared in seconds. */
    private fun hours(got: Double, exp: Double, cat: String, what: String) {
        if (exp.isNaN() || got.isNaN()) { assertClose(got, exp, 0.0, cat, what); return }
        var d = got - exp
        if (d > 12) d -= 24 else if (d < -12) d += 24
        assertClose(exp + d * 3600, exp, 1.0, cat, what)
    }

    @Test
    fun sunriseSunset() {
        val places = fx["places"].array.associateBy { it["name"].s }
        val calcs = HashMap<String, Pair<GeoLocation, ROYSPACalculator>>()
        for (c in fx["cases"].array) {
            val p = places[c["place"].s]!!
            val key = "${c["place"].s}|${c["air"].s}|${c["settings"]["humidity"].b}|${c["settings"]["realHeights"].bOpt ?: true}"
            val (geo, calc) = calcs.getOrPut(key) {
                val g = TestAir.geo(p)
                Pair(g, TestAir.calc(g, c["air"].s, c["settings"]))
            }
            val d = TestAir.date(c["date"].s)
            val what = "$key ${c["date"].s}"
            hours(calc.getUTCSunrise(d, geo, 90.0, false), c["sunriseSea"].d, "sunrise/sunset s", "$what sunriseSea")
            hours(calc.getUTCSunrise(d, geo, 90.0, true), c["sunriseElev"].d, "sunrise/sunset s", "$what sunriseElev")
            hours(calc.getUTCSunset(d, geo, 90.0, false), c["sunsetSea"].d, "sunrise/sunset s", "$what sunsetSea")
            hours(calc.getUTCSunset(d, geo, 90.0, true), c["sunsetElev"].d, "sunrise/sunset s", "$what sunsetElev")
            hours(calc.getUTCSunrise(d, geo, 106.1, false), c["alos"].d, "twilight/noon s", "$what alos")
            hours(calc.getUTCSunset(d, geo, 96.0, false), c["tzet"].d, "twilight/noon s", "$what tzet")
            hours(calc.getUTCNoon(d, geo), c["noon"].d, "twilight/noon s", "$what noon")
            hours(calc.getUTCMidnight(d, geo), c["midnight"].d, "twilight/noon s", "$what midnight")
            hours(calc.getTimeAtAzimuth(d, geo, 90.0), c["az90"].d, "twilight/noon s", "$what az90")
            sunrisesEpoch(calc, geo, d, c, what)
            if (!c["baseSunrise"].isNull || !c["baseSunset"].isNull) {
                val g2 = TestAir.geo(p)
                val e = p["elevation"].d
                g2.setHorizonElevationAtSunrise(e * 0.4)
                g2.setHorizonElevationAtSunset(e * 0.9)
                hours(calc.getUTCSunrise(d, g2, 90.0, true), c["baseSunrise"].d, "sunrise/sunset s", "$what baseSunrise")
                hours(calc.getUTCSunset(d, g2, 90.0, true), c["baseSunset"].d, "sunrise/sunset s", "$what baseSunset")
            }
        }
    }

    private fun sunrisesEpoch(calc: ROYSPACalculator, geo: GeoLocation, d: java.time.LocalDate, c: J, what: String) {
        val r = calc.getSunrises(d, geo)
        assertClose(r[0], c["sunrises"]["seaLevel"].d, 1000.0, "epoch ms", "$what sunrises.seaLevel")
        assertClose(r[1], c["sunrises"]["elevated"].d, 1000.0, "epoch ms", "$what sunrises.elevated")
    }

    @Test
    fun kosherJavaModelAndDepression() {
        val places = fx["places"].array.associateBy { it["name"].s }
        for (c in fx["kosherjava"].array) {
            val geo = TestAir.geo(places[c["place"].s]!!)
            val calc = ROYSPACalculator(35.0, ROYSPACalculator.ElevationModel.KOSHERJAVA)
            calc.configureForLocation(geo)
            val d = TestAir.date(c["date"].s)
            hours(calc.getUTCSunrise(d, geo, 90.0, true), c["sunriseElev"].d, "sunrise/sunset s", "kj ${c["place"].s}")
            hours(calc.getUTCSunset(d, geo, 90.0, true), c["sunsetElev"].d, "sunrise/sunset s", "kj ${c["place"].s}")
        }
        val calc = ROYSPACalculator()
        calc.configureForLocation(TestAir.geo(fx["places"][0]))
        for (c in fx["depression"].array) {
            assertClose(calc.getHorizonDepression(c["h"].d), c["std"].d, 1e-9, "depression deg", "${c["h"].d}")
            assertClose(calc.getObservedDip(c["h"].d), c["dip"].d, 1e-9, "depression deg", "dip ${c["h"].d}")
        }
    }
}
