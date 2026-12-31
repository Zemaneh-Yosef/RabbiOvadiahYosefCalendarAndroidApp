package com.ej.rovadiahyosefcalendar.classes

import com.esri.core.geometry.Envelope2D
import com.esri.core.geometry.OperatorIntersects
import com.esri.core.geometry.Point
import com.esri.core.geometry.Polygon
import com.esri.core.geometry.QuadTree
import com.esri.core.geometry.SpatialReference
import com.github.luben.zstd.ZstdInputStream
import com.google.protobuf.CodedInputStream
import com.google.protobuf.WireFormat
import net.iakovlev.timeshape.TimeZoneEngine
import net.iakovlev.timeshape.proto.Geojson
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.time.DateTimeException
import java.time.ZoneId
import java.util.BitSet
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * The time zones of a place, from the borders Timeshape ships.
 *
 * Timeshape's own engine turns every border in the world into objects and keeps them (over 200 MB, more than some phones give an app).
 * This reads from the same file only the borders around the place, and keeps only the answer. Which those are comes from a table of the
 * box around every border, [BOXES], as working the boxes out means reading millions of positions. The test of a place against a border, and the order of the
 * zones where several claim a place, are those of [TimeZoneEngine.queryAll]: the same geometry library decides both.
 */
object TimeZoneLookup {

    fun interface Callback {
        /** Runs on the lookup's thread. [zones] is null if the borders could not be read, and empty if no zone has the place. */
        fun onZones(zones: List<ZoneId>?)
    }

    private class Answer(val latitude: Double, val longitude: Double, val zones: List<ZoneId>)

    /** One lookup at a time; the thread ends when there are no more. */
    private val executor = ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, LinkedBlockingQueue()) { Thread(it, "TimeZoneLookup") }
        .apply { allowCoreThreadTimeOut(true) }

    /** The last answer, as several screens ask for the same place in a row. Only used on [executor]. */
    private var last: Answer? = null

    @JvmStatic
    fun find(latitude: Double, longitude: Double, callback: Callback) {
        executor.execute {
            val known = last?.takeIf { it.latitude == latitude && it.longitude == longitude }?.zones
            callback.onZones(known ?: try {
                openBorders().use { zonesAt(it, listOf(Point(longitude, latitude))).first() }
                    .also { last = Answer(latitude, longitude, it) }
            } catch (t: Throwable) {// also an OutOfMemoryError: the caller has the phone's own zone to fall back on
                t.printStackTrace()
                null
            })
        }
    }

    private fun openBorders(): TarArchiveInputStream {
        val file = TimeZoneEngine::class.java.getResourceAsStream("/data.tar.zstd") ?: throw EOFException("No time zone borders")
        return TarArchiveInputStream(ZstdInputStream(file).buffered())
    }

    /** The zones of each of [places] (x is the longitude), from one read of [borders]. */
    internal fun zonesAt(borders: TarArchiveInputStream, places: List<Point>): List<List<ZoneId>> {
        val search = Search(places)
        var bytes = ByteArray(0)
        for ((zone, polygons) in search.wanted.withIndex()) {// a file of borders for each zone, in the table's order
            val entry = borders.nextEntry ?: throw EOFException("Time zone borders cut short")
            if (polygons.isEmpty) continue
            val size = entry.size.toInt()
            if (bytes.size < size) {
                bytes = ByteArray(size)
            }
            borders.readFully(bytes, size)
            search.testZone(zone, bytes, size)
        }
        return search.zones()
    }

    private fun InputStream.readFully(bytes: ByteArray, size: Int) {
        var read = 0
        while (read < size) {
            val count = read(bytes, read, size - read)
            if (count < 0) throw EOFException("Time zone borders cut short")
            read += count
        }
    }

    /** A polygon of a border: the zone, and the polygon's place in the zone's file. */
    private class Part(val zone: ZoneId, val file: Int, val number: Int, val box: Envelope2D)

    private class Search(private val places: List<Point>) {
        private val wgs84 = SpatialReference.create(4326)
        private val intersects = OperatorIntersects.local()

        // Timeshape's index: the order it gives the zones of a place in depends on every polygon that went in, so all their boxes go in here too
        private val index = QuadTree(Envelope2D(-180.0, -90.0, 180.0, 90.0), 8)
        private val parts = ArrayList<Part>()
        private val firstPartOfFile = ArrayList<Int>()
        private val partsOfPlace = List(places.size) { BitSet() }

        /** For each zone's file, the numbers of the polygons whose box has one of the places. Nothing after the last file with any. */
        val wanted: List<BitSet>

        init {
            val wanted = ArrayList<BitSet>()
            val table = TimeZoneLookup::class.java.getResourceAsStream(BOXES) ?: throw EOFException("No time zone boxes")
            DataInputStream(table.buffered()).use { boxes ->
                repeat(boxes.readInt()) { file ->
                    val zone = try {
                        ZoneId.of(boxes.readUTF())
                    } catch (_: DateTimeException) {
                        null// a zone newer than this phone's list of them, which Timeshape leaves out too
                    }
                    firstPartOfFile.add(parts.size)
                    wanted.add(BitSet())
                    repeat(boxes.readInt()) { number ->
                        val box = Envelope2D(boxes.readFloat().toDouble(), boxes.readFloat().toDouble(), boxes.readFloat().toDouble(), boxes.readFloat().toDouble())
                        if (zone != null) {
                            index.insert(parts.size, box)
                            parts.add(Part(zone, file, number, box))
                            if (places.any { box.contains(it.x, it.y) }) wanted[file].set(number)
                        }
                    }
                }
            }
            this.wanted = wanted.subList(0, wanted.indexOfLast { !it.isEmpty } + 1)
        }

        fun testZone(file: Int, bytes: ByteArray, size: Int) {
            var number = 0
            val feature = CodedInputStream.newInstance(bytes, 0, size)
            fun test(size: Int) {
                if (wanted[file][number]) {
                    testPolygon(firstPartOfFile[file] + number, readPolygon(bytes, feature.totalBytesRead, size))
                }
                feature.skipRawBytes(size)
                number++
            }
            feature.forEachField(Geojson.Feature.GEOMETRY_FIELD_NUMBER) {
                feature.forEachField(Geojson.Geometry.POLYGON_FIELD_NUMBER, Geojson.Geometry.MULTIPOLYGON_FIELD_NUMBER) { field, size ->
                    if (field == Geojson.Geometry.POLYGON_FIELD_NUMBER) test(size)
                    else feature.forEachField(Geojson.MultiPolygon.COORDINATES_FIELD_NUMBER) { test(it) }
                }
            }
        }

        private fun testPolygon(part: Int, border: Polygon) {
            for ((i, place) in places.withIndex()) {
                if (parts[part].box.contains(place.x, place.y) && intersects.execute(border, place, wgs84, null)) {
                    partsOfPlace[i].set(part)
                }
            }
        }

        private fun readPolygon(bytes: ByteArray, start: Int, size: Int) = Polygon().apply {
            forEachPosition(bytes, start, size) { first, longitude, latitude ->
                if (first) startPath(longitude.toDouble(), latitude.toDouble()) else lineTo(longitude.toDouble(), latitude.toDouble())
            }
        }

        fun zones(): List<List<ZoneId>> = places.mapIndexed { i, place ->
            val zones = ArrayList<ZoneId>(2)
            val found = index.getIterator(place, 0.0)
            var element = found.next()
            while (element >= 0) {
                val part = index.getElement(element)
                if (partsOfPlace[i][part]) {
                    zones.add(parts[part].zone)
                }
                element = found.next()
            }
            zones
        }
    }

    /**
     * Reads a Geojson.Polygon straight from its bytes: [action] gets whether a position starts a ring, its longitude and its latitude.
     * A border can have over 100,000, so nothing is called for each. Anything but rings of floats is an error, not skipped.
     */
    private inline fun forEachPosition(bytes: ByteArray, start: Int, size: Int, action: (Boolean, Float, Float) -> Unit) {
        val end = start + size
        var at = start
        while (at < end) {
            check(bytes[at++] == MESSAGE_1)
            var ringSize = 0
            var shift = 0
            do {
                val next = bytes[at++].toInt()
                ringSize = ringSize or ((next and 0x7f) shl shift)
                shift += 7
            } while (next < 0)
            val ringEnd = at + ringSize
            var first = true
            while (at < ringEnd) {
                check(bytes[at] == MESSAGE_1)
                val positionEnd = at + 2 + bytes[at + 1]// a position is under 128 bytes, so its size is one byte
                at += 2
                var longitude = 0f// a 0 is left out of the file
                var latitude = 0f
                while (at < positionEnd) {
                    val axis = bytes[at]
                    val value = Float.fromBits((bytes[at + 1].toInt() and 0xff) or ((bytes[at + 2].toInt() and 0xff) shl 8) or
                            ((bytes[at + 3].toInt() and 0xff) shl 16) or (bytes[at + 4].toInt() shl 24))
                    if (axis == FLOAT_1) longitude = value else { check(axis == FLOAT_2) ; latitude = value }
                    at += 5
                }
                action(first, longitude, latitude)
                first = false
            }
        }
    }

    // How a file of this kind marks field 1 when it is a message, and fields 1 and 2 when they are floats
    private const val MESSAGE_1: Byte = 0x0a
    private const val FLOAT_1: Byte = 0x0d
    private const val FLOAT_2: Byte = 0x15

    /** Calls [read] for each message up to the end of this one that is field [wanted] or [orWanted], with its field and size; it has to read all of it. */
    private inline fun CodedInputStream.forEachField(wanted: Int, orWanted: Int, read: (Int, Int) -> Unit) {
        while (true) {
            val tag = readTag()
            if (tag == 0) break
            val field = WireFormat.getTagFieldNumber(tag)
            if (field == wanted || field == orWanted) {
                val size = readRawVarint32()
                val outer = pushLimit(size)
                read(field, size)
                popLimit(outer)
            } else {
                skipField(tag)
            }
        }
    }

    private inline fun CodedInputStream.forEachField(wanted: Int, read: (Int) -> Unit) = forEachField(wanted, wanted) { _, size -> read(size) }

    /**
     * For each file of borders, in order: the zone, how many polygons it has, and the west, south, east and north of each.
     * TimeZoneLookupTest makes it, and fails when a new Timeshape needs a new one.
     */
    internal const val BOXES = "/time-zone-boxes.bin"
}
