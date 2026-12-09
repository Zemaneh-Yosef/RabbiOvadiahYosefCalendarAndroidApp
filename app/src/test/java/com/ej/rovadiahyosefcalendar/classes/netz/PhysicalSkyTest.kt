package com.ej.rovadiahyosefcalendar.classes.netz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The physical sky against what is measured, and how it answers the air. The Sun is in the east (azimuth 90). */
class PhysicalSkyTest {
    private fun sky(sunAlt: Double, air: SkyAir = SkyAir.TYPICAL, lp: Double? = null) = PhysicalSky(sunAlt, 90.0, air, 0.0, lp, 2026)
    private val clean = SkyAir(0.03, 30.0, 0.0)
    private val hazy = SkyAir(0.8, 60.0, 30.0)

    @Test
    fun brightnessAsMeasured() {
        // a clear day's zenith: a few thousand cd/m^2
        assertTrue(sky(30.0).luminance(90.0, 0.0) in 1_000.0..10_000.0)
        // on level ground: ~3 lux at the end of civil twilight, ~0.01 at the end of nautical, ~0.001 on a moonless night
        assertTrue(sky(-6.0).groundIlluminance() in 1.0..20.0)
        assertTrue(sky(-12.0).groundIlluminance() in 0.003..0.05)
        assertTrue(sky(-18.0).groundIlluminance() in 0.0002..0.003)
        // brighter toward the Sun, and darker as it sinks, down to the night sky's own glow
        assertTrue(sky(-4.0).luminance(5.0, 90.0) > 4 * sky(-4.0).luminance(5.0, 270.0))
        var last = Double.MAX_VALUE
        for (a in 30 downTo -18) {
            val l = sky(a.toDouble()).luminance(30.0, 0.0)
            assertTrue("at $a: $l after $last", l <= last * (1 + 1e-9))
            last = l
        }
    }

    @Test
    fun theAirChangesTheSky() {
        // more haze, more water vapour, more extinction
        assertTrue(sky(10.0, clean).extinction < sky(10.0).extinction && sky(10.0).extinction < sky(10.0, hazy).extinction)
        assertTrue(sky(10.0, SkyAir(0.15, 90.0, 30.0)).extinction > sky(10.0, SkyAir(0.15, 20.0, -10.0)).extinction)
        // clean air: a deeper blue overhead; haze: whiter
        fun blueness(v: DoubleArray) = 1 - v[0] - v[1]
        val zClean = sky(30.0, clean).xyY(90.0, 0.0)
        val zTyp = sky(30.0).xyY(90.0, 0.0)
        val zHazy = sky(30.0, hazy).xyY(90.0, 0.0)
        assertTrue(blueness(zClean) > blueness(zTyp) && blueness(zTyp) > blueness(zHazy))
        assertTrue(zTyp[0] < 0.29 && zTyp[1] < 0.30)
    }

    @Test
    fun twilightColours() {
        // at sunrise the horizon under the Sun is orange-red, the sky overhead blue
        val s = sky(0.0)
        val glow = s.xyY(2.0, 90.0)
        val zenith = s.xyY(90.0, 0.0)
        assertTrue(glow[0] > 0.45)
        assertTrue(zenith[0] < 0.29)
        // the blue hour: the zenith stays blue with the Sun well down
        assertTrue(sky(-4.0).xyY(90.0, 0.0)[0] < 0.28)
        // where the Sun no longer reaches, the light scattered many times keeps the zenith a deep blue (~25,000 K and more)
        val deep = sky(-8.0).xyY(90.0, 0.0)
        assertTrue(deep[0] < 0.24 && deep[1] < 0.24)
    }

    @Test
    fun lightPollution() {
        val dark = sky(-18.0)
        val city = sky(-18.0, lp = 0.03)
        // the server's value is the sky's average: the zenith has 1 / 2.25 of it, the horizon more, the mean over the sky all of it
        assertEquals(dark.luminance(90.0, 0.0) + 0.03 / PhysicalSky.LP_SKY_AVERAGE, city.luminance(90.0, 0.0), 1e-9)
        assertTrue(city.luminance(5.0, 0.0) - dark.luminance(5.0, 0.0) > 3 * 0.03 / PhysicalSky.LP_SKY_AVERAGE)
        val n = 2000
        var mean = 0.0
        for (i in 0 until n) mean += PhysicalSky.lightPollutionShape((i + 0.5) / n) / n// even in cos z: even in solid angle
        assertEquals(PhysicalSky.LP_SKY_AVERAGE, mean, 1e-3)
        assertTrue(city.groundIlluminance() > 10 * dark.groundIlluminance())
        // warm light: the night sky's colour moves toward orange
        assertTrue(city.xyY(45.0, 0.0)[0] > dark.xyY(45.0, 0.0)[0])
    }

    @Test
    fun theScreenDarkensThroughTheNight() {
        // as drawn: a dark night stays dark, and a light-polluted one never brightens as the twilight ends
        for (lp in listOf(null, 0.03)) {
            var last = 2f
            for (a in -2 downTo -18) {
                val im = sky(a.toDouble(), lp = lp).render(24, 42, 400, 700, 90.0, 0.0, 0.82f, 14.0)
                assertTrue("ground at $a with $lp", im.ground <= last + 1e-3f)
                last = im.ground
            }
        }
        val night = sky(-18.0).render(8, 8, 400, 400, 90.0, 0.0, 0.82f, 14.0)
        val top = night.argb[0]
        assertTrue(((top shr 16) and 0xff) < 20 && ((top shr 8) and 0xff) < 20 && (top and 0xff) < 30)
        // daylight and civil twilight: the ground shown about as it is; by the end of nautical twilight, dim and colourless
        assertEquals(1f, sky(30.0).render(8, 8, 400, 400, 90.0, 0.0, 0.82f, 14.0).ground, 0.05f)
        assertTrue(sky(-5.0).render(8, 8, 400, 400, 90.0, 0.0, 0.82f, 14.0).ground > 0.8f)
        val nautical = sky(-12.0).render(8, 8, 400, 400, 90.0, 0.0, 0.82f, 14.0)
        assertTrue(nautical.ground < 0.3f && nautical.groundColour < 0.1f)
    }

    @Test
    fun moonlight() {
        // a full Moon 45 degrees up on a dark night: ~0.1-0.3 lux on the ground, the sky ~100 times brighter than moonless
        val moon = PhysicalSky.Moon(45.0, 270.0, 0.0)
        val lit = PhysicalSky(-25.0, 90.0, SkyAir.TYPICAL, 0.0, null, 2026, moon)
        val dark = sky(-25.0)
        assertTrue(lit.groundIlluminance() in 0.08..0.4)
        assertTrue(lit.luminance(60.0, 0.0) > 10 * dark.luminance(60.0, 0.0))
        // a crescent's light is far less, and the Moon's light counts for nothing in daylight
        val crescent = PhysicalSky(-25.0, 90.0, SkyAir.TYPICAL, 0.0, null, 2026, PhysicalSky.Moon(45.0, 270.0, 140.0))
        assertTrue(crescent.groundIlluminance() < lit.groundIlluminance() / 10)
        assertEquals(sky(20.0).luminance(60.0, 0.0), PhysicalSky(20.0, 90.0, SkyAir.TYPICAL, 0.0, null, 2026, moon).luminance(60.0, 0.0), 1e-9)
    }

    @Test
    fun dustYellowsTheSky() {
        val dusty = PhysicalSky(30.0, 90.0, SkyAir.of(0.5, null, SkyAirClient.Haze(2000.0, 0.15, 0.85, 0.0)), 0.0, null, 2026)
        val smoky = PhysicalSky(30.0, 90.0, SkyAir.of(0.5, null, SkyAirClient.Haze(2000.0, 0.9, 0.0, 0.0)), 0.0, null, 2026)
        // overhead: dust takes out blue there. (Away from the Sun it need not: dust scatters more strongly forward than smoke,
        // so less of its light goes that way, and the sky there keeps more of the molecules' blue.)
        val d = dusty.xyY(90.0, 0.0)
        val f = smoky.xyY(90.0, 0.0)
        assertTrue("dust ${d.toList()} smoke ${f.toList()}", d[0] + d[1] > f[0] + f[1])
    }

    @Test
    fun displayKeepsGreyGreyAndWhitensBrightWarmLight() {
        fun rgb(c: Int) = intArrayOf((c shr 16) and 0xff, (c shr 8) and 0xff, c and 0xff)
        // daylight's white (D65) stays grey at every level
        for (lum in listOf(100.0, 1_000.0, 10_000.0)) {
            val c = rgb(PhysicalSky.display(0.3127, 0.3290, lum, 1_000.0))
            assertTrue("grey at $lum: ${c.toList()}", c.max() - c.min() <= 3)
        }
        // the warm glow by a low Sun: the brighter, the less saturated (the cones saturate)
        fun sat(lum: Double) = rgb(PhysicalSky.display(0.41, 0.40, lum, 1_000.0)).let { (it.max() - it.min()).toDouble() / it.max() }
        assertTrue("glow ${sat(1_000.0)} vs ${sat(20_000.0)}", sat(20_000.0) < sat(1_000.0))
        // the blue sky at the view's average stays blue
        val sky = rgb(PhysicalSky.display(0.26, 0.275, 1_000.0, 1_000.0))
        assertTrue("sky ${sky.toList()}", sky[2] - sky[0] > 30)
    }

    /** The grid the Netz screen draws (24 columns, a phone's shape), timed once the air's tables are built. */
    @Test
    fun renderTiming() {
        val air = SkyAir(0.2, 50.0, 12.0)
        val moon = PhysicalSky.Moon(20.0, 200.0, 60.0)
        var t = System.nanoTime()
        val s = PhysicalSky(-3.0, 95.0, air, 30.0, 0.01, 2026, moon)
        val tables = (System.nanoTime() - t) / 1e6
        t = System.nanoTime()
        val im = s.render(24, 52, 1179, 2556, 95.0, 0.0, 0.82f, 30.0)
        val frame = (System.nanoTime() - t) / 1e6
        assertEquals(24 * 52, im.argb.size)
        assertTrue(im.argb.all { (it ushr 24) == 0xff })
        println(String.format("PhysicalSky: tables %.0f ms, 24 x 52 frame %.0f ms", tables, frame))
    }
}
