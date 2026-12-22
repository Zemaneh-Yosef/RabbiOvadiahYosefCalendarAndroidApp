package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.testsupport.assertClose
import com.kosherjava.zmanim.util.GeoLocation
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.pow

/**
 * The lowest surface around a high place (a valley, the sea) as its horizon only where that surface is known to reach the horizon: the
 * website's testFloorHorizon, its numbers (with the default Earth radius, as there).
 */
class FloorHorizonTest {
    private val date = LocalDate.parse("2027-01-21")
    private val levels = (0..3000 step 100).map { h -> ProfileLevel(h.toDouble(), 15 - 0.0065 * h, 1013.25 * (1 - 0.0065 * h / 288.15).pow(5.25588)) }
    private val traced = PathAir(listOf(0.0, 50.0, 100.0, 150.0).map { PathProfile(it, levels = levels) }, key = "floor-test")
    private val airs: Map<String, AtmosphereProvider?> = mapOf(
        "standard" to null,
        "normals" to Refraction.monthlyClimate(Refraction.MonthlyNormals(
            doubleArrayOf(2.0, 3.0, 5.0, 10.0, 13.0, 16.0, 19.0, 20.0, 18.0, 16.0, 10.0, 5.0),
            doubleArrayOf(8.0, 9.0, 11.0, 16.0, 20.0, 22.0, 24.0, 24.0, 23.0, 20.0, 15.0, 10.0))),
        "traced" to AtmosphereProvider { _, _, _ -> traced },
    )

    /** The horizon's apparent altitude and the Sun's threshold toward azimuth 250, with one ridge in every direction. */
    private fun horizon(lat: Double, lon: Double, eye: Double, ground: Double, km: Double, m: Double, floor: Double, air: String): Pair<Double, Double> {
        val geo = GeoLocation("t", lat, lon, eye, ZoneOffset.UTC)
        val calc = ROYSPACalculator().apply { setAtmosphereProvider(airs[air]) }
        val profile = HorizonProfile((0..40).map { DemHorizonPoint(240 + it * 0.5, km, m, floorM = floor) })
        val t = calc.getHorizonThresholds(date, geo, profile, SolarEvent.SUNSET, eye, ground, 1000.0)
        val i = t.azimuthDeg.indices.minByOrNull { kotlin.math.abs(t.azimuthDeg[it] - 250) }!!
        return t.apparentDeg[i] to t.thresholdDeg[i]
    }

    @Test
    fun aValleyBehindANearRidgeIsNotTheHorizon() {
        for (air in airs.keys) {
            val valley = horizon(31.8328, 35.1801, 903.4, 881.7, 5.022, 844.6, 693.8, air).first
            val bare = horizon(31.8328, 35.1801, 903.4, 881.7, 5.022, 844.6, 0.0, air).first
            val plain = horizon(31.8328, 35.1801, 903.4, 881.7, 60.0, 693.8, 693.8, air).first
            assertClose(valley, bare, 1e-6, "deg", "$air: the valley's floor isn't seen past the ridge")
            assertTrue("$air: $valley, a plain's $plain", valley < plain - 0.2)
            if (air == "standard") { assertClose(valley, -0.6897, 1e-3, "deg", "ridge"); assertClose(plain, -0.4260, 1e-3, "deg", "plain") }
        }
    }

    @Test
    fun aLakeIsTheHorizonBeforeItsFarShore() {
        for (air in airs.keys) {
            val shore = horizon(41.88, -87.615, 500.0, 175.6, 90.0, 200.0, 176.0, air).first
            val lake = horizon(41.88, -87.615, 500.0, 175.6, 90.0, 176.0, 176.0, air).first
            assertClose(shore, lake, 1e-3, "deg", "$air lake")
            if (air == "standard") assertClose(shore, -0.5279, 1e-3, "deg", "lake")
        }
    }

    @Test
    fun aHillUnderTheSeaHorizonChangesNothing() {
        for ((air, want) in mapOf("standard" to -2.0514, "normals" to -1.9934, "traced" to -2.0151)) {
            val hill = horizon(34.2263, -118.0656, 1739.0, 1732.0, 67.0, 400.0, 0.0, air)
            val sea = horizon(34.2263, -118.0656, 1739.0, 1732.0, 160.0, 0.0, 0.0, air)
            assertTrue("$air threshold", hill.second.isFinite())
            assertClose(hill.first, sea.first, 1e-6, "deg", "$air horizon")
            assertClose(hill.second, sea.second, 1e-6, "deg", "$air threshold")
            assertTrue("$air: website $want, got ${hill.first} / ${hill.second}", listOf(hill.first, hill.second).any { kotlin.math.abs(it - want) < 1e-3 })
        }
    }
}
