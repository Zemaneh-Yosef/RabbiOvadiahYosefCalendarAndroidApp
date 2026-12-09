package com.ej.rovadiahyosefcalendar.classes.testsupport

import com.ej.rovadiahyosefcalendar.classes.royzmanim.AtmosphereProvider
import com.ej.rovadiahyosefcalendar.classes.royzmanim.AtmosphereSpec
import com.ej.rovadiahyosefcalendar.classes.royzmanim.PathAir
import com.ej.rovadiahyosefcalendar.classes.royzmanim.SolarEvent
import com.ej.rovadiahyosefcalendar.classes.royzmanim.SurfaceAir
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** The air a provider gives for each sunrise / sunset of a range, as JSON in the website's shapes (what the golden files hold). */
object AirSnapshot {
    /** Yesterday at the place's longitude at an instant (RefractionRepository's yesterdayAt, which is private). */
    fun yesterdayAt(clockMs: Long, lon: Double): LocalDate =
        Instant.ofEpochMilli(clockMs + (lon / 15 * 3600000).toLong()).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)

    fun specJson(spec: AtmosphereSpec): JSONObject = when (spec) {
        is SurfaceAir -> JSONObject().apply {
            put("temperatureC", spec.temperatureC)
            spec.pressureMb?.let { put("pressureMb", it) }; spec.heightM?.let { put("heightM", it) }
            spec.dewPointC?.let { put("dewPointC", it) }; spec.relativeHumidity?.let { put("relativeHumidity", it) }
            spec.source?.let { put("source", it) }; spec.key?.let { put("key", it) }
        }
        is PathAir -> JSONObject().apply {
            // The refraction server's paths carry their source, as the website's do since 201ec88 ("forecast" or "climatology-…",
            // which decides the dawn-inversion rule); the app also labels its Open-Meteo paths "forecast", which the website's don't carry.
            if (spec.key?.startsWith("srv|") == true) spec.source?.let { put("source", it) }
            spec.key?.let { put("key", it) }
            put("path", JSONArray().also { a ->
                for (p in spec.path) a.put(JSONObject().apply {
                    put("distanceKm", p.distanceKm); if (p.water) put("water", true); p.skinC?.let { put("skinC", it) }
                    put("levels", JSONArray().also { la ->
                        for (l in p.levels) la.put(JSONObject().apply {
                            put("h", l.h); put("t", l.t); put("p", l.p); l.td?.let { put("td", it) }; l.rh?.let { put("rh", it) }
                        })
                    })
                })
            })
        }
    }

    /** "date|event" -> spec, for [days] days from [from] (the provider's answers that exist). */
    fun table(provider: AtmosphereProvider?, from: LocalDate, days: Int, geo: GeoLocation): Map<String, AtmosphereSpec> {
        val out = LinkedHashMap<String, AtmosphereSpec>()
        if (provider == null) return out
        for (i in 0 until days) for (ev in SolarEvent.entries) {
            val date = from.plusDays(i.toLong())
            provider.airFor(date, ev, geo)?.let { out["$date|${ev.name.lowercase()}"] = it }
        }
        return out
    }

    /** The table as JSON text, to compare two providers (a spec's key carries a content hash that is the same for the same content). */
    fun tableJson(provider: AtmosphereProvider?, from: LocalDate, days: Int, geo: GeoLocation): String =
        table(provider, from, days, geo).entries.joinToString("\n") { "${it.key} ${specJson(it.value)}" }
}
