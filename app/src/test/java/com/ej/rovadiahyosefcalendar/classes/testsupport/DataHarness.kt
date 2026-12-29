package com.ej.rovadiahyosefcalendar.classes.testsupport

import com.ej.rovadiahyosefcalendar.classes.ElevationSetting
import com.ej.rovadiahyosefcalendar.classes.royzmanim.DataEnvironment
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HttpTransport
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionSupport
import com.ej.rovadiahyosefcalendar.classes.royzmanim.WeatherHttp
import org.junit.rules.ExternalResource
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * What the tests of the data layer share: a moving clock, a temporary storage folder for [RefractionRepository], the offline
 * [DataEnvironment] (no sleeping) and the guarantee that everything is put back afterwards (the state is global, as in the app).
 * Use as `@get:Rule val data = DataHarness()`.
 */
class DataHarness : ExternalResource() {
    private val tmp = TemporaryFolder()
    val clock = AtomicLong(0)
    lateinit var dir: File
        private set

    override fun before() {
        tmp.create()
        dir = tmp.newFolder("refraction-v2")
        RefractionRepository.useStorageForTests(dir)
        DataEnvironment.sleep = { }
        DataEnvironment.now = { clock.get() }
        WeatherHttp.resetRateLimitForTests()
        setSwitches()
    }

    override fun after() {
        DataEnvironment.reset()
        WeatherHttp.resetRateLimitForTests()
        RefractionRepository.useStorageForTests(null)
        setSwitches()
        ElevationSetting.reportServerReachable(true)
        tmp.delete()
    }

    fun transport(t: HttpTransport) { DataEnvironment.transport = t }

    /** A new launch of the app: the same stored files, nothing in memory. */
    fun relaunch() {
        RefractionRepository.useStorageForTests(dir)
        WeatherHttp.resetRateLimitForTests()// with it what is known of our Open-Meteo server, and the ground heights
    }

    /** Empty storage and nothing in memory (a first launch). */
    fun clearStorage() {
        dir.listFiles()?.forEach { it.deleteRecursively() }
        relaunch()
    }

    /** The app's data switches (settings), as the iOS loader's Options: weather, terrain, haze (Tzet by the stars), humidity. */
    fun setSwitches(weather: Boolean = true, terrain: Boolean = true, haze: Boolean = true, humidity: Boolean = false) {
        RefractionSupport.weather = weather
        RefractionSupport.terrain = terrain
        RefractionSupport.hazeTzet = haze
        RefractionSupport.humidity = humidity
        RefractionSupport.elevation = true
        RefractionRepository.visibleSunsetAir = RefractionRepository.VISIBLE_SUNSET_AIR
    }

    /** Loads a place's data as the app does, with the place's own base level; [quick]: as a first visit (`loadRest` gives the whole horizon). */
    fun load(place: RefractionPlace, force: Boolean = false, quick: Boolean = false) =
        RefractionRepository.load(place.lat, place.lon, force, place.elevation, quick)
}
