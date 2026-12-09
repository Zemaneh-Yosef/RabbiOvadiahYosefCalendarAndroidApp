package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.testsupport.Fixtures
import com.ej.rovadiahyosefcalendar.classes.testsupport.assertClose
import com.kosherjava.zmanim.util.GeoLocation
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** The Sun's apparent place: Delta-T, nutation, VSOP87D, sidereal time, SPA's topocentric reduction, against the iOS app's fixtures (the website's numbers). */
class SunPositionTest {
    private val fx = Fixtures.json("astro-sun.json")

    /**
     * A Julian day exactly midway between two of the days the Sun's place is computed on (0h UT, interpolated from the five nearest):
     * the nearest one is a tie. The website (JavaScript Math.round) and the iOS app take the later; kotlin.math.round takes the even
     * one, the earlier here: the interpolation then runs from the other side and the place differs by ~1e-8 deg.
     */
    private fun isTie(jd: Double) = (jd - 0.5) % 1.0 == 0.5

    @Test
    fun deltaTNutationAndCoordinates() {
        val calc = ROYSPACalculator()
        for (c in fx["cases"].array) {
            val jd = c["jd"].d
            assertClose(DeltaT.deltaT(jd), c["deltaT"].d, 1e-9, "deltaT s", "$jd")
            assertClose(DeltaT.ut1MinusUtc(jd), c["ut1MinusUtc"].d, 1e-9, "ut1-utc s", "$jd")
            val n = Nutation.nutation((jd - 2451545) / 36525)
            assertClose(n[0], c["nutation"][0].d, 1e-9, "nutation arcsec", "$jd")
            assertClose(n[1], c["nutation"][1].d, 1e-9, "nutation arcsec", "$jd")
            if (!isTie(jd)) {// (the tie's own are in solarCoordsAtAHalfDayTie)
                val sc = calc.solarCoords(jd)
                for (i in 0 until 6) assertClose(sc[i], c["coords"][i].d, if (i == 4) 1e-12 else 1e-8, "solarCoords deg", "$jd[$i]")
                assertClose(calc.equationOfTime(jd), c["eot"].d, 1e-8, "eot min", "$jd")
            }
            for ((key, p) in listOf("topoJerusalem" to Triple(31.778, 35.235, 754.0), "topoTromso" to Triple(69.6492, 18.9553, 10.0))) {
                val t = calc.topocentric(jd, p.first, p.second, p.third)
                for (i in 0 until 3) assertClose(t[i], c[key][i].d, 1e-6, "topocentric deg", "$key $jd[$i]")
            }
        }
    }

    @Test
    fun deltaTSettings() {
        val o = ROYSPACalculator().apply { setDeltaTOverride(67.0) }
        val off = ROYSPACalculator().apply { setApplyDeltaT(false) }
        for (c in fx["settings"].array.filter { !isTie(it["jd"].d) }) {// (the tie's own are in solarCoordsAtAHalfDayTie)
            val jd = c["jd"].d
            val a = o.solarCoords(jd)
            val b = off.solarCoords(jd)
            for (i in 0 until 6) {
                assertClose(a[i], c["override67"][i].d, 1e-8, "solarCoords deg", "override $jd[$i]")
                assertClose(b[i], c["off"][i].d, 1e-8, "solarCoords deg", "off $jd[$i]")
            }
        }
    }

    /** The ties of the two tests above (JD 2451545.0, noon UT on 1 January 2000), at the iOS tolerances: RA 1.007e-8 deg off (1e-8), equation of time 4.0e-8 min off (1e-8), override 2.6e-8 off. */
    @Test
    fun solarCoordsAtAHalfDayTie() {
        val calc = ROYSPACalculator()
        for (c in fx["cases"].array.filter { isTie(it["jd"].d) }) {
            val jd = c["jd"].d
            val sc = calc.solarCoords(jd)
            for (i in 0 until 6) assertClose(sc[i], c["coords"][i].d, if (i == 4) 1e-12 else 1e-8, "solarCoords deg", "$jd[$i]")
            assertClose(calc.equationOfTime(jd), c["eot"].d, 1e-8, "eot min", "$jd")
        }
        val o = ROYSPACalculator().apply { setDeltaTOverride(67.0) }
        val off = ROYSPACalculator().apply { setApplyDeltaT(false) }
        for (c in fx["settings"].array.filter { isTie(it["jd"].d) }) {
            val jd = c["jd"].d
            val a = o.solarCoords(jd)
            val b = off.solarCoords(jd)
            for (i in 0 until 6) {
                assertClose(a[i], c["override67"][i].d, 1e-8, "solarCoords deg", "override $jd[$i]")
                assertClose(b[i], c["off"][i].d, 1e-8, "solarCoords deg", "off $jd[$i]")
            }
        }
    }

    @Test
    fun elevationAndAzimuthAtInstants() {
        val calc = ROYSPACalculator()
        val g = GeoLocation("x", 31.778, 35.235, 754.0, ZoneId.of("UTC"))
        for (c in fx["instants"].array) {
            val at = Instant.ofEpochMilli(c["ms"].d.toLong())
            assertClose(calc.getSolarElevation(at, g), c["elevation"].d, 1e-6, "topocentric deg", "elev ${c["ms"].d}")
            assertClose(calc.getSolarAzimuth(at, g), c["azimuth"].d, 1e-6, "topocentric deg", "az ${c["ms"].d}")
        }
    }
}
