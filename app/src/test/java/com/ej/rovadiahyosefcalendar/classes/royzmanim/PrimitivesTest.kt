package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.testsupport.Fixtures
import com.ej.rovadiahyosefcalendar.classes.testsupport.assertClose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The refraction physics against the iOS app's fixtures (the website's numbers): the 1D atmosphere, its ray tracer, Sweer's horizon, path media, terrain elevation. */
class PrimitivesTest {
    private val fx = Fixtures.json("astro-primitives.json")

    @Test
    fun atmosphere1D() {
        val heights = fx["heights"].doubles
        for (c in fx["atmCases"].array) {
            val a = c["args"]
            val atm = Refraction.createAtmosphere(a[0].d, a[1].d, a[2].d, a[3].d, a[4].dOpt ?: Double.NaN)
            val what = "${a.array.map { it.d }}"
            assertClose(atm.T0, c["T0"].d, 1e-9, "atmosphere T/P", what)
            assertClose(atm.P0, c["P0"].d, 1e-9, "atmosphere T/P", what)
            for ((k, h) in heights.withIndex()) {
                assertClose(atm.nm1(h) * 1e6, c["nm1"][k].d * 1e6, 1e-9, "refractivity N (1e-6)", "$what h=$h")
                assertClose(atm.dndh(h) * 1e9, c["dndh"][k].d * 1e9, 1e-9, "dN/dh (1e-9/m)", "$what h=$h")
            }
            val r = c["R"].d
            val rays = listOf(0.0 to 0.0, 0.0 to 0.5, 0.0 to 5.0, 0.0 to 45.0, 754.0 to -0.5, 754.0 to 0.0, 10.0 to -0.05)
            for ((k, p) in rays.withIndex()) {
                assertClose(Refraction.rayRefraction(atm, p.first, p.second, r), c["refraction"][k].d, 1e-9, "1D refraction deg", "$what ${p.first} ${p.second}")
            }
            assertClose(Refraction.rayRefraction(atm, -380.0, -0.2, r, 600, -420.0), c["refractionFloor"].d, 1e-9, "1D refraction deg", "$what basin")
            for ((k, ho) in listOf(0.0, 2.0, 100.0, 754.0, 3000.0).withIndex()) {
                assertClose(Refraction.seaHorizonAltitude(atm, ho, r), c["seaHorizon"][k].d, 1e-9, "sea horizon deg", "$what $ho")
            }
            val m = Refraction.mediumOf(atm)
            val terrain = listOf(Triple(754.0, 900.0, 15000.0), Triple(10.0, 0.0, 11000.0), Triple(754.0, 1100.0, 60000.0))
            for ((k, t) in terrain.withIndex()) {
                assertClose(Refraction.terrainElevation(m, t.first, t.second, t.third, r), c["terrain"][k].d, 1e-9, "terrain elevation deg", "$what ${t.first} ${t.second} ${t.third}")
            }
        }
    }

    @Test
    fun sweerRadiusAndAir() {
        for (c in fx["sweer"].array) {
            val s = Refraction.sweerHorizon(c["h"].d, c["g"].d, 6371000.0)
            assertClose(s[0], c["dipDeg"].d, 1e-10, "sweer", "dip ${c["h"].d}")
            assertClose(s[1], c["refractionRatio"].d, 1e-10, "sweer", "ratio ${c["h"].d}")
        }
        for (c in fx["radius"].array) {
            val lat = c["lat"].d
            assertClose(Refraction.earthRadiusAtLatitude(lat), c["r90"].d, 1e-9, "earth radius km", "$lat")
            assertClose(Refraction.earthRadiusAtLatitude(lat, 30.0), c["r30"].d, 1e-9, "earth radius km", "$lat 30")
            assertClose(Refraction.earthRadiusAtLatitude(lat, 0.0), c["r0"].d, 1e-9, "earth radius km", "$lat 0")
        }
        for (c in fx["pressure"].array) assertClose(Refraction.standardPressure(c["h"].d), c["p"].d, 1e-9, "air", "p ${c["h"].d}")
        for (c in fx["vapour"].array) {
            assertClose(Refraction.vapourPressureMb(c["t"].d, c["d"].dOpt, c["rh"].dOpt), c["e"].d, 1e-12, "air", "e ${c["t"].d}")
        }
        for (c in fx["gravity"].array) assertClose(Refraction.gravityAtLatitude(c["lat"].d), c["g"].d, 1e-12, "air", "g")
        val g = fx["geometric"].doubles
        assertClose(Refraction.geometricElevation(754.0, 900.0, 15000.0, 6371000.0), g[0], 1e-12, "terrain elevation deg", "geometric")
        assertClose(Refraction.geometricElevation(0.0, 0.0, 11000.0, 6378000.0), g[1], 1e-12, "terrain elevation deg", "geometric")
        assertClose(Refraction.geometricElevation(-400.0, 1000.0, 25000.0, 6372000.0), g[2], 1e-12, "terrain elevation deg", "geometric")
    }

    @Test
    fun pathMedia() {
        for (c in fx["paths"].array) {
            val name = c["name"].s
            val o = c["options"]
            val profiles = ServerPathAtmosphere.parseProfiles(c["profiles"].arr)
            val m = Refraction.createPathAtmosphere(profiles, null, o["surfaceLayer"].bOpt ?: true, o["humidity"].b, o["latitudeDeg"].dOpt ?: Double.NaN)
            val r = c["R"].d
            for ((k, z) in listOf(0.0, 0.3, 1.0, 2.0, 10.0, 60.0, 400.0, 2999.0, 3001.0, 20000.0).withIndex()) {
                assertClose(m.nm1(z) * 1e6, c["nm1"][k].d * 1e6, 1e-9, "refractivity N (1e-6)", "$name z=$z")
                assertClose(m.dndh(z) * 1e9, c["dndh"][k].d * 1e9, 1e-8, "dN/dh (1e-9/m)", "$name z=$z")
            }
            for ((k, p) in listOf(2.0 to 0.2, 2.0 to 1.0, 2.0 to 10.0, 100.0 to -0.2, 400.0 to 0.0, 2.0 to -0.01, 800.0 to -0.6).withIndex()) {
                assertClose(m.refraction(p.first, p.second, r, 0.0), c["refraction"][k].d, 1e-8, "path refraction deg", "$name ${p.first} ${p.second}")
            }
            for ((k, ho) in listOf(2.0, 10.0, 100.0, 800.0).withIndex()) {
                assertClose(m.seaHorizon(ho, r, 0.0), c["seaHorizon"][k].d, 1e-8, "path sea horizon deg", "$name $ho")
            }
            val heightAt = listOf(Triple(2.0, 0.1, 20000.0), Triple(100.0, -0.05, 40000.0), Triple(800.0, -0.4, 60000.0), Triple(2.0, 0.5, 3000.0))
            for ((k, t) in heightAt.withIndex()) {
                val expected = if (c["heightAt"][k].isNull) Double.NEGATIVE_INFINITY else c["heightAt"][k].d
                val got = m.heightAt(t.first, t.second, r, t.third, 0.0)!!
                if (expected == Double.NEGATIVE_INFINITY) assertEquals("$name heightAt $k", Double.NEGATIVE_INFINITY, got, 0.0)
                else assertClose(got, expected, 1e-6, "path ray height m", "$name ${t.first} ${t.second} ${t.third}")
            }
            val terrain = listOf(Triple(2.0, 300.0, 40000.0), Triple(100.0, 10.0, 15000.0), Triple(800.0, 1200.0, 90000.0), Triple(2.0, 0.0, 30000.0))
            for ((k, t) in terrain.withIndex()) {
                assertClose(Refraction.terrainElevation(m, t.first, t.second, t.third, r), c["terrain"][k].d, 1e-8, "terrain elevation deg", "$name ${t.first} ${t.second} ${t.third}")
            }
            for ((k, t) in listOf(Triple(2.0, 300.0, 40000.0), Triple(2.0, 0.0, 30000.0)).withIndex()) {
                assertClose(Refraction.terrainElevation(m, t.first, t.second, t.third, r, 0.0, Refraction.ImageSearch.SCAN), c["terrainScan"][k].d, 1e-8, "terrain elevation deg", "$name scan")
                assertClose(Refraction.terrainElevation(m, t.first, t.second, t.third, r, 0.0, Refraction.ImageSearch.AUTO), c["terrainAuto"][k].d, 1e-8, "terrain elevation deg", "$name auto")
            }
            assertClose(m.maxCurvature(0.0, 400.0)!! * 1e9, c["maxCurvature"].d * 1e9, 1e-6, "dN/dh (1e-9/m)", "$name maxCurvature")
            for ((k, p) in listOf(2.0 to 0.0, 2.0 to 0.1, 100.0 to -0.1).withIndex()) {
                val e = c["trapLimit"][k]
                val got = m.trapLimit(p.first, p.second, r)
                if (e.isNull) assertNull("$name trapLimit $k", got) else assertClose(got, e.d, 1e-9, "path refraction deg", "$name trap $k")
            }
        }
    }
}
