package com.ej.rovadiahyosefcalendar.classes.netz

import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar
import com.ej.rovadiahyosefcalendar.classes.royzmanim.DemHorizonPoint
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonClient
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonProfile
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonSet
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository
import com.ej.rovadiahyosefcalendar.classes.royzmanim.StarNightfall
import com.ej.rovadiahyosefcalendar.classes.testsupport.Fixtures
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * The Netz countdown screen's non-UI parts the iOS app's NetzTests cover, where the Android code has them outside the activities:
 * against the website's own code (netz.json) for the refraction the Sun is drawn with, and the Android app's rules for the terrain key and the
 * packed tiles, the countdown's phases and days, and the panorama on synthetic terrain. Not ported, for want of an Android counterpart outside the
 * activities: SunriseVantage.entryAny's pointEntryAz (Android has no entryAny: the horizon view reads the server's point itself), Panorama.ridge
 * (the ridge's distance and height read back: Android's Panorama has no such accessor; its "ridge line" is NetzScene.ridge, tested below),
 * SkyColors.refractionApparent (Android has only refractionTrue), the horizon view's anchorShare / facing (private to the activity),
 * NetzCountdown.clock / skyTime (Android's countdown has no such functions), NetzScene.riseMarker (Android draws no rise marker).
 */
class NetzTest {
    // The plain JVM has no Bitmap implementation. Inspect the render before Android takes ownership.
    private val Panorama.pixels get() = checkNotNull(pendingPixels)

    private val fixture = Fixtures.json("netz.json")

    @Test
    fun refractionAndElevationMatchWebsite() {
        // only SkyColors.refractionTrue exists on Android (no refractionApparent)
        for (r in fixture["refraction"].array) {
            assertEquals("true refraction at ${r["alt"].d}", r["true"].d, SkyColors.refractionTrue(r["alt"].d), 1e-13)
        }
        for (e in fixture["elevation"].array) {
            assertEquals(e["deg"].d, NetzScene.elevationAngle(e["observerM"].d, e["heightM"].d, e["distM"].d), 1e-12)
        }
    }

    @Test
    fun terrainKey() {
        assertEquals("ce251f1e25_4f4ce687ec", HorizonClient.terrainKeyOf(Fixtures.obj("horizon-jerusalem-vantage.json")))
        assertEquals("ce251f1e25_4f4ce687ec", HorizonClient.parseSet(Fixtures.obj("horizon-jerusalem-vantage.json")).terrainKey)
        assertEquals("-_dd6e40573a", HorizonClient.terrainKeyOf(Fixtures.obj("horizon-jerusalem.json")))
        assertEquals("-_dd6e40573a", HorizonClient.parseSet(Fixtures.obj("horizon-jerusalem.json")).terrainKey)
        assertNull(HorizonClient.terrainKeyOf(JSONObject("""{"mode":"point","points":[]}""")))
        assertNull(HorizonClient.parseSet(JSONObject("""{"mode":"point","points":[]}""")).terrainKey)
        // characters a file name cannot hold are dropped
        assertEquals("-_abcd", HorizonClient.terrainKeyOf(JSONObject("""{"mode":"point","points":[],"terrain":{"layers":"a/b c.d"}}""")))
    }

    @Test
    fun packedTiles() {
        for (m in doubleArrayOf(-500.0, -12.25, 0.0, 0.25, 803.8, 8848.5, 15883.75)) {
            val packed = TerrainTiles.packHeight(m.toFloat())
            assertEquals("height $m", (m * 4).roundToLong() / 4.0, TerrainTiles.heightAt(shortArrayOf(packed), 0).toDouble(), 1e-9)
        }
        assertEquals(0, TerrainTiles.packHeight(-600f).toInt() and 0xFFFF)
        assertEquals(65535, TerrainTiles.packHeight(20000f).toInt() and 0xFFFF)
        // the colours (RGB565; black stays distinct from "no imagery"): packColours is private, so through reflection
        val px = intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFF80000.toInt(), 0xFF07E000.toInt(), 0xFF0000F8.toInt())
        val tiles = TerrainTiles(File("unused"))
        val m = TerrainTiles::class.java.getDeclaredMethod("packColours", IntArray::class.java).also { it.isAccessible = true }
        val packed = m.invoke(tiles, px) as ShortArray
        assertEquals(1, packed[0].toInt())
        val unpacked = IntArray(px.size) { TerrainTiles.colourAt(packed, it) }
        assertEquals(listOf(0xFF000008.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF0000.toInt(), 0xFF00E300.toInt(), 0xFF0000FF.toInt()), unpacked.toList())
        assertEquals(0, TerrainTiles.colourAt(shortArrayOf(0), 0))
    }

    @get:Rule val folder = TemporaryFolder()

    private fun horizon(name: String) = HorizonClient.parseSet(Fixtures.obj(name))

    @Test
    fun sunRadiusMatchesWebsite() {
        assertEquals(fixture["sunRadius"].d, NetzCountdown.SUN_RADIUS_DEG, 0.0)
    }

    @Test
    fun vantageSpotMatchesWebsite() {
        val vantage = horizon("horizon-jerusalem-vantage.json")
        for (s in fixture["spots"].array) {
            val az = s["az"].d
            val spot = NetzCountdown.vantageFor(vantage, az)
            assertEquals("spot at $az", s["vantage"].i, vantage.points.indexOfFirst { it === spot })
        }
        assertNull(NetzCountdown.vantageFor(null, 90.0))
    }

    @Test
    fun groundPixelMatchesWebsite() {
        // TerrainTiles.ground has the tile maths inline: read through it. Every pixel of the tile it asks for is a height that
        // names its row (then, on another terrain, its column) in metres: its whole index would be higher than any ground.
        val rows = SyntheticTerrain { _, _, _, row, _ -> row.toDouble() }
        val columns = SyntheticTerrain { _, _, _, _, col -> col.toDouble() }
        for ((n, p) in fixture["groundPixels"].array.withIndex()) for ((axis, terrain) in listOf("row" to rows, "column" to columns)) {
            val where = "${p["lat"].d}, ${p["lon"].d}"
            val tiles = terrain.tiles(folder.newFolder("ground-$axis$n"))
            val before = terrain.transport.asked.size
            val g = com.ej.rovadiahyosefcalendar.classes.royzmanim.withDataEnvironment(transport = terrain.transport) { tiles.ground(p["lat"].d, p["lon"].d) }
            assertNotNull("ground at $where", g)
            // The transport is the whole JVM's while the test runs: work an earlier test left running in the background
            // (a cancelled render's tile threads, a haze prefetch) can ask it too. Only the zoom-14 height tiles are ground's:
            // exactly one, from the server (none from AWS).
            val sinceBefore = terrain.transport.asked.drop(before)
            val groundTiles = sinceBefore.filter { "/terrain-tiles/14/" in it || "/terrarium/14/" in it }
            assertEquals("ground's tiles at $where, of all asked: $sinceBefore", 1, groundTiles.size)
            val asked = groundTiles.single()
            assertTrue(asked, asked.contains("/v1/terrain-tiles/14/${p["x"].i}/${p["y"].i}.png"))
            assertEquals("$axis of $where", if (axis == "row") p["i"].i / 256 else p["i"].i % 256, g!!.metres.toInt())
        }
    }

    /** The horizon view's own rules (anchor share, facing) are private to the activity: not here. */

    @Test
    fun countdownPhases() {
        val t0 = Instant.ofEpochSecond(1_800_000_000)   // a whole second
        val today = NetzDay(t0, true, t0.plusSeconds(6 * 3600), t0.minusSeconds(6 * 3600))
        val tomorrow = NetzDay(t0.plusSeconds(86400 + 60), true, t0.plusSeconds(86400 + 6 * 3600), t0.plusSeconds(18 * 3600))

        fun shown(now: Instant): Pair<NetzPhase, Long?> {
            val p = NetzCountdown.phaseAt(today, tomorrow, now, true)
            return p to NetzCountdown.secondsShown(p, now)
        }
        // before sunrise: down, the seconds left rounded up, reaching 0 at the moment itself
        var (p, s) = shown(t0.minusMillis(1700))
        assertSame(today, p.day); assertFalse(p.countingUp); assertEquals(2L, s)
        s = shown(t0.minusMillis(1000)).second
        assertEquals(1L, s)
        s = shown(t0.minusMillis(1)).second
        assertEquals(1L, s)
        // from sunrise until chatzot: up, whole seconds since
        shown(t0).let { p = it.first; s = it.second }
        assertTrue(p.countingUp); assertEquals(0L, s)
        shown(t0.plusMillis(3_661_900)).let { p = it.first; s = it.second }
        assertTrue(p.countingUp); assertEquals(3661L, s)
        // from chatzot: down to tomorrow's
        shown(t0.plusSeconds(6 * 3600)).let { p = it.first; s = it.second }
        assertSame(tomorrow, p.day); assertFalse(p.countingUp); assertEquals(18L * 3600 + 60, s)
        // no sunrise today (polar): tomorrow's; neither: no clock
        val none = NetzDay(null, false, t0, null)
        assertSame(tomorrow, NetzCountdown.phaseAt(none, tomorrow, t0, true).day)
        assertNull(NetzCountdown.secondsShown(NetzCountdown.phaseAt(none, none, t0, true), t0))
        // the stored choice of sunrise
        assertEquals("fullReveal", SunriseKind.FULL_REVEAL.pref)
        assertEquals("anyPeak", SunriseKind.ANY_PEAK.pref)
    }

    @Test
    fun daysFromTheCalendar() {
        val geo = GeoLocation("Jerusalem", 31.778, 35.235, 754.0, ZoneId.of("Asia/Jerusalem"))
        val date = LocalDate.parse("2026-12-03")
        fun data(h: HorizonSet?) = RefractionRepository.RefractionData(null, h, null, null, null, null, false, emptyList())
        val cal = ROZmanimCalendar(geo, data(horizon("horizon-jerusalem.json")))
        cal.localDate = date

        // the visible sunrises are computed in the background unless asked for now: have them ready
        cal.getHaNetz(true)
        val deadline = System.currentTimeMillis() + 120_000
        while (!cal.isSunriseFullDiskFromTerrain && System.currentTimeMillis() < deadline) { cal.sunriseFullDisk; Thread.sleep(50) }
        assertTrue("the full-disk sunrise over the terrain was computed", cal.isSunriseFullDiskFromTerrain)

        val any = NetzCountdown.dayOf(cal, date, SunriseKind.ANY_PEAK)
        assertTrue(any.fromTerrain)
        assertEquals(cal.getHaNetz(true), any.sunrise)
        assertEquals(cal.chatzot, any.chatzot)
        assertEquals(cal.previousSolarMidnight, any.hatzotHalayla)
        val full = NetzCountdown.dayOf(cal, date, SunriseKind.FULL_REVEAL)
        assertTrue(full.fromTerrain)
        assertEquals(cal.sunriseFullDisk, full.sunrise)
        assertTrue(full.sunrise!!.isAfter(any.sunrise))

        // without terrain: from sea level (the website's fallback), and not from the terrain
        val plainCal = ROZmanimCalendar(geo, data(null))
        val plain = NetzCountdown.dayOf(plainCal, date, SunriseKind.ANY_PEAK)
        assertFalse(plain.fromTerrain)
        assertNotNull(plain.sunrise)
        assertNotEquals(any.sunrise, plain.sunrise)
    }

    // ---- the panorama's geometry ----

    private fun view(eye: Double, horizon: HorizonProfile? = null) =
        PanoramaView(31.5, 34.6, eye, 95.0, 0.0, 0.82f, 4.0, 40, 120, horizon)

    private fun render(t: SyntheticTerrain, v: PanoramaView) =
        withEnvironment(t) { PanoramaRenderer.render(t.tiles(folder.newFolder()), v) }

    private fun <T> withEnvironment(t: SyntheticTerrain, block: () -> T) =
        com.ej.rovadiahyosefcalendar.classes.royzmanim.withDataEnvironment(transport = t.transport, block = block)

    /** The renderer's sample distances (m). */
    private val distances: List<Double> = generateSequence(5.0) { it * 1.006 + 2.0 }.takeWhile { it <= 150_000.0 }.toList()

    @Test
    fun flatSeaShowsTheDip() {
        val pano = render(SyntheticTerrain(31.5, 34.6) { 0.0 }, view(100.0))
        assertNotNull(pano)
        // the sea's horizon: the highest standard-air elevation angle of the sea surface along the ray
        val dip = distances.maxOf { NetzScene.elevationAngle(100.0, 0.0, it) }
        assertEquals(-0.2994, dip, 0.001)
        for (az in doubleArrayOf(93.5, 95.0, 96.5)) {
            assertEquals("at $az", dip, pano!!.skylineAltAt(az)!!, 0.002)
        }
        assertTrue(pano!!.complete)
        val px = pano.pixels
        assertFalse("every pixel opaque or empty", px.any { it != 0 && (it ushr 24) != 0xFF })
    }

    @Test
    fun ridgeAtItsElevationAngle() {
        val pano = render(SyntheticTerrain(31.5, 34.6) { d -> if (d > 20_000) 600.0 else 0.0 }, view(100.0))!!
        val first = distances.first { it > 20_000 }
        val expected = NetzScene.elevationAngle(100.0, 600.0, first)
        val got = pano.skylineAltAt(95.0)!!
        assertEquals(expected, got, 0.02)
        // (the iOS test also reads the ridge's distance and height back from the panorama: Android's has no such accessor)
        // the projection and the skyline agree: the ridge's altitude projects onto the drawn skyline
        val p = pano.project(95.0, got)!!
        assertEquals(pano.skylineAt(p.x).toDouble(), p.y.toDouble(), 0.05)
        assertEquals(95.0, pano.azimuthAt(p.x), 1e-9)
    }

    /** The columns shared out among cores draw the same picture, pixel for pixel, as one thread drawing them in turn. */
    @Test
    fun panoramaIsTheSameOnAnyNumberOfCores() {
        val t = SyntheticTerrain(31.5, 34.6) { d -> 300 + 250 * kotlin.math.sin(d / 2500) + if (d > 30_000) 700.0 else 0.0 }
        val v = PanoramaView(31.5, 34.6, 320.0, 95.0, 0.0, 0.82f, 30.0, 300, 200)
        val (one, many) = withEnvironment(t) {
            val tiles = t.tiles(folder.newFolder())
            PanoramaRenderer.render(tiles, v, parallelism = 1)!! to PanoramaRenderer.render(tiles, v, parallelism = 7)!!
        }
        assertTrue("the terrain shows", one.skylineY.any { it < v.height - 1 })
        assertTrue("pixels", one.pixels.contentEquals(many.pixels))
        assertTrue("skyline", one.skylineY.contentEquals(many.skylineY))
        assertEquals(one.eyeM, many.eyeM, 0.0)
    }

    /** New air only redraws the haze: a retint is exactly a full render with that air, and keeps the terrain. */
    @Test
    fun retintIsTheSameAsARenderWithTheNewAir() {
        val t = SyntheticTerrain(31.5, 34.6) { d -> 300 + 250 * kotlin.math.sin(d / 2500) + if (d > 30_000) 700.0 else 0.0 }
        val typical = PanoramaView(31.5, 34.6, 320.0, 95.0, 0.0, 0.82f, 30.0, 300, 200)
        val hazy = SkyAir(aod = 0.6, relativeHumidity = 85.0, hazeDepthM = 1_800.0)
        val clear = SkyAir(aod = 0.04, relativeHumidity = 20.0)
        val (first, fullHazy, fullClear) = withEnvironment(t) {
            val tiles = t.tiles(folder.newFolder())
            Triple(PanoramaRenderer.render(tiles, typical)!!, PanoramaRenderer.render(tiles, typical.copy(air = hazy))!!,
                PanoramaRenderer.render(tiles, typical.copy(air = clear))!!)
        }
        assertFalse("the air shows", first.pixels.contentEquals(fullHazy.pixels))
        for ((air, full) in listOf(hazy to fullHazy, clear to fullClear)) {
            val re = PanoramaRenderer.retint(first, air)!!
            assertEquals(full.view, re.view)
            assertTrue("pixels", full.pixels.contentEquals(re.pixels))
            assertTrue("skyline", full.skylineY.contentEquals(re.skylineY))
            // and again from the retinted one, back to the first air
            assertTrue("back", first.pixels.contentEquals(PanoramaRenderer.retint(re, SkyAir.TYPICAL)!!.pixels))
        }
    }

    /** The gold line along the ridge: one point every step across the screen, on the drawn ridge, and on the horizon where none was hit. */
    @Test
    fun ridgeLineFollowsTheSkyline() {
        val ridged = render(SyntheticTerrain(31.5, 34.6) { d -> if (d > 20_000) 600.0 else 0.0 }, view(100.0))!!
        val scale = 3f
        val horizonY = 111f
        val line = NetzScene.ridge(ridged, scale, 120f, 2f, horizonY)
        assertEquals(61, line.size)
        for ((i, pt) in line.withIndex()) {
            assertEquals(i * 2f, pt.x, 0f)
            val top = ridged.skylineAt(pt.x / scale)
            assertEquals(if (top >= ridged.view.height - 0.5f) horizonY else top * scale, pt.y, 0f)
        }
        // where no terrain was hit (a view that sees none), the level horizon
        val none = Panorama(view(100.0), IntArray(40 * 120), FloatArray(40) { 120f }, 100.0)
        assertTrue(NetzScene.ridge(none, scale, 120f, 2f, horizonY).all { it.y == horizonY })
    }

    @Test
    fun cameraAndSunDisc() {
        val v = NetzScene.view(31.778, 35.235, null, null, -0.83, 116.43, 1179, 2556)
        assertEquals(720, v.width)
        assertEquals((2556L * 720 / 1179).toInt(), v.height)
        assertEquals(116.4, v.headingDeg, 0.0)
        assertEquals((SkyColors.apparentAltitude(-0.83) * 20).roundToInt() / 20.0, v.centreAltDeg, 0.0)
        assertEquals(max(5.0, 14 * 720 / v.height.toDouble()), v.hFovDeg, 0.0)
        assertEquals(0.82f, v.horizonFraction, 0f)
        assertNull(v.eyeM)
        // a wide screen: the field of view is kept to its largest, a tiny one to its least
        assertEquals(60.0, NetzScene.view(31.0, 35.0, null, null, 0.0, 90.0, 4000, 100).hFovDeg, 0.0)
        assertEquals(5.0, NetzScene.view(31.0, 35.0, null, null, 0.0, 90.0, 100, 4000).hFovDeg, 0.0)

        val set = horizon("horizon-jerusalem-vantage.json")
        val spot = NetzCountdown.vantageFor(set, 66.0)!!
        val fromSpot = NetzScene.view(31.778, 35.235, set, spot, 1.0, 66.0, 390, 844)
        assertEquals(spot.lat, fromSpot.lat, 0.0)
        assertEquals(spot.height, fromSpot.eyeM)
        assertEquals("ce251f1e25_4f4ce687ec", fromSpot.terrainKey)
        assertEquals(spot.sunrise, fromSpot.horizon)
        assertNull(NetzCountdown.vantageFor(null, 66.0))

        // the disc at a moment: where the Sun is seen in standard air, moved by the offset; none far below the horizon
        val lat = 31.778
        val lon = 35.235
        val at = StarNightfall.morningSunAt(LocalDate.parse("2026-12-03"), lat, lon, 0.5).toLong()
        val sun = StarNightfall.sunAltAz(at.toDouble(), lat, lon)
        val pv = PanoramaView(lat, lon, 760.0, sun[1], 0.0, 0.82f, 4.0, 40, 120)
        val pano = render(SyntheticTerrain(lat, lon) { 0.0 }, pv)!!
        val disc = NetzScene.sunDisc(pano, sun[0], sun[1], 0.1)!!
        val centre = pano.project(sun[1], SkyColors.apparentAltitude(sun[0]) + 0.1)!!
        assertEquals(centre.x.toDouble(), disc.x.toDouble(), 1e-6)
        assertEquals(centre.y.toDouble(), disc.y.toDouble(), 1e-6)
        assertEquals(disc.radius, disc.radiusY, 0.0)
        val before = StarNightfall.sunAltAz((at - 3_600_000).toDouble(), lat, lon)
        assertNull(NetzScene.sunDisc(pano, before[0], before[1], 0.0))
    }

    @Test
    fun raysStopPastTheServersRidge() {
        // the server's horizon says the ridge is 20 km out in every direction drawn: the rays stop at 26 km, and fewer tiles are asked
        // for than marching the whole 150 km
        val profile = HorizonProfile(generateSequence(80.0) { it + 0.5 }.takeWhile { it <= 110.0 }.map { DemHorizonPoint(it, 20.0, 600.0) }.toList())
        val height = { d: Double -> if (d > 20_000) 600.0 else 0.0 }
        val near = SyntheticTerrain(31.5, 34.6, height)
        val far = SyntheticTerrain(31.5, 34.6, height)
        val a = render(near, view(100.0, profile))!!
        val b = render(far, view(100.0))!!
        assertTrue("${near.askedHeights.size} < ${far.askedHeights.size}", near.askedHeights.size < far.askedHeights.size)
        assertEquals(b.skylineAltAt(95.0)!!, a.skylineAltAt(95.0)!!, 0.01)
        // near the ridge the heights are read at zoom 12 at least
        assertTrue(near.askedHeights.any { it.first >= 12 })
        // a gap in the profile (over a degree between points) marches the whole way there
        val reachClass = Class.forName(PanoramaRenderer::class.java.name + "\$Reach")
        val companion = reachClass.getDeclaredField("Companion").also { it.isAccessible = true }.get(null)
        val reach = companion.javaClass.getDeclaredMethod("of", HorizonProfile::class.java).also { it.isAccessible = true }.invoke(companion, profile)!!
        fun call(name: String, az: Double) =
            reachClass.getDeclaredMethod(name, Double::class.javaPrimitiveType).also { it.isAccessible = true }.invoke(reach, az) as Double?
        assertEquals(26_000.0, call("limitM", 95.0)!!, 1e-6)
        assertNull(call("limitM", 120.0))
        assertEquals(20_000.0, call("nearM", 95.2)!!, 1e-6)
    }

    /**
     * The Netz screen's sunOffset: at the counted sunrise the drawn Sun's top (any peak) or bottom (full reveal) is on the drawn
     * ridge, moved at most a degree; nothing without a terrain sunrise (the screen passes no ridge then).
     */
    @Test
    fun sunOffsetPutsTheLimbOnTheDrawnRidge() {
        val lat = 31.778
        val lon = 35.235
        val ms = StarNightfall.morningSunAt(LocalDate.parse("2026-12-03"), lat, lon, 0.3)
        val rise = StarNightfall.sunAltAz(ms, lat, lon)   // true altitude, azimuth
        val pv = PanoramaView(lat, lon, 760.0, rise[1], 0.0, 0.82f, 4.0, 40, 120)
        val pano = render(SyntheticTerrain(lat, lon) { 700.0 }, pv)!!
        val ridge = pano.skylineAltAt(rise[1])!!
        val app = SkyColors.apparentAltitude(rise[0])
        val r = NetzCountdown.SUN_RADIUS_DEG
        fun clamped(x: Double) = max(-NetzCountdown.MAX_SUN_OFFSET_DEG, min(NetzCountdown.MAX_SUN_OFFSET_DEG, x))
        assertEquals(clamped(ridge - r - app), NetzCountdown.sunOffsetDeg(ridge, rise[0], SunriseKind.ANY_PEAK), 1e-9)
        assertEquals(clamped(ridge + r - app), NetzCountdown.sunOffsetDeg(ridge, rise[0], SunriseKind.FULL_REVEAL), 1e-9)
        assertTrue("the full-reveal case is not clamped", abs(ridge + r - app) < NetzCountdown.MAX_SUN_OFFSET_DEG)
        assertEquals(0.0, NetzCountdown.sunOffsetDeg(null, rise[0], SunriseKind.ANY_PEAK), 0.0)
        // and through the scene, which finds the ridge itself
        assertEquals(clamped(ridge - r - app), NetzScene.sunOffset(pano, rise[0], rise[1], SunriseKind.ANY_PEAK, true), 1e-9)
        assertEquals(clamped(ridge + r - app), NetzScene.sunOffset(pano, rise[0], rise[1], SunriseKind.FULL_REVEAL, true), 1e-9)
        assertEquals(0.0, NetzScene.sunOffset(pano, rise[0], rise[1], SunriseKind.ANY_PEAK, false), 0.0)
    }

    /** The countdown before chatzot is known (a partial day): up from the sunrise while the Sun is east, then down to tomorrow's. */
    @Test
    fun partialDayCountsUpUntilNoon() {
        val t0 = Instant.ofEpochSecond(1_800_000_000)
        val today = NetzDay(t0, true, null, null, partial = true)
        val tomorrow = NetzDay(t0.plusSeconds(86400), true, null, null, partial = true)
        fun phase(now: Instant, beforeNoon: Boolean) = NetzCountdown.phaseAt(today, tomorrow, now, beforeNoon)
        phase(t0.minusSeconds(60), true).let { assertSame(today, it.day); assertFalse(it.countingUp) }
        phase(t0.plusSeconds(60), true).let { assertSame(today, it.day); assertTrue(it.countingUp) }
        phase(t0.plusSeconds(60), false).let { assertSame(tomorrow, it.day); assertFalse(it.countingUp) }
    }

    private fun assertSame(expected: Any?, actual: Any?) = org.junit.Assert.assertSame(expected, actual)
}
