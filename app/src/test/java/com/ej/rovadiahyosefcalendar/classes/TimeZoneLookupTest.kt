package com.ej.rovadiahyosefcalendar.classes

import com.esri.core.geometry.Point
import com.github.luben.zstd.ZstdInputStream
import net.iakovlev.timeshape.TimeZoneEngine
import net.iakovlev.timeshape.proto.Geojson
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.time.ZoneId
import java.util.Random

/** The lookup answers as Timeshape's own engine, which holds the whole world in memory, does. */
class TimeZoneLookupTest {
    private fun borders() = TarArchiveInputStream(ZstdInputStream(TimeZoneEngine::class.java.getResourceAsStream("/data.tar.zstd")!!).buffered())

    @Test
    fun boxesAreThoseOfTheBorders() {
        val table = ByteArrayOutputStream()
        val files = ArrayList<Geojson.Feature>()
        borders().use { borders -> while (borders.nextEntry != null) files.add(Geojson.Feature.parseFrom(borders.readBytes())) }
        DataOutputStream(table).run {
            writeInt(files.size)
            for (file in files) {
                val polygons = file.geometry.let { if (it.hasPolygon()) listOf(it.polygon) else it.multiPolygon.coordinatesList }
                writeUTF(file.getProperties(0).valueString)
                writeInt(polygons.size)
                for (polygon in polygons) {
                    val positions = polygon.coordinatesList.flatMap { it.coordinatesList }
                    writeFloat(positions.minOf { it.lon })
                    writeFloat(positions.minOf { it.lat })
                    writeFloat(positions.maxOf { it.lon })
                    writeFloat(positions.maxOf { it.lat })
                }
            }
        }
        val made = File("build/time-zone-boxes.bin").apply { parentFile!!.mkdirs(); writeBytes(table.toByteArray()) }
        val shipped = TimeZoneLookup::class.java.getResourceAsStream(TimeZoneLookup.BOXES)?.use { it.readBytes() }
        assertArrayEquals("Timeshape's borders changed: copy ${made.absolutePath} to app/src/main/resources", table.toByteArray(), shipped)
    }

    @Test
    fun knownPlaces() {
        val places = listOf(Point(-74.006, 40.7128), Point(35.2137, 31.7683), Point(-0.1276, 51.5072), Point(151.2093, -33.8688))
        val zones = borders().use { TimeZoneLookup.zonesAt(it, places) }
        assertEquals(listOf("America/New_York", "Asia/Jerusalem", "Europe/London", "Australia/Sydney").map { listOf(ZoneId.of(it)) }, zones)
    }

    @Test
    fun sameZonesInTheSameOrderAsTheEngine() {
        val random = Random(7)
        val places = ArrayList<Point>()
        borders().use { borders ->
            while (borders.nextEntry != null) {// on each zone's border, and at growing distances from it
                val geometry = Geojson.Feature.parseFrom(borders.readBytes()).geometry
                val polygons = if (geometry.hasPolygon()) listOf(geometry.polygon) else geometry.multiPolygon.coordinatesList
                for (distance in doubleArrayOf(0.0, 1e-9, 1e-3, 0.05)) {
                    val ring = polygons[random.nextInt(polygons.size)].coordinatesList.let { it[random.nextInt(it.size)] }.coordinatesList
                    val corner = ring[random.nextInt(ring.size)]
                    places.add(Point((corner.lon + (random.nextDouble() * 2 - 1) * distance).coerceIn(-180.0, 180.0),
                        (corner.lat + (random.nextDouble() * 2 - 1) * distance).coerceIn(-90.0, 90.0)))
                }
            }
        }
        repeat(500) { places.add(Point(random.nextDouble() * 360 - 180, random.nextDouble() * 180 - 90)) }

        val zones = borders().use { TimeZoneLookup.zonesAt(it, places) }
        val engine = TimeZoneEngine.initialize()
        for ((i, place) in places.withIndex()) {
            assertEquals("${place.y}, ${place.x}", engine.queryAll(place.y, place.x), zones[i])
        }
        assertTrue("places several zones claim", zones.count { it.size > 1 } > 100)
    }
}
