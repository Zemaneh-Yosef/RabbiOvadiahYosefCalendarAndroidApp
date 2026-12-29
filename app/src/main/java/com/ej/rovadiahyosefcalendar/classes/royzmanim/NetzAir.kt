package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.Future
import kotlin.math.floor

/** Where a day's visible sunrise or sunset is seen from. [ground]: the height of the ground there, m. */
internal data class NetzPoint(val lat: Double, val lon: Double, val ground: Double)

/**
 * The forecast for the visible sunrise (netz) and sunset (shkiya): along the path from the vantage point each day's is seen from, which can
 * be kilometres from the person. The day's other times keep the air of the person's own place. Everyone in an area has the same points, so
 * the same air; it is stored with the area's horizon (port of the website's netz-air.js and netz-points.js).
 *
 * [horizon]: which horizon set it is of ([stamp]). [through]: the last date looked at (ISO). [points]: by [VisibleAirProvider.key]; none: it
 * isn't seen that day. [table]: the air, by the same keys.
 */
internal class NetzAir(val horizon: String, val through: String, val points: Map<String, NetzPoint>, val fetchedAt: Long, val table: Map<String, AtmosphereSpec>) {
    /** Without what [events] doesn't have. */
    fun only(events: List<SolarEvent>): NetzAir {
        fun wanted(key: String) = events.any { isOf(key, it) }
        return NetzAir(horizon, through, points.filterKeys(::wanted), fetchedAt, table.filterKeys(::wanted))
    }

    /** Whether it was looked for every one of [events] (one stored without an event that now has air of its own is of no use). */
    fun has(events: List<SolarEvent>) = events.all { ev -> points.keys.any { isOf(it, ev) } }

    fun toJson(): JSONObject = JSONObject().put("horizon", horizon).put("through", through).put("fetchedAt", fetchedAt).put("table", AirTable.toJson(table))
        .put("points", JSONObject().also { for ((k, p) in points) it.put(k, JSONObject().put("lat", p.lat).put("lon", p.lon).put("ground", p.ground)) })

    /** Where each date's are seen from. */
    class Points(val horizon: String, val through: String, val points: Map<String, NetzPoint>)

    companion object {
        private fun isOf(key: String, event: SolarEvent) = key.endsWith("|${VisibleAirProvider.name(event)}")

        /** Throws when it isn't one. */
        fun fromJson(j: JSONObject): NetzAir {
            val points = j.getJSONObject("points")
            return NetzAir(j.getString("horizon"), j.getString("through"), points.keys().asSequence().associateWith { k ->
                points.getJSONObject(k).let { NetzPoint(it.getDouble("lat"), it.getDouble("lon"), it.getDouble("ground")) }
            }, j.getLong("fetchedAt"), AirTable.fromJson(j.getJSONObject("table")))
        }

        /**
         * What tells one horizon set from another: its area, its terrain's version and its points. The website's text (horizonStamp), as our
         * server's answer is compared by it.
         */
        fun stamp(h: HorizonClient.ServerHorizon): String {
            fun text(s: String?) = if (s == null) "null" else jsonText(s)
            val t = h.terrain
            val area = h.meta.optJSONObject("area")?.let { if (it.isNull("id")) null else it.optString("id") }
            val first = h.set.points.firstOrNull()
            return "[${text(area)},{\"fine\":${text(t.fine)},\"layers\":${text(t.layers)},\"algo\":${t.algo},\"base\":${text(t.base)},\"boundary\":${text(t.boundary)}}," +
                "${h.set.points.size},${first?.let { jsNumber(it.lat) }},${first?.let { jsNumber(it.lon) }}]"
        }

        /** A string as JSON.stringify writes it. */
        private fun jsonText(s: String) = buildString {
            append('"')
            for (c in s) when {
                c == '"' || c == '\\' -> append('\\').append(c)
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c == '\b' -> append("\\b")
                c == '\u000c' -> append("\\f")
                c < ' ' -> append(String.format(java.util.Locale.ROOT, "\\u%04x", c.code))
                else -> append(c)
            }
            append('"')
        }

        /**
         * Where each date's are seen from: the known ones, and the rest found now, in standard air: the forecast isn't known yet, and everyone
         * in the area gets the same point whatever they downloaded. Ray traces, for a second or so.
         */
        fun findPoints(h: HorizonClient.ServerHorizon, lat: Double, lon: Double, dates: List<LocalDate>, known: NetzAir?, events: List<SolarEvent>): Points {
            val stamp = stamp(h)
            val kept = known?.takeIf { it.horizon == stamp }
            // days by the place's own noon, as the forecast counts them (OpenMeteoPath.eventTime)
            val geo = GeoLocation("", lat, lon, 0.0, ZoneOffset.ofHours(floor(lon / 15 + 0.5).toInt()))
            val calc by lazy { ROYSPACalculator().also { it.configureForLocation(geo) } }
            val out = HashMap<String, NetzPoint>()
            for (d in dates) for (ev in events) {
                val key = VisibleAirProvider.key(d, ev)
                val found = if (kept != null && d.toString() <= kept.through) null
                    else calc.getVisiblePoint(d, geo, h.set, ev, VisibleOptions(inversionCorrection = true))?.let { NetzPoint(it.lat, it.lon, it.ground) }
                (found ?: kept?.points?.get(key))?.let { out[key] = it }
            }
            return Points(stamp, dates.lastOrNull()?.toString().orEmpty(), out)
        }

        /** Downloads the air for the dates that have a point; null: no date has one. The second: what is missing from it. */
        fun fetch(known: Points, events: List<SolarEvent>, options: OpenMeteoPathAtmosphere.Options): Pair<NetzAir, Exception?>? {
            if (known.points.isEmpty()) return null
            val fetchedAt = DataEnvironment.now()
            class Load(val days: Map<String, LocalDate>, val air: Future<OpenMeteoPathAtmosphere>)
            // begun one after another, so that they share their cells in this order
            val loads = events.mapNotNull { ev ->
                val days = known.points.keys.filter { isOf(it, ev) }.sorted().associateWith { LocalDate.parse(it.substringBefore('|')) }
                val spots = days.keys.groupBy { k -> known.points[k]!!.let { Pair(it.lat, it.lon) } }
                    .map { (at, keys) -> AirObserver(at.first, at.second, known.points[keys[0]]!!.ground, keys.map { days[it]!! }) }
                if (spots.isEmpty()) null else Load(days, OpenMeteoPathAtmosphere.beginSpots(spots, ev, options))
            }
            val table = HashMap<String, AtmosphereSpec>()
            val problems = ArrayList<Exception>()
            var failed = false
            for (l in loads) try {
                val atm = l.air.await()
                for ((key, date) in l.days) atm.ofDay(date)?.let { table[key] = it }
                atm.lastError?.let { problems.add(it) }
            } catch (e: Exception) {
                failed = true
                problems.add(e)
            }
            // one of them can do without the other
            if (table.isEmpty() && failed) throw problems[0]
            return Pair(NetzAir(known.horizon, known.through, known.points, fetchedAt, table), problems.firstOrNull())
        }
    }
}
