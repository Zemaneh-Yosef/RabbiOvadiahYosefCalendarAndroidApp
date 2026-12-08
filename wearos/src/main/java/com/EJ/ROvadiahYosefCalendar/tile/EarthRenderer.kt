package com.EJ.ROvadiahYosefCalendar.tile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.EJ.ROvadiahYosefCalendar.R
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Draws the Earth as seen from space above a place (orthographic projection, centred on it): NASA's Blue Marble map (public
 * domain), lit by the Sun at a given moment with the night side dark and a soft twilight band, the place marked in the middle.
 */
object EarthRenderer {
    /** The map, equirectangular (longitude -180..180 left to right, latitude 90..-90 top to bottom), read once. */
    @Volatile private var map: IntArray? = null
    private var mapW = 0
    private var mapH = 0

    private fun loadMap(context: Context): IntArray {
        map?.let { return it }
        synchronized(this) {
            map?.let { return it }
            val bmp = BitmapFactory.decodeResource(context.resources, R.drawable.earth_map, BitmapFactory.Options().apply { inSampleSize = 2 })
            mapW = bmp.width
            mapH = bmp.height
            val px = IntArray(mapW * mapH)
            bmp.getPixels(px, 0, mapW, 0, 0, mapW, mapH)
            bmp.recycle()
            map = px
            return px
        }
    }

    /** The point where the Sun is overhead at a moment: (latitude, longitude) in degrees (NOAA's approximations). */
    fun subsolarPoint(time: Instant): Pair<Double, Double> {
        val t = time.atOffset(ZoneOffset.UTC)
        val dayOfYear = t.dayOfYear
        val hours = t.hour + t.minute / 60.0 + t.second / 3600.0
        val g = 2 * PI / 365 * (dayOfYear - 1 + (hours - 12) / 24)
        val declination = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) +
            0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val eqTimeMinutes = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        var lon = -15.0 * (hours - 12 + eqTimeMinutes / 60)
        lon = ((lon + 540) % 360) - 180
        return Math.toDegrees(declination) to lon
    }

    /** The globe's radius as a part of half the picture: the rest is room for the pointer to the next zman. */
    const val GLOBE_IN_IMAGE = 0.8

    /**
     * The globe as a JPEG (black around it, the tile's background), [sizePx] square.
     * @param latitude the place in the middle, degrees
     * @param minutesToZman how long until the next zman: the place it is happening at right now (as far east as the Earth turns in
     * that time) is marked on the user's latitude, with a pointer out of the globe; null: none
     * @param zmanName the pointer's label
     */
    fun render(context: Context, latitude: Double, longitude: Double, time: Instant, sizePx: Int,
               minutesToZman: Double? = null, zmanName: String? = null): ByteArray {
        val src = loadMap(context)
        val w = mapW
        val h = mapH
        val (sunLat, sunLon) = subsolarPoint(time)
        val sinSunLat = sin(Math.toRadians(sunLat))
        val cosSunLat = cos(Math.toRadians(sunLat))
        val phi0 = Math.toRadians(latitude)
        val sinPhi0 = sin(phi0)
        val cosPhi0 = cos(phi0)
        val lambda0 = Math.toRadians(longitude)
        val c = sizePx / 2.0
        val r = c * GLOBE_IN_IMAGE
        val out = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val v = -(y + 0.5 - c) / r
            for (x in 0 until sizePx) {
                val u = (x + 0.5 - c) / r
                val rho2 = u * u + v * v
                if (rho2 > 1.0) {
                    out[y * sizePx + x] = Color.BLACK
                    continue
                }
                // inverse orthographic projection
                val z = sqrt(1 - rho2)
                val lat = asin(z * sinPhi0 + v * cosPhi0)
                val lon = lambda0 + atan2(u, z * cosPhi0 - v * sinPhi0)
                var mx = ((Math.toDegrees(lon) + 180) / 360 * w).toInt() % w
                if (mx < 0) mx += w
                val my = ((90 - Math.toDegrees(lat)) / 180 * h).toInt().coerceIn(0, h - 1)
                val p = src[my * w + mx]
                // the Sun's height there: day, a twilight band of about 6 degrees, night
                val sunAlt = sin(lat) * sinSunLat + cos(lat) * cosSunLat * cos(lon - Math.toRadians(sunLon))
                val day = ((sunAlt + 0.1) / 0.14).coerceIn(0.0, 1.0)
                val light = 0.3 + 0.7 * day * day * (3 - 2 * day)
                // a little darker toward the edge, as a sphere looks
                val limb = 0.55 + 0.45 * z
                val k = light * limb
                var red = Color.red(p) * k
                var green = Color.green(p) * k
                var blue = Color.blue(p) * k
                if (day < 1) { // night: a cool blue cast
                    val n = 1 - day
                    red *= 1 - 0.25 * n
                    green *= 1 - 0.1 * n
                    blue = blue + 18 * n * limb
                }
                out[y * sizePx + x] = Color.rgb(red.toInt().coerceIn(0, 255), green.toInt().coerceIn(0, 255), blue.toInt().coerceIn(0, 255))
            }
        }
        val bmp = Bitmap.createBitmap(out, sizePx, sizePx, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(bmp)
        // a thin atmosphere along the edge
        canvas.drawCircle(c.toFloat(), c.toFloat(), (r - 1).toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = sizePx / 140f
            color = Color.argb(110, 120, 180, 255)
        })
        if (minutesToZman != null) drawZmanPointer(canvas, c, r, phi0, lambda0, minutesToZman, zmanName, sizePx)
        // the place, in the middle
        val dot = sizePx / 60f
        canvas.drawCircle(c.toFloat(), c.toFloat(), dot * 1.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        canvas.drawCircle(c.toFloat(), c.toFloat(), dot, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 90, 70) })
        val bytes = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 88, bytes)
        bmp.recycle()
        return bytes.toByteArray()
    }

    /**
     * Where the next zman is happening now: the Earth turns 15 degrees an hour, so the user's zman in t minutes is happening now
     * t/4 degrees east of them on their latitude. A dot there (at the globe's edge when it is on the far side), and from it a
     * pointer out of the globe with the zman's name.
     */
    private fun drawZmanPointer(canvas: Canvas, c: Double, r: Double, phi0: Double, lambda0: Double, minutes: Double, name: String?, sizePx: Int) {
        val sinPhi0 = sin(phi0)
        val cosPhi0 = cos(phi0)
        val east = Math.toRadians((minutes / 4.0).coerceIn(0.0, 360.0))
        // along the latitude (the user's own) eastward, while on the near side
        var endX = c
        var endY = c
        val steps = (Math.toDegrees(east)).toInt().coerceAtLeast(1)
        for (i in 1..steps) {
            val d = east * i / steps
            val x = cos(phi0) * sin(d)
            val y = cosPhi0 * sin(phi0) - sinPhi0 * cos(phi0) * cos(d)
            val z = sinPhi0 * sin(phi0) + cosPhi0 * cos(phi0) * cos(d)
            if (z < 0) break// behind the globe: the pointer leaves from its edge
            endX = c + x * r
            endY = c - y * r
        }
        val color = Color.rgb(255, 200, 80)// sunlight gold: apart from the blue sea, the night and the red place
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = sizePx / 80f
            strokeCap = Paint.Cap.ROUND
            this.color = color
        }
        // the pointer: from there straight out, past the edge
        var dx = endX - c
        var dy = endY - c
        val len = sqrt(dx * dx + dy * dy)
        if (len < 1e-3) { dx = 1.0; dy = 0.0 } else { dx /= len; dy /= len }// the zman is now: point east
        val outR = r + (c - r) * 0.55
        val tipX = c + dx * outR
        val tipY = c + dy * outR
        val edge = Color.argb(160, 0, 0, 0)// a dark edge, so the gold stands out on the light land too
        canvas.drawLine(endX.toFloat(), endY.toFloat(), tipX.toFloat(), tipY.toFloat(), Paint(line).apply { this.color = edge; strokeWidth *= 2f })
        canvas.drawLine(endX.toFloat(), endY.toFloat(), tipX.toFloat(), tipY.toFloat(), line)
        canvas.drawCircle(endX.toFloat(), endY.toFloat(), sizePx / 50f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = edge })
        canvas.drawCircle(endX.toFloat(), endY.toFloat(), sizePx / 70f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        if (!name.isNullOrEmpty()) {
            val text = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.rgb(110, 70, 0)// dark gold, on the light plate
                textSize = sizePx / 15f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            }
            val gap = sizePx / 60f
            val pad = sizePx / 70f// the background's margin around the text, kept inside the picture too
            val m = pad + 2.0
            // cut short so that, even along a flat pointer, it ends before the place in the middle
            val label = android.text.TextUtils.ellipsize(name, text, (outR - gap - 2 * pad - sizePx / 25.0).toFloat(), android.text.TextUtils.TruncateAt.END).toString()
            val width = text.measureText(label)
            val clear = pad / 2 + line.strokeWidth * 1.5f// the plate's edge stays off the line (with its dark edge) at the tip
            // above the tip (below it when the pointer slopes down at all: the line then rises behind it), its near end at the tip, so the line never runs under it
            text.textAlign = if (dx >= 0) Paint.Align.RIGHT else Paint.Align.LEFT
            val lx = if (dx >= 0) (tipX + gap).coerceIn(width + m, sizePx - m)
                     else (tipX - gap).coerceIn(m, sizePx - width - m)
            val ly = if (dy > 0) (tipY - text.ascent() + clear).coerceAtMost(sizePx - text.descent() - m)
                     else (tipY - text.descent() - clear).coerceAtLeast(-text.ascent() + m)
            // a faded light plate behind the text, so it reads over the land, the sea and the night side alike
            val left = (if (dx >= 0) lx - width else lx).toFloat()
            val plate = android.graphics.RectF(left - pad, ly.toFloat() + text.ascent() - pad / 2, left + width + pad, ly.toFloat() + text.descent() + pad / 2)
            canvas.drawRoundRect(plate, pad, pad, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.argb(210, 255, 244, 214) })
            canvas.drawRoundRect(plate, pad, pad, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = sizePx / 160f; this.color = color })
            canvas.drawText(label, lx.toFloat(), ly.toFloat(), text)
        }
    }
}
