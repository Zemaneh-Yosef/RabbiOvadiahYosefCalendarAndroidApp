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
    data class TerrainVersion(
        val fine: String?, val layers: String?, val algo: Int, val base: String? = null,
        /** Which outline an official area's spots were looked for inside. */
        val boundary: String? = null,
    )

    /** What a request for an area's horizon asks for beside the place. */
    class AreaOptions(
        val version: String? = null, val moon: Boolean = false,
        /**
         * False: without the base level's candidates, for a caller that has the person's own ([fetchBase]): the set then says so
         * ([HorizonSet.baseLeftOut]).
         */
        val base: Boolean = true,
        /**
         * Where the server is computing this place again after a change of its method: the horizon from before it, at once, which then says
         * so ([HorizonSet.outdated]).
         */
        val stale: Boolean = false,
        /** Only the directions the Sun passes on these dates, for a place's first visit ([HorizonSet.window]). */
        val days: HorizonWindow? = null,
    )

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
        val lowest: Map<SolarEvent, LowestTerrain>? = null,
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
        if (heightM != null) q.add("height=${jsNumber(heightM)}")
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
     * answer's `area` carries its outline (`polygons`), so a stored horizon can be reused exactly inside it. A spot has a profile only
     * for the event it is kept for ([HorizonSet.eventSpots]).
     */
    @JvmStatic
    @JvmOverloads
    fun fetchHorizonForArea(baseUrl: String, lat: Double, lon: Double, options: AreaOptions = AreaOptions()): RawHorizon {
        val q = arrayListOf(query(lat, lon, true, null, null, options.moon, options.version, outline = true), "packed=1")
        if (!options.base) q.add("base=0")
        q.add("needed=1")
        if (options.stale) q.add("stale=1")
        options.days?.let { q.add("from=${it.from}&to=${it.to}") }
        return getHorizon("${baseUrl.trimEnd('/')}/v1/horizon?${q.joinToString("&")}")
    }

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
            t.optString("base").takeIf { it.isNotEmpty() && !t.isNull("base") }, t.optString("boundary").takeIf { it.isNotEmpty() && !t.isNull("boundary") })
    }

    @JvmStatic
    fun sameTerrain(a: TerrainVersion, b: TerrainVersion) = a == b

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
        val shared = SharedPairs()
        var points: List<RawPoint?>? = null
        var packed = false
        var columns: Map<String, IntArray>? = null
        r.beginObject()
        while (r.hasNext()) when (val name = r.nextName()) {
            "points" -> if (r.peek() == JsonToken.BEGIN_ARRAY) points = r.list { readPoint(it, shared) } else { r.skipValue(); points = null }
            "packed" -> { if (r.num() != 1.0) throw IllegalArgumentException("horizon: packed in another form"); packed = true }
            "columns" -> columns = readColumns(r)
            else -> meta.put(name, r.tree())
        }
        r.endObject()
        if (packed) {
            points = unpackColumns(points ?: emptyList(), columns ?: throw IllegalArgumentException("horizon: no columns"))
            if (meta.optBoolean("hasBase") && "sunrise.baseCandidates.count" !in columns) meta.put(BASE_LEFT_OUT, true)
        }
        return RawHorizon(meta, points, text)
    }

    // The server's packed form (`packed: 1`, its horizon_pack.py) has the profiles as `columns`: each holds one field as whole numbers, each
    // the difference from the one before in its profile. It is read into the same points.

    /** In [RawHorizon.meta]: the set has a base level whose candidates weren't asked for. */
    private const val BASE_LEFT_OUT = "baseLeftOut"
    private const val AZIMUTH_STEPS = 100.0
    private const val DISTANCE_STEPS = 1000.0
    private const val HEIGHT_STEPS = 10.0

    private fun readColumns(r: JsonReader): Map<String, IntArray> {
        val out = HashMap<String, IntArray>()
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            var a = IntArray(64)
            var n = 0
            r.beginArray()
            while (r.hasNext()) { if (n == a.size) a = a.copyOf(2 * n); a[n++] = r.nextInt() }
            r.endArray()
            out[name] = a.copyOf(n)
        }
        r.endObject()
        return out
    }

    /** The points with their profiles from the columns: all the points' sunrises, then all their sunsets. Throws when they don't fit together. */
    private fun unpackColumns(points: List<RawPoint?>, columns: Map<String, IntArray>): List<RawPoint?> {
        fun check(ok: Boolean) { if (!ok) throw IllegalArgumentException("horizon: its columns don't fit together") }
        fun need(name: String) = columns[name] ?: throw IllegalArgumentException("horizon: no $name")
        val counts = need("count")
        check(counts.size == 2 * points.size)
        val profiles = Array(2) { arrayOfNulls<RawProfile>(points.size) }
        SolarEvent.entries.forEachIndexed { e, event ->
            val prefix = event.name.lowercase()
            val az = need("$prefix.azimuth"); val km = need("$prefix.distance"); val m = need("$prefix.height")
            val has = need("$prefix.hasFloor"); val floors = need("$prefix.floor")
            check(km.size == az.size && m.size == az.size && has.size == az.size)
            /** Lists of pairs by direction (0: it has none; else the number of pairs + 1), read in order. */
            class Lists(key: String) {
                val count = columns["$prefix.$key.count"]
                val distances = if (count == null) IntArray(0) else need("$prefix.$key.distance")
                val heights = if (count == null) IntArray(0) else need("$prefix.$key.height")
                var at = 0
                init { check(count == null || count.size == az.size) }
                /** equal lists, which neighbouring directions often share, are kept once */
                val kept = HashMap<List<Int>, List<DoubleArray>>()
                fun next(i: Int): List<DoubleArray>? {
                    val n = (count ?: return null)[i] - 1
                    if (n < 0) { check(n == -1); return null }
                    check(at + n <= distances.size && at + n <= heights.size)
                    var x = 0; var y = 0
                    val steps = ArrayList<Int>(2 * n)
                    for (g in at until at + n) { x += distances[g]; y += heights[g]; steps.add(x); steps.add(y) }
                    at += n
                    return kept.getOrPut(steps) { List(n) { doubleArrayOf(steps[2 * it] / DISTANCE_STEPS, steps[2 * it + 1] / HEIGHT_STEPS) } }
                }
            }
            val alternates = Lists("alternates")
            val base = Lists("baseCandidates")
            var i = 0
            var f = 0
            for (k in points.indices) {
                val n = counts[e * points.size + k]
                check(n >= 0 && i + n <= az.size)
                var a = 0; var d = 0; var h = 0; var floor = 0
                profiles[e][k] = RawProfile(List(n) {
                    a += az[i]; d += km[i]; h += m[i]
                    var floorM = Double.NaN
                    if (has[i] != 0) { check(f < floors.size); floor += floors[f++]; floorM = floor / HEIGHT_STEPS }
                    val entry = RawEntry(a / AZIMUTH_STEPS, false, Double.NaN, true, d / DISTANCE_STEPS, h / HEIGHT_STEPS, floorM, alternates.next(i), base.next(i))
                    i++
                    entry
                })
            }
            check(i == az.size)
        }
        return points.mapIndexed { k, p -> p?.let { RawPoint(it.lat, it.lon, it.ground, it.height, profiles[0][k], profiles[1][k], it.wins, it.lowest) } }
    }

    /** The lists of pairs of a set being read: equal ones, which neighbouring directions often have, are kept once. */
    private class SharedPairs {
        private class Key(val list: List<DoubleArray?>) {
            private val hash = list.fold(1) { h, p -> h * 31 + p.contentHashCode() }
            override fun hashCode() = hash
            override fun equals(other: Any?) = other is Key && list.size == other.list.size && list.indices.all { list[it].contentEquals(other.list[it]) }
        }
        private val kept = HashMap<Key, List<DoubleArray?>>()
        fun of(l: List<DoubleArray?>?): List<DoubleArray?>? = if (l == null) null else kept.getOrPut(Key(l)) { l }
    }

    private fun readPoint(r: JsonReader, shared: SharedPairs): RawPoint? {
        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); return null }
        var lat = Double.NaN; var lon = Double.NaN; var ground = Double.NaN; var height = Double.NaN
        var sunrise: RawProfile? = null; var sunset: RawProfile? = null
        var wins: Map<SolarEvent, List<DoubleArray?>>? = null
        var lowest: Map<SolarEvent, LowestTerrain>? = null
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "lat" -> lat = r.num()
            "lon" -> lon = r.num()
            "ground" -> ground = r.num()
            "height" -> height = r.num()
            "sunrise" -> sunrise = readProfile(r, shared)
            "sunset" -> sunset = readProfile(r, shared)
            "wins" -> wins = readWins(r)
            "lowest" -> lowest = readLowest(r)
            else -> r.skipValue()
        }
        r.endObject()
        return RawPoint(lat, lon, ground, height, sunrise, sunset, wins, lowest)
    }

    /** Null when missing or null; entries null when not an array. */
    private fun readProfile(r: JsonReader, shared: SharedPairs): RawProfile? = when (r.peek()) {
        JsonToken.NULL -> { r.nextNull(); null }
        JsonToken.BEGIN_ARRAY -> RawProfile(r.list { readEntry(it, shared) })
        else -> { r.skipValue(); RawProfile(null) }
    }

    private fun readEntry(r: JsonReader, shared: SharedPairs): RawEntry? {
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
            "alternates" -> alts = shared.of(r.pairsOrNull())
            "baseCandidates" -> base = shared.of(r.pairsOrNull())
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

    /** {event: [lowest floor or null, lowest terrain or null]} */
    private fun readLowest(r: JsonReader): Map<SolarEvent, LowestTerrain>? {
        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); return null }
        val lowest = HashMap<SolarEvent, LowestTerrain>()
        r.beginObject()
        while (r.hasNext()) {
            val ev = r.nextName().let { n -> SolarEvent.entries.firstOrNull { it.name.lowercase() == n } }
            if (ev == null || r.peek() != JsonToken.BEGIN_ARRAY) { r.skipValue(); continue }
            val v = r.list { it.num() }
            lowest[ev] = LowestTerrain(v.getOrNull(0)?.takeIf { it.isFinite() }, v.getOrNull(1)?.takeIf { it.isFinite() })
        }
        r.endObject()
        return lowest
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

    /** The same list (not a copy: equal ones are shared), once every pair in it is known to be whole. */
    private fun pairs(a: List<DoubleArray?>, what: String): List<DoubleArray> {
        for (p in a) if (p == null || p[0].isNaN() || p[1].isNaN()) throw IllegalArgumentException("horizon: bad $what")
        @Suppress("UNCHECKED_CAST")
        return a as List<DoubleArray>
    }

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
                buildProfile(p.sunrise, baseOnly), buildProfile(p.sunset, baseOnly), wins, p.lowest)
        })
    }

    /** A set from its other members ([RawHorizon.meta]) and its points. hash: its [HorizonSet.contentHash], when known. */
    internal fun setOf(j: JSONObject, points: List<HorizonSetPoint>, hash: Long? = null) =
        HorizonSet(j.optString("mode", "point"), points, j.optJSONObject("terrain")?.optInt("algo", 1), terrainKeyOf(j),
            j.optJSONObject("params")?.let { WeatherHttp.numOrNull(it, "minKm") }, j.optBoolean("fullHorizons"), hash, terrainOf(j).base,
            id = if (j.isNull("id")) null else j.optString("id").ifEmpty { null }, hasBase = if (j.isNull("hasBase")) null else j.optBoolean("hasBase"),
            baseLeftOut = j.optBoolean(BASE_LEFT_OUT), window = windowOf(j), needed = j.optBoolean("needed"), outdated = j.optBoolean("outdated"),
            bbox = j.optJSONObject("area")?.optJSONArray("bbox")?.takeIf { it.length() == 4 }?.let { b -> DoubleArray(4) { WeatherHttp.num(b, it) } })

    private fun windowOf(j: JSONObject): HorizonWindow? =
        j.optJSONObject("window")?.let { HorizonWindow(java.time.LocalDate.parse(it.getString("from")), java.time.LocalDate.parse(it.getString("to"))) }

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
