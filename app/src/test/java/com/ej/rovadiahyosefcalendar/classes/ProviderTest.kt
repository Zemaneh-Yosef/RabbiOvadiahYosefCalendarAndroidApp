package com.ej.rovadiahyosefcalendar.classes

import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonSet
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonSetPoint
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionSupport
import com.ej.rovadiahyosefcalendar.classes.testsupport.DataHarness
import com.ej.rovadiahyosefcalendar.classes.testsupport.J
import com.ej.rovadiahyosefcalendar.classes.testsupport.RefractionPlace
import com.ej.rovadiahyosefcalendar.classes.testsupport.Replay
import com.kosherjava.zmanim.util.GeoLocation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * What the screens, the widgets and the notifications do (the iOS app's ProviderTests, whose façade is here RefractionRepository
 * and ROZmanimCalendar): loading gives the website's times, the stored data serves a later launch without network, and the
 * elevation switch (off: sea-level times).
 */
class ProviderTest {
    @get:Rule val data = DataHarness()

    private val place = RefractionPlace.byPrefix("jerusalem")
    private val golden: J = place.calendarGolden()
    private val geo = GeoLocation(golden["name"].s, golden["lat"].d, golden["lon"].d, golden["elevation"].d, ZoneId.of(golden["tz"].s))

    @After fun noteNothing() { RefractionSupport.hazeMaxDelayMinutes = 15.0 }

    private fun variant(name: String) = golden["variants"].array.first { it["name"].s == name }
    private fun ms(i: Instant?) = i!!.epochSecond * 1000.0 + i.nano / 1e6
    private fun date(s: String) = LocalDate.parse(s)

    /** The calendar the app builds for a place and date from the data it has (the stored data, as [RefractionSupport.dataFor] reads them). */
    private fun calendar(day: String, elevation: Boolean = true): ROZmanimCalendar {
        val cal = ROZmanimCalendar(geo)
        cal.isUseElevation = elevation
        cal.localDate = date(day)
        return cal
    }

    private fun start(): Replay {
        data.clock.set(place.clock)
        return place.replay().also { data.transport(it) }
    }

    @Test
    fun loadThenStoredServesALaterLaunchWithoutNetwork() {
        val replay = start()
        val v = variant("ohr")
        val day = v["days"]["2026-12-30"]

        data.load(place)
        assertEquals(emptyList<String>(), replay.unknown)
        val cal = calendar("2026-12-30")
        assertTrue(cal.isBaseLevelAvailable)
        // resolvedUseElevation (iOS): the Android switch is ElevationSetting, a preference needing a Context: not resolved here
        assertEquals(day["getNetz"].d, ms(cal.getHaNetz(true) ?: cal.haNetzFallback), 1.0)
        assertEquals(day["getShkiya"].d, ms(cal.listedSunset), 1.0)

        // a later launch (a widget): only what was stored, no network at all
        data.relaunch()
        val replay2 = place.replay().also { data.transport(it) }
        val cached = calendar("2026-12-30")
        assertEquals(emptyList<String>(), replay2.asked)
        assertTrue(cached.isBaseLevelAvailable)
        assertEquals(day["getNetz"].d, ms(cached.getHaNetz(true) ?: cached.haNetzFallback), 1.0)
        assertEquals(day["getShkiya"].d, ms(cached.listedSunset), 1.0)
        assertEquals(day["hazeDelayMs"].d, cached.getHazeDelay(7.165)!!.toMillis().toDouble(), 1.0)

        // nothing stored, nothing loaded: standard air, as the website without data
        data.clearStorage()
        val replay3 = place.replay().also { data.transport(it) }
        val bare = calendar("2027-03-20")
        assertEquals(emptyList<String>(), replay3.asked)
        assertFalse(bare.isBaseLevelAvailable)
        val nodata = variant("nodata-ohr")["days"]["2027-03-20"]
        assertEquals(nodata["getShkiya"].d, ms(bare.listedSunset), 1.0)
        assertEquals(nodata["getAlotHashahar"].d, ms(bare.alotHashachar), 1.0)
    }

    // The iOS test also asserts, right after the load, that nextRefresh is known and that a second call while the data are current
    // makes no requests. Android's equivalents (forecastStaleIn, and load / refreshIfStale reading only the models' run records
    // before deciding the stored forecast is current) read the system clock in ModelRuns instead of DataEnvironment.now.
    private companion object {
        const val VISIBLE_STORE_GAP = "Needs a production change: RefractionSupport.VisibleSunriseStore.save() prunes entries before " +
            "LocalDate.now().minusDays(1) (the system clock, not DataEnvironment.now), so the 2026-12-30 entry is dropped from the store " +
            "(memory and file) as soon as the real date is later; the store's in-memory map has no reset for tests either. "
        const val modelRunsClock = "Needs a production change: ModelRuns.runState / lastRun read System.currentTimeMillis() instead of " +
        "DataEnvironment.now(), so with the clock pinned at the recording time (2026-12-02) the stored forecast looks a week old " }

    @Test
    fun nextRefreshIsKnownAfterTheLoad() {
        start()
        data.load(place)
        assertTrue(RefractionRepository.forecastStaleIn(place.lat, place.lon) > 0)
    }

    @Test
    fun aSecondLoadWhileCurrentDownloadsNothing() {
        val replay = start()
        data.load(place)
        replay.reset()
        data.load(place)
        // the models' run records are read to see that the data are current (Android design); nothing else is asked
        assertEquals(emptyList<String>(), replay.asked.filter { !it.endsWith("/static/meta.json") })
    }

    /**
     * A first visit: the forecast days' visible sunrise from the first part of the horizon, the later days' when the rest is in, and the
     * same time for the days both have.
     */
    @Test
    fun firstVisitShowsTheNextDaysThenTheRest() {
        val replay = start()
        val days = variant("ohr")["days"]
        val part = data.load(place, quick = true)
        assertNotNull(part.horizon!!.window)
        val near = calendar("2026-12-30")
        val netz = near.getHaNetz(true)
        assertEquals(days["2026-12-30"]["getNetz"].d, ms(netz), 1.0)
        assertNull(calendar("2027-03-20").getHaNetz(true))
        val whole = part.loadRest!!()!!
        assertNull(whole.horizon!!.window)
        assertEquals(days["2027-03-20"]["getNetz"].d, ms(calendar("2027-03-20").getHaNetz(true)), 1.0)
        val again = calendar("2026-12-30")
        assertTrue("worked out already, from the part", again.isHaNetzKnown)
        assertEquals(netz, again.getHaNetz(false))
        assertEquals(emptyList<String>(), replay.unknown)
    }

    /** As the screens load it: they are told of the first days, then of the rest. */
    @Test
    fun inTheBackgroundTheRestFollows() {
        start()
        val done = java.util.concurrent.CountDownLatch(1)
        RefractionRepository.loadAsync(place.lat, place.lon) { done.countDown() }
        assertTrue(done.await(120, java.util.concurrent.TimeUnit.SECONDS))
        val end = System.nanoTime() + 60_000_000_000L
        while (RefractionRepository.cached(place.lat, place.lon)?.horizon?.window != null && System.nanoTime() < end) Thread.sleep(20)
        val set = RefractionRepository.cached(place.lat, place.lon)!!.horizon!!
        assertNull(set.window)
    }

    /** The user's explicit "off": sea-level times, also in Israel where the place has a base level. */
    @Test
    fun elevationOffIsSeaLevel() {
        start()
        data.load(place)
        val off = calendar("2027-01-01", elevation = false)
        assertTrue(off.isBaseLevelAvailable)
        assertNull(off.baseLevelDay)
        assertEquals(off.seaLevelSunset, off.sunsetBasedOnElevationSetting)
        assertEquals(off.seaLevelSunset, off.listedSunset)
        val web = variant("ohr-off")["days"]["2027-01-01"]
        assertEquals(web["getShkiya"].d, ms(off.listedSunset), 1.0)
        assertEquals(web["getTzet"].d, ms(off.tzeit), 1.0)

        // on (the iOS "unset in Israel" and "explicitly on"): the base level is used
        val on = calendar("2027-01-01", elevation = true)
        assertNotNull(on.baseLevelDay)
        // The iOS test also resolves an explicit off / unset / on choice and "unset abroad: off" with ROYZmanimContext. The Android
        // switch is ElevationSetting (needs a Context and the preferences): not ported.
    }

    /** A copy keeps the data (the app builds its list from copies): the same visible sunrise and offsets. */
    @Test
    fun copyKeepsTheData() {
        start()
        data.load(place)
        val cal = calendar("2026-12-30")
        cal.candleLightingOffset = 40.0
        val copy = cal.copy
        assertNotNull(cal.refractionData)
        assertSame(cal.refractionData, copy.refractionData)
        assertEquals(40.0, copy.candleLightingOffset, 0.0)
        assertEquals(cal.isUseElevation, copy.isUseElevation)
        assertNotNull(cal.getHaNetz(true))
        assertEquals(cal.getHaNetz(true), copy.getHaNetz(true))
        assertEquals(cal.listedSunset, copy.listedSunset)
    }

    /** A visible sunrise computed once is known for the same data; other data (another forecast) don't use it. */
    @Test
    fun visibleSunriseIsKnownOnceComputedForTheSameDataOnly() {
        start()
        data.load(place)
        val cal = calendar("2026-12-30")
        val netz = cal.getHaNetz(true)
        assertNotNull(netz)
        assertTrue(cal.isHaNetzKnown)
        assertEquals(netz, cal.getHaNetz(false))

        // other weather data: not used
        val d = cal.refractionData
        val other = RefractionRepository.RefractionData(d.provider, d.horizon, d.horizonAreaName,
            d.normals, d.haze, (d.forecastFetchedAt ?: 0L) + 1, d.fromCache, d.notes, d.horizonRetryS, d.forecastHasHumidity)
        val c = ROZmanimCalendar(geo, other)
        c.localDate = date("2026-12-30")
        assertFalse(c.isHaNetzKnown)
    }

    /** A later launch (new data objects read from the same stored files) finds the visible sunrise without ray tracing. */
    @Test
    fun visibleSunriseSurvivesALaterLaunch() {
        start()
        data.load(place)
        val cal = calendar("2026-12-30")
        val netz = cal.getHaNetz(true)
        assertNotNull(netz)
        data.relaunch()
        val again = calendar("2026-12-30")
        assertTrue(again.isHaNetzKnown)
        assertEquals(netz, again.getHaNetz(false))
    }

    /** A failed calculation is tried once more; failing again, it isn't stored, and a later launch tries again (the website's incomplete-results.test.mjs). */
    @Test
    fun failedVisibleSunriseIsTriedOnceMoreAndNotStored() {
        start()
        data.load(place)
        val good = ROZmanimCalendar(geo).refractionData
        var failures = 0
        var left = 0
        fun broken(times: Int): ROZmanimCalendar {
            left = times
            failures = 0
            val set = good.horizon!!
            val points = object : AbstractList<HorizonSetPoint>() {
                override val size get() = set.points.size
                override fun get(index: Int): HorizonSetPoint {
                    if (left > 0) { left--; failures++; throw IllegalStateException("broken") }
                    return set.points[index]
                }
            }
            val horizon = HorizonSet(set.mode, points, set.algorithm, set.terrainKey, fullHorizons = set.fullHorizons, minKm = set.minKm,
                knownHash = set.contentHash, base = set.base)
            val d = RefractionRepository.RefractionData(good.provider, horizon, good.horizonAreaName, good.normals, good.haze,
                good.forecastFetchedAt, good.fromCache, good.notes, good.horizonRetryS, good.forecastHasHumidity)
            return ROZmanimCalendar(geo, d).also { it.localDate = date("2026-12-31") }
        }
        val failing = broken(Int.MAX_VALUE)
        assertNull(failing.getHaNetz(true))
        val tried = failures
        assertEquals("one more try", 2, tried)
        assertNull(failing.getHaNetz(true))
        assertEquals("not tried over and over in one launch", tried, failures)
        // new data objects, as a later launch: nothing was stored, so it is worked out, though its first try fails
        val again = broken(1)
        assertFalse(again.isHaNetzKnown)
        val netz = again.getHaNetz(true)
        assertNotNull(netz)
        assertEquals(1, failures)
        assertTrue("now it is stored", broken(Int.MAX_VALUE).isHaNetzKnown)
    }

    /** The visible sunrise written to a file, so the next run of the app shows it at once. */
    @Test
    fun visibleSunriseIsStoredInAFile() {
        start()
        data.load(place)
        val cal = calendar("2026-12-30")
        assertNotNull(cal.getHaNetz(true))
        val file = File(data.dir, "visible-sunrises.json")
        val end = System.nanoTime() + 5_000_000_000L
        while (!(file.isFile && file.readText().contains("2026-12-30")) && System.nanoTime() < end) Thread.sleep(20)
        assertTrue(file.isFile && file.readText().contains("2026-12-30"))
    }
}
