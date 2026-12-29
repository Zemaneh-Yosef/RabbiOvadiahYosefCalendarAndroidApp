package com.ej.rovadiahyosefcalendar.classes.royzmanim

import android.util.Log
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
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
        openFolder()
        return near(lat, lon, heightM)
            .sortedBy { n -> coordinates(n)!!.let { RefractionRepository.metres(it[0], it[1], lat, lon) } }
            .firstNotNullOfOrNull { n -> ofBase(n, set) }
    }

    /**
     * The nearest kept for another height or place of the same area, with the same base settings: it stands in while this one's own isn't
     * here.
     */
    @JvmStatic
    @Synchronized
    fun standIn(lat: Double, lon: Double, set: HorizonSet): OwnBase? {
        val b = set.bbox ?: return null
        openFolder()
        return files.mapNotNull { n -> coordinates(n)?.takeIf { it[0] in b[0]..b[2] && it[1] in b[1]..b[3] }?.let { n to RefractionRepository.metres(it[0], it[1], lat, lon) } }
            .sortedBy { it.second }.firstNotNullOfOrNull { (n, _) -> ofBase(n, set) }
    }

    /** A file's, if it is of the same base settings as [set]. */
    private fun ofBase(name: String, set: HorizonSet) = read.getOrPut(name) { readFile(name) }?.takeIf { it.base == set.base }

    private fun openFolder() {
        val dir = RefractionRepository.storageDir()
        if (dir !== folder) {
            folder = dir
            read.clear()
            files = dir?.list { _, n -> n.startsWith(PREFIX) && n.endsWith(SUFFIX) }?.toList() ?: emptyList()
        }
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
    private val askedForHorizon = ConcurrentHashMap.newKeySet<String>()
    private val background = Executors.newSingleThreadExecutor { r -> Thread(r, "own-base").apply { isDaemon = true } }
    private val retryScheduler by lazy { Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "own-base-retry").apply { isDaemon = true } } }

    /**
     * What a first visit asks for beside the horizon, not after it: the horizon says which base settings it must be of, and it is used only
     * where its own are the same. Null when it can't be had.
     */
    internal fun early(lat: Double, lon: Double, heightM: Double): Future<HorizonClient.ServerHorizon?> =
        fetch { try { ask(lat, lon, heightM, null) } catch (e: Exception) { null } }

    /** Whether nothing can give the place a base level: neither its own nor one nearby is here, and the horizon came without its own. */
    internal fun isLacking(lat: Double, lon: Double, heightM: Double, set: HorizonSet) =
        set.baseLeftOut && set.carriesBase && find(lat, lon, heightM, set) == null && standIn(lat, lon, set) == null

    /**
     * Downloads the place's base for this height unless it is kept already. Blocking; never throws (the nearest vantage point's
     * candidates stand in while it can't be had).
     * @param early see [early]
     * @return whether a new one was added
     */
    fun load(lat: Double, lon: Double, heightM: Double, set: HorizonSet, notes: MutableList<String>? = null, early: Future<HorizonClient.ServerHorizon?>? = null): Boolean {
        if (RefractionRepository.storageDir() == null || !heightM.isFinite() || find(lat, lon, heightM, set) != null || !set.carriesBase) return false
        // (only where the terrain has a base level at all: bare-earth terrain, a server that sends it)
        val key = "${name(lat, lon, heightM)}|${set.base}"
        if (DataEnvironment.now() < (notBefore[key] ?: 0L)) return false
        val task = FutureTask {
            try {
                keep(download(lat, lon, heightM, set.base, early?.await()))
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
        background.execute {
            if (load(lat, lon, heightM, set)) RefractionRepository.notifyNewData(lat, lon)
            // it can't be had, and nothing stands in for it: the loader gets a horizon that has candidates of its own (once per height)
            else if (isLacking(lat, lon, heightM, set) && askedForHorizon.add(name(lat, lon, heightM))) RefractionRepository.loadAgain(lat, lon, heightM)
        }
    }

    /** The place's own base for its elevation; asked for in the background when it isn't here yet (null meanwhile). */
    @JvmStatic
    fun forCalendar(geo: GeoLocation, set: HorizonSet): OwnBase? =
        find(geo.latitude, geo.longitude, geo.elevation, set) ?: run { request(geo.latitude, geo.longitude, geo.elevation, set); null }

    private fun ask(lat: Double, lon: Double, heightM: Double, base: String?) = HorizonClient.fetchBase(RefractionRepository.REFRACTION_SERVER, lat, lon, heightM, base)

    private fun download(lat: Double, lon: Double, heightM: Double, base: String?, early: HorizonClient.ServerHorizon?): OwnBase {
        var got = early?.takeIf { it.terrain.base == base } ?: ask(lat, lon, heightM, base)
        // land below sea level kept at 0 m (the app holds no negative heights, e.g. the Dead Sea's shore): the eye stands on that
        // land's ground, not hundreds of metres above it
        got.set.points.firstOrNull()?.let { if (heightM <= 0 && it.ground < 0) got = ask(lat, lon, it.ground, base) }
        val point = got.set.points.firstOrNull() ?: throw java.io.IOException("no point in the answer")
        return OwnBase(lat, lon, heightM, got.terrain.base, point)
    }

    /** Tests: forget what failed and what was read. */
    @Synchronized
    internal fun forgetForTests() { folder = null; read.clear(); files = emptyList(); notBefore.clear(); retries.clear(); askedForHorizon.clear() }
}
