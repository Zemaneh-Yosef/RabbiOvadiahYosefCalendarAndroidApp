package com.ej.rovadiahyosefcalendar.classes.netz

import com.ej.rovadiahyosefcalendar.classes.royzmanim.PathAir
import com.ej.rovadiahyosefcalendar.classes.royzmanim.PathProfile
import com.ej.rovadiahyosefcalendar.classes.royzmanim.ProfileLevel
import com.ej.rovadiahyosefcalendar.classes.royzmanim.SurfaceAir
import com.ej.rovadiahyosefcalendar.classes.royzmanim.withDataEnvironment
import com.ej.rovadiahyosefcalendar.classes.testsupport.FakeTransport
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyAirTest {
    private fun r(c: Int) = (c shr 16) and 0xff
    private fun g(c: Int) = (c shr 8) and 0xff
    private fun b(c: Int) = c and 0xff
    /** max - min channel: how coloured */
    private fun chroma(c: Int) = maxOf(r(c), g(c), b(c)) - minOf(r(c), g(c), b(c))
    private fun luma(c: Int) = 0.299 * r(c) + 0.587 * g(c) + 0.114 * b(c)

    private val depressions = doubleArrayOf(-6.0, -2.0, 0.0, 1.5, 3.0, 6.0, 9.0, 12.0, 15.0, 18.0)

    @Test
    fun typicalAirIsTheOldHaze() {
        val t = SkyAir.TYPICAL
        assertEquals(45_000.0, t.hazeScaleM, 1e-9)
        assertEquals(0.75, t.hazeMax, 1e-12)
        assertEquals(0xffc4ccd6.toInt(), t.hazeColour)
        assertEquals(0.0, SkyAir(SkyAir.AOD_TYPICAL, 20.0).haziness, 1e-12)
    }

    @Test
    fun visibilityFollowsTheHaze() {
        assertEquals(35.0, SkyAir.TYPICAL.visibilityKm, 1.0)
        val clean = SkyAir(0.03, 30.0)
        val hazy = SkyAir(0.8, 30.0)
        assertTrue(clean.visibilityKm > 100)
        assertTrue(hazy.visibilityKm < 8)
        assertTrue(clean.hazeScaleM > 100_000 && hazy.hazeScaleM < 15_000)
        assertTrue(clean.hazeMax < 0.75 && hazy.hazeMax > 0.75)
        assertEquals(-1.0, SkyAir(0.01).haziness, 0.0)
        assertEquals(1.0, SkyAir(5.0).haziness, 0.0)
        // clean air's haze is bluer; dry haze browner than damp haze, which is whiter
        val c = clean.hazeColour
        assertTrue(b(c) - r(c) > 0xd6 - 0xc4)
        val dry = SkyAir(0.8, 20.0).hazeColour
        val wet = SkyAir(0.8, 95.0).hazeColour
        assertTrue(r(dry) > b(dry))
        assertTrue(chroma(wet) < chroma(dry))
    }

    @Test
    fun humidityFromTheWeather() {
        assertEquals(55.0, SkyAir.humidityOf(SurfaceAir(10.0, relativeHumidity = 55.0))!!, 0.0)
        // 20 C with a 10 C dew point is ~53%
        assertEquals(52.6, SkyAir.humidityOf(SurfaceAir(20.0, dewPointC = 10.0))!!, 0.5)
        assertNull(SkyAir.humidityOf(SurfaceAir(20.0)))
        val path = PathAir(listOf(PathProfile(0.0, levels = listOf(ProfileLevel(900.0, 5.0, 900.0, rh = 40.0), ProfileLevel(30.0, 12.0, 1010.0, rh = 80.0)))))
        assertEquals(80.0, SkyAir.humidityOf(path)!!, 0.0)
        val air = SkyAir.of(0.1234, SurfaceAir(20.0, dewPointC = 10.0))
        assertEquals(55.0, air.relativeHumidity!!, 0.0)
        assertEquals(0.1234, air.aod!!, 0.004)
        assertEquals(20.0, air.temperatureC!!, 0.0)
        assertEquals(12.0, SkyAir.temperatureOf(path)!!, 0.0)
        // rounding keeps nearby values equal (the panorama is keyed by them)
        assertEquals(SkyAir.of(0.1234, null), SkyAir.of(0.1236, null))
    }

    @Test
    fun ozoneByPlaceAndSeason() {
        // ~235 DU at the equator; at mid-latitudes most in spring (Jerusalem: ~320 in April, ~285 in December)
        assertEquals(235.0, SkyAir.ozoneClimatologyDu(0.0, 35.0, 100), 1.0)
        val april = SkyAir.ozoneClimatologyDu(31.8, 35.2, 100)
        val december = SkyAir.ozoneClimatologyDu(31.8, 35.2, 340)
        assertTrue(april in 300.0..340.0 && december in 270.0..300.0 && april > december)
        // the southern spring is in September-October
        assertTrue(SkyAir.ozoneClimatologyDu(-35.0, 150.0, 280) > SkyAir.ozoneClimatologyDu(-35.0, 150.0, 100))
    }

    @Test
    fun whatTheHazeIs() {
        // coarse dust: a small Angstrom exponent, blue absorbed more than red; fine smoke / city haze: a large one
        val dust = SkyAir.of(0.4, null, SkyAirClient.Haze(null, 0.2, 0.8, 0.0))
        val fine = SkyAir.of(0.4, null, SkyAirClient.Haze(null, 0.9, 0.0, 0.0))
        assertTrue(dust.angstrom < 0.7 && fine.angstrom > 1.7)
        assertTrue(dust.albedoBlue < dust.albedoRed && dust.asymmetry > fine.asymmetry)
        // unknown make-up: the typical haze as before
        assertEquals(SkyAir.TYPICAL_ANGSTROM, SkyAir.TYPICAL.angstrom, 0.0)
        assertEquals(SkyAir.TYPICAL_HAZE_HEIGHT_M, SkyAir.TYPICAL.hazeScaleHeightM, 0.0)
        // the same haze in a shallower layer is denser near the ground: worse visibility
        val shallow = SkyAir.of(0.2, null, SkyAirClient.Haze(800.0, null, null, null))
        val deep = SkyAir.of(0.2, null, SkyAirClient.Haze(3000.0, null, null, null))
        assertTrue(shallow.visibilityKm < deep.visibilityKm)
    }

    @Test
    fun theHazeStillFillsLastAfternoonsLayer() {
        // hourly from midnight: the boundary layer 2 km in the afternoon, 150 m at dawn (06:00); the haze's depth is the 2 km
        val blh = DoubleArray(31) { h -> when (h) { in 12..16 -> 2000.0; 30 -> 150.0; in 0..8 -> 200.0; else -> 600.0 } }
        val pm10 = DoubleArray(31) { 20.0 }
        val h = SkyAirClient.hazeOf(0, 3600, blh, DoubleArray(31) { 10.0 }, DoubleArray(31) { 2.0 }, pm10,
            DoubleArray(31) { 8.0 }, 30 * 3600L)!!
        assertEquals(2000.0, h.depthM!!, 0.0)
        assertEquals(0.5, h.dustShare!!, 1e-9)
        assertEquals(0.1, h.seaSaltShare!!, 1e-9)
        assertEquals(0.4, h.fineShare!!, 1e-9)
        // nothing known: null
        assertTrue(SkyAirClient.hazeOf(0, 3600, null, null, null, null, null, 0) == null)
    }

    /** Open-Meteo's answers become the haze, asked once per place for a few hours. */
    @Test
    fun clientReadsOpenMeteoAndKeepsIt() {
        val t0 = 1_797_000_000L
        val times = JSONArray((0 until 72).map { t0 + it * 3600L })
        fun series(v: Any) = JSONArray((0 until 72).map { v })
        val transport = FakeTransport { url ->
            val hourly = JSONObject().put("time", times)
            if ("boundary_layer_height" in url) hourly.put("boundary_layer_height", series(1234.0))
            else hourly.put("dust", series(5.0)).put("sea_salt_aerosol", series(JSONObject.NULL)).put("pm10", series(10.0)).put("pm2_5", series(4.0))
            FakeTransport.response(200, JSONObject().put("hourly", hourly).toString())
        }
        withDataEnvironment(transport = transport, now = { t0 * 1000 }) {
            val at = java.time.Instant.ofEpochSecond(t0 + 30 * 3600)
            val h = SkyAirClient.at(12.345, 67.891, at)!!
            assertEquals(1234.0, h.depthM!!, 0.0)
            assertEquals(0.4, h.fineShare!!, 1e-12)
            assertEquals(0.5, h.dustShare!!, 1e-12)
            assertNull(h.seaSaltShare)
            assertEquals(2, transport.count("latitude=12.30&longitude=67.90"))
            SkyAirClient.at(12.32, 67.88, at)
            assertEquals(1, transport.count("/v1/forecast"))
        }
    }
}
