package com.ej.rovadiahyosefcalendar.classes.netz

import com.ej.rovadiahyosefcalendar.classes.royzmanim.HttpResponse
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HttpTransport
import java.util.Collections

/** An [HttpTransport] that answers by URL and records what was asked (the iOS tests' FakeTransport). Never touches the network. */
class FakeTransport(private val answer: (String) -> HttpResponse) : HttpTransport {
    private val log = Collections.synchronizedList(ArrayList<String>())

    /** The URLs asked, in order. */
    val asked: List<String> get() = synchronized(log) { ArrayList(log) }

    override fun get(url: String, headers: Map<String, String>, connectTimeoutMs: Int, readTimeoutMs: Int): HttpResponse {
        log.add(url)
        return answer(url)
    }

    /** How many of the URLs asked contain [part]. */
    fun count(part: String): Int = asked.count { it.contains(part) }

    companion object {
        fun response(status: Int, body: ByteArray) = HttpResponse(status, body, emptyMap())
        fun response(status: Int, body: String) = response(status, body.toByteArray())
    }
}
