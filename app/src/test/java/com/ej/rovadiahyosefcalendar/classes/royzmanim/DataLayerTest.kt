package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.netz.TerrainTiles
import com.ej.rovadiahyosefcalendar.classes.testsupport.AirSnapshot
import com.ej.rovadiahyosefcalendar.classes.testsupport.DataHarness
import com.ej.rovadiahyosefcalendar.classes.testsupport.FakeTransport
import com.ej.rovadiahyosefcalendar.classes.testsupport.JvmTileDecoder
import com.ej.rovadiahyosefcalendar.classes.testsupport.RefractionPlace
import com.ej.rovadiahyosefcalendar.classes.testsupport.Replay
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The data layer's tests of the iOS app's DataLayerTests: the pure logic from the iOS app's DataLayerTests: which weather model a place uses and which model domains its
 * forecast and haze come from, and a run state with no model record to read (the offline half; the half with recorded model
 * records needs HTTP, so is not here).
 */
class DataLayerTest {
    @get:Rule val data = DataHarness()
    @get:Rule val tmp = TemporaryFolder()

    private fun jerusalem() = RefractionPlace.byPrefix("jerusalem")

    /** The replay of a place, with the clock at its recording time. */
    private fun start(place: RefractionPlace): Replay {
        data.clock.set(place.clock)
        return place.replay().also { data.transport(it) }
    }

    // numberAndDateHelpers (iOS: the forms the URLs and keys use, compactString, wrappedDegrees, UTCCalendar): not ported, the app has no
    // such helpers (its URLs use String.format and its dates java.time); the recorded server requests of the other tests check the URLs.

    @Test
    fun modelChoiceAndDomains() {
        assertEquals("icon_seamless", OpenMeteoPath.chooseModel(31.78, 35.22))
        assertEquals("gem_seamless", OpenMeteoPath.chooseModel(43.72, -79.43))      // Toronto
        assertEquals("gfs_seamless", OpenMeteoPath.chooseModel(40.08, -74.21))
        assertEquals(listOf("ncep_hrrr_conus", "ncep_gfs013", "ncep_gfs025"), ModelRuns.forecastDomains(40.08, -74.21).map { it.domain })
        assertEquals(listOf("dwd_icon", "dwd_icon_eu", "dwd_icon_d2", "ncep_gfs013", "ncep_gfs025"), ModelRuns.forecastDomains(51.57, -0.073).map { it.domain })
        assertEquals(listOf("cams_global", "cams_europe"), ModelRuns.hazeDomains(31.78, 35.22).map { it.domain })
        assertEquals("30,35", ClimateEnvelope.cellId(31.78, 35.22))
        assertEquals("-35,150", ClimateEnvelope.cellId(-33.9, 151.26))
    }

    /** Without any model record to read (offline, or no network allowed), the age limit decides: current within it, else due again soon. */
    @Test
    fun runStateFollowsTheModelRecords() {
        val ttl = 3 * 3_600_000L
        val now = DataEnvironment.now()
        val domains = ModelRuns.forecastDomains(31.78, 35.22)
        val fresh = ModelRuns.runState(domains, now - 3_600_000L, ttl, network = false)
        assertTrue(fresh.current)
        assertEquals(now - 3_600_000L + ttl, fresh.nextCheckAt)
        val old = ModelRuns.runState(domains, now - 4 * 3_600_000L, ttl, network = false)
        assertFalse(old.current)
        assertTrue("due again within the 10 min late re-check, not at the long past age limit", old.nextCheckAt - now in 0L..(10 * 60_000L + 5_000L))
    }

    // ── the three switches ──

    @Test
    fun switchesOffFetchNothingOfTheirKind() {
        val place = jerusalem()
        fun hosts(urls: List<String>) = urls.map { it.substringBefore("?") }

        var r = start(place)
        data.setSwitches(weather = false)
        val noWeather = data.load(place)
        assertNull(noWeather.provider)
        assertNull(noWeather.normals)
        assertNotNull(noWeather.horizon)
        assertNotNull(noWeather.haze)
        assertEquals(emptyList<String>(), r.unknown)
        assertFalse(hosts(r.asked).toString(), r.asked.any { "/v1/forecast" in it || "/v1/archive" in it || "path-profiles" in it
            || "climate-envelope" in it || "://api.open-meteo.com/data/" in it || "weather.gov" in it })

        data.clearStorage(); r = start(place)
        data.setSwitches(terrain = false)
        val noTerrain = data.load(place)
        assertNull(noTerrain.horizon)
        assertNotNull(noTerrain.provider)
        assertFalse(r.asked.any { "/v1/horizon" in it || "/v1/terrain-version" in it })

        data.clearStorage(); r = start(place)
        data.setSwitches(haze = false)
        val noHaze = data.load(place)
        assertNull(noHaze.haze)
        assertFalse(r.asked.any { "air-quality" in it || "light-pollution" in it || "haze-calibration" in it || "GEFS" in it })

        data.clearStorage(); r = start(place)
        data.setSwitches(weather = false, terrain = false, haze = false)
        val none = data.load(place)
        assertEquals(emptyList<String>(), r.asked)
        assertNull(none.provider); assertNull(none.horizon); assertNull(none.haze)
    }

    @Test
    fun weatherOffKeepsTheHaze() {
        val place = jerusalem()
        start(place)
        data.setSwitches(weather = false)
        assertNotNull(data.load(place).haze)
    }

    // ── storage ──

    /** The files the app stores a place in, and what a new launch reads from them (the iOS test's FileRefractionCache). */
    @Test
    fun fileStorageKeepsTheDataAndServesTheNextLaunch() {
        val place = jerusalem()
        start(place)
        val first = data.load(place)
        assertFalse(first.fromCache)

        // The iOS test lists the website's cache keys ("refraction:v3:index", ":cells", ":<id>:forecast", ":normals", ":haze", ":sky",
        // ":horizon:bare-earth-2", "reference:30,35:climate"). The Android layout is its own: one file per place and kind, found again
        // by listing the folder (so no "index"), and the horizon is not keyed by the terrain version.
        val files = data.dir.list()!!.toSet()
        val id = "31.78330_35.21670"
        for (f in listOf("$id.cells.json", "$id.forecast5.json", "$id.netz5.json", "$id.normals.json", "$id.haze.json", "$id.sky.json", "$id.static.bin",
            "reference_climate_30_35.json")) assertTrue("missing $f in ${files.sorted()}", f in files)

        // a new launch (nothing in memory, the same folder) half an hour later: what is stored is read without any network
        data.clock.set(place.clock + 30 * 60 * 1000)
        data.relaunch()
        val replay2 = place.replay().also { data.transport(it) }
        val cached = RefractionRepository.cached(place.lat, place.lon)
        assertNotNull(cached)
        assertNotNull(cached!!.horizon)
        assertNotNull(cached.forecastFetchedAt)
        assertNotNull(cached.provider)
        assertTrue(cached.fromCache)
        assertEquals(emptyList<String>(), replay2.asked)
        val geo = GeoLocation(place.name, place.lat, place.lon, 0.0, ZoneOffset.UTC)
        val from = AirSnapshot.yesterdayAt(place.clock + 30 * 60 * 1000, place.lon)
        // the stored forecast gives the same air as the download did (the sunrises and sunsets of the 33 days)
        assertEquals(AirSnapshot.tableJson(first.provider, from, 33, geo), AirSnapshot.tableJson(cached.provider, from, 33, geo))
        // a GPS fix a few metres off is served by the stored place
        val near = RefractionRepository.cached(place.lat + 0.0001, place.lon + 0.0001)
        assertNotNull(near)
        assertNotNull(near!!.forecastFetchedAt)
    }

    private fun packedHorizon() = java.io.File(data.dir, "31.78330_35.21670.static.bin")
    private fun jsonHorizon() = java.io.File(data.dir, "31.78330_35.21670.static.json")

    /** A horizon stored as JSON by an older version of the app is used, and packed once, without downloading it again. */
    @Test
    fun aHorizonStoredAsJsonIsPacked() {
        val place = jerusalem()
        val r = start(place)
        val hash = data.load(place).horizon!!.contentHash
        val body = String(r.get(r.asked.first { "/v1/horizon?" in it }, emptyMap(), 0, 0).body, Charsets.UTF_8)
        assertTrue(packedHorizon().delete())
        jsonHorizon().writeText("{\"horizon\":$body,\"terrainCheckedAt\":${place.clock}}")
        data.relaunch()
        val r2 = place.replay().also { data.transport(it) }
        assertEquals(hash, RefractionRepository.cached(place.lat, place.lon)!!.horizon!!.contentHash)
        val until = System.nanoTime() + 20_000_000_000L
        while ((jsonHorizon().exists() || !packedHorizon().exists()) && System.nanoTime() < until) Thread.sleep(20)
        assertTrue("packed", packedHorizon().exists())
        assertFalse("the JSON is gone", jsonHorizon().exists())
        data.relaunch()
        assertEquals(hash, data.load(place).horizon!!.contentHash)
        assertFalse("not downloaded again", r2.asked.any { "/v1/horizon?" in it })
    }

    @Test
    fun aDamagedHorizonIsDownloadedAgain() {
        val place = jerusalem()
        start(place)
        val hash = data.load(place).horizon!!.contentHash
        packedHorizon().writeBytes(packedHorizon().readBytes().also { it[it.size / 2]++ })
        data.relaunch()
        val r2 = place.replay().also { data.transport(it) }
        assertNull(RefractionRepository.cached(place.lat, place.lon)!!.horizon)
        assertEquals(hash, data.load(place).horizon!!.contentHash)
        assertTrue(r2.asked.any { "/v1/horizon?" in it })
        assertNotNull(PackedHorizon.unpack(packedHorizon().readBytes()))
    }

    @Test
    fun nextLaunchLoadUsesTheStoredForecast() {
        val place = jerusalem()
        start(place)
        data.load(place)
        data.clock.set(place.clock + 30 * 60 * 1000)
        data.relaunch()
        val r2 = place.replay().also { data.transport(it) }
        val second = data.load(place)
        assertTrue(second.fromCache)
        assertFalse(r2.asked.any { "/v1/forecast" in it || "/v1/archive" in it || "/v1/horizon" in it })
    }

    // ── status ──

    /** The status of a place while its data load in the background, and when they have: what loads and what is in use. */
    @Test
    fun statusSaysWhatLoadsAndWhatIsInUse() {
        val place = jerusalem()
        start(place)
        val changes = java.util.concurrent.atomic.AtomicInteger()
        val listener = Runnable { changes.incrementAndGet() }
        RefractionStatus.addListener(listener)
        try {
            val done = CountDownLatch(1)
            var loaded: RefractionRepository.RefractionData? = null
            RefractionRepository.loadAsync(place.lat, place.lon) { loaded = it; done.countDown() }
            assertTrue("the load did not finish", done.await(120, TimeUnit.SECONDS))
            val d = loaded!!
            assertFalse(RefractionStatus.isDownloading(place.lat, place.lon))
            assertNull(RefractionStatus.lastFailure(place.lat, place.lon))
            assertFalse(RefractionStatus.isUpdating(place.lat, place.lon, null))
            assertTrue("started, finished: ${changes.get()}", changes.get() >= 2)
            // What is in use (the iOS RefractionStatus.sources: forecast "open-meteo-path", model, fallbackModel, horizon area, haze
            // forecast, light pollution, climatology). The Android RefractionStatus has no such record, so the equivalents are read from
            // the data itself; the fallback model and the climatology flag have none and are not checked.
            assertEquals("icon_seamless", OpenMeteoPath.chooseModel(place.lat, place.lon))
            val spec = d.provider!!.airFor(java.time.LocalDate.parse("2026-12-30"), SolarEvent.SUNRISE, GeoLocation("", place.lat, place.lon, 0.0, ZoneOffset.UTC))
            assertTrue("forecast from the Open-Meteo path profiles: $spec", spec is PathAir && spec.key!!.startsWith("om|icon_seamless"))
            assertEquals("Jerusalem", d.horizonAreaName)
            assertEquals("cams", d.haze!!.forecastSource)
            assertNotNull("light pollution", d.haze!!.blpCdM2)
        } finally {
            RefractionStatus.removeListener(listener)
        }
    }

    @Test
    fun nwsGetsTheUserAgent() {
        val place = RefractionPlace.byPrefix("lakewood")
        val r = start(place)
        r.failing = listOf(Regex("^https://api\\.open-meteo\\.com/v1/forecast\\?latitude=[^&]*,"), Regex("^https://hanetz\\.royzmanim\\.com/open-meteo/"))
        val d = data.load(place)
        assertEquals(emptyList<String>(), r.unknown)
        // the forecast is the server's along the path, then NWS's point temperature for the dates it doesn't reach (none here)
        val spec = d.provider!!.airFor(java.time.LocalDate.parse("2026-12-29"), SolarEvent.SUNRISE, GeoLocation("", place.lat, place.lon, 0.0, ZoneOffset.UTC))
        assertTrue("$spec", spec is PathAir && spec.source == "forecast" && spec.key!!.startsWith("srv|2026122900|"))
        val nws = r.headers.filterKeys { "weather.gov" in it }
        assertEquals(nws.keys.toString(), 2, nws.size)
        for ((_, h) in nws) assertEquals(WeatherHttp.USER_AGENT, h["User-Agent"])
    }

    // ── the server and Open-Meteo saying "wait" ──

    @Test
    fun horizonStillComputingAsksAgainLater() {
        val t0 = 1_796_244_594_745L
        data.clock.set(t0)
        data.transport(FakeTransport { url ->
            if ("/v1/horizon" in url) FakeTransport.response(503, """{"error":"computing","computing":true,"retryAfterS":42,"etaS":120}""")
            else FakeTransport.response(404, "{}")
        })
        data.setSwitches(weather = false, haze = false)
        val d = RefractionRepository.load(31.7833, 35.2167)
        assertNull(d.horizon)
        assertEquals(42, d.horizonRetryS)
        // The iOS test also asserts recheckMs == 60 000 (42 s floored at a minute) and status.waitingForHorizon. The Android data has no
        // recheckMs (loadInBackground asks again after retryAfterS + 1 s), and the waiting flag is only set by loadAsync, which then
        // schedules that retry on a real timer 43 s later: after the test it would run against the real network.
        assertTrue(d.notes.toString(), d.notes.any { it.startsWith("horizon: horizon: computing") })
    }

    @Test
    fun openMeteo429BlocksFurtherRequestsUntilRetryAfter() {
        val t0 = 1_796_244_594_745L
        data.clock.set(t0)
        val api = "https://api.open-meteo.com/v1/"
        val calls = FakeTransport {
            if (it.startsWith(api)) FakeTransport.response(429, """{"error":true,"reason":"Too many requests"}""", mapOf("Retry-After" to "120"))
            else FakeTransport.response(503, "")// our own copy is down
        }
        data.transport(calls)
        try {
            WeatherHttp.getOpenMeteo("https://api.open-meteo.com/v1/forecast?x=1")
            fail("no error")
        } catch (e: OpenMeteoRateLimitException) {
            assertEquals(120, e.retryAfterS)
        }
        assertEquals(t0 + 120_000, WeatherHttp.openMeteoBlockedUntil())
        // until then nothing is sent
        try { WeatherHttp.getOpenMeteo("https://api.open-meteo.com/v1/forecast?x=2") } catch (_: java.io.IOException) {}
        assertEquals(1, calls.count(api))
        data.clock.set(t0 + 121_000)
        try { WeatherHttp.getOpenMeteo("https://api.open-meteo.com/v1/forecast?x=3") } catch (_: java.io.IOException) {}
        assertEquals(2, calls.count(api))
    }

    @Test
    fun shortRetryAfterIsWaitedOutThenRetried() {
        data.clock.set(0)
        val sleeps = ArrayList<Long>()
        DataEnvironment.sleep = { sleeps.add(it) }
        var n = 0
        val api = "https://api.open-meteo.com/v1/"
        val t = FakeTransport {
            if (it.startsWith(api)) n++
            when {
                !it.startsWith(api) -> FakeTransport.response(503, "")// our own copy is down
                n == 1 -> FakeTransport.response(429, "", mapOf("retry-after" to "5"))
                n == 2 -> FakeTransport.response(200, "Unexpected error while streaming data: timeoutReached")
                else -> FakeTransport.response(200, """{"ok":1}""")
            }
        }
        data.transport(t)
        // two retries: the 429 (waited out), then the plain-text 200 (retried)
        val j = WeatherHttp.getOpenMeteo("https://api.open-meteo.com/v1/forecast?y=1", retries = 2) as JSONObject
        assertEquals(1, j.getInt("ok"))
        assertEquals(3, t.count(api))
        assertEquals("the Retry-After of 5 s is waited out first", 5000L, sleeps[0])
    }

    // ── model runs ──

    /**
     * A run made available an hour after the fetch, every 6 h: the fetch is no longer current two hours after it, and the next check
     * is the next run's; and where no record can be read, the age limit decides. (The iOS test pins the clock at fetchedAt + 2 h;
     * ModelRuns reads the system clock, so the times are relative to it.)
     */
    @Test
    fun runStateReadsTheModelRecords() {
        val now = System.currentTimeMillis()
        val fetchedAt = now / 1000 * 1000 - 2 * 3_600_000L// whole seconds, as the records are
        // unique domains: ModelRuns keeps the records it read for a few minutes, by URL
        val tag = System.nanoTime()
        data.transport(FakeTransport { FakeTransport.response(200, """{"last_run_availability_time":${(fetchedAt / 1000) + 3600},"update_interval_seconds":21600}""") })
        val s = ModelRuns.runState(listOf(ModelRuns.Domain("https://api.open-meteo.com/data/", "dwd_icon_t$tag")), fetchedAt, 3 * 3_600_000L, network = true)
        assertFalse(s.current)
        assertEquals(fetchedAt + 3_600_000L + 21_600_000L, s.nextCheckAt)
        data.transport(FakeTransport { FakeTransport.response(500, "") })
        val domains = listOf(ModelRuns.Domain("https://api.open-meteo.com/data/", "dwd_icon_off$tag"), ModelRuns.Domain("https://api.open-meteo.com/data/", "ncep_off$tag"))
        val o = ModelRuns.runState(domains, now - 3_600_000L, 3 * 3_600_000L, network = true)
        assertTrue(o.current)
        assertEquals(now - 3_600_000L + 3 * 3_600_000L, o.nextCheckAt)
    }

    // ── ground height ──

    @Test
    fun groundHeightFromTheServersTileElseAWS() {
        val replay = Replay.place("ground-height")
        data.transport(replay)
        data.clock.set(0)
        // expected values decoded independently (Python's zlib) from the same tiles
        val h = TerrainTiles(tmp.newFolder("tiles-server"), decoder = JvmTileDecoder).ground(31.7833, 35.2167)
        assertEquals(798.5, h!!.metres, 0.0)
        assertTrue(h.fromServer)
        replay.failing = listOf(Regex("terrain-tiles"))
        val aws = TerrainTiles(tmp.newFolder("tiles-aws"), decoder = JvmTileDecoder).ground(31.7833, 35.2167)
        assertFalse(aws!!.fromServer)
        assertEquals(emptyList<String>(), replay.unknown)
    }

    /**
     * AWS's height when the server has no tile. TerrainTiles keeps heights packed in 16 bits at a quarter metre (packHeight: the
     * panorama holds hundreds of tiles), so AWS's 800.5546875 (the iOS app's exact value) is read back to within half a step; at
     * an observer's height that is well under a tenth of a second of sunrise.
     */
    @Test
    fun awsGroundHeightWithinItsStorageStep() {
        val replay = Replay.place("ground-height")
        data.transport(replay)
        replay.failing = listOf(Regex("terrain-tiles"))
        val aws = TerrainTiles(tmp.newFolder("tiles-aws"), decoder = JvmTileDecoder).ground(31.7833, 35.2167)
        assertEquals(800.5546875, aws!!.metres, 0.125)
    }

    // ── the outline of an area ──

    /** The outline (the server's areas.area_contains: even-odd over every ring, flat [lon, lat, ...]) of a stored horizon's area. */
    @Test
    fun areaContainsUsesTheOutline() {
        // a 1 x 1 degree square with a hole in the middle quarter
        val polygons = JSONArray().put(JSONArray()
            .put(JSONArray(listOf(0, 0, 1, 0, 1, 1, 0, 1)))
            .put(JSONArray(listOf(0.25, 0.25, 0.75, 0.25, 0.75, 0.75, 0.25, 0.75))))
        val m = RefractionRepository::class.java.getDeclaredMethod("outlineContains", JSONArray::class.java, Double::class.javaPrimitiveType, Double::class.javaPrimitiveType)
            .apply { isAccessible = true }
        fun contains(lat: Double, lon: Double) = m.invoke(RefractionRepository, polygons, lat, lon) as Boolean
        assertTrue(contains(0.1, 0.1))
        assertFalse(contains(0.5, 0.5))
        assertFalse(contains(1.5, 0.5))
    }
}

/** Why a test is ignored, shared. */
internal object DataLayerGaps {
    const val MODEL_RUNS_CLOCK = "Needs a production change: ModelRuns.runState / lastRun read System.currentTimeMillis() instead of " +
        "DataEnvironment.now(), so with the clock pinned at the recording time (2026-12-02) the stored forecast looks a week old "
}
