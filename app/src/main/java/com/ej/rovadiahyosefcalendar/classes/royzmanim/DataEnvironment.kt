package com.ej.rovadiahyosefcalendar.classes.royzmanim

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.GZIPInputStream

/** An answer to a GET: the status, the (decoded) body and the response headers (names in lower case). */
class HttpResponse(val status: Int, val body: ByteArray, val headers: Map<String, String>)

/** The host could not be reached at all (the connection was not made), as opposed to a reached host that was slow or failed. */
class HostUnreachableException(message: String?, cause: Throwable? = null) : IOException(message, cause)

/**
 * Blocking HTTP GETs, the one door the network clients go through ([WeatherHttp], the tile downloads), so that tests can
 * answer them offline (see [DataEnvironment]). Any status is returned, not thrown; an [IOException] means no answer
 * ([HostUnreachableException]: the host was not reached).
 */
fun interface HttpTransport {
    @Throws(IOException::class)
    fun get(url: String, headers: Map<String, String>, connectTimeoutMs: Int, readTimeoutMs: Int): HttpResponse
}

/**
 * The real network: a [HttpURLConnection] per request. Gzip bodies are decoded; a non-2xx status returns its error body. After
 * a body is read in full the connection is left to the pool (no disconnect), so the next request to the same host skips the TLS
 * handshake (the tile downloads make hundreds); on any error it is disconnected.
 */
object UrlConnectionTransport : HttpTransport {
    override fun get(url: String, headers: Map<String, String>, connectTimeoutMs: Int, readTimeoutMs: Int): HttpResponse {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = connectTimeoutMs
            c.readTimeout = readTimeoutMs
            for ((k, v) in headers) c.setRequestProperty(k, v)
            try {
                c.connect()
            } catch (e: IOException) {
                throw HostUnreachableException(e.message, e)
            }
            val status = c.responseCode
            val out = HashMap<String, String>()
            for ((k, v) in c.headerFields) if (k != null && !v.isNullOrEmpty()) out[k.lowercase()] = v[0]
            val ok = status in 200..299
            val stream = (if (ok) c.inputStream else c.errorStream) ?: return HttpResponse(status, ByteArray(0), out)
            val input = if ("gzip".equals(c.contentEncoding, true)) GZIPInputStream(stream) else stream
            val body = try {
                input.use { it.readBytes() }
            } catch (e: IOException) {
                if (ok) throw e
                c.disconnect() // an unreadable error body: the status still stands
                ByteArray(0)
            }
            return HttpResponse(status, body, out)
        } catch (e: Exception) {
            c.disconnect()
            throw e
        }
    }
}

/**
 * What the network clients read from the outside world: the transport, the clock and the way they wait. Production uses the
 * defaults; tests swap them (see [withDataEnvironment]) to answer requests offline and to move time without waiting.
 */
object DataEnvironment {
    @Volatile var transport: HttpTransport = UrlConnectionTransport

    /** The device clock and sleep: the one place the data layer reads them (CI checks that nothing else does). */
    private val SYSTEM_CLOCK: () -> Long = { System.currentTimeMillis() } // clock-read-ok
    private val SYSTEM_SLEEP: (Long) -> Unit = { Thread.sleep(it) } // clock-read-ok

    /** The time in epoch milliseconds. */
    @Volatile var now: () -> Long = SYSTEM_CLOCK

    /** Today's date in [zone] by [now]. */
    fun today(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(now()).atZone(zone).toLocalDate()

    /** Waits this many milliseconds (retry back-offs). */
    @Volatile var sleep: (Long) -> Unit = SYSTEM_SLEEP

    /** Back to the real network, clock and sleep. */
    fun reset() {
        transport = UrlConnectionTransport
        now = SYSTEM_CLOCK
        sleep = SYSTEM_SLEEP
    }
}

/** Runs [block] with these in place of the real transport, clock and sleep, then puts back what was there. */
inline fun <T> withDataEnvironment(
    transport: HttpTransport = DataEnvironment.transport,
    noinline now: () -> Long = DataEnvironment.now,
    noinline sleep: (Long) -> Unit = DataEnvironment.sleep,
    block: () -> T,
): T {
    val t = DataEnvironment.transport
    val n = DataEnvironment.now
    val s = DataEnvironment.sleep
    DataEnvironment.transport = transport
    DataEnvironment.now = now
    DataEnvironment.sleep = sleep
    try {
        return block()
    } finally {
        DataEnvironment.transport = t
        DataEnvironment.now = n
        DataEnvironment.sleep = s
    }
}
