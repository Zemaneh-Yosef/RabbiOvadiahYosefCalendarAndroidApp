package com.ej.rovadiahyosefcalendar.classes.netz

import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * The sky's brightness and colour in any direction, from the Sun's place (and the Moon's) and the air that day:
 *
 *  - The sunlit and moonlit sky: the light's spectrum worked out along each line of sight ([SkySpectrum]: scattering by the
 *    air and the day's haze, once and many times, through the ozone layer, with the Earth's shadow), which gives both its
 *    brightness (cd/m^2) and its colour: the blue of the day, the reds and the Earth's shadow of twilight, the blue hour.
 *    The Moon's light is the Sun's, reflected (a little redder), as bright as its phase makes it (Allen's magnitudes).
 *  - The night sky's own light (airglow, zodiacal light, starlight; with the solar cycle), brighter toward the horizon and
 *    dimmed by the air: B. Schaefer's model (Sky & Telescope, May 1998), the one term of it kept. What dims it is the air's
 *    extinction K (magnitudes per airmass, V band): Rayleigh scattering (less high up), ozone, water vapour (from the
 *    temperature and humidity) and haze (from the aerosol optical depth).
 *  - Light pollution (the server's World Atlas lookup, brought to this year) is added as warm (sodium / warm LED) light:
 *    the zenith's, rising toward the horizon so that its mean over the sky is the server's sky average.
 *  - Display: as the eye sees it, which turns from colour to night vision as the light fades (H. W. Jensen et al. 2000, as
 *    Stellarium does); as a camera exposes (Reinhard's tone curve, the eye adapted to the view's average, never to less than
 *    a dim twilight's, so the night stays dark); then sRGB.
 *
 * sunAltDeg: the Sun's apparent altitude; sunAzDeg: its azimuth. elevationM: the observer's height above sea level.
 * lightPollutionBlp: the server's light pollution averaged over the sky (cd/m^2, HazeData.blpCdM2: its zenith value times
 * [LP_SKY_AVERAGE]), null if unknown.
 * moon: where the Moon is and its phase, or null to leave its light out.
 */
class PhysicalSky(
    sunAltDeg: Double,
    sunAzDeg: Double,
    val air: SkyAir,
    elevationM: Double,
    lightPollutionBlp: Double?,
    year: Int,
    moon: Moon? = null,
) {
    /** The Moon: where it is (apparent altitude, azimuth), its phase angle (0 full, 180 new) and its distance (km). */
    class Moon(val altDeg: Double, val azDeg: Double, val phaseAngleDeg: Double, val distanceKm: Double = MEAN_MOON_KM) {
        /** its light above the air as a share of the Sun's (V band): Allen's magnitude by phase, at its distance */
        val shareOfSun: Double get() {
            val p = kotlin.math.abs(phaseAngleDeg).coerceAtMost(180.0)
            val v = -12.73 + 0.026 * p + 4e-9 * p.pow(4) + 5 * log10(distanceKm / MEAN_MOON_KM)
            return 10.0.pow(-0.4 * (v - SUN_V))
        }
    }

    /** The air's extinction (magnitudes per airmass, V band). */
    val extinction: Double

    /** the light pollution's colour: the lamps' light as this air scatters it */
    private val lpXy = SkySpectrum.skyglowXy(LAMP_K, air.aod ?: SkyAir.AOD_TYPICAL, air.angstrom)
    /** the light pollution's luminance at the zenith (cd/m^2) */
    private val lp = max(0.0, lightPollutionBlp ?: 0.0) / LP_SKY_AVERAGE
    private val sun = unit(sunAltDeg, sunAzDeg)
    private val sunZenith = (90 - sunAltDeg) * DEG
    private val nightTerm: Double
    private val moonDir: DoubleArray?
    private val moonShare: Double
    private val moonAlt: Double

    private val spectrum: SkySpectrum

    init {
        val h = max(0.0, elevationM)
        val aod = air.aod ?: SkyAir.AOD_TYPICAL
        val t = air.temperatureC ?: DEFAULT_TEMPERATURE_C
        val rh = air.relativeHumidity ?: DEFAULT_HUMIDITY
        // Rayleigh (by the pressure at the observer's height) and ozone, as StarNightfall's nightfall by the stars has them;
        // water vapour as Schaefer has it (more in warm, damp air); haze straight from its optical depth (1.0857 mag per unit)
        val rayleigh = RAYLEIGH_K * (1 - 0.0065 * h / 288.15).pow(5.25588)
        val water = 0.031 * 0.94 * (rh / 100) * exp(t / 15) * exp(-h / 8200)
        extinction = rayleigh + OZONE_K * air.ozone / SkyAir.TYPICAL_OZONE_DU + water + AOD_TO_MAG * aod

        nightTerm = 1.0e-13 + 0.3e-13 * cos(0.57118 * (year - 1992))

        // rounded, so the tables built for an air are reused for the next second's sky
        fun r(x: Double, step: Double) = Math.round(x / step) * step
        spectrum = SkySpectrum.of(SkySpectrum.Optics(
            aod = r(aod, 0.001), temperatureC = r(t, 1.0), elevationM = r(h, 10.0),
            hazeScaleM = r(air.hazeScaleHeightM, 50.0), angstrom = r(air.angstrom, 0.05), g = r(air.asymmetry, 0.01),
            albedoBlue = r(air.albedoBlue, 0.01), albedoRed = r(air.albedoRed, 0.01), ozoneDu = r(air.ozone, 5.0)))
        // the Moon's light counts once the twilight has faded enough for it to (it is ~1/400,000 of the Sun's), and while
        // it is up or just set (the air above still catches it)
        val useMoon = moon != null && moon.altDeg > -5 && sunAltDeg < MOON_FROM_SUN_ALT
        moonDir = if (useMoon) unit(moon!!.altDeg, moon.azDeg) else null
        moonShare = if (useMoon) moon!!.shareOfSun else 0.0
        moonAlt = moon?.altDeg ?: -90.0
    }

    /** The sky's luminance (cd/m^2) toward altDeg / azDeg, light pollution included. Below the horizon: as far above it. */
    fun luminance(altDeg: Double, azDeg: Double): Double = xyz(unit(altDeg, azDeg))[1]

    /** All the sky's light toward p, as CIE XYZ (Y in cd/m^2). */
    private fun xyz(p: DoubleArray): DoubleArray {
        val c = spectrum.xyz(p, sun)
        if (moonDir != null) {
            val m = spectrum.xyz(p, moonDir, moonShare)
            for (i in 0..2) c[i] += m[i]
        }
        // the night sky's own light, dimmed by the air below it, brighter toward the horizon
        val cosZ = kotlin.math.abs(p[2])
        val glow = (0.4 + 0.6 / sqrt(0.04 + 0.96 * cosZ * cosZ)) * nightTerm *
            10.0.pow(-0.4 * extinction * airmass(cosZ)) / 1.11e-15 * NANOLAMBERT_CDM2
        add(c, GLOW_X, GLOW_Y, glow)
        if (lp > 0) add(c, lpXy[0], lpXy[1], lp * lightPollutionShape(cosZ))
        return c
    }

    /** The sunlight scattered toward altDeg / azDeg alone (no Moon, night glow or light pollution), as CIE XYZ: for tests. */
    internal fun sunlitXyz(altDeg: Double, azDeg: Double): DoubleArray = spectrum.xyz(unit(altDeg, azDeg), sun)

    /** The chromaticity x, y and luminance Y (cd/m^2) toward altDeg / azDeg, before the eye's adaptation. */
    fun xyY(altDeg: Double, azDeg: Double): DoubleArray {
        val c = xyz(unit(altDeg, azDeg))
        val s = c[0] + c[1] + c[2]
        return if (s > 0 && c[1] > 0) doubleArrayOf(c[0] / s, c[1] / s, c[1]) else doubleArrayOf(NIGHT_X, NIGHT_Y, 0.0)
    }

    /**
     * Illuminance (lux) on level ground: the sky's light over the whole dome (a coarse sum) plus the Sun's own when it is
     * up, dimmed by the air on its way down.
     */
    fun groundIlluminance(): Double {
        var e = 0.0
        val nAlt = 9
        val nAz = 16
        val dAlt = PI / 2 / nAlt
        val dAz = 2 * PI / nAz
        for (i in 0 until nAlt) {
            val alt = (i + 0.5) * dAlt
            val w = sin(alt) * cos(alt) * dAlt * dAz
            for (j in 0 until nAz) e += luminance(alt / DEG, (j + 0.5) * dAz / DEG) * w
        }
        val sunAlt = 90 - sunZenith / DEG
        if (sunAlt > 0) e += SOLAR_LUX * sin(sunAlt * DEG) * 10.0.pow(-0.4 * extinction * airmass(sin(sunAlt * DEG)))
        if (moonDir != null && moonAlt > 0) e += SOLAR_LUX * moonShare * sin(moonAlt * DEG) * 10.0.pow(-0.4 * extinction * airmass(sin(moonAlt * DEG)))
        return e
    }

    /** The log-average of the sky's luminance (cd/m^2) over the eye's field around headingDeg (see [render]). */
    private fun fieldAverage(headingDeg: Double): Double {
        var logSum = 0.0
        var wSum = 0.0
        for (i in 0 until 7) {
            val alt = 1.0 + i * 9.5
            val w = cos(alt * DEG)
            for (j in -6..6) { logSum += w * ln(max(luminance(alt, headingDeg + j * 10.0), 1e-6)); wSum += w }
        }
        return exp(logSum / wSum)
    }

    /**
     * The sky as drawn: opaque ARGB per point of a grid; how bright the ground shows (0-1, 1: as its daylight imagery) and how
     * much of its colour (1: all; less as the eye turns to night vision).
     */
    class Image(val cols: Int, val rows: Int, val argb: IntArray, val adaptCdM2: Double, val ground: Float, val groundColour: Float)

    /**
     * The sky over a screen width x height (px) seen as the panorama sees it (pinhole: headingDeg at the centre column,
     * centreAltDeg at y = horizonFraction * height, hFovDeg across), sampled on a cols x rows grid to be stretched over it.
     * Points below the horizon get the sky as far above it (the terrain covers them, or the sea reflects it).
     */
    fun render(cols: Int, rows: Int, width: Int, height: Int, headingDeg: Double, centreAltDeg: Double, horizonFraction: Float, hFovDeg: Double): Image {
        val f = (width / 2.0) / tan(hFovDeg / 2 * DEG)
        val cy = horizonFraction * height + f * tan(centreAltDeg * DEG)
        val n = cols * rows
        val xyy = Array(n) { DoubleArray(3) }
        // the rows shared out among the device's cores
        IntStream.range(0, rows).parallel().forEach { r ->
            val y = (r + 0.5) * height / rows
            for (c in 0 until cols) {
                val x = (c + 0.5) * width / cols
                val daz = atan((x - width / 2.0) / f)
                val alt = atan((cy - y) * cos(daz) / f) / DEG
                xyy[r * cols + c] = xyY(alt, headingDeg + daz / DEG)
            }
        }
        // the eye adapts to what is around it standing there, not to the screen's crop of it: the sky over a wide field around
        // the heading (from the horizon to 60 degrees up, 60 degrees to each side), so a view zoomed in on the glow over the
        // Sun shows it as dazzling as it is, not as the mid grey of a view that is all glow
        val adapt = max(MIN_ADAPT_CDM2, fieldAverage(headingDeg))
        // and to where it looks: each point is seen adapted half to that field and half to its own surroundings (about
        // [LOCAL_DEG] around it), so a bright glow over the Sun doesn't darken the blue sky above it to grey
        val logA = ln(adapt)
        val local = DoubleArray(n) { ln(max(xyy[it][2], MIN_ADAPT_CDM2)) }
        val cellsPerDeg = f * DEG / (width.toDouble() / cols)
        blur(local, cols, rows, max(1, Math.round(LOCAL_DEG * cellsPerDeg).toInt()).coerceAtMost(cols),
            max(1, Math.round(LOCAL_DEG * cellsPerDeg * rows / cols * width / height).toInt()).coerceAtMost(rows))
        // how dark the scene is drawn at night: one factor for the whole view, from the field's adaptation (as Ward 1994),
        // so the bright twilight glow isn't drawn whiter than the sky around it; the local adaptation still drives the tone
        // curve and the Hunt effect
        val scale = nightScale(adapt)
        val argb = IntArray(n) {
            val a = max(MIN_ADAPT_CDM2, exp((1 - LOCAL_ADAPT) * logA + LOCAL_ADAPT * local[it]))
            display(xyy[it][0], xyy[it][1], xyy[it][2], a, scale)
        }
        // the ground as the eye sees it: adapted to the whole sky's light (not to the bright glow in view, as a camera would,
        // which leaves the land a silhouette all twilight): about as in daylight through civil twilight, then fading, and at
        // night dimmed with the sky by the same scale (1 by day)
        val white = groundIlluminance() / PI// a white surface's luminance
        val adaptGround = max(MIN_ADAPT_CDM2, white)
        val ground = (scale * toneOf(perceived(white), adaptGround) / toneOf(adaptGround, adaptGround)).coerceIn(MIN_GROUND, 1.0)
        return Image(cols, rows, argb, adapt, ground.toFloat(), photopic(white).toFloat())
    }

    companion object {
        private const val DEG = PI / 180
        /** how much of the eye's adaptation is to a point's surroundings rather than to the whole view */
        private const val LOCAL_ADAPT = 0.5
        /** the surroundings a point's local adaptation is to (degrees each way) */
        private const val LOCAL_DEG = 10.0

        /** A box blur of a cols x rows grid, rx and ry cells each way, twice (about a Gaussian); edges held. */
        private fun blur(v: DoubleArray, cols: Int, rows: Int, rx: Int, ry: Int) {
            val t = DoubleArray(v.size)
            repeat(2) {
                for (r in 0 until rows) for (c in 0 until cols) {
                    var s = 0.0
                    for (k in -rx..rx) s += v[r * cols + (c + k).coerceIn(0, cols - 1)]
                    t[r * cols + c] = s / (2 * rx + 1)
                }
                for (r in 0 until rows) for (c in 0 until cols) {
                    var s = 0.0
                    for (k in -ry..ry) s += t[(r + k).coerceIn(0, rows - 1) * cols + c]
                    v[r * cols + c] = s / (2 * ry + 1)
                }
            }
        }
        private const val RAYLEIGH_K = 0.1066
        private const val OZONE_K = 0.031
        private const val AOD_TO_MAG = 1.0857
        /** night vision's colour (xy), and the colour where there is no light at all */
        private const val NIGHT_X = 0.25
        private const val NIGHT_Y = 0.25
        /** Schaefer's (and Stellarium's) standard air, when the weather is unknown */
        const val DEFAULT_TEMPERATURE_C = 15.0
        const val DEFAULT_HUMIDITY = 40.0
        private const val NANOLAMBERT_CDM2 = 3.183e-6
        /** the Sun's illuminance above the air at its mean distance (lux) */
        private const val SOLAR_LUX = 1.275e5
        /** the night sky's own glow: about white (airglow's green line and the stars' yellow) */
        private const val GLOW_X = 0.31
        private const val GLOW_Y = 0.33
        /** the Sun's V magnitude, the Moon's mean distance (km) */
        private const val SUN_V = -26.74
        const val MEAN_MOON_KM = 384_400.0
        /** the Sun's altitude below which the Moon's light is worked out (above it, it is lost in the twilight's) */
        private const val MOON_FROM_SUN_ALT = -3.0
        /**
         * the lamps' colour temperature (K): between the 3000 K LED street lights New York and many cities use and the 4000 K
         * ones that are as common (and the last sodium lamps' warmer light)
         */
        private const val LAMP_K = 3_500.0
        /** the server's sky average of light pollution over its zenith value (its skyAverageFactor) */
        const val LP_SKY_AVERAGE = 2.25
        /**
         * The light pollution's rise toward the horizon (1 at the zenith; the longer path through the lit air near the
         * ground), shaped as the night glow's; scaled so that its mean over the sky is [LP_SKY_AVERAGE]
         * (the mean of 1 / sqrt(0.04 + 0.96 cos^2 z) over the hemisphere is asinh(sqrt(0.96) / 0.2) / sqrt(0.96)).
         */
        private val LP_RISE = (LP_SKY_AVERAGE - 1) / (kotlin.math.asinh(sqrt(0.96) / 0.2) / sqrt(0.96) - 1)
        internal fun lightPollutionShape(cosZ: Double) = 1 + LP_RISE * (1 / sqrt(0.04 + 0.96 * cosZ * cosZ) - 1)
        /**
         * The tone curve (Reinhard et al. 2002, as a camera exposes): a luminance KEY times the view's log-average shows as mid
         * grey, brighter ones roll off toward white.
         */
        private const val KEY = 0.5
        /**
         * the least adaptation (cd/m^2): below a natural night sky's, only a guard against dividing by nothing. Night's
         * darkness comes from [nightScale]; a floor of 0.1 held every view past about 8 degrees down as bright as nautical
         * twilight.
         */
        const val MIN_ADAPT_CDM2 = 1e-4
        /** the least the ground is shown (the old night table's 0.16), so the ridge stays readable at night */
        const val MIN_GROUND = 0.16

        private fun airmass(cosZ: Double) = 1 / (cosZ + 0.025 * exp(-11 * cosZ))

        private fun unit(altDeg: Double, azDeg: Double): DoubleArray {
            val a = altDeg * DEG
            val z = azDeg * DEG
            return doubleArrayOf(cos(a) * sin(z), cos(a) * cos(z), sin(a))
        }

        /** adds light of chromaticity x, y and luminance lum to XYZ c */
        private fun add(c: DoubleArray, x: Double, y: Double, lum: Double) {
            c[0] += x / y * lum; c[1] += lum; c[2] += (1 - x - y) / y * lum
        }

        /** The tone curve's level (0-1) of a luminance, the eye adapted to a view averaging adaptCdM2. */
        @JvmStatic
        fun toneOf(lumCdM2: Double, adaptCdM2: Double): Double {
            val l = KEY * max(0.0, lumCdM2) / adaptCdM2
            return l / (1 + l)
        }

        /**
         * How much dimmer a dark scene shows than the tone curve alone would draw it (1 from [NIGHT_FROM_CDM2] up). The tone
         * curve shows any view's average as mid grey, so a night sky lit by a city's glow (~0.1 cd/m^2) would look like the
         * twilight's; the eye adapted to it sees it as dark. Below it, the scene keeps its brightness relative to a twilit
         * one as G. Ward's visibility-matching scale has it (Graphics Gems IV, 1994: the display luminance that matches what
         * the eye can make out, for a screen adapted to [DISPLAY_ADAPT_CDM2]).
         */
        @JvmStatic
        fun nightScale(adaptCdM2: Double): Double =
            if (adaptCdM2 >= NIGHT_FROM_CDM2) 1.0 else ward(adaptCdM2) / ward(NIGHT_FROM_CDM2)

        /** Ward's scale times the adaptation: what the view's average shows as, in the screen's light */
        private fun ward(la: Double): Double = la * ((1.219 + DISPLAY_ADAPT_CDM2.pow(0.4)) / (1.219 + la.pow(0.4))).pow(2.5)
        /** the scene's average (cd/m^2) below which it is drawn dimmer: about where colour vision starts to fade */
        private const val NIGHT_FROM_CDM2 = 3.0
        /** a phone screen's mid level (cd/m^2): half of ~100 */
        private const val DISPLAY_ADAPT_CDM2 = 50.0

        /** The light as the eye feels it: below ~4 cd/m^2 the rods take over, and see less (Jensen et al. 2000). */
        @JvmStatic
        fun perceived(lum: Double): Double { val s = photopic(lum); return 0.4468 * (1 - s) * lum + s * lum }

        /** 1 above ~4 cd/m^2 (colour vision), 0 below 0.01 (night vision), smoothly between. */
        private fun photopic(lum: Double): Double = when {
            lum <= 0.01 -> 0.0
            lum > 3.981 -> 1.0
            else -> { val o = (log10(lum) + 2) / 2.6; o * o * (3 - 2 * o) }
        }

        /**
         * A colour as the eye sees it, as opaque sRGB: in dim light the rods take over and colours fade to night blue
         * (xy 0.25, 0.25) and the light looks dimmer (Jensen et al. 2000: full colour above ~4 cd/m^2, none below 0.01), then the
         * tone curve. scale: [nightScale] of the whole view's adaptation (by default of adaptCdM2 itself).
         */
        @JvmStatic
        fun display(x0: Double, y0: Double, lum: Double, adaptCdM2: Double, scale: Double = nightScale(adaptCdM2)): Int {
            val s = photopic(lum)
            val x = NIGHT_X + (x0 - NIGHT_X) * s
            val y = NIGHT_Y + (y0 - NIGHT_Y) * s
            // the scene's light as the eye feels it, scaled so that the view's average is KEY
            val l0 = KEY * perceived(lum) * scale / adaptCdM2
            // (no chromatic adaptation: the sky is both the light and what is looked at, and adapting to its colour, as
            // CIECAM02 does to the light on a white page, would turn the blue of dawn grey)
            // the tone curve applied to each cone's signal (iCAM06, Kuang, Johnson & Fairchild 2007), not to the luminance:
            // light far above the eye's adaptation saturates all three cones and looks whiter (the glow by the Sun white-gold,
            // not orange), while mid tones, as the blue sky, keep their colour. The cones' responses (Hunt-Pointer-Estevez)
            // are scaled so that the screen's white gives equal ones, so greys stay grey at every level.
            val lms = mul(HPE, doubleArrayOf(x / y * l0, l0, (1 - x - y) / y * l0))
            for (k in 0..2) { val v = max(0.0, lms[k] / HPE_D65[k]); lms[k] = v / (1 + v) * HPE_D65[k] }
            val xyz = mul(HPE_INV, lms)
            // and, as iCAM06 then does, the Hunt effect: colours look more colourful in brighter light (its chroma scale in
            // the IPT space, for the luminance the eye is adapted to)
            val ipt = toIpt(xyz)
            val c = sqrt(ipt[1] * ipt[1] + ipt[2] * ipt[2])
            if (c > 0) {
                val la = max(0.0, adaptCdM2)
                val k = 1 / (5 * la + 1)
                val k4 = k * k * k * k
                val fl = 0.2 * k4 * 5 * la + 0.1 * (1 - k4) * (1 - k4) * Math.cbrt(5 * la)
                val hunt = (fl + 1).pow(0.15) * (1.29 * c * c - 0.27 * c + 0.42) / (c * c - 0.31 * c + 0.42)
                ipt[1] *= hunt; ipt[2] *= hunt
            }
            val back = fromIpt(ipt)
            val X = back[0]; val Y = back[1]; val Z = back[2]
            var r = 3.2406 * X - 1.5372 * Y - 0.4986 * Z
            var g = -0.9689 * X + 1.8758 * Y + 0.0415 * Z
            var b = 0.0557 * X - 0.2040 * Y + 1.0570 * Z
            // a colour outside what the screen shows is brought in toward the grey of its own brightness (not clipped, which
            // would turn the warm glow over the Sun pure yellow)
            val m = min(r, min(g, b))
            if (m < 0 && Y > 0) {
                val k = Y / (Y - m)
                r = Y + (r - Y) * k; g = Y + (g - Y) * k; b = Y + (b - Y) * k
            }
            return (0xff shl 24) or (srgb(r) shl 16) or (srgb(g) shl 8) or srgb(b)
        }

        private fun mul(m: DoubleArray, v: DoubleArray) = DoubleArray(3) { m[it * 3] * v[0] + m[it * 3 + 1] * v[1] + m[it * 3 + 2] * v[2] }
        private val D65 = doubleArrayOf(0.95047, 1.0, 1.08883)
        private val HPE = doubleArrayOf(0.38971, 0.68898, -0.07868, -0.22981, 1.18340, 0.04641, 0.0, 0.0, 1.0)
        private val HPE_INV = doubleArrayOf(1.910197, -1.112124, 0.201908, 0.370950, 0.629054, -0.000008, 0.0, 0.0, 1.0)
        private val HPE_D65 = mul(HPE, D65)

        /** CIE XYZ (D65, white Y = 1) to IPT (Ebner & Fairchild 1998) and back. */
        private fun toIpt(xyz: DoubleArray): DoubleArray {
            val l = mul(IPT_LMS, xyz)
            for (k in 0..2) l[k] = if (l[k] >= 0) l[k].pow(0.43) else -(-l[k]).pow(0.43)
            return mul(IPT_FWD, l)
        }

        private fun fromIpt(ipt: DoubleArray): DoubleArray {
            val l = mul(IPT_BACK, ipt)
            for (k in 0..2) l[k] = if (l[k] >= 0) l[k].pow(1 / 0.43) else -(-l[k]).pow(1 / 0.43)
            return mul(IPT_LMS_INV, l)
        }

        private val IPT_LMS = doubleArrayOf(0.4002, 0.7075, -0.0807, -0.2280, 1.1500, 0.0612, 0.0, 0.0, 0.9184)
        private val IPT_LMS_INV = doubleArrayOf(1.8502, -1.1383, 0.2385, 0.3668, 0.6439, -0.0107, 0.0, 0.0, 1.0889)
        private val IPT_FWD = doubleArrayOf(0.4, 0.4, 0.2, 4.455, -4.851, 0.396, 0.8056, 0.3572, -1.1628)
        private val IPT_BACK = doubleArrayOf(1.0, 0.0976, 0.2052, 1.0, -0.1139, 0.1332, 1.0, 0.0326, -0.6769)

        private fun srgb(c: Double): Int {
            val l = c.coerceIn(0.0, 1.0)
            val v = if (l < 0.0031308) 12.92 * l else 1.055 * l.pow(1 / 2.4) - 0.055
            return Math.round(v * 255).toInt().coerceIn(0, 255)
        }
    }
}
