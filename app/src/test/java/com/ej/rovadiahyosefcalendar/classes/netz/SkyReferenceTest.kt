package com.ej.rovadiahyosefcalendar.classes.netz

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * The sky model against libRadtran 2.0.6 (Emde et al. 2016), the radiative-transfer reference: MYSTIC's Monte Carlo in a
 * spherical atmosphere (US standard air, 300 DU ozone, its default Shettle haze scaled to the optical depth with Angstrom 1.3,
 * single-scattering albedo 0.9, Henyey-Greenstein g 0.76, ground albedo 0.15), 400-700 nm every 20 nm, made into luminance and
 * chromaticity with the same CIE tables. Monte Carlo noise is under 2% here (the same 50 points as the web app's).
 *
 * Daylight and the sunrise: luminance within 30%, colour within 0.03 (xy). Twilight to the Sun 6 degrees down: within 1.6 times
 * and 0.045; 9 degrees down (the reference's Monte Carlo noise is 2-8% there): within 2 times and 0.06. Past that the
 * reference's own noise grows to 10-25% and it is not held to it (12 degrees down it is mostly within 0.6-1.3 times, the glow
 * low toward the Sun at 0.4).
 */
class SkyReferenceTest {
    private class Ref(val sza: Int, val aod: Double, val alt: Double, val fromSun: Double, y: Number, val cx: Double, val cy: Double) {
        val y = y.toDouble()
    }

    private val refs = listOf(
        Ref(60, 0.03, 90.0, 0.0, 1198, 0.239, 0.243),
        Ref(60, 0.03, 30.0, 0.0, 1.572e+04, 0.296, 0.312),
        Ref(60, 0.03, 30.0, 180.0, 2132, 0.238, 0.244),
        Ref(60, 0.03, 5.0, 0.0, 1.517e+04, 0.302, 0.324),
        Ref(60, 0.03, 5.0, 180.0, 8306, 0.271, 0.295),
        Ref(60, 0.15, 90.0, 0.0, 1745, 0.256, 0.264),
        Ref(60, 0.15, 30.0, 0.0, 5.526e+04, 0.314, 0.332),
        Ref(60, 0.15, 30.0, 180.0, 2458, 0.246, 0.255),
        Ref(60, 0.15, 5.0, 0.0, 3.214e+04, 0.332, 0.348),
        Ref(60, 0.15, 5.0, 180.0, 6201, 0.285, 0.306),
        Ref(90, 0.03, 90.0, 0.0, 134.6, 0.264, 0.278),
        Ref(90, 0.03, 30.0, 0.0, 587.5, 0.301, 0.315),
        Ref(90, 0.03, 30.0, 180.0, 346.9, 0.278, 0.297),
        Ref(90, 0.03, 5.0, 0.0, 5837, 0.433, 0.411),
        Ref(90, 0.03, 5.0, 180.0, 557.5, 0.366, 0.366),
        Ref(90, 0.15, 90.0, 0.0, 127.8, 0.259, 0.273),
        Ref(90, 0.15, 30.0, 0.0, 631.9, 0.310, 0.322),
        Ref(90, 0.15, 30.0, 180.0, 288.9, 0.270, 0.291),
        Ref(90, 0.15, 5.0, 0.0, 3084, 0.457, 0.406),
        Ref(90, 0.15, 5.0, 180.0, 262.2, 0.320, 0.330),
        Ref(94, 0.03, 90.0, 0.0, 5.097, 0.242, 0.247),
        Ref(94, 0.03, 30.0, 0.0, 25.97, 0.272, 0.283),
        Ref(94, 0.03, 30.0, 180.0, 8.489, 0.251, 0.261),
        Ref(94, 0.03, 5.0, 0.0, 363.1, 0.400, 0.395),
        Ref(94, 0.03, 5.0, 180.0, 7.272, 0.257, 0.275),
        Ref(94, 0.15, 90.0, 0.0, 5.156, 0.240, 0.248),
        Ref(94, 0.15, 30.0, 0.0, 28.78, 0.283, 0.297),
        Ref(94, 0.15, 30.0, 180.0, 7.811, 0.247, 0.263),
        Ref(94, 0.15, 5.0, 0.0, 185.1, 0.429, 0.399),
        Ref(94, 0.15, 5.0, 180.0, 5.85, 0.259, 0.276),
        Ref(96, 0.03, 90.0, 0.0, 0.4878, 0.225, 0.229),
        Ref(96, 0.03, 30.0, 0.0, 3.045, 0.259, 0.272),
        Ref(96, 0.03, 30.0, 180.0, 0.6664, 0.235, 0.241),
        Ref(96, 0.03, 5.0, 0.0, 55.52, 0.393, 0.386),
        Ref(96, 0.03, 5.0, 180.0, 1.114, 0.268, 0.281),
        Ref(96, 0.15, 90.0, 0.0, 0.5265, 0.237, 0.242),
        Ref(96, 0.15, 30.0, 0.0, 3.729, 0.272, 0.290),
        Ref(96, 0.15, 30.0, 180.0, 0.7027, 0.238, 0.251),
        Ref(96, 0.15, 5.0, 0.0, 27.28, 0.425, 0.394),
        Ref(96, 0.15, 5.0, 180.0, 0.7815, 0.264, 0.280),
        Ref(99, 0.03, 90.0, 0.0, 0.01865, 0.237, 0.235),
        Ref(99, 0.03, 30.0, 0.0, 0.1177, 0.258, 0.301),
        Ref(99, 0.03, 30.0, 180.0, 0.04169, 0.229, 0.236),
        Ref(99, 0.03, 5.0, 0.0, 4.355, 0.379, 0.388),
        Ref(99, 0.03, 5.0, 180.0, 0.07863, 0.280, 0.304),
        Ref(99, 0.15, 90.0, 0.0, 0.02485, 0.231, 0.239),
        Ref(99, 0.15, 30.0, 0.0, 0.1598, 0.275, 0.286),
        Ref(99, 0.15, 30.0, 180.0, 0.04822, 0.246, 0.246),
        Ref(99, 0.15, 5.0, 0.0, 2.124, 0.422, 0.395),
        Ref(99, 0.15, 5.0, 180.0, 0.05076, 0.281, 0.294)
    )

    @Test
    fun matchesLibRadtran() {
        val bad = mutableListOf<String>()
        for (r in refs) {
            val sky = PhysicalSky(90.0 - r.sza, 90.0, SkyAir(r.aod, null, 15.0), 0.0, null, 2026)
            val c = sky.sunlitXyz(r.alt, 90.0 + r.fromSun)
            val s = c[0] + c[1] + c[2]
            val ratio = c[1] / r.y
            val dxy = hypot(c[0] / s - r.cx, c[1] / s - r.cy)
            val (lo, hi, maxDxy) = when {
                r.sza <= 90 -> Triple(0.7, 1.3, 0.03)
                r.sza <= 96 -> Triple(1 / 1.6, 1.6, 0.045)
                else -> Triple(0.5, 2.0, 0.06)
            }
            val okY = ratio in lo..hi
            val okC = dxy <= maxDxy
            if (!okY || !okC) bad += "sza ${r.sza} aod ${r.aod} view ${r.alt}/${r.fromSun}: ratio %.2f dxy %.3f".format(ratio, dxy)
        }
        assertTrue(bad.joinToString("; "), bad.isEmpty())
    }
}
