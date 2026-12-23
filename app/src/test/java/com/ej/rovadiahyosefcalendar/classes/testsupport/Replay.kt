package com.ej.rovadiahyosefcalendar.classes.testsupport

import com.ej.rovadiahyosefcalendar.classes.royzmanim.DataEnvironment
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HttpResponse
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HttpTransport
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HostUnreachableException
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Base64

/**
 * The recordings of a place (recorded/<place>/<sha1 of URL>.json, as the website's permutation harness saves them) served by exact
 * URL, as the iOS app's Replay: any URL not recorded fails with an [IOException] and is listed, so a test can assert the app asks for
 * exactly the website's requests. Never touches the network.
 */
class Replay(directory: File) : HttpTransport {
    private class Recording(val status: Int, val headers: Map<String, String>, val body: ByteArray, val error: String?)

    private val byUrl = HashMap<String, Recording>()
    private val lock = Any()
    private val askedList = ArrayList<String>()
    private val unknownList = ArrayList<String>()
    private val headerMap = HashMap<String, Map<String, String>>()

    /** Requests that fail like a dead connection (a scenario's `fail` patterns). */
    @Volatile var failing: List<Regex> = emptyList()

    /** Answer a request for other points with the recording of the same request: the paths turn a little every day with the Sun. */
    @Volatile var anyPoints = false

    private fun withoutPoints(url: String) = url.replace(Regex("latitude=[^&]*&longitude=[^&]*"), "")

    init {
        val files = directory.listFiles { f -> f.extension == "json" } ?: error("no recordings in $directory")
        for (f in files) {
            val j = JSONObject(f.readText())
            val url = j.optString("url", "").ifEmpty { continue }
            val body = when {
                j.has("body") && !j.isNull("body") -> j.getString("body").toByteArray(Charsets.UTF_8)
                j.has("bodyBase64") && !j.isNull("bodyBase64") -> Base64.getMimeDecoder().decode(j.getString("bodyBase64"))
                else -> ByteArray(0)
            }
            val headers = HashMap<String, String>()
            j.optJSONObject("headers")?.let { h -> for (k in h.keys()) headers[k.lowercase()] = h.getString(k) }
            byUrl[url] = Recording(j.optInt("status", 0), headers, body, if (j.has("error") && !j.isNull("error")) j.optString("error") else null)
        }
    }

    /** The URLs asked, in order. */
    val asked: List<String> get() = synchronized(lock) { ArrayList(askedList) }
    /** The URLs asked that are not recorded. */
    val unknown: List<String> get() = synchronized(lock) { ArrayList(unknownList) }
    /** The request headers seen, by URL. */
    val headers: Map<String, Map<String, String>> get() = synchronized(lock) { HashMap(headerMap) }

    fun reset() = synchronized(lock) { askedList.clear(); unknownList.clear(); headerMap.clear() }

    override fun get(url: String, headers: Map<String, String>, connectTimeoutMs: Int, readTimeoutMs: Int): HttpResponse {
        val r: Recording
        synchronized(lock) {
            askedList.add(url)
            headerMap[url] = HashMap(headers)
            if (failing.any { it.containsMatchIn(url) }) throw HostUnreachableException("replay: connection failed: $url")
            r = byUrl[url] ?: fromToday(url) ?: run { unknownList.add(url); throw IOException("replay: no recording for $url") }
        }
        if (r.error != null) throw HostUnreachableException("replay: ${r.error}")
        return HttpResponse(r.status, r.body, r.headers)
    }

    /**
     * The website asks Open-Meteo's paths for yesterday too, the app only from today on ([websiteUrl]): the website's recording without
     * the hours before the UTC day it is now, as Open-Meteo would answer.
     */
    private fun fromToday(url: String): Recording? {
        val site = websiteUrl(url)
        val r = byUrl[site] ?: (if (anyPoints) byUrl.entries.firstOrNull { withoutPoints(it.key) == withoutPoints(site) }?.value else null) ?: return null
        val text = String(r.body, Charsets.UTF_8)
        val places = if (text.trimStart().startsWith("[")) JSONArray(text) else JSONArray().put(JSONObject(text))
        val from = Math.floorDiv(DataEnvironment.now(), 86400000L) * 86400
        for (i in 0 until places.length()) {
            val hourly = places.getJSONObject(i).getJSONObject("hourly")
            val times = hourly.getJSONArray("time")
            val drop = (0 until times.length()).count { times.getLong(it) < from }
            for (k in hourly.keys().asSequence().toList()) hourly.getJSONArray(k).let { c -> hourly.put(k, JSONArray((drop until c.length()).map { c.get(it) })) }
        }
        return Recording(r.status, r.headers, (if (places.length() == 1) places.getJSONObject(0) else places).toString().toByteArray(Charsets.UTF_8), r.error)
    }

    companion object {
        /** The website's URL for one of the app's: its path requests begin a day earlier. */
        fun websiteUrl(url: String) = url.replace("&past_days=0&", "&past_days=1&")

        /** A place's recordings, from the test resources. */
        fun place(slug: String): Replay = Replay(resource("recorded/$slug"))

        /** A file or folder of the test resources. */
        fun resource(path: String): File =
            File((Replay::class.java.classLoader!!.getResource(path) ?: error("missing test resource $path")).toURI())
    }
}

/** A place of refraction-places.json. */
class RefractionPlace(val slug: String, val name: String, val lat: Double, val lon: Double, val clock: Long, val scenarios: Map<String, J>) {
    companion object {
        val all: List<RefractionPlace> by lazy {
            val a = org.json.JSONArray(Replay.resource("refraction-places.json").readText())
            List(a.length()) {
                val o = a.getJSONObject(it)
                val sc = o.optJSONObject("scenarios")
                RefractionPlace(o.getString("slug"), o.getString("name"), o.getDouble("lat"), o.getDouble("lon"), o.getLong("clock"),
                    if (sc == null) emptyMap() else sc.keys().asSequence().sorted().associateWith { k -> J(sc.getJSONObject(k)) })
            }
        }

        fun byPrefix(prefix: String): RefractionPlace = all.first { it.slug.startsWith(prefix) }
    }

    /** The golden of a scenario (first, second, humid, ...). */
    fun golden(scenario: String): J = Fixtures.json("golden/$slug.$scenario.json")
    fun calendarGolden(): J = Fixtures.json("golden/calendar/$slug.json")
    fun replay(): Replay = Replay.place(slug)
}

/** A transport from a function (rate limits, a horizon still being computed): records what was asked. */
class FakeTransport(private val handler: (String) -> HttpResponse) : HttpTransport {
    private val lock = Any()
    private val urls = ArrayList<String>()
    val asked: List<String> get() = synchronized(lock) { ArrayList(urls) }
    fun count(part: String) = asked.count { it.contains(part) }

    override fun get(url: String, headers: Map<String, String>, connectTimeoutMs: Int, readTimeoutMs: Int): HttpResponse {
        synchronized(lock) { urls.add(url) }
        return handler(url)
    }

    companion object {
        fun response(status: Int, body: String, headers: Map<String, String> = emptyMap()) =
            HttpResponse(status, body.toByteArray(Charsets.UTF_8), headers.mapKeys { it.key.lowercase() })
    }
}
