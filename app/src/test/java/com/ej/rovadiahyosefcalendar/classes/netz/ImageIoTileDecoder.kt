package com.ej.rovadiahyosefcalendar.classes.netz

import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/**
 * A pure-JVM [TerrainTiles.TileDecoder] on javax.imageio (the device's decodes with BitmapFactory): PNG / JPEG to 256x256 ARGB,
 * row-major, rows north to south. Not 256x256 (or not an image): null. [premultiplied]: colour scaled by alpha, as Android's
 * Bitmap does with inPremultiplied (the DEM tiles are decoded without it: their values are the data).
 */
object ImageIoTileDecoder : TerrainTiles.TileDecoder {
    override fun decode(bytes: ByteArray, premultiplied: Boolean): IntArray? {
        val img = try { ImageIO.read(ByteArrayInputStream(bytes)) } catch (e: Exception) { null } ?: return null
        val n = TerrainTiles.TILE
        if (img.width != n || img.height != n) return null
        val px = img.getRGB(0, 0, n, n, null, 0, n)
        if (premultiplied) for (i in px.indices) {
            val c = px[i]
            val a = c ushr 24
            if (a == 0xFF) continue
            fun ch(s: Int) = ((((c shr s) and 0xFF) * a + 127) / 255) shl s
            px[i] = (a shl 24) or ch(16) or ch(8) or ch(0)
        }
        return px
    }
}
