package com.ej.rovadiahyosefcalendar.classes.netz

import android.graphics.Bitmap
import com.ej.rovadiahyosefcalendar.classes.royzmanim.DemHorizonPoint
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonProfile
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * What to look at. eyeM: eye height above sea level, or null = ground height under (lat, lon) + 1.8 m (the server's eye height, ChaiTables'). horizon: the server's
 * horizon from this point (its DEM points say how far the ridge is in each direction, so rays stop just past it and the tiles
 * behind it aren't downloaded); terrainKey: the terrain version that horizon was built from (see [TerrainTiles]).
 */
data class PanoramaView(
    val lat: Double, val lon: Double, val eyeM: Double?,
    val headingDeg: Double,     // azimuth at the image's horizontal centre (deg east of north)
    val centreAltDeg: Double,   // apparent altitude placed at y = horizonFraction * height
    val horizonFraction: Float, // e.g. 0.70f
    val hFovDeg: Double,
    val width: Int, val height: Int,
    val horizon: HorizonProfile? = null,
    val terrainKey: String? = null,
    /** The air at the sunrise: sets how far off the haze hides the terrain, how much and in what colour (see [SkyAir]). */
    val air: SkyAir = SkyAir.TYPICAL,
)

/**
 * The terrain spans a render painted, so the haze can be redrawn for other air ([PanoramaRenderer.retint]): per column, bottom
 * to top as painted, (top row, unhazed colour, sample index) in [data], column x's from [start][x] until [start][x + 1]
 * (counted in spans); [dist]: the samples' distances (m).
 */
class Spans internal constructor(internal val data: IntArray, internal val start: IntArray, internal val dist: DoubleArray)

/** A pixel position in a [Panorama] (px from its top-left corner). */
data class ScreenPoint(val x: Float, val y: Float)

/** Where a render's time went (ms), for the log: tracing the columns (both passes) and getting the tiles (disk or network). */
data class RenderTimes(val columnsMs: Long, val tilesMs: Long, val heightTiles: Int, val imageryTiles: Int, val cores: Int)

/**
 * A rendered terrain skyline plus the pinhole projection it was drawn with, so the caller can place
 * the sun (apparent altitude) in exactly the same frame.
 */
class Panorama(
    val view: PanoramaView,
    /** view.width x view.height ARGB pixels, row-major; sky pixels fully transparent. */
    pixels: IntArray,
    val skylineY: FloatArray,    // per column: y (px) of the top of the terrain; `height` where no terrain was hit
    val eyeM: Double,            // the eye height actually used
    /** All heights came from the server's terrain; false: some from AWS (the server slow or unreachable), worth redrawing. */
    val complete: Boolean = true,
    /** A quick rough picture (see [PanoramaRenderer.render]), shown until the real one is ready. */
    val preview: Boolean = false,
    val times: RenderTimes? = null,
    /** What [PanoramaRenderer.retint] needs to redraw the haze for other air without tracing again (null: not kept). */
    val spans: Spans? = null,
) {
    private val f = (view.width / 2.0) / tan(Math.toRadians(view.hFovDeg) / 2)

    // Only the renderer and JVM pixel tests need the array. Retinting uses spans, not the original pixels.
    internal var pendingPixels: IntArray? = pixels
        private set

    /** The synchronized lazy publishes one bitmap. Only relinquish its source after a successful copy. */
    val bitmap: Bitmap by lazy {
        Bitmap.createBitmap(checkNotNull(pendingPixels), view.width, view.height, Bitmap.Config.ARGB_8888)
            .also { pendingPixels = null }
    }

    /** The apparent altitude (degrees) of the drawn ridge toward [azDeg]; null outside the image or where no terrain was hit. */
    fun skylineAltAt(azDeg: Double): Double? {
        val p = project(azDeg, 0.0) ?: return null
        if (p.x < 0f || p.x > view.width) return null
        val y = skylineAt(p.x)
        if (y >= view.height - 0.5f) return null
        var daz = (azDeg - view.headingDeg) % 360.0
        if (daz > 180) daz -= 360 else if (daz <= -180) daz += 360
        val cy = view.horizonFraction * view.height + f * tan(Math.toRadians(view.centreAltDeg))
        return Math.toDegrees(atan((cy - y) * cos(Math.toRadians(daz)) / f))
    }

    /** Apparent az/alt (degrees) to pixel; null if behind the camera. */
    fun project(azDeg: Double, altDeg: Double): ScreenPoint? {
        var daz = (azDeg - view.headingDeg) % 360.0
        if (daz > 180) daz -= 360 else if (daz <= -180) daz += 360
        if (abs(daz) >= 89.0) return null
        val dr = Math.toRadians(daz)
        val x = view.width / 2.0 + f * tan(dr)
        val cy = view.horizonFraction * view.height + f * tan(Math.toRadians(view.centreAltDeg))
        val y = cy - f * tan(Math.toRadians(altDeg)) / cos(dr)
        if (!x.isFinite() || !y.isFinite()) return null
        return ScreenPoint(x.toFloat(), y.toFloat())
    }

    /** Azimuth (deg east of north) seen at pixel column [x]. */
    fun azimuthAt(x: Float): Double = view.headingDeg + Math.toDegrees(atan((x - view.width / 2.0) / f))

    /** Interpolated terrain top at [x], clamped to the image. */
    fun skylineAt(x: Float): Float {
        val t = (x - 0.5f).coerceIn(0f, (skylineY.size - 1).toFloat())
        val i = t.toInt()
        val j = min(i + 1, skylineY.size - 1)
        val a = t - i
        return skylineY[i] * (1 - a) + skylineY[j] * a
    }
}

/**
 * Voxel-space style renderer: per image column, march a ray over the heightmap from near to far and
 * paint each newly visible span with the satellite colour. Angles are *apparent* (standard refraction
 * k = 0.13 baked in) to match how the sun is drawn.
 */
object PanoramaRenderer {
    /** Mean Earth radius (m) and standard air's refraction coefficient the terrain is drawn with (also NetzScene.elevationAngle). */
    const val EARTH_RADIUS_M = 6371008.8
    const val REFRACTION_K = 0.13
    private const val MIN_D = 5.0
    private const val MAX_D = 150_000.0
    private const val EQ = 40075016.686
    private const val EARTH_R = 0xa8
    private const val EARTH_G = 0x9a
    private const val EARTH_B = 0x80
    private const val LN2 = 0.6931471805599453
    private const val TWO_PI = 2 * Math.PI
    /** The finest height zoom of a preview render. */
    private const val PREVIEW_ZOOM = 10
    /** The coarsest height zoom at the deciding ridge (z12: ~30 m pixels at 30 deg, the 1-arc-second data's spacing). */
    private const val RIDGE_ZOOM = 12
    /** Bands of columns per core in a render (see inBands). */
    private const val BANDS_PER_CORE = 4
    /** The ridge band starts this fraction of the nearest ridge point's distance out. */
    private const val RIDGE_BAND = 0.85

    /**
     * Null when no terrain could be had (offline, nothing cached) or when cancelled. [preview]: a quick rough picture to show
     * while the real one downloads: heights no finer than [PREVIEW_ZOOM] (a few dozen tiles), no satellite imagery.
     * [parallelism]: the cores the columns are shared out among (1: one thread, as a check that the picture is the same).
     */
    fun render(
        tiles: TerrainTiles, view: PanoramaView, preview: Boolean = false,
        parallelism: Int = Runtime.getRuntime().availableProcessors(), isCancelled: () -> Boolean = { false },
    ): Panorama? {
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0) return null
        val t0 = System.nanoTime() // clock-read-ok: a duration, for the log

        val lat0 = Math.toRadians(view.lat)
        val lon0 = Math.toRadians(view.lon)
        val sinLat = sin(lat0)
        val cosLat = cos(lat0)
        val f = (w / 2.0) / tan(Math.toRadians(view.hFovDeg) / 2)
        val hFovRad = Math.toRadians(view.hFovDeg)
        val headingR = Math.toRadians(view.headingDeg)
        val cy = view.horizonFraction * h + f * tan(Math.toRadians(view.centreAltDeg))

        // Sample distances are the same for every column, so precompute everything that depends only on d.
        var n = 0
        run { var d = MIN_D; while (d <= MAX_D) { n++; d = d * 1.006 + 2.0 } }
        val dist = DoubleArray(n)
        val sinD = DoubleArray(n)
        val cosD = DoubleArray(n)
        val curv = DoubleArray(n)
        val hazeI = IntArray(n)
        // the haze over the terrain follows the visibility of the day's air (typical: 63% of 0.75 at 45 km, blue-grey)
        val hazeScaleM = view.air.hazeScaleM
        val hazeMax = view.air.hazeMax
        val hazeColour = view.air.hazeColour
        val zH = IntArray(n)
        val zRidge = IntArray(n) // the zoom at the server's ridge (see ridgeFrom)
        val zI = IntArray(n)
        run {
            var d = MIN_D
            for (i in 0 until n) {
                dist[i] = d
                val dl = d / EARTH_RADIUS_M
                sinD[i] = sin(dl)
                cosD[i] = cos(dl)
                curv[i] = d * d * (1 - REFRACTION_K) / (2 * EARTH_RADIUS_M)
                hazeI[i] = (min(hazeMax, 1 - exp(-d / hazeScaleM)) * 256).toInt()
                val footprint = d * hFovRad / w
                val z = floor(ln(EQ * cosLat / (256 * footprint)) / LN2 + 0.5).toInt()
                zH[i] = z.coerceIn(8, if (preview) PREVIEW_ZOOM else 14)
                zRidge[i] = if (preview) zH[i] else max(z + 1, RIDGE_ZOOM).coerceIn(8, 14)
                zI[i] = z.coerceIn(8, TerrainTiles.MAX_IMAGERY_ZOOM)
                d = d * 1.006 + 2.0
            }
        }

        val ray = Ray(sinLat, cosLat, lon0)

        // How many samples each column marches: past the server's ridge in that direction nothing shows above it, so the ray
        // (and the tiles under it) can stop there; elsewhere it goes the whole way.
        // From ridgeFrom on, the ray is near the ridge that decides the sunrise: there the heights are read a zoom finer than
        // the pixels need (at least RIDGE_ZOOM, about the 1-arc-second data the server traces its far horizon over), so a peak
        // isn't smoothed away and the drawn ridge is the one the sunrise was computed over. The band is narrow: few more tiles.
        val reach = Reach.of(view.horizon)
        val samples = IntArray(w)
        val ridgeFrom = IntArray(w) { n }
        for (x in 0 until w) {
            val azDeg = Math.toDegrees(headingR + atan((x + 0.5 - w / 2.0) / f))
            samples[x] = min(n, sampleAt(dist, reach?.limitM(azDeg) ?: MAX_D) + 1)
            reach?.nearM(azDeg)?.let { ridgeFrom[x] = sampleAt(dist, it * RIDGE_BAND) }
        }

        // Pass 1: geometry only, to learn which tiles the rays touch. The columns are independent: they are shared out among the
        // cores in bands, each with its own ray and its own sets, merged after.
        val demSet = HashSet<Long>()
        val imgSet = HashSet<Long>()
        if (view.eyeM == null) {
            ray.atObserver()
            val m = 1 shl 14
            demSet.add(tk(14, (ray.xf * m).toInt(), (ray.yf * m).toInt()))
        }
        val touched = inBands(w, parallelism, isCancelled) { from, until ->
            val bandRay = Ray(sinLat, cosLat, lon0)
            val bandDem = HashSet<Long>()
            val bandImg = HashSet<Long>()
            for (x in from until until) {
                if (isCancelled()) break
                val u = (x + 0.5 - w / 2.0) / f
                val az = headingR + atan(u)
                val sa = sin(az)
                val ca = cos(az)
                var lastH = Long.MIN_VALUE
                var lastI = Long.MIN_VALUE
                for (i in 0 until samples[x]) {
                    bandRay.step(sa, ca, sinD[i], cosD[i])
                    val zh = if (i >= ridgeFrom[x]) zRidge[i] else zH[i]
                    val mh = 1 shl zh
                    val pxh = bandRay.xf * mh * 256.0
                    val pyh = bandRay.yf * mh * 256.0
                    val txLo = (pxh - 1).toInt() shr 8
                    val txHi = (pxh + 1).toInt() shr 8
                    val tyLo = (pyh - 1).toInt() shr 8
                    val tyHi = (pyh + 1).toInt() shr 8
                    val edge = txLo != txHi || tyLo != tyHi
                    val sigH = tk(zh, txLo, tyLo)
                    if (edge || sigH != lastH) {
                        lastH = sigH
                        bandDem.add(sigH)
                        if (edge) {
                            bandDem.add(tk(zh, txHi, tyLo)); bandDem.add(tk(zh, txLo, tyHi)); bandDem.add(tk(zh, txHi, tyHi))
                        }
                    }
                    if (preview) continue
                    val mi = 1 shl zI[i]
                    val sigI = tk(zI[i], (bandRay.xf * mi).toInt(), (bandRay.yf * mi).toInt())
                    if (sigI != lastI) {
                        lastI = sigI
                        bandImg.add(sigI)
                    }
                }
            }
            bandDem to bandImg
        } ?: return null
        for ((d, i) in touched) { demSet.addAll(d); imgSet.addAll(i) }

        val t1 = System.nanoTime() // clock-read-ok
        val fetched = tiles.prefetch(demSet.map(::untk), imgSet.map(::untk), isCancelled) ?: return null
        if (fetched.heights.isEmpty()) return null
        val field = Field(
            fetched.heights.mapKeysTo(HashMap()) { tk(it.key.first, it.key.second, it.key.third) },
            fetched.imagery.mapKeysTo(HashMap()) { tk(it.key.first, it.key.second, it.key.third) },
        )

        val t2 = System.nanoTime() // clock-read-ok
        val eye = view.eyeM ?: run {
            ray.atObserver()
            field.height(14, ray.xf, ray.yf) + 1.8
        }

        // Pass 2: march front to back with a y-buffer; in bands on all cores, as pass 1: each column writes only its own pixels,
        // and each band reads the tiles through its own Field (whose last-tile memory is per reader), so the picture is the
        // same whatever the cores' order.
        val pix = IntArray(w * h)
        val skyline = FloatArray(w)
        val counts = IntArray(w)
        val bandSpans = inBands(w, parallelism, isCancelled) { from, until ->
            val bandRay = Ray(sinLat, cosLat, lon0)
            val reader = field.reader()
            var spans = IntArray(3 * 64 * (until - from).coerceAtLeast(1))
            var k = 0
            for (x in from until until) {
                if (isCancelled()) break
                val u = (x + 0.5 - w / 2.0) / f
                val az = headingR + atan(u)
                val sa = sin(az)
                val ca = cos(az)
                val fs = f * sqrt(1 + u * u) // f / cos(daz)
                var yTopF = h.toFloat()
                var yTopI = h
                var below = 0 // colour of the last sample drawn (the bottom of the next span); 0 = none yet
                for (i in 0 until samples[x]) {
                    bandRay.step(sa, ca, sinD[i], cosD[i])
                    val zh = if (i >= ridgeFrom[x]) zRidge[i] else zH[i]
                    val hgt = reader.height(zh, bandRay.xf, bandRay.yf)
                    val y = cy - fs * ((hgt - eye - curv[i]) / dist[i])
                    if (y < yTopF) {
                        val top = if (y <= 0.0) 0 else ceil(y).toInt()
                        if (top < yTopI) {
                            val base = colour(reader, bandRay.xf, bandRay.yf, zh, zI[i], cosLat)
                            val c = haze(base, hazeI[i], hazeColour)
                            paint(pix, w, x, top, yTopI, c, below)
                            if (k + 3 > spans.size) spans = spans.copyOf(spans.size * 2)
                            spans[k++] = top; spans[k++] = base; spans[k++] = i
                            counts[x]++
                            below = c
                            yTopI = top
                        }
                        yTopF = y.toFloat()
                        if (yTopI <= 0) break
                    }
                }
                skyline[x] = max(0f, yTopF)
            }
            spans.copyOf(k)
        } ?: return null
        val start = IntArray(w + 1)
        for (x in 0 until w) start[x + 1] = start[x] + counts[x]
        val spanData = IntArray(3 * start[w])
        run { var at = 0; for (b in bandSpans) { b.copyInto(spanData, at); at += b.size } }

        val t3 = System.nanoTime() // clock-read-ok
        val times = RenderTimes((t1 - t0 + t3 - t2) / 1_000_000, (t2 - t1) / 1_000_000, demSet.size, imgSet.size, parallelism)
        return Panorama(view, pix, skyline, eye, fetched.complete && !preview, preview, times, Spans(spanData, start, dist))
    }

    /**
     * [p] as a render with [air] would draw it: the same terrain, its haze redrawn for the new air (the air sets only the haze),
     * without tracing or tiles: a few milliseconds. The pixels are exactly the full render's. Null if [p] kept no spans.
     */
    fun retint(p: Panorama, air: SkyAir): Panorama? {
        val s = p.spans ?: return null
        val w = p.view.width
        val h = p.view.height
        val hazeMax = air.hazeMax
        val hazeScaleM = air.hazeScaleM
        val hazeColour = air.hazeColour
        val hazeI = IntArray(s.dist.size) { (min(hazeMax, 1 - exp(-s.dist[it] / hazeScaleM)) * 256).toInt() }
        val pix = IntArray(w * h)
        for (x in 0 until w) {
            var yTopI = h
            var below = 0
            for (j in s.start[x] until s.start[x + 1]) {
                val top = s.data[3 * j]
                val c = haze(s.data[3 * j + 1], hazeI[s.data[3 * j + 2]], hazeColour)
                paint(pix, w, x, top, yTopI, c, below)
                below = c
                yTopI = top
            }
        }
        return Panorama(p.view.copy(air = air), pix, p.skylineY, p.eyeM, p.complete, p.preview, p.times, s)
    }

    /** Paints column [x] from [top] until [bottom] in [c], blended down to [below] (0: none) so near ground isn't flat bands. */
    private fun paint(pix: IntArray, w: Int, x: Int, top: Int, bottom: Int, c: Int, below: Int) {
        val span = bottom - top
        if (below == 0 || span < 3) for (r in top until bottom) pix[r * w + x] = c
        else for (r in top until bottom) pix[r * w + x] = lerp(c, below, ((r - top) * 256) / span)
    }

    /**
     * Runs [band] over the columns 0 until [w], shared out in contiguous bands among [parallelism] cores (a few bands a core,
     * so that a core done early takes another; 1: all the columns in one band, on this thread), and gives the bands' results in
     * order; null when [isCancelled] (a band stops at the next column when it is).
     */
    private fun <T> inBands(w: Int, parallelism: Int, isCancelled: () -> Boolean, band: (from: Int, until: Int) -> T): List<T>? {
        val n = if (parallelism <= 1) 1 else min(w, parallelism * BANDS_PER_CORE)
        val results = arrayOfNulls<Any?>(n)
        // on the Visuals pool, below the calculations' priority, so the calculations and the screen come first
        if (n > 1) Visuals.parallelFor(n) { b -> results[b] = band(w * b / n, w * (b + 1) / n) }
        else results[0] = band(0, w)
        if (isCancelled()) return null
        @Suppress("UNCHECKED_CAST")
        return results.toList() as List<T>
    }

    /** The index of the first sample at or beyond [m] metres ([dist] ascending). */
    private fun sampleAt(dist: DoubleArray, m: Double): Int {
        val k = java.util.Arrays.binarySearch(dist, m)
        return if (k < 0) -k - 1 else k
    }

    /** Satellite pixel (or a hillshaded earth tone when the imagery tile is missing), opaque, before the haze. */
    private fun colour(field: Field, xf: Double, yf: Double, zh: Int, zi: Int, cosLat: Double): Int {
        val c = field.image(zi, xf, yf)
        val r: Int
        val g: Int
        val b: Int
        // relief from the heights: light from the NW at 45 degrees, (east, north, up) = (-0.5, 0.5, 0.7071)
        val m = 256 shl zh
        val ix = floor(xf * m).toInt()
        val iy = floor(yf * m).toInt()
        val mpp = EQ * cosLat / m
        val dzdx = (field.pixel(zh, ix + 1, iy) - field.pixel(zh, ix - 1, iy)) / (2 * mpp)
        val dzdnorth = (field.pixel(zh, ix, iy - 1) - field.pixel(zh, ix, iy + 1)) / (2 * mpp)
        val dot = ((dzdx * 0.5 - dzdnorth * 0.5 + 0.7071) / sqrt(dzdx * dzdx + dzdnorth * dzdnorth + 1.0)).coerceIn(0.0, 1.0)
        if (c != 0) {
            // the imagery has its own shadows; a mild extra shade keeps slopes readable once the night darkens it
            val k = 0.8 + 0.3 * dot
            r = min(255, (((c shr 16) and 0xFF) * k).toInt()); g = min(255, (((c shr 8) and 0xFF) * k).toInt()); b = min(255, ((c and 0xFF) * k).toInt())
        } else {
            val k = 0.35 + 0.75 * dot
            r = min(255, (EARTH_R * k).toInt()); g = min(255, (EARTH_G * k).toInt()); b = min(255, (EARTH_B * k).toInt())
        }
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** [base] with the haze mixed in, [hazeI] / 256 of [hazeColour]. */
    private fun haze(base: Int, hazeI: Int, hazeColour: Int): Int {
        var r = (base shr 16) and 0xFF
        var g = (base shr 8) and 0xFF
        var b = base and 0xFF
        r += ((((hazeColour shr 16) and 0xFF) - r) * hazeI) shr 8
        g += ((((hazeColour shr 8) and 0xFF) - g) * hazeI) shr 8
        b += (((hazeColour and 0xFF) - b) * hazeI) shr 8
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** a + (b - a) * f / 256 per channel, opaque. */
    private fun lerp(a: Int, b: Int, f: Int): Int {
        fun ch(s: Int): Int {
            val x = (a shr s) and 0xFF
            return (x + ((((b shr s) and 0xFF) - x) * f shr 8)) shl s
        }
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }

    private fun tk(z: Int, x: Int, y: Int): Long {
        val n = 1 shl z
        return (z.toLong() shl 48) or ((x and (n - 1)).toLong() shl 24) or y.coerceIn(0, n - 1).toLong()
    }

    private fun untk(k: Long) = Triple((k ushr 48).toInt(), ((k ushr 24) and 0xFFFFFF).toInt(), (k and 0xFFFFFF).toInt())

    /**
     * The server horizon's ridge distance by azimuth (degrees), from its DEM points: the farther of the two points around a
     * direction (and of their alternates, the ridges other air would make the highest), with a margin for this renderer's own
     * refraction. Null (march the whole way) where the points are further apart than [MAX_GAP_DEG] or there are none.
     */
    private class Reach(private val az: DoubleArray, private val nearM: DoubleArray, private val farM: DoubleArray) {
        fun limitM(azDeg: Double): Double? = around(azDeg)?.let { (lo, hi) -> grow(max(farM[lo], farM[hi])) }

        /** The nearest of the ridge points (and alternates) around this direction, metres; null where [limitM] is. */
        fun nearM(azDeg: Double): Double? = around(azDeg)?.let { (lo, hi) -> min(nearM[lo], nearM[hi]) }

        /** The indices of the points on either side of a direction (the same twice on an exact hit), or null over a gap. */
        private fun around(azDeg: Double): Pair<Int, Int>? {
            val a = ((azDeg % 360.0) + 360.0) % 360.0
            var hi = java.util.Arrays.binarySearch(az, a)
            if (hi >= 0) return Pair(hi, hi)
            hi = -hi - 1
            val lo = hi - 1
            val loI = if (lo < 0) az.size - 1 else lo
            val hiI = if (hi >= az.size) 0 else hi
            val gap = ((az[hiI] - az[loI]) % 360.0 + 360.0) % 360.0
            if (az.size < 2 || gap > MAX_GAP_DEG) return null
            return Pair(loI, hiI)
        }

        private fun grow(m: Double) = min(MAX_D, m * 1.15 + 3000.0)

        companion object {
            private const val MAX_GAP_DEG = 1.0

            fun of(p: HorizonProfile?): Reach? {
                val pts = p?.points?.filterIsInstance<DemHorizonPoint>()?.sortedBy { ((it.azimuthDeg % 360.0) + 360.0) % 360.0 }
                if (pts.isNullOrEmpty()) return null
                return Reach(
                    DoubleArray(pts.size) { ((pts[it].azimuthDeg % 360.0) + 360.0) % 360.0 },
                    DoubleArray(pts.size) { i -> pts[i].alternates.fold(pts[i].distanceKm) { m, a -> min(m, a[0]) } * 1000.0 },
                    DoubleArray(pts.size) { i -> pts[i].alternates.fold(pts[i].distanceKm) { m, a -> max(m, a[0]) } * 1000.0 },
                )
            }
        }
    }

    /** Walks a great circle from the observer, yielding normalized Mercator coordinates (0..1) of each sample. */
    private class Ray(val sinLat: Double, val cosLat: Double, val lon0: Double) {
        var xf = 0.0
        var yf = 0.0

        fun step(sinAz: Double, cosAz: Double, sinD: Double, cosD: Double) {
            val s = sinLat * cosD + cosLat * sinD * cosAz
            set(atan2(sinAz * sinD * cosLat, cosD - sinLat * s), s)
        }

        fun atObserver() = set(0.0, sinLat)

        /** [dLon] east of the observer; [s] = sine of the point's latitude. */
        private fun set(dLon: Double, s: Double) {
            val x = (lon0 + dLon) / TWO_PI + 0.5
            xf = x - floor(x)
            val c = s.coerceIn(-0.9999, 0.9999)
            yf = (0.5 - ln((1 + c) / (1 - c)) / (4 * Math.PI)).coerceIn(0.0, 1.0)
        }
    }

    /** Sampler over the tiles gathered for this render; a missing DEM tile reads as sea level. */
    private class Field(val dem: Map<Long, ShortArray>, val img: Map<Long, ShortArray>) {
        /** Another reader of the same tiles, for another thread (the last-tile memory below is not shared). */
        fun reader() = Field(dem, img)

        private var lastKey = -1L
        private var lastTile: ShortArray? = null

        /** Height at global pixel (ix, iy) of zoom z. */
        fun pixel(z: Int, ix: Int, iy: Int): Float {
            val m = 256 shl z
            val x = ix and (m - 1)
            val y = iy.coerceIn(0, m - 1)
            val key = (z.toLong() shl 48) or ((x shr 8).toLong() shl 24) or (y shr 8).toLong()
            if (key != lastKey) {
                lastKey = key
                lastTile = dem[key]
            }
            val t = lastTile ?: return 0f
            return TerrainTiles.heightAt(t, (y and 255) * 256 + (x and 255))
        }

        fun height(z: Int, xf: Double, yf: Double): Float {
            val m = 256 shl z
            val px = xf * m - 0.5
            val py = yf * m - 0.5
            val ix = floor(px).toInt()
            val iy = floor(py).toInt()
            val fx = (px - ix).toFloat()
            val fy = (py - iy).toFloat()
            val a = pixel(z, ix, iy)
            val b = pixel(z, ix + 1, iy)
            val c = pixel(z, ix, iy + 1)
            val d = pixel(z, ix + 1, iy + 1)
            return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy
        }

        private fun imgPixel(z: Int, m: Int, ix0: Int, iy0: Int): Int {
            val ix = ix0 and (m - 1)
            val iy = iy0.coerceIn(0, m - 1)
            val t = img[(z.toLong() shl 48) or ((ix shr 8).toLong() shl 24) or (iy shr 8).toLong()] ?: return 0
            return TerrainTiles.colourAt(t, (iy and 255) * 256 + (ix and 255))
        }

        /** Satellite colour, bilinear (so close ground isn't blocky), or 0 when that imagery tile is missing. */
        fun image(z: Int, xf: Double, yf: Double): Int {
            val m = 256 shl z
            val px = xf * m - 0.5
            val py = yf * m - 0.5
            val ix = floor(px).toInt()
            val iy = floor(py).toInt()
            val a = imgPixel(z, m, ix, iy)
            if (a == 0) return 0
            // a neighbour across a missing tile's edge: fall back to the pixel itself
            val b = imgPixel(z, m, ix + 1, iy).takeIf { it != 0 } ?: a
            val c = imgPixel(z, m, ix, iy + 1).takeIf { it != 0 } ?: a
            val d = imgPixel(z, m, ix + 1, iy + 1).takeIf { it != 0 } ?: a
            val fx = ((px - ix) * 256).toInt()
            val fy = ((py - iy) * 256).toInt()
            fun ch(s: Int): Int {
                val top = ((a shr s) and 0xFF) * (256 - fx) + ((b shr s) and 0xFF) * fx
                val bot = ((c shr s) and 0xFF) * (256 - fx) + ((d shr s) and 0xFF) * fx
                return ((top * (256 - fy) + bot * fy) shr 16) shl s
            }
            return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
        }
    }
}
