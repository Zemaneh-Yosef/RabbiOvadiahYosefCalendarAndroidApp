package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonClient.RawHorizon
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonClient.RawPoint
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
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
        b.putInt(CHECKED_FROM - 4, checksum(b))
        b.array()
    } catch (_: NotExact) {
        null
    }

    /** Of everything from [CHECKED_FROM] on. */
    private fun checksum(b: ByteBuffer): Int = CRC32().apply { update(b.duplicate().also { it.position(CHECKED_FROM) }) }.value.toInt()

    /** Windows, where the unit tests also run, doesn't let a file be replaced while it is read in place. */
    internal var inPlace = File.separatorChar != '\\'

    /**
     * The horizon packed in a file ([unpack]), read in place: its directions stay in the file, and the system brings in the parts that are
     * read and drops them when memory runs low, so they take none of the app's heap. The file must only ever be replaced by another
     * ([RefractionRepository.writeFile]), never written to: one replaced or deleted stays readable here until nothing uses it.
     */
    fun open(f: File): RawHorizon? = unpack(
        if (inPlace) FileInputStream(f).use { s -> s.channel.use { it.map(FileChannel.MapMode.READ_ONLY, 0, it.size()) } } else ByteBuffer.wrap(f.readBytes()))

    /**
     * The three tables of integers, in the bytes themselves: where each starts, as positions in [b]. Only absolute reads, so that
     * several threads can read at once.
     */
    private class Tables(private val b: ByteBuffer, private val startsAt: Int, private val pairsAt: Int, private val entriesAt: Int) {
        fun entry(e: Int, k: Int) = b.getInt(entriesAt + 4 * (e * ENTRY_INTS + k))
        fun start(id: Int) = b.getInt(startsAt + 4 * id)
        fun pair(i: Int) = b.getInt(pairsAt + 4 * i)

        fun point(e: Int): DemHorizonPoint {
            val floor = entry(e, 3); val alternates = entry(e, 4); val base = entry(e, 5)
            return DemHorizonPoint(value(entry(e, 0)), value(entry(e, 1)), value(entry(e, 2)), if (alternates < 0) emptyList() else Pairs(this, alternates),
                if (floor == NONE) null else value(floor), if (base < 0) null else Pairs(this, base))
        }
    }

    /** A list of (distance km, height m) pairs, each made as it is read. */
    private class Pairs(private val t: Tables, id: Int) : AbstractList<DoubleArray>(), RandomAccess {
        private val from = t.start(id)
        override val size = (t.start(id + 1) - from) / 2
        override fun get(index: Int): DoubleArray {
            if (index !in 0 until size) throw IndexOutOfBoundsException("$index of $size")
            return doubleArrayOf(value(t.pair(from + 2 * index)), value(t.pair(from + 2 * index + 1)))
        }
    }

    /**
     * A profile's directions, each made as it is read (as objects a city's took 20 to 40 MB). [hold] copies some of them to memory, for the
     * days that are read over and over; the rest are always there too.
     */
    internal class Directions private constructor(private val t: Tables, private val from: Int, override val size: Int) : AbstractList<HorizonPoint>(), RandomAccess {
        private class Held(val t: Tables, val lo: Int, val hi: Int)
        @Volatile private var held: Held? = null
        /** How many of the directions are in memory (tests). */
        internal val heldCount get() = held?.let { it.hi - it.lo } ?: 0

        override fun get(index: Int): HorizonPoint {
            if (index !in 0 until size) throw IndexOutOfBoundsException("$index of $size")
            val h = held
            return if (h != null && index >= h.lo && index < h.hi) h.t.point(index - h.lo) else t.point(from + index)
        }

        // HorizonProfile's summaries, straight from the numbers
        fun azimuthDeg(index: Int): Double = value(t.entry(from + index, 0))

        fun lowestTerrainM(): Double {
            var low = Double.POSITIVE_INFINITY
            for (e in from until from + size) low = minOf(low, value(t.entry(e, 2)))
            return low
        }

        fun floors(): HorizonProfile.Floors {
            var n = 0
            var low = Double.POSITIVE_INFINITY
            for (e in from until from + size) { val f = t.entry(e, 3); if (f != NONE) { n++; low = minOf(low, value(f)) } }
            return HorizonProfile.Floors(n, low)
        }

        /** The distance (km) and height (m) of every direction's terrain, its alternates' too. */
        fun forEachPlace(take: (Double, Double) -> Unit) {
            for (e in from until from + size) {
                take(value(t.entry(e, 1)), value(t.entry(e, 2)))
                val alternates = t.entry(e, 4)
                if (alternates >= 0) for (i in t.start(alternates) until t.start(alternates + 1) step 2) take(value(t.pair(i)), value(t.pair(i + 1)))
            }
        }

        /** Keeps the directions from one azimuth to another (degrees) in memory, and no others. */
        fun hold(fromDeg: Double, toDeg: Double) {
            var lo = -1; var hi = -1
            for (i in 0 until size) if (value(t.entry(from + i, 0)) in fromDeg..toDeg) { if (lo < 0) lo = i; hi = i + 1 }
            if (lo < 0) { held = null; return }
            val starts = Ints(64).apply { add(0) }; val pairs = Ints(256); val entries = Ints(ENTRY_INTS * (hi - lo))
            val ids = HashMap<Int, Int>()
            fun own(id: Int) = if (id < 0) id else ids.getOrPut(id) {
                for (p in t.start(id) until t.start(id + 1)) pairs.add(t.pair(p))
                starts.add(pairs.n)
                starts.n - 2
            }
            for (i in lo until hi) for (k in 0 until ENTRY_INTS) t.entry(from + i, k).let { entries.add(if (k < 4) it else own(it)) }
            val b = ByteBuffer.allocate(4 * (starts.n + pairs.n + entries.n)).order(ByteOrder.LITTLE_ENDIAN)
            starts.put(b); pairs.put(b); entries.put(b)
            held = Held(Tables(b, 0, 4 * starts.n, 4 * (starts.n + pairs.n)), lo, hi)
        }

        companion object {
            fun of(tables: Any, from: Int, size: Int) = Directions(tables as Tables, from, size)
        }
    }

    /** [unpack] for bytes in memory. */
    fun unpack(bytes: ByteArray): RawHorizon? = unpack(ByteBuffer.wrap(bytes))

    /**
     * The horizon packed in these bytes, its [RawHorizon.built] set reading them in place; null when they are damaged or of another version.
     * [RawHorizon.points] then holds only where the vantage points are: their profiles were checked before they were stored
     * ([AtmosphereGuard.horizonProblem]), and the checksum says they are still the same.
     */
    private fun unpack(bytes: ByteBuffer): RawHorizon? {
        if (bytes.limit() < CHECKED_FROM + 4 * HEADER_INTS + 8) return null
        val b = bytes.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        if (b.getInt() != MAGIC || b.getInt() != VERSION || b.getInt() != checksum(b)) return null
        val metaSize = b.getInt(); val pointsSize = b.getInt(); val pointCount = b.getInt()
        val startCount = b.getInt(); val pairCount = b.getInt(); b.getInt()// the number of entry integers
        val hash = b.getLong()
        val meta = JSONObject(String(ByteArray(metaSize).also { b.get(it) }, Charsets.UTF_8))
        val o = java.io.DataInputStream(java.io.ByteArrayInputStream(ByteArray(pointsSize).also { b.get(it) }))
        val startsAt = b.position()
        val pairsAt = startsAt + 4 * startCount
        val tables = Tables(b, startsAt, pairsAt, pairsAt + 4 * pairCount)
        var e = 0
        fun profile(): HorizonProfile? {
            val n = o.readInt()
            if (n < 0) return null
            return HorizonProfile(Directions.of(tables, e, n)).also { e += n }
        }
        val points = List(pointCount) {
            val lat = o.readDouble(); val lon = o.readDouble(); val ground = o.readDouble(); val height = o.readDouble()
            val wins = HashMap<SolarEvent, List<DoubleArray>>()
            repeat(o.readInt()) { val ev = SolarEvent.entries[o.readInt()]; wins[ev] = List(o.readInt()) { doubleArrayOf(o.readDouble(), o.readDouble()) } }
            HorizonSetPoint(lat, lon, ground, height, profile(), profile(), wins)
        }
        return RawHorizon(meta, points.map { RawPoint(it.lat, it.lon, it.ground, it.height, null, null, null) }, null,
            HorizonClient.setOf(meta, points, hash).also { set -> set.fromFile = points.mapNotNull { it.sunrise?.points as? Directions } })
    }
}
