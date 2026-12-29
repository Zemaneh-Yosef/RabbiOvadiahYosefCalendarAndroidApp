package com.ej.rovadiahyosefcalendar.classes.royzmanim

import android.util.Log
import com.ej.rovadiahyosefcalendar.classes.Calculations
import com.kosherjava.zmanim.util.AstronomicalCalculator
import com.kosherjava.zmanim.util.GeoLocation
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.DoubleAccumulator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * KosherJava's SPA calculator with the accuracy corrections of the website's royzmanim-spa-corrections.js (a port of it):
 *
 *  1. Refraction constant 34.478885263888294' (Calendrical Calculations') instead of 34'.
 *  2. Elevation model ('physical', default): the dip and horizon-ray refraction from Sweer's (1938) ray equations in a
 *     standard atmosphere instead of KosherJava's geometric acos(R / (R + h)). Sea-level results are unchanged.
 *  3. Earth radius: the WGS84 radius of curvature along the line of sight ([configureForLocation]).
 *  5. Optional solar radius in km ([setSolarRadiusKm]).
 *  6. Optional ray-traced refraction for the actual air ([setAtmosphereProvider]): the whole horizon depression is traced
 *     through van der Werf's modified US1976 atmosphere anchored to the supplied temperature and pressure.
 *  7. Optional visible sunrise / sunset over a terrain horizon ([getVisibleSunrise] / [getVisibleSunset]), every point of the
 *     limb tested against the profile at its own azimuth, DEM points traced through the same air.
 *  8. Optional air that varies along the path (weather-model profiles, [PathAir]).
 *  9. Observers below sea level (the eye's real height from the HorizonSet).
 * 10. Optional water vapour ([setHumidity]).
 * 11. The Sun's apparent place: VSOP87D with 412 terms, IAU 2000B nutation, the VSOP87-to-FK5 correction, IAU 2006
 *     precession and sidereal time, Delta-T from IERS measurements and the Earth's rotation from UT1. Computed once per day
 *     and interpolated between the five nearest days (Meeus 3.8).
 * 12. A result cache, keyed also by the air the provider gives for the date and event; every setter clears it.
 * 13. Elevated sunrise and sunset over a raised base (ON by default, as on the website; [setRefractionAtRealHeights] (false)
 *     for the old behaviour). The GeoLocation's horizon
 *     elevations (setHorizonElevationAtSunrise / AtSunset) give the height of the land the horizon lies on, and KosherJava passes
 *     only the observer's height above it. Treating that land as if it were at sea level, in sea-level air, bends the Sun's light
 *     by its sea-level amount however high the land is (on a plain at 1600 m the elevated sunset came ~25 s after the visible
 *     sunset over the same plain). Now the horizon depression is traced from the eye at its real height down to the base at its
 *     own, in the same air: the provider's, or without one the ISA trace scaled so the sea-level horizon refraction is the 34.48',
 *     added to the Sweer model as a correction (the trace at the real heights minus the trace with the base at sea level), so a
 *     base at sea level (or no horizon elevation set) gives exactly the result of before. Sea-level times are unchanged.
 *     A provider's air without a heightM is taken at the observer's real height, not at the height above the base.
 * 14. The base level ([getBaseLevel], [getBaseLevelFromSet]; the website's getBaseLevel, ROYZmanim.js baseLevelDay): the height
 *     of the level surface whose horizon is seen at the angle the land's horizon is, from the refraction server's base
 *     candidates (the mountain-free surface's points in the Sun's direction). ROZmanimCalendar sets it as the horizon elevation
 *     of its elevated sunrise and sunset (item 13).
 *
 * Depression-angle zmanim (16.04 degrees, 7.165 degrees) are untouched by 1-10, as in KosherJava.
 */
class ROYSPACalculator @JvmOverloads constructor(
    refractionArcmin: Double = ROY_REFRACTION_ARCMIN,
    private val elevationModel: ElevationModel = ElevationModel.PHYSICAL,
) : AstronomicalCalculator() {

    enum class ElevationModel { PHYSICAL, KOSHERJAVA }

    private var solarRadiusScale = 1.0
    @Volatile private var atmosphereProvider: AtmosphereProvider? = null
    private var seaSurfaceLayer = false
    private var humidity = false
    private var terrainRays = true
    /** The cores a visible sunrise's rays are shared out among (1: this thread only; the result is the same). */
    @Volatile var parallelism: Int = Runtime.getRuntime().availableProcessors()
    /** Leave out a vantage spot that cannot beat the best one found ([fromSet]); false (tests): trace every one, for the same time. */
    internal var skipSpots = true
    private var terrainImages = Refraction.ImageSearch.OFF
    private var earlySunImages = false
    private var applyDeltaT = true
    private var deltaTOverride: Double? = null
    private var pressure = 1013.25
    private var temperature = 10.0
    /** Trace the elevated sunrise at the real heights of the eye and the base (header, item 13); on by default. */
    private var realHeights = true
    /** weight the inversion correction by night length and horizon height; false: the hard rule (see [setInversionRamp]) */
    private var inversionRamp = true

    private val horizonCache = lru<String, DoubleArray>(256)
    private val refrTableCache = lru<String, RefractionLadder>(128)
    private val thresholdCache: MutableMap<HorizonProfile, MutableMap<String, Thresholds>> = Collections.synchronizedMap(WeakHashMap())
    private val sunNodes = lru<String, DoubleArray>(32)
    private val sunDays = lru<String, DoubleArray>(16)
    private val resultCache = lru<String, Double>(512)
    /** The base levels found (item 14), by date, event, place and horizon set; a one-element list so "none" is kept too. */
    private val baseLevelCache = lru<String, List<SetBaseLevel?>>(256)

    init {
        refraction = refractionArcmin / 60
    }

    // ---------------------------------------------------------------------------------------- settings

    /** Include water vapour wherever the atmosphere data carry humidity. Off by default (a few seconds at most). */
    fun setHumidity(on: Boolean) { humidity = on; clearResultCache() }
    fun getHumidity() = humidity
    /** Trace the ray to each DEM horizon point through a path atmosphere (default on). */
    fun setTerrainRayTracing(on: Boolean) { terrainRays = on; clearResultCache() }
    /** Let the Sun be seen first through a ray over cold water bent more than the horizon ray. Off by default. */
    fun setEarlySunImages(on: Boolean) { earlySunImages = on; clearResultCache() }
    /** How a ridge seen through a duct is handled; OFF (default) keeps the first solution. */
    fun setTerrainImageSearch(mode: Refraction.ImageSearch) { terrainImages = mode; clearResultCache() }
    /** Model the sea surface layer over water in path profiles. Off by default: unvalidated. */
    fun setSeaSurfaceLayer(on: Boolean) { seaSurfaceLayer = on; clearResultCache() }
    fun setApplyDeltaT(on: Boolean) { applyDeltaT = on; clearResultCache() }
    fun isApplyDeltaT() = applyDeltaT
    fun setDeltaTOverride(seconds: Double?) { deltaTOverride = seconds; clearResultCache() }
    fun getDeltaTOverride() = deltaTOverride
    /**
     * Trace the elevated sunrise and sunset at the real heights of the eye and of the horizon elevation set on the GeoLocation
     * (header, item 13; default true, as on the website). false: as if that land were at sea level, in sea-level air.
     */
    fun setRefractionAtRealHeights(on: Boolean) { realHeights = on; clearResultCache() }
    fun isRefractionAtRealHeights() = realHeights
    /**
     * The form of the visible sunrise's inversionCorrection (the website's setInversionRamp). On (default): 15 s times a weight
     * that ramps from 0 to 1 as the night grows from 12.5 to 13.5 h, times one that ramps from 0 to 1 as the horizon where the
     * Sun rises goes from 0.1 deg above level to 0.1 deg below. Off: Keller & Hall's hard switch (night over 13 h and a horizon
     * within 0.01 deg of level), which moves the sunrise by the whole 15 s across a day's change in night length.
     */
    fun setInversionRamp(on: Boolean) { inversionRamp = on; clearResultCache() }
    fun isInversionRamp() = inversionRamp
    /** SPA's own refraction for getSolarElevation (not used for sunrise / sunset). */
    fun setPressure(mb: Double) { pressure = mb }
    fun setTemperature(c: Double) { temperature = c }

    override fun setRefraction(refraction: Double) { super.setRefraction(refraction); clearResultCacheSafe() }
    override fun setEarthRadius(earthRadius: Double) { super.setEarthRadius(earthRadius); clearResultCacheSafe() }
    override fun setSolarRadius(solarRadius: Double) { super.setSolarRadius(solarRadius); clearResultCacheSafe() }

    // the superclass constructor calls setters before the caches exist
    @Suppress("SENSELESS_COMPARISON")
    private fun clearResultCacheSafe() { if (resultCache != null) clearResultCache() }

    // KosherJava 3.1.0 keeps its own result cache in AstronomicalCalculator (keyed by date and place only): clear it too, since
    // these settings change the results for the same date and place
    public override fun clearResultCache() {
        synchronized(resultCache) { resultCache.clear() }
        @Suppress("SENSELESS_COMPARISON")
        if (baseLevelCache != null) synchronized(baseLevelCache) { baseLevelCache.clear() }
        super.clearResultCache()
    }

    override fun getCalculatorName() = "Solar Position Algorithm (ROYZmanim corrections)"

    /** Sets the per-latitude Earth radius (radius of curvature, east-west). Call when the location changes. */
    @JvmOverloads
    fun configureForLocation(geoLocation: GeoLocation, azimuthDeg: Double = 90.0) {
        setEarthRadius(Refraction.earthRadiusAtLatitude(geoLocation.latitude, azimuthDeg))
    }

    /** Use the actual air at sunrise / sunset instead of the 34.48' average; null to remove. */
    fun setAtmosphereProvider(provider: AtmosphereProvider?) { atmosphereProvider = provider; clearResultCache() }
    fun getAtmosphereProvider() = atmosphereProvider
    /**
     * The air a reading of the three-second rule is computed in ([readSunrise]), on the threads that compute it only: others may be
     * reading this calculator's times meanwhile.
     */
    private class ReadingAir(val provider: AtmosphereProvider?)
    private val readingAir = ThreadLocal<ReadingAir?>()
    private fun airNow(): AtmosphereProvider? { val own = readingAir.get(); return if (own != null) own.provider else atmosphereProvider }

    /** A solar radius other than the table's 696,000 km basis (e.g. 695,700); null = table. */
    fun setSolarRadiusKm(km: Double?) { solarRadiusScale = if (km == null) 1.0 else km / 696000; clearResultCache() }

    override fun getApparentSolarRadius(localDate: LocalDate?): Double = super.getApparentSolarRadius(localDate) * solarRadiusScale

    // ---------------------------------------------------------------------------------------- sunrise / sunset

    override fun getUTCSunrise(localDate: LocalDate, geoLocation: GeoLocation, zenith: Double, adjustForElevation: Boolean) =
        cachedRiseSet(localDate, geoLocation, zenith, adjustForElevation, SolarEvent.SUNRISE, true)

    override fun getUTCSunset(localDate: LocalDate, geoLocation: GeoLocation, zenith: Double, adjustForElevation: Boolean) =
        cachedRiseSet(localDate, geoLocation, zenith, adjustForElevation, SolarEvent.SUNSET, true)

    private fun cachedRiseSet(date: LocalDate, geo: GeoLocation, zenith: Double, adjust: Boolean, event: SolarEvent, useProvider: Boolean): Double {
        val provider = if (useProvider) airNow() else null
        // the observer's height above this event's horizon (KosherJava: the elevation less the horizon elevation set for it)
        val elevation = if (!adjust) 0.0 else if (event == SolarEvent.SUNRISE) geo.sunriseElevation else geo.sunsetElevation
        var key = "$date|${geo.latitude}|${geo.longitude}|${geo.elevation}|$elevation|$zenith|$adjust|$event|${earthRadius}|${refraction}|$solarRadiusScale|$applyDeltaT|$deltaTOverride|$humidity|$seaSurfaceLayer|$realHeights"
        if (zenith == GEOMETRIC_ZENITH && elevationModel == ElevationModel.PHYSICAL && provider != null) key += "|" + airKey(safeAir(provider, date, event, geo))
        synchronized(resultCache) { resultCache[key] }?.let { return it }
        val adjusted = adjustZenith(zenith, elevation, date, event, geo, provider, adjust)
        var riseSet = solveRiseSet(date, geo, adjusted, event)
        if (!riseSet.isNaN()) {
            riseSet /= 60
            riseSet = (riseSet % 24 + 24) % 24
        }
        synchronized(resultCache) { resultCache[key] = riseSet }
        return riseSet
    }

    private fun safeAir(provider: AtmosphereProvider, date: LocalDate, event: SolarEvent, geo: GeoLocation): AtmosphereSpec? = try {
        provider.airFor(date, event, geo)
    } catch (e: Exception) {
        Log.e(TAG, "Atmosphere provider failed", e)
        null
    }

    /** The atmosphere for an event, or null when the default (34.48' + Sweer) model applies. */
    private fun atmosphereFor(date: LocalDate?, event: SolarEvent?, geo: GeoLocation?, heightM: Double, provider: AtmosphereProvider? = airNow(), ofSet: Boolean = false): Medium? =
        checkedAir(date, event, geo, provider, ofSet)?.let { Refraction.atmosphereFromSpec(heightM, it, seaSurfaceLayer, humidity, geo!!.latitude) }

    /**
     * The provider's air for the event, if it passes the checks; null: the default model. [ofSet]: for a horizon set's visible sunrise
     * or sunset, whose own air is used where the provider has it.
     */
    private fun checkedAir(date: LocalDate?, event: SolarEvent?, geo: GeoLocation?, provider: AtmosphereProvider? = airNow(), ofSet: Boolean = false): AtmosphereSpec? {
        if (provider == null || date == null || event == null || geo == null) return null
        if (ofSet) provider.visibleAir(date, event)?.let { if (AtmosphereGuard.specProblem(it) == null && AtmosphereGuard.anomalyProblem(it, date, geo) == null) return it }
        val spec = safeAir(provider, date, event, geo) ?: return null
        // a provider set without chainProviders gets the climate check too (never tighter than the normal's)
        val problem = AtmosphereGuard.specProblem(spec) ?: AtmosphereGuard.anomalyProblem(spec, date, geo)
        if (problem != null) { AtmosphereGuard.report("$date $event: $problem"); return null }
        return spec
    }

    /** Dip and refraction of the ray grazing a level surface floorM metres above sea level, seen from heightM. */
    private fun rayTracedHorizon(atm: Medium, heightM: Double, floorM: Double = 0.0): DoubleArray {
        val R = earthRadius * 1000
        val key = atm.key + "|" + heightM + "|" + floorM + "|" + R
        synchronized(horizonCache) { horizonCache[key] }?.let { return it }
        val v = try {
            val dip = -atm.seaHorizon(heightM, R, floorM)
            // nudge just above the grazing ray so the tracer does not register it as reaching the surface
            doubleArrayOf(dip, atm.refraction(heightM, -dip + (if (heightM > floorM) 1e-7 else 0.0), R, floorM))
        } catch (e: RayWorkException) {
            AtmosphereGuard.report("horizon from $heightM m: ${e.message}")
            doubleArrayOf(Double.NaN, Double.NaN)// the standard horizon instead, as for other air that gives none
        }
        synchronized(horizonCache) { horizonCache[key] = v }
        return v
    }

    /** Observed dip of the sea horizon in degrees for an observer elevationMeters above it. */
    fun getObservedDip(elevationMeters: Double) = Refraction.sweerHorizon(elevationMeters, 0.0, earthRadius * 1000)[0]

    /**
     * Total depression of the Sun's upper limb below the geometric horizon, excluding the solar radius, degrees: observed dip
     * plus the horizon ray's refraction. Ray traced with an atmosphere; without, the 34.48' constant scaled by Sweer's ratio.
     */
    @JvmOverloads
    fun getHorizonDepression(elevationMeters: Double, atmosphere: Medium? = null): Double {
        val h0 = max(0.0, elevationMeters)
        if (atmosphere != null) {
            val r = rayTracedHorizon(atmosphere, h0)
            val total = r[0] + r[1]
            // never let odd weather data take sunrise / sunset away: fall back to the default model
            if (total.isFinite()) return total
        }
        val h = Refraction.sweerHorizon(h0, 0.0, earthRadius * 1000)
        return h[0] + refraction * h[1]
    }

    private fun adjustZenith(zenith: Double, elevation: Double, date: LocalDate?, event: SolarEvent?, geo: GeoLocation?, provider: AtmosphereProvider?, adjusting: Boolean = false): Double {
        if (zenith != GEOMETRIC_ZENITH) return zenith
        val radius = if (isUseApparentSolarRadius && date != null) getApparentSolarRadius(date) else solarRadius
        if (elevationModel == ElevationModel.KOSHERJAVA) {
            return zenith + radius + refraction + Math.toDegrees(acos(earthRadius / (earthRadius + elevation / 1000)))
        }
        // Negative elevations (e.g. Dead Sea) are treated as sea level: the horizon model needs height >= 0.
        val heightM = if (elevation.isFinite()) max(0.0, elevation) else 0.0
        // the eye's real height (header, item 13); without a GeoLocation, the height above the base
        val eyeElevation = geo?.elevation ?: Double.NaN
        val eyeM = if (eyeElevation.isFinite()) max(max(0.0, eyeElevation), heightM) else heightM
        val atm = atmosphereFor(date, event, geo, eyeM, provider)
        var depression = Double.NaN
        if (realHeights && adjusting && eyeM > heightM) {
            // the base, eyeM - heightM above sea level: trace from the eye down to it
            val baseM = eyeM - heightM
            if (atm != null) {
                val r = rayTracedHorizon(atm, eyeM, baseM)
                depression = r[0] + r[1]
            }
            if (!depression.isFinite()) {
                // standard air: the Sweer model, corrected by the ISA trace at the real heights against the same trace with the
                // base at sea level, the refraction scaled as the visible sunrise scales it
                val isa = Refraction.atmosphereFromSpec(0.0, null)
                val R = earthRadius * 1000
                val k = "isa0|$R"
                val isa0 = synchronized(horizonCache) { horizonCache[k] } ?: doubleArrayOf(0.0, isa.refraction(0.0, 0.0, R)).also { synchronized(horizonCache) { horizonCache[k] = it } }
                val scale = refraction / isa0[1]
                val real = rayTracedHorizon(isa, eyeM, baseM)
                val sea = rayTracedHorizon(isa, heightM, 0.0)
                depression = getHorizonDepression(heightM, null) + (real[0] - sea[0]) + scale * (real[1] - sea[1])
            }
        } else {
            depression = getHorizonDepression(heightM, atm)
        }
        return zenith + radius + depression
    }

    // KosherJava 3.0's SPACalculator solver, with 3.1's bracketing fallback where the closed-form guess fails
    private fun solveRiseSet(localDate: LocalDate, geo: GeoLocation, adjustedZenith: Double, event: SolarEvent): Double {
        val jdDay = julianDay(localDate)
        val lonWest = -geo.longitude
        val lat = geo.latitude
        val elevation = geo.elevation
        val noonMin = solveNoonMidnight(jdDay, lonWest, true)
        val declNoon = solarCoords(jdDay + noonMin / 1440.0)[1]
        val eot = equationOfTime(jdDay + noonMin / 1440.0)
        val cosH0 = (cosD(adjustedZenith) - sinD(lat) * sinD(declNoon)) / (cosD(lat) * cosD(declNoon))
        if (cosH0 < -1.0 || cosH0 > 1.0) return bracketRiseSet(jdDay, lat, geo.longitude, elevation, adjustedZenith, event)
        val h0 = Math.toDegrees(acos(cosH0))
        val signed = if (event == SolarEvent.SUNRISE) h0 else -h0
        val guess = 720 + 4 * (lonWest - signed) - eot
        var t0 = guess
        var t1 = guess + 0.5
        var f0 = topocentricTrueZenith(jdDay + t0 / 1440.0, lat, geo.longitude, elevation) - adjustedZenith
        var f1 = topocentricTrueZenith(jdDay + t1 / 1440.0, lat, geo.longitude, elevation) - adjustedZenith
        var minSlope = abs((f1 - f0) / (t1 - t0))
        var i = 0
        while (i < 12 && abs(f1) > 1e-9) {
            val denom = f1 - f0
            if (denom == 0.0) break
            minSlope = min(minSlope, abs(denom / (t1 - t0)))
            val t2 = t1 - f1 * (t1 - t0) / denom
            t0 = t1; f0 = f1; t1 = t2
            f1 = topocentricTrueZenith(jdDay + t1 / 1440.0, lat, geo.longitude, elevation) - adjustedZenith
            i++
        }
        val window = riseSetWindowMinutes(geo.longitude, event)
        val inWindow = if (event == SolarEvent.SUNRISE) t1 > window[0] && t1 <= window[1] else t1 >= window[0] && t1 < window[1]
        return if (inWindow && abs(f1) <= 1e-4 && minSlope >= 0.02) t1 else bracketRiseSet(jdDay, lat, geo.longitude, elevation, adjustedZenith, event)
    }

    private fun riseSetWindowMinutes(longitude: Double, event: SolarEvent): DoubleArray {
        val n = (if (event == SolarEvent.SUNRISE) -6 else 6) - longitude / 15
        return doubleArrayOf(n * 60, (n + 24) * 60)
    }

    /** Scan the day's window for the first crossing of the zenith in the event's direction, then bisect. NaN if none. */
    private fun bracketRiseSet(jdDay: Double, lat: Double, lon: Double, elevation: Double, zenith: Double, event: SolarEvent): Double {
        val w = riseSetWindowMinutes(lon, event)
        val dir = if (event == SolarEvent.SUNRISE) 1 else -1
        val target = sin(Math.toRadians(90 - zenith))
        fun f(minutes: Double) = dir * (sin(Math.toRadians(topocentric(jdDay + minutes / 1440, lat, lon, elevation)[0])) - target)
        val step = 6.0
        var prevT = w[0]
        var prev = f(prevT)
        var t = w[0] + step
        while (t <= w[1]) {
            val cur = f(t)
            if (prev < 0 && cur >= 0) {
                var a = prevT
                var b = t
                while (b - a > 1e-6) { val m = (a + b) / 2; if (f(m) < 0) a = m else b = m }
                return b
            }
            prev = cur; prevT = t
            t += step
        }
        return Double.NaN
    }

    override fun getUTCNoon(localDate: LocalDate, geoLocation: GeoLocation): Double {
        val noon = solveNoonMidnight(julianDay(localDate), -geoLocation.longitude, true) / 60
        return (noon % 24 + 24) % 24
    }

    override fun getUTCMidnight(localDate: LocalDate, geoLocation: GeoLocation): Double {
        val midnight = solveNoonMidnight(julianDay(localDate), -geoLocation.longitude, false) / 60
        return (midnight % 24 + 24) % 24
    }

    private fun solveNoonMidnight(julianDay: Double, lonWest: Double, noon: Boolean): Double {
        val lonEast = -lonWest
        val targetHourAngle = if (noon) 0.0 else 180.0
        var dayFraction = (if (noon) 0.5 else 1.0) - lonEast / 360.0
        for (i in 0 until 3) {
            val sc = solarCoords(julianDay + dayFraction)
            val hourAngle = ((sc[3] + lonEast - sc[0] - targetHourAngle) % 360 + 540) % 360 - 180
            dayFraction -= hourAngle / 360.0
        }
        return dayFraction * 1440.0
    }

    override fun getTimeAtAzimuth(localDate: LocalDate, geoLocation: GeoLocation, azimuth: Double): Double {
        require(azimuth == 90.0 || azimuth == 270.0) { "The targetAzimuth must be 90 or 270. Other azimuth values are not supported" }
        val julianDay = julianDay(localDate)
        val solarNoonBase = 0.5 - geoLocation.longitude / 360.0
        var dateTime = solarNoonBase + if (azimuth == 90.0) 0.25 else 0.75
        for (i in 0 until 4) {
            val jd = julianDay + dateTime
            val decl = solarCoords(jd)[1]
            val ratio = tanD(decl) / tanD(geoLocation.latitude)
            if (ratio.isNaN() || ratio > 1.0 || ratio < -1.0) return Double.NaN
            val offset = (if (azimuth == 90.0) -1.0 else 1.0) * (Math.toDegrees(acos(ratio)) / 360.0)
            dateTime = solarNoonBase + offset - equationOfTime(jd) / 1440.0
        }
        val timeUTC = dateTime * 24.0
        return (timeUTC % 24 + 24) % 24
    }

    override fun getSolarElevation(instant: Instant, geoLocation: GeoLocation) =
        topocentric(julianDayFromInstant(instant), geoLocation.latitude, geoLocation.longitude, geoLocation.elevation)[1]

    override fun getSolarAzimuth(instant: Instant, geoLocation: GeoLocation) =
        topocentric(julianDayFromInstant(instant), geoLocation.latitude, geoLocation.longitude, geoLocation.elevation)[2]

    /** Topocentric true (unrefracted) altitude and azimuth of the Sun's centre at a UT Julian day. */
    fun sunTrue(jd: Double, geo: GeoLocation): DoubleArray {
        val t = topocentric(jd, geo.latitude, geo.longitude, geo.elevation)
        return doubleArrayOf(t[0], t[2])
    }

    internal fun topocentric(jdUT: Double, latitude: Double, longitude: Double, elevationMeters: Double): DoubleArray {
        val sc = solarCoords(jdUT)
        val alpha = sc[0]; val delta = sc[1]; val nu = sc[3]; val radius = sc[4]
        var h = (nu + longitude - alpha) % 360.0
        h = (h + 360) % 360
        val xi = 8.794 / (3600.0 * radius)
        val u = atan(0.99664719 * tanD(latitude))
        val x = cos(u) + (elevationMeters / 6378140.0) * cosD(latitude)
        val y = 0.99664719 * sin(u) + (elevationMeters / 6378140.0) * sinD(latitude)
        val deltaAlpha = Math.toDegrees(atan2(-x * sinD(xi) * sinD(h), cosD(delta) - x * sinD(xi) * cosD(h)))
        val deltaPrime = Math.toDegrees(atan2((sinD(delta) - y * sinD(xi)) * cosD(deltaAlpha), cosD(delta) - x * sinD(xi) * cosD(h)))
        val hPrime = h - deltaAlpha
        val e0 = Math.toDegrees(asin(sinD(latitude) * sinD(deltaPrime) + cosD(latitude) * cosD(deltaPrime) * cosD(hPrime)))
        val e = e0 + refractionCorrection(e0)
        val gamma = Math.toDegrees(atan2(sinD(hPrime), cosD(hPrime) * sinD(latitude) - tanD(deltaPrime) * cosD(latitude)))
        val azimuth = ((gamma + 180.0) % 360.0 + 360) % 360
        return doubleArrayOf(e0, e, azimuth)
    }

    private fun topocentricTrueZenith(jdUT: Double, latitude: Double, longitude: Double, elevationMeters: Double) =
        90.0 - topocentric(jdUT, latitude, longitude, elevationMeters)[0]

    private fun refractionCorrection(trueElevation: Double): Double {
        if (trueElevation < -1.0 * (solarRadius + refraction)) return 0.0
        return (pressure / 1010.0) * (283.0 / (273.0 + temperature)) * 1.02 / (60.0 * tanD(trueElevation + 10.3 / (trueElevation + 5.11)))
    }

    // ---------------------------------------------------------------------------------------- the Sun's apparent place (item 11)

    private fun dut1(jdUT: Double) = if (applyDeltaT) DeltaT.ut1MinusUtc(jdUT) else 0.0

    private fun julianCenturiesTT(jdUT: Double): Double {
        val dt = if (applyDeltaT) deltaTOverride ?: DeltaT.deltaT(jdUT) else 0.0
        return (jdUT + (dt + dut1(jdUT)) / 86400 - 2451545) / 36525
    }

    /** [RA, declination, true obliquity, equation of the equinoxes (deg), distance (AU), apparent longitude] */
    private fun solarPlace(jdUT: Double): DoubleArray {
        val t = julianCenturiesTT(jdUT)
        val tau = t / 10
        val radius = Vsop87Earth.sumSeries(Vsop87Earth.EARTH_R, tau)
        var theta = Vsop87Earth.sumSeries(Vsop87Earth.EARTH_L, tau) / DEG + 180
        var beta = -Vsop87Earth.sumSeries(Vsop87Earth.EARTH_B, tau) / DEG
        val lp = (theta - 1.397 * t - 0.00031 * t * t) * DEG
        theta += (-0.09033 - 0.300405 * t) / 3600
        beta += 0.03916 / 3600 * (cos(lp) - sin(lp))
        val nut = Nutation.nutation(t)
        val eps = (meanObliquity(t) + nut[1]) / 3600 * DEG
        val lambda = (theta + (nut[0] - 20.4898 / radius) / 3600) * DEG
        val b = beta * DEG
        val alpha = atan2(sin(lambda) * cos(eps) - tan(b) * sin(eps), cos(lambda)) / DEG
        val delta = asin(sin(b) * cos(eps) + cos(b) * sin(eps) * sin(lambda)) / DEG
        return doubleArrayOf((alpha % 360 + 360) % 360, delta, eps / DEG, nut[0] / 3600 * cos(eps), radius, ((lambda / DEG) % 360 + 360) % 360)
    }

    /**
     * [RA, declination, true obliquity, apparent Greenwich sidereal time, distance (AU), apparent longitude] (degrees): the
     * place computed at 0h UT of each day and interpolated between the five nearest days (Meeus 3.8).
     */
    internal fun solarCoords(jdUT: Double): DoubleArray {
        val n0 = floor(jdUT - 0.5 + 0.5) + 0.5 // JS Math.round(x) is floor(x + 0.5): half-up, where kotlin.math.round takes the even node
        val n = jdUT - n0
        val tag = if (applyDeltaT) (deltaTOverride?.toString() ?: "iers-ut1") else "none"
        val dayKey = "$n0|$tag"
        val c = synchronized(sunDays) { sunDays[dayKey] } ?: run {
            val y = Array(5) { k ->
                val nodeKey = "${n0 + k - 2}|$tag"
                synchronized(sunNodes) { sunNodes[nodeKey] } ?: solarPlace(n0 + k - 2).also { v -> synchronized(sunNodes) { sunNodes[nodeKey] = v } }
            }
            val out = DoubleArray(30)
            for (i in 0 until 6) {
                val angle = i == 0 || i == 5
                val d = DoubleArray(4) { k -> if (angle) ((y[k + 1][i] - y[k][i] + 540) % 360 - 180) else y[k + 1][i] - y[k][i] }
                val A = d[0]; val B = d[1]; val C = d[2]; val Dd = d[3]
                val E = B - A; val F = C - B; val G = Dd - C; val H = F - E; val J = G - F
                out[5 * i] = y[2][i]; out[5 * i + 1] = (B + C) / 2; out[5 * i + 2] = F / 2; out[5 * i + 3] = (H + J) / 12; out[5 * i + 4] = (J - H) / 24
            }
            synchronized(sunDays) { sunDays[dayKey] = out }
            out
        }
        val n2 = n * n
        val m = n * (n2 - 1)
        val q = n2 * (n2 - 1)
        fun at(i: Int) = c[5 * i] + n * c[5 * i + 1] + n2 * c[5 * i + 2] + m * c[5 * i + 3] + q * c[5 * i + 4]
        fun wrap(x: Double) = (x % 360 + 360) % 360
        val gast = greenwichMeanSiderealTime(jdUT + dut1(jdUT) / 86400, julianCenturiesTT(jdUT)) + at(3)
        return doubleArrayOf(wrap(at(0)), at(1), at(2), wrap(gast), at(4), wrap(at(5)))
    }

    /** The Sun's geocentric apparent place at a UT Julian day (see solarCoords), for the star model. */
    fun apparentSolarCoords(jdUT: Double): DoubleArray = solarCoords(jdUT)

    /** Equation of time in minutes (Meeus 28.1), from the apparent place above. */
    internal fun equationOfTime(jdUT: Double): Double {
        val sc = solarCoords(jdUT)
        val jce = julianCenturiesTT(jdUT)
        val jme = jce / 10
        val l0 = 280.4664567 + jme * (360007.6982779 + jme * (0.03032028 + jme * (1 / 49931.0 - jme * (1 / 15300.0 + jme / 2000000))))
        val e = (l0 % 360 + 360) % 360 - 0.0057183 - sc[0] + Nutation.nutation(jce)[0] / 3600 * cos(sc[2] * DEG)
        return (((e + 180) % 360 + 360) % 360 - 180) * 4
    }

    // ---------------------------------------------------------------------------------------- visible sunrise / sunset (item 7)

    /**
     * Visible sunrise: the first moment the chosen part of the Sun's limb clears the horizon. With a HorizonSet in 'vantage'
     * mode, the earliest among its points. Epoch milliseconds (UTC), or NaN if the Sun is not seen to rise that day. In a forecast's
     * air by the three-second rule ([SunriseRule]), or in the place's average air where that gives none (VisibleOptions.averageIfHeld).
     * Throws [RayWorkException] when it couldn't be worked out, which is not "not seen": such a time is not to be kept.
     */
    @JvmOverloads
    fun getVisibleSunrise(date: LocalDate, geoLocation: GeoLocation, horizon: Horizon, options: VisibleOptions = VisibleOptions()): Double = timed(date, SolarEvent.SUNRISE) {
        val air = if (options.averageIfHeld) checkedAir(date, SolarEvent.SUNRISE, geoLocation, ofSet = horizon is HorizonSet) as? PathAir else null
        if (air != null && isForecastPath(air)) {
            val high = when (horizon) {
                is HorizonSet -> horizon.points.any { it.height - it.ground > SunriseRule.GROUND_LIMIT }
                is HorizonProfile -> (options.eyeAboveGroundM ?: 0.0) > SunriseRule.GROUND_LIMIT
            }
            return@timed SunriseRule.time(air, high) { readSunrise(date, geoLocation, horizon, options, it) }
        }
        val one = readSunrise(date, geoLocation, horizon, options, SunriseRule.Request.Forecast)
        if (one.held && options.averageIfHeld) readSunrise(date, geoLocation, horizon, options, SunriseRule.Request.Average).ms else one.ms
    }

    /** The earliest time in the whole place, in the air asked for. */
    private fun readSunrise(date: LocalDate, geo: GeoLocation, horizon: Horizon, options: VisibleOptions, request: SunriseRule.Request): SunriseRule.Reading {
        val outer = readingAir.get()
        when (request) {
            is SunriseRule.Request.Forecast -> {}
            is SunriseRule.Request.Version -> readingAir.set(ReadingAir { _, _, _ -> request.air })
            is SunriseRule.Request.Average -> readingAir.set(ReadingAir(airNow()?.monthly))
        }
        try {
            timing.get()?.let { it.airs++ }
            return when (horizon) {
                is HorizonProfile -> {
                    val eye = options.eyeAboveGroundM ?: 0.0
                    val found = visibleEvent(date, geo, horizon, SolarEvent.SUNRISE, options, options.observerHeightM, null)
                    if (found.ms.isFinite()) reading(found, geo, eye) else SunriseRule.Reading(Double.NaN, found.held, eye)
                }
                is HorizonSet -> fromSet(date, geo, horizon, SolarEvent.SUNRISE, options).second
            }
        } finally {
            readingAir.set(outer)
            // (each reading lets go of its air: a dozen of them held together would be tens of megabytes)
            timing.get()?.held?.clear()
        }
    }

    /** A found time with what the three-second rule needs to know of the spot it is seen from. */
    private fun reading(found: Found, geo: GeoLocation, eye: Double) =
        SunriseRule.Reading(found.ms, false, eye, if (eye > SunriseRule.GROUND_LIMIT) horizonAtSun(geo, found.th!!, found.jd) else 0.0)

    /** Visible sunset: the last moment the chosen part of the limb is above the horizon; with a vantage set, the latest. */
    @JvmOverloads
    fun getVisibleSunset(date: LocalDate, geoLocation: GeoLocation, horizon: Horizon, options: VisibleOptions = VisibleOptions()): Double = timed(date, SolarEvent.SUNSET) {
        when (horizon) {
            is HorizonProfile -> visibleEvent(date, geoLocation, horizon, SolarEvent.SUNSET, options, options.observerHeightM, null).ms
            is HorizonSet -> fromSet(date, geoLocation, horizon, SolarEvent.SUNSET, options).first.firstOrNull()?.epochMs ?: Double.NaN
        }
    }

    /** What one visible sunrise / sunset cost, for its line in the app log (Settings > Debug > App log). */
    private class Timing {
        var points = 0// profiles traced (vantage points), or 1
        var ofPoints = 0// of the set's
        var computed = 0// thresholds traced now
        var cached = 0// thresholds already traced
        /** time tracing the thresholds' rays, by [Rays] (ns) */
        val raysNs = LongArray(Rays.entries.size)
        /** what is being traced now, and since when it is on the clock */
        var tracing: Rays? = null
        var since = 0L
        /** Puts the time so far to what was being traced, then times [next]. */
        fun turnTo(next: Rays?) {
            val now = System.nanoTime() // clock-read-ok: a duration, for the log
            tracing?.let { raysNs[it.ordinal] += now - since }
            tracing = next
            since = now
        }
        /** how many airs it was read in ([SunriseRule]) */
        var airs = 0
        var rays = 0// rays traced through the air: ridges, sea horizons and the refraction table
        var cores = 1
        /** CPU time the tracing took on all its cores together (ns); negative where the platform can't tell. */
        val cpuNs = AtomicLong()
        fun addCpu(from: Long, to: Long) { if (from < 0 || to < 0) cpuNs.set(Long.MIN_VALUE) else cpuNs.addAndGet(to - from) }
        /** Adds a core's share ([overSpots]); the times by kind are then the cores' together. */
        fun add(o: Timing) {
            computed += o.computed; cached += o.cached; rays += o.rays
            for (i in raysNs.indices) raysNs[i] += o.raysNs[i]
            if (o.cpuNs.get() < 0) cpuNs.set(Long.MIN_VALUE) else cpuNs.addAndGet(o.cpuNs.get())
            held += o.held
        }
        /** The media this calculation uses, held until it ends: elsewhere they are held weakly, and one dropped mid-way is built again with empty tables. */
        val held = HashSet<Medium>()
    }
    /** The kinds of ray a visible sunrise / sunset takes: the sea horizon's, the ridges' and the refraction table's. */
    private enum class Rays { SEA, RIDGES, TABLE }
    private val timing = ThreadLocal<Timing?>()

    /** This thread's CPU time (ns), for the log; -1 off Android (the unit tests). */
    private fun threadCpuNanos(): Long = try { android.os.Debug.threadCpuTimeNanos() } catch (e: Throwable) { -1 }

    /**
     * [body], logging how long it took and where the time went. Only the outermost call on a thread logs: a nested one (a
     * vantage set's points) adds to it.
     */
    private fun <T> timed(date: LocalDate, event: SolarEvent, body: () -> T): T {
        if (timing.get() != null) return body()
        val t = Timing()
        timing.set(t)
        val t0 = System.nanoTime() // clock-read-ok: a duration, for the log
        try {
            return body()
        } finally {
            val ms = (System.nanoTime() - t0) / 1_000_000 // clock-read-ok
            timing.set(null)
            val what = if (event == SolarEvent.SUNRISE) "sunrise" else "sunset"
            val pts = if (t.ofPoints > 0) "${t.points} of ${t.ofPoints} vantage points" else "1 profile"
            val th = if (t.computed == 0 && t.rays == 0) "thresholds all cached" else "thresholds: ${t.computed} traced (${t.rays} rays, ${t.raysNs.sum() / 1_000_000} ms on ${t.cores} " +
                (if (t.cores == 1) "core" else "cores") + (if (t.cpuNs.get() >= 0) ", ${t.cpuNs.get() / 1_000_000} ms CPU" else "") +
                "; " + Rays.entries.joinToString { "${it.name.lowercase()} ${t.raysNs[it.ordinal] / 1_000_000}" } + ")" +
                (if (t.cached > 0) ", ${t.cached} cached" else "")
            val airs = if (t.airs > 1) ", ${t.airs} airs" else ""
            Log.i(TAG, "Visible $what $date: $ms ms, $pts$airs; $th")
        }
    }

    /** Visible sunrise or sunset from every relevant point of a HorizonSet, best first, in the day's air as it is. */
    fun getVisibleEvents(date: LocalDate, geo: GeoLocation, set: HorizonSet, event: SolarEvent, options: VisibleOptions = VisibleOptions()) = timed(date, event) { fromSet(date, geo, set, event, options).first }

    /** Sea-level and elevated sunrise for a date (epoch ms, NaN where none), from the same refraction model and air. */
    fun getSunrises(date: LocalDate, geo: GeoLocation): DoubleArray {
        val d = solarDate(date, geo)
        return doubleArrayOf(
            utcToEpochMs(d, geo, getUTCSunrise(d, geo, GEOMETRIC_ZENITH, false), SolarEvent.SUNRISE),
            utcToEpochMs(d, geo, getUTCSunrise(d, geo, GEOMETRIC_ZENITH, true), SolarEvent.SUNRISE),
        )
    }

    /** KosherJava's antimeridian adjustment: the date whose noon by longitude is this place's civil noon on `date`. */
    private fun solarDate(date: LocalDate, geo: GeoLocation): LocalDate {
        val k = geo.getAntimeridianAdjustment(date.atStartOfDay(geo.zoneId).toInstant())
        return if (k != 0) date.plusDays(k.toLong()) else date
    }

    /** UTC hours (modulo 24) to epoch ms on the right day for this place. */
    private fun utcToEpochMs(date: LocalDate, geo: GeoLocation, hours: Double, event: SolarEvent): Double {
        if (!hours.isFinite()) return Double.NaN
        val noon = julianDay(date) + 0.5 - geo.longitude / 360
        val target = noon + if (event == SolarEvent.SUNRISE) -0.25 else 0.25
        var jd = julianDay(date) + hours / 24
        while (jd - target > 0.5) jd -= 1
        while (target - jd > 0.5) jd += 1
        return (jd - JD_UNIX_EPOCH) * 86400000
    }

    private fun fromSet(date: LocalDate, geo: GeoLocation, set: HorizonSet, event: SolarEvent, options: VisibleOptions): Pair<List<VisibleEvent>, SunriseRule.Reading> {
        require(set.points.isNotEmpty()) { "Not a horizon profile or HorizonSet" }
        val opts = options.copy(maxGapDeg = options.maxGapDeg ?: 0.5)
        var pts = set.eventSpots(event)
        // a part of the horizon has only its days' directions
        if (pts.isEmpty() || !set.covers(date)) return Pair(emptyList(), SunriseRule.Reading())
        val sunrise = event == SolarEvent.SUNRISE
        if (set.mode == "vantage" && pts.size > 1 && !set.fullHorizons) {
            // only points that win near today's rise / set direction need tracing; the direction from the default model
            val d = solarDate(date, geo)
            val t = utcToEpochMs(d, geo, cachedRiseSet(d, geo, GEOMETRIC_ZENITH, true, event, false), event)
            if (t.isFinite()) {
                // Over a high horizon the Sun is first (last) seen well past that direction, along its slanted path: the
                // directions it passes until it stands above the highest of the set's horizons (geometric)
                val R = earthRadius * 1000
                var top = Double.NEGATIVE_INFINITY
                for (p in pts) for (e in p.profile(event)!!.points)
                    if (e is DemHorizonPoint) top = max(top, Refraction.geometricElevation(p.height, e.heightM, e.distanceKm * 1000, R))
                val dir = if (event == SolarEvent.SUNRISE) 1 else -1
                val jd0 = t / 86400000 + JD_UNIX_EPOCH
                var spanLo = Double.POSITIVE_INFINITY
                var spanHi = Double.NEGATIVE_INFINITY
                for (k in 0..90) {// 2-minute steps, up to 3 hours
                    val s = sunTrue(jd0 + dir * k * 2 / 1440.0, geo)
                    val az = s[1]
                    // unwrapped around the first direction, so a span across north stays one span
                    val a = if (spanLo == Double.POSITIVE_INFINITY) az else az + 360 * Math.round((spanLo - az) / 360).toDouble()
                    spanLo = min(spanLo, a)
                    spanHi = max(spanHi, a)
                    if (s[0] > top + 1) break
                }
                val near = pts.filter { p ->
                    (p.wins[event] ?: emptyList()).any { win ->
                        val lo = win[0]; val hi = win[1]
                        val w = ((hi - lo) % 360 + 360) % 360 + 6// the window, 3 deg spare each side
                        val from = lo - 3
                        // the window meets the span when either end of one lies inside the other
                        fun inside(a: Double) = ((a - from) % 360 + 360) % 360 <= w
                        inside(spanLo) || inside(spanHi) || ((from - spanLo) % 360 + 360) % 360 <= spanHi - spanLo
                    }
                }
                if (near.isNotEmpty()) pts = near
            }
        }
        val nearM = (set.minKm ?: 1.0) * 1000
        val sign = if (sunrise) 1.0 else -1.0// smaller sign * time: better
        // A GeoLocation cannot be below sea level; the real height goes to the horizon model separately
        fun pointGeo(p: HorizonSetPoint) = GeoLocation(geo.locationName, p.lat, p.lon, max(0.0, p.height), geo.zoneId)
        val all = arrayOfNulls<Found>(pts.size)
        /** the inversion rule's most for these spots (s): its whole correction by the night-length part of its weight alone */
        var lead = INVERSION_SECONDS
        /** The i-th spot's time (and what was found, to [all]); NaN where there is none, it can't beat [best] (sign * epoch ms) or it failed. */
        fun timeAt(i: Int, best: Double = Double.POSITIVE_INFINITY): Double = try {
            val p = pts[i]
            visibleEvent(date, pointGeo(p), p.profile(event)!!, event, opts, p.height, p.ground, nearM, best = best, lead = lead, lowest = p.lowest?.get(event), ofSet = true).also { all[i] = it }.ms
        } catch (e: RayWorkException) {
            throw e// it says nothing of the spot, so nothing of the place
        } catch (e: Exception) {
            val p = pts[i]
            Log.e(TAG, "Visible $event failed for vantage point ${p.lat}, ${p.lon}", e)
            Double.NaN
        }
        val times: DoubleArray
        if (set.mode == "vantage" && set.fullHorizons && skipSpots && !earlySunImages && pts.size > 1) {
            // The most promising spots first (horizonAboveSun), each searched only up to the best time found by then: the best time is the
            // same as with every spot traced. The first is done before the others are shared out, so that each has one to beat.
            /** spots by how far their horizon stands above the Sun at a moment; one that fails goes early (and is reported then) */
            fun ranked(spots: List<Int>, jd: Double): List<Int> {
                val above = overSpots(spots.size) { i ->
                    val p = pts[spots[i]]
                    try { horizonAboveSun(date, pointGeo(p), p.profile(event)!!, event, p.height, p.ground, nearM, jd, p.lowest?.get(event)) }
                    catch (e: RayWorkException) { throw e }
                    catch (e: Exception) { Double.NaN }
                }
                return spots.indices.sortedBy { if (above[it].isNaN()) Double.NEGATIVE_INFINITY else above[it] }.map { spots[it] }
            }
            if (opts.inversionCorrection && sunrise && !airIsPath(date, event, geo, ofSet = true)) {
                val night = longestNight(date, pts.map(::pointGeo))
                if (!night.isNaN()) lead = INVERSION_SECONDS * if (inversionRamp) linearRamp(night, 12.5, 13.5) else if (night > 13) 1.0 else 0.0
            }
            val d = solarDate(date, geo)
            val usual = utcToEpochMs(d, geo, cachedRiseSet(d, geo, GEOMETRIC_ZENITH, true, event, false), event)
            var order = pts.indices.toList()
            if (usual.isFinite()) order = ranked(order, usual / 86400000 + JD_UNIX_EPOCH)
            times = DoubleArray(pts.size) { Double.NaN }
            times[order[0]] = timeAt(order[0])
            val best = DoubleAccumulator({ x, y -> min(x, y) }, Double.POSITIVE_INFINITY)
            fun found(t: Double) { if (t.isFinite()) best.accumulate(sign * t) }
            found(times[order[0]])
            if (times[order[0]].isFinite()) order = order.take(1) + ranked(order.drop(1), times[order[0]] / 86400000 + JD_UNIX_EPOCH)
            val rest = overSpots(pts.size - 1) { j -> timeAt(order[j + 1], best = best.get()).also { found(it) } }
            for (j in rest.indices) times[order[j + 1]] = rest[j]
        } else times = overSpots(pts.size) { timeAt(it) }
        val out = ArrayList<VisibleEvent>()
        for ((i, p) in pts.withIndex()) if (times[i].isFinite()) out.add(VisibleEvent(times[i], p.lat, p.lon, p.height))
        timing.get()?.let { it.ofPoints = set.points.size; it.points = out.size }
        out.sortWith { a, b -> if (event == SolarEvent.SUNRISE) a.epochMs.compareTo(b.epochMs) else b.epochMs.compareTo(a.epochMs) }
        if (!sunrise) return Pair(out, SunriseRule.Reading())
        val first = times.indices.filter { times[it].isFinite() }.minByOrNull { times[it] } ?: return Pair(out, SunriseRule.Reading(held = all.any { it?.held == true }))
        return Pair(out, reading(all[first]!!, pointGeo(pts[first]), pts[first].height - pts[first].ground))
    }

    /** The vantage point of a set the date's visible sunrise (sunset) is seen from, or null when it isn't seen. */
    fun getVisiblePoint(date: LocalDate, geo: GeoLocation, set: HorizonSet, event: SolarEvent, options: VisibleOptions = VisibleOptions()): HorizonSetPoint? {
        val best = getVisibleEvents(date, geo, set, event, options).firstOrNull() ?: return null
        return set.points.firstOrNull { it.lat == best.lat && it.lon == best.lon && it.height == best.height }
    }

    /** Which of a path medium's copies ([Medium.sibling]) this thread traces with while spots are shared out among the cores ([overSpots]). */
    private val spotCore = ThreadLocal<Int?>()

    /**
     * [work] for 0 until [n] spots, the results in order. With at least a spot a core, each core takes whole spots, one after another:
     * a spot's sea horizon and ridges are searches, each ray from the one before, so only its refraction table can be shared out
     * among the cores ([onCores]), as is done with fewer spots. The answers are the same either way.
     */
    private fun overSpots(n: Int, work: (Int) -> Double): DoubleArray {
        val k = min(parallelism, Calculations.pool.size)
        val out = DoubleArray(n)
        if (k <= 1 || n < k || spotCore.get() != null) { for (i in 0 until n) out[i] = work(i); return out }
        val log = timing.get()
        val logs = arrayOfNulls<Timing>(k)
        val next = AtomicInteger()
        val air = readingAir.get()
        Calculations.pool.parallelFor(k) { c ->
            val outerAir = readingAir.get()
            readingAir.set(air)
            val own = if (log != null) Timing().also { logs[c] = it } else null
            val outer = timing.get()
            timing.set(own)
            spotCore.set(c)
            try {
                while (true) {
                    val i = next.getAndIncrement()
                    if (i >= n) break
                    out[i] = work(i)
                }
            } finally {
                spotCore.set(null)
                timing.set(outer)
                readingAir.set(outerAir)
            }
        }
        log?.let { l -> l.cores = max(l.cores, k); logs.forEach { if (it != null) l.add(it) } }
        return out
    }

    // ---------------------------------------------------------------------------------------- base level (item 14)

    /**
     * The base level of an elevated sunrise / sunset from the server's candidates ((distance km, height m) pairs): the height of
     * the level surface whose horizon the observer sees at the angle of the candidate seen highest. Null without candidates.
     * observerHeightM / groundM: the eye's and the ground's real height when the GeoLocation can't hold them (below sea level).
     */
    @JvmOverloads
    fun getBaseLevel(date: LocalDate, geo: GeoLocation, candidates: List<DoubleArray>, event: SolarEvent, observerHeightM: Double? = null, groundM: Double? = null): BaseLevel? {
        if (candidates.isEmpty()) return null
        val ho = if (observerHeightM != null && observerHeightM.isFinite()) observerHeightM else geo.elevation
        val floorM = if (ho < 0) min(if (groundM != null && groundM.isFinite()) groundM else ho, ho) else 0.0
        val R = earthRadius * 1000
        val atm = atmosphereFor(date, event, geo, ho) ?: Refraction.atmosphereFromSpec(ho, null)
        fun elevationOf(hm: Double, dm: Double) = if (terrainRays) Refraction.terrainElevation(atm, ho, hm, dm, R, floorM, terrainImages)
            else Refraction.geometricElevation(ho, hm, dm, R) + Refraction.terrestrialRefraction(atm, ho, hm, kotlin.math.hypot(dm, (R + hm) * cos(dm / R) - (R + ho)))
        var best = Double.NEGATIVE_INFINITY
        var at = Double.NaN
        var atZ = Double.NaN
        for (c in candidates) {
            if (c.size < 2) continue
            val e = elevationOf(c[1], c[0] * 1000)
            if (e > best) { best = e; at = c[0]; atZ = c[1] }
        }
        if (!best.isFinite()) return null
        if (best >= 0) return BaseLevel(ho, 0.0, at, best)
        fun seen(b: Double) = atm.seaHorizon(ho, R, b)
        var lo = candidates.filter { it.size >= 2 }.minOf { it[1] }
        var hi = ho
        var step = 50.0
        while (seen(lo) > best && step < 40000) { lo -= step; step *= 2 }
        while (hi - lo > 0.05) {
            val m = (lo + hi) / 2
            if (seen(m) > best) hi = m else lo = m
        }
        var baseM = (lo + hi) / 2
        if (baseM < atZ && atZ - baseM < 1) baseM = atZ
        return BaseLevel(baseM, ho - baseM, at, best)
    }

    /**
     * [getBaseLevel] for a horizon set from the server, for the person's own place and height (the GeoLocation's elevation is the
     * eye). With the server's candidates for this very place and height ([own]), the base is found from that place and eye, at the
     * entry nearest the Sun's azimuth (they lie every 0.5 degrees, so at most 0.25 off), and fromKm is 0. Without them: the candidates
     * of the set's point nearest the place with an entry within 1 degree of the Sun's azimuth, or of [standIn], those for another
     * height or a place nearby, where it is nearer. Null when no point has candidates there (the times are counted as before).
     */
    @JvmOverloads
    fun getBaseLevelFromSet(date: LocalDate, geo: GeoLocation, set: HorizonSet, event: SolarEvent, azimuthDeg: Double, own: OwnBase? = null, standIn: OwnBase? = null): SetBaseLevel? {
        val lat = geo.latitude
        val lon = geo.longitude
        if (own != null) {
            fun gapTo(q: HorizonPoint) = abs((((q.azimuthDeg - azimuthDeg) % 360 + 360) % 360 + 540) % 360 - 180)
            val e = own.point.profile(event)?.points?.filter { it is DemHorizonPoint && it.baseCandidates != null }?.minByOrNull { gapTo(it) } as DemHorizonPoint?
            if (e != null) {
                val eye = own.point.height
                val b = getBaseLevel(date, GeoLocation("base", lat, lon, max(0.0, eye), geo.zoneId), e.baseCandidates!!, event, eye, own.point.ground)
                if (b != null) return SetBaseLevel(b.baseM, max(0.0, eye - b.baseM), eye, b.horizonKm, b.apparentDeg, 0.0)
            }
        }
        val kx = cos(Math.toRadians(lat))
        var entry: DemHorizonPoint? = null
        var point: HorizonSetPoint? = null
        var nearest = Double.POSITIVE_INFINITY
        for (p in listOfNotNull((own ?: standIn)?.point) + set.points) {
            var e: DemHorizonPoint? = null
            var gap = 1.0
            for (q in p.profile(event)?.points ?: emptyList()) {
                if (q !is DemHorizonPoint || q.baseCandidates == null) continue
                val g = abs((((q.azimuthDeg - azimuthDeg) % 360 + 360) % 360 + 540) % 360 - 180)
                if (g <= gap) { gap = g; e = q }
            }
            if (e == null) continue
            val km = kotlin.math.hypot((p.lat - lat) * 111.19, (p.lon - lon) * 111.19 * kx)
            if (km < nearest) { nearest = km; entry = e; point = p }
        }
        if (entry == null || point == null) return null
        val spot = GeoLocation("base", point.lat, point.lon, max(0.0, point.height), geo.zoneId)
        val b = getBaseLevel(date, spot, entry.baseCandidates!!, event, point.height, point.ground) ?: return null
        val eyeM = if (geo.elevation <= 0 && point.height < 0) point.height else geo.elevation
        return SetBaseLevel(b.baseM, max(0.0, eyeM - b.baseM), eyeM, b.horizonKm, b.apparentDeg, nearest)
    }

    /**
     * The base level of a date's sunrise or sunset at the place: the Sun's azimuth at the sea-level time picks the horizon set's
     * entry. Kept per date, event, place, set and own candidates (the calculator is per data, so new data start afresh).
     */
    @JvmOverloads
    fun baseLevel(date: LocalDate, geo: GeoLocation, set: HorizonSet, event: SolarEvent, seaLevel: Instant?, own: OwnBase? = null, standIn: OwnBase? = null): SetBaseLevel? {
        if (seaLevel == null) return null
        val key = "$date|$event|${geo.latitude}|${geo.longitude}|${geo.elevation}|${System.identityHashCode(set)}|${if (own == null) 0 else System.identityHashCode(own)}|${if (standIn == null) 0 else System.identityHashCode(standIn)}"
        synchronized(baseLevelCache) { baseLevelCache[key] }?.let { return it[0] }
        val level = getBaseLevelFromSet(date, geo, set, event, getSolarAzimuth(seaLevel, geo), own, standIn)
        synchronized(baseLevelCache) { baseLevelCache[key] = listOf(level) }
        return level
    }

    /** [getBaseLevel]'s answer: the base (m above sea level), the eye above it, and the candidate seen highest. */
    data class BaseLevel(val baseM: Double, val aboveM: Double, val horizonKm: Double, val apparentDeg: Double)

    /** [getBaseLevelFromSet]'s answer, for the person's own eye (eyeM), from the vantage point fromKm away (0: the person's own place). */
    data class SetBaseLevel(val baseM: Double, val aboveM: Double, val eyeM: Double, val horizonKm: Double, val apparentDeg: Double, val fromKm: Double)

    /**
     * A profile's thresholds ([computeThresholds]), traced as they are read: a visible sunrise reads only the few azimuths the Sun
     * crosses (about 4% of a profile), so only their ridges, and the sea horizons over their floors, are traced. Each value is the
     * one tracing the whole profile gives. Shared between threads (they are cached): the lazy state is guarded by a lock on this.
     * [azimuthDeg]: the points' azimuths, ascending. [appAt] / [thrAt]: the k-th point's apparent elevation and the true altitude
     * the Sun must reach there (deg). [lowerBound]: a true altitude no threshold is below, known without tracing a ridge.
     * [lowestAt]: an apparent elevation the k-th point is not below, from its geometry alone unless it is already traced.
     * [clearFrom], [sureFrom]: see computeThresholds. [traced]: whether the k-th point's ridge is already traced.
     * [apparentDeg] / [thresholdDeg]: every point's (traces the rest), computed on first access and cached.
     */
    class Thresholds internal constructor(
        val azimuthDeg: DoubleArray,
        private val app: (Int) -> Double,
        private val thr: (Int) -> Double,
        lowestThr: () -> Double,
        private val lowest: (Int) -> Double,
        private val clear: (Double, Double) -> (Double) -> Boolean,
        private val floor: (Double) -> Double,
        private val known: (Int) -> Boolean,
        private val sure: (Double, Double, Double, Double) -> Double,
        dip: () -> Double,
        climb: () -> Double,
    ) {
        /** a forecast's air was found to hold the ray from one of the ridges looked at: it never leaves the air */
        @Volatile internal var held = false
        /** the apparent altitude (deg, 0 or higher) from which up the true altitude a ray leads to only climbs with it (computeThresholds) */
        val climbDeg: Double by lazy { synchronized(this) { climb() } }
        /** how far (deg) a threshold can be below one of a lower apparent elevation (Medium.thresholdDip) */
        val dipDeg: Double by lazy { synchronized(this) { dip() } }
        /** a true altitude no threshold of a point seen at an apparent altitude or higher is below by more than [dipDeg], from one ray */
        fun thrFloor(app: Double): Double = synchronized(this) { floor(app) }
        fun traced(k: Int): Boolean = synchronized(this) { known(k) }
        fun sureFrom(fromDeg: Double, top: Double, until: Double, most: Double): Double = synchronized(this) { sure(fromDeg, top, until, most) }
        val lowerBound: Double by lazy { synchronized(this) { lowestThr() } }
        private var allApp: DoubleArray? = null
        private var allThr: DoubleArray? = null
        fun appAt(k: Int): Double = synchronized(this) { app(k) }
        fun thrAt(k: Int): Double = synchronized(this) { thr(k) }
        fun lowestAt(k: Int): Double = synchronized(this) { lowest(k) }
        fun clearFrom(trueDeg: Double, fromDeg: Double): (Double) -> Boolean = synchronized(this) { clear(trueDeg, fromDeg) }
        val apparentDeg: DoubleArray get() = synchronized(this) { allApp ?: DoubleArray(azimuthDeg.size) { app(it) }.also { allApp = it } }
        val thresholdDeg: DoubleArray get() = synchronized(this) { allThr ?: DoubleArray(azimuthDeg.size) { thr(it) }.also { allThr = it } }
    }
    /** Refraction at apparent altitudes a; rough[i]: between a[i] and a[i + 1] it isn't smooth enough to interpolate. */
    private class RefractionTable(val a: DoubleArray, val refr: DoubleArray, val rough: BooleanArray)

    /**
     * The profile reduced to the true (unrefracted) altitude the Sun must reach at each azimuth (cached, read-only). [nearM]: the
     * distance (m) from which the profile's floorM hold (the server's min_km; 1 km, its default, when not given). Every point is
     * traced before it returns (as the website's getHorizonThresholds copies the arrays), so reading [Thresholds.apparentDeg] and
     * [Thresholds.thresholdDeg] afterwards, as a view's drawing does, traces nothing: call it off the main thread. [lowest]: of a
     * profile cut to some directions ([HorizonSetPoint.lowest]). [ofSet]: the observer is a horizon set's vantage point, whose visible
     * sunrise and sunset have air of their own ([AtmosphereProvider.visibleAir]).
     */
    fun getHorizonThresholds(date: LocalDate, geo: GeoLocation, profile: HorizonProfile, event: SolarEvent, observerHeightM: Double? = null, groundM: Double? = null, nearM: Double? = null,
                             lowest: LowestTerrain? = null, ofSet: Boolean = false): Thresholds =
        horizonThresholds(date, geo, profile, event, observerHeightM, groundM, nearM, lowest, ofSet).also { it.apparentDeg; it.thresholdDeg }

    /** [getHorizonThresholds], traced only as its points are read (the visible times read only the azimuths the Sun crosses). */
    private fun horizonThresholds(date: LocalDate, geo: GeoLocation, profile: HorizonProfile, event: SolarEvent, observerHeightM: Double?, groundM: Double?, nearM: Double?,
                                  lowest: LowestTerrain?, ofSet: Boolean): Thresholds {
        val ho = if (observerHeightM != null && observerHeightM.isFinite()) observerHeightM else max(0.0, geo.elevation)
        var floorM = 0.0
        if (ho < 0) {
            floorM = min(if (groundM != null && groundM.isFinite()) groundM else ho, ho)
            for (p in profile.points) if (p is DemHorizonPoint && p.heightM.isFinite()) floorM = min(floorM, p.heightM)
            lowest?.terrainM?.let { floorM = min(floorM, it) }
        }
        // Those floors hold from the server's min_km out (it leaves out the terrain nearer, and from a hill what lies beyond can all
        // be above the eye); nearer the eye, rays come down to the surface they would without them (sea level, or the basin floor)
        val floors = profile.points.mapNotNull { (it as? DemHorizonPoint)?.floorM }.filter { it.isFinite() }
        val base = floorM
        // (of a cut profile: the whole one's floors too, unless it has directions without one)
        if (floors.size == profile.points.size && (lowest == null || lowest.floorM != null))
            floorM = min(min(if (ho < 0) floorM else Double.POSITIVE_INFINITY, lowest?.floorM ?: Double.POSITIVE_INFINITY), floors.min())
        val nearDist = if (floors.isNotEmpty()) (if (nearM != null && nearM.isFinite()) nearM else 1000.0) else 0.0
        val R = earthRadius * 1000
        val spec = checkedAir(date, event, geo, ofSet = ofSet)
        // built again from the same air (the same answers) by the cached thresholds if the GC dropped it
        val remake = { if (spec != null) Refraction.atmosphereFromSpec(ho, spec, seaSurfaceLayer, humidity, geo.latitude) else Refraction.atmosphereFromSpec(ho, null) }
        val provided = if (spec != null) remake() else null
        val atm = provided ?: Refraction.atmosphereFromSpec(ho, null)
        timing.get()?.held?.add(atm)
        // Without a provider, match the default sunrise model: the ISA trace scaled so that the sea-level horizon
        // refraction equals getRefraction(), as Sweer's ratio is
        val scale = if (provided != null) 1.0 else {
            val k = "isa0|$R"
            val isa = synchronized(horizonCache) { horizonCache[k] } ?: doubleArrayOf(0.0, atm.refraction(0.0, 0.0, R)).also { synchronized(horizonCache) { horizonCache[k] = it } }
            refraction / isa[1]
        }
        val byProfile = synchronized(thresholdCache) { thresholdCache.getOrPut(profile) { lruMap(THRESHOLD_DAYS) } }
        val key = listOf(atm.key, scale, ho, floorM, base, nearDist, R, terrainRays, terrainImages, earlySunImages).joinToString("|")
        val log = timing.get()
        synchronized(byProfile) { byProfile[key] }?.let { log?.let { l -> l.cached++ }; return it }
        // the tracing is timed where it is done (computeThresholds's traced), as the thresholds are read
        val th = computeThresholds(profile, atm, remake, ho, floorM, R, scale, base, nearDist)
        log?.let { it.computed++ }
        synchronized(byProfile) { byProfile[key] = th }
        return th
    }

    /**
     * Refraction in the air the visible sunrise / sunset of a date is computed with: what a viewer needs to draw the Sun and the
     * terrain as the calculator sees them. [provided]: the provider's air for that date and event (else the default model).
     */
    class AirRefraction internal constructor(
        val provided: Boolean,
        private val refr: (Double) -> Double,
        private val elevation: (Double, Double) -> Double,
        private val ridge: (DemHorizonPoint) -> Double,
        /** The Sun's apparent radius that date (degrees), as the visible times use it. */
        val sunRadiusDeg: Double,
    ) {
        /**
         * A server horizon point's apparent elevation exactly as the visible times reduce it (getHorizonThresholds): traced over the
         * point's own floor, the highest of the point and its alternates, never below the sea horizon over that floor where that
         * counts ([Refraction.floorHorizonCounts]), nor below the sea's (the basin floor's).
         */
        fun ridgeOf(point: DemHorizonPoint): Double = ridge(point)
        /** The true altitude seen at an apparent altitude (degrees). */
        fun trueOf(apparentDeg: Double) = apparentDeg - refr(apparentDeg)
        /** Where a body at a true altitude is seen (degrees). */
        fun apparentOf(trueDeg: Double): Double {
            var a = trueDeg + refr(trueDeg)
            repeat(6) { a += trueDeg - trueOf(a) }
            return a
        }
        /** The apparent elevation angle of terrain heightM above sea level, distM away (ground distance), traced as the visible sunrise traces the horizon's points. */
        fun elevationOf(heightM: Double, distM: Double) = elevation(heightM, distM)
    }

    /**
     * [AirRefraction] for a date, event and observer (port of the website's getRefractionFor). From the sea horizon to 5 degrees
     * above it from this air's refraction table (the one the visible times use), higher by direct traces; below the sea horizon
     * the refraction there. Traces rays the first time: not on the main thread.
     */
    @JvmOverloads
    fun getRefractionFor(date: LocalDate, geo: GeoLocation, event: SolarEvent, observerHeightM: Double? = null, groundM: Double? = null, nearM: Double? = null, ofSet: Boolean = false): AirRefraction {
        val ho = if (observerHeightM != null && observerHeightM.isFinite()) observerHeightM else max(0.0, geo.elevation)
        val floorM = if (ho < 0) min(if (groundM != null && groundM.isFinite()) groundM else ho, ho) else 0.0
        val R = earthRadius * 1000
        val provided = atmosphereFor(date, event, geo, ho, ofSet = ofSet)
        val atm = provided ?: Refraction.atmosphereFromSpec(ho, null)
        // as getHorizonThresholds: without a provider, the ISA trace scaled to the default sea-level refraction
        val scale = if (provided != null) 1.0 else {
            val k = "isa0|$R"
            val isa = synchronized(horizonCache) { horizonCache[k] } ?: doubleArrayOf(0.0, atm.refraction(0.0, 0.0, R)).also { synchronized(horizonCache) { horizonCache[k] = it } }
            refraction / isa[1]
        }
        val seaAlt = atm.seaHorizon(ho, R, floorM)
        val table = refractionLadder(atm.key, ho, R, seaAlt, floorM, null).upTo(seaAlt + 5, atm)
        val A = table.a
        val tab = table.refr
        val n = A.size
        val above = HashMap<Long, Double>()// traced above the table, by 0.01 degree
        fun refr(a: Double): Double {
            if (a <= A[0]) return scale * tab[0]
            if (a >= A[n - 1]) {
                val k = Math.round(a * 100)
                return scale * synchronized(above) { above.getOrPut(k) { atm.refraction(ho, k / 100.0, R, floorM) } }
            }
            var i = 0
            var j = n - 1
            while (j - i > 1) { val m = (i + j) shr 1; if (A[m] <= a) i = m else j = m }
            val v = tab[i] + (tab[j] - tab[i]) * (a - A[i]) / (A[j] - A[i])
            return scale * (if (v.isFinite()) v else atm.refraction(ho, a, R, floorM))
        }
        val terrainRays = terrainRays
        val terrainImages = terrainImages
        // a point's own floor holds from nearM out (as getHorizonThresholds: the server's min_km, 1 km when not given)
        val nearDist = if (nearM != null && nearM.isFinite()) nearM else 1000.0
        fun nearFor(fl: Double): NearFloor? = if (nearDist > 0 && fl > floorM) NearFloor(nearDist, floorM) else null
        fun elevationOver(fl: Double, hm: Double, dm: Double) =
            if (terrainRays) Refraction.terrainElevation(atm, ho, hm, dm, R, fl, terrainImages, nearFor(fl))
            else Refraction.geometricElevation(ho, hm, dm, R) + Refraction.terrestrialRefraction(atm, ho, hm, kotlin.math.hypot(dm, (R + hm) * cos(dm / R) - (R + ho)))
        val seaOver = HashMap<Double, Double>()
        // as computeThresholds reduces a DEM point
        fun ridge(p: DemHorizonPoint): Double {
            val fl = p.floorM?.takeIf { it.isFinite() } ?: floorM
            fun seaAltOver(f: Double) = synchronized(seaOver) { seaOver.getOrPut(f) { atm.seaHorizon(ho, R, f, nearFor(f)) } }
            var a = elevationOver(fl, p.heightM, p.distanceKm * 1000)
            var farM = p.distanceKm * 1000
            for (alt in p.alternates) { a = max(a, elevationOver(fl, alt[1], alt[0] * 1000)); farM = max(farM, alt[0] * 1000) }
            if (Refraction.floorHorizonCounts(atm, ho, p.heightM, farM, fl, R, terrainRays)) a = max(a, seaAltOver(fl))
            return max(a, seaAltOver(min(floorM, fl)))
        }
        return AirRefraction(provided != null, ::refr, { hm, dm -> elevationOver(floorM, hm, dm) }, ::ridge, getApparentSolarRadius(date))
    }

    /**
     * [body], its time and CPU added to this thread's log (the rays it traces are counted where they are traced). Within another
     * (a sea horizon a ridge asks for), its time is its own kind's, not the outer's.
     */
    private fun <T> traced(rays: Rays, body: () -> T): T {
        val log = timing.get() ?: return body()
        val outer = log.tracing
        val c0 = if (outer == null) threadCpuNanos() else 0L// this thread's own share (the cores' is added by onCores; this one waits meanwhile)
        log.turnTo(rays)
        try { return body() } finally {
            log.turnTo(outer)
            if (outer == null) log.addCpu(c0, threadCpuNanos())
        }
    }

    /**
     * The profile's thresholds ([Thresholds]), traced as they are read, on the calling thread. [base]: the surface rays come down to
     * within [nearM] of the eye.
     */
    private fun computeThresholds(profile: HorizonProfile, atm: Medium, remake: () -> Medium, ho: Double, floorM: Double, R: Double, scale: Double, base: Double = floorM, nearM: Double = 0.0): Thresholds {
        // The thresholds are cached and trace their points lazily (as they are read), so these closures outlive this call. They hold
        // the medium (a megabyte or more, with its siblings' copies for the other cores) only weakly, as PathAir.media does, and
        // get it again (PathAir's recent ones, else built again) if the GC dropped it: held strongly, the cache's thresholds kept
        // every one and the app ran out of memory.
        // A 1D air (no path) is small and kept, so a GC never has it rebuilt on every read; only a path medium (hasHeightAt) is weak.
        val kept = if (atm.hasHeightAt) null else atm
        val atmRef = java.lang.ref.WeakReference(atm)
        fun air(): Medium {
            val m = kept ?: atmRef.get() ?: remake()
            return spotCore.get()?.let { m.sibling(it) } ?: m
        }
        /** a floor's NearFloor: the base surface within nearM, where the floor is higher */
        fun nearFor(fl: Double): NearFloor? = if (nearM > 0 && fl > base) NearFloor(nearM, base) else null
        val near = nearFor(floorM)
        val airKey = atm.key
        val isPath = atm.hasHeightAt
        fun floorOf(p: DemHorizonPoint) = p.floorM?.takeIf { it.isFinite() } ?: floorM
        /** the water (or level ground) horizon over a floor, per floor height; each is traced when a point over it is */
        val seaAlts = HashMap<Double, Double>()
        fun seaAltOver(fl: Double): Double = seaAlts.getOrPut(fl) { timing.get()?.let { it.rays++ }; traced(Rays.SEA) { air().seaHorizon(ho, R, fl, nearFor(fl)) } }
        // Behind a ridge its floor says nothing, but the sea (or the basin floor) is still there: no ray aimed below its horizon gets
        // past, so a point seen lower than that (a hilltop with the open sea beyond) is hidden by it
        val lowFloor = min(base, floorM)
        // Each is a search of several rays, so they wait until a point or a time is traced: a spot ruled out before that (cannotBeat)
        // needs none, only an altitude they are not below (seaBound)
        val seaAlt by lazy { seaAltOver(floorM) }
        val exactLowSea = lazy { seaAltOver(lowFloor) }
        val lowSea by exactLowSea
        /** a surface as far below lowFloor as the eye is above it (or the lowest land): what a ray at seaBound may come down to */
        val deepFloor = max(Refraction.LOWEST_LAND_M, lowFloor - (ho - lowFloor))
        // A ray that bends towards the Earth by at least c is at every distance no higher than one that bends by c all along, which
        // aimed at an angle a below level comes down a^2 / (2 (1/R - c)) (small angles; SEA_BOUND_MARGIN covers their error). Aimed
        // lower than this it meets the surface, whatever the air: the sea horizon over lowFloor is not below it. NaN: not known.
        val seaBound by lazy {
            val fall = 2 * (ho - lowFloor)
            if (!(fall > 0) || deepFloor >= lowFloor) return@lazy Double.NaN
            val steepest = 2 * sqrt(fall / R)// twice the straight line's: checked below
            val a = SEA_BOUND_MARGIN * sqrt(fall * max(0.0, 1 / R - air().minCurvature(deepFloor, ho, steepest)))
            if (a <= steepest) -a / DEG else Double.NaN
        }
        /** an altitude the sea horizon over lowFloor is not below; itself once it is known */
        fun leastSea() = if (exactLowSea.isInitialized() || seaBound.isNaN()) lowSea else seaBound
        /**
         * The rays that tell which ridges stand clear of the sea horizon ([aboveSea], clearFrom): a table's nodes from the step at or
         * below seaBound, so the sea horizon need not be known. Null: that horizon is a formula in this air (no path), or not bounded, or every ray counts.
         */
        val openLadder by lazy {
            if (!isPath || earlySunImages || seaBound.isNaN()) null
            else refractionLadder(airKey, ho, R, floor(seaBound / LADDER_STEP_DEG) * LADDER_STEP_DEG, floorM, near)
        }
        /** the lowest altitude a ray is known to clear the surface at, and the highest one is known to meet it at */
        var clearAt = Double.POSITIVE_INFINITY
        var meetsAt = Double.NEGATIVE_INFINITY
        /**
         * Whether a point seen at [a] surely stands above the sea horizon over floorM (so over lowFloor too): the ray of the table's
         * node under it clears the surface. The same for a point whichever was asked about first.
         */
        fun aboveSea(a: Double): Boolean {
            val open = openLadder ?: return false
            val under = open.nodeUnder(a)
            if (under >= clearAt) return true
            if (under <= meetsAt || !(under > seaBound)) return false
            val clears = traced(Rays.TABLE) { open.ray(under, air()) }.isFinite()
            if (clears) clearAt = under else meetsAt = under
            return clears
        }
        val points = profile.points
        val n = points.size
        require(n >= 2) { "Horizon profile needs at least two points" }
        /** a point's azimuth in [0, 360) */
        fun azOf(i: Int) = ((points[i].azimuthDeg % 360) + 360) % 360
        /** the points by azimuth (a stable sort: equal azimuths keep the profile's order) */
        val order = (0 until n).sortedBy { azOf(it) }
        /** each point's apparent elevation (the sea horizon over its floor where that is higher), NaN until traced */
        val apps = DoubleArray(n) { Double.NaN }
        fun traceRidge(i: Int) = traced(Rays.RIDGES) {
            /** the horizon over the point's floor, where that counts */
            var over = Double.NaN
            val a = when (val p = points[i]) {
                is ObservedHorizonPoint -> { if (!aboveSea(p.elevationDeg)) over = seaAlt; p.elevationDeg }
                is DemHorizonPoint -> {
                    val fl = floorOf(p)
                    fun elevation(hm: Double, dm: Double) = if (terrainRays) Refraction.terrainElevation(air(), ho, hm, dm, R, fl, terrainImages, nearFor(fl))
                    else Refraction.geometricElevation(ho, hm, dm, R) + Refraction.terrestrialRefraction(air(), ho, hm, kotlin.math.hypot(dm, (R + hm) * cos(dm / R) - (R + ho)))
                    timing.get()?.let { it.rays += 1 + p.alternates.size }
                    var e = elevation(p.heightM, p.distanceKm * 1000)
                    var farM = p.distanceKm * 1000
                    for (alt in p.alternates) { e = max(e, elevation(alt[1], alt[0] * 1000)); farM = max(farM, alt[0] * 1000) }
                    if (Refraction.floorHorizonCounts(air(), ho, p.heightM, farM, fl, R, terrainRays)) over = seaAltOver(fl)
                    e
                }
            }
            apps[i] = if (over.isNaN() && aboveSea(a)) a else max(if (over.isNaN()) a else max(a, over), lowSea)
        }
        /** the k-th point by azimuth's apparent elevation */
        fun appAt(k: Int): Double {
            val i = order[k]
            if (apps[i].isNaN()) traceRidge(i)
            return apps[i]
        }

        val ladder by lazy { refractionLadder(airKey, ho, R, seaAlt, floorM, near) }
        /**
         * From the table; a direct trace where one of its nodes is a blocked ray. In a forecast's air (a path) always by a ray of its
         * own: the table is checked at its midpoints only, and where such air changes sharply it was up to 0.9 s of sunrise off between
         * them, while a day's Sun crosses too few ridges for it to save any time.
         */
        fun refrAt(a: Double): Double {
            val open = aboveSea(a)
            // a ridge below the level horizon over floorM: outside the table, and beyond the ridge only lowFloor holds
            if (!open && a < seaAlt) return scale * traced(Rays.TABLE) { air().refraction(ho, max(a, lowSea + 1e-7), R, lowFloor) }
            if (isPath) {
                timing.get()?.let { it.rays++ }
                // (the grazing ray itself is nudged up as the table's first node is)
                val own = if (open || !(ho > floorM || near != null)) a else max(a, seaAlt + 1e-7)
                return scale * traced(Rays.TABLE) { air().refraction(ho, own, R, floorM, near) }
            }
            return scale * traced(Rays.TABLE) { val m = air(); ladder.at(a, m).let { if (it.isFinite()) it else m.refraction(ho, a, R, floorM, near) } }
        }
        /** (-Infinity: the lowest threshold, the sea horizon's over lowFloor) */
        fun thrFloor(app: Double): Double {
            // no point is seen below seaBound; a ray leads to the same altitude whatever surface it clears, so one that would meet
            // this one is let down to deepFloor, and the sea horizon need not be known
            if (!seaBound.isNaN()) {
                val a = max(app, seaBound)
                val r = scale * traced(Rays.TABLE) { refractionLadder(airKey, ho, R, seaBound, deepFloor, null).bound(a, air()) }
                if (r.isFinite()) return a - r - THRESHOLD_SLACK_DEG
            }
            val a = if (app == Double.NEGATIVE_INFINITY) lowSea else app
            val r = scale * traced(Rays.TABLE) {
                if (a < seaAlt) air().refraction(ho, if (a == lowSea) a + 1e-7 else a, R, lowFloor)
                else ladder.ray(if (a == seaAlt && (ho > floorM || near != null)) a + 1e-7 else a, air())
            }
            return if (r.isFinite()) a - r - THRESHOLD_SLACK_DEG else Double.NEGATIVE_INFINITY
        }
        /** a ray from a ridge that the forecast's air holds was met (Thresholds.held) */
        var th: Thresholds? = null
        var held = false
        /** the true altitude the ray at an apparent one leads to; NaN: to none */
        fun trueAt(app: Double): Double {
            val t = app - refrAt(app)
            if (isPath && t.isNaN()) { held = true; th?.held = true }
            return t
        }
        val azimuthDeg = DoubleArray(n) { azOf(order[it]) }
        val thrAt: (Int) -> Double
        val lowestThr: () -> Double
        if (earlySunImages) {
            // the lowest true altitude a ray at or above each table node reaches: it needs the table as high as the highest point,
            // so every point is traced first, as before
            for (k in 0 until n) appAt(k)
            val maxApp = apps.max()
            val tb = traced(Rays.TABLE) { ladder.upTo(maxApp, air()) }
            val A = tb.a
            val tab = tb.refr
            val N = tab.size
            val lowestAbove = DoubleArray(N + 1) { Double.POSITIVE_INFINITY }
            for (k in N - 1 downTo 0) lowestAbove[k] = min(lowestAbove[k + 1], if (tab[k].isFinite()) A[k] - scale * tab[k] else Double.POSITIVE_INFINITY)
            val thr = DoubleArray(n) { k ->
                val app = appAt(k)
                val t = trueAt(app)
                var j = 0
                while (j < N && A[j] <= app) j++
                min(t, lowestAbove[j])
            }
            thrAt = { thr[it] }
            lowestThr = { thr.min() }
        } else {
            // (NaN is an answer too: a ray that leads nowhere. It is not traced again)
            val thr = DoubleArray(n) { Double.NaN }
            val done = BooleanArray(n)
            thrAt = { k ->
                if (!done[k]) { thr[k] = trueAt(appAt(k)); done[k] = true }
                thr[k]
            }
            lowestThr = { (if (openLadder != null) thrFloor(Double.NEGATIVE_INFINITY) else Double.NEGATIVE_INFINITY).let { if (it.isFinite()) it else lowSea - refrAt(lowSea) } }
            // every point is at or above the sea horizon over lowFloor (lowSea), so its threshold is at or above that horizon's: the
            // true altitude climbs with the apparent one, but for the part of a degree it can fall by in an inversion (clearFrom),
            // well within the margin the search for the time starts with
        }
        // A ridge is never seen below its geometric elevation less a margin that follows from the air: a ray bending away from
        // the Earth with curvature c over a length L arrives at most c L / 2 under the straight line (terrestrialRefraction's
        // formula at the air's least curvature), and the tracer stops within RAY_TOLERANCE_M of the target. Apparent is then at
        // least max(that, sea horizon).
        val bend by lazy {
            var top = ho
            var far = 1.0
            var steepest = 0.0
            fun take(km: Double, m: Double) { top = max(top, m); far = max(far, km * 1000); steepest = max(steepest, abs(m - ho) / (km * 1000)) }
            for (p in points) if (p is DemHorizonPoint) { take(p.distanceKm, p.heightM); for (alt in p.alternates) take(alt[0], alt[1]) }
            max(0.0, -air().minCurvature(min(base, floorM), top + far * far / (8 * R), min(1.0, steepest)))
        }
        fun lowestSeen(distKm: Double, heightM: Double): Double {
            val d = distKm * 1000
            val straight = Refraction.geometricElevation(ho, heightM, d, R)
            val low = straight - (bend * d / 2 + RAY_TOLERANCE_M / d) / DEG
            val sharpest = (if (bend > 0) null else air().sharpest()) ?: return low
            // Air that bends every ray on the way towards the Earth by at least c lifts the ridge by c L / 2. On the way: no farther under
            // the straight line than the Earth's curve takes it, nor over it than the sharpest bending does, and no steeper
            val over = max(0.0, sharpest - 1 / R)
            val steep = abs(heightM - ho) / d + max(1 / R, over) * d
            if (!(steep < 1)) return low
            val c = air().minCurvature(min(ho, heightM) - d * d / (8 * R), max(ho, heightM) + over * d * d / 8, steep)
            return max(low, straight + (max(0.0, c) * (1 - steep * steep) * d / 2 - RAY_MISS_M / d) / DEG)
        }
        val lows = DoubleArray(n) { Double.NaN }
        fun lowestAt(k: Int): Double {
            if (!apps[order[k]].isNaN()) return apps[order[k]]
            if (lows[k].isNaN()) lows[k] = when (val p = points[order[k]]) {
                is ObservedHorizonPoint -> p.elevationDeg
                is DemHorizonPoint -> p.alternates.fold(lowestSeen(p.distanceKm, p.heightM)) { g, alt -> max(g, lowestSeen(alt[0], alt[1])) }
            }
            return max(leastSea(), lows[k])
        }
        // The higher a ray starts from level up, the steeper it crosses each layer, so the true altitude it leads to climbs with it;
        // but one so near level that a duct above the eye turns it back down is like one aimed below level
        val climbDeg by lazy { max(0.0, air().trapLimit(ho, 0.0, R) ?: 0.0) }
        val dipDeg by lazy {
            val sea = if (seaBound.isNaN()) lowSea else seaBound
            if (sea < 0) -sea * air().thresholdDip(if (seaBound.isNaN()) lowFloor else deepFloor, ho, R) else 0.0
        }
        /**
         * Whether a ridge seen no lower than an altitude surely hides a Sun whose edge is at true altitude [t]: no ray aimed there or
         * higher leads below t. Looked into for altitudes from [from] up; false where it can't be told.
         */
        fun clearFrom(t: Double, from: Double): (Double) -> Boolean = traced(Rays.TABLE) {
            val m = air()
            // every ridge asked about is then clear of the sea horizon
            if (aboveSea(from)) return@traced openLadder!!.clearFrom(t + LEAST_SLACK_DEG, from, climbDeg, dipDeg, scale, m).let { over -> { a -> a >= from && a >= over } }
            val over = ladder.clearFrom(t + LEAST_SLACK_DEG, from, climbDeg, dipDeg, scale, m)
            // a ridge below seaAlt is seen past floorM's surface, over lowFloor's; its threshold is from a ray of its own (refrAt)
            val overLow = if (from >= seaAlt || over > seaAlt) Double.POSITIVE_INFINITY
            else refractionLadder(airKey, ho, R, lowSea, lowFloor, null).clearFrom(t + THRESHOLD_SLACK_DEG, from, climbDeg, dipDeg, scale, m)
            return@traced { a -> a >= if (a < seaAlt) overLow else over }
        }
        /** how far the true altitude can fall between two apparent ones, below level (Medium.fallBelow) */
        val fall by lazy { if (earlySunImages) null else air().fallBelow(if (seaBound.isNaN()) lowFloor else deepFloor, ho, R, scale) }
        /** the rays traced for sureFrom, by apparent altitude, and what thrFloor gives for each */
        val sureApp = DoubleArray(SURE_RAYS)
        val sureThr = DoubleArray(SURE_RAYS)
        var sures = 0
        /**
         * The least apparent altitude found, at or above [from], such that every ridge seen at it or higher surely has a threshold above
         * [top] (Infinity: none found), from a few rays ([most] new ones) and no ridge's. From level up the true altitude only climbs with
         * the apparent one; below it, it can fall by fallBelow, so a ray that leads well above top answers for those up to some way above
         * it, where the next is traced. [until]: no ridge is seen higher.
         */
        fun sureFrom(from: Double, top: Double, until: Double, most: Double): Double {
            // (where a duct above the eye turns rays aimed above level back down, the ridges are traced)
            val f = (if (climbDeg > 0) null else fall) ?: return Double.POSITIVE_INFINITY
            if (!from.isFinite()) return Double.POSITIVE_INFINITY
            /** how far up the i-th ray answers for */
            fun reach(i: Int): Double {
                val spare = sureThr[i] - top
                if (!(spare > 0)) return Double.NEGATIVE_INFINITY
                if (sureApp[i] >= 0 || f(sureApp[i], 0.0) < spare) return Double.POSITIVE_INFINITY
                var lo = sureApp[i]
                var hi = 0.0
                repeat(12) { val m = (lo + hi) / 2; if (f(sureApp[i], m) < spare) lo = m else hi = m }
                return lo
            }
            var left = most
            var step = SURE_STEP_DEG
            var start = from
            var a = from
            while (true) {
                // the highest ray at or below a that is known
                var i = sures - 1
                while (i >= 0 && sureApp[i] > a) i--
                val to = if (i >= 0) reach(i) else Double.NEGATIVE_INFINITY
                if (!(to > a + SURE_STEP_DEG / 10)) {
                    if (i >= 0 && sureApp[i] == a) {
                        a += step
                        step *= 2
                        start = a
                        if (a > until) return Double.POSITIVE_INFINITY
                        continue
                    }
                    if (left-- < 1 || sures == SURE_RAYS) return Double.POSITIVE_INFINITY
                    val t = thrFloor(a)
                    for (j in sures downTo i + 2) { sureApp[j] = sureApp[j - 1]; sureThr[j] = sureThr[j - 1] }
                    sureApp[i + 1] = a
                    sureThr[i + 1] = t
                    sures++
                    continue
                }
                if (to == Double.POSITIVE_INFINITY) return start
                a = to
            }
        }
        return Thresholds(azimuthDeg, ::appAt, thrAt, lowestThr, ::lowestAt, ::clearFrom, ::thrFloor, { !apps[order[it]].isNaN() }, ::sureFrom, { dipDeg }) { climbDeg }.also { th = it; it.held = held }
    }

    /**
     * [work] for 0 until [n], shared out among up to [parallelism] cores of the [Calculations] pool, each core with its own copy
     * of [atm] ([Medium.sibling]); on this thread with [atm] itself when the medium has no copies or there is one item. The
     * results in order, the same either way.
     *
     * Each core takes the next item as soon as it is done with one, rather than a fixed share: a phone's cores are not alike (a
     * few fast, the rest slower, power-saving ones) nor are the items (a far ridge's ray is longer), and a fixed share would
     * have the whole wait for the slowest core's. Which core traces an item doesn't change its answer.
     */
    private fun <T> onCores(n: Int, atm: Medium, work: (Medium, Int) -> T): List<T> {
        val k = if (n < 2 || spotCore.get() != null || atm.sibling(1) == null) 1 else min(n, min(parallelism, Calculations.pool.size))
        val log = timing.get()
        log?.let { it.cores = max(it.cores, k) }
        if (k <= 1) return List(n) { work(atm, it) }// on this thread: getHorizonThresholds counts its CPU
        val out = arrayOfNulls<Any?>(n)
        val next = AtomicInteger()
        Calculations.pool.parallelFor(k) { c ->
            val c0 = threadCpuNanos()
            val m = atm.sibling(c)!!
            while (true) {
                val i = next.getAndIncrement()
                if (i >= n) break
                out[i] = work(m, i)
            }
            log?.addCpu(c0, threadCpuNanos())
        }
        @Suppress("UNCHECKED_CAST")
        return out.toList() as List<T>
    }

    private fun refractionLadder(airKey: String, ho: Double, R: Double, seaAlt: Double, floorM: Double, near: NearFloor?): RefractionLadder {
        val key = listOf(airKey, ho, R, seaAlt, floorM, near?.m, near?.floorM).joinToString("|")
        return synchronized(refrTableCache) { refrTableCache.getOrPut(key) { RefractionLadder(ho, R, seaAlt, floorM, near) } }
    }

    /**
     * Refraction versus apparent altitude from the sea horizon up: a node every 0.1 deg, the gaps between them refined near the
     * horizon. A single altitude ([at]) takes only the rays its own part of the table needs: a day's Sun crosses a narrow band of it,
     * and every gap's nodes are the same whichever others are traced. It holds no air (each caller passes its own), and no lock while
     * tracing: two threads may trace the same gap, to the same values.
     */
    private inner class RefractionLadder(val ho: Double, val R: Double, val seaAlt: Double, val floorM: Double, val near: NearFloor?) {
        private val step = LADDER_STEP_DEG
        private val nodes = ConcurrentHashMap<Int, DoubleArray>()
        /** gap g: from node g to node g + 1, its first node and those between them, and which of its parts are rough */
        private val gaps = ConcurrentHashMap<Int, RefractionTable>()
        /** the rays traced one by one, by altitude */
        private val rays = ConcurrentHashMap<Double, Double>()
        /** and those that only bound what can be seen (Medium.boundRefraction) */
        private val bounds = ConcurrentHashMap<Double, Double>()

        private fun altitude(i: Int) = if (i == 0 && (ho > floorM || near != null)) seaAlt + 1e-7 else seaAlt + i * step

        /** the highest node at or below [a] (below the lowest: -Infinity) */
        fun nodeUnder(a: Double): Double {
            var g = floor((a - seaAlt) / step).toInt()
            while (altitude(g + 1) <= a) g++
            while (g >= 0 && altitude(g) > a) g--
            return if (g < 0) Double.NEGATIVE_INFINITY else altitude(g)
        }

        fun ray(a: Double, atm: Medium): Double = rays[a] ?: atm.refraction(ho, a, R, floorM, near).also { v ->
            rays[a] = v
            timing.get()?.let { it.rays++ }
        }

        fun bound(a: Double, atm: Medium): Double = bounds[a] ?: atm.boundRefraction(ho, a, R, floorM).also { v ->
            bounds[a] = v
            timing.get()?.let { it.rays++ }
        }

        /** A part of a gap between two neighbouring nodes. */
        private inner class Part(val p: Double, val q: Double, val rough: Boolean)

        /** The part of gap [g] reached by going, at each middle, to its lower half where [lower] says so: halved as traceGaps does. */
        private fun part(g: Int, atm: Medium, lower: (Double) -> Boolean): Part {
            var p = altitude(g)
            var q = altitude(g + 1)
            var depth = 0
            while (p < seaAlt + 1) {
                val m = (p + q) / 2
                if (abs(ray(m, atm) - (ray(p, atm) + ray(q, atm)) / 2) <= 1e-4) break
                val low = lower(m)
                if (depth == GAP_HALVINGS) return if (low) Part(p, m, true) else Part(m, q, true)
                if (low) q = m else p = m
                depth++
            }
            return Part(p, q, false)
        }

        /** Refraction at [a] by cubic Hermite interpolation on the table's (uneven) nodes, or by its own ray where the table is rough. */
        fun at(a: Double, atm: Medium): Double {
            var g = max(0, floor((a - seaAlt) / step).toInt())
            while (altitude(g + 1) <= a) g++
            while (g > 0 && altitude(g) > a) g--
            val own = part(g, atm) { a < it }
            if (own.rough) return ray(a, atm)
            val p = own.p
            val q = own.q
            val fp = ray(p, atm)
            val fq = ray(q, atm)
            /** the slope at x1, from its neighbours */
            fun slope(x0: Double, x1: Double, x2: Double): Double {
                val h0 = x1 - x0
                val h1 = x2 - x1
                return ((ray(x1, atm) - ray(x0, atm)) / h0 * h1 + (ray(x2, atm) - ray(x1, atm)) / h1 * h0) / (h0 + h1)
            }
            val sp = if (p > altitude(g)) slope(part(g, atm) { p <= it }.p, p, q)
            else if (g > 0) slope(part(g - 1, atm) { false }.p, p, q)
            else (fq - fp) / (q - p)
            val sq = slope(p, q, if (q < altitude(g + 1)) part(g, atm) { q < it }.q else part(g + 1, atm) { true }.q)
            val h = q - p
            val t = (a - p) / h
            val t2 = t * t
            val t3 = t2 * t
            return (2 * t3 - 3 * t2 + 1) * fp + (t3 - 2 * t2 + t) * h * sp + (-2 * t3 + 3 * t2) * fq + (t3 - t2) * h * sq
        }

        /**
         * An apparent altitude from which up no ray leads below true altitude [t], as low as can be shown, but not looked for below
         * [from]; seaAlt where that holds for every ray.
         *
         * The true altitude a ray leads to climbs with the apparent one from [climb] (level, unless a duct lies above the eye) up:
         * the higher a ray starts, the steeper it crosses each layer. A ray aimed below level turns back up at its lowest point, and just under a layer that bends light
         * more than the air beneath it (an inversion) its refraction can grow faster than it is raised: there the true altitude
         * falls, by up to [dip] (Medium.thresholdDip) and within a few thousandths of a degree, which rays here and there can miss.
         * So a ray below [climb] is to lead that much above t: then no higher one leads below it.
         */
        fun clearFrom(t: Double, from: Double, climb: Double, dip: Double, scale: Double, atm: Medium): Double {
            fun over(a: Double): Double = ray(a, atm).let { if (it.isFinite()) a - scale * it - t else Double.NEGATIVE_INFINITY }// no such ray: not known
            val level = max(0, kotlin.math.ceil((climb - seaAlt) / step).toInt())
            var low = altitude(level)
            if (over(low) < 0) {
                var below = low
                var up = 0.5
                while (over(low) < 0) { below = low; low += up; up *= 2; if (low > 90) return Double.POSITIVE_INFINITY }
                while (low - below > THRESHOLD_SLACK_DEG) { val m = (low + below) / 2; if (over(m) < 0) below = m else low = m }
                return low
            }
            fun clear(a: Double) = over(a) >= if (a < climb) dip else 0.0
            var below = max(from, seaAlt)
            if (below >= low || clear(below)) return min(below, low)
            while (low - below > LEAST_SLACK_DEG) { val m = (low + below) / 2; if (clear(m)) low = m else below = m }
            return low
        }

        /** The whole table up to half a degree above [maxApp]. */
        fun upTo(maxApp: Double, atm: Medium): RefractionTable =
            table(0, kotlin.math.ceil((max(maxApp, seaAlt) + 0.5 - seaAlt) / step).toInt() - 1, atm)

        private fun table(from: Int, to: Int, atm: Medium): RefractionTable {
            traceGaps((from..to).filter { !gaps.containsKey(it) }, atm)
            val parts = (from..to).map { gaps[it]!! }
            val end = nodes[to + 1]!!
            return RefractionTable(parts.flatMap { it.a.asList() }.plus(end[0]).toDoubleArray(), parts.flatMap { it.refr.asList() }.plus(end[1]).toDoubleArray(),
                parts.flatMap { it.rough.asList() }.plus(false).toBooleanArray())
        }

        /** Every node, and the refinement of every gap, is rays of its own: shared out among the cores (onCores), the same table as on one. */
        private fun traceGaps(wanted: List<Int>, atm: Medium) {
            if (wanted.isEmpty()) return
            val ends = wanted.flatMap { listOf(it, it + 1) }.distinct().filter { !nodes.containsKey(it) }
            val traced = onCores(ends.size, atm) { m, k -> val a = altitude(ends[k]); doubleArrayOf(a, m.refraction(ho, a, R, floorM, near)) }
            for (k in ends.indices) nodes[ends[k]] = traced[k]
            // The gaps near the sea horizon are halved until the refraction is linear across them (at most GAP_HALVINGS times). Each round
            // halves all the gaps still open at once, so the rays of a round (most in a few gaps, the ones nearest the horizon)
            // are shared out among the cores too. The same table as halving them one gap at a time, depth first.
            class Gap(val g: Int, val p: DoubleArray, val q: DoubleArray, val depth: Int) {
                var mid: DoubleArray? = null; var rough = false; var done = !(p[0] < seaAlt + 1)
            }
            var parts: List<Gap> = wanted.map { Gap(it, nodes[it]!!, nodes[it + 1]!!, 0) }
            var refined = 0
            while (true) {
                val open = parts.filter { !it.done }
                if (open.isEmpty()) break
                val mids = onCores(open.size, atm) { m, i -> val am = (open[i].p[0] + open[i].q[0]) / 2; doubleArrayOf(am, m.refraction(ho, am, R, floorM, near)) }
                refined += open.size
                val next = ArrayList<Gap>(parts.size + open.size)
                var k = 0
                for (g in parts) {
                    if (g.done) { next.add(g); continue }
                    val m = mids[k++]
                    val lin = (g.p[1] + g.q[1]) / 2
                    when {
                        abs(m[1] - lin) <= 1e-4 -> next.add(g.apply { done = true })
                        g.depth < GAP_HALVINGS -> { next.add(Gap(g.g, g.p, m, g.depth + 1)); next.add(Gap(g.g, m, g.q, g.depth + 1)) }
                        else -> next.add(g.apply { mid = m; rough = true; done = true })
                    }
                }
                parts = next
            }
            timing.get()?.let { it.rays += ends.size + refined }
            for ((g, own) in parts.groupBy { it.g }) {
                val at = ArrayList<DoubleArray>()
                val rough = ArrayList<Boolean>()
                for (part in own) {
                    at.add(part.p); rough.add(part.rough)
                    if (part.rough) { at.add(part.mid!!); rough.add(true) }
                }
                gaps[g] = RefractionTable(DoubleArray(at.size) { at[it][0] }, DoubleArray(at.size) { at[it][1] }, rough.toBooleanArray())
            }
        }
    }

    /**
     * About how far (deg) the horizon stands above the Sun at a moment, for one spot: the least apparent elevation its geometry allows
     * across the disk (no ridge traced) less the Sun's true altitude. The lower, the sooner the Sun is likely seen from there. It only
     * orders the spots ([fromSet]), so it can be this rough.
     */
    private fun horizonAboveSun(date: LocalDate, geo: GeoLocation, profile: HorizonProfile, event: SolarEvent, observerHeightM: Double?, groundM: Double?, nearM: Double?, jd: Double, lowest: LowestTerrain?): Double {
        val th = horizonThresholds(date, geo, profile, event, observerHeightM, groundM, nearM, lowest, ofSet = true)
        val (alt, sunAz) = sunTrue(jd, geo)
        val half = getApparentSolarRadius(date) / max(cos(alt * DEG), 1e-6)
        var least = Double.POSITIVE_INFINITY
        var nearest = 0
        var off = Double.POSITIVE_INFINITY
        for (k in th.azimuthDeg.indices) {
            val d = abs(((th.azimuthDeg[k] - sunAz) % 360 + 540) % 360 - 180)
            if (d < off) { off = d; nearest = k }
            if (d <= half) least = min(least, th.lowestAt(k))
        }
        return (if (least.isFinite()) least else th.lowestAt(nearest)) - alt
    }

    /**
     * Whether a spot's visible sunrise (sunset) is sure to come no earlier (later) than [last] (JD), told quickly: most spots are ruled
     * out so in ordinary air. Going back from then (forward, at sunset) minute by minute, the Sun only sinks until its top is below
     * the lowest threshold, the sea horizon's; in each minute it is no higher than at the minute's end nearer [last], and its limb no
     * farther in azimuth than sd / cos(altitude) from its path. If in every minute the top of the disk is below every threshold along
     * that stretch, the spot is not seen sooner. Each stretch's thresholds come from its lowest apparent elevation through single rays
     * (thrFloor), at THRESHOLD_LEVEL_DEG steps below it: thresholds climb with the apparent elevation, but for the dipDeg they can fall
     * by below level in an inversion. Where that doesn't settle it, the points' own thresholds do: of those not seen high enough for a few
     * rays to answer for them (sureFrom), which in an inversion, where dipDeg is large, is most of what there is to trace. False whenever
     * this cannot be shown. The whole Sun ([full]) needs the lowest point of its edge clear too, straight below its centre, so there it is
     * enough that that point is below them.
     */
    private fun cannotBeat(th: Thresholds, geo: GeoLocation, sd: Double, dir: Int, last: Double, full: Boolean): Boolean {
        /** how far above the centre (deg) the point is that must clear the horizon for the Sun to count as seen */
        val needed = if (full) -sd else sd
        val floor0 = th.thrFloor(Double.NEGATIVE_INFINITY)
        if (!floor0.isFinite()) return false
        val az = th.azimuthDeg
        val n = az.size
        /** the lowest [of] the points from a to b (deg, a <= b) and the one beyond each end */
        fun least(a: Double, b: Double, of: (Int) -> Double): Double {
            if (b - a >= 360) return az.indices.minOf(of)
            val a0 = (a % 360 + 360) % 360
            val b0 = a0 + (b - a)
            var i = az.binarySearch(a0).let { if (it < 0) -it - 1 else it }
            while (i > 0 && az[i - 1] >= a0) i--
            i--
            var m = Double.POSITIVE_INFINITY
            for (k in 0..n) {// from the point before a to the first at or past b, around 360 if need be
                val j = Math.floorMod(i, n)
                m = min(m, of(j))
                if (az[j] + 360 * Math.floorDiv(i, n) >= b0) break
                i++
            }
            return m
        }
        val levels = HashMap<Int, Double>()
        fun floorAt(app: Double): Double {
            val q = floor(app / THRESHOLD_LEVEL_DEG).toInt()
            // from climbDeg up the true altitude only climbs with the apparent one, whatever the inversion; below it that is for sureFrom
            val dip = if (q * THRESHOLD_LEVEL_DEG >= th.climbDeg) 0.0 else th.dipDeg
            if (dip == Double.POSITIVE_INFINITY || dip > 0 && th.climbDeg == 0.0) return Double.NEGATIVE_INFINITY
            // below the sea horizon a ray meets the surface: there the sea horizon's threshold, the lowest
            return levels.getOrPut(q) { th.thrFloor(q * THRESHOLD_LEVEL_DEG).let { if (it.isFinite()) it else floor0 - th.dipDeg + dip } } - dip
        }
        val lowest = floor0 - min(th.dipDeg, COARSE_MARGIN_DEG)// no threshold is below this
        var (altHi, azHi) = sunTrue(last, geo)
        var k = 1
        while (k <= 720 && altHi + sd >= lowest) {// half a day at most
            val (alt, az0) = sunTrue(last - dir * k / 1440.0, geo)
            val azLo = az0 + 360 * Math.round((azHi - az0) / 360)
            val pad = sd / max(cos(max(abs(alt), abs(altHi)) * DEG), 1e-6)
            val a = min(azLo, azHi) - pad
            val b = max(azLo, azHi) + pad
            // the points' geometry first, which is enough for most and traces nothing; then their rays; then their thresholds
            val top = altHi + needed
            val low = least(a, b, th::lowestAt)
            if (!(top < floorAt(low))) {
                var left = 0
                val highest = -least(a, b) { if (!th.traced(it)) left++; -th.lowestAt(it) }
                val from = th.sureFrom(low, top, highest, left / RIDGES_PER_SURE_RAY)
                if (!(from <= low) && !(top < floorAt(least(a, b) { if (th.lowestAt(it) >= from) Double.POSITIVE_INFINITY else th.appAt(it) })) &&
                    !(top < least(a, b) { if (th.lowestAt(it) >= from || th.appAt(it) >= from) Double.POSITIVE_INFINITY else th.thrAt(it) })) return false
            }
            altHi = alt
            azHi = azLo
            k++
        }
        return altHi + sd < lowest
    }

    /** What [visibleEvent] found: the time (epoch ms) and the moment before any correction (JD); [held]: none, for the air held a ridge's ray. */
    private class Found(val ms: Double, val held: Boolean = false, val jd: Double = Double.NaN, val th: Thresholds? = null)

    /**
     * The visible sunrise / sunset over one profile (epoch ms), NaN where there is none, or where it can't be better than [best]
     * (epoch ms, negated for a sunset: smaller is better). [lead]: the most seconds the inversion correction can take off.
     */
    private fun visibleEvent(date: LocalDate, geo: GeoLocation, profile: HorizonProfile, event: SolarEvent, options: VisibleOptions, observerHeightM: Double?, groundM: Double?, nearM: Double? = null, best: Double = Double.POSITIVE_INFINITY, lead: Double = INVERSION_SECONDS,
                             lowest: LowestTerrain? = null, ofSet: Boolean = false): Found {
        val th = horizonThresholds(date, geo, profile, event, observerHeightM, groundM, nearM, lowest, ofSet)
        val sd = getApparentSolarRadius(date)
        /** the one point that counts, in semidiameters above the centre; null: the whole edge */
        val single = when (options.limb) { Limb.TOP -> 1.0; Limb.BOTTOM -> -1.0; else -> null }
        val all = options.limb == Limb.FULL
        val fine = options.stepSeconds / 86400
        val az = th.azimuthDeg
        val n = az.size
        val maxGap = options.maxGapDeg ?: 10.0
        /** while set: whether a ridge seen no lower than this surely hides the Sun, up to the time to beat */
        var hides: ((Double) -> Boolean)? = null
        fun around(a: Double) = ((a % 360) + 360) % 360
        /** the last point at or before an azimuth in [0, 360), around the circle */
        fun before(a: Double): Int {
            if (a < az[0] || a >= az[n - 1]) return n - 1
            var lo = 0
            var hi = n - 1
            while (hi - lo > 1) { val m = (lo + hi) shr 1; if (az[m] <= a) lo = m else hi = m }
            return lo
        }
        fun thresholdAt(a0: Double): Double {
            val a = around(a0)
            val lo = before(a)
            val hi = (lo + 1) % n
            val gap = around(az[hi] - az[lo])
            if (gap == 0.0) return max(th.thrAt(lo), th.thrAt(hi))
            if (gap > maxGap) return Double.NaN
            hides?.let { if (it(th.lowestAt(lo)) && it(th.lowestAt(hi))) return Double.POSITIVE_INFINITY }// neither need be traced
            val off = around(a - az[lo])
            val tLo = th.thrAt(lo)
            val tHi = th.thrAt(hi)
            return tLo + (tHi - tLo) * off / gap
        }
        var outside = false
        /**
         * Whether the Sun counts as seen. Between two neighbouring points the threshold is a straight line, so the point of the
         * Sun's edge that stands highest over it (the upper edge), or lowest (FULL: the lower edge), is known exactly: where the
         * edge, sd sqrt(1 - (d / half)^2) from the centre at d degrees of azimuth from it, runs parallel to the line; or the nearer
         * end of the stretch.
         */
        fun visible(jd: Double): Boolean {
            val st = sunTrue(jd, geo)
            val alt = st[0]
            val azi = st[1]
            if (single != null) {
                val lim = thresholdAt(azi)
                if (lim.isNaN()) outside = true
                return alt + single * sd >= lim
            }
            /** half the disk's width in azimuth */
            val half = min(180.0, sd / max(cos(alt * DEG), 1e-6))
            val west = around(azi - half)
            var k = before(west)
            /** point k's azimuth from the Sun's centre */
            var at = -half - around(west - az[k])
            var i = 0
            while (i++ <= n && at < half) {// (once around, and the first stretch's rest)
                val next = (k + 1) % n
                val gap = around(az[next] - az[k])
                val from = max(at, -half)
                val to = min(at + gap, half)
                val hide = hides
                if (to > from) {
                    if (gap > maxGap) { outside = true; if (all) return false }
                    else if (hide != null && hide(th.lowestAt(k)) && hide(th.lowestAt(next))) { if (all) return false }// neither need be traced
                    else {
                        val t = th.thrAt(k)
                        val rise = (th.thrAt(next) - t) / gap
                        val s = rise * half
                        val d = min(to, max(from, (if (all) s else -s) / hypot(sd, s) * half))
                        val edge = sd * sqrt(max(0.0, 1 - (d / half) * (d / half)))
                        val clear = alt + (if (all) -edge else edge) >= t + rise * (d - at)
                        if (clear && !all) return true
                        if (!clear && all) return false
                    }
                }
                at += gap
                k = next
            }
            return all
        }
        /**
         * The first moment from p (not seen) to q, a step apart, at which the Sun is seen, and one before it at which it is not, with
         * nothing missed between them; null: none. Through a gap between ridges the Sun can be seen for less than a step. Its
         * altitude and azimuth run straight in so short a time, so over each stretch between two points the edge stands highest when
         * one of the points passes that place of the edge where it runs parallel to the Sun's path (for a single point of the disk,
         * when it passes a point), or at p or q: those moments are looked at. (FULL: only q.)
         */
        fun firstSeen(p: Double, q: Double): Pair<Double, Double>? {
            var unseen = p
            if (!all) {
                val (alt0, az0) = sunTrue(p, geo)
                val (alt1, az1) = sunTrue(q, geo)
                val go = around(az1 - az0 + 180) - 180
                val fwd = go > 0
                /** that place, from the Sun's centre (deg of azimuth) */
                var d = 0.0
                if (single == null) {
                    val half = min(180.0, sd / max(cos(alt0 * DEG), 1e-6))
                    val w = -(alt1 - alt0) * half / (sd * go)
                    d = half * w / hypot(1.0, w)
                }
                val start = around(az0 + d)
                var k = if (fwd) (before(start) + 1) % n else before(start)
                var i = 0
                while (go != 0.0 && i++ < n) {
                    val f = around(if (fwd) az[k] - start else start - az[k]) / abs(go)
                    if (!(f < 1)) break
                    val t = p + (q - p) * f
                    if (visible(t)) return Pair(unseen, t)
                    unseen = t
                    k = (k + (if (fwd) 1 else n - 1)) % n
                }
            }
            return if (visible(q)) Pair(unseen, q) else null
        }
        val dir = if (event == SolarEvent.SUNRISE) 1 else -1
        // the latest moment (earliest, for a sunset) at which this one can still be the best
        val corrects = options.inversionCorrection && event == SolarEvent.SUNRISE && !airIsPath(date, event, geo, ofSet)
        val last = dir * best / 86400000 + JD_UNIX_EPOCH + dir * (2 * SEARCH_TOLERANCE_S + if (corrects) lead else 0.0) / 86400
        if (best.isFinite() && cannotBeat(th, geo, sd, dir, last, all)) return Found(Double.NaN)
        val solarDate = solarDate(date, geo)
        val jd0 = julianDay(solarDate)
        val approx = jd0 + 0.5 - geo.longitude / 360
        val nh = getUTCNoon(solarDate, geo) / 24
        var jdNoon = jd0 + nh
        for (k in intArrayOf(-1, 1)) if (abs(jd0 + nh + k - approx) < abs(jdNoon - approx)) jdNoon = jd0 + nh + k
        val minThr = th.lowerBound
        val coarse = 5.0 / 1440
        val margin = COARSE_MARGIN_DEG
        var jd = jdNoon - dir * 0.5
        if (visible(jd)) return Found(Double.NaN)
        fun stillBelow(x: Double) = dir * (jdNoon - x) > 0 && sunTrue(x + dir * coarse, geo)[0] < minThr - sd - margin
        val steps = ArrayList<Double>()
        steps.add(jd)
        while (dir * (jdNoon - steps.last()) > 0) steps.add(steps.last() + dir * coarse)
        if (stillBelow(steps[0])) {
            var lo = 0
            var hi = steps.size - 1
            while (hi - lo > 1) { val mid = (lo + hi) shr 1; if (stillBelow(steps[mid])) lo = mid else hi = mid }
            jd = steps[hi]
        }
        if (best.isFinite()) {
            // the Sun climbs (sinks) steadily, so up to then its edge is never higher than then; and the directions it crosses
            val (alt0, az0) = sunTrue(jd, geo)
            val (alt1, az1) = sunTrue(last, geo)
            fun turn(a: Double) = ((a - az0) % 360 + 540) % 360 - 180
            val spare = sd / max(cos(max(abs(alt0), abs(alt1)) * DEG), 1e-6) + maxGap
            val across = min(0.0, turn(az1)) - spare..max(0.0, turn(az1)) + spare
            var from = Double.POSITIVE_INFINITY
            for (k in 0 until n) if (turn(az[k]) in across) from = min(from, th.lowestAt(k))
            hides = th.clearFrom(alt1 + sd, from)
        }
        var prev = jd
        jd = prev + dir * fine
        var seen: Pair<Double, Double>? = null
        while (dir * (jdNoon - jd) > 0) {
            seen = firstSeen(prev, jd)
            if (hides != null && dir * (jd - last) >= 0) {// the step that reaches the time to beat
                if (seen == null || dir * (seen.first - last) > 0) return Found(Double.NaN)
                hides = null
                seen = firstSeen(prev, jd)// (past it a ridge ruled out may no longer hide the Sun)
            }
            if (seen != null) break
            prev = jd
            jd += dir * fine
        }
        if (seen == null || outside && thresholdAt(sunTrue(seen.second, geo)[1]).isNaN()) return Found(Double.NaN, held = th.held)
        jd = seen.second
        var a = seen.first
        var b = jd
        var i = 0
        while (i < 30 && abs(b - a) * 86400 > SEARCH_TOLERANCE_S) { val m = (a + b) / 2; if (visible(m)) b = m else a = m; i++ }
        var ms = (b - JD_UNIX_EPOCH) * 86400000
        if (corrects) {
            if (inversionRamp) ms -= INVERSION_SECONDS * 1000 * inversionWeight(date, geo, th, b)
            else if (inversionLikely(date, geo, th, b)) ms -= INVERSION_SECONDS * 1000
        }
        return Found(ms, jd = b, th = th)
    }

    /**
     * Whether the air for this event is a forecast path profile the guardrails accept (as [atmosphereFor] decides): it already
     * holds any inversion its model forecasts, so the correction is not added to it. A server climatology path (source
     * "climatology-…", or a key "srv|climatology…") is not: a climatology lacks the shallow dawn inversion. Refused air means
     * standard air, so it is not a path either.
     */
    private fun airIsPath(date: LocalDate, event: SolarEvent, geo: GeoLocation, ofSet: Boolean): Boolean =
        checkedAir(date, event, geo, ofSet = ofSet)?.let(::isForecastPath) ?: false

    private fun isForecastPath(spec: AtmosphereSpec) =
        spec is PathAir && spec.source?.startsWith("climatology") != true && spec.key?.startsWith("srv|climatology") != true

    /** Keller & Hall's inversion criteria: night longer than 13 h, and a horizon within 0.01 deg of level where the Sun rises. */
    private fun inversionLikely(date: LocalDate, geo: GeoLocation, th: Thresholds, jd: Double): Boolean {
        if (!(nightHours(date, geo) > 13)) return false
        return horizonAtSun(geo, th, jd) <= 0.01
    }

    /** [setInversionRamp]'s weight in [0, 1]: night length ramped over 12.5-13.5 h, times the horizon ramped over +0.1..-0.1 deg. */
    private fun inversionWeight(date: LocalDate, geo: GeoLocation, th: Thresholds, jd: Double): Double {
        val wNight = linearRamp(nightHours(date, geo), 12.5, 13.5)
        if (wNight == 0.0) return 0.0
        return wNight * linearRamp(horizonAtSun(geo, th, jd), 0.1, -0.1)
    }

    /**
     * A length no point of a place has a longer night than, hours: at one time of year nights only grow or only shrink with latitude,
     * so the longest is at one end of it. NaN where the Sun does not rise or set at an end.
     */
    internal fun longestNight(date: LocalDate, geos: List<GeoLocation>): Double =
        max(nightHours(date, geos.minBy { it.latitude }), nightHours(date, geos.maxBy { it.latitude })) + NIGHT_SPARE_HOURS

    /** Hours from the previous day's geometric sunset to this day's geometric sunrise. */
    internal fun nightHours(date: LocalDate, geo: GeoLocation): Double {
        val rise = getUTCSunrise(date, geo, GEOMETRIC_ZENITH, false)
        val set = getUTCSunset(date.minusDays(1), geo, GEOMETRIC_ZENITH, false)
        return ((rise - set) % 24 + 24) % 24
    }

    /** The horizon's apparent altitude at the profile azimuth nearest the Sun's (traces only that point). */
    private fun horizonAtSun(geo: GeoLocation, th: Thresholds, jd: Double): Double {
        val az = sunTrue(jd, geo)[1]
        var k = 0
        for (i in 1 until th.azimuthDeg.size) if (abs(th.azimuthDeg[i] - az) < abs(th.azimuthDeg[k] - az)) k = i
        return th.appAt(k)
    }

    companion object {
        const val ROY_REFRACTION_ARCMIN = 34.478885263888294
        private const val TAG = "ROYSPACalculator"
        private const val GEOMETRIC_ZENITH = 90.0
        /**
         * How many days' thresholds (or airs, or limb options) are kept per vantage point: each keeps arrays as long as the profile,
         * for every point, some 20 MB a day for a large area (the website measured it, and keeps as many).
         */
        private const val THRESHOLD_DAYS = 4
        /**
         * How much lower (degrees) a threshold interpolated in the refraction table is taken to be than one from a ray of its own, at
         * most (the website's THRESHOLD_SLACK_DEG): it decides only which points are traced.
         */
        private const val THRESHOLD_SLACK_DEG = 0.01
        /**
         * The steps (degrees of apparent elevation) at which cannotBeat takes single rays, each standing for the elevations up to the
         * next (the website's THRESHOLD_LEVEL_DEG): finer costs more rays, coarser rules out fewer spots.
         */
        private const val THRESHOLD_LEVEL_DEG = 0.02
        /** How much farther below level than the small-angle formula the sea horizon's bound is taken (computeThresholds): within 2 degrees of level its error is under 0.1%. */
        private const val SEA_BOUND_MARGIN = 1.01
        /** The steps (degrees of apparent elevation) of the refraction table's nodes. */
        private const val LADDER_STEP_DEG = 0.1
        /** How far below the sea horizon's threshold the coarse search stops: the Sun moves less than 1.25 degrees in its 5-minute steps. */
        private const val COARSE_MARGIN_DEG = 1.5
        /** How far (degrees) above the Sun's edge every ray is to lead for a ridge to surely hide it (clearFrom): the table is to 0.0001. */
        private const val LEAST_SLACK_DEG = 0.001
        /** How many rays sureFrom may take for a spot (a choice: its ridges cost some 40 such rays), and how far (degrees) above one that shows nothing it tries next. */
        private const val SURE_RAYS = 16
        private const val SURE_STEP_DEG = 0.02
        /** For how many ridges not yet traced sureFrom may take one ray (measured on the website: fewer slows small sets, more gains less in an inversion). */
        private const val RIDGES_PER_SURE_RAY = 2.0
        /** How often a gap of the refraction table is halved at most. */
        private const val GAP_HALVINGS = 5
        /** where the ray tracer's search for a ridge stops: within this of the target (secantElevation) */
        private const val RAY_TOLERANCE_M = 0.01
        /** How far (m) from a ridge a ray that is taken to meet it can pass at most (secantElevation). */
        private const val RAY_MISS_M = 1.0
        /** how closely a visible sunrise / sunset is searched for, in seconds */
        private const val SEARCH_TOLERANCE_S = 1e-3
        /**
         * Added to the longer night of a place's northernmost and southernmost points (longestNight), hours: far more than the points
         * between differ by from the longitude or the air, and 0.75 s of the 15 on the ramp at most.
         */
        private const val NIGHT_SPARE_HOURS = 0.05
        private const val DEG = PI / 180
        const val JD_UNIX_EPOCH = 2440587.5
        /** Seconds by which the inversion correction advances the sunrise (Keller & Hall 2022). */
        private const val INVERSION_SECONDS = 15.0

        /** 0 at a, 1 at b, linear between (either order), clamped. */
        private fun linearRamp(x: Double, a: Double, b: Double) = min(1.0, max(0.0, (x - a) / (b - a)))

        private fun sinD(a: Double) = sin(Math.toRadians(a))
        private fun cosD(a: Double) = cos(Math.toRadians(a))
        private fun tanD(a: Double) = tan(Math.toRadians(a))

        private fun meanObliquity(t: Double) = 84381.406 + t * (-46.836769 + t * (-0.0001831 + t * (0.0020034 + t * (-0.000000576 - t * 0.0000000434))))

        private fun greenwichMeanSiderealTime(jdUT: Double, t: Double): Double {
            val era = 360 * ((0.7790572732640 + 0.00273781191135448 * (jdUT - 2451545) + jdUT % 1) % 1)
            return era + (0.014506 + t * (4612.156534 + t * (1.3915817 + t * (-0.00000044 + t * (-0.000029956 - t * 0.0000000368))))) / 3600
        }

        /** Julian day at 0h UT of a calendar date (Meeus ch. 7). */
        @JvmStatic
        fun julianDay(d: LocalDate): Double {
            var y = d.year
            var m = d.monthValue
            if (m <= 2) { y -= 1; m += 12 }
            val a = floor(y / 100.0)
            val b = 2 - a + floor(a / 4)
            return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + d.dayOfMonth + b - 1524.5
        }

        @JvmStatic
        fun julianDayFromInstant(instant: Instant): Double {
            val utc = instant.atZone(ZoneOffset.UTC)
            val frac = (utc.hour + (utc.minute + (utc.second + utc.nano / 1e9) / 60.0) / 60.0) / 24.0
            return julianDay(utc.toLocalDate()) + frac
        }

        internal fun <K, V> lru(limit: Int): LinkedHashMap<K, V> = object : LinkedHashMap<K, V>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?) = size > limit
        }

        private fun <K, V> lruMap(limit: Int): MutableMap<K, V> = lru(limit)
    }
}
