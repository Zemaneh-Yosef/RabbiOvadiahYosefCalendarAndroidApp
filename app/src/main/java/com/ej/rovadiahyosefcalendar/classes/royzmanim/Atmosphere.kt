package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.kosherjava.zmanim.util.GeoLocation
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * The refraction physics of the website's royzmanim-spa-corrections.js: Sweer's horizon (no data), the ray tracer through
 * van der Werf's modified US1976 atmosphere (one temperature), and the path atmosphere (weather-model profiles along the
 * Sun's azimuth). See ROYSPACalculator for what each changes, and the website file's header for the sources.
 */

/** Sunrise or sunset: the air is asked for separately for each. */
enum class SolarEvent { SUNRISE, SUNSET;
    val isRising get() = this == SUNRISE
}

/** The air for a sunrise / sunset: one temperature ([SurfaceAir]) or weather-model profiles along the path ([PathAir]). */
sealed interface AtmosphereSpec { val key: String? }

/**
 * Air at heightM metres above sea level (default: the observer's height); pressureMb defaults to the standard pressure
 * for that height. dewPointC / relativeHumidity (%): the air's moisture, used only with humidity on.
 * source: where it came from ("forecast" or "normals"), for display only.
 */
data class SurfaceAir(
    val temperatureC: Double,
    val pressureMb: Double? = null,
    val heightM: Double? = null,
    val dewPointC: Double? = null,
    val relativeHumidity: Double? = null,
    val source: String? = null,
    override val key: String? = null,
) : AtmosphereSpec

/** A level of a weather-model column: h (m above sea level), t (C), p (hPa), td dew point (C) / rh (%) when known. */
data class ProfileLevel(val h: Double, val t: Double, val p: Double, val td: Double? = null, val rh: Double? = null)

/** A weather-model column at distanceKm along the Sun's azimuth; water: over water, with its surface temperature skinC. */
data class PathProfile(val distanceKm: Double, val water: Boolean = false, val skinC: Double? = null, val levels: List<ProfileLevel>)

/**
 * Air that varies along the path. The built medium and the guardrail check are kept on the object, as the website keys
 * them by the profile array's identity.
 */
class PathAir(val path: List<PathProfile>, override val key: String? = null, val source: String? = null) : AtmosphereSpec {
    private val id = NEXT_ID.incrementAndGet()
    internal val identityKey get() = key ?: "path#$id"
    private var problemChecked = false
    private var problem: String? = null
    /**
     * The built media, weakly referenced: each holds a megabyte or more of tables (with its siblings' copies for the other
     * cores), and the calculators of older data (kept by RefractionSupport.calculatorFor) keep their PathAirs alive. Only the
     * last [RECENT_MEDIA] built or used are held (in [recent]); the rest go at the next GC and are built again if needed. Soft
     * references, as before, let them fill the heap to its limit (~500 MB) before the GC let any go.
     */
    internal val media = HashMap<String, java.lang.ref.WeakReference<Medium>>()

    @Synchronized
    internal fun checkedProblem(): String? {
        if (!problemChecked) {
            problem = AtmosphereGuard.checkPath(path)
            problemChecked = true
        }
        return problem
    }

    internal companion object {
        private val NEXT_ID = AtomicInteger()
        /** Two threads trace (the visible sunrise's and the background's), one day's air each at a time; a few more for going back and forth. */
        private const val RECENT_MEDIA = 6
        private val recent = ROYSPACalculator.lru<Medium, Unit>(RECENT_MEDIA)
        internal fun touch(m: Medium) = synchronized(recent) { recent[m] = Unit }
        internal fun releaseRecent() = synchronized(recent) { recent.clear() }
    }
}

/** The actual air at sunrise / sunset for a date; null = no data for that event (the next provider or the default model). */
fun interface AtmosphereProvider {
    fun airFor(date: LocalDate, event: SolarEvent, geo: GeoLocation): AtmosphereSpec?
    /**
     * The place's average air (its monthly averages), which stands in for a forecast that gives no visible sunrise; null: none, and
     * standard air does.
     */
    val monthly: AtmosphereProvider? get() = null
    /**
     * The air a date's visible sunrise (sunset) over a horizon set is seen through, along the path from the vantage point it is seen
     * from that day, which can be kilometres from the person; null: none of its own, and it has the place's ([airFor]).
     */
    fun visibleAir(date: LocalDate, event: SolarEvent): AtmosphereSpec? = null
}

/**
 * A place's air with the visible sunrise's and sunset's own beside it (netz-air.js withNetzAir): [tables] by "YYYY-MM-DD|netz" and
 * "YYYY-MM-DD|shkiya"; the first that has the date is used.
 */
class VisibleAirProvider private constructor(private val place: AtmosphereProvider, private val tables: List<Map<String, AtmosphereSpec>>) : AtmosphereProvider {
    override val monthly get() = place.monthly
    override fun airFor(date: LocalDate, event: SolarEvent, geo: GeoLocation) = place.airFor(date, event, geo)
    override fun visibleAir(date: LocalDate, event: SolarEvent): AtmosphereSpec? {
        val key = key(date, event)
        return tables.firstNotNullOfOrNull { it[key] }
    }

    companion object {
        /** The name of an event's own air in the tables. */
        fun name(event: SolarEvent) = if (event.isRising) "netz" else "shkiya"
        fun key(date: LocalDate, event: SolarEvent) = "$date|${name(event)}"
        /** [place] itself when there are no tables. */
        fun with(place: AtmosphereProvider, tables: List<Map<String, AtmosphereSpec>>): AtmosphereProvider = if (tables.isEmpty()) place else VisibleAirProvider(place, tables)
    }
}

/** A provider built from monthly normals (chainProviders checks the other sources' air against it). */
interface ClimatologyProvider : AtmosphereProvider

/** What identifies a provider's answer in the result cache: equal keys must mean equal air. */
internal fun airKey(spec: AtmosphereSpec?): String = when (spec) {
    null -> "std"
    is PathAir -> spec.identityKey
    is SurfaceAir -> spec.key ?: spec.copy(source = null).toString()
}

/**
 * The surface rays come down to near the eye, where it differs from floorM: within [m] metres (ground distance) of the eye rays
 * come down no lower than [floorM], and the call's floorM holds only from there out. The server's floorM (DemHorizonPoint.floorM)
 * describes the terrain from its min_km out only, and from a hill that can all be higher than the eye; from the eye it would
 * put every ray underground.
 */
class NearFloor(val m: Double, val floorM: Double)

/** A ray took more than [Refraction.RAY_MOST_STEPS]. That says nothing about where it leads, unlike NaN: it leads nowhere. */
class RayWorkException(mostSteps: Int) : RuntimeException("a ray took more than $mostSteps steps")

/**
 * N - 1 and dN/dz at height z, written to out[0] and out[1]. A fun interface rather than a Kotlin function type, which on the
 * JVM boxes every Double argument: this is called in the ray tracer's inner loop.
 */
internal fun interface ColumnFn { operator fun invoke(z: Double, out: DoubleArray) }

/** The common interface over the 1D (spherically symmetric) atmosphere and the path atmosphere. */
interface Medium {
    val key: String
    fun nm1(h: Double): Double
    fun dndh(h: Double): Double
    /** Total refraction (degrees) of the ray leaving ho at apparent altitude aDeg; NaN if it meets the surface. */
    fun refraction(ho: Double, aDeg: Double, R: Double, floorM: Double = 0.0, near: NearFloor? = null): Double
    /** [refraction], traced to BOUND_RAY_TOLERANCE in path media. */
    fun boundRefraction(ho: Double, aDeg: Double, R: Double, floorM: Double): Double = refraction(ho, aDeg, R, floorM)
    /** Apparent altitude (degrees, <= 0) of the lowest direction the Sun can be seen in. */
    fun seaHorizon(ho: Double, R: Double, floorM: Double = 0.0, near: NearFloor? = null): Double
    /** Path media only: the ray's height at ground distance distM (see terrainElevation); null for 1D air. */
    fun heightAt(ho: Double, aDeg: Double, R: Double, distM: Double, floorM: Double = 0.0, near: NearFloor? = null): Double? = null
    fun maxCurvature(zLo: Double, zHi: Double): Double? = null
    /** Path media only: [maxCurvature] over all the land's heights up to COL_Z1; null for 1D air. */
    fun sharpest(): Double? = null
    /**
     * The least a ray between those heights bends towards the Earth (1/m), negative where it can bend away (air cooling faster
     * than about 34 K/km). steepest: the sine of the steepest ray asked about, for air that also changes along the ground.
     */
    fun minCurvature(zLo: Double, zHi: Double, steepest: Double): Double
    /**
     * How far the true altitude a ray leads to can fall as the ray is aimed higher, as a part of the angle it is aimed below the
     * level (0: it only climbs), over a surface at zLo.
     */
    fun thresholdDip(zLo: Double, ho: Double, R: Double): Double = 0.0
    /**
     * Path media only: how far the true altitude can fall as a ray from ho is raised from one apparent altitude to another, both
     * below level (deg), over a surface at zLo; scale: what the refraction is multiplied by. Null: not bounded.
     */
    fun fallBelow(zLo: Double, ho: Double, R: Double, scale: Double): ((Double, Double) -> Double)? = null
    fun trapLimit(ho: Double, aDeg: Double, R: Double): Double? = null
    val hasHeightAt: Boolean get() = false
    /**
     * A medium that gives exactly this one's answers and can be used on another thread at the same time (its own scratch
     * space and tables), so the work can be shared out among the cores; [i] 0 is this medium itself, and each [i] is made once
     * and kept. Null: none (the work stays on one thread).
     */
    fun sibling(i: Int): Medium? = null
}

object Refraction {
    const val DEG = PI / 180

    // ------------------------------------------------------------------------------------------------
    // Sweer (1938), "The Path of a Ray of Light Tangent to the Surface of the Earth", J. Opt. Soc. Am. 28:327.
    // Used for the default (no provider) path.
    // ------------------------------------------------------------------------------------------------
    private const val SWEER_A = 0.000277
    private const val ISA_T0 = 288.15
    private const val ISA_LAPSE = 0.0065
    private const val ISA_EXP = 4.2559
    private val ISA_RHO11 = (216.65 / ISA_T0).pow(ISA_EXP)
    private const val ISA_H11 = 11000.0
    private const val ISA_SCALE_H = 6341.6
    private const val SWEER_TOP_M = 45000.0

    private fun isaDensityRatio(h: Double) =
        if (h <= ISA_H11) (1 - ISA_LAPSE * h / ISA_T0).pow(ISA_EXP) else ISA_RHO11 * exp(-(h - ISA_H11) / ISA_SCALE_H)

    private fun isaDensityGradient(h: Double) =
        if (h <= ISA_H11) ISA_EXP * ISA_LAPSE / ISA_T0 * (1 - ISA_LAPSE * h / ISA_T0).pow(ISA_EXP - 1) else isaDensityRatio(h) / ISA_SCALE_H

    private fun sweerDip(s: Double, g: Double, R: Double): Double {
        val rho0 = isaDensityRatio(g)
        val rho = isaDensityRatio(g + s)
        val mu = 1 + SWEER_A * rho
        val oneMinusX = (s * mu - R * SWEER_A * (rho0 - rho)) / ((R + s) * mu)
        return 2 * asin(sqrt(max(oneMinusX, 0.0) / 2))
    }

    private fun sweerDelta(s: Double, g: Double, R: Double, steps: Int = 400): Double {
        if (s <= 0) return 0.0
        val ds = sqrt(s) / steps
        var sum = 0.0
        for (i in 0 until steps) {
            val u = (i + 0.5) * ds
            val z = u * u
            val mu = 1 + SWEER_A * isaDensityRatio(g + z)
            sum += (SWEER_A * isaDensityGradient(g + z) / mu) / tan(sweerDip(z, g, R)) * 2 * u * ds
        }
        return sum
    }

    /** dip (degrees) and refractionRatio = (delta_inf + delta(h)) / delta_inf for an observer heightM above the surface. */
    @JvmStatic
    fun sweerHorizon(heightM: Double, groundElevM: Double, R: Double): DoubleArray {
        val h = max(0.0, heightM)
        if (h == 0.0) return doubleArrayOf(0.0, 1.0)
        val dInf = sweerDelta(SWEER_TOP_M, groundElevM, R, 800)
        return doubleArrayOf(sweerDip(h, groundElevM, R) * 180 / PI, (dInf + sweerDelta(h, groundElevM, R)) / dInf)
    }

    // ------------------------------------------------------------------------------------------------
    // General ray tracer (ChaiTables / van der Werf physics, without their curve fits)
    // ------------------------------------------------------------------------------------------------
    internal const val G0 = 9.80665
    const val R_DRY = 287.053
    private val P_EXP = G0 / (R_DRY * ISA_LAPSE)
    private const val RAY_TOP_M = 90000.0
    private const val WAVELENGTH_UM = 0.574
    private const val SIGMA2 = 1 / (WAVELENGTH_UM * WAVELENGTH_UM)
    /** n - 1 = REFR_K (P - VAPOUR_BETA e) / T: Ciddor's dry air */
    val REFR_K = 1e-8 * (5792105 / (238.0185 - SIGMA2) + 167917 / (57.362 - SIGMA2)) * 288.15 / 1013.25
    private val REFR_KW = 1.022e-8 * (295.235 + 2.6422 * SIGMA2 - 0.03238 * SIGMA2 * SIGMA2 + 0.004028 * SIGMA2 * SIGMA2 * SIGMA2) * 293.15 / 13.33
    val VAPOUR_BETA = 1 - REFR_KW / REFR_K
    private const val VAPOUR_LIGHT = 1 - 18.016 / 28.964
    const val VAPOUR_SCALE_M = 2000.0
    internal const val GEOPOTENTIAL_R = 6356766.0
    private val US76_UPPER = arrayOf(
        doubleArrayOf(20000.0, 216.65), doubleArrayOf(32000.0, 228.65), doubleArrayOf(47000.0, 270.65),
        doubleArrayOf(51000.0, 270.65), doubleArrayOf(71000.0, 214.65), doubleArrayOf(84852.0, 186.946)
    )
    private const val US76_TROPOPAUSE_K = 216.65

    /** Surface gravity (m/s^2) at a geodetic latitude, as REF2023. */
    @JvmStatic
    fun gravityAtLatitude(latitudeDeg: Double): Double {
        val s = sin(latitudeDeg * DEG)
        val s2 = sin(2 * latitudeDeg * DEG)
        return 9.780356 * (1 + 0.0052885 * s * s - 0.0000059 * s2 * s2)
    }

    /** Saturation vapour pressure over water (mb) at a temperature (C), Bolton (1980). */
    @JvmStatic
    fun saturationVapourMb(tC: Double) = 6.112 * exp(17.67 * tC / (tC + 243.5))

    /** Vapour pressure (mb) from a dew point or a relative humidity; NaN if neither. Never above saturation. */
    @JvmStatic
    fun vapourPressureMb(tC: Double, dewPointC: Double?, rhPercent: Double?): Double {
        val es = saturationVapourMb(tC)
        if (dewPointC != null && dewPointC.isFinite()) return min(saturationVapourMb(dewPointC), es)
        if (rhPercent != null && rhPercent.isFinite()) return min(max(rhPercent, 0.0), 100.0) / 100 * es
        return Double.NaN
    }

    /** Standard-atmosphere pressure (mb) at a height. */
    @JvmStatic
    fun standardPressure(heightM: Double) = 1013.25 * (1 - ISA_LAPSE * heightM / ISA_T0).pow(P_EXP)

    /** A spherically symmetric atmosphere: [both] writes N = n - 1 and dN/dh at height h. [kinks]: the heights (m) where its temperature's slope changes. */
    class Atmosphere internal constructor(val T0: Double, val P0: Double, val key: String, internal val kinks: DoubleArray, private val bothFn: ColumnFn) {
        fun both(h: Double, out: DoubleArray) = bothFn(h, out)
        fun nm1(h: Double): Double { val o = DoubleArray(2); bothFn(h, o); return o[0] }
        fun dndh(h: Double): Double { val o = DoubleArray(2); bothFn(h, o); return o[1] }
    }

    /**
     * The refractivity profile for a surface temperature / pressure at heightM: standard lapse up to the US1976
     * tropopause temperature, the US1976 layers above, geopotential heights, Ciddor refractivity; vapourMb > 0 adds water
     * vapour falling off with a 2 km scale height (capped at saturation); latitudeDeg sets the surface gravity.
     */
    @JvmStatic
    @JvmOverloads
    fun createAtmosphere(temperatureC: Double, pressureMb: Double, heightM: Double, vapourMb: Double = 0.0, latitudeDeg: Double = Double.NaN): Atmosphere {
        val g = if (latitudeDeg.isFinite()) gravityAtLatitude(latitudeDeg) else G0
        val gR = g / R_DRY
        fun geo(h: Double) = GEOPOTENTIAL_R * h / (GEOPOTENTIAL_R + h)
        val Ts = temperatureC + 273.15
        val za = geo(heightM)
        val T0 = Ts + ISA_LAPSE * za
        fun upperAt(z: Double): Double {
            if (z <= US76_UPPER[0][0]) return US76_UPPER[0][1]
            for (i in 1 until US76_UPPER.size) {
                val z0 = US76_UPPER[i - 1][0]; val t0 = US76_UPPER[i - 1][1]
                val z1 = US76_UPPER[i][0]; val t1 = US76_UPPER[i][1]
                if (z <= z1) return t0 + (t1 - t0) * (z - z0) / (z1 - z0)
            }
            return US76_UPPER[US76_UPPER.size - 1][1]
        }
        val d = max(0.0, upperAt(za) - Ts)
        var ztp = (T0 - US76_TROPOPAUSE_K + d) / ISA_LAPSE
        run {
            var i = 0
            while (i < US76_UPPER.size && ztp > US76_UPPER[i][0]) {
                val zb = US76_UPPER[i][0]; val tb = US76_UPPER[i][1]
                val next = US76_UPPER.getOrNull(i + 1)
                val s = if (next != null) (next[1] - tb) / (next[0] - zb) else 0.0
                ztp = (T0 - tb + d + s * zb) / (ISA_LAPSE + s)
                if (next == null || ztp <= next[0]) break
                i++
            }
        }
        val lnP0 = ln(pressureMb)
        val lnPtp = lnP0 + g / (R_DRY * ISA_LAPSE) * ln((T0 - ISA_LAPSE * ztp) / Ts)
        // layers above the tropopause: base height, base T, lapse dT/dz, ln P at the base
        val nodes = ArrayList<DoubleArray>()
        nodes.add(doubleArrayOf(ztp, T0 - ISA_LAPSE * ztp))
        for (n in US76_UPPER) if (n[0] > ztp) nodes.add(doubleArrayOf(n[0], n[1] - d))
        val lz = DoubleArray(nodes.size); val lT = DoubleArray(nodes.size); val ls = DoubleArray(nodes.size); val llnP = DoubleArray(nodes.size)
        run {
            var lnP = lnPtp
            for (i in nodes.indices) {
                val z = nodes[i][0]; val T = nodes[i][1]
                val next = nodes.getOrNull(i + 1)
                val s = if (next != null) (next[1] - T) / (next[0] - z) else 0.0
                lz[i] = z; lT[i] = T; ls[i] = s; llnP[i] = lnP
                if (next != null) lnP += if (s == 0.0) -gR * (next[0] - z) / T else -gR / s * ln(next[1] / T)
            }
        }
        /** T, ln P (dry hydrostatics), dT/dz, d(ln P)/dz at geopotential height z */
        fun stateZ(z: Double, o: DoubleArray) {
            if (z <= ztp) {
                val T = T0 - ISA_LAPSE * z
                o[0] = T; o[1] = lnP0 + g / (R_DRY * ISA_LAPSE) * ln(T / Ts); o[2] = -ISA_LAPSE; o[3] = -gR / T
                return
            }
            var i = lz.size - 1
            while (lz[i] > z) i--
            val T = lT[i] + ls[i] * (z - lz[i])
            o[0] = T
            o[1] = if (ls[i] == 0.0) llnP[i] - gR * (z - lz[i]) / lT[i] else llnP[i] - gR / ls[i] * ln(T / lT[i])
            o[2] = ls[i]; o[3] = -gR / T
        }
        val s0 = DoubleArray(4)
        stateZ(0.0, s0)
        val P0 = exp(s0[1])
        val kinks = DoubleArray(lz.size) { GEOPOTENTIAL_R * lz[it] / (GEOPOTENTIAL_R - lz[it]) }
        val baseKey = String.format(java.util.Locale.ROOT, "%.4f|%.4f|g%.5f", T0, P0, g)
        if (!(vapourMb > 0)) {
            return Atmosphere(T0, P0, baseKey, kinks) { h, out ->
                val st = DoubleArray(4)
                val k = GEOPOTENTIAL_R / (GEOPOTENTIAL_R + h)
                stateZ(GEOPOTENTIAL_R * h / (GEOPOTENTIAL_R + h), st)
                val N = REFR_K * exp(st[1]) / st[0]
                out[0] = N; out[1] = N * (st[3] - st[2] / st[0]) * k * k
            }
        }
        /** e, de/dh at height h (dT/dh given), capped at saturation */
        fun vapour(h: Double, T: Double, dTdh: Double, o: DoubleArray) {
            val e = vapourMb * exp(-(h - heightM) / VAPOUR_SCALE_M)
            val tC = T - 273.15
            val es = saturationVapourMb(tC)
            if (es < e) { o[0] = es; o[1] = es * 17.67 * 243.5 / ((tC + 243.5) * (tC + 243.5)) * dTdh } else { o[0] = e; o[1] = -e / VAPOUR_SCALE_M }
        }
        fun light(h: Double): Double {
            val k = GEOPOTENTIAL_R / (GEOPOTENTIAL_R + h)
            val st = DoubleArray(4); stateZ(geo(h), st)
            val v = DoubleArray(2); vapour(h, st[0], st[2] * k * k, v)
            return gR / st[0] * VAPOUR_LIGHT * v[0] / exp(st[1]) * k * k
        }
        val vlStep = 20.0
        val vlLo = min(heightM, 0.0) - 1000
        val vlN = ceil((30000 - vlLo) / vlStep).toInt()
        val vlTab = DoubleArray(vlN + 1)
        run {
            var prev = light(vlLo)
            for (i in 1..vlN) {
                val cur = light(vlLo + i * vlStep)
                vlTab[i] = vlTab[i - 1] + (prev + cur) / 2 * vlStep
                prev = cur
            }
        }
        val vlLight0 = light(vlLo)
        fun vlAt(h: Double): Double {
            val x = (h - vlLo) / vlStep
            if (x <= 0) return x * vlStep * vlLight0
            if (x >= vlN) return vlTab[vlN]
            val i = floor(x).toInt()
            return vlTab[i] + (vlTab[i + 1] - vlTab[i]) * (x - i)
        }
        val vlA = vlAt(heightM)
        return Atmosphere(T0, P0, baseKey + String.format(java.util.Locale.ROOT, "|e%.4f@%.1f", vapourMb, heightM), kinks) { h, out ->
            val k = GEOPOTENTIAL_R / (GEOPOTENTIAL_R + h)
            val st = DoubleArray(4); stateZ(geo(h), st)
            val T = st[0]
            val dT = st[2] * k * k
            val P = exp(st[1] + vlAt(h) - vlA)
            val v = DoubleArray(2); vapour(h, T, dT, v)
            val e = v[0]; val de = v[1]
            val dP = P * (st[3] * k * k + gR / T * VAPOUR_LIGHT * e / P * k * k)
            val N = REFR_K * (P - VAPOUR_BETA * e) / T
            out[0] = N; out[1] = REFR_K * (dP - VAPOUR_BETA * de) / T - N * dT / T
        }
    }

    /** Total refraction (degrees) through a 1D atmosphere out to its top; NaN if the ray meets the surface first. */
    @JvmStatic
    @JvmOverloads
    fun rayRefraction(atm: Atmosphere, ho: Double, aDeg: Double, R: Double, steps: Int = 600, floorM: Double = 0.0): Double {
        val a = aDeg * DEG
        val ro = R + ho
        val Rb = R + floorM
        val buf = DoubleArray(2)
        atm.both(ho, buf)
        val k = (1 + buf[0]) * ro * cos(a)
        fun nr(r: Double): Double { atm.both(r - R, buf); return (1 + buf[0]) * r }
        fun g(r: Double): Double {
            atm.both(r - R, buf)
            val n = 1 + buf[0]
            val q = n * r
            val d = q * q - k * k
            return if (d > 0) -buf[1] / n * k / sqrt(d) else 0.0
        }
        fun seg(rb: Double, re: Double, m: Int): Double {
            val du = sqrt(re - rb) / m
            var s = 0.0
            for (i in 0 until m) { val u = (i + 0.5) * du; s += g(rb + u * u) * 2 * u * du }
            return s
        }
        val total: Double
        if (a < 0) {
            if (nr(Rb) > k) return Double.NaN
            var lo = Rb
            var hi = ro
            for (i in 0 until 60) { val mid = (lo + hi) / 2; if (nr(mid) < k) lo = mid else hi = mid }
            total = 2 * seg(hi, ro, max(60, steps shr 2)) + seg(ro, R + RAY_TOP_M, steps)
        } else {
            total = seg(ro, R + RAY_TOP_M, steps)
        }
        return total / DEG
    }

    /** Apparent altitude (degrees, <= 0) of the sea horizon (or a level basin floor) for an observer at height ho. */
    @JvmStatic
    fun seaHorizonAltitude(atm: Atmosphere, ho: Double, R: Double, floorM: Double = 0.0): Double {
        if (ho <= floorM) return 0.0
        return -acos(min(1.0, (1 + atm.nm1(floorM)) * (R + floorM) / ((1 + atm.nm1(ho)) * (R + ho)))) / DEG
    }

    /**
     * Ground distance (m) from the eye to where its level horizon over a surface at floorM lies, with rays bent by one curvature,
     * -dn/dh at the mean height of the eye and the floor (as [terrestrialRefraction] bends them): over an Earth of radius
     * 1 / (1/R - curvature) they are straight, and touch it at Re * acos(Re / (Re + ho - floorM)). 0 when the eye is not above the
     * floor; infinite where the rays bend as sharply as the Earth curves (they never come down to it).
     */
    @JvmStatic
    fun floorTangentM(atm: Medium, ho: Double, floorM: Double, R: Double): Double {
        if (!(ho > floorM)) return 0.0
        val inv = 1 / R + atm.dndh((ho + floorM) / 2)
        if (!(inv > 0)) return Double.POSITIVE_INFINITY
        val re = 1 / inv
        return re * acos(re / (re + ho - floorM))
    }

    /**
     * Whether the level horizon over a direction's floor counts for its point of the server's horizon ([heightM], the farthest of it
     * and its alternates [farM] away). The floor is the lowest surface out to the farthest point only: it says nothing of the land
     * beyond, so the level horizon over it (a plain at that height out to wherever its horizon lies) holds only where that surface
     * is known to be there:
     *  - the point itself is on the floor: the horizon is that surface (the sea, a lake, a plain);
     *  - the floor's horizon lies nearer than the farthest point: a ray to the point would pass beneath it (the far shore across Lake
     *    Michigan). A ray traced through the air ([Medium.hasHeightAt], [terrainRays]) finds that itself: it stops at the surface, and
     *    the point's elevation is the surface's edge.
     * A ridge nearer than the floor's horizon (a hill's valley below a nearer ridge) stands as it is seen.
     */
    internal fun floorHorizonCounts(atm: Medium, ho: Double, heightM: Double, farM: Double, floorM: Double, R: Double, terrainRays: Boolean): Boolean =
        !(heightM > floorM) || !(terrainRays && atm.hasHeightAt) && floorTangentM(atm, ho, floorM, R) <= farM

    /** Terrestrial refraction (degrees) toward a target: the ray's curvature at the mean height times half the path. */
    @JvmStatic
    fun terrestrialRefraction(atm: Medium, h1: Double, h2: Double, pathM: Double) = -atm.dndh((h1 + h2) / 2) * pathM / 2 / DEG

    /** Geometric (unrefracted) elevation angle, degrees, of a point at surface distance distM and height targetM. */
    @JvmStatic
    fun geometricElevation(observerM: Double, targetM: Double, distM: Double, R: Double): Double {
        val phi = distM / R
        val rt = R + targetM
        return atan2(rt * cos(phi) - (R + observerM), rt * sin(phi)) / DEG
    }

    enum class ImageSearch { AUTO, SCAN, OFF }

    /**
     * Apparent elevation (degrees) of a terrain point: the ray from the observer that reaches it, traced through the air
     * (path media) or the one-curvature estimate (1D air). See the website file for the image search's choices.
     *
     * [near]: the surface near the eye (see [NearFloor]).
     */
    @JvmStatic
    fun terrainElevation(atm: Medium, ho: Double, targetM: Double, distM: Double, R: Double, floorM: Double = 0.0, images: ImageSearch = ImageSearch.OFF,
                         near: NearFloor? = null): Double {
        val geo = geometricElevation(ho, targetM, distM, R)
        val chord = hypot(distM, (R + targetM) * cos(distM / R) - (R + ho))
        val est = geo + terrestrialRefraction(atm, ho, targetM, chord)
        if (!atm.hasHeightAt) return est
        val f = { a: Double -> atm.heightAt(ho, a, R, distM, floorM, near)!! - targetM }
        val slope = distM * DEG
        if (images == ImageSearch.SCAN) {
            val sag = distM * distM / (8 * R)
            val mc = atm.maxCurvature(min(ho, targetM) - sag - 100, max(ho, targetM) + 100)
            if (mc != null && mc > 1 / R) {
                val first = firstSolution(f, est, slope)
                return max(highestImage(f, first), first)
            }
        }
        val first = firstSolution(f, est, slope)
        if (images != ImageSearch.AUTO) return first
        val top = atm.trapLimit(ho, first, R) ?: return first
        return scanBetween(f, first, top)
    }

    private fun firstSolution(f: (Double) -> Double, est: Double, slope: Double): Double {
        val tried = ArrayList<DoubleArray>()
        val g = { a: Double -> val v = f(a); tried.add(doubleArrayOf(a, v)); v }
        val a = secantElevation(g, est, slope)
        if (a != null) return a
        tried.sortBy { it[0] }
        var lo = Double.NaN
        var hi = Double.NaN
        for (i in 0 until tried.size - 1) {
            if (tried[i][1] < 0 && !(tried[i + 1][1] < 0)) { lo = tried[i][0]; hi = tried[i + 1][0]; break }
        }
        if (lo.isNaN()) {
            val bottom = tried[0]
            val top = tried[tried.size - 1]
            if (bottom[1] < 0) {
                lo = top[0]
                var k = 1
                while (k <= 40 && hi.isNaN()) { if (!(f(lo + 0.05) < 0)) hi = lo + 0.05 else lo += 0.05; k++ }
            } else {
                hi = bottom[0]
                var k = 1
                while (k <= 40 && lo.isNaN()) { if (f(hi - 0.05) < 0) lo = hi - 0.05 else hi -= 0.05; k++ }
            }
            if (lo.isNaN() || hi.isNaN()) return est
        }
        while (hi - lo > 1e-5) { val m = (lo + hi) / 2; if (f(m) < 0) lo = m else hi = m }
        return hi
    }

    private fun secantElevation(f: (Double) -> Double, est: Double, slope: Double): Double? {
        var a0 = est
        var f0 = f(a0)
        var i = 0
        while (i < 20 && f0 == Double.NEGATIVE_INFINITY) { a0 += 0.05; f0 = f(a0); i++ }
        if (f0 == Double.NEGATIVE_INFINITY) return null
        if (kotlin.math.abs(f0) <= 0.01) return a0 // the start already meets it to 1 cm
        var a1 = a0 - f0 / slope
        var f1 = f(a1)
        i = 0
        while (i < 8 && kotlin.math.abs(f1) > 0.01) {
            val d = f1 - f0
            val a2 = if (f1.isFinite() && d != 0.0) a1 - f1 * (a1 - a0) / d else a1 + 0.01
            a0 = a1; f0 = f1; a1 = a2; f1 = f(a1)
            i++
        }
        return if (f1.isFinite() && kotlin.math.abs(f1) < 1) a1 else null
    }

    private fun highestImage(f: (Double) -> Double, est: Double): Double {
        var start = est
        var k = 0
        while (k < 12 && !(f(start) < 0)) { start = est - 0.05 * 2.0.pow(k); k++ }
        if (!(f(start) < 0)) return est
        return scanUp(f, start)
    }

    private fun scanBetween(f: (Double) -> Double, lo: Double, hi: Double): Double {
        var below = Double.NaN
        var a = lo + 0.005
        while (a <= hi + 0.005) { if (f(a) < 0) below = a; a += 0.005 }
        if (below.isNaN()) return lo
        var l = below
        var h = below + 0.005
        while (h - l > 1e-5) { val m = (l + h) / 2; if (f(m) < 0) l = m else h = m }
        return h
    }

    private fun scanUp(f: (Double) -> Double, start: Double): Double {
        var below = start
        var clear = 0.0
        var a = start + 0.005
        while (clear < 0.15 && a < start + 3) {
            if (f(a) < 0) { below = a; clear = 0.0 } else clear += 0.005
            a += 0.005
        }
        var lo = below
        var hi = below + 0.005
        while (hi - lo > 1e-5) { val m = (lo + hi) / 2; if (f(m) < 0) lo = m else hi = m }
        return hi
    }

    // ------------------------------------------------------------------------------------------------
    // Path-varying atmosphere (temperature profiles at several distances along the Sun's azimuth)
    // ------------------------------------------------------------------------------------------------
    private const val SURFACE_Z0H = 1e-4
    private const val PATH_TOP_M = 60000.0
    /**
     * How far below the surface the sea horizon's probes follow a ray that reaches it (run, clear): enough for its clearance to say
     * how far it missed, near the edge where that matters (a choice)
     */
    private const val CLEAR_DEPTH_M = 50.0
    private const val WAVE_CLEARANCE_M = 0.5
    private const val COL_Z1 = 3000.0
    /** The lowest land (m): the Dead Sea shore, about -430 */
    internal const val LOWEST_LAND_M = -440.0
    private const val COL_D1 = 2.0
    private const val COL_D2 = 20.0
    private const val COL_ZEXACT = 3.0
    /** The height bands (m) a path medium keeps its least curvature by (minCurvature); a choice, a multiple of COL_D1 */
    private const val CURVATURE_BAND_M = 100.0
    private val COL_N1 = (COL_Z1 / COL_D1).toInt()
    private val COL_N2 = ceil((PATH_TOP_M + 2000 - COL_Z1) / COL_D2).toInt()

    /** Heights per page of a column table (a power of two): N and dN/dz side by side, allocated when first written. */
    private const val COL_PAGE_BITS = 6
    private const val COL_PAGE = 1 shl COL_PAGE_BITS

    /**
     * A column's lazily filled table of N and dN/dz, plus the exact model for what the table doesn't cover: for what looks through
     * all heights at once (the bounds on how rays bend: minCurvature, fallBelow and the like). The rays themselves use the exact air
     * ([RayTracer]). Its memory is taken a page of [COL_PAGE] heights at a time as they are asked for. Height i is at pages[i >> COL_PAGE_BITS][2k] (N) and [2k + 1] (dN/dz), k = i % COL_PAGE.
     * Used under its path medium's lock (its methods are @Synchronized), so tmp and scratch are not shared between threads.
     */
    internal class ColumnTable(val exact: ColumnFn, val pieces: ColumnPieces) {
        val size = COL_N1 + COL_N2 + 2
        /**
         * A bit per step (from height i to i + 1) that holds a level of the profile, where the exact model is used: there the
         * temperature's slope jumps, and with it dN/dz, which the table would smear over 2 m (up to 24 s of sunrise in a strong
         * inversion, 0.7 s in recorded forecasts).
         */
        private val bends = LongArray((size + 63) / 64)
        /** The middle of each layer between two levels no thicker than a step, which sampling by steps can miss. */
        val thin: List<Double>
        init {
            val middles = ArrayList<Double>()
            val levels = pieces.z
            for ((j, z) in levels.withIndex()) {
                val x = if (z < COL_Z1) z / COL_D1 else COL_N1 + (z - COL_Z1) / COL_D2
                // (a level at one of the table's own heights: the steps on both sides, since that height can have only one of its slopes)
                for (i in intArrayOf(ceil(x).toInt() - 1, floor(x).toInt())) if (i in 0 until size) bends[i shr 6] = bends[i shr 6] or (1L shl (i and 63))
                if (j > 0 && z - levels[j - 1] <= (if (z < COL_Z1) COL_D1 else COL_D2)) middles.add((levels[j - 1] + z) / 2)
            }
            thin = middles
        }
        fun bendsIn(i: Int) = (bends[i shr 6] ushr (i and 63)) and 1L != 0L
        private val pages = arrayOfNulls<DoubleArray>((size + COL_PAGE - 1) / COL_PAGE)
        private val tmp = DoubleArray(2)
        /** for the exact model's answers outside the table (no allocation) */
        val scratch = DoubleArray(2)
        fun fill(i: Int) {
            val z = if (i <= COL_N1) i * COL_D1 else COL_Z1 + (i - COL_N1) * COL_D2
            exact(z, tmp)
            val page = pages[i shr COL_PAGE_BITS] ?: DoubleArray(2 * COL_PAGE) { Double.NaN }.also { pages[i shr COL_PAGE_BITS] = it }
            val k = (i and (COL_PAGE - 1)) shl 1
            page[k] = tmp[0]; page[k + 1] = tmp[1]
        }
        /**
         * Whether height i is in the table: a page is NaN until written, rather than a flag per height (~4,500 per table, allocated
         * whole). A height whose N is NaN is just worked out again each time, with the same answer.
         */
        fun has(i: Int): Boolean {
            val page = pages[i shr COL_PAGE_BITS] ?: return false
            return !page[(i and (COL_PAGE - 1)) shl 1].isNaN()
        }
        /** The page's heights (see above), null until one is written */
        fun page(p: Int): DoubleArray? = pages[p]
        /** N at a filled height */
        fun n(i: Int) = pages[i shr COL_PAGE_BITS]!![(i and (COL_PAGE - 1)) shl 1]
        /** dN/dz at a filled height */
        fun d(i: Int) = pages[i shr COL_PAGE_BITS]!![((i and (COL_PAGE - 1)) shl 1) + 1]
    }

    /** N and dN/dz at z written to out[o], out[o + 1]. */
    internal fun columnInto(t: ColumnTable, z: Double, out: DoubleArray, o: Int) {
        if (z < COL_ZEXACT) { val v = t.scratch; t.exact(z, v); out[o] = v[0]; out[o + 1] = v[1]; return }
        val x = if (z < COL_Z1) z / COL_D1 else COL_N1 + (z - COL_Z1) / COL_D2
        val i = floor(x).toInt()
        if (i >= COL_N1 + COL_N2 + 1 || t.bendsIn(i)) { val v = t.scratch; t.exact(z, v); out[o] = v[0]; out[o + 1] = v[1]; return }
        if (!t.has(i)) t.fill(i)
        if (!t.has(i + 1)) t.fill(i + 1)
        val f = x - i
        val n0 = t.n(i); val d0 = t.d(i)
        out[o] = n0 + (t.n(i + 1) - n0) * f
        out[o + 1] = d0 + (t.d(i + 1) - d0) * f
    }

    /**
     * A column between its levels: heights z, temperature T and ln P (lp) there, and their slopes in the piece above each (dT, dlp),
     * with ln e (le, dle) where the air is moist; the air below the lowest level and above the highest.
     */
    internal class ColumnPieces(
        val z: DoubleArray, val T: DoubleArray, val lp: DoubleArray, val dT: DoubleArray, val dlp: DoubleArray,
        val le: DoubleArray?, val dle: DoubleArray?, val below: Atmosphere, val above: Atmosphere,
        /** what sets the air above the highest level, exactly (its key is rounded) */
        val aboveKey: List<Double>,
    )

    /**
     * N and dN/dz at height z by the k-th piece's formula (-1: below the lowest level; the last: above the highest), to out[0..1].
     * A height outside the piece gets what the formula gives there: the ray tracer's trial steps reach past a border.
     */
    internal fun pieceInto(c: ColumnPieces, k: Int, z: Double, out: DoubleArray) {
        if (k < 0) { c.below.both(z, out); return }
        if (k >= c.dT.size) { c.above.both(z, out); return }
        val h = z - c.z[k]
        val dT = c.dT[k]
        val dlp = c.dlp[k]
        val T = c.T[k] + dT * h
        val P = exp(c.lp[k] + dlp * h)
        if (c.le == null || c.dle == null) {
            val N = REFR_K * P / T
            out[0] = N; out[1] = N * (dlp - dT / T)
            return
        }
        val dle = c.dle[k]
        val e = exp(c.le[k] + dle * h)
        val N = REFR_K * (P - VAPOUR_BETA * e) / T
        out[0] = N; out[1] = REFR_K * (P * dlp - VAPOUR_BETA * e * dle) / T - N * dT / T
    }

    /**
     * The most a step of a ray may be off by itself (radians): of the ray's direction, and of its height as an angle seen from the eye.
     * The Sun climbs at most 15" a second, so 0.01 s of sunrise is 0.15" or 7e-7 rad; a step's error grows along the ray that follows,
     * most in a strong inversion where it skims along a layer (there 1e-10 left 0.3 s, 1e-11 0.03 s). Of 645 times in strong inversions
     * and other hard air, 1e-12 gave each the same as 1e-13 (measured on the website).
     */
    private const val RAY_TOLERANCE = 1e-12
    /**
     * RAY_TOLERANCE for the rays that only bound what a vantage point can see (thrFloor), let down past the surface: under half the
     * steps. They led up to 1.1e-3 deg from where RAY_TOLERANCE's did (measured on the website), a ninth of the THRESHOLD_SLACK_DEG
     * those bounds are lowered by. Not for rays that come near the surface.
     */
    private const val BOUND_RAY_TOLERANCE = 1e-9
    /** How far (m) a ray held in a duct is followed: about 40 % of the way round the Earth (a choice) */
    private const val RAY_REACH_M = 1.6e7
    /**
     * How near level (rad) a ray that meets a forecast level counts as running along it, where the air on both sides turns it back to
     * the level: a seventh of the 7e-7 rad that 0.01 s of sunrise is. Stepped across the level instead, it takes the more steps the
     * nearer it is, without end at the level itself.
     */
    private const val ALONG_LEVEL_RAD = 1e-7
    /** The least stretch (m) a ray is carried along a level at once; a shorter one is stepped (a choice: it only has to get on) */
    private const val ALONG_LEVEL_MIN_M = 1.0
    /** The most steps tried for one ray: five times the most any took on the website, a few seconds (a choice) */
    internal const val RAY_MOST_STEPS = 3_000_000
    /** The most steps of a ray now (tests set fewer). */
    @Volatile internal var mostRaySteps = RAY_MOST_STEPS
    /**
     * The rest of a ray's way, once it climbs past the last column and above the forecast (skyBend), is looked up between rays this far
     * apart in elevation (deg), by the polynomial through SKY_POINTS of them.
     */
    private const val SKY_STEP_DEG = 0.1
    private const val SKY_POINTS = 8
    /** How many airs, radii and heights skyBend's rays are kept for (a choice; each holds some tens of numbers) */
    private const val SKY_RAYS_KEPT = 64
    /**
     * skyBend's rays by the air above the forecast, radius and height, then by their place in steps of SKY_STEP_DEG. The sunrise rule
     * asks for a dozen airs that mostly differ below their top level only, on every core.
     */
    private val skyRays = ROYSPACalculator.lru<List<Double>, java.util.concurrent.ConcurrentHashMap<Int, Double>>(SKY_RAYS_KEPT)

    /**
     * Traces rays through columns of air at distances ds (m, ascending) in the vertical plane: height z and elevation b against the
     * ground angle th,
     *     dz/dth = r tan b,   db/dth = 1 + (r dN/dz - R dN/dd tan b) / (1 + N),   r = R + z,
     * by Dormand and Prince's 5(4) Runge-Kutta pair (J. Comput. Appl. Math. 6, 1980), whose error estimate sets each step's length
     * (Hairer, Norsett and Wanner, Solving Ordinary Differential Equations I, II.4-II.6: the 0.9, 0.2 and 5 below are theirs).
     * The temperature's slope, and with it the ray's curvature, jumps at every level of the forecast. Steps end on those borders, as
     * van der Werf does (Applied Optics 42, 354, 2003, section 5), and each is worked out with one piece's formulas throughout.
     * marks: distances (m, ascending) steps end at as well. One ray at a time: used under its medium's lock.
     */
    private class RayTracer(private val cols: List<ColumnPieces>, private val ds: DoubleArray, private val marks: DoubleArray) {
        /**
         * The air between two columns, a and b (one: a alone): the borders of their pieces in height, merged, and which piece of each
         * lies below border i (the last: above them all). from, width: where b's share starts and is whole (m); end: where the cell ends.
         */
        private class Cell(val a: ColumnPieces, val b: ColumnPieces, val one: Boolean, val zs: DoubleArray, val ia: IntArray, val ib: IntArray,
                           val from: Double, val width: Double, val end: Double)

        /** by the column before it, plus one (0: before the first column) */
        private val cells = arrayOfNulls<Cell>(cols.size + 1)
        private fun borders(c: ColumnPieces) = c.z.toList() + c.above.kinks.filter { it > c.z[c.z.size - 1] && it < PATH_TOP_M }
        private fun cellAfter(j: Int): Cell {
            cells[j + 1]?.let { return it }
            val one = j < 0 || j == cols.size - 1
            val a = cols[max(0, j)]
            val b = if (one) a else cols[j + 1]
            val zs = (borders(a) + borders(b) + PATH_TOP_M).distinct().sorted().toDoubleArray()
            fun pieces(c: ColumnPieces) = IntArray(zs.size + 1) { i ->
                var k = -1
                if (i > 0) while (k + 1 < c.z.size && c.z[k + 1] <= zs[i - 1]) k++
                k
            }
            return Cell(a, b, one, zs, pieces(a), pieces(b), if (one) 0.0 else ds[j], if (one) 1.0 else ds[j + 1] - ds[j],
                if (j < 0) ds[0] else if (one) Double.POSITIVE_INFINITY else ds[j + 1]).also { cells[j + 1] = it }
        }

        /** the ray after its last step: height (m), elevation (rad) and ground distance (m) */
        var height = 0.0; private set
        var angle = 0.0; private set
        var distanceM = 0.0; private set
        /** the least height in that step, and the middle of the step (m): the surface under it is the same all along */
        var low = 0.0; private set
        var lowM = 0.0; private set
        /** whether that step ended on a border of the air's pieces */
        var atBorder = false; private set

        /** the cell the ray is in, the column before it, and the piece of the cell */
        private var cell = cellAfter(if (cols.size == 1 || ds[0] <= 0) 0 else -1)
        private var j = 0
        private var piece = 0
        private var R = 0.0
        private var eye = 0.0
        private var th = 0.0
        private var z = 0.0
        private var b = 0.0
        /** the next step's length, and whether the slopes at its start are yet to be worked out */
        private var h = 0.0
        private var fresh = true
        private var tolerance = RAY_TOLERANCE
        /** the steps tried since [aim], and the most that may be */
        private var tried = 0
        private var most = RAY_MOST_STEPS
        /** the ray's end (rad), and the distances (rad) on the way where a step ends, with the next one's place */
        private var end = 0.0
        private var stops = DoubleArray(0)
        private var at = 0
        /** the slopes of z and b at the start of the next step */
        private var z1st = 0.0
        private var b1st = 0.0

        private val A = DoubleArray(2)
        private val B = DoubleArray(2)
        /** what [slopes] found: of z, of b */
        private var dz = 0.0
        private var db = 0.0
        /** a step as polynomials in its fraction */
        private val pz = DoubleArray(5)
        private val pb = DoubleArray(5)

        private fun slopes(t: Double, y: Double, e: Double) {
            val c = cell
            pieceInto(c.a, c.ia[piece], y, A)
            var N = A[0]
            var g = A[1]
            var dd = 0.0
            if (!c.one) {
                pieceInto(c.b, c.ib[piece], y, B)
                val w = (R * t - c.from) / c.width
                dd = (B[0] - A[0]) / c.width
                N += (B[0] - A[0]) * w; g += (B[1] - A[1]) * w
            }
            val r = R + y
            val tan = tan(e)
            dz = r * tan; db = 1 + (r * g - R * dd * tan) / (1 + N)
        }

        /** the pair's 4th-order interpolant from y0 to y1 as a polynomial in the step's fraction (Hairer et al., II.6) */
        private fun between(k1: Double, k3: Double, k4: Double, k5: Double, k6: Double, k7: Double, y0: Double, y1: Double, H: Double, p: DoubleArray) {
            val c2 = y1 - y0
            val c3 = H * k1 - c2
            val c4 = c2 - H * k7 - c3
            val c5 = H * (-12715105075.0 / 11282082432.0 * k1 + 87487479700.0 / 32700410799.0 * k3 - 10690763975.0 / 1880347072.0 * k4 +
                701980252875.0 / 199316789632.0 * k5 - 1453857185.0 / 822651844.0 * k6 + 69997945.0 / 29380423.0 * k7)
            p[0] = y0; p[1] = c2 + c3; p[2] = c4 + c5 - c3; p[3] = -c4 - 2 * c5; p[4] = c5
        }

        private fun value(p: DoubleArray, x: Double) = (((p[4] * x + p[3]) * x + p[2]) * x + p[1]) * x + p[0]

        /** where p crosses v between from and to: Newton's steps, halving where they leave the bracket */
        private fun crossing(p: DoubleArray, v: Double, from: Double, to: Double): Double {
            var lo = from
            var hi = to
            val rising = value(p, hi) > value(p, lo)
            var x = (lo + hi) / 2
            for (i in 0 until 60) {
                val y = value(p, x) - v
                if (y == 0.0) break
                if ((y < 0) == rising) lo = x else hi = x
                var next = x - y / (((4 * p[4] * x + 3 * p[3]) * x + 2 * p[2]) * x + p[1])
                if (!(next > lo && next < hi)) next = (lo + hi) / 2
                if (kotlin.math.abs(next - x) < 1e-15) break                       // (as fine as the fraction can tell)
                x = next
            }
            return x
        }

        private fun enter(column: Int) {
            j = column; cell = cellAfter(j); fresh = true; piece = 0
            val zs = cell.zs
            while (piece < zs.size && (zs[piece] < z || (zs[piece] == z && b >= 0))) piece++
        }

        /** A ray from height ho at aDeg above level, over an Earth of radius earthM, as far as distM */
        fun aim(ho: Double, aDeg: Double, earthM: Double, distM: Double, near: NearFloor?, tol: Double = RAY_TOLERANCE) {
            tolerance = tol; tried = 0; most = mostRaySteps
            R = earthM; th = 0.0; z = ho; eye = ho; b = aDeg * DEG; at = 0
            end = min(distM, RAY_REACH_M) / R
            stops = if (near == null) DoubleArray(marks.size) { marks[it] / R }
                else (marks + near.m).also { it.sort() }.also { for (i in it.indices) it[i] /= R }
            enter(if (cols.size == 1 || ds[0] <= 0) 0 else -1)
            h = 1.0                                                    // (a radian: the error estimate brings it down)
        }

        /**
         * How far (rad) a level ray at the border above piece [lower] is held to it, up to [limit]: while it climbs in the air below and
         * falls in the air above. Between columns both slopes change evenly with the distance. th: not at all.
         */
        private fun heldUntil(lower: Int, limit: Double): Double {
            val own = piece
            /** the slope of a level ray's elevation in a piece */
            fun slope(p: Int, t: Double): Double { piece = p; slopes(t, z, 0.0); return db }
            try {
                val below = slope(lower, th)
                val above = slope(lower + 1, th)
                if (!(below > 0 && above < 0)) return th
                val belowEnd = slope(lower, limit)
                val aboveEnd = slope(lower + 1, limit)
                val share = min(1.0, min(if (belowEnd > 0) 1.0 else below / (below - belowEnd), if (aboveEnd < 0) 1.0 else above / (above - aboveEnd)))
                return if (share == 1.0) limit else th + (limit - th) * share
            } finally { piece = own }
        }

        /** One step, as far as the first border it meets, or along the border that holds it. False once the ray is at its end. */
        fun step(): Boolean {
            atBorder = false
            while (at < stops.size && stops[at] <= th) at++
            while (cell.end / R <= th) enter(j + 1)
            val zs = cell.zs
            val limit = min(min(end, cell.end / R), if (at < stops.size) stops[at] else Double.POSITIVE_INFINITY)
            val floor = if (piece > 0) zs[piece - 1] else Double.NEGATIVE_INFINITY
            val roof = if (piece < zs.size) zs[piece] else Double.POSITIVE_INFINITY
            if (kotlin.math.abs(b) <= ALONG_LEVEL_RAD && (z == roof || z == floor)) {
                val to = heldUntil(if (z == roof) piece else piece - 1, limit)
                if (R * (to - th) > ALONG_LEVEL_MIN_M) {
                    low = z; height = z; lowM = R * (th + to) / 2
                    th = to; b = 0.0; angle = 0.0; fresh = true
                    distanceM = if (to == cell.end / R) cell.end else R * to
                    return to < end
                }
            }
            if (fresh) { slopes(th, z, b); z1st = dz; b1st = db; fresh = false }
            val p1 = z1st; val q1 = b1st
            var H: Double; var z1: Double; var b1: Double; var next: Double; var whole: Boolean
            var p3: Double; var p4: Double; var p5: Double; var p6: Double; var p7: Double
            var q3: Double; var q4: Double; var q5: Double; var q6: Double; var q7: Double
            while (true) {
                if (++tried > most) throw RayWorkException(most)
                whole = th + h >= limit
                H = if (whole) limit - th else h
                slopes(th + H / 5, z + H / 5 * p1, b + H / 5 * q1)
                val p2 = dz; val q2 = db
                slopes(th + H * 3 / 10, z + H * (3.0 / 40 * p1 + 9.0 / 40 * p2), b + H * (3.0 / 40 * q1 + 9.0 / 40 * q2))
                p3 = dz; q3 = db
                slopes(th + H * 4 / 5, z + H * (44.0 / 45 * p1 - 56.0 / 15 * p2 + 32.0 / 9 * p3), b + H * (44.0 / 45 * q1 - 56.0 / 15 * q2 + 32.0 / 9 * q3))
                p4 = dz; q4 = db
                slopes(th + H * 8 / 9, z + H * (19372.0 / 6561 * p1 - 25360.0 / 2187 * p2 + 64448.0 / 6561 * p3 - 212.0 / 729 * p4),
                    b + H * (19372.0 / 6561 * q1 - 25360.0 / 2187 * q2 + 64448.0 / 6561 * q3 - 212.0 / 729 * q4))
                p5 = dz; q5 = db
                slopes(th + H, z + H * (9017.0 / 3168 * p1 - 355.0 / 33 * p2 + 46732.0 / 5247 * p3 + 49.0 / 176 * p4 - 5103.0 / 18656 * p5),
                    b + H * (9017.0 / 3168 * q1 - 355.0 / 33 * q2 + 46732.0 / 5247 * q3 + 49.0 / 176 * q4 - 5103.0 / 18656 * q5))
                p6 = dz; q6 = db
                z1 = z + H * (35.0 / 384 * p1 + 500.0 / 1113 * p3 + 125.0 / 192 * p4 - 2187.0 / 6784 * p5 + 11.0 / 84 * p6)
                b1 = b + H * (35.0 / 384 * q1 + 500.0 / 1113 * q3 + 125.0 / 192 * q4 - 2187.0 / 6784 * q5 + 11.0 / 84 * q6)
                slopes(th + H, z1, b1)
                p7 = dz; q7 = db
                // the 5th-order step less the 4th-order one
                val offZ = H * (71.0 / 57600 * p1 - 71.0 / 16695 * p3 + 71.0 / 1920 * p4 - 17253.0 / 339200 * p5 + 22.0 / 525 * p6 - 1.0 / 40 * p7)
                val offB = H * (71.0 / 57600 * q1 - 71.0 / 16695 * q3 + 71.0 / 1920 * q4 - 17253.0 / 339200 * q5 + 22.0 / 525 * q6 - 1.0 / 40 * q7)
                // (an error in height moves the ray sideways by its cosine's share, seen from as far as the ray has come)
                val err = max(kotlin.math.abs(offB), kotlin.math.abs(offZ * cos(b)) / hypot(R * (th + H), z1 - eye)) / tolerance
                // (no number: far too long a step)
                next = if (err >= 0) H * min(5.0, max(0.2, 0.9 * err.pow(-0.2))) else H * 0.2
                if (err <= 1) break
                if (th + next == th) { low = Double.NaN; height = Double.NaN; return false }
                h = next
            }
            low = z
            // where it turns (b passes 0) within the step: one way up to there, the other after it
            val turns = b != 0.0 && (b < 0) != (b1 < 0)
            val up = b > 0 || (b == 0.0 && b1 > 0)
            if (turns || z1 > roof || z1 < floor) {
                between(p1, p3, p4, p5, p6, p7, z, z1, H, pz); between(q1, q3, q4, q5, q6, q7, b, b1, H, pb)
                val turn = if (turns) crossing(pb, 0.0, 0.0, 1.0) else 1.0
                val zTurn = if (turns) value(pz, turn) else z1
                var to = Double.NaN
                var x = 1.0
                if (if (up) zTurn > roof else zTurn < floor) { to = if (up) roof else floor; x = crossing(pz, to, 0.0, turn) }
                else if (turns && (if (up) z1 < floor else z1 > roof)) { to = if (up) floor else roof; x = crossing(pz, to, turn, 1.0) }
                if (turns && turn < x) low = min(low, zTurn)
                if (!to.isNaN()) {
                    lowM = R * (th + H * x / 2)
                    b = value(pb, x); th += H * x; z = to; piece += if (to == roof) 1 else -1; h = next; fresh = true
                    low = min(low, z); height = z; angle = b; distanceM = R * th; atBorder = true
                    return true
                }
            }
            lowM = R * (th + H / 2)
            th = if (whole) limit else th + H
            z = z1; b = b1; z1st = p7; b1st = q7
            if (!whole || next > h) h = next
            low = min(low, z); height = z; angle = b
            distanceM = if (th == cell.end / R) cell.end else R * th
            return th < end
        }
    }
    private class Pt(val z: Double, val T: Double, val lp: Double, var le: Double = Double.NaN)

    /** ln(vapour pressure) at every level, or null when no level carries humidity. */
    private fun vapourColumn(pts: List<Pt>, levels: List<ProfileLevel>): DoubleArray? {
        val le = DoubleArray(levels.size) { i ->
            val e = vapourPressureMb(pts[i].T - 273.15, levels[i].td, levels[i].rh)
            if (e > 0) ln(e) else Double.NaN
        }
        val known = le.indices.filter { le[it].isFinite() }
        if (known.isEmpty()) return null
        return DoubleArray(le.size) { i ->
            if (le[i].isFinite()) return@DoubleArray le[i]
            val lo = known.lastOrNull { it < i }
            val hi = known.firstOrNull { it > i }
            when {
                lo != null && hi != null -> le[lo] + (le[hi] - le[lo]) * (pts[i].z - pts[lo].z) / (pts[hi].z - pts[lo].z)
                lo != null -> le[lo] - (pts[i].z - pts[lo].z) / VAPOUR_SCALE_M
                else -> le[hi!!]
            }
        }
    }

    private fun buildColumn(prof: PathProfile, surfaceLayer: Boolean, humidity: Boolean, latitudeDeg: Double): ColumnTable {
        val sortedLevels = prof.levels.filter { it.h.isFinite() && it.t.isFinite() && it.p.isFinite() && it.p > 0 }.sortedBy { it.h }
        val levels = ArrayList<ProfileLevel>()
        for (l in sortedLevels) if (levels.isEmpty() || l.h > levels.last().h + 1e-6) levels.add(l)
        var pts: List<Pt> = levels.map { Pt(it.h, it.t + 273.15, ln(it.p)) }
        if (pts.isEmpty()) throw IllegalArgumentException("Path profile has no usable levels")
        val vap = if (humidity) vapourColumn(pts, levels) else null
        if (vap != null) pts.forEachIndexed { i, q -> q.le = vap[i] }
        val s = pts[0]
        val skin = prof.skinC
        if (surfaceLayer && prof.water && skin != null && skin.isFinite() && s.z > 0 && s.z <= 10) {
            val gammaD = G0 / 1004.7
            val Tsk = skin + 273.15
            val L = ln(1 + s.z / SURFACE_Z0H)
            val dTheta = s.T + gammaD * s.z - Tsk
            val low = doubleArrayOf(0.0, 0.002, 0.01, 0.03, 0.1, 0.3, 0.7, 1.2).filter { it < s.z * 0.95 }.map { z ->
                val T = Tsk + dTheta * ln(1 + z / SURFACE_Z0H) / L - gammaD * z
                Pt(z, T, s.lp + (s.z - z) * G0 / (R_DRY * (T + s.T) / 2), s.le)
            }
            pts = low + pts
        }
        val top = pts[pts.size - 1]
        fun eOf(q: Pt) = if (vap != null && q.le.isFinite()) exp(q.le) else 0.0
        val above = createAtmosphere(top.T - 273.15, exp(top.lp), top.z, eOf(top), latitudeDeg)
        val bottom = pts[0]
        val below = createAtmosphere(bottom.T - 273.15, exp(bottom.lp), bottom.z, eOf(bottom), latitudeDeg)
        val zs = DoubleArray(pts.size) { pts[it].z }
        fun slope(of: (Pt) -> Double) = DoubleArray(pts.size - 1) { (of(pts[it + 1]) - of(pts[it])) / (pts[it + 1].z - pts[it].z) }
        fun at(of: (Pt) -> Double) = DoubleArray(pts.size) { of(pts[it]) }
        // moist: ln e linear in height between levels
        val pieces = ColumnPieces(zs, at { it.T }, at { it.lp }, slope { it.T }, slope { it.lp },
            if (vap != null) at { it.le } else null, if (vap != null) slope { it.le } else null, below, above, listOf(top.T, top.lp, top.z, eOf(top), latitudeDeg))
        /** the piece the last height was in (the next is mostly in the same); used under the medium's lock, as the table's scratch */
        var layer = 0
        val exact = ColumnFn { z, out ->
            if (z >= top.z) layer = zs.size - 1
            else if (z <= bottom.z) layer = -1
            else if (!(layer >= 0 && layer < zs.size - 1 && zs[layer] <= z && z < zs[layer + 1])) {
                var lo = 0
                var hi = zs.size - 1
                while (hi - lo > 1) { val m = (lo + hi) shr 1; if (zs[m] <= z) lo = m else hi = m }
                layer = lo
            }
            pieceInto(pieces, layer, z, out)
        }
        return ColumnTable(exact, pieces)
    }

    private fun hashString(s: String): String {
        var h = 5381
        for (c in s) h = (h shl 5) + h + c.code
        return (h.toLong() and 0xffffffffL).toString(36)
    }

    /**
     * Atmosphere that varies along the path, from profiles at increasing distances (km) along the Sun's azimuth.
     * surfaceLayer: model the sea surface layer, wave crests and inferior mirages over water.
     */
    @JvmStatic
    fun createPathAtmosphere(profiles: List<PathProfile>, key: String?, surfaceLayer: Boolean = true, humidity: Boolean = false, latitudeDeg: Double = Double.NaN): Medium =
        PathMedium(profiles, key, surfaceLayer, humidity, latitudeDeg)

    private class PathMedium(
        private val profiles: List<PathProfile>, private val givenKey: String?, private val surfaceLayer: Boolean,
        private val humidity: Boolean, private val latitudeDeg: Double,
    ) : Medium {
        private val sorted = profiles.sortedBy { it.distanceKm }
        private val ds = DoubleArray(sorted.size) { sorted[it].distanceKm * 1000 }
        private val tabs = sorted.map { buildColumn(it, surfaceLayer, humidity, latitudeDeg) }
        /** heights in the layers that sampling by steps can miss (ColumnTable.thin), ascending */
        private val thin = tabs.flatMap { it.thin }.distinct().sorted()
        private val moist = humidity && sorted.any { p -> p.levels.any { (it.td?.isFinite() ?: false) || (it.rh?.isFinite() ?: false) } }
        private val water = BooleanArray(sorted.size) { surfaceLayer && sorted[it].water }
        private val anyWater = water.any { it }
        /** (over water the surface follows the nearest column's, so it changes halfway between two) */
        private val rays = RayTracer(tabs.map { it.pieces }, ds, if (anyWater) DoubleArray(ds.size - 1) { (ds[it + 1] + ds[it]) / 2 } else DoubleArray(0))
        private val warmWater = surfaceLayer && sorted.any { p -> p.water && (p.skinC?.isFinite() ?: false) && p.levels.isNotEmpty() && p.skinC!! > p.levels[0].t }
        private val dLast = if (tabs.size == 1) Double.NEGATIVE_INFINITY else ds[ds.size - 1]
        /** the air past the last column alone: made when a ray first needs it */
        private val sky by lazy { RayTracer(listOf(tabs[tabs.size - 1].pieces), doubleArrayOf(0.0), DoubleArray(0)) }
        private val climbSafeFrom = HashMap<Double, Double>()
        private val grids = HashMap<Double, Pair<DoubleArray, List<DoubleArray>>>()

        init {
            if (sorted.isEmpty()) throw IllegalArgumentException("No path profiles")
        }

        override val key: String = (givenKey ?: ("path|" + hashString(sorted.toString()))) + (if (surfaceLayer) "|sl" else "") + (if (moist) "|h" else "") +
            (if (latitudeDeg.isFinite()) String.format(java.util.Locale.ROOT, "|lat%.2f", latitudeDeg) else "")

        private fun safeHeight(R: Double): Double {
            climbSafeFrom[R]?.let { return it }
            val t = tabs[tabs.size - 1]
            val rMax = R + COL_Z1 + (COL_N2 + 1) * COL_D2
            var i = COL_N1 + COL_N2 + 1
            while (i >= 0) {
                if (!t.has(i)) t.fill(i)
                if (!(1 + t.n(i) + rMax * t.d(i) >= 0)) break
                i--
            }
            val lowest = i + 1
            val z = if (lowest > COL_N1 + COL_N2 + 1) Double.POSITIVE_INFINITY
            else max(COL_ZEXACT, if (lowest <= COL_N1) lowest * COL_D1 else COL_Z1 + (lowest - COL_N1) * COL_D2)
            var safe = z
            val v = DoubleArray(2)
            for (h in t.thin) {
                t.exact(h, v)
                if (h > safe && !(1 + v[0] + rMax * v[1] >= 0)) safe = h + COL_D2       // (past that layer, thinner than a step)
            }
            climbSafeFrom[R] = safe
            return safe
        }

        private fun clearance(d: Double): Double {
            var j = 0
            while (j < ds.size - 1 && kotlin.math.abs(ds[j + 1] - d) < kotlin.math.abs(ds[j] - d)) j++
            return if (water[j]) WAVE_CLEARANCE_M else 0.0
        }

        /**
         * The surface that blocks a ray at ground distance d: the basin floor, else the wave crests over water (0 when no column is
         * over water, so the nearest-column search is skipped then)
         */
        private fun surfaceAt(d: Double, floorM: Double, near: NearFloor?): Double {
            val fl = if (near != null && d < near.m) near.floorM else floorM
            return if (fl < 0) fl else fl + (if (anyWater) clearance(d) else 0.0)
        }

        /**
         * How much (rad) the direction of a ray still turns, against the ground's own turning, from height z up out of the air, where it
         * climbs at elevation b (rad). Past the last column and above its levels the air changes only with height, so this depends on z
         * and b alone, and smoothly on b: rays are traced at a few elevations, and the others lie between them. NaN: too near level or
         * straight up for that (trace it).
         */
        private fun skyBend(z: Double, b: Double, R: Double): Double {
            val x = b / DEG / SKY_STEP_DEG
            val first = floor(x).toInt() - SKY_POINTS / 2 + 1
            if (first < 1 || (first + SKY_POINTS - 1) * SKY_STEP_DEG >= 90) return Double.NaN
            val key = tabs[tabs.size - 1].pieces.aboveKey + listOf(R, z)
            val known = synchronized(skyRays) { skyRays.getOrPut(key) { java.util.concurrent.ConcurrentHashMap() } }
            var sum = 0.0
            for (i in first until first + SKY_POINTS) {
                var v = known[i] ?: run {
                    val from = i * SKY_STEP_DEG
                    sky.aim(z, from, R, Double.POSITIVE_INFINITY, null)
                    while (sky.step() && sky.height < PATH_TOP_M) { /* on */ }
                    (if (sky.height >= PATH_TOP_M) sky.angle - sky.distanceM / R - from * DEG else Double.NaN).also { known[i] = it }
                }
                // Lagrange's polynomial
                for (j in first until first + SKY_POINTS) if (j != i) v *= (x - j) / (i - j)
                sum += v
            }
            return sum
        }

        /**
         * The ray integration; see the website file. With [clear], a probe that measures as well: it returns the ray's least clearance
         * above the surface (m), as far as the probe would trace it, negative for a ray that comes down to it (traced on past it until
         * it turns up again or is CLEAR_DEPTH_M below it). Negative exactly where the probe gives NaN, and it changes smoothly with
         * aDeg, so the sea horizon is found in a few rays (seaHorizon).
         * A ray that turns down where the air no longer changes along the way never leaves it (it is symmetric about its highest point),
         * so it is not followed further; with [clear], until it has passed its lowest point after that.
         */
        private fun run(ho: Double, aDeg: Double, R: Double, floorM: Double, probe: Boolean, near: NearFloor? = null, clear: Boolean = false,
                        tolerance: Double = RAY_TOLERANCE): Double {
            // straight up: across every layer squarely, so not bent (and tan b has no value there)
            if (aDeg >= 90) return if (clear) Double.POSITIVE_INFINITY else 0.0
            val zSafe = if (probe || clear) safeHeight(R) else Double.POSITIVE_INFINITY
            val lastTop = tabs[tabs.size - 1].pieces.z.last()
            /** from here on (m) the air and the surface stay the same */
            val evenFrom = max(dLast, near?.m ?: 0.0)
            var least = Double.POSITIVE_INFINITY
            /** the ray's last elevation that wasn't level, and where the last step ended (m) */
            var leaning = aDeg
            var from = 0.0
            var turnedDown = false
            rays.aim(ho, aDeg, R, Double.POSITIVE_INFINITY, near, tolerance)
            while (true) {
                val going = rays.step()
                val c = rays.low - surfaceAt(rays.lowM, floorM, near)
                val z = rays.height
                val b = rays.angle
                if (z.isNaN()) return Double.NaN// lost
                if (clear) {
                    if (c < least) least = c
                    if (least < 0 && (b > 0 || c < -CLEAR_DEPTH_M)) return least
                } else if (c < 0) return Double.NaN
                if (b > 0 && b < 1 && z >= zSafe && rays.distanceM >= dLast) return if (clear) least else 0.0
                if (z >= PATH_TOP_M) return if (clear) least else aDeg - (b - rays.distanceM / R) / DEG
                // at a border of the air above the forecast (its top, or a layer's of the standard atmosphere)
                if (!clear && b > 0 && z >= lastTop && rays.atBorder && rays.distanceM >= dLast) {
                    val bend = skyBend(z, b, R)
                    if (!bend.isNaN()) return aDeg - (b + bend - rays.distanceM / R) / DEG
                }
                if (from >= evenFrom) {
                    if (leaning > 0 && b < 0) turnedDown = true
                    if (turnedDown && (!clear || (leaning < 0 && b > 0))) return if (clear) least else Double.NaN
                }
                if (b != 0.0) leaning = b
                from = rays.distanceM
                // held by a duct all the way round: it never leaves the air
                if (!going) return if (clear) least else Double.NaN
            }
        }

        /** Height at distM of the ray leaving ho at aDeg; -Infinity if it comes down to the floor before it. */
        private fun rayHeightAt(ho: Double, aDeg: Double, R: Double, distM: Double, floorM: Double, near: NearFloor?): Double {
            rays.aim(ho, aDeg, R, distM, near)
            while (true) {
                if (!rays.step()) return if (distM <= RAY_REACH_M && !rays.height.isNaN()) rays.height else Double.NEGATIVE_INFINITY
                if (rays.low < (if (near != null && rays.lowM < near.m) near.floorM else floorM)) return Double.NEGATIVE_INFINITY
            }
        }

        private fun nearCol(z: Double): DoubleArray { val o = DoubleArray(2); columnInto(tabs[0], z, o, 0); return o }

        /** Siblings 1, 2, ...: the same air built again, so each has its own scratch arrays and lazily filled tables. */
        private val siblings = java.util.concurrent.ConcurrentHashMap<Int, Medium>()

        override fun sibling(i: Int): Medium {
            if (i == 0) return this
            // each core builds its own: under one lock they waited for each other's
            return siblings.computeIfAbsent(i) { PathMedium(profiles, givenKey, surfaceLayer, humidity, latitudeDeg) }
        }

        @Synchronized override fun nm1(h: Double) = nearCol(h)[0]
        @Synchronized override fun dndh(h: Double) = nearCol(h)[1]
        @Synchronized override fun refraction(ho: Double, aDeg: Double, R: Double, floorM: Double, near: NearFloor?) = run(ho, aDeg, R, floorM, false, near)
        @Synchronized override fun boundRefraction(ho: Double, aDeg: Double, R: Double, floorM: Double) = run(ho, aDeg, R, floorM, false, tolerance = BOUND_RAY_TOLERANCE)
        override val hasHeightAt get() = true

        @Synchronized
        override fun heightAt(ho: Double, aDeg: Double, R: Double, distM: Double, floorM: Double, near: NearFloor?): Double =
            rayHeightAt(ho, aDeg, R, distM, floorM, near)

        @Synchronized
        override fun maxCurvature(zLo: Double, zHi: Double): Double {
            val v = DoubleArray(2)
            var best = Double.NEGATIVE_INFINITY
            for (t in tabs) {
                var z = max(0.0, zLo)
                while (z <= zHi) { columnInto(t, z, v, 0); best = max(best, -v[1] / (1 + v[0])); z += 2 }
                for (h in thin) if (h >= max(0.0, zLo) && h <= zHi) { columnInto(t, h, v, 0); best = max(best, -v[1] / (1 + v[0])) }
            }
            return best
        }

        private var sharpestBend = Double.NaN

        /** (looked for once) */
        @Synchronized
        override fun sharpest(): Double {
            if (sharpestBend.isNaN()) {
                val v = DoubleArray(2)
                var best = Double.NEGATIVE_INFINITY
                for (t in tabs) for (z in bendingHeights) { columnInto(t, z, v, 0); best = max(best, -v[1] / (1 + v[0])) }
                sharpestBend = best
            }
            return sharpestBend
        }

        /** by band of CURVATURE_BAND_M: the least curvature in it, and the most the refractivity changes along the ground (1/m) */
        private val curvatures = HashMap<Int, DoubleArray>()

        /** Taken over whole bands (a wider range gives a lower, still valid, bound), so that a set's spots mostly ask for the same ones. */
        @Synchronized
        override fun minCurvature(zLo: Double, zHi: Double, steepest: Double): Double {
            // between two columns the field is their linear mix, so the extremes are at the columns
            val lo = floor(zLo / CURVATURE_BAND_M).toInt()
            var vertical = Double.POSITIVE_INFINITY
            var along = 0.0
            for (k in lo until max(ceil(zHi / CURVATURE_BAND_M).toInt(), lo + 1)) {
                val band = curvatures.getOrPut(k) {
                    val v = DoubleArray(4)
                    val least = doubleArrayOf(Double.POSITIVE_INFINITY, 0.0)
                    fun look(at: Double) {
                        for (j in tabs.indices) {
                            columnInto(tabs[j], at, v, 0)
                            least[0] = min(least[0], -v[1] / (1 + v[0]))
                            if (j + 1 < tabs.size) { columnInto(tabs[j + 1], at, v, 2); least[1] = max(least[1], kotlin.math.abs(v[2] - v[0]) / (ds[j + 1] - ds[j])) }
                        }
                    }
                    val from = k * CURVATURE_BAND_M
                    for (h in thin) if (h > from && h < from + CURVATURE_BAND_M) look(h)
                    for (i in 0..(CURVATURE_BAND_M / COL_D1).toInt()) look(from + i * COL_D1)
                    least
                }
                vertical = min(vertical, band[0])
                along = max(along, band[1])
            }
            return vertical - along * steepest
        }

        /** thresholdDip's K by radius: each column's, at bendingHeights */
        private val bendings = HashMap<Double, List<DoubleArray>>()
        /** every COL_D1 from LOWEST_LAND_M to COL_Z1, and the thin layers' */
        private val bendingHeights by lazy {
            (thin.filter { it > LOWEST_LAND_M && it < COL_Z1 } + List(((COL_Z1 - LOWEST_LAND_M) / COL_D1).toInt() + 1) { LOWEST_LAND_M + it * COL_D1 })
                .sorted().toDoubleArray()
        }

        private fun bendingsOf(R: Double): List<DoubleArray> = bendings.getOrPut(R) {
            val v = DoubleArray(2)
            tabs.map { t -> DoubleArray(bendingHeights.size) { i ->
                columnInto(t, bendingHeights[i], v, 0)
                val k = -v[1] / (1 + v[0]) * R
                if (k < 1) k / (1 - k) else Double.POSITIVE_INFINITY
            } }
        }

        /** the last of bendingHeights at or below z */
        private fun bendingIndex(z: Double): Int {
            var lo = 0
            var hi = bendingHeights.size
            while (hi - lo > 1) { val m = (lo + hi) shr 1; if (bendingHeights[m] <= z) lo = m else hi = m }
            return lo
        }

        /**
         * A ray aimed down turns back up at its lowest point, and just under a layer that bends light more than the air beneath it
         * the refraction grows faster than the ray is raised. From Bouguer's invariant c = n r cos(a), with m = n r, k = curvature x R
         * and K = k / (1 - k), the refraction below the eye is 2 x integral of K dm / sqrt(m^2 - c^2). Raising the ray from a to a'
         * (x^2 = a^2 - a'^2) adds at most 2 V x to it, V the sum of K's rises with height below the eye, and takes off at least twice
         * the least K there per degree raised; the air above the eye adds at most its largest K per degree. The ray itself rises by
         * at least x^2 / 2|a|, so the most that can be lost is the largest value of 2 V x - q x^2 / 2|a| for x up to |a|,
         * q = 1 + 2 least K below - largest K above. Each column is taken as if it filled the path.
         */
        @Synchronized
        override fun thresholdDip(zLo: Double, ho: Double, R: Double): Double {
            val rows = bendingsOf(R)
            val from = bendingIndex(zLo)
            val eye = bendingIndex(ho)
            var most = 0.0
            for (K in rows) {
                var rises = 0.0
                var least = K[from]
                var above = 0.0
                for (i in from + 1..eye) { if (K[i] > K[i - 1]) rises += K[i] - K[i - 1]; if (K[i] < least) least = K[i] }
                for (i in eye until K.size) if (K[i] > above) above = K[i]
                val q = 1 + 2 * least - above
                if (!(q > 0) || !rises.isFinite()) return Double.POSITIVE_INFINITY
                most = max(most, if (2 * rises < q) 2 * rises * rises / q else 2 * rises - q / 2)
            }
            return most
        }

        /**
         * [thresholdDip] height by height. A rise dK of K at a height that a ray grazes at angle g below the level adds
         * 2 dK (sqrt(a^2 - g^2) - sqrt(a'^2 - g^2)) (0 for a square below 0) to the refraction of one raised from a to a'. Where several
         * columns apply the largest rise of any, at whichever of their g adds most. rate: what else it can lose per degree raised (the
         * air above the eye), beyond the degree itself.
         */
        @Synchronized
        override fun fallBelow(zLo: Double, ho: Double, R: Double, scale: Double): ((Double, Double) -> Double)? {
            val rows = bendingsOf(R)
            val zs = bendingHeights
            val from = bendingIndex(zLo)
            val eye = bendingIndex(ho)
            var above = 0.0
            var least = Double.POSITIVE_INFINITY
            for (K in rows) {
                for (i in from..eye) if (K[i] < least) least = K[i]
                for (i in eye until K.size) if (K[i] > above) above = K[i]
            }
            val rate = scale * (above - 2 * least) - 1
            if (!rate.isFinite()) return null
            val v = DoubleArray(2)
            val m0 = tabs.map { columnInto(it, ho, v, 0); (1 + v[0]) * (R + ho) }
            // each rise: 2 dK, and the squares (deg^2) of the least and greatest g; up to the step the eye is in
            val last = min(eye + 1, zs.size - 1)
            val dK = DoubleArray(max(0, last - from))
            val g0 = DoubleArray(dK.size)
            val g1 = DoubleArray(dK.size)
            var n = 0
            for (i in from + 1..last) {
                var d = 0.0
                for (K in rows) { val rise = K[i] - K[i - 1]; if (rise > d) d = rise else if (rise.isNaN()) d = Double.POSITIVE_INFINITY }
                if (!(d > 0)) continue
                if (d == Double.POSITIVE_INFINITY) return null
                // (the rise is somewhere between the two heights)
                var lo = Double.POSITIVE_INFINITY
                var hi = 0.0
                for (c in tabs.indices) for (h in i - 1..i) {
                    columnInto(tabs[c], zs[h], v, 0)
                    val g = 2 * max(0.0, 1 - (1 + v[0]) * (R + zs[h]) / m0[c]) / (DEG * DEG)
                    lo = min(lo, g); hi = max(hi, g)
                }
                dK[n] = 2 * scale * d; g0[n] = lo; g1[n] = hi
                n++
            }
            return { a, b ->
                val aa = a * a
                val bb = b * b
                var sum = max(0.0, rate) * (b - a)
                for (i in 0 until n) {
                    val g = min(max(bb, g0[i]), g1[i])
                    if (g < aa) sum += dK[i] * (sqrt(aa - g) - (if (g < bb) sqrt(bb - g) else 0.0))
                }
                sum
            }
        }

        private fun invariantGrid(R: Double): Pair<DoubleArray, List<DoubleArray>> {
            grids[R]?.let { return it }
            val zl = ArrayList<Double>()
            var z = LOWEST_LAND_M
            while (z < COL_Z1) { zl.add(z); z += COL_D1 }
            z = COL_Z1
            while (z <= COL_Z1 + COL_N2 * COL_D2) { zl.add(z); z += COL_D2 }
            val zs = zl.toDoubleArray()
            val v = DoubleArray(2)
            val g = Pair(zs, tabs.map { t -> DoubleArray(zs.size) { k -> columnInto(t, zs[k], v, 0); (1 + v[0]) * (R + zs[k]) } })
            grids[R] = g
            return g
        }

        private fun gridIndex(zs: DoubleArray, h: Double): Int {
            var lo = 0
            var hi = zs.size - 1
            if (h <= zs[0]) return 0
            if (h >= zs[hi]) return hi
            while (hi - lo > 1) { val k = (lo + hi) shr 1; if (zs[k] <= h) lo = k else hi = k }
            return lo
        }

        @Synchronized
        override fun trapLimit(ho: Double, aDeg: Double, R: Double): Double? {
            val (zs, ms) = invariantGrid(R)
            val cosA = cos(aDeg * DEG)
            var top: Double? = null
            for (m in ms) {
                val k0 = min(gridIndex(zs, ho), zs.size - 2)
                val m0 = m[k0] + (m[k0 + 1] - m[k0]) * (ho - zs[k0]) / (zs[k0 + 1] - zs[k0])
                val c = m0 * cosA
                var i = gridIndex(zs, ho)
                if (aDeg < 0) while (i > 0 && m[i - 1] >= c) i--
                var mMin = Double.POSITIVE_INFINITY
                for (k in i until m.size - 1) if (m[k + 1] < m[k] && m[k + 1] < mMin) mMin = m[k + 1]
                val cMax = if (aDeg < 0) m0 else c
                if (mMin < cMax) {
                    val lim = acos(min(1.0, mMin / m0)) / DEG
                    top = max(top ?: Double.NEGATIVE_INFINITY, lim)
                }
            }
            return top
        }

        @Synchronized
        override fun seaHorizon(ho: Double, R: Double, floorM: Double, near: NearFloor?): Double {
            // With [near] (see NearFloor) the surface beyond near.m can be above the eye: the lowest ray is then the one that
            // climbs over it at near.m.
            if (ho <= floorM && near == null) return 0.0
            // Each ray's least clearance above the surface (see run: negative for one that reaches it), and a direction already
            // traced isn't traced again (the bracket loops end on one)
            val seen = HashMap<Double, Double>()
            fun clr(a: Double): Double = seen.getOrPut(a) { run(ho, a, R, floorM, true, near, true) }
            fun blocked(a: Double) = !(clr(a) >= 0)
            // bracket around the estimate for an atmosphere like the observer's column, widening if needed
            // (over a surface above the eye: the geometric angle to it at near.m)
            val n0 = 1 + nearCol(floorM)[0]
            val no = 1 + nearCol(ho)[0]
            val above = ho <= floorM
            val est = if (above) geometricElevation(ho, floorM, near!!.m, R)
            else -acos(min(1.0, n0 * (R + floorM) / (no * (R + ho)))) / DEG
            val geo = if (above) 0.0 else acos((R + floorM) / (R + ho)) / DEG
            var lo = est - 0.005
            var hi = est + 0.005
            while (blocked(hi) && hi < max(0.5, est + 1)) { lo = hi; hi += 0.1 }
            while (!blocked(lo) && lo > -2 * geo - 1) { hi = lo; lo -= 0.1 }
            if (!blocked(lo)) return lo // nothing reaches the surface
            // Narrowed to 1e-5 deg (0.04", far below anything visible) by false position on the clearance, which is nearly linear
            // in the angle there (the Illinois variant: an end that stays put has its value halved, so both ends close in), kept
            // 0.45e-5 deg inside the bracket so its last step straddles the edge. Bisection on blocked / clear took ~10 rays from
            // the bracket; this takes ~3-4.
            val tol = 0.45e-5
            var glo = clr(lo)
            var ghi = clr(hi)
            var side = 0
            var it = 0
            while (it < 60 && hi - lo > 1e-5) {
                var m = if (glo.isFinite() && ghi.isFinite() && ghi != glo) hi - ghi * (hi - lo) / (ghi - glo) else (lo + hi) / 2
                m = min(hi - tol, max(lo + tol, m))
                if (!(m > lo && m < hi)) m = (lo + hi) / 2
                if (blocked(m)) { lo = m; glo = clr(m); if (side < 0) ghi /= 2; side = -1 }
                else { hi = m; ghi = clr(m); if (side > 0) glo /= 2; side = 1 }
                it++
            }
            // Within ~1e-6 deg of the edge a ray's steps can fall either side of its lowest point, so clear and blocked directions
            // alternate there. The horizon and the ray 1e-7 deg above it (where the refraction table starts) must both be clear,
            // or no refraction can be had for it.
            var aHit = hi + 1e-7
            for (i in 0 until 50) { if (!blocked(aHit) && !blocked(aHit + 1e-7)) break; aHit += 1e-6 }
            if (!warmWater || floorM < 0) return aHit
            fun trueAlt(a: Double): Double { val x = run(ho, a, R, 0.0, false); return if (x.isNaN()) Double.POSITIVE_INFINITY else a - x }
            val span = 0.6
            val n = 16
            val asArr = DoubleArray(n) { aHit + span * (it.toDouble() / (n - 1)).pow(2) }
            val vs = DoubleArray(n) { trueAlt(asArr[it]) }
            var k = 0
            for (i in 1 until n) if (vs[i] < vs[k]) k = i
            if (k == 0) return aHit
            var a = asArr[k - 1]
            var b = asArr[min(k + 1, n - 1)]
            val gr = (sqrt(5.0) - 1) / 2
            var c = b - gr * (b - a)
            var d = a + gr * (b - a)
            var fc = trueAlt(c)
            var fd = trueAlt(d)
            for (i in 0 until 14) {
                if (fc < fd) { b = d; d = c; fd = fc; c = b - gr * (b - a); fc = trueAlt(c) }
                else { a = c; c = d; fc = fd; d = a + gr * (b - a); fd = trueAlt(d) }
            }
            return (a + b) / 2
        }
    }

    /** The common interface over a 1D atmosphere. */
    @JvmStatic
    fun mediumOf(atm: Atmosphere): Medium = object : Medium {
        override val key = atm.key
        override fun nm1(h: Double) = atm.nm1(h)
        override fun dndh(h: Double) = atm.dndh(h)
        override fun minCurvature(zLo: Double, zHi: Double, steepest: Double): Double {
            var least = -atm.dndh(zHi)
            var z = zLo
            while (z < zHi) { least = min(least, -atm.dndh(z)); z += COL_D1 }
            return least
        }
        // A surface above the eye from near.m out (NearFloor): no ray aimed down clears it, and the lowest that does is the
        // one-curvature estimate of the climb to it at near.m (as this air's terrain points are, see terrainElevation). One below
        // the eye: its own tangent ray (beyond near.m but for an eye within ~0.1 m of it).
        override fun refraction(ho: Double, aDeg: Double, R: Double, floorM: Double, near: NearFloor?): Double =
            if (near != null && ho <= floorM) (if (aDeg < 0) Double.NaN else rayRefraction(atm, ho, aDeg, R, 600, near.floorM))
            else rayRefraction(atm, ho, aDeg, R, 600, floorM)
        override fun seaHorizon(ho: Double, R: Double, floorM: Double, near: NearFloor?): Double {
            if (near == null || ho > floorM) return seaHorizonAltitude(atm, ho, R, floorM)
            val chord = hypot(near.m, (R + floorM) * cos(near.m / R) - (R + ho))
            return geometricElevation(ho, floorM, near.m, R) + terrestrialRefraction(this, ho, floorM, chord)
        }
    }

    /**
     * The medium for a spec (the standard atmosphere when null). [latitudeDeg] sets only the gravity, and is taken to the 0.01 deg
     * the media's keys give it: a vantage set's spots then share one air (built once, and the tables keyed by it don't depend on
     * which spot came first). Within 0.005 deg gravity changes by less than 1 part in 2 million (its whole change from equator to
     * pole is 0.5 %).
     */
    @JvmStatic
    fun atmosphereFromSpec(heightM: Double, spec: AtmosphereSpec?, surfaceLayer: Boolean = false, humidity: Boolean = false, latitudeDeg: Double = Double.NaN): Medium {
        @Suppress("NAME_SHADOWING")
        val latitudeDeg = if (latitudeDeg.isFinite()) Math.round(latitudeDeg * 100) / 100.0 else latitudeDeg
        return when (spec) {
            null -> mediumOf(createAtmosphere(ISA_T0 - 273.15, 1013.25, 0.0))
            is PathAir -> synchronized(spec) {
                val cacheKey = "$surfaceLayer|$humidity|$latitudeDeg"
                (spec.media[cacheKey]?.get() ?: createPathAtmosphere(spec.path, spec.key, surfaceLayer, humidity, latitudeDeg)
                    .also { spec.media[cacheKey] = java.lang.ref.WeakReference(it) }).also { PathAir.touch(it) }
            }
            is SurfaceAir -> {
                val h = spec.heightM ?: heightM
                val e = if (humidity) vapourPressureMb(spec.temperatureC, spec.dewPointC, spec.relativeHumidity) else 0.0
                mediumOf(createAtmosphere(spec.temperatureC, spec.pressureMb ?: standardPressure(h), h, if (e.isFinite()) e else 0.0, latitudeDeg))
            }
        }
    }

    // ------------------------------------------------------------------------------------------------
    // Earth radius of curvature (WGS84)
    // ------------------------------------------------------------------------------------------------
    private const val WGS84_A_KM = 6378.137
    private const val WGS84_B_KM = 6356.7523142
    private const val WGS84_E2 = 1 - (WGS84_B_KM * WGS84_B_KM) / (WGS84_A_KM * WGS84_A_KM)

    /** Radius of curvature of the WGS84 ellipsoid (km) at a geodetic latitude, in the given azimuth (Euler's formula). */
    @JvmStatic
    @JvmOverloads
    fun earthRadiusAtLatitude(latitudeDeg: Double, azimuthDeg: Double = 90.0): Double {
        val sinLat = sin(latitudeDeg * DEG)
        val w = 1 - WGS84_E2 * sinLat * sinLat
        val N = WGS84_A_KM / sqrt(w)
        val M = WGS84_A_KM * (1 - WGS84_E2) / (w * sqrt(w))
        val az = azimuthDeg * DEG
        return 1 / (cos(az).pow(2) / M + sin(az).pow(2) / N)
    }

    // ------------------------------------------------------------------------------------------------
    // Climate helper (ChaiTables' sunrise = mean daily minimum, sunset = mean daily temperature)
    // ------------------------------------------------------------------------------------------------
    private val MID_MONTH_DOY = doubleArrayOf(15.5, 45.0, 74.5, 105.0, 135.5, 166.0, 196.5, 227.5, 258.0, 288.5, 319.0, 349.5)

    /** 12 monthly values (assigned to mid-month) interpolated to a day of year, wrapping around the year. */
    @JvmStatic
    fun interpolateMonthly(values: DoubleArray, doy: Double): Double {
        for (i in 0 until 12) {
            val a = MID_MONTH_DOY[i]
            val b = if (i < 11) MID_MONTH_DOY[i + 1] else MID_MONTH_DOY[0] + 365
            val d = if (doy < MID_MONTH_DOY[0]) doy + 365 else doy
            if (d in a..b) return values[i] + (values[(i + 1) % 12] - values[i]) * (d - a) / (b - a)
        }
        return values[0]
    }

    /** Monthly climate normals: sunrise uses the mean daily minimum, sunset the mean temperature (ChaiTables). */
    class MonthlyNormals(
        val minC: DoubleArray, val meanC: DoubleArray, val pressureMb: Double? = null, val heightM: Double? = null,
        val sunriseDewC: DoubleArray? = null, val sunsetDewC: DoubleArray? = null,
    )

    @JvmStatic
    fun monthlyClimate(normals: MonthlyNormals): ClimatologyProvider {
        require(normals.minC.size == 12 && normals.meanC.size == 12) { "minC and meanC need 12 monthly values" }
        return object : ClimatologyProvider {
            override fun airFor(date: LocalDate, event: SolarEvent, geo: GeoLocation): AtmosphereSpec {
                val doy = date.dayOfYear.toDouble()
                val dew = if (event.isRising) normals.sunriseDewC else normals.sunsetDewC
                return SurfaceAir(
                    temperatureC = interpolateMonthly(if (event.isRising) normals.minC else normals.meanC, doy),
                    pressureMb = normals.pressureMb, heightM = normals.heightM,
                    dewPointC = if (dew != null && dew.size == 12 && dew.all { it.isFinite() }) interpolateMonthly(dew, doy) else null,
                    source = "normals",
                )
            }
        }
    }

    /**
     * Combine providers: each is asked in turn and the first answer that can be real air is used. An answer the guardrails
     * refuse, or air more than 45 C from the place's normal (when a climatology provider is in the chain; else from the
     * refraction server's climate envelope for the place, [ClimateEnvelope]), passes on.
     */
    @JvmStatic
    fun chainProviders(vararg providers: AtmosphereProvider?): AtmosphereProvider {
        val list = providers.filterNotNull()
        val climate = list.firstOrNull { it is ClimatologyProvider }
        return object : AtmosphereProvider {
            override val monthly: AtmosphereProvider? = climate ?: list.firstNotNullOfOrNull { it.monthly }
            override fun visibleAir(date: LocalDate, event: SolarEvent) = list.firstNotNullOfOrNull { it.visibleAir(date, event) }
            override fun airFor(date: LocalDate, event: SolarEvent, geo: GeoLocation): AtmosphereSpec? {
              for (p in list) {
                val spec = p.airFor(date, event, geo) ?: continue
                val source = (spec as? SurfaceAir)?.source ?: (spec as? PathAir)?.source ?: "provider"
                val problem = AtmosphereGuard.specProblem(spec)
                if (problem != null) { AtmosphereGuard.report("$source for $date $event: $problem"); continue }
                if (p !== climate) {
                    // the place's normal when the chain has one, else the server's climate envelope for the place
                    val normal = if (climate != null) AtmosphereGuard.groundTemperature(climate.airFor(date, event, geo)) else Double.NaN
                    val anomaly = AtmosphereGuard.anomalyProblem(spec, date, geo, normal)
                    if (anomaly != null) { AtmosphereGuard.report("$source for $date $event: $anomaly"); continue }
                }
                return spec
              }
              return null
            }
        }
    }
}
