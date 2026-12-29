package com.ej.rovadiahyosefcalendar.classes.royzmanim

import org.json.JSONArray
import org.json.JSONObject

/** Air as JSON: what is stored of a forecast, and what the server's ready-made air comes as. */
internal object AirTable {
    fun specToJson(spec: AtmosphereSpec): JSONObject = when (spec) {
        is SurfaceAir -> JSONObject().apply {
            put("temperatureC", spec.temperatureC)
            spec.pressureMb?.let { put("pressureMb", it) }; spec.heightM?.let { put("heightM", it) }
            spec.dewPointC?.let { put("dewPointC", it) }; spec.relativeHumidity?.let { put("relativeHumidity", it) }
            spec.source?.let { put("source", it) }; spec.key?.let { put("key", it) }
        }
        is PathAir -> JSONObject().apply {
            put("key", spec.identityKey); spec.source?.let { put("source", it) }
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

    private fun text(j: JSONObject, k: String) = if (j.isNull(k)) null else j.optString(k).ifEmpty { null }

    fun specFromJson(j: JSONObject): AtmosphereSpec? {
        val path = j.optJSONArray("path")
        if (path != null) return PathAir(ServerPathAtmosphere.parseProfiles(path), text(j, "key"), text(j, "source"))
        if (!j.has("temperatureC")) return null
        return SurfaceAir(j.getDouble("temperatureC"), WeatherHttp.numOrNull(j, "pressureMb"), WeatherHttp.numOrNull(j, "heightM"),
            WeatherHttp.numOrNull(j, "dewPointC"), WeatherHttp.numOrNull(j, "relativeHumidity"), text(j, "source"), text(j, "key"))
    }

    fun toJson(table: Map<String, AtmosphereSpec>) = JSONObject().also { for ((k, v) in table) it.put(k, specToJson(v)) }

    /** Throws when it isn't a table. */
    fun fromJson(j: JSONObject): Map<String, AtmosphereSpec> {
        val out = HashMap<String, AtmosphereSpec>()
        for (k in j.keys()) specFromJson(j.getJSONObject(k))?.let { out[k] = it }
        return out
    }

    /** Whether any of its air has humidity. */
    fun hasHumidity(table: Map<String, AtmosphereSpec>) = table.values.any { it is PathAir && it.path.any { p -> p.levels.any { l -> l.td != null || l.rh != null } } }

    fun key(date: java.time.LocalDate, event: SolarEvent) = "$date|${event.name.lowercase()}"

    /** The air of a table by [key]. */
    fun provider(table: Map<String, AtmosphereSpec>) = AtmosphereProvider { date, event, _ -> table[key(date, event)] }
}
