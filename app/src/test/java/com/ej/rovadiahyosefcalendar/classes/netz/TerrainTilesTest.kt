package com.ej.rovadiahyosefcalendar.classes.netz

import com.ej.rovadiahyosefcalendar.classes.royzmanim.HostUnreachableException
import com.ej.rovadiahyosefcalendar.classes.royzmanim.withDataEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.floor

/**
 * The tile fetcher's rules (the iOS app's TerrainTilesTests): the server's tiles under the horizon's terrain version, AWS for what
 * the server will never have (remembered) or hasn't built yet (this render only, marked incomplete), imagery from EOX, everything
 * cached on disk. Requests are answered by a [FakeTransport] (never the network), tiles are decoded on a plain JVM
 * ([ImageIoTileDecoder]), the clock is the test's.
 */
class TerrainTilesTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var dir: File

    @org.junit.After fun finishDiskWork() { TileMaintenance.awaitIdle() }

    @Before fun makeDir() { dir = folder.newFolder("netz-tiles-test") }

    private val k = Triple(12, 2449, 1666)
    private val server = "https://example.test/selfhost"

    private fun tiles(key: String? = "abc_def", decoder: TerrainTiles.TileDecoder = ImageIoTileDecoder) =
        TerrainTiles(dir, server, key, decoder)

    /** Runs [block] with this transport (and clock) in place of the real ones. */
    private fun <T> using(t: FakeTransport, now: () -> Long = System::currentTimeMillis, block: () -> T): T =
        withDataEnvironment(transport = t, now = now, block = block)

    private fun metres(tile: ShortArray?, i: Int = 0) = TerrainTiles.heightAt(tile!!, i).toDouble()

    @Test
    fun serverTileIsVersionedAndCached() {
        val t = FakeTransport { url -> if (url.contains("/v1/terrain-tiles/")) ok(812.25) else ok(-5.0) }
        val h = using(t) { tiles().heights(k.first, k.second, k.third) }
        assertEquals(812.25, metres(h), 0.0)
        assertEquals(listOf("$server/v1/terrain-tiles/12/2449/1666.png?v=abc_def"), t.asked)
        assertTrue(File(dir, "netz-tiles/dem-server/v-abc_def/12/2449/1666.png").exists())

        // offline next time: from the disk
        val offline = FakeTransport { throw HostUnreachableException("offline") }
        val again = using(offline) { tiles().heights(k.first, k.second, k.third) }
        assertEquals(812.25, metres(again), 0.0)
        assertEquals(emptyList<String>(), offline.asked)
        // unversioned (no horizon): the latest tiles, asked for without ?v=
        val latest = FakeTransport { ok(1.0) }
        using(latest) { tiles(key = null).heights(k.first, k.second, k.third) }
        assertEquals(listOf("$server/v1/terrain-tiles/12/2449/1666.png"), latest.asked)
    }

    @Test
    fun releasingDecodedTilesPreservesActiveAndOfflineData() {
        var decodes = 0
        val counting = TerrainTiles.TileDecoder { bytes, pre -> decodes++; ImageIoTileDecoder.decode(bytes, pre) }
        val online = FakeTransport { ok(512.0) }
        val live = using(online) { tiles(decoder = counting).heights(k.first, k.second, k.third) }
        TerrainTiles.releaseDecodedTiles()
        TerrainTiles.releaseDecodedTiles()
        assertEquals(512.0, metres(live), 0.0)
        val offline = FakeTransport { throw HostUnreachableException("offline") }
        val restored = using(offline) { tiles(decoder = counting).heights(k.first, k.second, k.third) }
        assertEquals(512.0, metres(restored), 0.0)
        assertEquals(2, decodes)
        assertTrue(offline.asked.isEmpty())
    }

    @Test
    fun decodedTilesAreKeptInMemory() {
        var decodes = 0
        val counting = TerrainTiles.TileDecoder { bytes, pre -> decodes++; ImageIoTileDecoder.decode(bytes, pre) }
        val t = FakeTransport { url -> if (url.contains("/v1/terrain-tiles/")) ok(512.0) else ok(-5.0) }
        assertEquals(512.0, metres(using(t) { tiles(decoder = counting).heights(k.first, k.second, k.third) }), 0.0)
        assertEquals(1, decodes)
        File(dir, "netz-tiles/dem-server/v-abc_def/12/2449/1666.png").delete()
        val offline = FakeTransport { throw HostUnreachableException("offline") }
        assertEquals(512.0, metres(using(offline) { tiles(decoder = counting).heights(k.first, k.second, k.third) }), 0.0)
        assertEquals("not decoded again", 1, decodes)
        assertEquals(emptyList<String>(), offline.asked)
        // another terrain version is another tile
        val other = FakeTransport { ok(9.0) }
        assertEquals(9.0, metres(using(other) { tiles(key = "other", decoder = counting).heights(k.first, k.second, k.third) }), 0.0)
        assertEquals(2, decodes)
    }

    @Test
    fun pendingTileComesFromAwsThisTimeOnly() {
        val t = FakeTransport { url -> if (url.contains("/v1/terrain-tiles/")) notFound(pending = true) else ok(-5.0) }
        val f = using(t) { tiles().prefetch(listOf(k), emptyList()) }
        assertNotNull(f)
        assertEquals("AWS's sea bed laid at sea level", 0.0, metres(f!!.heights[k]), 0.0)
        assertFalse("worth redrawing once the server has it", f.complete)
        assertEquals(1, t.count("s3.amazonaws.com/elevation-tiles-prod/terrarium/12/2449/1666.png"))
        // asked again next time
        val next = FakeTransport { ok(700.0) }
        val h = using(next) { tiles().heights(k.first, k.second, k.third) }
        assertEquals(700.0, metres(h), 0.0)
        assertEquals(1, next.count("/v1/terrain-tiles/"))
    }

    @Test
    fun tileTheServerWillNeverHaveIsRemembered() {
        val t = FakeTransport { url -> if (url.contains("/v1/terrain-tiles/")) notFound(pending = false) else ok(42.0) }
        val f = using(t) { tiles().prefetch(listOf(k), emptyList()) }
        assertNotNull(f)
        assertTrue("the server's answer, not a stand-in", f!!.complete)
        assertEquals(42.0, metres(f.heights[k]), 0.0)
        // not asked again (for a week): AWS's cached copy
        val next = FakeTransport { ok(1.0) }
        val h = using(next) { tiles().heights(k.first, k.second, k.third) }
        assertEquals(42.0, metres(h), 0.0)
        assertEquals(emptyList<String>(), next.asked)
        // ... but a week and more later it is asked again
        val week = 7L * 24 * 3600 * 1000
        val later = FakeTransport { notFound(pending = false) }
        using(later, now = { System.currentTimeMillis() + week + 60_000 }) { tiles().heights(k.first, k.second, k.third) }
        assertEquals(1, later.count("/v1/terrain-tiles/"))
    }

    @Test
    fun unreachableServerIsSkippedAfterThreeFailures() {
        val keys = (0 until 8).map { Triple(12, 2449 + it, 1666) }
        val t = FakeTransport { url -> if (url.contains("/v1/terrain-tiles/")) throw HostUnreachableException("offline") else ok(3.0) }
        using(t) {
            val source = tiles()
            for (key in keys) source.heights(key.first, key.second, key.third)
            assertEquals(3, t.count("/v1/terrain-tiles/"))
            assertEquals(8, t.count("amazonaws"))
            val f = source.prefetch(keys, emptyList())
            assertNotNull(f)
            assertFalse(f!!.complete)
        }
    }

    @Test
    fun zoomsTheServerDoesNotServeComeFromAws() {
        val t = FakeTransport { ok(5.0) }
        using(t) { tiles().heights(7, 76, 52) }
        assertEquals(listOf("https://s3.amazonaws.com/elevation-tiles-prod/terrarium/7/76/52.png"), t.asked)
    }

    @Test
    fun otherTerrainVersionsAreDropped() {
        val old = File(dir, "netz-tiles/dem-server/v-old/12/1/1.png")
        val latest = File(dir, "netz-tiles/dem-server/latest/12/1/1.png")
        for (f in listOf(old, latest)) {
            f.parentFile!!.mkdirs()
            f.writeBytes(terrariumPng(1.0))
        }
        using(FakeTransport { ok(2.0) }) { tiles().heights(k.first, k.second, k.third) }
        TileMaintenance.awaitIdle()
        assertFalse(old.exists())
        assertFalse(latest.exists())
    }

    @Test
    fun imageryUrlAndDecoding() {
        val t = FakeTransport { FakeTransport.response(200, byteArrayOf(0xFF.toByte(), 0xD8.toByte())) }
        var premultiplied: Boolean? = null
        val decoder = TerrainTiles.TileDecoder { _, p -> premultiplied = p; IntArray(65536) { 0xFF336699.toInt() } }
        using(t) {
            val source = tiles(decoder = decoder)
            val p = source.imagery(13, 4898, 3332)
            assertNotNull(p)
            assertEquals(TerrainTiles.colourAt(packColours(tiles(), intArrayOf(0xFF336699.toInt())), 0), TerrainTiles.colourAt(p!!, 0))
            assertEquals(true, premultiplied)
            assertEquals(listOf("https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless_3857/default/g/13/3332/4898.jpg"), t.asked)
            assertNull("no imagery finer than zoom 13", source.imagery(14, 1, 1))
            // iOS: "no decoder, no imagery"; here a decoder that cannot read the bytes
            assertNull("an undecodable image is no imagery", tiles(decoder = { _, _ -> null }).imagery(13, 1, 1))
        }
    }

    @Test
    fun groundHeightReadsItsPixel() {
        val t = FakeTransport { ok(754.5) }
        val g = using(t) { tiles().groundHeight(31.778, 35.235) }
        assertEquals(754.5, g!!, 0.0)
        assertEquals(listOf("$server/v1/terrain-tiles/14/9795/6665.png?v=abc_def"), t.asked)
    }

    // ---- helpers ----

    /**
     * A damaged or empty height tile of the server's, or one with an impossible height, isn't believed: AWS's is used, and its own
     * empty pixels aren't taken for the sea (the website's ground-height.test.mjs).
     */
    @Test
    fun aPixelWithNoHeightIsNotTheGround() {
        val bad = listOf("broken" to "broken".toByteArray(), "too small" to pixelPng(0xFF802A00.toInt(), 1), "not opaque" to pixelPng(0x00800000),
            "empty" to pixelPng(0xFF000000.toInt()), "too high" to pixelPng(0xFFFFFFFF.toInt()))
        bad.forEachIndexed { n, (what, body) ->
            val lat = 31.0 + n // another tile each time (decoded tiles are kept in memory)
            val aws = FakeTransport { url -> if (url.contains("/v1/terrain-tiles/")) FakeTransport.response(200, body) else ok(42.5) }
            val g = using(aws) { tiles().ground(lat, 35.235) }
            assertEquals(what, 42.5, g!!.metres, 0.0)
            assertFalse(what, g.fromServer)
            val neither = FakeTransport { FakeTransport.response(200, body) }
            assertNull(what, using(neither) { tiles(key = "other").ground(lat + 10, 35.235) })
        }
        // land below sea level is kept
        val low = FakeTransport { url -> if (url.contains("/v1/terrain-tiles/")) ok(-430.5) else ok(1.0) }
        val deadSea = using(low) { tiles().ground(31.2, 35.36) }
        assertEquals(-430.5, deadSea!!.metres, 0.0)
        assertTrue(deadSea.fromServer)
    }

    /** A tile of one ARGB pixel. */
    private fun pixelPng(argb: Int, side: Int = 256): ByteArray {
        val img = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until side) for (x in 0 until side) img.setRGB(x, y, argb)
        return ByteArrayOutputStream().also { check(ImageIO.write(img, "png", it)) }.toByteArray()
    }

    private fun ok(m: Double) = FakeTransport.response(200, terrariumPng(m))

    private fun notFound(pending: Boolean) =
        FakeTransport.response(404, if (pending) """{"error":"not built","pending":true}""" else """{"error":"no data"}""")

    /** packColours is private: through reflection (as NetzTest.packedTiles). */
    private fun packColours(tiles: TerrainTiles, px: IntArray): ShortArray {
        val m = TerrainTiles::class.java.getDeclaredMethod("packColours", IntArray::class.java).also { it.isAccessible = true }
        return m.invoke(tiles, px) as ShortArray
    }

    companion object {
        /** A Terrarium PNG of one height: h = R*256 + G + B/256 - 32768, RGB. */
        fun terrariumPng(m: Double): ByteArray {
            val v = m + 32768
            val r = (v / 256).toInt()
            val g = v.toInt() % 256
            val b = floor((v - floor(v)) * 256).toInt()
            val img = BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB)
            val rgb = (r shl 16) or (g shl 8) or b
            for (y in 0 until 256) for (x in 0 until 256) img.setRGB(x, y, rgb)
            val out = ByteArrayOutputStream()
            check(ImageIO.write(img, "png", out))
            return out.toByteArray()
        }
    }
}
