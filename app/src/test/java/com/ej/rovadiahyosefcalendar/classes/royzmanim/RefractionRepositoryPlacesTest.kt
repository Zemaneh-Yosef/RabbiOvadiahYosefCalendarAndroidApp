package com.ej.rovadiahyosefcalendar.classes.royzmanim

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Locale

/** Which stored place serves a new GPS fix: each kind of data by its own source's cell, never a shared distance. */
class RefractionRepositoryPlacesTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var dir: File

    @Before
    fun reset() {
        dir = tmp.newFolder("refraction-v2")
        RefractionRepository.useStorageForTests(dir)
    }

    /** The storage is global: left here, the next test found this one's Jerusalem (a horizon still being packed outlives the folder). */
    @After
    fun leaveNothing() = RefractionRepository.useStorageForTests(null)

    private fun name(lat: Double, lon: Double, kind: String) = String.format(Locale.ROOT, "%.5f_%.5f.%s.json", lat, lon, kind)
    private fun write(lat: Double, lon: Double, kind: String, j: JSONObject) = File(dir, name(lat, lon, kind)).writeText(j.toString())

    private fun storeForecast(lat: Double, lon: Double, cellLat: Double, cellLon: Double) {
        write(lat, lon, "forecast5", JSONObject().put("fetchedAt", System.currentTimeMillis()).put("table", JSONObject()))
        write(lat, lon, "cells", JSONObject().put("forecast", JSONArray().put(cellLat).put(cellLon)))
    }

    @Test
    fun forecastServesNearItsPlaceOnly() {
        // its cell's centre is 2 km away: that says nothing of where its path is from
        storeForecast(31.7780, 35.2354, 31.7650, 35.2500)
        val stored = RefractionRepository.cached(31.7780, 35.2354)
        assertNotNull(stored)
        assertEquals(stored!!.forecastFetchedAt, RefractionRepository.cached(31.7800, 35.2354)?.forecastFetchedAt) // 222 m
        assertNull(RefractionRepository.cached(31.7805, 35.2354)) // 278 m
        assertNull(RefractionRepository.cached(31.7650, 35.2500)) // the cell's centre
    }

    /** Air worked out another way, by an older version of the app: not read, and removed. */
    @Test
    fun forecastOfAnotherVersionIsRemoved() {
        write(31.7780, 35.2354, "forecast", JSONObject().put("fetchedAt", System.currentTimeMillis()).put("table", JSONObject()))
        assertNull(RefractionRepository.cached(31.7780, 35.2354))
        assertEquals(false, File(dir, name(31.7780, 35.2354, "forecast")).exists())
    }

    @Test
    fun forecastWhoseSourceReportedNoCellServesItsOwnPlaceOnly() {
        write(31.7780, 35.2354, "forecast5", JSONObject().put("fetchedAt", System.currentTimeMillis()).put("table", JSONObject()))
        assertNotNull(RefractionRepository.cached(31.7780, 35.2354))
        assertNull(RefractionRepository.cached(31.77815, 35.2354)) // 17 m
    }

    @Test
    fun horizonServesItsWholeAreaAndTheSmallestAreaWins() {
        val horizon = JSONObject(javaClass.classLoader!!.getResource("horizon-jerusalem.json")!!.readText())
        fun area(name: String, s: Double, w: Double, n: Double, e: Double) =
            JSONObject(horizon.toString()).put("area", JSONObject().put("name", name).put("bbox", JSONArray(listOf(s, w, n, e))))
        fun store(lat: Double, lon: Double, h: JSONObject) {
            write(lat, lon, "static", JSONObject().put("horizon", h))
            write(lat, lon, "cells", JSONObject().put("horizon", JSONObject().put("hasHorizon", true).put("bbox", h.getJSONObject("area").getJSONArray("bbox"))))
        }
        store(31.7780, 35.2350, area("City", 31.70, 35.15, 31.85, 35.30))
        store(31.7700, 35.2200, area("Neighbourhood", 31.765, 35.215, 31.775, 35.225))
        assertEquals("City", RefractionRepository.cached(31.8200, 35.1800)?.horizonAreaName) // 5 km away, same city
        assertEquals("Neighbourhood", RefractionRepository.cached(31.7710, 35.2210)?.horizonAreaName) // inside both boxes
        assertNull(RefractionRepository.cached(31.9000, 35.2350)) // outside the city
    }

    @Test
    fun horizonFollowsTheAreasOutlineNotItsBox() {
        val horizon = JSONObject(javaClass.classLoader!!.getResource("horizon-jerusalem.json")!!.readText())
        fun store(lat: Double, lon: Double, name: String, bbox: List<Double>, ring: List<Double>?) {
            val area = JSONObject().put("name", name).put("bbox", JSONArray(bbox))
            if (ring != null) area.put("polygons", JSONArray().put(JSONArray().put(JSONArray(ring))))
            write(lat, lon, "static", JSONObject().put("horizon", JSONObject(horizon.toString()).put("area", area)))
            // what load() records of a horizon the server sent with outline=1
            val cells = JSONObject().put("hasHorizon", true).put("bbox", area.getJSONArray("bbox"))
            area.optJSONArray("polygons")?.let { cells.put("polygons", it) }
            write(lat, lon, "cells", JSONObject().put("horizon", cells))
        }
        store(31.7780, 35.2350, "City", listOf(31.70, 35.15, 31.85, 35.30), null)
        // an L: the whole west half of its box, and only the south half of the east
        store(31.7670, 35.2170, "Neighbourhood", listOf(31.765, 35.215, 31.775, 35.225),
            listOf(35.215, 31.765, 35.225, 31.765, 35.225, 31.770, 35.220, 31.770, 35.220, 31.775, 35.215, 31.775))
        assertEquals("Neighbourhood", RefractionRepository.cached(31.7670, 35.2230)?.horizonAreaName) // in the L's foot
        assertEquals("City", RefractionRepository.cached(31.7730, 35.2230)?.horizonAreaName) // in the box, outside the outline
    }

    /** The stored place that serves a location with one kind of data. */
    private fun servedBy(kind: String, lat: Double, lon: Double): String {
        val places = RefractionRepository::class.java.getDeclaredMethod("places", Double::class.java, Double::class.java).apply { isAccessible = true }
        val spot = places.invoke(RefractionRepository, lat, lon)!!.let { it.javaClass.getDeclaredMethod("get$kind").invoke(it)!! }
        return spot.javaClass.getDeclaredMethod("getId").invoke(spot) as String
    }

    /** CAMS's values change at 31.8 and 32.2 N, and at 35.0 and 35.4 E (measured), whatever centre Open-Meteo reports. */
    @Test
    fun hazeServesItsWholeCellAndNoneOfTheNext() {
        write(31.8100, 35.0100, "haze", JSONObject())
        write(31.8100, 35.0100, "cells", JSONObject().put("haze", JSONArray().put(31.8).put(35.0)))
        for ((lat, lon) in listOf(32.1990 to 35.3990, 31.8010 to 35.0010)) assertEquals("$lat,$lon", "31.81000,35.01000", servedBy("Haze", lat, lon))
        for ((lat, lon) in listOf(31.7990 to 35.0100, 32.2010 to 35.0100, 31.8100 to 34.9990, 31.8100 to 35.4010))
            assertEquals(String.format(Locale.ROOT, "%.5f,%.5f", lat, lon), servedBy("Haze", lat, lon))
    }

    /** Brooklyn's cell of ECMWF's grid, whose centre Open-Meteo reports as 40.597538, -73.96039. */
    @Test
    fun averagesServeTheirWholeCellAndNoneOfTheNext() {
        fun store(centre: JSONArray) {
            write(40.6000, -73.9600, "normals", JSONObject())
            write(40.6000, -73.9600, "cells", JSONObject().put("normals", centre))
            RefractionRepository.useStorageForTests(dir)
        }
        store(JSONArray().put(40.597538).put(-73.96039))
        for ((lat, lon) in listOf(40.6320 to -73.9600, 40.5630 to -73.9600, 40.6000 to -73.8970, 40.6000 to -74.0235))
            assertEquals("$lat,$lon", "40.60000,-73.96000", servedBy("Normals", lat, lon))
        for ((lat, lon) in listOf(40.6330 to -73.9600, 40.5620 to -73.9600, 40.6000 to -73.8960, 40.6000 to -74.0245))
            assertEquals(String.format(Locale.ROOT, "%.5f,%.5f", lat, lon), servedBy("Normals", lat, lon))
        // a centre that is none of the grid's: from another, whose cells aren't known
        store(JSONArray().put(40.6).put(-74.0))
        assertEquals("40.60000,-73.96000", servedBy("Normals", 40.6000, -73.9600))
        assertEquals("40.60100,-73.96000", servedBy("Normals", 40.6010, -73.9600))
    }

    @Test
    fun lightPollutionServesItsMapPixelOnly() {
        // the server's atlas rows run south from 85.0541669 N in 30" steps: 31.7780 and 31.7790 are row 6393, 31.7840 is row 6392
        write(31.7780, 35.2354, "sky", JSONObject().put("blpCdM2", 0.0012))
        assertEquals("31.77800,35.23540", servedBy("Sky", 31.7790, 35.2360))
        assertEquals("31.78400,35.23540", servedBy("Sky", 31.7840, 35.2354))
    }
}
