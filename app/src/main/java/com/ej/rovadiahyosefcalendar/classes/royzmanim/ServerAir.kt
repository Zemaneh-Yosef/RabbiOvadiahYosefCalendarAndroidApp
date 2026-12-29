package com.ej.rovadiahyosefcalendar.classes.royzmanim

import org.json.JSONObject
import java.time.LocalDate
import java.util.concurrent.CompletableFuture

/**
 * The forecast's air for a place, and for its area's visible sunrise, ready made: one request to our own server beside its copy of the
 * weather models, instead of the ground heights, the forecasts and the sea temperatures it is made of (port of the website's
 * server-air.js). [netz]: null when the area's vantage points aren't known there yet (the first to ask).
 */
internal class ServerAir(val place: AtmosphereProvider, val cell: DoubleArray?, val netz: NetzAir?) {
    companion object {
        /**
         * Null when anything is wrong with the answer (none, another version, days missing): the air is then put together here. Not asked for
         * humidity, which our copy of the models has none of. [through]: the last day wanted. Blocking.
         */
        fun request(lat: Double, lon: Double, humidity: Boolean, seaSurface: Boolean, through: LocalDate): ServerAir? {
            if (humidity || !OpenMeteoServer.isUp()) return null
            val url = "${OpenMeteoServer.URL}/v1/air?latitude=${jsFixed(lat, 5)}&longitude=${jsFixed(lon, 5)}${if (seaSurface) "&sea=1" else ""}"
            // whichever is first
            val first = CompletableFuture<ServerAir?>()
            fetch { first.complete(try { read(JSONObject(OpenMeteoServer.ask(url)), through) } catch (e: Exception) { null }) }
            // a server that hangs: its status, given up on much sooner than an answer, says so
            fetch { if (OpenMeteoServer.status() == null) first.complete(null) }
            return first.await()
        }

        private fun read(j: JSONObject, through: LocalDate): ServerAir? {
            if (j.optInt("version") != AIR_VERSION || j.getString("through") < through.toString()) return null
            val place = j.getJSONObject("place")
            val cell = place.optJSONArray("cell")?.takeIf { it.length() == 2 }?.let { doubleArrayOf(it.getDouble(0), it.getDouble(1)) }
            val air = ServerAir(AirTable.provider(AirTable.fromJson(place.getJSONObject("table"))), cell, j.optJSONObject("netz")?.let { NetzAir.fromJson(it) })
            OpenMeteoServer.note(OpenMeteoServerStatus.parse(j.getJSONObject("status")))
            return air
        }
    }
}
