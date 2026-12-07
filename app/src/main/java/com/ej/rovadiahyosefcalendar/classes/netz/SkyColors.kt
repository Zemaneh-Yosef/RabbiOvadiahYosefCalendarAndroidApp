package com.ej.rovadiahyosefcalendar.classes.netz

import kotlin.math.tan

/** Colour mixing and the Sun's refraction for the Netz screen (the sky itself is [PhysicalSky]). */
object SkyColors {
    /** a + (b - a) * f per channel (RGB), opaque. */
    internal fun mix(a: Int, b: Int, f: Float): Int {
        fun ch(shift: Int): Int {
            val x = (a shr shift) and 0xff
            val y = (b shr shift) and 0xff
            return Math.round(x + (y - x) * f) shl shift
        }
        return (0xff shl 24) or ch(16) or ch(8) or ch(0)
    }

    /** Refraction (deg) to add to a true altitude (deg) for the apparent one (Saemundsson), as the website draws the Sun. */
    @JvmStatic
    fun refractionTrue(altDeg: Double): Double = 1.02 / tan(Math.toRadians(altDeg + 10.3 / (altDeg + 5.11))) / 60

    /** The Sun's apparent altitude from its true one; below -1.5 deg it is left as is (out of sight anyway). */
    @JvmStatic
    fun apparentAltitude(trueAltDeg: Double): Double =
        if (trueAltDeg > -1.5) trueAltDeg + refractionTrue(maxOf(trueAltDeg, -1.0)) else trueAltDeg
}
