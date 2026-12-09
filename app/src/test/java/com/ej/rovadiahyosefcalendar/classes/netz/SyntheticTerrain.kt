package com.ej.rovadiahyosefcalendar.classes.netz

import com.ej.rovadiahyosefcalendar.classes.royzmanim.HttpResponse
import java.io.File
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sinh

/**
 * Tiles made on the fly (the iOS tests' SyntheticTiles): a transport that answers every terrain tile request with the tile's
 * address and a decoder that turns an address into the Terrarium pixels of [pixelHeight] there, so [TerrainTiles] and the renderer
 * above it run their real code on terrain of any shape, offline. Imagery is answered with a 404 (none).
 */
class SyntheticTerrain(
    /** The height (m) of the pixel at [row], [col] of tile z/x/y. */
    private val pixelHeight: (z: Int, x: Int, y: Int, row: Int, col: Int) -> Double,
) {
    /** Terrain of a height function of the distance (m) from (lat, lon): the sea at 0, a ridge, ...; pixels at their centres. */
    constructor(lat: Double, lon: Double, height: (distM: Double) -> Double) : this({ z, x, y, row, col ->
        val n = (256L shl z).toDouble()
        val la = Math.toDegrees(atan(sinh(Math.PI * (1 - 2 * ((y * 256L + row) + 0.5) / n))))
        val lo = ((x * 256L + col) + 0.5) / n * 360 - 180
        val dy = Math.toRadians(la - lat) * EARTH_RADIUS_M
        val dx = Math.toRadians(lo - lon) * EARTH_RADIUS_M * cos(Math.toRadians(lat))
        height(Math.sqrt(dx * dx + dy * dy))
    })

    val transport = FakeTransport { url ->
        val m = ADDRESS.find(url)
        if (m == null || url.contains("eox.at")) HttpResponse(404, """{"error":"none"}""".toByteArray(), emptyMap())
        else HttpResponse(200, "${m.groupValues[1]}/${m.groupValues[2]}/${m.groupValues[3]}".toByteArray(), emptyMap())
    }

    val decoder = TerrainTiles.TileDecoder { bytes, _ ->
        val a = String(bytes).split('/').mapNotNull { it.toIntOrNull() }
        if (a.size != 3) null else IntArray(256 * 256) { i ->
            val v = pixelHeight(a[0], a[1], a[2], i / 256, i % 256) + 32768
            val r = (v / 256).toInt()
            val g = v.toInt() % 256
            val b = floor((v - floor(v)) * 256).toInt()
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    /** The height tiles asked for (z, x, y), each once. */
    val askedHeights: Set<Triple<Int, Int, Int>>
        get() = transport.asked.filter { !it.contains("eox.at") }.mapNotNull { url ->
            ADDRESS.find(url)?.let { Triple(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) }
        }.toSet()

    fun tiles(cacheDir: File, server: String = "https://synthetic.test", terrainKey: String? = null) =
        TerrainTiles(cacheDir, server, terrainKey, decoder)

    companion object {
        const val EARTH_RADIUS_M = 6371008.8
        private val ADDRESS = Regex("/(\\d+)/(\\d+)/(\\d+)\\.(?:png|jpg)")
    }
}
