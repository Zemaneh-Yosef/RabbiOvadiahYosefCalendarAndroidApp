package com.ej.rovadiahyosefcalendar.classes.netz

import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonSet
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonSetPoint
import com.ej.rovadiahyosefcalendar.classes.royzmanim.SolarEvent
import java.time.Instant
import java.time.LocalDate
import kotlin.math.abs

/** Which sunrise is counted down to. */
enum class SunriseKind(val pref: String) { ANY_PEAK("anyPeak"), FULL_REVEAL("fullReveal") }

/**
 * One day's sunrise of the chosen kind, the chatzot after it and the hatzot halayla before it. partial: only the sunrise yet
 * (chatzot and hatzot halayla follow: see [NetzCountdown.dayOf]).
 */
class NetzDay(val sunrise: Instant?, val fromTerrain: Boolean, val chatzot: Instant?, val hatzotHalayla: Instant?, val partial: Boolean = false)

/** What is shown at an instant: counting down to (or up from, after it) a day's sunrise. */
class NetzPhase(val day: NetzDay, val countingUp: Boolean)

/** The Netz countdown's logic, free of the screen: which day and direction is counted, and where the drawn Sun is moved to. */
object NetzCountdown {
    /** The Sun's angular radius (degrees). */
    const val SUN_RADIUS_DEG = 0.2666

    /** The most the drawn Sun is moved to meet the drawn ridge; more means the picture is not of that horizon. */
    const val MAX_SUN_OFFSET_DEG = 1.0

    /**
     * A day's moments. Without full, only the sunrise: chatzot and hatzot halayla are traced through the day's air too, which
     * the first time for a place takes a second or two each, and the countdown needn't wait for them.
     */
    fun dayOf(cal: ROZmanimCalendar, date: LocalDate, kind: SunriseKind, full: Boolean = true): NetzDay {
        cal.localDate = date
        val visibleSunrise = cal.haNetz// null without a terrain horizon: then both kinds are from sea level (mishor)
        val sunrise = if (kind == SunriseKind.FULL_REVEAL) cal.sunriseFullDisk else visibleSunrise ?: cal.seaLevelSunrise
        if (!full) return NetzDay(sunrise, visibleSunrise != null, null, null, partial = true)
        return NetzDay(sunrise, visibleSunrise != null, cal.chatzot, cal.previousSolarMidnight)
    }

    /**
     * What is counted at [now]: before today's sunrise, down to it; after it, up from it until chatzot, then down to tomorrow's.
     * beforeNoon: the Sun is still east of the meridian (stands in for chatzot until it is known, on a [NetzDay.partial] day).
     */
    fun phaseAt(today: NetzDay, tomorrow: NetzDay, now: Instant, beforeNoon: Boolean): NetzPhase {
        val rise = today.sunrise
        if (rise != null && now.isBefore(rise)) return NetzPhase(today, false)
        if (rise != null && today.partial) return if (beforeNoon) NetzPhase(today, true) else NetzPhase(tomorrow, false)
        if (rise != null && today.chatzot != null && now.isBefore(today.chatzot)) return NetzPhase(today, true)
        return NetzPhase(tomorrow, false)
    }

    /** The whole seconds shown: counting down the seconds left (ceil), so it reaches 00 at the moment itself; up, those since. Null: no sunrise. */
    fun secondsShown(phase: NetzPhase, now: Instant): Long? {
        val target = phase.day.sunrise ?: return null
        return abs(target.epochSecond - now.epochSecond).let {
            if (!phase.countingUp && target.toEpochMilli() - now.toEpochMilli() > it * 1000) it + 1 else it
        }
    }

    /** The vantage point of the horizon set that wins the sunrise in this direction (as the website picks it). */
    fun vantageFor(set: HorizonSet?, azDeg: Double): HorizonSetPoint? {
        if (set == null || set.points.isEmpty()) return null
        for (p in set.points) for (w in p.wins[SolarEvent.SUNRISE] ?: emptyList()) {
            val inside = if (w[0] <= w[1]) azDeg >= w[0] && azDeg <= w[1] else azDeg >= w[0] || azDeg <= w[1]
            if (inside) return p
        }
        return set.points.firstOrNull { !it.sunrise?.points.isNullOrEmpty() } ?: set.points[0]
    }

    /**
     * How far the drawn Sun is raised (degrees): the counted sunrise comes from the server's horizon and the traced air, the
     * picture from the tiles and a standard refraction, so they can disagree by a little; shifted by the difference, at the
     * counted moment the Sun's top (Any Peak) or bottom (Full Reveal) is exactly on the drawn ridge. [ridgeAltDeg]: the drawn
     * ridge's altitude at the sunrise's azimuth (null: none drawn, or the sunrise not from the terrain: 0); [sunriseAltDeg]: the
     * Sun's true altitude at the counted sunrise.
     */
    fun sunOffsetDeg(ridgeAltDeg: Double?, sunriseAltDeg: Double?, kind: SunriseKind): Double {
        if (ridgeAltDeg == null || sunriseAltDeg == null) return 0.0
        val centre = if (kind == SunriseKind.FULL_REVEAL) ridgeAltDeg + SUN_RADIUS_DEG else ridgeAltDeg - SUN_RADIUS_DEG
        return (centre - SkyColors.apparentAltitude(sunriseAltDeg)).coerceIn(-MAX_SUN_OFFSET_DEG, MAX_SUN_OFFSET_DEG)
    }
}
