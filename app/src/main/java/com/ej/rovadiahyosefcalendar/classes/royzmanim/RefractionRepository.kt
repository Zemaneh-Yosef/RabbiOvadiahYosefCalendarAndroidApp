package com.ej.rovadiahyosefcalendar.classes.royzmanim

import android.content.Context
import android.util.Log
import com.ej.rovadiahyosefcalendar.classes.royzmanim.StarNightfall.HazeData
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONArray
import com.ej.rovadiahyosefcalendar.classes.ElevationSetting
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Everything the refraction-corrected zmanim need for one place, as the website's refraction-data.js /
 * refraction-snapshot.js / auto-atmosphere.js load it:
 *
 *  - provider:  the air per sunrise / sunset, best first: Open-Meteo path profiles (16 days; else a one-temperature forecast,
 *               NWS in the US or Open-Meteo), the refraction server's profiles (its forecast and climatology), the monthly
 *               normals at the spot (ERA5 via Open-Meteo, else NOAA's station normals), else the calculator's default model;
 *  - horizon:   the terrain horizon set of the official area around the point, for the visible sunrise;
 *  - haze:      CAMS's haze (averages and forecast), light pollution and the AERONET calibration, for Tzet by the stars.
 *
 * Stored per place in the app's files (the last [MAX_LOCATIONS] places): the horizon and normals until the server's terrain
 * changes, the forecast as a snapshot of the provider's answers (used with no network while younger than
 * [FORECAST_TTL_MS], shown while a new one loads up to [FORECAST_MAX_AGE_MS]), the haze. [cached] reads it synchronously, for
 * the first render; [load] fetches what is stale (blocking: call it off the main thread, or use [loadAsync]).
 */
object RefractionRepository {
    private const val TAG = "RefractionRepository"
    const val REFRACTION_SERVER = "https://hanetz.royzmanim.com/selfhost"
    const val FORECAST_TTL_MS = 3 * 60 * 60 * 1000L
    const val FORECAST_MAX_AGE_MS = 48 * 60 * 60 * 1000L
    private const val FORECAST_DAYS = 33
    const val HAZE_TTL_MS = 6 * 60 * 60 * 1000L
    private const val HAZE_CALIBRATION_MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
    private const val HAZE_NORMALS_MAX_AGE_MS = 365L * 24 * 60 * 60 * 1000
    internal const val MAX_LOCATIONS = 30
    private const val CACHE_VERSION = 2
    /** Bump when stored horizons must be fetched again everywhere (as the website's TERRAIN_VERSION). */
    const val TERRAIN_VERSION = "bare-earth-2"
    private const val TERRAIN_CHECK_MS = 24 * 60 * 60 * 1000L

    /** What a calculator is built with for a place; every field may be missing (offline, first run). */
    class RefractionData(
        val provider: AtmosphereProvider?,
        val horizon: HorizonSet?,
        val horizonAreaName: String?,
        val normals: EventNormals?,
        val haze: HazeData?,
        val forecastFetchedAt: Long?,
        val fromCache: Boolean,
        val notes: List<String>,
        val horizonRetryS: Int? = null,
        /** the forecast was fetched with dew points / relative humidity (the humidity setting) */
        val forecastHasHumidity: Boolean = false,
    )

    @Volatile private var dir: File? = null
    private val memory = ConcurrentHashMap<String, RefractionData>()
    private val referenceHaze = ConcurrentHashMap<String, HazeData>()
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "refraction-loader").apply { isDaemon = true } }
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(Double, Double) -> Unit>()

    /**
     * The installed app: its version and when it was installed or updated. Results computed by another build (whose calculation
     * may differ, also between two debug builds of the same version) are not reused (see RefractionSupport's fingerprint).
     */
    @Volatile
    internal var buildId: String = "unknown"
        private set

    /** Call once with any context (the files live in the app's private storage). */
    @JvmStatic
    fun init(context: Context) {
        if (dir != null) return
        val files = context.applicationContext.filesDir
        buildId = try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info)}@${info.lastUpdateTime}"
        } catch (e: Exception) { "unknown" }
        // earlier layouts are not read: drop them
        for (v in 1 until CACHE_VERSION) File(files, "refraction-v$v").takeIf { it.exists() }?.deleteRecursively()
        dir = File(files, "refraction-v$CACHE_VERSION").apply { mkdirs() }
    }

    /** Reads stored data off the main thread (see [cached]); its own thread, so a download in progress doesn't hold it up. */
    private val diskReader = Executors.newSingleThreadExecutor { r -> Thread(r, "refraction-disk").apply { isDaemon = true } }
    private val readsPending = ConcurrentHashMap.newKeySet<String>()

    private fun isMainThread(): Boolean = try {
        android.os.Looper.getMainLooper()?.isCurrentThread == true
    } catch (e: Throwable) {
        false// a plain JVM (unit tests): no main thread
    }

    private fun readInBackground(rawLat: Double, rawLon: Double, key: String) {
        if (!readsPending.add(key)) return
        diskReader.execute {
            val data = try { cached(rawLat, rawLon) } catch (e: Exception) { Log.e(TAG, "Reading the stored data failed", e); null }
            readsPending.remove(key)
            if (data != null) notifyListeners(rawLat, rawLon)
        }
    }

    /**
     * Reads the stored data of the place used most recently, in the background, so that it is in memory when the first screen
     * asks for it (it may then be drawn with it right away). Call when the app starts.
     */
    @JvmStatic
    fun preloadLastUsed() {
        val d = dir ?: return
        diskReader.execute {
            try {
                loadKnown()
                val newest = d.listFiles { f -> !f.name.startsWith("reference_") && (f.name.endsWith(".${Kind.FORECAST.file}.json") || isHorizonFile(f.name)) }
                    ?.maxByOrNull { it.lastModified() } ?: return@execute
                val id = placeFileId(newest.name) ?: return@execute
                val s = spotOf(newest.name, newest.name.substring(id.length)) ?: return@execute
                cached(s.lat, s.lon)
            } catch (e: Exception) {
                Log.e(TAG, "Preloading the stored data failed", e)
            }
        }
    }

    /** Tests: store in [folder] (null: nowhere, as before [init]) and forget everything held in memory. */
    internal fun useStorageForTests(folder: File?) {
        dir = folder
        knownLoaded = false
        known.clear()
        cells.clear()
        memory.clear()
        referenceHaze.clear()
        horizonRetries.clear()
        lastAttempt.clear()
        OwnBases.forgetForTests()
        RefractionSupport.forgetVisibleSunrisesForTests()
        ModelRuns.forgetRecordsForTests()
    }

    /** The folder the data are stored in (null before [init]). */
    @JvmStatic
    internal fun storageDir(): File? = dir

    /** Called (on the loader thread) when better data for a place arrives: recompute and redraw there. */
    @JvmStatic
    fun addListener(l: (Double, Double) -> Unit) { listeners.add(l) }

    @JvmStatic
    fun removeListener(l: (Double, Double) -> Unit) { listeners.remove(l) }

    /** Tell the listeners that something for a place (data, a visible sunrise) is now better. */
    @JvmStatic
    fun notifyListeners(lat: Double, lon: Double) = listeners.forEach { try { it(lat, lon) } catch (e: Exception) { Log.e(TAG, "listener failed", e) } }

    private val dataListeners = java.util.concurrent.CopyOnWriteArrayList<(Double, Double) -> Unit>()

    /**
     * Called (on the loader thread) only when new data for a place were loaded - not for a visible sunrise computed for some date
     * (see [RefractionSupport.addVisibleSunriseListener]). For what doesn't depend on the date the user looks at: the notifications,
     * the widget, the watch.
     */
    @JvmStatic
    fun addDataListener(l: (Double, Double) -> Unit) { dataListeners.add(l) }

    /** New data for a place landed: the screens (the listeners) and what works without one (the data listeners) are told. */
    internal fun notifyNewData(lat: Double, lon: Double) {
        notifyListeners(lat, lon)
        dataListeners.forEach { try { it(lat, lon) } catch (e: Exception) { Log.e(TAG, "data listener failed", e) } }
    }

    private fun placeId(lat: Double, lon: Double) = String.format(Locale.ROOT, "%.5f,%.5f", lat, lon)

    // ------------------------------------------------------------------------------------- which stored place serves a location
    //
    // A new GPS fix (every pull to refresh) lands metres from the last one. Each kind of data is reused from a stored place only
    // where its own source would answer with the same data - the same cell of the same grid - so neighbouring cells never share:
    //
    //  - horizon:   the server builds it for the official area (neighbourhood, village, city) containing the point, so it serves
    //               every location inside that area's outline (`outline=1`; just its box from a server without outlines - the
    //               smallest box where they overlap). A point in no known area gets a horizon for the point itself, which serves
    //               only within GPS noise.
    //  - forecast:  the weather model's cell around the observer, as Open-Meteo reported it. Several models are on projected
    //               grids (and Europe's mixes them), so a location must lie within half a cell of the reported centre: the
    //               circle inside the cell ([forecastCellRadiusM]).
    //  - normals:   the reanalysis cell Open-Meteo reported (ERA5-Land, 0.1 degrees; a coarser ERA5 cell holds that square too).
    //  - haze:      the CAMS cell Open-Meteo reported (0.4 degrees); a location within 0.125 degrees of its centre is surely in it.
    //  - sky:       the light-pollution atlas pixel the refraction server reads (30 arc-seconds from 85.0542 N, 180 W - as its
    //               light_pollution.py locates them), computed directly.
    //
    // Data whose source reported no cell (NWS or NOAA station fallbacks, a horizon for a point in no known area) serve only within
    // GPS noise.

    internal const val GPS_NOISE_M = 25.0
    private const val NORMALS_HALF_CELL_DEG = 0.05
    private const val HAZE_HALF_CELL_DEG = 0.125
    // the World Atlas grid as the refraction server reads it (zemaneh-shamayim light_pollution.py: TOP, LEFT, PX)
    private const val SKY_TOP = 85.0541668645001
    private const val SKY_LEFT = -180.00000000000003
    private const val SKY_PX = 0.008333330000000002
    private fun skyPixel(lat: Double, lon: Double) = Pair(Math.floor((SKY_TOP - lat) / SKY_PX), Math.floor((lon - SKY_LEFT) / SKY_PX))

    /** Half the cell of the finest model behind a place's forecast (see [OpenMeteoPath.chooseModel]): the circle inside it. */
    private fun forecastCellRadiusM(lat: Double, lon: Double): Double {
        val lonM = 111320.0 * kotlin.math.cos(Math.toRadians(lat))
        return when (OpenMeteoPath.chooseModel(lat, lon)) {
            "gem_seamless" -> 1_250.0                 // Canada: HRDPS 2.5 km
            // Europe and Israel: ICON-D2 0.02 degrees in central Europe, else ICON-EU 0.0625 degrees
            "icon_seamless" -> if (lat in 43.18..58.08 && lon in -3.94..20.34) 0.01 * lonM else 0.03125 * lonM
            else -> if (lat in 24.0..50.0 && lon in -125.0..-66.0) 1_500.0 // contiguous US: HRRR 3 km
                    else 0.055 * lonM                 // elsewhere: GFS 0.11 degrees
        }
    }

    private enum class Kind(val file: String) { HORIZON("static"), FORECAST("forecast"), NORMALS("normals"), HAZE("haze"), SKY("sky") }

    private class Spot(val lat: Double, val lon: Double) { val id = placeId(lat, lon) }

    /** The stored place each kind of data for a location comes from. */
    private class Places(val raw: Spot, val horizon: Spot, val forecast: Spot, val normals: Spot, val haze: Spot, val sky: Spot) {
        val key = "${horizon.id}|${forecast.id}|${normals.id}|${haze.id}|${sky.id}"
        val ids get() = setOf(horizon.id, forecast.id, normals.id, haze.id, sky.id)
    }

    private val known = ConcurrentHashMap<Kind, java.util.concurrent.CopyOnWriteArrayList<Spot>>()
    /**
     * Per place, what its stored data cover (the small "<place>.cells.json"): "horizon" {hasHorizon, bbox [s, w, n, e],
     * polygons (the area's outline as the server's areas.py keeps it: polygons of rings, outer first, each [lon, lat, ...])},
     * "forecast" / "normals" / "haze" [lat, lon] (the cell centre the source reported).
     */
    private val cells = ConcurrentHashMap<String, JSONObject>()
    @Volatile private var knownLoaded = false

    /**
     * The place part of a place's file name ("40.80855_-73.74143" of "40.80855_-73.74143.forecast.json"), or null for any other
     * file. The coordinates have dots of their own: the kind is what follows the last dot before ".json".
     */
    private fun placeFileId(fileName: String): String? {
        if (fileName.startsWith("reference_") || !fileName.endsWith(".json") && !fileName.endsWith(PACKED_HORIZON)) return null
        val id = fileName.removeSuffix(".json").removeSuffix(".bin").substringBeforeLast('.', "")
        if (id.isEmpty()) return null
        return if (spotOf(fileName, fileName.substring(id.length)) != null) id else null
    }

    /** How a stored horizon's file ends ([PackedHorizon]); as JSON when it can't be packed, or was stored by an older version of the app. */
    private const val PACKED_HORIZON = ".static.bin"
    private const val JSON_HORIZON = ".static.json"
    private fun isHorizonFile(name: String) = name.endsWith(PACKED_HORIZON) || name.endsWith(JSON_HORIZON)

    private fun spotOf(fileName: String, suffix: String): Spot? {
        // "<lat>_<lon>.<kind>.json"
        val parts = fileName.removeSuffix(suffix).split('_')
        val lat = parts.getOrNull(0)?.toDoubleOrNull()
        val lon = parts.getOrNull(1)?.toDoubleOrNull()
        return if (parts.size == 2 && lat != null && lon != null) Spot(lat, lon) else null
    }

    @Synchronized
    private fun loadKnown() {
        if (knownLoaded) return
        val d = dir ?: return
        knownLoaded = true
        d.listFiles { f -> f.name.endsWith(".cells.json") }?.forEach { f ->
            val s = spotOf(f.name, ".cells.json") ?: return@forEach
            readJson(f)?.let { cells[s.id] = it }
        }
        for (kind in Kind.entries) {
            for (suffix in if (kind == Kind.HORIZON) listOf(PACKED_HORIZON, JSON_HORIZON) else listOf(".${kind.file}.json")) {
                d.listFiles { f -> f.name.endsWith(suffix) && !f.name.startsWith("reference_") }?.forEach { f ->
                    val s = spotOf(f.name, suffix) ?: return@forEach
                    if (kind != Kind.HORIZON || cells[s.id]?.optJSONObject("horizon")?.optBoolean("hasHorizon") == true) remember(kind, s)
                }
            }
        }
    }

    private fun remember(kind: Kind, s: Spot) {
        val list = known.getOrPut(kind) { java.util.concurrent.CopyOnWriteArrayList() }
        if (list.none { it.id == s.id }) list.add(s)
    }

    /** Record what a place's data of one kind cover. */
    @Synchronized
    private fun setCell(id: String, kind: String, value: Any) {
        val j = JSONObject((cells[id] ?: JSONObject()).toString()).put(kind, value)
        cells[id] = j
        writeJson(null, fileFor(id, "cells"), j)
    }

    private fun cellOf(lat: Double, lon: Double) = JSONArray().put(lat).put(lon)

    /** What is kept of a horizon to find it again: whether there is one, and its area's box. */
    private fun areaJson(horizon: JSONObject?) = JSONObject().apply {
        put("hasHorizon", horizon != null)
        val area = horizon?.optJSONObject("area")
        area?.optJSONArray("bbox")?.takeIf { it.length() == 4 }?.let { put("bbox", it) }
        area?.optJSONArray("polygons")?.takeIf { it.length() > 0 }?.let { put("polygons", it) }
    }

    /** Even-odd over every ring of every polygon, as the server's areas.area_contains (rings flat [lon, lat, lon, lat, ...]). */
    private fun outlineContains(polygons: JSONArray, lat: Double, lon: Double): Boolean {
        for (p in 0 until polygons.length()) {
            val rings = polygons.optJSONArray(p) ?: continue
            var inside = false
            for (k in 0 until rings.length()) {
                val r = rings.optJSONArray(k) ?: continue
                var c = false
                var j = r.length() - 2
                var i = 0
                while (i + 1 < r.length()) {
                    val xi = r.optDouble(i); val yi = r.optDouble(i + 1); val xj = r.optDouble(j); val yj = r.optDouble(j + 1)
                    if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) c = !c
                    j = i
                    i += 2
                }
                if (c) inside = !inside
            }
            if (inside) return true
        }
        return false
    }

    internal fun metres(aLat: Double, aLon: Double, lat: Double, lon: Double): Double {
        val dy = (aLat - lat) * 111320.0
        val dx = (aLon - lon) * 111320.0 * kotlin.math.cos(Math.toRadians(lat))
        return kotlin.math.hypot(dx, dy)
    }

    /** Whether a stored place's data of this kind are the data its source would give at (lat, lon). */
    private fun serves(kind: Kind, s: Spot, lat: Double, lon: Double): Boolean {
        val c = cells[s.id]
        fun centre(name: String) = c?.optJSONArray(name)?.takeIf { it.length() == 2 }?.let { doubleArrayOf(it.optDouble(0), it.optDouble(1)) }
        fun lonDiff(a: Double, b: Double) = Math.abs(((a - b + 540.0) % 360.0) - 180.0)
        return when (kind) {
            Kind.HORIZON -> {
                val h = c?.optJSONObject("horizon")
                val b = h?.optJSONArray("bbox")
                if (b != null) lat in b.optDouble(0)..b.optDouble(2) && lon in b.optDouble(1)..b.optDouble(3)
                    && (h.optJSONArray("polygons")?.let { outlineContains(it, lat, lon) } ?: true)
                else metres(s.lat, s.lon, lat, lon) <= GPS_NOISE_M
            }
            Kind.FORECAST -> centre("forecast")?.let { metres(it[0], it[1], lat, lon) <= forecastCellRadiusM(lat, lon) }
                ?: (metres(s.lat, s.lon, lat, lon) <= GPS_NOISE_M)
            Kind.NORMALS -> centre("normals")?.let { Math.abs(it[0] - lat) <= NORMALS_HALF_CELL_DEG && lonDiff(it[1], lon) <= NORMALS_HALF_CELL_DEG }
                ?: (metres(s.lat, s.lon, lat, lon) <= GPS_NOISE_M)
            Kind.HAZE -> centre("haze")?.let { Math.abs(it[0] - lat) <= HAZE_HALF_CELL_DEG && lonDiff(it[1], lon) <= HAZE_HALF_CELL_DEG }
                ?: (metres(s.lat, s.lon, lat, lon) <= GPS_NOISE_M)
            Kind.SKY -> skyPixel(s.lat, s.lon) == skyPixel(lat, lon)
        }
    }

    /** The stored place whose data of this kind serve (lat, lon): for the horizon the smallest area, else the nearest. */
    private fun storedFor(kind: Kind, lat: Double, lon: Double): Spot? {
        val hits = known[kind]?.filter { serves(kind, it, lat, lon) } ?: return null
        if (kind == Kind.HORIZON) {
            hits.mapNotNull { s -> cells[s.id]?.optJSONObject("horizon")?.optJSONArray("bbox")?.let { b -> s to (b.optDouble(2) - b.optDouble(0)) * (b.optDouble(3) - b.optDouble(1)) } }
                .minByOrNull { it.second }?.let { return it.first }
        }
        return hits.minByOrNull { metres(it.lat, it.lon, lat, lon) }
    }

    private fun places(lat: Double, lon: Double): Places {
        loadKnown()
        val raw = Spot(lat, lon)
        return Places(
            raw,
            storedFor(Kind.HORIZON, lat, lon) ?: raw,
            storedFor(Kind.FORECAST, lat, lon) ?: raw,
            storedFor(Kind.NORMALS, lat, lon) ?: raw,
            storedFor(Kind.HAZE, lat, lon) ?: raw,
            storedFor(Kind.SKY, lat, lon) ?: raw,
        )
    }

    private fun readNormals(id: String): EventNormals? = EventNormals.fromJson(readJson(fileFor(id, Kind.NORMALS.file)))

    /** Light pollution (cd/m2). */
    private fun readSky(id: String): Double? = readJson(fileFor(id, Kind.SKY.file))?.let { WeatherHttp.numOrNull(it, "blpCdM2") }
    private fun fileFor(id: String, kind: String) = dir?.let { File(it, "${id.replace(',', '_')}.$kind.json") }

    private fun readJson(f: File?): JSONObject? = try { if (f != null && f.isFile) JSONObject(f.readText()) else null } catch (e: Exception) { null }

    private fun writeJson(id: String?, f: File?, j: JSONObject) = writeText(id, f) { it.write(j.toString()) }

    private fun writeText(id: String?, f: File?, write: (java.io.Writer) -> Unit) = writeFile(id, f) { tmp -> tmp.bufferedWriter().use(write) }

    /** Writes a file beside it and then puts it in its place, so a reader never sees half of it. @return whether it was stored */
    internal fun writeFile(id: String?, f: File?, write: (File) -> Unit): Boolean {
        if (f == null) return false
        return try {
            val tmp = File(f.parentFile, f.name + ".tmp")
            write(tmp)
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            if (id != null) prune(id)
            true
        } catch (e: Exception) {
            Log.w(TAG, "could not store ${f.name}", e)
            false
        }
    }

    // ------------------------------------------------------------------------------------- the stored horizon

    private fun horizonFile(id: String, suffix: String) = dir?.let { File(it, id.replace(',', '_') + suffix) }

    /** A place's stored horizon, not yet checked for a location, and (from an older version's file) when its terrain was last checked. */
    private fun readHorizon(id: String): Pair<HorizonClient.RawHorizon?, Long?>? {
        val packed = horizonFile(id, PACKED_HORIZON)?.takeIf { it.isFile }?.let { f ->
            try { PackedHorizon.unpack(f.readBytes()) } catch (e: Exception) { Log.w(TAG, "could not read ${f.name}", e); null }
        }
        return if (packed != null) Pair(packed, null) else HorizonClient.readStored(horizonFile(id, JSON_HORIZON))
    }

    /** Stores a place's (checked) horizon packed, in place of its JSON file. @return false: it can't be packed or written */
    @Synchronized
    private fun storePacked(id: String, horizon: HorizonClient.ServerHorizon): Boolean {
        val bytes = PackedHorizon.pack(horizon.meta, horizon.set) ?: return false
        if (!writeFile(id, horizonFile(id, PACKED_HORIZON)) { it.writeBytes(bytes) }) return false
        horizonFile(id, JSON_HORIZON)?.delete()
        return true
    }

    /** Packs a horizon an older version of the app stored as JSON, once. */
    @Synchronized
    private fun packStored(id: String, horizon: HorizonClient.ServerHorizon, terrainCheckedAt: Long?, jsonSize: Long) {
        // of another size: another horizon was downloaded meanwhile
        if (jsonSize == 0L || horizonFile(id, JSON_HORIZON)?.length() != jsonSize || cells[id]?.optBoolean("notPacked") == true) return
        if (terrainCheckedAt != null && (cells[id]?.optLong("terrainCheckedAt", 0L) ?: 0L) < terrainCheckedAt) setCell(id, "terrainCheckedAt", terrainCheckedAt)
        if (!storePacked(id, horizon)) setCell(id, "notPacked", true)// not tried again at every launch
    }

    /** The places the location being loaded draws on (each kind may come from a different one): never pruned. */
    @Volatile private var inUse: Set<String> = emptySet()

    /** Keep the files of the last MAX_LOCATIONS places (by last write); the parts of a load store side by side. */
    @Synchronized
    private fun prune(keepId: String) {
        val d = dir ?: return
        // only the places' own files ("<lat>_<lon>.<kind>.json"): not the reference haze, nor RefractionSupport's visible-sunrises.json
        val files = d.listFiles { f -> placeFileId(f.name) != null } ?: return
        val byPlace = files.groupBy { placeFileId(it.name)!! }
        if (byPlace.size <= MAX_LOCATIONS) return
        val keep = (inUse + keepId).map { it.replace(',', '_') }.toSet()
        byPlace.entries.filter { it.key !in keep }.sortedBy { e -> e.value.maxOf { it.lastModified() } }
            .take(byPlace.size - MAX_LOCATIONS).forEach { e ->
                e.value.forEach { it.delete() }
                val id = e.key.replace('_', ',')
                known.values.forEach { l -> l.removeAll { it.id == id } }
                cells.remove(id)
            }
    }

    // ------------------------------------------------------------------------------------- snapshot (stored forecast)

    private fun specToJson(spec: AtmosphereSpec): JSONObject = when (spec) {
        is SurfaceAir -> JSONObject().apply {
            put("temperatureC", spec.temperatureC)
            spec.pressureMb?.let { put("pressureMb", it) }; spec.heightM?.let { put("heightM", it) }
            spec.dewPointC?.let { put("dewPointC", it) }; spec.relativeHumidity?.let { put("relativeHumidity", it) }
            spec.source?.let { put("source", it) }; spec.key?.let { put("key", it) }
        }
        is PathAir -> JSONObject().apply {
            put("key", spec.identityKey); spec.source?.let { put("source", it) }
            put("path", JSONArray().also { a ->
                for (p in spec.path) a.put(JSONObject().apply {
                    put("distanceKm", p.distanceKm); if (p.water) put("water", true); p.skinC?.let { put("skinC", it) }
                    put("levels", JSONArray().also { la ->
                        for (l in p.levels) la.put(JSONObject().apply {
                            put("h", l.h); put("t", l.t); put("p", l.p); l.td?.let { put("td", it) }; l.rh?.let { put("rh", it) }
                        })
                    })
                })
            })
        }
    }

    private fun specFromJson(j: JSONObject): AtmosphereSpec? {
        val path = j.optJSONArray("path")
        if (path != null) return PathAir(ServerPathAtmosphere.parseProfiles(path), j.optString("key").ifEmpty { null }, j.optString("source").ifEmpty { null })
        if (!j.has("temperatureC")) return null
        return SurfaceAir(j.getDouble("temperatureC"), WeatherHttp.numOrNull(j, "pressureMb"), WeatherHttp.numOrNull(j, "heightM"),
            WeatherHttp.numOrNull(j, "dewPointC"), WeatherHttp.numOrNull(j, "relativeHumidity"), j.optString("source").ifEmpty { null }, j.optString("key").ifEmpty { null })
    }

    /** The provider's answers for every sunrise / sunset in a range (what is stored of a forecast). */
    private fun snapshotProvider(provider: AtmosphereProvider, geo: GeoLocation, from: LocalDate, days: Int): JSONObject {
        val table = JSONObject()
        for (i in 0 until days) {
            val date = from.plusDays(i.toLong())
            for (ev in SolarEvent.entries) {
                val spec = try { provider.airFor(date, ev, geo) } catch (e: Exception) { null } ?: continue
                table.put("$date|${ev.name.lowercase()}", specToJson(spec))
            }
        }
        return table
    }

    private fun providerFromSnapshot(table: JSONObject): AtmosphereProvider {
        val parsed = HashMap<String, AtmosphereSpec?>()
        return AtmosphereProvider { date, event, _ ->
            val k = "$date|${event.name.lowercase()}"
            synchronized(parsed) {
                if (!parsed.containsKey(k)) parsed[k] = table.optJSONObject(k)?.let { specFromJson(it) }
                parsed[k]
            }
        }
    }

    /**
     * Yesterday's air from the forecast stored before (null: none): a new forecast begins with today ([OpenMeteoPath.pastDays]), and
     * yesterday's times (last night's, a day swiped back, the watch's) keep the forecast they had.
     */
    private fun yesterdayFrom(stored: JSONObject?, lon: Double, humidity: Boolean): AtmosphereProvider? {
        if (stored == null || stored.optBoolean("humidity") != humidity) return null
        val old = stored.optJSONObject("table") ?: return null
        val kept = JSONObject()
        for (ev in SolarEvent.entries) {
            val k = "${yesterdayAt(lon)}|${ev.name.lowercase()}"
            old.optJSONObject(k)?.takeIf { it.optString("source") == "forecast" }?.let { kept.put(k, it) }
        }
        return if (kept.length() == 0) null else providerFromSnapshot(kept)
    }

    private fun yesterdayAt(lon: Double): LocalDate =
        Instant.ofEpochMilli(DataEnvironment.now() + (lon / 15 * 3600000).toLong()).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)

    // ------------------------------------------------------------------------------------- haze

    private fun hazeFromStored(st: JSONObject?, blpCdM2: Double? = null): HazeData? {
        if (st == null) return null
        val normals = HazeClient.seriesFromJson(st.optJSONObject("normals")) ?: return null
        if (normals.aod.isEmpty()) return null
        val fetchedAt = if (st.isNull("forecastFetchedAt")) null else st.optLong("forecastFetchedAt", 0).takeIf { it > 0 }
        val fresh = fetchedAt != null && DataEnvironment.now() - fetchedAt < FORECAST_MAX_AGE_MS
        val range = st.optJSONArray("normalsRange")
        return HazeData(
            normals = normals,
            forecast = if (fresh) HazeClient.seriesFromJson(st.optJSONObject("forecast")) else null,
            blpCdM2 = blpCdM2,
            forecastFetchedAt = if (fresh) fetchedAt else null,
            normalsRange = Pair(range?.optString(0).orEmpty(), range?.optString(1).orEmpty()),
            source = st.optString("source"),
            forecastSource = if (fresh) st.optString("forecastSource").ifEmpty { null } else null,
            aodScale = WeatherHttp.numOrNull(st, "aodScale"),
        )
    }

    /**
     * Haze for a place: stored parts reused while fresh, the rest fetched (reference: normals and calibration only), side by side.
     * The light pollution comes from `sky`, which may be a different stored place (see [SKY_M]).
     */
    private fun loadHaze(lat: Double, lon: Double, sky: Spot?, notes: MutableList<String>, force: Boolean, reference: Boolean, times: LoadTimes? = null): HazeData? {
        fun <T> timed(name: String, body: () -> T): T = if (times != null) times.time(name, body) else body()
        val id = placeId(lat, lon)
        val file = if (reference) dir?.let { File(it, "reference_${id.replace(',', '_')}.haze.json") } else fileFor(id, "haze")
        val st = readJson(file)
        val now = DataEnvironment.now()
        val normalsOk = st != null && st.optJSONObject("normals") != null && now - st.optLong("normalsFetchedAt", 0) < HAZE_NORMALS_MAX_AGE_MS
        val fetchedAt = if (st != null && st.has("forecastFetchedAt") && !st.isNull("forecastFetchedAt")) st.optLong("forecastFetchedAt", 0) else null
        val calibrationOk = st != null && st.has("calibratedAt") && now - st.optLong("calibratedAt", 0) < HAZE_CALIBRATION_MAX_AGE_MS
        // each part its own notes, put together in one order
        val normalsNotes = ArrayList<String>()
        val forecastNotes = ArrayList<String>()
        val skyNotes = ArrayList<String>()
        val calibrationNotes = ArrayList<String>()
        val normalsTask = fetch {
            if (normalsOk) null else timed("haze normals") { try { HazeClient.fetchHazeNormals(lat, lon) } catch (e: Exception) { normalsNotes.add("haze normals: ${e.message}"); null } }
        }
        // CAMS's forecast: again once CAMS has a newer run (NOAA's stand-in: after HAZE_TTL_MS)
        val forecastTask = fetch {
            val forecastOk = reference || (!force && fetchedAt != null && timed("haze run check") { hazeForecastState(st?.optString("forecastSource"), fetchedAt, lat, lon, network = true).current })
            if (forecastOk) null else timed("haze forecast") {
                try {
                    Pair(HazeClient.fetchHazeForecast(lat, lon), "cams")
                } catch (e: Exception) {
                    forecastNotes.add("haze forecast (Open-Meteo): ${e.message}")
                    try { Pair(HazeClient.fetchGefsHazeForecast(lat, lon), "gefs") } catch (e2: Exception) { forecastNotes.add("haze forecast (NOAA GEFS-Aerosols): ${e2.message}"); null }
                }
            }
        }
        val storedBlp = sky?.let { readSky(it.id) }
        val skyTask = fetch {
            val blp = if (reference || sky == null || storedBlp != null) null else timed("light pollution") {
                try { HazeClient.fetchLightPollution(REFRACTION_SERVER, sky.lat, sky.lon) } catch (e: Exception) { skyNotes.add("light pollution: ${e.message}"); null }
            }
            if (blp != null && sky != null) { writeJson(sky.id, fileFor(sky.id, Kind.SKY.file), JSONObject().put("blpCdM2", blp)); remember(Kind.SKY, sky) }
            blp
        }
        val scaleTask = fetch {
            if (calibrationOk) null else timed("haze calibration") {
                try { HazeClient.fetchHazeCalibration(REFRACTION_SERVER, lat, lon) } catch (e: Exception) { calibrationNotes.add("haze calibration: ${e.message}"); null }
            }
        }
        val normals = normalsTask.await()
        val fetchedFc = forecastTask.await()
        val blp = skyTask.await()
        val scale = scaleTask.await()
        notes.addAll(normalsNotes + forecastNotes + skyNotes + calibrationNotes)
        val fc = fetchedFc?.first
        val fcSrc = fetchedFc?.second
        val baseNormals = normals?.let { HazeClient.seriesToJson(it.normals) } ?: st?.optJSONObject("normals") ?: return null
        val out = JSONObject().apply {
            put("normals", baseNormals)
            put("normalsRange", normals?.let { JSONArray(listOf(it.normalsRange.first, it.normalsRange.second)) } ?: st?.optJSONArray("normalsRange") ?: JSONArray())
            put("source", normals?.source ?: st?.optString("source").orEmpty())
            put("normalsFetchedAt", if (normals != null) now else st!!.optLong("normalsFetchedAt"))
            put("forecast", fc?.let { HazeClient.seriesToJson(it) } ?: st?.optJSONObject("forecast") ?: JSONObject.NULL)
            put("forecastFetchedAt", if (fc != null) now else if (st != null && st.has("forecastFetchedAt") && !st.isNull("forecastFetchedAt")) st.getLong("forecastFetchedAt") else JSONObject.NULL)
            put("forecastSource", fcSrc ?: st?.optString("forecastSource").orEmpty())
            put("aodScale", scale ?: st?.let { WeatherHttp.numOrNull(it, "aodScale") } ?: JSONObject.NULL)
            if (scale != null) put("calibratedAt", now) else if (st != null && st.has("calibratedAt")) put("calibratedAt", st.getLong("calibratedAt"))
        }
        if (normals != null || fc != null || scale != null) writeJson(if (reference) null else id, file, out)
        if (!reference) {
            normals?.cell?.let { setCell(id, "haze", cellOf(it[0], it[1])) }
            remember(Kind.HAZE, Spot(lat, lon))
        }
        return hazeFromStored(out, blp ?: storedBlp)
    }

    /** The average haze of a reference place (e.g. Jerusalem's): normals and calibration only, stored apart. Blocking. */
    @JvmStatic
    fun loadReferenceHaze(lat: Double, lon: Double): HazeData? {
        val notes = ArrayList<String>()
        val h = loadHaze(lat, lon, null, notes, force = false, reference = true)
        if (notes.isNotEmpty()) Log.i(TAG, "Reference haze: $notes")
        h?.let { referenceHaze[placeId(lat, lon)] = it }
        return h
    }

    /** The stored average haze of a reference place (null until loadReferenceHaze stored it). */
    @JvmStatic
    fun readCachedReferenceHaze(lat: Double, lon: Double): HazeData? {
        val id = placeId(lat, lon)
        referenceHaze[id]?.let { return it }
        return hazeFromStored(readJson(dir?.let { File(it, "reference_${id.replace(',', '_')}.haze.json") }))?.also { referenceHaze[id] = it }
    }

    /** Whether a haze forecast fetched then is still the newest (see [ModelRuns]; NOAA's stand-in: after HAZE_TTL_MS). */
    private fun hazeForecastState(source: String?, fetchedAt: Long, lat: Double, lon: Double, network: Boolean): ModelRuns.State =
        if (source == "gefs") ModelRuns.State(DataEnvironment.now() - fetchedAt < HAZE_TTL_MS, fetchedAt + HAZE_TTL_MS)
        else ModelRuns.runState(ModelRuns.hazeDomains(lat, lon), fetchedAt, HAZE_TTL_MS, network)

    /** Whether a forecast fetched then is still the newest the place's models have (see [ModelRuns]). */
    private fun forecastState(fcLat: Double, fcLon: Double, fetchedAt: Long, network: Boolean): ModelRuns.State =
        ModelRuns.runState(ModelRuns.forecastDomains(fcLat, fcLon), fetchedAt, FORECAST_TTL_MS, network)

    /** Whether a failed request to the refraction server still got an answer from it (it can be reached). */
    private fun serverAnswered(e: java.io.IOException) = when (e) {
        is HorizonClient.HorizonPendingException, is HorizonRefusedException -> true
        is WeatherHttpException -> e.status in 200..499
        else -> false
    }

    /** The server answered with a horizon that can't be this location's terrain ([guardHorizon]). */
    private class HorizonRefusedException : java.io.IOException("refused (not this place's terrain)")

    /** The horizon if it can be this location's terrain ([AtmosphereGuard.horizonProblem]), else null, reported once. */
    private fun guardHorizon(horizon: HorizonClient.RawHorizon?, lat: Double, lon: Double, source: String): HorizonClient.RawHorizon? {
        if (horizon == null) return null
        val why = AtmosphereGuard.horizonProblem(horizon, lat, lon) ?: return horizon
        AtmosphereGuard.report("$source: $why", "terrain horizon")
        return null
    }

    // ------------------------------------------------------------------------------------- the climate envelope

    /** The envelope comes from 30-year means: fetched again after this. */
    private const val CLIMATE_MAX_AGE_MS = 90L * 24 * 60 * 60 * 1000

    /** Stored outside the place index, as the reference haze is (the pruning keeps "reference_" files). */
    private fun climateFile(lat: Double, lon: Double) = dir?.let { File(it, "reference_climate_${ClimateEnvelope.cellId(lat, lon).replace(',', '_')}.json") }

    /** The stored envelope for a place's cell into [ClimateEnvelope] (no network), and whether it is fresh. */
    private fun readClimateEnvelope(lat: Double, lon: Double): Boolean {
        val st = readJson(climateFile(lat, lon)) ?: return false
        val e = ClimateEnvelope.parse(st.optJSONObject("envelope")) ?: return false
        ClimateEnvelope.set(e)
        return DataEnvironment.now() - st.optLong("fetchedAt") < CLIMATE_MAX_AGE_MS
    }

    /**
     * Load the refraction server's climate envelope for a place into [ClimateEnvelope], where the guardrails' anomaly check reads it
     * when the place's monthly normals didn't download: the stored one, fetched (and stored) when missing or old. Never throws.
     * @return a note when the download failed
     */
    private fun loadClimateEnvelope(lat: Double, lon: Double): String? = try {
        if (readClimateEnvelope(lat, lon)) null else {
            val (status, text) = WeatherHttp.get("$REFRACTION_SERVER/v1/climate-envelope?lat=${String.format(Locale.ROOT, "%.4f", lat)}&lon=${String.format(Locale.ROOT, "%.4f", lon)}", 8000)
            when {
                status == 404 -> null// the server has no data for this place
                status !in 200..299 -> "climate envelope: HTTP $status"
                else -> {
                    val j = JSONObject(text)
                    val e = ClimateEnvelope.parse(j)
                    if (e == null) "climate envelope: unusable answer" else {
                        ClimateEnvelope.set(e)
                        climateFile(lat, lon)?.let { f -> writeJson(null, f, JSONObject().put("fetchedAt", DataEnvironment.now()).put("envelope", j)) }
                        null
                    }
                }
            }
        }
    } catch (e: Exception) {
        "climate envelope: ${e.message}"
    }

    // ------------------------------------------------------------------------------------- reading what is stored

    /** What earlier runs stored for this spot (memory first), for the first render; null when nothing is. Synchronous. */
    @JvmStatic
    fun cached(rawLat: Double, rawLon: Double): RefractionData? {
        if (dir == null) return null
        val p = places(rawLat, rawLon)
        memory[p.key]?.let { return it }
        if (isMainThread()) {
            // Reading and parsing the stored files (around 1.5 MB for a place) would hold up the screen: read them in the background
            // and tell the listeners, who redraw with them. Until then: no data (the calculator's default model).
            readInBackground(rawLat, rawLon, p.key)
            return null
        }
        val jsonSize = horizonFile(p.horizon.id, JSON_HORIZON)?.length() ?: 0L
        val stat = readHorizon(p.horizon.id)
        val fc = readJson(fileFor(p.forecast.id, Kind.FORECAST.file))?.takeIf { DataEnvironment.now() - it.optLong("fetchedAt") <= FORECAST_MAX_AGE_MS }
        val haze = hazeFromStored(readJson(fileFor(p.haze.id, Kind.HAZE.file)), readSky(p.sky.id))
        val normals = readNormals(p.normals.id)
        if (stat == null && fc == null && haze == null && normals == null) return null
        readClimateEnvelope(rawLat, rawLon)// for the guardrails, before the provider is used
        // a damaged stored horizon, or another place's (AtmosphereGuard), is not used: downloaded again
        val horizon = guardHorizon(stat?.first, rawLat, rawLon, "stored horizon")?.let { try { HorizonClient.ServerHorizon(it) } catch (e: Exception) { null } }
        val provider = Refraction.chainProviders(fc?.optJSONObject("table")?.let { providerFromSnapshot(it) }, normals?.provider())
        val data = RefractionData(provider, horizon?.set, horizon?.areaName, normals, haze, fc?.optLong("fetchedAt"), true, emptyList(),
            forecastHasHumidity = fc?.optBoolean("humidity") == true)
        memory[p.key] = data
        if (horizon != null) fetchers.execute { packStored(p.horizon.id, horizon, stat?.second, jsonSize) }
        return data
    }

    // ------------------------------------------------------------------------------------- loading

    /** Load in the background; listeners (and onDone) are told (with these coordinates) when it lands. */
    @JvmStatic
    @JvmOverloads
    fun loadAsync(lat: Double, lon: Double, force: Boolean = false, onDone: ((RefractionData) -> Unit)? = null) {
        loadInBackground(lat, lon, force, null) { data -> if (data != null) onDone?.invoke(data) }
    }

    /** How many times a place asks the server again for a horizon it is still building. */
    private const val HORIZON_RETRIES = 4
    private val horizonRetries = ConcurrentHashMap<String, Int>()
    private val retryScheduler by lazy {
        Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "refraction-retry").apply { isDaemon = true } }
    }

    /**
     * Loads on the loader thread, telling [RefractionStatus] (the screens' "adjusting the times" banner) when it starts and ends, and
     * asks the server again when it is still building the place's horizon (it says how long that takes).
     * @param heightM the elevation the calendar uses there, for the place's own base level (null: not known here)
     * @param onDone runs on the loader thread with the data, or null when the load failed
     */
    private fun loadInBackground(lat: Double, lon: Double, force: Boolean, heightM: Double?, onDone: ((RefractionData?) -> Unit)?) {
        RefractionStatus.downloadStarted(lat, lon)
        executor.execute {
            var data: RefractionData? = null
            try {
                val before = if (dir == null) null else memory[places(lat, lon).key]
                // the screens are redrawn with the times as soon as they are in, without waiting for the haze
                data = load(lat, lon, force, heightM) { notifyListeners(lat, lon) }
                if (data !== before) notifyNewData(lat, lon)
            } catch (e: Exception) {
                Log.e(TAG, "refraction data failed", e)
            } finally {
                val failed = data == null || if (RefractionSupport.weather) data.forecastFetchedAt == null || data.notes.any { it.startsWith("forecast download failed") }
                    else if (RefractionSupport.terrain) data.horizon == null && data.horizonRetryS == null
                    else data.haze == null
                val retryS = data?.takeIf { it.horizon == null }?.horizonRetryS
                val key = String.format(Locale.ROOT, "%.5f,%.5f", lat, lon)
                val retries = if (retryS == null) 0 else horizonRetries.merge(key, 1, Int::plus) ?: 1
                val retry = retryS != null && retries <= HORIZON_RETRIES
                if (retryS == null) horizonRetries.remove(key)
                RefractionStatus.downloadEnded(lat, lon, failed, retry)
                if (retry) {
                    retryScheduler.schedule({ loadInBackground(lat, lon, false, heightM, null) }, retryS!!.toLong() + 1, java.util.concurrent.TimeUnit.SECONDS)
                }
                try { onDone?.invoke(data) } catch (e: Exception) { Log.e(TAG, "onDone failed", e) }
            }
        }
    }

    /**
     * Load everything for one spot (blocking). Never throws for network failures: missing pieces come back null and are
     * listed in `notes`. With a fresh stored forecast no forecast request is made at all. Each kind of data is read from, and
     * fetched for, the stored place that serves this spot for it (see [places]).
     *
     * The parts (the forecast, the server's profiles, the horizon, the normals, the climate envelope, the haze) don't depend on
     * one another, so they are fetched side by side: a load takes as long as its slowest part, not all of them one after another.
     * The haze and its light pollution are only for Tzet by the stars and the horizon views, so the times don't wait for them:
     * when they are still loading once the rest is in, `onEarly` gets the data with the stored haze (the screens are redrawn with
     * it), and the call returns once the haze is in too.
     * @param heightM the elevation the calendar uses there: with it, the place's own base level is loaded too ([OwnBases])
     * @param onEarly runs on the calling thread with the data without the new haze, only when the haze is still loading
     */
    @JvmStatic
    @JvmOverloads
    fun load(rawLat: Double, rawLon: Double, force: Boolean = false, heightM: Double? = null, onEarly: ((RefractionData) -> Unit)? = null): RefractionData {
        val times = LoadTimes()
        val p = places(rawLat, rawLon)
        inUse = p.ids
        val now = DataEnvironment.now()
        // reading a place counts as using it, for the pruning by age
        for (s in p.ids) {
            for (k in Kind.entries) fileFor(s, k.file)?.takeIf { it.isFile }?.setLastModified(now)
            horizonFile(s, PACKED_HORIZON)?.takeIf { it.isFile }?.setLastModified(now)
        }

        // what the settings use: nothing is downloaded for the rest (what is stored stays, for when it is turned on again)
        val useWeather = RefractionSupport.weather
        val useTerrain = RefractionSupport.terrain
        val useHaze = RefractionSupport.hazeTzet
        val useHumidity = RefractionSupport.humidity
        val stat = readHorizon(p.horizon.id)
        val storedForecast = readJson(fileFor(p.forecast.id, Kind.FORECAST.file))
        val fcLat = p.forecast.lat
        val fcLon = p.forecast.lon
        val geo = GeoLocation(p.forecast.id, fcLat, fcLon, 0.0, java.time.ZoneOffset.UTC)

        // each part keeps its own notes: they are put together in one order whichever finishes first
        val climateNotes = ArrayList<String>()
        val hazeNotes = ArrayList<String>()
        val horizonNotes = ArrayList<String>()
        val normalsNotes = ArrayList<String>()
        val forecastNotes = ArrayList<String>()

        // in place before the provider is used (the guardrails read it then): waited for before the forecast is stored
        val climate = fetch { if (useWeather) times.time("climate envelope") { loadClimateEnvelope(rawLat, rawLon) }?.let { climateNotes.add(it) } }

        val hazeTask = fetch { if (useHaze) times.time("haze") { loadHaze(p.haze.lat, p.haze.lon, p.sky, hazeNotes, force, reference = false, times) } else null }

        // the stored horizon, checked about once a day against the server's terrain, downloaded again only where that changed
        val horizonTask = fetch { times.time("horizon") { loadHorizon(p, stat, rawLat, rawLon, now, force, useTerrain, horizonNotes) }.also { (h, _) ->
            // with the horizon, so that the first times shown are already the person's own
            if (h != null && useTerrain && heightM != null) times.time("own base level") { OwnBases.load(rawLat, rawLon, heightM, h.set, horizonNotes) }
        } }

        val normalsTask = fetch {
            val storedNormals = readNormals(p.normals.id)
            // normals stored without dew points are fetched again when humidity is wanted (and kept if that fails)
            var normals = if (useHumidity && storedNormals != null && storedNormals.sunriseDewC == null) null else storedNormals
            if (normals == null && useWeather) times.time("normals") {
                val nLat = p.normals.lat
                val nLon = p.normals.lon
                normals = try { OpenMeteo.fetchNormals(nLat, nLon, humidity = useHumidity) } catch (e: Exception) { normalsNotes.add("Open-Meteo normals: ${e.message}"); null }
                if (normals == null) normals = try { Nws.fetchNearestNormals(nLat, nLon) } catch (e: Exception) { null }
                if (normals == null) normals = storedNormals
                if (normals != null && normals !== storedNormals) {
                    writeJson(p.normals.id, fileFor(p.normals.id, Kind.NORMALS.file), normals!!.toJson())
                    normals!!.cell?.let { setCell(p.normals.id, "normals", cellOf(it[0], it[1])) }
                    remember(Kind.NORMALS, p.normals)
                }
            }
            normals
        }

        // ── the forecast: path profiles (else one temperature), and the server's profiles, side by side ──
        val forecastTask = fetch {
            if (!useWeather) return@fetch null
            // current: no model behind it has published a newer run since it was fetched (ModelRuns)
            // a forecast stored without humidity is fetched again when humidity is wanted
            val fresh = !force && storedForecast != null && (!useHumidity || storedForecast.optBoolean("humidity"))
                && times.time("forecast run check") { forecastState(fcLat, fcLon, storedForecast.optLong("fetchedAt"), network = true).current }
            if (fresh) return@fetch FetchedForecast(true, null, null)
            val serverNotes = ArrayList<String>()
            val server = fetch {
                times.time("server profiles") {
                    try {
                        ServerPathAtmosphere(REFRACTION_SERVER, fcLat, fcLon).also { o ->
                            o.lastError?.let { serverNotes.add("refraction server: ${it.message}") } ?: run { if (o.eventCount == 0) serverNotes.add("refraction server: no data for this place") }
                        }
                    } catch (e: Exception) { serverNotes.add("refraction server: ${e.message}"); null }
                }
            }
            val path = times.time("Open-Meteo path") {
                try {
                    OpenMeteoPath.create(fcLat, fcLon, humidity = useHumidity).also { o -> o.lastError?.let { forecastNotes.add("Open-Meteo path profiles (partly): ${it.message}") } }
                } catch (e: Exception) { forecastNotes.add("Open-Meteo path profiles: ${e.message}"); null }
            }
            val single: FetchedProvider? = if (path != null) null else times.time("one-temperature forecast") {
                try { Nws.createAtmosphere(fcLat, fcLon) } catch (e: Exception) {
                    if (!(e.message ?: "").let { it.contains("(404)") || it.contains("US only") }) forecastNotes.add("NWS: ${e.message}")
                    try { OpenMeteo.createAtmosphere(fcLat, fcLon, humidity = useHumidity) } catch (e2: Exception) { forecastNotes.add("Open-Meteo forecast: ${e2.message}"); null }
                }
            }
            val serverPaths = server.await()
            forecastNotes.addAll(serverNotes)
            FetchedForecast(false, path ?: single, serverPaths, path?.cell)
        }

        val (horizon, horizonRetryS) = horizonTask.await()
        val normals = normalsTask.await()
        val fetched = forecastTask.await()
        climate.await()

        var provider: AtmosphereProvider? = null
        var fetchedAt: Long? = null
        var fromCache = false
        var hasHumidity = false
        if (!useWeather) {
            // ── the weather is off: the terrain and the haze only, with the default refraction ──
        } else if (fetched!!.fresh) {
            // ── fresh forecast in storage: no Open-Meteo request ──
            forecastNotes.add("forecast from storage (${(now - storedForecast!!.optLong("fetchedAt")) / 60000} min old)")
            provider = Refraction.chainProviders(providerFromSnapshot(storedForecast.getJSONObject("table")), normals?.provider())
            fetchedAt = storedForecast.optLong("fetchedAt")
            fromCache = true
            hasHumidity = storedForecast.optBoolean("humidity")
        } else {
            val forecast = fetched.forecast
            val serverPaths = fetched.serverPaths
            val gotForecast = forecast != null || (serverPaths?.eventCount ?: 0) > 0
            if (gotForecast) {
                provider = Refraction.chainProviders(forecast, yesterdayFrom(storedForecast, fcLon, useHumidity), serverPaths, normals?.provider())
                times.time("snapshot") {
                    writeJson(p.forecast.id, fileFor(p.forecast.id, Kind.FORECAST.file), JSONObject().apply {
                        put("fetchedAt", now)
                        if (useHumidity) put("humidity", true)
                        put("table", snapshotProvider(provider!!, geo, yesterdayAt(fcLon), FORECAST_DAYS))
                    })
                }
                fetched.cell?.let { setCell(p.forecast.id, "forecast", cellOf(it[0], it[1])) }
                remember(Kind.FORECAST, p.forecast)
                fetchedAt = now
                hasHumidity = useHumidity
            } else if (storedForecast != null && now - storedForecast.optLong("fetchedAt") <= FORECAST_MAX_AGE_MS) {
                // offline / every source failed: a stored forecast (even past its TTL) beats the normals
                forecastNotes.add("forecast download failed; using the stored one")
                provider = Refraction.chainProviders(providerFromSnapshot(storedForecast.getJSONObject("table")), normals?.provider())
                fetchedAt = storedForecast.optLong("fetchedAt")
                fromCache = true
                hasHumidity = storedForecast.optBoolean("humidity")
            } else {
                provider = normals?.provider()
            }
        }
        fun dataWith(haze: HazeData?, hazeNotes: List<String>) = RefractionData(
            provider, horizon?.set, horizon?.areaName, if (useWeather) normals else null, haze, fetchedAt, fromCache,
            climateNotes + hazeNotes + horizonNotes + normalsNotes + forecastNotes, horizonRetryS, hasHumidity,
        )
        // what was just stored may now serve this spot from other places: key the data both ways
        fun keep(d: RefractionData) {
            memory[p.key] = d
            memory[places(rawLat, rawLon).key] = d
        }

        val readyMs = times.elapsedMs()
        val early = onEarly != null && useHaze && !hazeTask.isDone
        if (early) {
            val d = dataWith(if (useHaze) hazeFromStored(readJson(fileFor(p.haze.id, Kind.HAZE.file)), readSky(p.sky.id)) else null, emptyList())
            keep(d)
            try { onEarly!!(d) } catch (e: Exception) { Log.e(TAG, "onEarly failed", e) }
        }
        val result = dataWith(hazeTask.await(), hazeNotes)
        keep(result)
        Log.i(TAG, "Weather data: ${times.summary(readyMs, early)}")
        if (result.notes.isNotEmpty()) Log.i(TAG, "refraction data for ${p.key}: ${result.notes}")
        return result
    }

    /** The forecast part of a load: whether the stored one is still current, else what was fetched (each may be null). */
    private class FetchedForecast(val fresh: Boolean, val forecast: AtmosphereProvider?, val serverPaths: ServerPathAtmosphere?, val cell: DoubleArray? = null)

    /** The stored horizon, checked about once a day against the server's terrain, downloaded again only where that changed. */
    private fun loadHorizon(p: Places, stat: Pair<HorizonClient.RawHorizon?, Long?>?, rawLat: Double, rawLon: Double, now: Long, force: Boolean, useTerrain: Boolean,
                            notes: MutableList<String>): Pair<HorizonClient.ServerHorizon?, Int?> {
        val hLat = p.horizon.lat
        val hLon = p.horizon.lon
        // a damaged stored horizon, or another place's (AtmosphereGuard), is not used: downloaded again
        val storedHorizon = guardHorizon(stat?.first, rawLat, rawLon, "stored horizon")
        /** a horizon that can't be this place's terrain: refused (the stored one is kept, else none) */
        fun guarded(h: HorizonClient.RawHorizon): HorizonClient.RawHorizon = guardHorizon(h, rawLat, rawLon, "server horizon") ?: throw HorizonRefusedException()
        // kept in the place's cells since the check is daily (rewriting the horizon for it was a ~10 MB file a day); older files carry it
        val storedCheckedAt = maxOf(stat?.second ?: 0L, cells[p.horizon.id]?.optLong("terrainCheckedAt", 0L) ?: 0L).takeIf { it > 0 }
        var terrainCheckedAt = storedCheckedAt
        var horizonRetryS: Int? = null
        val horizonJson: HorizonClient.RawHorizon? = if (!useTerrain) storedHorizon else try {
            when {
                storedHorizon == null -> guarded(HorizonClient.fetchHorizonForArea(REFRACTION_SERVER, hLat, hLon, version = TERRAIN_VERSION)).also { terrainCheckedAt = now }
                !force && terrainCheckedAt != null && now - terrainCheckedAt!! < TERRAIN_CHECK_MS -> storedHorizon
                else -> {
                    val current = HorizonClient.fetchTerrainVersion(REFRACTION_SERVER, hLat, hLon)
                    if (HorizonClient.sameTerrain(current, HorizonClient.terrainOf(storedHorizon.meta))) { terrainCheckedAt = now; storedHorizon }
                    else {
                        notes.add("terrain changed here: horizon downloaded again")
                        // a new URL, so a cached copy of the old one isn't used
                        guarded(HorizonClient.fetchHorizonForArea(REFRACTION_SERVER, hLat, hLon, version = "$TERRAIN_VERSION.${current.layers ?: "-"}.${current.fine ?: "-"}.${current.algo}.${current.base ?: "-"}")).also { terrainCheckedAt = now }
                    }
                }
            }.also { if (it !== storedHorizon || terrainCheckedAt == now) ElevationSetting.reportServerReachable(true) }
        } catch (e: Exception) {
            notes.add("horizon: ${e.message}")
            if (e is HorizonClient.HorizonPendingException) horizonRetryS = e.retryAfterS
            // the elevation setting's default falls back to the old one (on in Israel only) while the server can't be reached:
            // no connection, or no answer from it (a server error). An answer that something is missing or still building is one.
            if (e is java.io.IOException) ElevationSetting.reportServerReachable(serverAnswered(e))
            storedHorizon
        }
        val horizon = horizonJson?.let { try { HorizonClient.ServerHorizon(it) } catch (e: Exception) { notes.add("horizon: ${e.message}"); null } }
        val downloaded = horizonJson?.text
        if (horizonJson != null && horizonJson !== storedHorizon && downloaded != null) {
            if (horizon == null || !storePacked(p.horizon.id, horizon)) {
                // the answer's text as it came, around it the stored file's object: no JSON tree of the set is built to store it
                val stored = writeFile(p.horizon.id, horizonFile(p.horizon.id, JSON_HORIZON)) { tmp ->
                    tmp.bufferedWriter().use { w ->
                        w.write("{\"horizon\":")
                        w.write(downloaded)
                        terrainCheckedAt?.let { w.write(",\"terrainCheckedAt\":$it") }
                        w.write("}")
                    }
                }
                if (stored) horizonFile(p.horizon.id, PACKED_HORIZON)?.delete()// the older one
            }
            setCell(p.horizon.id, "horizon", areaJson(horizonJson.meta))
            remember(Kind.HORIZON, p.horizon)
        }
        if (horizonJson != null && terrainCheckedAt != null && terrainCheckedAt != storedCheckedAt) setCell(p.horizon.id, "terrainCheckedAt", terrainCheckedAt!!)
        return Pair(horizon, horizonRetryS)
    }

    /** Runs the parts of a load side by side; they mostly wait on the network. */
    private val fetchers = Executors.newCachedThreadPool { r -> Thread(r, "refraction-fetch").apply { isDaemon = true } }

    private fun <T> fetch(body: () -> T): java.util.concurrent.Future<T> = fetchers.submit(java.util.concurrent.Callable { body() })

    private fun <T> java.util.concurrent.Future<T>.await(): T =
        try { get() } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e }

    /** How long each part of a load took (wall clock), for the log; only the parts that ran are listed. */
    private class LoadTimes {
        private val t0 = System.nanoTime() // clock-read-ok: a duration, for the log
        private val ms = ConcurrentHashMap<String, Long>()

        fun elapsedMs() = (System.nanoTime() - t0) / 1_000_000 // clock-read-ok

        fun <T> time(name: String, body: () -> T): T {
            val start = System.nanoTime() // clock-read-ok
            try { return body() } finally { ms[name] = (System.nanoTime() - start) / 1_000_000 } // clock-read-ok
        }

        /** "2840 ms, times ready at 2100 ms; Open-Meteo path 1980 ms, ...": the parts in a fixed order. */
        fun summary(readyMs: Long, early: Boolean): String {
            val parts = listOf("forecast run check", "Open-Meteo path", "one-temperature forecast", "server profiles", "snapshot", "horizon", "own base level",
                "normals", "climate envelope", "haze", "haze run check", "haze normals", "haze forecast", "haze calibration", "light pollution")
                .mapNotNull { n -> ms[n]?.let { "$n $it ms" } }
            val total = elapsedMs()
            val ready = if (early) ", times ready at $readyMs ms (the haze came after)" else ""
            return "$total ms$ready; " + parts.joinToString(", ")
        }
    }

    private val lastAttempt = ConcurrentHashMap<String, Long>()
    internal const val RETRY_MS = 10 * 60 * 1000L

    /**
     * Load in the background when the place's forecast is stale (or there is none), at most every 10 minutes per place - so a
     * screen that rebuilds its calendar whenever new data arrive never loops while offline. Listeners are told when it lands.
     * @param heightM the elevation the screen's calendar uses (null: a screen that shows no elevated times)
     */
    @JvmStatic
    @JvmOverloads
    fun ensureFresh(rawLat: Double, rawLon: Double, heightM: Double? = null) {
        lastAsked = Asked(rawLat, rawLon, heightM ?: lastAsked?.takeIf { it.lat == rawLat && it.lon == rawLon }?.heightM)
        val h = lastAsked?.heightM
        // checking whether the data are stale reads them from storage: never on the main thread (the screens call this)
        if (isMainThread()) diskReader.execute { refreshIfStale(rawLat, rawLon, h, null) } else refreshIfStale(rawLat, rawLon, h, null)
    }

    /**
     * Like [ensureFresh], for when no screen is showing (RefractionRefreshJob, for the notifications and the widget): doesn't
     * change the place the screens keep fresh.
     * @param onDone runs on the loading thread once the load finished (also when it failed), only if one was started
     * @return whether a load was started (false too when reading what is stored failed: it is logged, never thrown, because this runs
     * on the disk reader's thread, where an uncaught exception would close the app)
     */
    @JvmStatic
    fun refreshIfStale(rawLat: Double, rawLon: Double, heightM: Double?, onDone: Runnable?): Boolean = try {
        refreshIfStaleOrThrow(rawLat, rawLon, heightM, onDone)
    } catch (e: Exception) {
        Log.e(TAG, "Checking whether the refraction data are stale failed", e)
        false
    }

    private fun refreshIfStaleOrThrow(rawLat: Double, rawLon: Double, heightM: Double?, onDone: Runnable?): Boolean {
        if (dir == null || !RefractionSupport.enabled) return false
        if (rawLat == 0.0 && rawLon == 0.0) return false// no location yet (the app starts with 0, 0 until it has one)
        val key = places(rawLat, rawLon).key
        if (RefractionSupport.weather) {
            // a fresh forecast is enough, unless the haze was just turned on and isn't loaded yet
            val hazeOk = !RefractionSupport.hazeTzet || cached(rawLat, rawLon)?.haze != null
            // and unless humidity was just turned on and the forecast was fetched without it
            val humidityOk = !RefractionSupport.humidity || cached(rawLat, rawLon)?.forecastHasHumidity == true
            if (memory[key]?.fromCache == false && forecastStaleIn(rawLat, rawLon) > 0 && hazeOk && humidityOk) return false
            if (cached(rawLat, rawLon) != null && forecastStaleIn(rawLat, rawLon) > 0 && hazeOk && humidityOk && (memory[key]?.horizon != null || !RefractionSupport.terrain)) return false
        } else {
            // no weather: the stored horizon is enough, and the haze forecast while fresh
            val stored = cached(rawLat, rawLon)
            val terrainOk = !RefractionSupport.terrain || stored?.horizon != null
            val hazeOk = !RefractionSupport.hazeTzet || hazeStaleIn(stored, rawLat, rawLon) > 0
            if (stored != null && terrainOk && hazeOk) return false
        }
        val now = DataEnvironment.now()
        val last = lastAttempt[key]
        if (last != null && now - last < RETRY_MS) return false
        lastAttempt[key] = now
        loadInBackground(rawLat, rawLon, false, heightM) { onDone?.run() }// listeners are told with the caller's coordinates
        return true
    }

    /**
     * The weather, terrain, haze or humidity switch changed: what is in memory was loaded for the old settings. Forget it (it is read again from
     * storage) and the last attempts, so that the place shown is loaded at once with the new settings.
     */
    @JvmStatic
    fun settingsChanged() {
        memory.clear()
        lastAttempt.clear()
        lastAsked?.let { ensureFresh(it.lat, it.lon, it.heightM) }
    }

    /** The place a screen last asked to keep fresh. */
    @Volatile private var lastAsked: Asked? = null
    private class Asked(val lat: Double, val lon: Double, val heightM: Double?)

    /** Floor for the next refraction check (e.g. when offline), so a failure doesn't loop. */
    private const val MIN_RECHECK_MS = 60 * 1000L

    /**
     * For while the app is on screen: refresh the place last shown when a newer model run is out behind its forecast or haze (so a
     * screen left open gets it, as on opening it), and say how long until it is worth checking again: when the next run is due,
     * or when Open-Meteo said to wait (Retry-After). Listeners are told when new data land.
     */
    @JvmStatic
    fun refreshLastPlace(): Long {
        val p = lastAsked ?: return RETRY_MS
        ensureFresh(p.lat, p.lon, p.heightM)
        val staleIn = when {
            RefractionSupport.weather -> forecastStaleIn(p.lat, p.lon)
            RefractionSupport.hazeTzet -> hazeStaleIn(cached(p.lat, p.lon), p.lat, p.lon)
            else -> 0
        }
        val blocked = WeatherHttp.openMeteoBlockedUntil()
        if (blocked > 0) return maxOf(MIN_RECHECK_MS, blocked - DataEnvironment.now() + 1_000)
        // stale now (a load is under way, or failed offline): look again after the retry interval
        return if (staleIn > 0) maxOf(MIN_RECHECK_MS, staleIn + 1_000) else RETRY_MS
    }

    /** Milliseconds until the stored haze forecast should be fetched again (0 = now / none). */
    private fun hazeStaleIn(data: RefractionData?, lat: Double, lon: Double): Long {
        val haze = data?.haze ?: return 0
        val at = haze.forecastFetchedAt ?: return 0
        val s = hazeForecastState(haze.forecastSource, at, lat, lon, network = !isMainThread())
        return if (s.current) maxOf(0, s.nextCheckAt - DataEnvironment.now()) else 0
    }

    /**
     * Milliseconds until a place's stored forecast should be fetched again (0 = now / none): when the next run of its models is due
     * (see [ModelRuns]; on the main thread from the run records already read, else [FORECAST_TTL_MS] after it was fetched).
     */
    @JvmStatic
    fun forecastStaleIn(rawLat: Double, rawLon: Double): Long {
        val at = cached(rawLat, rawLon)?.forecastFetchedAt ?: return 0
        val fc = places(rawLat, rawLon).forecast
        val s = forecastState(fc.lat, fc.lon, at, network = !isMainThread())
        return if (s.current) maxOf(0, s.nextCheckAt - DataEnvironment.now()) else 0
    }
}
