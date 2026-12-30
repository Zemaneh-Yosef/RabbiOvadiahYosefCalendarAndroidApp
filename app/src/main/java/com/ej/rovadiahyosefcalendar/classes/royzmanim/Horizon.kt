package com.ej.rovadiahyosefcalendar.classes.royzmanim

import java.time.LocalDate

/** A point of a terrain horizon, by azimuth (degrees east of north). */
sealed interface HorizonPoint { val azimuthDeg: Double }

/**
 * A horizon point from a DEM: the highest-angle terrain point at this azimuth, its distance along the surface and its height
 * above sea level. Its apparent elevation is found by tracing the ray to it. alternates: (distanceKm, heightM) of other points
 * that would be the highest in other air. floorM: the lowest surface the line of sight crosses (rays come down no lower).
 * baseCandidates: (distanceKm, heightM) of the mountain-free surface's points in this direction, for the base level
 * ([ROYSPACalculator.getBaseLevel]); null when the server sent none.
 */
class DemHorizonPoint(
    override val azimuthDeg: Double,
    val distanceKm: Double,
    val heightM: Double,
    val alternates: List<DoubleArray> = emptyList(),
    val floorM: Double? = null,
    val baseCandidates: List<DoubleArray>? = null,
) : HorizonPoint

/** A measured (theodolite / photo) apparent elevation angle; used as-is (refraction already included). */
class ObservedHorizonPoint(override val azimuthDeg: Double, val elevationDeg: Double) : HorizonPoint

/** What a visible sunrise / sunset is computed over: a profile for this observer, or the server's HorizonSet. */
sealed interface Horizon

/** Horizon points for this observer. A class (not a list) so the calculator's caches can key it by identity. */
class HorizonProfile(val points: List<HorizonPoint>) : Horizon {
    // What every calculation over the profile needs of all its points, worked out once: reading them all each time took longer than
    // tracing the few the Sun crosses. Of a stored horizon, from its numbers as they are, without making its points.
    private val stored = points as? PackedHorizon.Directions

    /** The lowest terrain, m above sea level; infinity: none. */
    internal val lowestTerrainM: Double by lazy { stored?.lowestTerrainM() ?: points.minOfOrNull { p -> (p as? DemHorizonPoint)?.heightM?.takeIf { it.isFinite() } ?: Double.POSITIVE_INFINITY } ?: Double.POSITIVE_INFINITY }

    /** How many points have a floor, and the lowest of these. */
    internal class Floors(val count: Int, val lowestM: Double)
    internal val floors: Floors by lazy {
        stored?.floors()?.let { return@lazy it }
        val f = points.mapNotNull { (it as? DemHorizonPoint)?.floorM }.filter { it.isFinite() }
        Floors(f.size, f.minOrNull() ?: Double.POSITIVE_INFINITY)
    }

    /** The points by azimuth (a stable sort: equal azimuths keep the profile's order), and those azimuths, in [0, 360). Read only. */
    internal class ByAzimuth(val order: IntArray, val azimuthDeg: DoubleArray)
    internal val byAzimuth: ByAzimuth by lazy {
        val az = DoubleArray(points.size) { (((stored?.azimuthDeg(it) ?: points[it].azimuthDeg) % 360) + 360) % 360 }
        if ((1 until az.size).all { az[it - 1] <= az[it] }) return@lazy ByAzimuth(IntArray(az.size) { it }, az)// as the server's mostly are
        val order = az.indices.sortedBy { az[it] }.toIntArray()
        ByAzimuth(order, DoubleArray(az.size) { az[order[it]] })
    }

    /** From an eye at [eyeM]: the highest of it and the terrain (m), the farthest terrain (m), and the steepest straight line to any. */
    internal class Extent(val eyeM: Double, val topM: Double, val farM: Double, val steepest: Double)

    /** Of its own, without the profile: the calculator's cached thresholds hold it, and are dropped when nothing holds their profile. */
    internal class Extents(private val points: List<HorizonPoint>) {
        @Volatile private var last: Extent? = null
        fun from(eyeM: Double): Extent {
            last?.takeIf { it.eyeM == eyeM }?.let { return it }
            var top = eyeM
            var far = 1.0
            var steepest = 0.0
            fun take(km: Double, m: Double) { top = maxOf(top, m); far = maxOf(far, km * 1000); steepest = maxOf(steepest, kotlin.math.abs(m - eyeM) / (km * 1000)) }
            if (points is PackedHorizon.Directions) points.forEachPlace(::take)
            else for (p in points) if (p is DemHorizonPoint) { take(p.distanceKm, p.heightM); for (alt in p.alternates) take(alt[0], alt[1]) }
            return Extent(eyeM, top, far, steepest).also { last = it }
        }
    }
    internal val extents = Extents(points)
}

/**
 * Of a horizon cut to some directions: the whole one's lowest floor (null: it has directions without one) and lowest terrain, m
 * above sea level, so that a ray may go as low as with the whole.
 */
class LowestTerrain(val floorM: Double?, val terrainM: Double?)

/** The dates (inclusive) a part of a horizon was made for. */
data class HorizonWindow(val from: LocalDate, val to: LocalDate)

/**
 * A vantage point of a HorizonSet: its position, ground and eye height (may be below sea level), and its horizon only around
 * the directions it wins (wins: event name -> [lo, hi] azimuth windows).
 * lowest: with a part of the horizon (HorizonSet.window), the whole horizon's lowest places by event.
 */
class HorizonSetPoint(
    val lat: Double,
    val lon: Double,
    val ground: Double,
    val height: Double,
    val sunrise: HorizonProfile?,
    val sunset: HorizonProfile?,
    val wins: Map<SolarEvent, List<DoubleArray>> = emptyMap(),
    val lowest: Map<SolarEvent, LowestTerrain>? = null,
) {
    fun profile(event: SolarEvent) = if (event == SolarEvent.SUNRISE) sunrise else sunset
}

/**
 * What the refraction server's /v1/horizon returns: the exact point ("point"), or vantage points within a radius ("vantage").
 * terrainKey: the terrain it was built from (fine and layer versions, safe in a file name), so the terrain tiles drawn with it
 * can be the same ones; null when the server didn't say.
 * minKm: the server's params.minKm, the distance from which each point's floorM hold (it leaves out the terrain nearer); null when
 * the server didn't say (1 km, its default, is then used).
 * base: the server's base level settings its baseCandidates were computed with (terrain.base).
 * id: the server's name for the whole horizon: a part of it (window) and the whole have the same.
 * hasBase: whether the place has a base level: its candidates are in the profiles, or were left out (baseLeftOut).
 * window: only the directions the Sun passes on these dates; null: the whole horizon.
 * needed: each point has a profile only for the event it is kept for; the other is empty.
 * outdated: from before a change of the server's method, which it is computing this place again for.
 * bbox: its area's [south, west, north, east], null without an area.
 */
class HorizonSet(val mode: String, val points: List<HorizonSetPoint>, val algorithm: Int? = null, val terrainKey: String? = null, val minKm: Double? = null, val fullHorizons: Boolean = false,
                 knownHash: Long? = null, val base: String? = null, val id: String? = null, val hasBase: Boolean? = null, val baseLeftOut: Boolean = false,
                 val window: HorizonWindow? = null, val needed: Boolean = false, val outdated: Boolean = false, val bbox: DoubleArray? = null) : Horizon {
    /** Whether the place has a base level: the server says so, or its candidates are here. */
    val carriesBase: Boolean by lazy {
        hasBase ?: points.any { p -> sequenceOf(p.sunrise, p.sunset).any { it != null && it.points.any { q -> q is DemHorizonPoint && !q.baseCandidates.isNullOrEmpty() } } }
    }

    /** Whether the set has the directions of a date (a part has only its days'). */
    fun covers(date: LocalDate) = window == null || (date >= window.from && date <= window.to)

    /**
     * The points a visible sunrise or sunset is looked for from: those with a profile for it, and where the server says which it keeps
     * for that event (their wins), only these.
     */
    fun eventSpots(event: SolarEvent): List<HorizonSetPoint> {
        val with = points.filter { it.profile(event)?.points?.isNotEmpty() == true }
        if (!fullHorizons || (algorithm ?: 1) < SPLIT_ALGORITHM) return with
        return with.filter { !it.wins[event].isNullOrEmpty() }.ifEmpty { with }
    }

    private companion object {
        /**
         * The server's first algorithm (terrain.algo) whose spots can be split by event: before it, a spot kept for sunset alone could
         * see the Sun rise first.
         */
        const val SPLIT_ALGORITHM = 8
        /** Yesterday (still today somewhere in the place's day), today and the week ahead. */
        const val HELD_DAYS = 8L
        const val HELD_MARGIN_DEG = 3.0
    }

    /** The sunrise profiles that are read in place from the set's file ([PackedHorizon.open]); none when the set is all in memory. */
    internal var fromFile: List<PackedHorizon.Directions> = emptyList()
    private var heldFrom: LocalDate? = null

    /**
     * Keeps the directions the Sun rises in at this latitude in the week from [from] in memory, when the set is read in place from its
     * file ([fromFile]). Only for speed: the other directions are read from the file, so what is held changes no time.
     */
    @Synchronized
    internal fun holdWeek(from: LocalDate, latitude: Double) {
        if (from == heldFrom || fromFile.isEmpty()) return
        heldFrom = from
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        for (day in 0L..HELD_DAYS) {
            // the declination to half a degree, and the Sun's azimuth from just below the horizon to where it stands over most ridges
            val dec = Math.toRadians(-23.44 * kotlin.math.cos(2 * Math.PI * (from.plusDays(day).dayOfYear + 10) / 365.0))
            val lat = Math.toRadians(latitude)
            for (altDeg in doubleArrayOf(-1.0, 5.0)) {
                val alt = Math.toRadians(altDeg)
                val az = Math.toDegrees(kotlin.math.acos((kotlin.math.sin(dec) - kotlin.math.sin(lat) * kotlin.math.sin(alt)) / (kotlin.math.cos(lat) * kotlin.math.cos(alt))))
                if (az.isNaN()) continue// it doesn't rise (or set) then
                lo = minOf(lo, az); hi = maxOf(hi, az)
            }
        }
        for (d in fromFile) d.hold(lo - HELD_MARGIN_DEG, hi + HELD_MARGIN_DEG)
    }

    /** What tells the set's data from other data, the same in every run of the app: the server's id, else [contentHash]. */
    val identity: String by lazy { id ?: contentHash.toString() }

    /** A hash of what the visible sunrise depends on, the same in every run of the app (knownHash: as stored with the set). */
    val contentHash: Long by lazy { knownHash ?: computeHash() }

    private fun computeHash(): Long {
        var h = 17L
        fun mix(v: Double) { h = h * 31 + v.toBits() }
        fun mixProfile(p: HorizonProfile?) {
            if (p == null) { mix(-1.0); return }
            mix(p.points.size.toDouble())
            for (pt in p.points) {
                mix(pt.azimuthDeg)
                when (pt) {
                    is DemHorizonPoint -> { mix(pt.distanceKm); mix(pt.heightM) }
                    is ObservedHorizonPoint -> mix(pt.elevationDeg)
                }
            }
        }
        for (p in points) { mix(p.lat); mix(p.lon); mix(p.height); mixProfile(p.sunrise); mixProfile(p.sunset) }
        return h
    }
}

/** Which part of the Sun's disk decides a visible sunrise / sunset. */
enum class Limb {
    /** any part of the disk: the first / last light an observer sees */
    ANY,
    /** the top of the disk (the upper limb) */
    TOP,
    /** the bottom of the disk (the lower limb) */
    BOTTOM,
    /** the whole disk */
    FULL
}

/**
 * stepSeconds: scan step; maxGapDeg: azimuth gaps wider than this count as
 * unknown (default 10, 0.5 for a HorizonSet); inversionCorrection: Keller & Hall's (2022) dawn inversion correction;
 * observerHeightM: the eye's height above sea level when the GeoLocation can't hold it (below sea level).
 * eyeAboveGroundM: the eye's height above its ground for a plain profile's forecast sunrise (SunriseRule); left out, on the ground.
 * averageIfHeld: a sunrise in a forecast's air by the three-second rule, or in average air where that air gives none. False: the one
 * time the air gives as it is.
 */
data class VisibleOptions @JvmOverloads constructor(
    val stepSeconds: Double = 10.0,
    val maxGapDeg: Double? = null,
    val inversionCorrection: Boolean = false,
    val limb: Limb = Limb.ANY,
    val observerHeightM: Double? = null,
    val eyeAboveGroundM: Double? = null,
    val averageIfHeld: Boolean = true,
)

/** A visible event from a vantage point. */
data class VisibleEvent(val epochMs: Double, val lat: Double, val lon: Double, val height: Double)
