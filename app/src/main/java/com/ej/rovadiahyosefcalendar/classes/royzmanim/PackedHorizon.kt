package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonClient.RawHorizon
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonClient.RawPoint
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

/**
 * A terrain horizon as it is stored: the server's numbers in fixed-size integers instead of JSON text, so that a launch of the app
 * has them before it draws its first list (a city's 10 MB of JSON took about 0.4 s to parse on a phone; this takes about 0.02 s).
 *
 * Nothing is rounded: the server sends its numbers with at most three decimals, so each is a whole number of thousandths, and a set
 * with a number that isn't is not packed ([pack] returns null; it is then stored as JSON). Equal lists of candidates, which
 * neighbouring directions often share, are written once.
 *
 * Little-endian: [MAGIC], [VERSION], the CRC-32 of everything after it, then the sizes and [HorizonSet.contentHash], the set's other members
 * (UTF-8 JSON), the points, and three tables of integers: where each list starts, the lists' pairs, and the profiles' entries.
 */
internal object PackedHorizon {
    private const val MAGIC = 0x4e5a485a// "ZHZN"
    /** Raise when the layout changes: files of another version are not read (the horizon is downloaded again). */
    private const val VERSION = 1
    /** Magic, version, checksum. */
    private const val CHECKED_FROM = 12
    /** Steps per unit: the server's numbers have at most three decimals. */
    private const val SCALE = 1000.0
    private const val NONE = Int.MIN_VALUE
    /** -0.0, which no whole number stands for. */
    private const val MINUS_ZERO = Int.MIN_VALUE + 1
    private const val ENTRY_INTS = 6
    private const val HEADER_INTS = 6

    private class NotExact : Exception()

    private fun step(v: Double): Int {
        val n = Math.round(v * SCALE)
        if (n == 0L && v.toRawBits() == (-0.0).toRawBits()) return MINUS_ZERO
        if (n <= MINUS_ZERO || n > Int.MAX_VALUE || n / SCALE != v) throw NotExact()
        return n.toInt()
    }

    private fun value(n: Int): Double = if (n == MINUS_ZERO) -0.0 else n / SCALE

    private class Ints(size: Int = 1024) {
        var a = IntArray(size)
        var n = 0
        fun add(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
        fun put(b: ByteBuffer) { b.asIntBuffer().put(a, 0, n); b.position(b.position() + 4 * n) }
    }

    /** The bytes to store, or null when the set has a number (or a measured point) this format can't hold exactly. */
    fun pack(meta: JSONObject, set: HorizonSet): ByteArray? = try {
        val starts = Ints().apply { add(0) }
        val pairs = Ints()
        val ids = HashMap<Int, Ints>()// content hash -> the lists with it
        fun listId(l: List<DoubleArray>?): Int {
            if (l == null) return -1
            val from = pairs.n
            var hash = 1
            for (p in l) for (k in 0..1) { val s = step(p[k]); pairs.add(s); hash = hash * 31 + s }
            val same = ids.getOrPut(hash) { Ints(1) }
            for (i in 0 until same.n) {
                val id = same.a[i]
                val at = starts.a[id]
                if (starts.a[id + 1] - at == pairs.n - from && (0 until pairs.n - from).all { pairs.a[at + it] == pairs.a[from + it] }) { pairs.n = from; return id }
            }
            starts.add(pairs.n)
            return (starts.n - 2).also { same.add(it) }
        }
        val entries = Ints(1 shl 16)
        val out = java.io.ByteArrayOutputStream()
        val o = java.io.DataOutputStream(out)
        for (p in set.points) {
            for (v in doubleArrayOf(p.lat, p.lon, p.ground, p.height)) o.writeDouble(v)
            o.writeInt(p.wins.size)
            for ((ev, windows) in p.wins) {
                o.writeInt(ev.ordinal)
                o.writeInt(windows.size)
                for (w in windows) { o.writeDouble(w[0]); o.writeDouble(w[1]) }
            }
            for (profile in arrayOf(p.sunrise, p.sunset)) {
                o.writeInt(profile?.points?.size ?: -1)
                for (q in profile?.points ?: continue) {
                    if (q !is DemHorizonPoint) throw NotExact()
                    entries.add(step(q.azimuthDeg)); entries.add(step(q.distanceKm)); entries.add(step(q.heightM))
                    entries.add(q.floorM?.let { step(it) } ?: NONE)
                    entries.add(if (q.alternates.isEmpty()) -1 else listId(q.alternates))
                    entries.add(listId(q.baseCandidates))
                }
            }
        }
        val points = out.toByteArray()
        val metaBytes = meta.toString().toByteArray(Charsets.UTF_8)
        val b = ByteBuffer.allocate(CHECKED_FROM + 4 * HEADER_INTS + 8 + metaBytes.size + points.size + 4 * (starts.n + pairs.n + entries.n)).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(MAGIC).putInt(VERSION).putInt(0)
        b.putInt(metaBytes.size).putInt(points.size).putInt(set.points.size).putInt(starts.n).putInt(pairs.n).putInt(entries.n)
        b.putLong(set.contentHash).put(metaBytes).put(points)
        starts.put(b); pairs.put(b); entries.put(b)
        b.putInt(CHECKED_FROM - 4, checksum(b.array()))
        b.array()
    } catch (_: NotExact) {
        null
    }

    private fun checksum(bytes: ByteArray): Int = CRC32().apply { update(bytes, CHECKED_FROM, bytes.size - CHECKED_FROM) }.value.toInt()

    /**
     * The horizon packed in these bytes, its [RawHorizon.built] set ready; null when they are damaged or of another version.
     * [RawHorizon.points] then holds only where the vantage points are: their profiles were checked before they were stored
     * ([AtmosphereGuard.horizonProblem]), and the checksum says they are still the same.
     */
    fun unpack(bytes: ByteArray): RawHorizon? {
        if (bytes.size < CHECKED_FROM + 4 * HEADER_INTS + 8) return null
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (b.getInt() != MAGIC || b.getInt() != VERSION || b.getInt() != checksum(bytes)) return null
        val metaSize = b.getInt(); val pointsSize = b.getInt(); val pointCount = b.getInt()
        val startCount = b.getInt(); val pairCount = b.getInt(); val entryCount = b.getInt()
        val hash = b.getLong()
        val meta = JSONObject(String(bytes, b.position(), metaSize, Charsets.UTF_8))
        val o = java.io.DataInputStream(java.io.ByteArrayInputStream(bytes, b.position() + metaSize, pointsSize))
        b.position(b.position() + metaSize + pointsSize)
        val ints = b.slice().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
        fun table(n: Int) = IntArray(n).also { ints.get(it) }
        val starts = table(startCount); val pairs = table(pairCount); val entries = table(entryCount)
        val lists = Array<List<DoubleArray>>(startCount - 1) { id ->
            val list = ArrayList<DoubleArray>((starts[id + 1] - starts[id]) / 2)
            for (i in starts[id] until starts[id + 1] step 2) list.add(doubleArrayOf(value(pairs[i]), value(pairs[i + 1])))
            list
        }
        var e = 0
        fun profile(): HorizonProfile? {
            val n = o.readInt()
            if (n < 0) return null
            val list = ArrayList<HorizonPoint>(n)
            repeat(n) {
                val floor = entries[e + 3]; val alternates = entries[e + 4]; val base = entries[e + 5]
                list.add(DemHorizonPoint(value(entries[e]), value(entries[e + 1]), value(entries[e + 2]),
                    if (alternates < 0) emptyList() else lists[alternates], if (floor == NONE) null else value(floor), if (base < 0) null else lists[base]))
                e += ENTRY_INTS
            }
            return HorizonProfile(list)
        }
        val points = List(pointCount) {
            val lat = o.readDouble(); val lon = o.readDouble(); val ground = o.readDouble(); val height = o.readDouble()
            val wins = HashMap<SolarEvent, List<DoubleArray>>()
            repeat(o.readInt()) { val ev = SolarEvent.entries[o.readInt()]; wins[ev] = List(o.readInt()) { doubleArrayOf(o.readDouble(), o.readDouble()) } }
            HorizonSetPoint(lat, lon, ground, height, profile(), profile(), wins)
        }
        return RawHorizon(meta, points.map { RawPoint(it.lat, it.lon, it.ground, it.height, null, null, null) }, null, HorizonClient.setOf(meta, points, hash))
    }
}
