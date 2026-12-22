package com.ej.rovadiahyosefcalendar.classes.royzmanim

import android.util.Log
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * The base level's candidates for a person's own place and eye (the refraction server's /v1/base), in the directions of every
 * sunrise ([point]'s sunrise profile) and sunset. [askedHeightM]: the height they were asked for, the calendar's elevation; the eye
 * they are for is [point]'s height (the ground's, for land below sea level kept at 0 m). [base]: the server's base settings.
 */
class OwnBase(val lat: Double, val lon: Double, val askedHeightM: Double, val base: String?, val point: HorizonSetPoint)

/**
 * Every place's [OwnBase]. An area's horizon carries candidates too, but chosen for its vantage points' eyes: used for a person
 * elsewhere in the area, they put the elevated sunrise and sunset up to about two minutes off (as the website found).
 *
 * Kept apart from the place's weather and terrain: one that arrives changes only the elevated times, so nothing traced through the
 * air (the visible sunrise) is done again, and a new elevation downloads nothing else.
 */
object OwnBases {
    private const val TAG = "OwnBases"
    private const val PREFIX = "own-base_"
    private const val SUFFIX = ".bin"
    /** A base serves within GPS noise of the place it was asked for: every new fix lands metres from the last one. */
    private const val NEAR_M = RefractionRepository.GPS_NOISE_M
    /** How many times the server is asked again for a base surface it is still building. */
    private const val RETRIES = 4

    /** By file name; null: the file can't be used. */
    private val read = HashMap<String, OwnBase?>()
    private var folder: File? = null
    private var files: List<String> = emptyList()

    /** Raised whenever one is added, so that what was computed without it is computed again. */
    @JvmStatic
    @Volatile
    var version = 0
        private set

    /** One file per place and height: the screen's and a widget's calendars for one place can have different elevations. */
    private fun name(lat: Double, lon: Double, heightM: Double) = PREFIX + String.format(Locale.ROOT, "%.5f_%.5f_", lat, lon) + heightM + SUFFIX

    /** Latitude, longitude, height. */
    private fun coordinates(name: String): DoubleArray? {
        val p = name.removePrefix(PREFIX).removeSuffix(SUFFIX).split('_').mapNotNull { it.toDoubleOrNull() }
        return if (p.size == 3) p.toDoubleArray() else null
    }

    /** The one kept (in memory or stored) for a place and height, computed with the same base settings as [set]; null: none yet. */
    @JvmStatic
    @Synchronized
    fun find(lat: Double, lon: Double, heightM: Double, set: HorizonSet): OwnBase? {
        val dir = RefractionRepository.storageDir()
        if (dir !== folder) {
            folder = dir
            read.clear()
            files = dir?.list { _, n -> n.startsWith(PREFIX) && n.endsWith(SUFFIX) }?.toList() ?: emptyList()
        }
        return near(lat, lon, heightM)
            .sortedBy { n -> coordinates(n)!!.let { RefractionRepository.metres(it[0], it[1], lat, lon) } }
            .firstNotNullOfOrNull { n -> read.getOrPut(n) { readFile(n) }?.takeIf { it.base == set.base } }
    }

    private fun near(lat: Double, lon: Double, heightM: Double) =
        files.filter { n -> coordinates(n)?.let { it[2] == heightM && RefractionRepository.metres(it[0], it[1], lat, lon) <= NEAR_M } == true }

    private fun readFile(name: String): OwnBase? = try {
        val raw = PackedHorizon.unpack(File(folder, name).readBytes())
        val asked = raw?.meta?.optJSONObject("asked")
        val point = raw?.built?.points?.singleOrNull()
        if (asked == null || point == null) null
        else OwnBase(asked.getDouble("lat"), asked.getDouble("lon"), asked.getDouble("heightM"), HorizonClient.terrainOf(raw.meta).base, point)
    } catch (e: Exception) {
        Log.w(TAG, "could not read $name", e)
        null
    }

    @Synchronized
    private fun keep(own: OwnBase) {
        val dir = folder ?: return
        val n = name(own.lat, own.lon, own.askedHeightM)
        val old = near(own.lat, own.lon, own.askedHeightM) - n// with other base settings: replaced
        val newest = files.filter { it != n && it !in old }.sortedByDescending { File(dir, it).lastModified() }
        val dropped = old + newest.drop(RefractionRepository.MAX_LOCATIONS - 1)
        dropped.forEach { File(dir, it).delete(); read.remove(it) }
        files = files - dropped.toSet() - n + n
        read[n] = own
        version++
        val meta = JSONObject().put("mode", "base").put("terrain", JSONObject().put("base", own.base ?: JSONObject.NULL))
            .put("asked", JSONObject().put("lat", own.lat).put("lon", own.lon).put("heightM", own.askedHeightM))
        val bytes = PackedHorizon.pack(meta, HorizonClient.setOf(meta, listOf(own.point))) ?: return// asked again at the next launch
        RefractionRepository.writeFile(null, File(dir, n)) { it.writeBytes(bytes) }
    }

    private val running = ConcurrentHashMap<String, FutureTask<Boolean>>()
    private val notBefore = ConcurrentHashMap<String, Long>()
    private val retries = ConcurrentHashMap<String, Int>()
    private val background = Executors.newSingleThreadExecutor { r -> Thread(r, "own-base").apply { isDaemon = true } }
    private val retryScheduler by lazy { Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "own-base-retry").apply { isDaemon = true } } }

    /** Whether the terrain has a base level at all (bare-earth terrain, a server that sends it): only then is a place's own asked for. */
    private fun carriesBase(set: HorizonSet) = set.points.any { p ->
        listOfNotNull(p.sunrise, p.sunset).any { pr -> pr.points.any { it is DemHorizonPoint && !it.baseCandidates.isNullOrEmpty() } }
    }

    /**
     * Downloads the place's base for this height unless it is kept already. Blocking; never throws (the nearest vantage point's
     * candidates stand in while it can't be had).
     * @return whether a new one was added
     */
    fun load(lat: Double, lon: Double, heightM: Double, set: HorizonSet, notes: MutableList<String>? = null): Boolean {
        if (RefractionRepository.storageDir() == null || !heightM.isFinite() || find(lat, lon, heightM, set) != null || !carriesBase(set)) return false
        val key = "${name(lat, lon, heightM)}|${set.base}"
        if (DataEnvironment.now() < (notBefore[key] ?: 0L)) return false
        val task = FutureTask {
            try {
                keep(fetch(lat, lon, heightM, set.base))
                notBefore.remove(key)
                retries.remove(key)
                true
            } catch (e: Exception) {
                Log.w(TAG, "base level: ${e.message}")
                notes?.add("base level: ${e.message}")
                val waitS = (e as? HorizonClient.HorizonPendingException)?.retryAfterS
                notBefore[key] = DataEnvironment.now() + if (waitS != null) waitS * 1000L else RefractionRepository.RETRY_MS
                if (waitS != null && (retries.merge(key, 1, Int::plus) ?: 1) <= RETRIES) {
                    retryScheduler.schedule({ request(lat, lon, heightM, set) }, waitS + 1L, TimeUnit.SECONDS)
                }
                false
            }
        }
        val other = running.putIfAbsent(key, task)
        if (other != null) return other.get()
        try { task.run() } finally { running.remove(key) }
        return task.get()
    }

    /** [load] in the background; the screens, notifications, widget and watch are told when it lands. */
    @JvmStatic
    fun request(lat: Double, lon: Double, heightM: Double, set: HorizonSet) {
        if (RefractionRepository.storageDir() == null) return
        background.execute { if (load(lat, lon, heightM, set)) RefractionRepository.notifyNewData(lat, lon) }
    }

    /** The place's own base for its elevation; asked for in the background when it isn't here yet (null meanwhile). */
    @JvmStatic
    fun forCalendar(geo: GeoLocation, set: HorizonSet): OwnBase? =
        find(geo.latitude, geo.longitude, geo.elevation, set) ?: run { request(geo.latitude, geo.longitude, geo.elevation, set); null }

    private fun fetch(lat: Double, lon: Double, heightM: Double, base: String?): OwnBase {
        fun ask(h: Double) = HorizonClient.fetchBase(RefractionRepository.REFRACTION_SERVER, lat, lon, h, base)
        var got = ask(heightM)
        // land below sea level kept at 0 m (the app holds no negative heights, e.g. the Dead Sea's shore): the eye stands on that
        // land's ground, not hundreds of metres above it
        got.set.points.firstOrNull()?.let { if (heightM <= 0 && it.ground < 0) got = ask(it.ground) }
        val point = got.set.points.firstOrNull() ?: throw java.io.IOException("no point in the answer")
        return OwnBase(lat, lon, heightM, got.terrain.base, point)
    }

    /** Tests: forget what failed and what was read. */
    @Synchronized
    internal fun forgetForTests() { folder = null; read.clear(); files = emptyList(); notBefore.clear(); retries.clear() }
}
