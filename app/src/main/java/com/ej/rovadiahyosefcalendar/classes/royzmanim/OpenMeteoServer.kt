package com.ej.rovadiahyosefcalendar.classes.royzmanim

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.FutureTask

/**
 * How the forecast's air is worked out (the website's air-version.js; the server's AIR_VERSION is the same number). An answer, a stored
 * forecast or a stored sunrise of another version is not used. Raise it together with the website's.
 */
const val AIR_VERSION = 5

/** What our own copy of Open-Meteo says of itself (its runs.json). [refreshedAt]: the oldest of the checks (epoch ms). */
internal class OpenMeteoServerStatus(val refreshedAt: Long, val runs: Map<String, Run>) {
    /** [checkedAt]: when the model was last found up to date (epoch ms). */
    class Run(val availableAt: Long, val intervalMs: Long, val checkedAt: Long?)

    /** Whether the copy of these models is up to date. */
    fun isCurrent(domains: List<String>, now: Long) = domains.all { now - (runs[it]?.checkedAt ?: refreshedAt) < MAX_COPY_AGE_MS }

    /** Whether any of the copy is. */
    fun isUsable(now: Long) = now - refreshedAt < MAX_COPY_AGE_MS || runs.keys.any { isCurrent(listOf(it), now) }

    /** Whether the copy is up to date for all the places of a forecast request. */
    fun covers(url: String, now: Long): Boolean {
        val q = OpenMeteoAddress(url)
        fun numbers(k: String) = (q[k] ?: "").split(',').map { it.toDoubleOrNull() ?: Double.NaN }
        return numbers("latitude").zip(numbers("longitude")).all { (lat, lon) -> isCurrent(ModelRuns.modelDomains(q["models"] ?: "", lat, lon), now) }
    }

    companion object {
        /** It looks for new runs every 5 minutes, and downloading them all from nothing took 32: past this, something is wrong. */
        private const val MAX_COPY_AGE_MS = 60 * 60 * 1000L

        /** Throws when it isn't one. */
        fun parse(j: JSONObject): OpenMeteoServerStatus {
            val runs = j.getJSONObject("runs")
            return OpenMeteoServerStatus(j.getLong("refreshedAt"), runs.keys().asSequence().associateWith { name ->
                val r = runs.getJSONObject(name)
                Run(r.getLong("availableAt"), r.getLong("intervalMs"), if (r.isNull("checkedAt")) null else r.getLong("checkedAt"))
            })
        }
    }
}

/** An Open-Meteo address taken apart (its values hold no escapes). */
internal class OpenMeteoAddress(url: String) {
    val host: String
    val path: String
    /** With its question mark. */
    val search: String
    private val values: Map<String, String>

    init {
        val base = url.substringBefore('?').substringAfter("://")
        host = base.substringBefore('/')
        path = base.removePrefix(host)
        search = if ('?' in url) "?" + url.substringAfter('?') else ""
        values = search.drop(1).split('&').filter { it.isNotEmpty() }.associate { it.substringBefore('=') to it.substringAfter('=', "") }
    }

    operator fun get(k: String): String? = values[k]
}

/**
 * Our own copy of Open-Meteo (the same software and forecasts, kept on our machine), asked before the hosted service, whose limits are
 * per connection (port of the website's open-meteo-server.js):
 *
 *   ours first     what it keeps on disk: the path forecasts (a named model) and ground heights (these from our terrain server
 *                  before that)
 *   hosted first   the rest (years of past weather, haze, single-temperature forecasts): ours is asked only when the hosted service
 *                  can't answer
 *   hosted only    sea temperatures, and path forecasts with humidity (our copy has none)
 *
 * `<url>/runs.json` says when each model of the copy was last found up to date. A model that has fallen behind alone is asked of the
 * hosted service, at the places it covers. Everything here blocks: call it off the main thread.
 */
internal object OpenMeteoServer {
    const val URL = "https://hanetz.royzmanim.com/open-meteo"
    /** The status is read again after this, also after a failure: how long a server in trouble is left alone. */
    private const val STATUS_REUSE_MS = 5 * 60 * 1000L
    private const val STATUS_TIMEOUT_MS = 5000
    /** Requests of one address wait their turn there, 20 s at most, so past this it isn't coming. */
    private const val ANSWER_TIMEOUT_MS = 30000
    /** What the server keeps up to date (its refresh script's models). */
    private val SYNCED_MODELS = setOf("gfs_seamless", "icon_seamless", "gem_seamless")
    private val SHARED_HOSTS = setOf("api.open-meteo.com", "archive-api.open-meteo.com", "air-quality-api.open-meteo.com")

    /** A 4xx (but not 429) from our server: its answer to this request, not a sign of trouble. */
    class RefusedException(status: Int) : WeatherHttpException("HTTP $status", status)

    private class Entry(val at: Long, val status: FutureTask<OpenMeteoServerStatus?>, @Volatile var bad: Boolean = false)
    private var entry: Entry? = null

    /** The status, or null: out of reach, or its copy too old. */
    fun status(): OpenMeteoServerStatus? {
        val now = DataEnvironment.now()
        val e = synchronized(this) { entry?.takeIf { now - it.at < STATUS_REUSE_MS } ?: Entry(now, FutureTask { read() }).also { entry = it } }
        e.status.run()// (whoever is first; the others wait)
        return e.status.get().also { if (it == null) e.bad = true }
    }

    private fun read(): OpenMeteoServerStatus? = try {
        OpenMeteoServerStatus.parse(WeatherHttp.getJson("$URL/runs.json", STATUS_TIMEOUT_MS, "Open-Meteo server status")).takeIf { it.isUsable(DataEnvironment.now()) }
    } catch (e: Exception) {
        null
    }

    /** The status, come with another answer of the server's ([ServerAir]). */
    fun note(s: OpenMeteoServerStatus) = set(s.takeIf { it.isUsable(DataEnvironment.now()) })

    /** Left alone for a while. */
    private fun markDown() = set(null)

    @Synchronized
    private fun set(s: OpenMeteoServerStatus?) { entry = Entry(DataEnvironment.now(), FutureTask { s }.also { it.run() }, bad = s == null) }

    /** Whether it may answer: it isn't known to be in trouble. */
    @Synchronized
    fun isUp(): Boolean = entry?.let { it.bad && DataEnvironment.now() - it.at < STATUS_REUSE_MS } != true

    /** Tests: forget what it said. */
    @Synchronized
    fun forgetForTests() { entry = null; GroundHeights.forgetForTests() }

    /** An answer of our server's; throws what makes it unusable. */
    fun ask(url: String): String {
        val (status, text) = WeatherHttp.get(url, ANSWER_TIMEOUT_MS)
        if (status in 200..299) return text
        throw if (status < 500 && status != 429) RefusedException(status) else WeatherHttpException("HTTP $status", status)
    }

    private fun askJson(url: String): Any = parse(ask(url)).also { if (isError(it)) throw RefusedException(200) }

    private fun parse(text: String): Any = try {
        text.trimStart().let { if (it.startsWith("[")) JSONArray(it) else JSONObject(it) }
    } catch (e: org.json.JSONException) {
        throw IOException("not JSON", e)
    }

    private fun isError(j: Any) = j is JSONObject && j.optBoolean("error", false)

    /** A place outside what the server's copy covers is answered with nothing but nulls. */
    private fun hasHoles(j: Any): Boolean {
        val list = if (j is JSONArray) (0 until j.length()).map { j.optJSONObject(it) } else listOf(j as? JSONObject)
        return list.any { one -> one?.optJSONObject("hourly")?.optJSONArray("temperature_2m")?.let { t -> (0 until t.length()).all { t.isNull(it) } } == true }
    }

    /** One Open-Meteo request: from our server and the hosted service, in the order that suits it. [hosted] asks the hosted service. */
    fun orHosted(url: String, timeoutMs: Int, hosted: (String) -> Any): Any {
        val u = OpenMeteoAddress(url)
        if (u.host !in SHARED_HOSTS) return hosted(url)
        val synced = u.path == "/v1/forecast" && u["models"] in SYNCED_MODELS
        if (synced && u["hourly"]?.let { "dew_point" in it || "relative_humidity" in it } == true) return hosted(url)
        val heights = u.path == "/v1/elevation"
        val status = status()
        if (synced || heights) {
            fun oursFirst(address: String): Any {
                val a = OpenMeteoAddress(address)
                if (status != null && isUp() && (a.path != "/v1/forecast" || status.covers(address, DataEnvironment.now()))) {
                    try {
                        val j = askJson(URL + a.path + a.search)
                        if (!hasHoles(j)) return j
                    } catch (e: IOException) {
                        if (e !is RefusedException) markDown()
                    }
                }
                return hosted(address)
            }
            return if (heights) terrainHeights(url, ::oursFirst) else oursFirst(url)
        }
        try {
            return hosted(url)
        } catch (e: IOException) {
            // read from Open-Meteo's storage as asked: slow at times, so only the request's own time limit applies
            if (status != null) try {
                val (code, text) = WeatherHttp.get(URL + u.path + u.search, timeoutMs)
                if (code in 200..299) parse(text).let { if (!isError(it) && !hasHoles(it)) return it }
            } catch (_: IOException) { }
            throw e// the hosted service's error says more
        }
    }

    /** Heights from our terrain (what the horizons are made from), the points it doesn't have filled in from [rest]. */
    private fun terrainHeights(hosted: String, rest: (String) -> Any): Any {
        val u = OpenMeteoAddress(hosted)
        val got = try { (askJson("${RefractionRepository.REFRACTION_SERVER}/v1/elevation${u.search}") as? JSONObject)?.optJSONArray("elevation") } catch (e: IOException) { null }
            ?: return rest(hosted)
        val missing = (0 until got.length()).filter { !WeatherHttp.num(got, it).isFinite() }
        if (missing.isNotEmpty()) {
            fun only(k: String) = (u[k] ?: "").split(',').let { all -> missing.joinToString("%2C") { all.getOrElse(it) { "" } } }
            val more = (rest("https://${u.host}${u.path}?latitude=${only("latitude")}&longitude=${only("longitude")}") as? JSONObject)?.optJSONArray("elevation")
            missing.forEachIndexed { n, i -> if (more != null && n < more.length()) got.put(i, more.get(n)) }
        }
        return JSONObject().put("elevation", got)
    }
}

/** Ground heights (m) by point, for the app's run: the terrain doesn't change. */
internal object GroundHeights {
    private val known = ConcurrentHashMap<String, Double>()
    /** Most coordinates in one request (the elevation API's limit). */
    const val MAX_COORDS = 100

    private fun key(p: DoubleArray) = "${jsFixed(p[0], 4)},${jsFixed(p[1], 4)}"

    fun forgetForTests() = known.clear()

    /** The ground's height at each place (latitude, longitude), null where it isn't known. Throws when they can't be had. */
    fun at(places: List<DoubleArray>, timeoutMs: Int): List<Double?> {
        places.map(::key).distinct().filter { !known.containsKey(it) }.chunked(MAX_COORDS).map { list ->
            fetch {
                val url = "https://api.open-meteo.com/v1/elevation?latitude=${list.joinToString(",") { it.substringBefore(',') }}&longitude=${list.joinToString(",") { it.substringAfter(',') }}"
                val e = (WeatherHttp.getOpenMeteo(url, timeoutMs = timeoutMs) as? JSONObject)?.optJSONArray("elevation")
                if (e == null || e.length() != list.size) throw WeatherHttpException("Open-Meteo returned no ground heights")
                list.forEachIndexed { i, k -> WeatherHttp.num(e, i).let { if (it.isFinite()) known[k] = it } }
            }
        }.forEach { it.await() }
        return places.map { known[key(it)] }
    }
}

/** JS's `toFixed`: of two equally near, the larger in size, and no "-0.0" for a negative zero. */
internal fun jsFixed(v: Double, digits: Int): String =
    if (v < 0) "-" + jsFixed(-v, digits) else BigDecimal(v).setScale(digits, RoundingMode.HALF_UP).toPlainString()

/** A number as JSON.stringify writes it (of the size of coordinates and versions: no exponents). */
internal fun jsNumber(v: Double): String = if (v == Math.rint(v) && Math.abs(v) < 1e15) v.toLong().toString() else BigDecimal(v.toString()).stripTrailingZeros().toPlainString()
