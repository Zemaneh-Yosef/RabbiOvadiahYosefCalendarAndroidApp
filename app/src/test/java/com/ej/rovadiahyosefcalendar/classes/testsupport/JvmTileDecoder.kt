package com.ej.rovadiahyosefcalendar.classes.testsupport

import com.ej.rovadiahyosefcalendar.classes.netz.TerrainTiles
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** Decodes tile images with the JDK's ImageIO, for [TerrainTiles] in a plain JVM (the app's is Android's BitmapFactory). */
object JvmTileDecoder : TerrainTiles.TileDecoder {
    override fun decode(bytes: ByteArray, premultiplied: Boolean): IntArray? {
        val img = ImageIO.read(ByteArrayInputStream(bytes)) ?: return null
        if (img.width != 256 || img.height != 256) return null
        return img.getRGB(0, 0, 256, 256, null, 0, 256)
    }
}
