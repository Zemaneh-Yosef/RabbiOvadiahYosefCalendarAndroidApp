package com.ej.rovadiahyosefcalendar.classes.netz

import com.ej.rovadiahyosefcalendar.classes.royzmanim.DataEnvironment
import com.ej.rovadiahyosefcalendar.classes.royzmanim.WeatherHttp
import org.json.JSONObject
import java.time.Instant
import java.util.Locale
import java.util.concurrent.CompletableFuture
import kotlin.math.max

/**
 * What the haze at a sunrise is made of and how high it reaches, for the drawn sky ([SkyAir]): from Open-Meteo's forecast
 * (the boundary layer's height, ECMWF / GFS) and its air-quality forecast (CAMS global: dust, sea salt, PM2.5 and PM10 near
 * the ground). Yesterday to two days ahead; other dates get nothing (the sky then takes typical haze).
 *
 * The haze's depth is the deepest the boundary layer was in the 18 hours before (the last afternoon's): at dawn the layer
 * the ground has cooled is shallow, but the haze stirred up the day before still fills the air above it (the residual
 * layer) until the morning's sun mixes it again.
 *
 * Kept a few hours per place (to ~10 km), so opening the screen again does not ask again.
 */
object SkyAirClient {
    private const val FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
    private const val AQ_URL = "https://air-quality-api.open-meteo.com/v1/air-quality"
    private const val KEEP_MS = 3 * 3600_000L
    private const val RESIDUAL_S = 18 * 3600L
    /** below this much PM10 (ug/m^3) near the ground its make-up says little */
    private const val MIN_PM10 = 2.0

    /** depthM: how high the haze is mixed (m); the shares as in [SkyAir]. Any may be null. */
    class Haze(val depthM: Double?, val fineShare: Double?, val dustShare: Double?, val seaSaltShare: Double?)

    private class Hourly(val t0: Long, val step: Long, val series: Map<String, DoubleArray>) {
        fun index(s: Long): Int? = ((s - t0).toDouble() / step).let { if (it < -0.5 || it > size - 0.5) null else Math.round(it).toInt() }
        val size get() = series.values.firstOrNull()?.size ?: 0
    }

    private class Entry(val at: Long, val blh: Hourly?, val aq: Hourly?)
    private val cache = HashMap<String, Entry>()
    /** the places being fetched right now (another caller for one waits for it) */
    private val loading = HashMap<String, CompletableFuture<Entry>>()

    private fun f2(x: Double) = String.format(Locale.ROOT, "%.2f", x)

    private fun hourly(j: JSONObject, vars: List<String>): Hourly? {
        val h = j.optJSONObject("hourly") ?: return null
        val times = h.optJSONArray("time") ?: return null
        if (times.length() < 2) return null
        val m = vars.associateWith { v -> val a = h.optJSONArray(v); DoubleArray(times.length()) { WeatherHttp.num(a, it) } }
        return Hourly(times.getLong(0), times.getLong(1) - times.getLong(0), m)
    }

    private fun fetch(lat: Double, lon: Double): Entry {
        val q = "latitude=${f2(lat)}&longitude=${f2(lon)}&past_days=1&forecast_days=3&timeformat=unixtime&timezone=GMT"
        val aqVars = listOf("dust", "sea_salt_aerosol", "pm10", "pm2_5")
        // the two forecasts at once
        val blh = CompletableFuture.supplyAsync {
            try {
                hourly(WeatherHttp.getOpenMeteo("$FORECAST_URL?$q&hourly=boundary_layer_height") as JSONObject, listOf("boundary_layer_height"))
            } catch (e: Exception) { null }
        }
        val aq = try {
            hourly(WeatherHttp.getOpenMeteo("$AQ_URL?$q&hourly=${aqVars.joinToString(",")}") as JSONObject, aqVars)
        } catch (e: Exception) { null }
        return Entry(DataEnvironment.now(), blh.join(), aq)
    }

    /** The haze at a place at an instant (blocking: call off the main thread), or null when nothing is known. */
    @JvmStatic
    fun at(lat: Double, lon: Double, instant: Instant): Haze? {
        val key = "${f2(Math.round(lat * 10) / 10.0)},${f2(Math.round(lon * 10) / 10.0)}"
        var mine = false
        val pending = synchronized(cache) {
            cache[key]?.takeIf { DataEnvironment.now() - it.at < KEEP_MS }?.let { return haze(it.blh, it.aq, instant.epochSecond) }
            loading.getOrPut(key) { mine = true; CompletableFuture() }
        }
        if (mine) {
            val e = fetch(Math.round(lat * 10) / 10.0, Math.round(lon * 10) / 10.0)
            synchronized(cache) { cache[key] = e; loading.remove(key) }
            pending.complete(e)
        }
        val e = pending.join()
        return haze(e.blh, e.aq, instant.epochSecond)
    }

    /** Starts fetching a place's forecasts (if not kept already) on a background thread, so that [at] finds them when asked. */
    @JvmStatic
    fun prefetch(lat: Double, lon: Double) {
        CompletableFuture.runAsync { try { at(lat, lon, Instant.ofEpochMilli(DataEnvironment.now())) } catch (e: Exception) { } }
    }

    private fun haze(blh: Hourly?, aq: Hourly?, s: Long): Haze? {
        val depth = blh?.let { b ->
            val v = b.series["boundary_layer_height"] ?: return@let null
            var best = Double.NaN
            for (i in 0 until b.size) {
                val t = b.t0 + i * b.step
                if (t in (s - RESIDUAL_S)..s && v[i].isFinite()) best = if (best.isNaN()) v[i] else max(best, v[i])
            }
            best.takeIf { it.isFinite() && it > 0 }
        }
        var fine: Double? = null; var dust: Double? = null; var salt: Double? = null
        if (aq != null) aq.index(s)?.let { i ->
            val pm10 = aq.series["pm10"]!![i]
            if (pm10.isFinite() && pm10 >= MIN_PM10) {
                aq.series["pm2_5"]!![i].takeIf { it.isFinite() }?.let { fine = (it / pm10).coerceIn(0.0, 1.0) }
                aq.series["dust"]!![i].takeIf { it.isFinite() }?.let { dust = (it / pm10).coerceIn(0.0, 1.0) }
                aq.series["sea_salt_aerosol"]!![i].takeIf { it.isFinite() }?.let { salt = (it / pm10).coerceIn(0.0, 1.0) }
            }
        }
        if (depth == null && fine == null && dust == null && salt == null) return null
        return Haze(depth, fine, dust, salt)
    }

    /** For tests: the haze from given hourly values (t0, step in seconds; NaN for missing). */
    internal fun hazeOf(t0: Long, step: Long, blh: DoubleArray?, dust: DoubleArray?, salt: DoubleArray?, pm10: DoubleArray?, pm25: DoubleArray?, s: Long): Haze? {
        val n = listOfNotNull(blh, dust, salt, pm10, pm25).firstOrNull()?.size ?: return null
        fun or(a: DoubleArray?) = a ?: DoubleArray(n) { Double.NaN }
        val b = blh?.let { Hourly(t0, step, mapOf("boundary_layer_height" to it)) }
        val q = if (pm10 == null) null else Hourly(t0, step, mapOf("dust" to or(dust), "sea_salt_aerosol" to or(salt), "pm10" to pm10, "pm2_5" to or(pm25)))
        return haze(b, q, s)
    }
}
