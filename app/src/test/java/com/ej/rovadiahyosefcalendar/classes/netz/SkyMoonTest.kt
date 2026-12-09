package com.ej.rovadiahyosefcalendar.classes.netz

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos

/**
 * The Moon against Astronomy Engine 2.1.19 itself (its Python build, which the Android app's Kotlin one matches): Equator(Moon,
 * of date, aberration) -> Horizon(normal refraction), Illumination's phase angle, the topocentric distance. (The iOS test's Date
 * overload has no Android counterpart; the epoch-ms part and the height below sea level are kept.)
 */
class SkyMoonTest {
    /** epoch ms, lat, lon, height (m); altitude, azimuth, phase angle (deg), distance (km) */
    private class Ref(val ms: Long, val lat: Double, val lon: Double, val h: Double, val alt: Double, val az: Double, val phase: Double, val km: Double)

    private val refs = listOf(
        Ref(1797134400000, 31.778, 35.235, 800.0, -45.590095300013814, 87.22512913393153, 135.16471887796453, 409480.4349863348),
        Ref(1781000000000, 40.0954, -74.2177, 20.0, 46.42485754346157, 145.04627770562033, 102.1687276321541, 375094.9845962697),
        Ref(1767225600000, 51.57, -0.07, 30.0, 52.037989428875925, 241.84183248021623, 34.10889955010246, 355968.75488104956),
        Ref(1700000000000, -33.87, 151.21, 0.0, 28.614604453509237, 102.94375038664442, 160.83652330210668, 378033.4000826193),
        Ref(1735689600000, 55.75, 37.62, 150.0, -56.44522351284661, 36.951186793909805, 166.09529718666957, 387036.56896089274),
        Ref(1800000000000, 69.65, 18.96, 10.0, -0.0742970312111737, 56.34123392851029, 96.20473831099129, 385079.5250107632),
        Ref(1609459200000, 0.0, 0.0, 0.0, 55.979355036341985, 44.884548636262586, 22.168075544232867, 381160.19481592724),
        Ref(1893456000000, -54.8, -68.3, 2000.0, -10.927113292168741, 201.7909179886666, 137.6631266873611, 365743.62622964784),
        Ref(946728000000, 31.0, 35.0, 0.0, -8.443539288049465, 262.13049078099124, 122.666408651873, 403388.5782242418),
        Ref(1795000000000, 31.778, 35.235, 800.0, 4.289657209504739, 102.54789807389115, 78.86008436913325, 392306.04522964184),
    )

    private fun signedAz(d: Double) = ((d % 360) + 540) % 360 - 180

    @Test
    fun matchesAstronomyEngine() {
        for (r in refs) {
            val m = SkyMoon.at(r.ms, r.lat, r.lon, r.h)
            val dAz = abs(signedAz(m.azDeg - r.az)) * cos(Math.toRadians(r.alt))
            assertEquals("altitude at ${r.ms}", r.alt, m.altDeg, 1e-9)
            assertEquals("azimuth at ${r.ms}", 0.0, dAz, 1e-9)
            assertEquals("phase at ${r.ms}", r.phase, m.phaseAngleDeg, 1e-9)
            assertEquals("distance at ${r.ms}", r.km, m.distanceKm, 1e-6)
        }
    }

    @Test
    fun dateOverloadAndHeightBelowSea() {
        val a = SkyMoon.at(1_797_134_400_000, 31.5, 35.4, -400.0)
        val b = SkyMoon.at(1_797_134_400_000, 31.5, 35.4, 0.0)
        assertEquals(b.altDeg, a.altDeg, 0.0)
        assertEquals(b.azDeg, a.azDeg, 0.0)
        assertEquals(b.phaseAngleDeg, a.phaseAngleDeg, 0.0)
        assertEquals(b.distanceKm, a.distanceKm, 0.0)
    }
}
