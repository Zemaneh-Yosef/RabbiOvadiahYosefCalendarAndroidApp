package com.ej.rovadiahyosefcalendar.classes.royzmanim

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The visible sunrise in a forecast's air (the website's sunrise-rule.js): a weighted average of the times that air gives as its most
 * sharply bending steps are taken out one by one. The less a time moves when the forecast's corners are rounded, the more it counts.
 * See CALCULATION-INVARIANTS.md. Times are epoch milliseconds. The constants are the website's, frozen by its tests.
 */
internal object SunriseRule {
    /** The height of the forecast's lowest level (m), and how near a level counts as the eye's own height */
    private const val SENSOR_M = 2.0
    private const val SNAP_M = 1.0
    /** Up to this far (m) above its ground an eye counts as standing on it. */
    const val GROUND_LIMIT = SENSOR_M + SNAP_M
    /** The disagreement (ms) between a version's sharp and rounded times at which it takes half of what is left */
    private const val SCALE_MS = 3000.0
    /** The Earth's radius (m) over which the average ray is straight */
    private const val EFFECTIVE_RADIUS = 7_400_000.0
    /** The points a corner is rounded with, and the least gap (m) between two of them */
    private const val ROUND_STEPS = 8
    private const val MIN_GAP_M = 0.01
    /** Dry refractivity per hPa times absolute temperature, and 0 C */
    private const val DRY = 77.6e-6
    private const val KELVIN = 273.15
    /** The share left at which the average stops, and the most that may be left when the levels run out */
    private const val STOP = 1e-4
    private const val MAX_RESIDUAL = 1e-3
    /** How much an eye at each height (m) goes by the levels up to its own height kept */
    private val HEIGHTS = doubleArrayOf(2.0, 30.0, 60.0, 100.0, 150.0, 200.0, 300.0, 450.0, 650.0, 900.0, 1300.0, 2000.0)
    private val SHARES = doubleArrayOf(0.0, 0.20589, 0.20598, 0.20602, 0.52635, 0.72475, 0.74359, 0.99965, 0.99966, 0.99966, 1.0, 1.0)

    /** What the rule asks for: the earliest time in the whole place, in the forecast's own air, a version of it, or the average air. */
    sealed interface Request {
        data object Forecast : Request
        class Version(val air: PathAir) : Request
        data object Average : Request
    }

    /**
     * [ms]: NaN where the Sun isn't seen; [held]: because the air held a ray from the horizon. [eye], [angle]: the height above its
     * ground (m) of the spot it is first seen from, and the horizon's apparent altitude there at the Sun (deg).
     */
    class Reading(val ms: Double = Double.NaN, val held: Boolean = false, val eye: Double = 0.0, val angle: Double = Double.NaN)

    /** The height (m) of the lowest point of an eye's ray: its own, unless it looks down. */
    fun low(eye: Double, angle: Double): Double {
        if (angle >= 0) return eye
        val a = angle * PI / 180
        return max(SENSOR_M, eye - EFFECTIVE_RADIUS * (a * a) / 2)
    }

    fun weight(m: Double): Double {
        if (m <= HEIGHTS[0]) return 0.0
        val i = HEIGHTS.indexOfFirst { it >= m }
        if (i < 0) return 1.0
        return SHARES[i - 1] + (SHARES[i] - SHARES[i - 1]) * (m - HEIGHTS[i - 1]) / (HEIGHTS[i] - HEIGHTS[i - 1])
    }

    private fun between(a: ProfileLevel, b: ProfileLevel, h: Double): ProfileLevel {
        val f = (h - a.h) / (b.h - a.h)
        fun mix(x: Double?, y: Double?) = if (x != null && y != null) x + f * (y - x) else null
        return ProfileLevel(h, a.t + f * (b.t - a.t), a.p * (b.p / a.p).pow(f), mix(a.td, b.td), mix(a.rh, b.rh))
    }

    /** A column's levels, and the place of the one whose lower ones are kept. */
    private class Column(val levels: List<ProfileLevel>, val index: Int)

    /** A column's levels with one at the height [m] above its ground (one there already serves): the levels up to it are kept. */
    private fun anchor(levels: List<ProfileLevel>, m: Double): Column {
        if (m <= GROUND_LIMIT) return Column(levels, 0)
        val h = levels[0].h - SENSOR_M + m
        val index = levels.indexOfFirst { it.h > h - SNAP_M }
        if (index < 0) return Column(levels, levels.size - 1)
        if (levels[index].h <= h + SNAP_M) return Column(levels, index)
        return Column(levels.subList(0, index) + between(levels[index - 1], levels[index], h) + levels.subList(index, levels.size), index)
    }

    /** The corners in temperature rounded, each over half the nearer gap on both sides. */
    private fun round(levels: List<ProfileLevel>): List<ProfileLevel> {
        val out = arrayListOf(levels[0])
        for (i in 1 until levels.size - 1) {
            val a = levels[i - 1]; val b = levels[i]; val c = levels[i + 1]
            val w = min(b.h - a.h, c.h - b.h) / 2
            val left = (b.t - a.t) / (b.h - a.h)
            val right = (c.t - b.t) / (c.h - b.h)
            for (j in 0..ROUND_STEPS) {
                val u = 2 * w * j / ROUND_STEPS
                val h = b.h - w + u
                if (h - out.last().h < MIN_GAP_M) continue
                out.add((if (h < b.h) between(a, b, h) else between(b, c, h)).copy(t = b.t - left * w + left * u + (right - left) * u * u / (4 * w)))
            }
        }
        out.add(levels.last())
        return out
    }

    private fun refractivity(l: ProfileLevel) = DRY * l.p / (l.t + KELVIN)

    /** The column without the upper end of the step that bends light most, of those above its kept levels. */
    private fun drop(c: Column): Column {
        var top = c.index + 1
        var largest = Double.NEGATIVE_INFINITY
        for (i in top until c.levels.size) {
            val a = c.levels[i - 1]; val b = c.levels[i]
            val bend = (refractivity(a) - refractivity(b)) / (b.h - a.h)
            if (bend > largest) { largest = bend; top = i }
        }
        return Column(c.levels.filterIndexed { i, _ -> i != top }, c.index)
    }

    /** A height as the website writes it in the versions' keys. */
    private fun text(v: Double) = if (v == Math.rint(v)) v.toLong().toString() else v.toString()

    /**
     * The sunrise in [air]. [high]: some eye is more than GROUND_LIMIT above its ground. [read] gives the earliest time in the whole
     * place for a request; each of its answers is asked for once.
     */
    fun time(air: PathAir, high: Boolean, read: (Request) -> Reading): Double {
        val first = read(Request.Forecast)
        if (!first.ms.isFinite() && !first.held) return Double.NaN
        val average = lazy(LazyThreadSafetyMode.NONE) { read(Request.Average) }
        var m = 0.0
        if (high) {
            val a = average.value
            val winner = if (a.ms.isFinite() && a.angle.isFinite()) a else first
            m = low(winner.eye, if (winner.angle.isNaN()) 0.0 else winner.angle)
        }
        fun chain(floor: Double): Double {
            var columns = air.path.map { if (it.water) null else anchor(it.levels, floor) }
            // offsets, so that tiny weights do not amplify the rounding of epoch times
            var left = 1.0
            var sum = 0.0
            var origin = Double.NaN
            var step = 0
            while (true) {
                val last = columns.all { it == null || it.levels.size <= it.index + 2 }
                fun version(rounded: Boolean) = Request.Version(PathAir(
                    air.path.mapIndexed { i, column -> columns[i]?.let { column.copy(levels = if (rounded) round(it.levels) else it.levels) } ?: column },
                    air.key?.let { "$it|w3|${text(floor)}|$step|$rounded" }, air.source))
                val sharp = if (step == 0 && floor == 0.0) first else read(version(false))
                if (sharp.ms.isFinite()) {
                    if (!origin.isFinite()) origin = sharp.ms
                    val rounded = if (last) sharp else read(version(true))
                    val off = sharp.ms - rounded.ms
                    val w = if (rounded.ms.isFinite()) SCALE_MS * SCALE_MS / (SCALE_MS * SCALE_MS + off * off) else 0.0
                    sum += left * w * (sharp.ms - origin)
                    left *= 1 - w
                    // the last time read takes the rest
                    if (left < STOP) return origin + sum + left * (sharp.ms - origin)
                }
                if (last) break
                columns = columns.map { if (it != null && it.levels.size > it.index + 2) drop(it) else it }
                step++
            }
            return if (left <= MAX_RESIDUAL) origin + sum / (1 - left) else average.value.ms
        }
        val ground = chain(0.0)
        if (m <= GROUND_LIMIT) return ground
        val raised = chain(m)
        val w = weight(m)
        return if (w == 1.0) raised else ground + w * (raised - ground)
    }
}
