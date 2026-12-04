package com.ej.rovadiahyosefcalendar.classes

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder

/**
 * A place shared into the app (ACTION_SEND text/plain): Google Maps shares "Name\nhttps://maps.app.goo.gl/…", Apple Maps a
 * maps.apple.com link, and other apps a name or an address. Passing all of that to the Geocoder often finds nothing, so:
 * coordinates are read from the links (following a short link to the full one), and otherwise only the words that aren't
 * links (or the place name inside a link) are looked up.
 */
object SharedPlace {

    /** What was found: coordinates when a link (or the text) had them, the place's name when known, and what to look up. */
    class Found(val latitude: Double?, val longitude: Double?, val name: String?, val query: String) {
        val hasCoordinates get() = latitude != null && longitude != null
    }

    /** Parses the shared text, following short links over the network: call it off the main thread. */
    @JvmStatic
    fun find(text: String): Found {
        val parsed = parse(text)
        if (parsed.hasCoordinates) return parsed
        for (link in links(text).filter(::isShortLink)) {
            val full = resolve(link) ?: continue
            coordinates(full)?.let { (lat, lon) -> return Found(lat, lon, parsed.name ?: nameIn(full), parsed.query) }
            nameIn(full)?.let { name -> if (parsed.query.isEmpty()) return Found(null, null, name, name) }
        }
        return parsed
    }

    /** The shared text without any network access. */
    @JvmStatic
    fun parse(text: String): Found {
        val links = links(text)
        val words = text.replace(LINK, " ").trim().replace(Regex("\\s+"), " ")
        val nameFromLink = links.firstNotNullOfOrNull(::nameIn)
        for (link in links) {
            coordinates(link)?.let { (lat, lon) -> return Found(lat, lon, words.ifEmpty { nameFromLink }, words.ifEmpty { nameFromLink ?: "" }) }
        }
        coordinatesIn(words)?.let { (lat, lon) -> return Found(lat, lon, null, words) }
        val query = words.ifEmpty { nameFromLink ?: "" }
        return Found(null, null, query.ifEmpty { null }, query)
    }

    private val LINK = Regex("https?://[^\\s\"<>]+")

    @JvmStatic
    fun links(text: String): List<String> = LINK.findAll(text).map { it.value }.toList()

    /** "lat,lon" in a maps link: Google's place pin (!3d…!4d…), query (q, query, ll, …) or map centre (@lat,lon). */
    @JvmStatic
    fun coordinates(link: String): Pair<Double, Double>? {
        Regex("!3d(-?\\d+(?:\\.\\d+)?)!4d(-?\\d+(?:\\.\\d+)?)").find(link)?.let { m ->
            valid(m.groupValues[1].toDouble(), m.groupValues[2].toDouble())?.let { return it }
        }
        val params = query(link)
        for (key in listOf("ll", "coordinate", "sll", "q", "query", "center", "daddr", "destination")) {
            params[key]?.let { v -> coordinatesIn(v)?.let { return it } }
        }
        val at = link.indexOf('@')
        if (at >= 0) coordinatesIn(link.substring(at + 1))?.let { return it }
        return null
    }

    /** "lat, lon" at the start of a text. */
    @JvmStatic
    fun coordinatesIn(text: String): Pair<Double, Double>? {
        val m = Regex("^\\s*(-?\\d{1,2}(?:\\.\\d+)?)\\s*,\\s*(-?\\d{1,3}(?:\\.\\d+)?)").find(text) ?: return null
        return valid(m.groupValues[1].toDouble(), m.groupValues[2].toDouble())
    }

    private fun valid(lat: Double, lon: Double) = if (lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null

    /** A place name or address in a link: Apple's address / q / name, or Google's /maps/place/<name>/. */
    @JvmStatic
    fun nameIn(link: String): String? {
        val params = query(link)
        for (key in listOf("address", "q", "query", "name")) {
            val v = params[key]
            if (!v.isNullOrBlank() && coordinatesIn(v) == null) return v
        }
        Regex("/maps/place/([^/@?]+)").find(link)?.let { m ->
            return decode(m.groupValues[1]).takeIf { it.isNotBlank() && coordinatesIn(it) == null }
        }
        return null
    }

    @JvmStatic
    fun isShortLink(link: String): Boolean {
        val host = try { URI(link).host?.lowercase() } catch (e: Exception) { null } ?: return false
        return host == "maps.app.goo.gl" || host == "goo.gl" || host == "maps.apple" || host == "g.co"
    }

    /** Where a short link leads, following its redirects (at most 5); null when it can't be reached. */
    private fun resolve(link: String): String? {
        var current = link
        repeat(5) {
            val connection = try { URL(current).openConnection() as HttpURLConnection } catch (e: Exception) { return null }
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.requestMethod = "GET"
                val code = connection.responseCode
                val location = connection.getHeaderField("Location")
                if (code !in 300..399 || location == null) return current
                current = URL(URL(current), location).toString()
                if (coordinates(current) != null) return current
            } catch (e: Exception) {
                return if (current == link) null else current
            } finally {
                connection.disconnect()
            }
        }
        return current
    }

    /** A link's query parameters, decoded. */
    private fun query(link: String): Map<String, String> {
        val q = try { URI(link).rawQuery } catch (e: Exception) { link.substringAfter('?', "") } ?: return emptyMap()
        return q.split('&').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else decode(part.substring(0, i)) to decode(part.substring(i + 1))
        }.toMap()
    }

    private fun decode(s: String) = try { URLDecoder.decode(s, "UTF-8") } catch (e: Exception) { s }
}
