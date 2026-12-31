package com.ej.rovadiahyosefcalendar.classes.royzmanim

import android.util.Log
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository.RefractionData
import com.kosherjava.zmanim.util.GeoLocation
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The per-place state the website's ROYZmanim.js keeps per config (WeakMaps keyed by the config object), for every calendar
 * built for a place to share: the astronomical calculator (its ray traces are cached), the equinox seasonal-hour ratios, the
 * haze delays and the visible sunrises. Keyed by the [RefractionData] in use (a new download is a new key) and the place.
 */
object RefractionSupport {
    private const val TAG = "RefractionSupport"

    /** Whether the weather is used (settings); off = the calculator's default refraction (34.48'). */
    @JvmStatic @Volatile var weather = true
    /** Whether the terrain horizon is used: the visible sunrise, and the base level. Always in the app, whatever its settings. */
    @JvmStatic @Volatile var terrain = true
    /**
     * Whether sunrise and sunset are the elevated ones (the elevation setting): over the base level where there is one. The visible
     * sunrise doesn't depend on it. Off, the calendars are also given an elevation of 0.
     */
    @JvmStatic @Volatile var elevation = true
    /** Apply the haze delay to Tzet by degrees (settings; the website's hazeTzet): its haze data are downloaded only while on. */
    @JvmStatic @Volatile var hazeTzet = true
    /** Include water vapour in the refraction (settings; the website's refrHumidity): dew points are downloaded only while on. */
    @JvmStatic @Volatile var humidity = false
    /** Whether any of the data are used. */
    @JvmStatic val enabled: Boolean get() = weather || terrain || hazeTzet
    /** Largest haze delay either way, minutes (null = none). */
    @JvmStatic @Volatile var hazeMaxDelayMinutes: Double? = 15.0

    /** The data and the humidity setting (which changes every ray-traced time, so the caches keyed by this are kept apart). */
    private fun dataKey(data: RefractionData?) = (if (data == null) "none" else "d" + System.identityHashCode(data)) + (if (humidity) "|h" else "")
    private fun placeKey(geo: GeoLocation) = "${geo.latitude}|${geo.longitude}|${geo.elevation}|${geo.zoneId}"
    /**
     * As [placeKey] without the elevation: the visible sunrise is traced from the horizon's own vantage points at their own heights,
     * so the place's (which the elevation setting changes) has no part in it.
     */
    private fun visiblePlaceKey(geo: GeoLocation) = "${geo.latitude}|${geo.longitude}|${geo.zoneId}"

    /** The data for a place as stored, less what the settings turn off (null when all is off or nothing is stored yet). */
    @JvmStatic
    fun dataFor(geo: GeoLocation): RefractionData? {
        if (!enabled) return null
        val data = try { RefractionRepository.cached(geo.latitude, geo.longitude) } catch (e: Exception) { null } ?: return null
        return withSettings(data)
    }

    /** The data with the weather, the terrain or the haze left out: one view per data (the caches here are keyed by the data). */
    internal fun withSettings(data: RefractionData): RefractionData {
        val w = weather
        val t = terrain
        val h = hazeTzet
        if (w && t && h) return data
        val flags = (if (w) 1 else 0) or (if (t) 2 else 0) or (if (h) 4 else 0)
        data.view?.takeIf { it.first == flags }?.let { return it.second }
        val view = RefractionData(
            if (w) data.provider else null, if (t) data.horizon else null, if (t) data.horizonAreaName else null,
            if (w) data.normals else null, if (h) data.haze else null, if (w) data.forecastFetchedAt else null,
            data.fromCache, data.notes, data.horizonRetryS, data.forecastHasHumidity, if (w) data.netzFetchedAt else null, data.forecastComplete, data.forecastFailed,
            source = data,
        )
        return synchronized(data) {
            data.view?.takeIf { it.first == flags }?.second ?: view.also { data.view = flags to it }// (another thread's, made meanwhile)
        }
    }

    private val calculators = ROYSPACalculator.lru<String, ROYSPACalculator>(16)
    /** The order the data were first seen in (newer data have higher numbers), and each calculator's; guarded by calculators. */
    private val dataSeq = java.util.WeakHashMap<RefractionData, Long>()
    private var lastSeq = 0L
    private val calculatorSeq = HashMap<String, Long>()

    /** Drop cache ownership only. Existing calendars, pending traces and the persisted sunrise store stay valid. */
    internal fun releaseUnusedMemory() {
        synchronized(calculators) {
            calculators.clear()
            calculatorSeq.clear()
        }
        PathAir.releaseRecent()
        RefractionRepository.releaseRecentData()
    }

    /** One calculator per data and latitude, shared by every calendar for the place (as the website's calculatorFor). */
    @JvmStatic
    fun calculatorFor(data: RefractionData?, geo: GeoLocation): ROYSPACalculator = calculatorFor(data, geo, "") { data?.provider }

    /**
     * The calculator of the degree-based times' reference day: in the place's monthly average air (standard air without averages, or
     * with the weather off).
     */
    @JvmStatic
    fun equinoxCalculatorFor(data: RefractionData?, geo: GeoLocation): ROYSPACalculator = calculatorFor(data, geo, "|equinox") { data?.normals?.provider() }

    private fun calculatorFor(data: RefractionData?, geo: GeoLocation, kind: String, provider: () -> AtmosphereProvider?): ROYSPACalculator {
        val latitude = "$kind|" + String.format(java.util.Locale.ROOT, "%.6f", geo.latitude)
        val key = dataKey(data) + latitude
        synchronized(calculators) {
            calculators[key]?.let { return it }
            // the calculators of the place's older data aren't used again, and keep that data's forecast and tables in memory (a phone
            // left on for days ran out of it). Only newer data replaces them, so a calendar still on the older data can't make the
            // two replace each other over and over.
            val seq = if (data == null) 0L else dataSeq.getOrPut(data) { ++lastSeq }
            if (data != null) calculatorSeq.entries.removeAll { (k, s) ->
                (k.endsWith(latitude) && s in 1 until seq).also { if (it) calculators.remove(k) }
            }
            val calc = ROYSPACalculator()
            calc.setAtmosphereProvider(provider())
            calc.setHumidity(humidity)
            calc.configureForLocation(geo)
            calculators[key] = calc
            calculatorSeq[key] = seq
            calculatorSeq.keys.retainAll(calculators.keys)
            return calc
        }
    }

    private val equinoxCache = ROYSPACalculator.lru<String, Double>(256)

    /** A cached number for a place / data / key (the equinox ratios: the same for every date of a year). */
    @JvmStatic
    fun cachedNumber(data: RefractionData?, geo: GeoLocation, key: String, compute: () -> Double): Double {
        val k = dataKey(data) + "|" + placeKey(geo) + "|" + key
        synchronized(equinoxCache) { equinoxCache[k] }?.let { return it }
        val v = compute()
        synchronized(equinoxCache) { equinoxCache[k] = v }
        return v
    }

    // ------------------------------------------------------------------------------------------- haze delay

    /** ms (positive = later) and the model's status. */
    class HazeDelayEntry(@JvmField val ms: Double, @JvmField val status: StarNightfall.HazeDelayStatus)

    private val hazeCache = ROYSPACalculator.lru<String, HazeDelayEntry>(128)

    /**
     * How much later (negative: earlier) nightfall by the stars comes on a date at the haze when the Sun is `degree` down after
     * sunset than at the place's average haze then; null when off or without data. Where the model has only a bound, the cap
     * stands in on that side (a fallback, not a modeled time).
     */
    @JvmStatic
    fun hazeDelay(data: RefractionData?, geo: GeoLocation, date: LocalDate, degree: Double): HazeDelayEntry? {
        val haze = data?.haze ?: return null
        if (!hazeTzet) return null
        val key = dataKey(data) + "|" + placeKey(geo) + "|" + date + "|" + degree + "|" + hazeMaxDelayMinutes
        synchronized(hazeCache) { hazeCache[key] }?.let { return it }
        val d = try {
            val h = StarNightfall.hazeOn(haze, date, StarNightfall.HazeMoment(degree, false))
            if (h != null) StarNightfall.hazeDelay(date, geo.latitude, geo.longitude,
                StarNightfall.Options(aod = h.aod, blpCdM2 = haze.blpCdM2, elevationM = geo.elevation), h.aodRef)
            else StarNightfall.HazeDelay(0.0, StarNightfall.HazeDelayStatus.NONE)
        } catch (e: Exception) {
            Log.e(TAG, "Haze delay failed", e)
            StarNightfall.HazeDelay(0.0, StarNightfall.HazeDelayStatus.NONE)
        }
        val capMin = hazeMaxDelayMinutes
        val cap = if (capMin == null) Double.POSITIVE_INFINITY else capMin * 60000
        var ms = d.ms
        when (d.status) {
            StarNightfall.HazeDelayStatus.UNRESOLVED -> ms = 0.0
            StarNightfall.HazeDelayStatus.AT_LEAST -> ms = max(ms, if (cap.isInfinite()) ms else cap)
            StarNightfall.HazeDelayStatus.AT_MOST -> ms = min(ms, if (cap.isInfinite()) ms else -cap)
            else -> {}
        }
        ms = max(-cap, min(cap, ms))
        val entry = HazeDelayEntry(ms, d.status)
        synchronized(hazeCache) { hazeCache[key] = entry }
        return entry
    }

    // ------------------------------------------------------------------------------------------- visible sunrise

    private val visibleSunriseListeners = java.util.concurrent.CopyOnWriteArrayList<(GeoLocation, LocalDate) -> Unit>()

    /** Called (on the visible sunrise thread) with the place and date of each visible sunrise computed in the background. */
    @JvmStatic
    fun addVisibleSunriseListener(l: (GeoLocation, LocalDate) -> Unit) { visibleSunriseListeners.add(l) }

    private val visibleCache = ROYSPACalculator.lru<String, Double>(512)
    private val pending = HashSet<String>()
    /**
     * The visible sunrise is what the app is for: its thread is a step above normal (Java 6: Android nice -2), ahead of the
     * Netz screen's pictures (normal priority, see Visuals) and the app's other background work, and still below the screen's
     * drawing (Android runs the foreground app's UI and render threads at nice -10), so it never makes the screen stutter.
     */
    private val visibleExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "visible-sunrise").apply { isDaemon = true; priority = Thread.NORM_PRIORITY + 1 } }

    /**
     * Visible sunrise over the terrain (epoch ms) for a date: the cached value; NaN when there is no horizon or the Sun is not
     * seen to rise. Ray tracing is not cheap, so with `defer` a miss is computed on a background thread (listeners of
     * [RefractionRepository] are told when it lands) and an estimate from a neighbouring day stands in meanwhile, else NaN
     * (the caller then shows sea level) - as the website computes it in a worker.
     * @return the value and whether it is an estimate
     */
    /**
     * Whether the visible sunrise for a date is already known without computing it: in memory, or stored from these same data
     * (true too when there is nothing to compute: no horizon).
     */
    @JvmStatic
    fun isVisibleSunriseKnown(data: RefractionData?, geo: GeoLocation, date: LocalDate, options: VisibleOptions, tag: String = ""): Boolean {
        if (data?.horizon?.covers(date) != true) return true// (of a horizon still loading, only the forecast's days are here)
        val key = dataKey(data) + "|" + visiblePlaceKey(geo) + "|" + options + "|" + tag + "|"
        if (synchronized(visibleCache) { visibleCache[key + date] } != null) return true
        val stored = VisibleSunriseStore.get(visiblePlaceKey(geo) + "|" + options + "|" + tag + "|" + date)
        return stored != null && stored.first == fingerprint(data)
    }

    /** Whether the visible sunrise for a date is being computed in the background right now (see [visibleSunrise] with defer). */
    @JvmStatic
    fun isVisibleSunrisePending(data: RefractionData?, geo: GeoLocation, date: LocalDate, options: VisibleOptions, tag: String = ""): Boolean {
        if (data?.horizon?.covers(date) != true) return false
        val key = dataKey(data) + "|" + visiblePlaceKey(geo) + "|" + options + "|" + tag + "|"
        return synchronized(pending) { pending.contains(key + date) }
    }

    @JvmStatic
    fun visibleSunrise(data: RefractionData?, geo: GeoLocation, date: LocalDate, options: VisibleOptions, defer: Boolean, tag: String = ""): Pair<Double, Boolean> {
        val horizon = data?.horizon?.takeIf { it.covers(date) } ?: return Pair(Double.NaN, false)
        val key = dataKey(data) + "|" + visiblePlaceKey(geo) + "|" + options + "|" + tag + "|"
        synchronized(visibleCache) { visibleCache[key + date] }?.let { return Pair(it, false) }
        // computed in an earlier run of the app: the same data -> the same time; older data -> a close estimate meanwhile
        val storeKey = visiblePlaceKey(geo) + "|" + options + "|" + tag + "|" + date
        val fingerprint = fingerprint(data)
        val stored = VisibleSunriseStore.get(storeKey)
        if (stored != null && stored.first == fingerprint) {
            Log.i(TAG, "Visible sunrise $date: kept from an earlier run (same data), not recalculated")
            synchronized(visibleCache) { visibleCache[key + date] = stored.second }
            return Pair(stored.second, false)
        }
        val calc = calculatorFor(data, geo)
        val compute = {
            // another copy of the same data (a reload: another key here) may have queued this day too and just finished it
            val done = VisibleSunriseStore.get(storeKey)?.takeIf { it.first == fingerprint }?.second
            val place = GeoLocation(geo.locationName, geo.latitude, geo.longitude, 0.0, geo.zoneId)// see visiblePlaceKey
            var ms = done
            if (ms == null) horizon.holdWeek(DataEnvironment.today(geo.zoneId).minusDays(1), geo.latitude)// (a new day since it was read)
            for (attempt in 1..VISIBLE_ATTEMPTS) {
                if (ms != null) break
                try { ms = calc.getVisibleSunrise(date, place, horizon, options) } catch (e: Exception) { Log.e(TAG, "Visible sunrise failed (attempt $attempt)", e) }
            }
            if (ms == null) RefractionStatus.computeFailed(geo.latitude, geo.longitude)// the screens tell the user (the sea-level sunrise is shown)
            else VisibleSunriseStore.put(storeKey, fingerprint, ms)
            // a failure isn't stored (a later run of the app tries again); in memory it keeps the screens from trying over and over
            (ms ?: Double.NaN).also { synchronized(visibleCache) { visibleCache[key + date] = it } }
        }
        if (!defer) return Pair(compute(), false)
        val first: Boolean
        synchronized(pending) { first = pending.add(key + date) }
        if (first) {
            RefractionStatus.visibleSunriseStarted(geo.latitude, geo.longitude, date)
            visibleExecutor.execute {
                try { compute() } finally { synchronized(pending) { pending.remove(key + date) } }
                RefractionRepository.notifyListeners(geo.latitude, geo.longitude)
                visibleSunriseListeners.forEach { try { it(geo, date) } catch (e: Exception) { Log.e(TAG, "listener failed", e) } }
                RefractionStatus.visibleSunriseEnded(geo.latitude, geo.longitude, date)
            }
        }
        if (stored != null && stored.second.isFinite()) return Pair(stored.second, true)
        // the visible-minus-sea-level gap of the nearest day known (within 3 days), applied to this day's sea level
        for (k in 1L..3L) for (d in listOf(date.minusDays(k), date.plusDays(k))) {
            val known = synchronized(visibleCache) { visibleCache[key + d] } ?: continue
            if (!known.isFinite()) continue
            val gap = known - calc.getSunrises(d, geo)[0]
            val est = calc.getSunrises(date, geo)[0] + gap
            if (est.isFinite()) return Pair(est, true)
        }
        return Pair(Double.NaN, false)
    }

    /** How many times a visible sunrise whose calculation fails is tried. */
    private const val VISIBLE_ATTEMPTS = 2

    private val fingerprints = ROYSPACalculator.lru<String, String>(16)

    /**
     * What a visible sunrise depends on, in a form that survives a restart of the app (unlike [dataKey]): the forecast's download
     * time, that of the visible sunrise's own air, whether there are monthly normals, the terrain horizon's contents, the humidity setting, and the app's build.
     */
    private fun fingerprint(data: RefractionData): String {
        val k = dataKey(data)
        synchronized(fingerprints) { fingerprints[k] }?.let { return it }
        // the server's name for a horizon: the same for a part of it and the whole, whose times are the same
        val h = data.horizon?.let { it.id ?: java.lang.Long.toHexString(it.contentHash) } ?: "none"
        // the build too: a calculation changed by an update (or a new debug build) gives other times from the same data
        val f = "${data.forecastFetchedAt ?: "none"}|${data.normals != null}|${data.netzFetchedAt ?: "none"}|$h${if (humidity) "|h" else ""}|${RefractionRepository.buildId}"
        synchronized(fingerprints) { fingerprints[k] = f }
        return f
    }

    /**
     * The visible sunrises computed, kept in a file so that the next run of the app shows them at once instead of the sea-level
     * sunrise while they are computed again. Only today and later are kept.
     */
    /** Tests: forget the visible sunrises held in memory (computed, pending, and those read from the storage folder). */
    internal fun forgetVisibleSunrisesForTests() {
        synchronized(visibleCache) { visibleCache.clear() }
        synchronized(pending) { pending.clear() }
        VisibleSunriseStore.forget()
    }

    private object VisibleSunriseStore {
        private const val FILE = "visible-sunrises.json"
        private const val MAX_ENTRIES = 400
        private var entries: LinkedHashMap<String, Pair<String, Double>>? = null
        private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "visible-sunrise-store").apply { isDaemon = true } }
        @Volatile private var writeQueued = false

        private fun file() = RefractionRepository.storageDir()?.let { java.io.File(it, FILE) }

        @Synchronized
        private fun load(): LinkedHashMap<String, Pair<String, Double>> {
            entries?.let { return it }
            val map = LinkedHashMap<String, Pair<String, Double>>()
            try {
                val f = file()
                if (f != null && f.exists()) {
                    val json = org.json.JSONObject(f.readText())
                    for (k in json.keys()) {
                        val e = json.getJSONObject(k)
                        map[k] = Pair(e.getString("f"), if (e.isNull("ms")) Double.NaN else e.getDouble("ms"))
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Could not read the stored visible sunrises", e)
            }
            entries = map
            return map
        }

        @Synchronized
        fun get(key: String): Pair<String, Double>? = load()[key]

        /** Writes what is waiting to be written, then forgets what was read, so the next use reads the storage folder again. */
        @Synchronized
        fun forget() {
            if (writeQueued) save()
            entries = null
        }

        @Synchronized
        fun put(key: String, fingerprint: String, ms: Double) {
            val map = load()
            map.remove(key)
            map[key] = Pair(fingerprint, ms)
            if (!writeQueued) {
                writeQueued = true
                writer.execute { save() }// one write for the several days computed in a row
            }
        }

        private fun save() {
            val json = org.json.JSONObject()
            synchronized(this) {
                writeQueued = false
                val map = load()
                val today = DataEnvironment.today().minusDays(1)// the time zone of the place may be a day behind
                map.entries.removeAll { e ->
                    val date = try { LocalDate.parse(e.key.substringAfterLast('|')) } catch (ex: Exception) { null }
                    date == null || date.isBefore(today)
                }
                while (map.size > MAX_ENTRIES) map.remove(map.keys.first())
                for ((k, v) in map) json.put(k, org.json.JSONObject().put("f", v.first).put("ms", if (v.second.isFinite()) v.second else org.json.JSONObject.NULL))
            }
            try {
                val f = file() ?: return
                val tmp = java.io.File(f.parentFile, "$FILE.tmp")
                tmp.writeText(json.toString())
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            } catch (e: Exception) {
                Log.e(TAG, "Could not store the visible sunrises", e)
            }
        }
    }

    /**
     * epoch ms -> Instant, null for NaN. No cap on how far it may be from sunrise (the website dropped its one-hour check): below a
     * high horizon it is legitimately later (Gibraltar's town, under the Rock, by up to two hours). A horizon that can't be the
     * place's terrain is refused when it is loaded ([AtmosphereGuard.horizonProblem]), and then there is no visible sunrise.
     */
    @JvmStatic
    @Suppress("UNUSED_PARAMETER")
    fun checkedInstant(ms: Double, sunrise: Instant?): Instant? = if (ms.isFinite()) Instant.ofEpochMilli(Math.round(ms)) else null
}
