package com.ej.rovadiahyosefcalendar.classes.testsupport

import com.ej.rovadiahyosefcalendar.classes.royzmanim.AtmosphereProvider
import com.ej.rovadiahyosefcalendar.classes.royzmanim.AtmosphereSpec
import com.ej.rovadiahyosefcalendar.classes.royzmanim.PathAir
import com.ej.rovadiahyosefcalendar.classes.royzmanim.PathProfile
import com.ej.rovadiahyosefcalendar.classes.royzmanim.ROYSPACalculator
import com.ej.rovadiahyosefcalendar.classes.royzmanim.Refraction
import com.ej.rovadiahyosefcalendar.classes.royzmanim.ServerPathAtmosphere
import com.ej.rovadiahyosefcalendar.classes.royzmanim.SurfaceAir
import com.kosherjava.zmanim.util.GeoLocation
import java.time.LocalDate
import java.time.ZoneId

/** Shared builders mirroring the generator's (the iOS app's TestAir). */
object TestAir {
    val normalsJerusalem = Refraction.MonthlyNormals(
        doubleArrayOf(6.4, 6.6, 8.6, 11.8, 15.0, 17.4, 19.0, 19.2, 18.0, 15.6, 11.8, 8.2),
        doubleArrayOf(9.6, 10.3, 12.9, 16.7, 20.3, 22.5, 23.9, 24.1, 23.0, 20.6, 15.8, 11.4), heightM = 760.0)

    /** The generator's named air, from the specs it wrote into astro-primitives.json (paths) and the fixed ones; null = standard air. */
    fun provider(name: String): AtmosphereProvider? = when (name) {
        "standard" -> null
        "normals" -> Refraction.monthlyClimate(normalsJerusalem)
        else -> { val spec = specs[name] ?: error("no air named $name"); AtmosphereProvider { _, _, _ -> spec } }
    }

    private fun path(name: String): List<PathProfile> {
        val p = Fixtures.json("astro-primitives.json")["paths"].array.first { it["name"].s == name }
        return ServerPathAtmosphere.parseProfiles(p["profiles"].arr)
    }

    val specs: Map<String, AtmosphereSpec> by lazy {
        mapOf(
            "cold" to SurfaceAir(-20.0),
            "hot" to SurfaceAir(40.0, pressureMb = 1000.0),
            "highPressure" to SurfaceAir(10.0, pressureMb = 1040.0, heightM = 0.0),
            "atHeight" to SurfaceAir(15.0, heightM = 800.0),
            "humid" to SurfaceAir(28.0, heightM = 0.0, dewPointC = 24.0),
            "inversion" to PathAir(path("inversion")),
            "warmPath" to PathAir(path("warm"), key = "warm-path"),
        )
    }

    fun geo(p: J, elevation: Double? = null) =
        GeoLocation(p["name"].s, p["lat"].d, p["lon"].d, elevation ?: p["elevation"].d, ZoneId.of(p["tz"].s))

    fun calc(geo: GeoLocation, air: String, settings: J = J(null)): ROYSPACalculator {
        val c = ROYSPACalculator()
        c.configureForLocation(geo)
        c.setAtmosphereProvider(provider(air))
        if (settings["humidity"].b) c.setHumidity(true)
        if (settings["seaSurfaceLayer"].b) c.setSeaSurfaceLayer(true)
        if (settings["realHeights"].bOpt == false) c.setRefractionAtRealHeights(false)
        if (settings["inversionRamp"].bOpt == false) c.setInversionRamp(false)
        if (settings["terrainRays"].bOpt == false) c.setTerrainRayTracing(false)
        settings["terrainImages"].sOpt?.let { c.setTerrainImageSearch(Refraction.ImageSearch.valueOf(it.uppercase())) }
        return c
    }

    fun date(s: String): LocalDate = LocalDate.parse(s)
}
