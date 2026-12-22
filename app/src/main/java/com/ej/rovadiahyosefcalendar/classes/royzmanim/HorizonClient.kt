package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.Reader
import java.io.StringReader
import java.net.URLEncoder
import java.util.Locale

/**
 * Terrain horizons for visible sunrise / sunset, from the refraction server's /v1/horizon (port of horizon-client.js).
 * The server computes a set once per place and caches it; keep it with the location. A place's very first set can take the
 * server minutes: the request then fails with [HorizonPendingException], whose retryAfterS says when to ask again.
 */
object HorizonClient {

    /** A place's first horizon, still being computed on the server: ask again after retryAfterS seconds. */
    class HorizonPendingException(message: String, val retryAfterS: Int, val etaS: Int?) : java.io.IOException(message)

    /** A horizon's terrain, as /v1/terrain-version gives it (base: the version of the server's base levels). */
    data class TerrainVersion(val fine: String?, val layers: String?, val algo: Int, val base: String? = null)

    /**
     * A horizon set as read ([read]), not yet checked or turned into a [HorizonSet]: [meta] holds every member but the points (a few KB:
     * the area, the terrain, the params), [points] the vantage points in compact form (NaN: missing, null or not a number). A set's
     * points are most of its size (around 10 MB of JSON for a city's vantage points): as an org.json tree they took ~150 MB, which ran
     * the app out of memory, so they are read in one pass straight into arrays.
     * [text]: the JSON as downloaded, to store; null when read from storage. [built]: the calculator's set, when the storage held it
     * ready ([PackedHorizon]; the points are then only where they are, without their profiles).
     */
    class RawHorizon internal constructor(val meta: JSONObject, val points: List<RawPoint?>?, val text: String?, val built: HorizonSet? = null)

    /** A vantage point as read: null profiles are missing or null in the JSON; a null entry or pair is not an object / array. */
    class RawPoint internal constructor(
        val lat: Double, val lon: Double, val ground: Double, val height: Double,
        val sunrise: RawProfile?, val sunset: RawProfile?, val wins: Map<SolarEvent, List<DoubleArray?>>?,
    )

    /** A profile as read; entries null: the member was there but not an array. */
    class RawProfile internal constructor(val entries: List<RawEntry?>?)

    /** A profile entry as read (has*: whether the member was there, even null). */
    class RawEntry internal constructor(
        val azimuthDeg: Double, val hasElevation: Boolean, val elevationDeg: Double, val hasDistance: Boolean, val distanceKm: Double,
        val heightM: Double, val floorM: Double, val alternates: List<DoubleArray?>?, val baseCandidates: List<DoubleArray?>?,
    )

    /** A horizon set for the calculator ([set]) and what is kept of the rest of the server's answer ([meta], [text]). */
    class ServerHorizon(raw: RawHorizon, baseOnly: Boolean = false) {
        val set: HorizonSet = raw.built ?: buildSet(raw, baseOnly)
        val meta: JSONObject = raw.meta
        val text: String? = raw.text
        val areaName: String? = meta.optJSONObject("area")?.optString("name")?.takeIf { it.isNotEmpty() }
        val terrain: TerrainVersion get() = terrainOf(meta)
    }

    private fun query(lat: Double, lon: Double, area: Boolean, radiusKm: Double?, heightM: Double?, moon: Boolean, version: String?, outline: Boolean = false): String {
        val q = ArrayList<String>()
        q.add("lat=" + String.format(Locale.ROOT, "%.6f", lat))
        q.add("lon=" + String.format(Locale.ROOT, "%.6f", lon))
        if (area) q.add("area=auto")
        if (area && outline) q.add("outline=1")
        if (radiusKm != null && radiusKm != 0.0) q.add("radius_km=$radiusKm")
        if (heightM != null) q.add("height=$heightM")
        if (moon) q.add("moon=1")
        if (version != null) q.add("v=" + URLEncoder.encode(version, "UTF-8"))
        return q.joinToString("&")
    }

    private fun get(url: String, what: String): JSONObject {
        try {
            return WeatherHttp.getJson(url, 60000, what)
        } catch (e: WeatherHttpException) {
            throw pendingOr(e, what)
        }
    }

    private fun pendingOr(e: WeatherHttpException, what: String): Exception {
        val body = e.body
        if (e.status == 503 && body != null && body.optBoolean("computing", false)) {
            val retry = body.optInt("retryAfterS", 0).takeIf { it > 0 } ?: 15
            return HorizonPendingException("$what: ${body.optString("error", "computing")}", retry, body.optInt("etaS", 0).takeIf { it > 0 })
        }
        return e
    }

    /** A horizon set from the server, read without an org.json tree of it ([RawHorizon]). */
    private fun getHorizon(url: String, what: String = "horizon"): RawHorizon {
        val (status, text) = WeatherHttp.get(url, 60000)
        if (status !in 200..299) {
            val body = try { JSONObject(text) } catch (e: Exception) { null }// an error answer: a few bytes
            throw pendingOr(WeatherHttpException("$what failed: ${body?.optString("error")?.takeIf { it.isNotEmpty() } ?: "HTTP $status"}", status, body), what)
        }
        return try { read(StringReader(text), text) } catch (e: Exception) { throw WeatherHttpException("$what failed: not JSON", status) }
    }

    /** The horizon set for a point (radiusKm 0, the eye heightM above sea level) or for vantage points within radiusKm. */
    @JvmStatic
    @JvmOverloads
    fun fetchHorizon(baseUrl: String, lat: Double, lon: Double, radiusKm: Double? = null, heightM: Double? = null, version: String? = null): RawHorizon =
        getHorizon("${baseUrl.trimEnd('/')}/v1/horizon?${query(lat, lon, false, radiusKm, heightM, false, version)}")

    /**
     * Vantage search over the official area (neighbourhood, village, city) containing the point; the server picks the area. The
     * answer's `area` carries its outline (`polygons`), so a stored horizon can be reused exactly inside it.
     */
    @JvmStatic
    @JvmOverloads
    fun fetchHorizonForArea(baseUrl: String, lat: Double, lon: Double, moon: Boolean = false, version: String? = null): RawHorizon =
        getHorizon("${baseUrl.trimEnd('/')}/v1/horizon?${query(lat, lon, true, null, null, moon, version, outline = true)}")

    /**
     * The base level's candidates for one place and one eye heightM above sea level (/v1/base), with no horizon: a set with one point
     * (`height` the eye asked for, `ground` the ground there) whose sunrise / sunset entries, every 0.5 degrees over 0-180 and
     * 180-360, carry only their `baseCandidates`. The first request near a place can fail with [HorizonPendingException] while the
     * server builds the base surface (seconds). version: the base settings (`terrain.base`), so another's cached answer isn't used.
     */
    @JvmStatic
    fun fetchBase(baseUrl: String, lat: Double, lon: Double, heightM: Double, version: String? = null): ServerHorizon =
        ServerHorizon(getHorizon("${baseUrl.trimEnd('/')}/v1/base?${query(lat, lon, false, null, heightM, false, version)}", "base level"), baseOnly = true)

    /** What the server would build the area's horizon from, without computing it (a few bytes). */
    @JvmStatic
    fun fetchTerrainVersion(baseUrl: String, lat: Double, lon: Double, area: Boolean = true, moon: Boolean = false): TerrainVersion =
        terrainOf(get("${baseUrl.trimEnd('/')}/v1/terrain-version?${query(lat, lon, area, null, null, moon, null)}", "terrain version"), versionAnswer = true)

    /** The terrain a horizon set was built from (or a /v1/terrain-version answer). */
    @JvmStatic
    fun terrainOf(j: JSONObject, versionAnswer: Boolean = false): TerrainVersion {
        val t = if (versionAnswer) j else j.optJSONObject("terrain") ?: JSONObject()
        val fineAny = t.opt("fine")
        val fine = when (fineAny) {
            is JSONObject -> fineAny.optString("version").ifEmpty { fineAny.optString("signature") }.ifEmpty { null }
            is String -> fineAny.ifEmpty { null }
            else -> null
        }
        return TerrainVersion(fine, t.optString("layers").takeIf { it.isNotEmpty() && !t.isNull("layers") }, t.optInt("algo", 1),
            t.optString("base").takeIf { it.isNotEmpty() && !t.isNull("base") })
    }

    @JvmStatic
    fun sameTerrain(a: TerrainVersion, b: TerrainVersion) = a.fine == b.fine && a.layers == b.layers && a.algo == b.algo && a.base == b.base

    // ------------------------------------------------------------------------------------- reading a set in one pass

    /** A horizon set's JSON (an object), read in one pass ([RawHorizon]). Throws on JSON that isn't one. */
    @JvmStatic
    @JvmOverloads
    fun read(json: Reader, text: String? = null): RawHorizon = JsonReader(json).use { r -> readSet(r, text).also { r.peek() } }

    /**
     * A stored horizon file ({"horizon": set, "terrainCheckedAt": ms}), read in one pass: the set (null when it isn't an object) and
     * when its terrain was last checked. Null when the file is missing or unreadable.
     */
    @JvmStatic
    fun readStored(f: File?): Pair<RawHorizon?, Long?>? = try {
        if (f == null || !f.isFile) null else JsonReader(f.bufferedReader()).use { r ->
            var set: RawHorizon? = null
            var checkedAt: Long? = null
            r.beginObject()
            while (r.hasNext()) when (r.nextName()) {
                "horizon" -> if (r.peek() == JsonToken.BEGIN_OBJECT) set = readSet(r, null) else r.skipValue()
                "terrainCheckedAt" -> checkedAt = r.num().takeIf { it.isFinite() }?.toLong()
                else -> r.skipValue()
            }
            r.endObject()
            Pair(set, checkedAt)
        }
    } catch (e: Exception) {
        null
    }

    private fun readSet(r: JsonReader, text: String?): RawHorizon {
        val meta = JSONObject()
        var points: List<RawPoint?>? = null
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            if (name == "points") {
                if (r.peek() == JsonToken.BEGIN_ARRAY) points = r.list { readPoint(it) } else { r.skipValue(); points = null }
            } else meta.put(name, r.tree())
        }
        r.endObject()
        return RawHorizon(meta, points, text)
    }

    private fun readPoint(r: JsonReader): RawPoint? {
        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); return null }
        var lat = Double.NaN; var lon = Double.NaN; var ground = Double.NaN; var height = Double.NaN
        var sunrise: RawProfile? = null; var sunset: RawProfile? = null
        var wins: Map<SolarEvent, List<DoubleArray?>>? = null
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "lat" -> lat = r.num()
            "lon" -> lon = r.num()
            "ground" -> ground = r.num()
            "height" -> height = r.num()
            "sunrise" -> sunrise = readProfile(r)
            "sunset" -> sunset = readProfile(r)
            "wins" -> wins = readWins(r)
            else -> r.skipValue()
        }
        r.endObject()
        return RawPoint(lat, lon, ground, height, sunrise, sunset, wins)
    }

    /** Null when missing or null; entries null when not an array. */
    private fun readProfile(r: JsonReader): RawProfile? = when (r.peek()) {
        JsonToken.NULL -> { r.nextNull(); null }
        JsonToken.BEGIN_ARRAY -> RawProfile(r.list { readEntry(it) })
        else -> { r.skipValue(); RawProfile(null) }
    }

    private fun readEntry(r: JsonReader): RawEntry? {
        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); return null }
        var az = Double.NaN; var el = Double.NaN; var dist = Double.NaN; var h = Double.NaN; var floor = Double.NaN
        var hasEl = false; var hasDist = false
        var alts: List<DoubleArray?>? = null; var base: List<DoubleArray?>? = null
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "azimuthDeg" -> az = r.num()
            "elevationDeg" -> { hasEl = true; el = r.num() }
            "distanceKm" -> { hasDist = true; dist = r.num() }
            "heightM" -> h = r.num()
            "floorM" -> floor = r.num()
            "alternates" -> alts = r.pairsOrNull()
            "baseCandidates" -> base = r.pairsOrNull()
            else -> r.skipValue()
        }
        r.endObject()
        return RawEntry(az, hasEl, el, hasDist, dist, h, floor, alts, base)
    }

    private fun readWins(r: JsonReader): Map<SolarEvent, List<DoubleArray?>>? {
        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); return null }
        val wins = HashMap<SolarEvent, List<DoubleArray?>>()
        r.beginObject()
        while (r.hasNext()) {
            val ev = r.nextName().let { n -> SolarEvent.entries.firstOrNull { it.name.lowercase() == n } }
            val pairs = r.pairsOrNull()
            if (ev != null && pairs != null) wins[ev] = pairs
        }
        r.endObject()
        return wins
    }

    /** A number (NaN: null or not a number). */
    private fun JsonReader.num(): Double = when (peek()) {
        JsonToken.NUMBER -> nextDouble()
        JsonToken.STRING -> nextString().toDoubleOrNull() ?: Double.NaN
        JsonToken.NULL -> { nextNull(); Double.NaN }
        else -> { skipValue(); Double.NaN }
    }

    private fun <T> JsonReader.list(item: (JsonReader) -> T): List<T> {
        val out = ArrayList<T>()
        beginArray()
        while (hasNext()) out.add(item(this))
        endArray()
        out.trimToSize()
        return out
    }

    /** [a, b] pairs (null: not an array); a pair null when not an array, its missing numbers NaN. */
    private fun JsonReader.pairsOrNull(): List<DoubleArray?>? {
        if (peek() != JsonToken.BEGIN_ARRAY) { skipValue(); return null }
        return list { r ->
            if (r.peek() != JsonToken.BEGIN_ARRAY) { r.skipValue(); null } else {
                val p = doubleArrayOf(Double.NaN, Double.NaN)
                var i = 0
                r.beginArray()
                while (r.hasNext()) { if (i < 2) p[i] = r.num() else r.skipValue(); i++ }
                r.endArray()
                p
            }
        }
    }

    /** A small value as org.json (the set's members but the points). */
    private fun JsonReader.tree(): Any = when (peek()) {
        JsonToken.BEGIN_OBJECT -> JSONObject().also { o -> beginObject(); while (hasNext()) o.put(nextName(), tree()); endObject() }
        JsonToken.BEGIN_ARRAY -> JSONArray().also { a -> beginArray(); while (hasNext()) a.put(tree()); endArray() }
        JsonToken.NUMBER -> nextString().let { it.toLongOrNull() ?: it.toDouble() }
        JsonToken.BOOLEAN -> nextBoolean()
        JsonToken.NULL -> { nextNull(); JSONObject.NULL }
        else -> nextString()
    }

    // ------------------------------------------------------------------------------------- the set for the calculator

    private fun need(v: Double, what: String): Double = if (v.isNaN()) throw IllegalArgumentException("horizon: no $what") else v

    private fun pairs(a: List<DoubleArray?>, what: String): List<DoubleArray> =
        a.map { p -> if (p == null || p[0].isNaN() || p[1].isNaN()) throw IllegalArgumentException("horizon: bad $what") else p }

    /** baseOnly: a /v1/base answer, whose entries are directions with their candidates and no ridge (its distance and height are 0). */
    private fun buildProfile(p: RawProfile?, baseOnly: Boolean): HorizonProfile? {
        val entries = p?.entries
        if (entries.isNullOrEmpty()) return null
        return HorizonProfile(entries.map { e ->
            if (e == null) throw IllegalArgumentException("horizon: an entry is not an object")
            if (baseOnly) DemHorizonPoint(need(e.azimuthDeg, "azimuthDeg"), 0.0, 0.0, baseCandidates = e.baseCandidates?.let { pairs(it, "baseCandidates") })
            else if (e.hasElevation && !e.elevationDeg.isNaN()) ObservedHorizonPoint(need(e.azimuthDeg, "azimuthDeg"), e.elevationDeg)
            else DemHorizonPoint(
                need(e.azimuthDeg, "azimuthDeg"), need(e.distanceKm, "distanceKm"), need(e.heightM, "heightM"),
                e.alternates?.let { pairs(it, "alternates") } ?: emptyList(),
                e.floorM.takeIf { it.isFinite() },
                e.baseCandidates?.let { pairs(it, "baseCandidates") },
            )
        })
    }

    /** The calculator's HorizonSet (throws when a point lacks what it needs, as reading it as JSON did). */
    private fun buildSet(raw: RawHorizon, baseOnly: Boolean): HorizonSet {
        return setOf(raw.meta, (raw.points ?: emptyList()).map { p ->
            if (p == null) throw IllegalArgumentException("horizon: a point is not an object")
            val wins = HashMap<SolarEvent, List<DoubleArray>>()
            p.wins?.forEach { (ev, w) -> wins[ev] = pairs(w, "wins") }
            HorizonSetPoint(need(p.lat, "lat"), need(p.lon, "lon"), p.ground.takeIf { !it.isNaN() } ?: 0.0, p.height.takeIf { !it.isNaN() } ?: 0.0,
                buildProfile(p.sunrise, baseOnly), buildProfile(p.sunset, baseOnly), wins)
        })
    }

    /** A set from its other members ([RawHorizon.meta]) and its points. hash: its [HorizonSet.contentHash], when known. */
    internal fun setOf(j: JSONObject, points: List<HorizonSetPoint>, hash: Long? = null) =
        HorizonSet(j.optString("mode", "point"), points, j.optJSONObject("terrain")?.optInt("algo", 1), terrainKeyOf(j),
            j.optJSONObject("params")?.let { WeatherHttp.numOrNull(it, "minKm") }, j.optBoolean("fullHorizons"), hash, terrainOf(j).base)

    /** A HorizonSet from the server's JSON. */
    @JvmStatic
    fun parseSet(j: JSONObject): HorizonSet = ServerHorizon(read(StringReader(j.toString()))).set

    /** The fine and layer versions a horizon was built from, as one file-name-safe key; null when the answer carries neither. */
    @JvmStatic
    fun terrainKeyOf(j: JSONObject): String? {
        if (j.optJSONObject("terrain") == null) return null
        val t = terrainOf(j)
        if (t.fine == null && t.layers == null) return null
        return "${t.fine ?: "-"}_${t.layers ?: "-"}".replace(Regex("[^A-Za-z0-9_-]"), "").take(64).ifEmpty { null }
    }
}
