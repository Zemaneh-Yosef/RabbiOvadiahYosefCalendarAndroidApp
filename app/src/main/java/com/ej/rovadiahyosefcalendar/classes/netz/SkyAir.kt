package com.ej.rovadiahyosefcalendar.classes.netz

import com.ej.rovadiahyosefcalendar.classes.royzmanim.AtmosphereSpec
import com.ej.rovadiahyosefcalendar.classes.royzmanim.PathAir
import com.ej.rovadiahyosefcalendar.classes.royzmanim.SurfaceAir
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * The air the sunrise is seen through, as far as the drawn sky ([PhysicalSky]) and the distance haze care: how much haze there
 * is (aerosol optical depth at 550 nm, the haze data's value at the sunrise), how damp the air near the ground is (relative
 * humidity, %) and how warm (C; with the humidity, how much water vapour the light crosses). Any may be missing; missing means
 * typical air ([TYPICAL]: the panorama's former fixed haze, and Schaefer's standard 15 C and 40%).
 *
 * The air's temperature itself hardly changes the sky's colour. What does is what the air carries: little haze (often cold, dry
 * air after a front) gives a deeper blue high up and a cleaner, more coloured twilight, and lets the far hills stand out; much
 * haze (dust, smoke, pollution held down under an inversion) washes the sky toward white, greys and browns the band at the
 * horizon, mutes the twilight's colours and hides the far hills. Damp air turns that haze white (the particles take up water and
 * scatter all colours alike); in dry air haze is mostly dust and smoke, which are yellow-brown.
 *
 * What the haze is made of and how high it reaches change the sky too: dust (coarse, and absorbing blue: a yellowish sky and
 * a whitish, broad glow around the Sun), sea salt (coarse and bright), smoke and city haze (fine: a bluer haze that reddens
 * the low Sun more); haze held in a shallow layer leaves the sky above it clearer than the same haze stirred high. These come
 * from the weather model's air-quality forecast (CAMS: dust, sea salt and the fine share PM2.5 / PM10 near the ground) and its
 * boundary layer ([SkyAirClient]); the ozone layer, which makes the blue hour, from its climatology ([ozoneClimatologyDu]).
 *
 * The values are rounded (see [of]) so that a view keyed by them stays the same while the data barely change.
 *
 * hazeDepthM: how high the haze is mixed (m). fineShare: PM2.5 / PM10 (0-1). dustShare, seaSaltShare: their shares of PM10
 * (0-1). ozoneDu: the total ozone (Dobson units).
 */
data class SkyAir(
    val aod: Double? = null,
    val relativeHumidity: Double? = null,
    val temperatureC: Double? = null,
    val hazeDepthM: Double? = null,
    val fineShare: Double? = null,
    val dustShare: Double? = null,
    val seaSaltShare: Double? = null,
    val ozoneDu: Double? = null,
) {
    /** The haze's scale height (m): half the depth it is mixed to (an even layer's middle); 1.2 km when unknown. */
    val hazeScaleHeightM: Double
        get() = hazeDepthM?.let { (it / 2).coerceIn(MIN_HAZE_HEIGHT_M, MAX_HAZE_HEIGHT_M) } ?: TYPICAL_HAZE_HEIGHT_M

    /**
     * The haze's Angstrom exponent (how much more it dims blue than red): ~0.3 for coarse dust and sea salt, ~2 for fine
     * smoke and city haze, from the fine share; 1.3 (continental) when unknown.
     */
    val angstrom: Double get() = fineShare?.let { (0.2 + 1.8 * it).coerceIn(0.1, 2.2) } ?: TYPICAL_ANGSTROM

    /** How much the haze scatters forward (Henyey-Greenstein g at 550 nm): coarse particles more (0.8), fine less (0.7). */
    val asymmetry: Double get() = fineShare?.let { (0.80 - 0.10 * it).coerceIn(0.6, 0.85) } ?: TYPICAL_ASYMMETRY

    /**
     * The share of light the haze scatters rather than absorbs (single-scattering albedo) at 440 and 670 nm: dust absorbs
     * blue (0.92 / 0.97, AERONET's Saharan dust), sea salt hardly anything (0.98), the rest as continental haze (0.91 / 0.89).
     */
    val albedoBlue: Double get() = mixAlbedo(0.92, 0.98, CONTINENTAL_ALBEDO_BLUE)
    val albedoRed: Double get() = mixAlbedo(0.97, 0.98, CONTINENTAL_ALBEDO_RED)

    private fun mixAlbedo(dust: Double, salt: Double, rest: Double): Double {
        if (dustShare == null && seaSaltShare == null) return TYPICAL_ALBEDO
        val d = (dustShare ?: 0.0).coerceIn(0.0, 1.0)
        val s = (seaSaltShare ?: 0.0).coerceIn(0.0, 1.0 - d)
        return d * dust + s * salt + (1 - d - s) * rest
    }

    /** The total ozone (Dobson units); 300 when unknown. */
    val ozone: Double get() = ozoneDu ?: TYPICAL_OZONE_DU

    /**
     * How hazy, from -1 (very clean, a quarter of the typical haze or less) through 0 (typical) to 1 (four times the typical
     * haze or more), on a log scale: the eye judges haze by ratios, and the optical depth spans 0.02 to 2 and more.
     */
    val haziness: Double
        get() = aod?.let { (ln(it.coerceAtLeast(1e-3) / AOD_TYPICAL) / ln(4.0)).coerceIn(-1.0, 1.0) } ?: 0.0

    /** How damp, 0 (dry, 40% and below) to 1 (90% and above); 0.5 when unknown, between the dusty and the white haze. */
    val wetness: Double
        get() = relativeHumidity?.let { ((it - 40) / 50).coerceIn(0.0, 1.0) } ?: 0.5

    /**
     * The extinction of light near the ground (per km): the haze's (its optical depth spread over a layer [AEROSOL_LAYER_KM]
     * thick, where most of it is; deeper or shallower with the haze's height) plus the clear air's own (Rayleigh, 0.0116 / km at
     * 550 nm). Visibility is 3.912 / this (Koschmieder): ~35 km for the typical haze, ~120 km in very clean air, ~6 km in thick
     * haze.
     */
    val extinctionPerKm: Double
        get() = (aod ?: AOD_TYPICAL) / (AEROSOL_LAYER_KM * hazeScaleHeightM / TYPICAL_HAZE_HEIGHT_M) + RAYLEIGH_PER_KM

    /** Visibility (km), for display or checks. */
    val visibilityKm: Double get() = 3.912 / extinctionPerKm

    /**
     * Distance (m) at which the haze over the terrain reaches 63% of [hazeMax]: the typical [TYPICAL_HAZE_SCALE_M] (the panorama's
     * former fixed value) scaled by the typical extinction over this air's, so it follows the visibility.
     */
    val hazeScaleM: Double
        get() = (TYPICAL_HAZE_SCALE_M * TYPICAL.extinctionPerKm / extinctionPerKm).coerceIn(MIN_HAZE_SCALE_M, MAX_HAZE_SCALE_M)

    /** The most the haze covers the farthest terrain: 0.75 typical, 0.6 in very clean air, 0.9 in thick haze. */
    val hazeMax: Double get() = TYPICAL_HAZE_MAX + 0.15 * haziness

    /**
     * The colour of the haze over the terrain (opaque ARGB): typical blue-grey; in clean air bluer (what little light the air
     * scatters is the sky's blue); in haze whiter when damp, browner when dry.
     */
    val hazeColour: Int
        get() {
            val t = haziness
            return if (t <= 0) SkyColors.mix(TYPICAL_HAZE_COLOUR, CLEAN_HAZE_COLOUR, (-t).toFloat())
            else SkyColors.mix(TYPICAL_HAZE_COLOUR, SkyColors.mix(DRY_HAZE_COLOUR, WET_HAZE_COLOUR, wetness.toFloat()), t.toFloat())
        }

    companion object {
        /** A typical optical depth at 550 nm (the world's average over land is ~0.15): the fixed colour table's air. */
        const val AOD_TYPICAL = 0.15
        /** The aerosol's layer depth (km): most haze lies in the lowest 1-2 km. */
        const val AEROSOL_LAYER_KM = 1.5
        const val RAYLEIGH_PER_KM = 0.0116
        const val TYPICAL_HAZE_SCALE_M = 45_000.0
        const val TYPICAL_HAZE_MAX = 0.75
        const val MIN_HAZE_SCALE_M = 6_000.0
        const val MAX_HAZE_SCALE_M = 200_000.0
        const val TYPICAL_HAZE_COLOUR = 0xffc4ccd6.toInt()
        const val CLEAN_HAZE_COLOUR = 0xffa8bcda.toInt()
        const val DRY_HAZE_COLOUR = 0xffcfc3aa.toInt()
        const val WET_HAZE_COLOUR = 0xffd8dadd.toInt()
        const val TYPICAL_HAZE_HEIGHT_M = 1_200.0
        const val MIN_HAZE_HEIGHT_M = 300.0
        const val MAX_HAZE_HEIGHT_M = 3_000.0
        const val TYPICAL_ANGSTROM = 1.3
        const val TYPICAL_ASYMMETRY = 0.76
        const val TYPICAL_ALBEDO = 0.9
        const val CONTINENTAL_ALBEDO_BLUE = 0.91
        const val CONTINENTAL_ALBEDO_RED = 0.89
        const val TYPICAL_OZONE_DU = 300.0

        /** The typical air: the fixed table and haze, unchanged. */
        @JvmField val TYPICAL = SkyAir()

        /**
         * The air from the haze at the sunrise (aod, null if unknown) and the weather there (spec, null if unknown): humidity
         * from the near-ground air (the lowest level of the first profile along the path), or from its temperature and dew point.
         * Rounded: aod to steps of ~5%, humidity to 5%, temperature to 1 C.
         */
        @JvmStatic
        @JvmOverloads
        fun of(aod: Double?, spec: AtmosphereSpec?, haze: SkyAirClient.Haze? = null, ozoneDu: Double? = null): SkyAir {
            val a = aod?.takeIf { it.isFinite() && it >= 0 }?.let { roundLog(it) }
            val rh = humidityOf(spec)?.takeIf { it.isFinite() }?.let { (it.coerceIn(0.0, 100.0) / 5).roundToInt() * 5.0 }
            val t = temperatureOf(spec)?.takeIf { it.isFinite() && it > -90 && it < 60 }?.roundToInt()?.toDouble()
            fun share(x: Double?) = x?.takeIf { it.isFinite() }?.let { (it.coerceIn(0.0, 1.0) * 20).roundToInt() / 20.0 }
            return SkyAir(a, rh, t,
                hazeDepthM = haze?.depthM?.takeIf { it.isFinite() && it > 0 }?.let { (it / 100).roundToInt() * 100.0 },
                fineShare = share(haze?.fineShare), dustShare = share(haze?.dustShare), seaSaltShare = share(haze?.seaSaltShare),
                ozoneDu = ozoneDu?.takeIf { it.isFinite() && it > 50 }?.let { (it / 5).roundToInt() * 5.0 })
        }

        /**
         * The total ozone (Dobson units) at a place and day of the year, from its climatology (T. K. van Heuklon, "Estimating
         * atmospheric ozone for solar radiation models", Solar Energy 22, 1979): ~235 at the equator, more toward the poles,
         * most in spring, with the planetary waves' pattern in longitude. Within ~10% of the measured monthly means.
         */
        @JvmStatic
        fun ozoneClimatologyDu(latDeg: Double, lonDeg: Double, dayOfYear: Int): Double {
            val north = latDeg >= 0
            val a = if (north) 150.0 else 100.0
            val beta = if (north) 1.28 else 1.5
            val c = if (north) 40.0 else 30.0
            val f = if (north) -30.0 else 152.625
            val h = if (north) 3.0 else 2.0
            val i = if (north) 20.0 else -75.0
            fun sinD(x: Double) = kotlin.math.sin(Math.toRadians(x))
            val s = sinD(beta * latDeg)
            return 235 + (a + c * sinD(0.9865 * (dayOfYear + f)) + 20 * sinD(h * (lonDeg + i))) * s * s
        }

        /** The air's temperature (C) near the ground. */
        @JvmStatic
        fun temperatureOf(spec: AtmosphereSpec?): Double? = when (spec) {
            is SurfaceAir -> spec.temperatureC
            is PathAir -> spec.path.firstOrNull()?.levels?.minByOrNull { it.h }?.t
            null -> null
        }

        /** Relative humidity (%) near the ground, from the given value or from temperature and dew point (Magnus). */
        @JvmStatic
        fun humidityOf(spec: AtmosphereSpec?): Double? = when (spec) {
            is SurfaceAir -> spec.relativeHumidity ?: spec.dewPointC?.let { magnusRh(spec.temperatureC, it) }
            is PathAir -> spec.path.firstOrNull()?.levels?.minByOrNull { it.h }?.let { l -> l.rh ?: l.td?.let { magnusRh(l.t, it) } }
            null -> null
        }

        private fun magnusRh(tC: Double, tdC: Double): Double =
            100 * exp(17.625 * tdC / (243.04 + tdC)) / exp(17.625 * tC / (243.04 + tC))

        /** To the nearest step of a 5% ratio (and 0.01 at the least): stable keys, and below what the eye can tell apart. */
        private fun roundLog(x: Double): Double {
            if (x < 0.01) return 0.01
            val step = ln(1.05)
            return (exp((ln(x) / step).roundToInt() * step) * 1000).roundToInt() / 1000.0
        }
    }
}
