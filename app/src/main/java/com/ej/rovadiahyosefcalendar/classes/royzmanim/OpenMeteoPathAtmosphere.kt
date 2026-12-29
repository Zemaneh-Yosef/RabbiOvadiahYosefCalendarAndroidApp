package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.Future
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * A point the air is wanted for. [groundM]: the ground's height there (null: our terrain's). [dates]: the only dates it is wanted on
 * (null: all).
 */
internal class AirObserver(val lat: Double, val lon: Double, val groundM: Double? = null, val dates: List<LocalDate>? = null)

/**
 * The model's answer for one of its cells, or for a point blended from several (NaN: missing). [times]: unix seconds. [levels]: the
 * pressure levels it has any value at. [cell]: the centre of the cell the model answered from, not the point asked. [waterShare]: of a
 * path's point, how much of it the model has as water, 0 to 1.
 */
internal class WeatherSeries(val times: LongArray, val cols: Map<String, DoubleArray>, val elevation: Double, val levels: List<Int>, val cell: DoubleArray?,
                             val waterShare: Double = 0.0) {
    /** Whether the model has a cell (asked for at its own height) as water: Open-Meteo gives those the height 0. */
    val isWater get() = elevation == 0.0

    fun with(cols: Map<String, DoubleArray> = this.cols, elevation: Double = this.elevation, waterShare: Double = this.waterShare) =
        WeatherSeries(times, cols, elevation, levels, cell, waterShare)

    /** Value of an hourly column at time t (epoch ms), linear; NaN outside or at gaps. */
    fun at(name: String, t: Double): Double {
        val col = cols[name] ?: return Double.NaN
        if (times.isEmpty()) return Double.NaN
        val x = (t / 1000 - times[0]) / 3600
        if (!(x >= 0 && x <= times.size - 1)) return Double.NaN
        val i = min(floor(x).toInt(), times.size - 2)
        val f = x - i
        val a = col.getOrElse(i) { Double.NaN }
        val b = col.getOrElse(i + 1) { Double.NaN }
        if (a.isNaN() || b.isNaN()) return if (f < 0.5) a else b
        return a + (b - a) * f
    }
}

/** Weather cells already asked for, by model, dates, variables and place: what one atmosphere asked serves another loaded with it. */
internal class WeatherCells {
    class Cell(private val answer: Future<List<WeatherSeries>>, private val index: Int) { fun await() = answer.await()[index] }
    private val cells = HashMap<String, Cell>()

    /**
     * The answers for [keys]; those not asked for yet are, by [ask], in parts of [size] in their order. One that fails is asked for again
     * the next time.
     */
    @Synchronized
    fun get(keys: List<String>, size: Int, ask: (List<String>) -> List<WeatherSeries>): List<Cell> {
        for (part in keys.filter { it !in cells }.chunked(size)) {
            val answer = fetch { try { ask(part) } catch (e: Exception) { forget(part); throw e } }
            part.forEachIndexed { i, k -> cells[k] = Cell(answer, i) }
        }
        return keys.map { cells[it]!! }
    }

    @Synchronized
    private fun forget(keys: List<String>) { cells.keys.removeAll(keys.toSet()) }
}

/**
 * The air along the whole line of sight from Open-Meteo (port of the website's open-meteo-path.js): for each sunrise and sunset of the
 * days ahead ([OpenMeteoPath.forecastDays]), model temperature profiles (2 m plus pressure levels) at 0, 10, 25, 50, 100, 150, 200, 300
 * and 400 km along the Sun's direction, from the model chosen for the place, GFS where it ends; never a mix within one event.
 *
 * Points from 10 km on are asked for at the corners of a lattice as fine as the model's cells and blended between them, so that no step
 * across a cell's edge changes the whole column; from 200 km on the nearest corner does. The observer's own column is one cell's, at the
 * ground's real height. Water cells that are lakes are put at the lake's height. See CALCULATION-INVARIANTS.md.
 */
internal class OpenMeteoPathAtmosphere private constructor(private val observers: List<AirObserver>, private val events: List<SolarEvent>, private val options: Options) : AtmosphereProvider {
    /**
     * [days]: null: [OpenMeteoPath.forecastDays]. [seaSurfaceTemperature]: also that of the points on open water (for the calculator's sea
     * surface layer). [shared]: cells already asked for by atmospheres loaded together.
     */
    class Options(val days: Int? = null, val humidity: Boolean = false, val seaSurfaceTemperature: Boolean = false, val sunsetAirCorrection: Boolean = true,
                  val timeoutMs: Int = 60000, val shared: WeatherCells? = null)

    private class Fan(val observer: Int, val event: SolarEvent, val az: Double, val idx: IntArray)
    private class Range(val start: Double, val end: Double)

    /** What a download gave. */
    private class Loaded(val fc: List<WeatherSeries>, val fb: List<WeatherSeries>, val marine: Map<Int, WeatherSeries>, val water: Set<Int>, val stamp: String,
                         val coverage: Range, val problem: Exception?, val cell: DoubleArray?)

    /** A problem the data are usable without. */
    private class Problem { @Volatile var last: Exception? = null }

    private val latitude = observers[0].lat
    private val longitude = observers[0].lon
    private val fetchedAt = DataEnvironment.now()
    val model = OpenMeteoPath.chooseModel(latitude, longitude)
    val fallbackModel = OpenMeteoPath.FALLBACK_MODEL.takeIf { it != model }
    private val cells = options.shared ?: WeatherCells()
    private val days: Int
    private val window: Range
    private val lastEvent: Double
    private val pts = ArrayList<DoubleArray>()
    private val distOf = ArrayList<Double>()
    private val fans = ArrayList<Fan>()
    private lateinit var loaded: Loaded
    private val built = HashMap<String, PathAir?>()
    private val usedModel = HashMap<String, String>()
    /** Which observer each date is read at (dates given: that one's). */
    private val observerOn = HashMap<LocalDate, Int>()

    /** The centre of the model's grid cell around the observer (lat, lon), as Open-Meteo reported it. */
    val cell: DoubleArray? get() = loaded.cell
    /** What is missing from it (null: nothing). */
    val lastError: Exception? get() = loaded.problem

    init {
        // from yesterday's sunrise to the last day's sunset, by this place's own days (in America sunset is already the next UTC day)
        val today = OpenMeteoPath.dayAt(longitude, fetchedAt)
        days = max(1, min(options.days ?: OpenMeteoPath.forecastDays(today.dayOfWeek.value), MAX_DAYS))
        fun edge(n: Int, event: SolarEvent): Double {
            val d = today.plusDays(n.toLong())
            val t = OpenMeteoPath.eventTime(d, latitude, longitude, event)
            // no sunrise or sunset (polar day or night): the whole day
            return if (t.isFinite()) t else d.toEpochDay() * DAY_MS + (if (event == SolarEvent.SUNRISE) 0.0 else DAY_MS) - longitude / 15 * HOUR_MS
        }
        val t0 = edge(-1, SolarEvent.SUNRISE)
        val t1 = edge(days - 1, SolarEvent.SUNSET)
        lastEvent = t1
        // the hours are read in pairs: one more after the last event
        window = Range(t0, min(t1 + HOUR_MS, fetchedAt + (MAX_DAYS - 1) * DAY_MS))

        for (o in observers) { pts.add(doubleArrayOf(o.lat, o.lon)); distOf.add(0.0) }
        observers.forEachIndexed { n, o ->
            o.dates?.forEach { observerOn[it] = n }
            for (event in events) {
                // two azimuths per event, at 1/4 and 3/4 of the window: every date is within ~2 deg of one
                val azimuths = AZIMUTHS_AT.map { OpenMeteoPath.eventAzimuth(o.lat, t0 + (t1 - t0) * it, event) }
                // only the ones the observer's dates are read from
                val used = o.dates?.map { nearest(azimuths, OpenMeteoPath.eventAzimuth(o.lat, OpenMeteoPath.eventTime(it, o.lat, o.lon, event), event)) }
                azimuths.forEachIndexed { i, az ->
                    if (used == null || i in used) fans.add(Fan(n, event, az, IntArray(DISTANCES_KM.size) { k ->
                        val d = DISTANCES_KM[k]
                        if (d == 0.0) n else { pts.add(OpenMeteoPath.destination(o.lat, o.lon, az, d * 1000)); distOf.add(d); pts.size - 1 }
                    }))
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------- the download

    private fun levels(m: String, high: Boolean) =
        (if (m.startsWith("gem") || m.startsWith("cmc_gem")) OpenMeteoPath.GEM_LEVELS_MB else OpenMeteoPath.DEFAULT_LEVELS_MB) + (if (high) OpenMeteoPath.HIGH_LEVELS_MB else IntArray(0))

    /** Asks one model for every point's cells (those not asked for yet); the answer by point once they are in. */
    private fun fetchModel(m: String, range: Range, high: Boolean, ground: List<Double?>, problem: Problem): () -> List<WeatherSeries> {
        val lv = levels(m, high)
        val hourly = listOf("temperature_2m", "surface_pressure") + lv.map { "temperature_${it}hPa" } + lv.map { "geopotential_height_${it}hPa" } +
            (if (options.humidity) listOf("dew_point_2m") + lv.map { "relative_humidity_${it}hPa" } else emptyList())
        val query = "&hourly=${hourly.joinToString(",")}&start_date=${utcDate(range.start)}&end_date=${utcDate(range.end)}" +
            "&timeformat=unixtime&timezone=GMT&cell_selection=nearest&models=$m"
        val step = OpenMeteoPath.modelCellDeg(m, latitude, longitude, asFallback = m == fallbackModel)

        // the cells wanted, in order (by their key: latitude, longitude, height), and each point's mix of them
        val asked = LinkedHashMap<String, List<String>>()
        val order = HashMap<String, Int>()
        fun ask(la: Double, lo: Double, height: String): Int {
            val c = listOf(jsFixed(max(-90.0, min(90.0, la)), 4), jsFixed(((lo + 540) % 360 + 360) % 360 - 180, 4), height)
            val k = "$AIR_VERSION|$query${c.joinToString(",")}"
            return order.getOrPut(k) { asked[k] = c; order.size }
        }
        class Share(val cell: Int, val w: Double)
        val mixes: List<List<Share>> = pts.mapIndexed { i, p ->
            if (distOf[i] == 0.0) {
                val h = observers[i].groundM ?: ground.getOrNull(i)
                return@mapIndexed listOf(Share(ask(p[0], p[1], if (h != null && h.isFinite()) jsFixed(h, 1) else OWN_HEIGHT), 1.0))
            }
            val y = p[0] / step
            val x = p[1] / step
            if (distOf[i] >= NEAREST_KM || distOf[i] < BLEND_KM) return@mapIndexed listOf(Share(ask(floor(y + 0.5) * step, floor(x + 0.5) * step, OWN_HEIGHT), 1.0))
            val j = floor(y); val n = floor(x); val v = y - j; val u = x - n
            listOf(Triple(j, n, (1 - v) * (1 - u)), Triple(j, n + 1, (1 - v) * u), Triple(j + 1, n, v * (1 - u)), Triple(j + 1, n + 1, v * u))
                .filter { it.third > 0 }.map { Share(ask(it.first * step, it.second * step, OWN_HEIGHT), it.third) }
        }
        val answers = cells.get(asked.keys.toList(), MAX_COORDS) { keys ->
            val list = keys.map { asked[it]!! }
            fun column(n: Int) = list.joinToString(",") { it[n] }
            val url = "${OpenMeteo.FORECAST_URL}?latitude=${column(0)}&longitude=${column(1)}&elevation=${column(2)}$query"
            val s = toSeries(WeatherHttp.getOpenMeteo(url, timeoutMs = options.timeoutMs), lv, list.map { it[0].toDouble() })
            if (s.size != list.size) throw WeatherHttpException("Open-Meteo returned ${s.size} locations, expected ${list.size}")
            if (s[0].times.isEmpty()) throw WeatherHttpException("Open-Meteo returned no hourly data for $m")
            s
        }
        val own = asked.values.map { it[2] != OWN_HEIGHT }
        return {
            val got = answers.map { it.await() }
            val lakes = lakes(got, got.indices.filter { !own[it] && got[it].isWater && got[it].cell != null }, step, problem)
            mixes.mapIndexed { i, mix ->
                val s = blend(mix.map { Pair(lakes[it.cell] ?: got[it.cell], it.w) })
                // the observer stands on land (and was asked for at the ground's height, which says nothing of the cell)
                s.with(waterShare = if (distOf[i] == 0.0) 0.0 else if (mix.all { got[it.cell].isWater }) 1.0 else mix.fold(0.0) { a, it -> a + if (got[it.cell].isWater) it.w else 0.0 })
            }
        }
    }

    /**
     * The water cells that are lakes, at their own height: Open-Meteo gives a lake the height 0 like the sea, with the levels above it at
     * their real heights. The ground is 0 at a sea cell's middle, or somewhere in it; else its lowest is the lake's surface.
     */
    private fun lakes(got: List<WeatherSeries>, water: List<Int>, step: Double, problem: Problem): Map<Int, WeatherSeries> {
        val lakes = HashMap<Int, WeatherSeries>()
        try {
            val middles = GroundHeights.at(water.map { got[it].cell!! }, options.timeoutMs)
            val inland = water.filterIndexed { k, _ -> (middles[k] ?: 0.0) != 0.0 }
            val around = GroundHeights.at(inland.flatMap { i -> LAKE_SAMPLES.map { doubleArrayOf(got[i].cell!![0] + it[0] * step, got[i].cell!![1] + it[1] * step) } }, options.timeoutMs)
            inland.forEachIndexed { k, i ->
                val here = around.subList(k * LAKE_SAMPLES.size, (k + 1) * LAKE_SAMPLES.size).filterNotNull()
                if (here.isNotEmpty() && here.none { it == 0.0 }) lakes[i] = atHeight(got[i], here.min())
            }
        } catch (e: Exception) { problem.last = e }
        return lakes
    }

    /** Sea-surface temperature by point. */
    private fun fetchMarine(idx: List<Int>): Map<Int, WeatherSeries> {
        val out = HashMap<Int, WeatherSeries>()
        idx.chunked(MAX_COORDS).map { list ->
            fetch {
                val url = "${OpenMeteo.MARINE_URL}?latitude=${list.joinToString(",") { jsFixed(pts[it][0], 4) }}&longitude=${list.joinToString(",") { jsFixed(pts[it][1], 4) }}" +
                    "&hourly=$SEA_TEMPERATURE&past_days=1&forecast_days=${min(days, MARINE_DAYS)}&timeformat=unixtime&timezone=GMT"
                list.zip(toSeries(WeatherHttp.getOpenMeteo(url, timeoutMs = options.timeoutMs)))
                    .filter { (_, s) -> s.times.isNotEmpty() && s.cols[SEA_TEMPERATURE]?.any { !it.isNaN() } == true }
            }
        }.forEach { out.putAll(it.await()) }
        return out
    }

    /** Begins the download; what is returned waits for it. */
    private fun download(): () -> Loaded {
        val problem = Problem()
        // the ground's height at each point: which are open water, and an observer's own where it isn't given
        val grounds = fetch {
            try { GroundHeights.at(pts, options.timeoutMs) } catch (e: Exception) { problem.last = e; emptyList() }// the cells' own heights stand in
        }
        // The fallback only where the chosen model may have ended: from a day before its least reach on, if the window goes that far
        val reach = OpenMeteoPath.REACH_HOURS[model]
        val fbStart = if (reach != null) fetchedAt + (reach - 24) * HOUR_MS else window.start
        val fbRange = if (fallbackModel != null && fbStart < window.end) Range(fbStart, window.end) else null
        fun first(ground: List<Double?>) = Pair(fetchModel(model, window, false, ground, problem), fbRange?.let { fetchModel(fallbackModel!!, it, false, ground, problem) })
        // the forecast is asked for at the observers' heights: only those not given must be known first
        val begun = if (observers.all { it.groundM?.isFinite() == true }) first(emptyList()) else null
        return {
            val (loadFc, loadFb) = begun ?: first(grounds.await())
            val ra = fetchSettled { loadFc() }
            val rb = fetchSettled { loadFb?.invoke() ?: emptyList() }
            val rc = fetchSettled { sea(grounds.await()).takeIf { options.seaSurfaceTemperature && it.isNotEmpty() }?.let { fetchMarine(it) } }
            val a = ra.await()
            val b = rb.await()
            val c = rc.await()
            val ground = grounds.await()
            a.exceptionOrNull()?.let { if (fallbackModel == null || b.isFailure) throw it }
            var fc = a.getOrNull() ?: emptyList()
            var fb = b.getOrNull() ?: emptyList()
            var fbAsked = fbRange
            (a.exceptionOrNull() ?: b.exceptionOrNull())?.let { problem.last = it as Exception }
            // the chosen model failed, or ended before the fallback's days (or the window's end): the fallback's whole range after all
            if (fallbackModel != null && reach != null && (fc.isEmpty() || fc[0].times.last() * 1000.0 < min(fbStart, lastEvent))) {
                try {
                    fb = fetchModel(fallbackModel, window, false, ground, problem)()
                    fbAsked = window
                } catch (e: Exception) {
                    problem.last = e
                    if (fc.isEmpty()) throw e
                }
            }
            // high ground: the same requests again with the levels above 700 mb. Should that fail, the columns without them stay: the
            // events on that ground are refused as before
            if ((fc + fb).any { it.elevation > OpenMeteoPath.HIGH_GROUND_M }) {
                val againFc = if (fc.isEmpty()) null else fetchModel(model, window, true, ground, problem)
                val againFb = if (fb.isEmpty() || fallbackModel == null) null else fbAsked?.let { fetchModel(fallbackModel, it, true, ground, problem) }
                val ra2 = fetchSettled { againFc?.invoke() }
                val rb2 = fetchSettled { againFb?.invoke() }
                ra2.await().onFailure { problem.last = it as Exception }.onSuccess { if (it != null) fc = it }
                rb2.await().onFailure { problem.last = it as Exception }.onSuccess { if (it != null) fb = it }
            }
            val any = fc.ifEmpty { fb }
            // open water: where our terrain puts the point at sea level (without it: where all its cells are)
            val water = sea(ground.ifEmpty { any.map { it.elevation } })
            var marine: Map<Int, WeatherSeries> = emptyMap()
            if (options.seaSurfaceTemperature && water.isNotEmpty()) {
                try { marine = c.getOrThrow() ?: fetchMarine(water) } catch (e: Exception) { problem.last = e }// keep going without water temperatures
            }
            val ends = listOf(fc, fb).filter { it.isNotEmpty() }.map { it[0].times }
            Loaded(fc, fb, marine, water.toSet(), ends.joinToString(".") { it.first().toString() },
                Range(ends.minOf { it.first() } * 1000.0, ends.maxOf { it.last() } * 1000.0), problem.last, any[0].cell)
        }
    }

    // ------------------------------------------------------------------------------------- reading it

    /** Water temperature at time t: the marine forecast, held at its last value beyond its 8 days. */
    private fun seaTemperature(s: WeatherSeries, t: Double): Double {
        val v = s.at(SEA_TEMPERATURE, t)
        if (v.isFinite()) return v
        val col = s.cols[SEA_TEMPERATURE] ?: return Double.NaN
        for (i in col.indices.reversed()) if (!col[i].isNaN() && t > s.times[i] * 1000.0) return col[i]
        return Double.NaN
    }

    /**
     * Profile at a point from one series, or null if anything it should have is missing at time t, so that the whole path is taken from the
     * other model.
     */
    private fun profile(s: WeatherSeries, i: Int, t: Double, distanceKm: Double): PathProfile? {
        val t2 = s.at("temperature_2m", t)
        val ps = s.at("surface_pressure", t)
        if (!t2.isFinite() || !ps.isFinite() || !s.elevation.isFinite()) return null
        val h0 = s.elevation + SENSOR_M
        // Pressure must fall from the sensor, even if a higher model level clears the height cutoff.
        val sensorP = ps * exp(-Refraction.G0 * SENSOR_M / (R_DRY * (t2 + CELSIUS_ZERO_K)))
        val lv = ArrayList<ProfileLevel>()
        // humidity is optional: a missing value never rejects the profile (the calculator fills it in)
        lv.add(ProfileLevel(h0, t2, sensorP, td = if (options.humidity) s.at("dew_point_2m", t).takeIf { it.isFinite() } else null))
        for (p in s.levels) {
            if (p >= sensorP) continue
            val z = s.at("geopotential_height_${p}hPa", t)
            val tp = s.at("temperature_${p}hPa", t)
            if (!z.isFinite() || !tp.isFinite()) return null
            if (z > h0 + 1) lv.add(ProfileLevel(z, tp, p.toDouble(), rh = if (options.humidity) s.at("relative_humidity_${p}hPa", t).takeIf { it.isFinite() } else null))
        }
        val water = i in loaded.water
        val sst = if (water) loaded.marine[i]?.let { seaTemperature(it, t) }?.takeIf { it.isFinite() } else null
        return PathProfile(distanceKm, water, sst, lv)
    }

    private fun air(observer: Int, date: LocalDate, event: SolarEvent): PathAir? {
        val lat = observers[observer].lat
        val lon = observers[observer].lon
        val k = dayKey(date, event)
        // the place too: netz's air and the person's own are of the same day
        val id = "$k|@${jsFixed(lat, 5)},${jsFixed(lon, 5)}"
        synchronized(built) {
            if (built.containsKey(id)) return built[id]
            var res: PathAir? = null
            val t = OpenMeteoPath.eventTime(date, lat, lon, event)
            val mine = fans.filter { it.observer == observer && it.event == event }
            if (t.isFinite() && t >= loaded.coverage.start && t <= loaded.coverage.end && mine.isNotEmpty()) {
                val fan = mine[nearest(mine.map { it.az }, OpenMeteoPath.eventAzimuth(lat, t, event))]
                // the whole path from one model: the chosen one if it is complete and real air (AtmosphereGuard), else the fallback's
                for ((series, name) in listOf(Pair(loaded.fc, model), Pair(loaded.fb, fallbackModel ?: ""))) {
                    if (series.isEmpty()) continue
                    val path = fan.idx.mapIndexed { n, i -> profile(series[i], i, t, DISTANCES_KM[n]) }.filterNotNull()
                    if (path.size != fan.idx.size) continue
                    val fitted = if (options.sunsetAirCorrection) OpenMeteoPath.sunsetAirModel(name, event, lat, lon, t, fetchedAt) else null
                    val final = if (fitted != null) SunsetAir.correctPath(path, fitted, fan.idx.map { series[it].waterShare }) else path
                    if (AtmosphereGuard.checkPath(final) != null) continue// as the calculator would refuse it: the next model's
                    res = PathAir(final, "om|$name|v$AIR_VERSION|${loaded.stamp}|$id${if (options.humidity) "|h" else ""}${if (fitted != null) "|air-${fitted}1" else ""}", "forecast")
                    usedModel[k] = name
                    break
                }
            }
            built[id] = res
            return res
        }
    }

    /** The air at the (first) observer's sunrises and sunsets. */
    override fun airFor(date: LocalDate, event: SolarEvent, geo: GeoLocation): AtmosphereSpec? = if (event in events) air(0, date, event) else null

    /** The air at a day's (first) event from that day's own vantage point; null on a day none was given for. */
    fun ofDay(date: LocalDate): PathAir? = observerOn[date]?.let { air(it, date, events[0]) }

    fun modelOf(date: LocalDate, event: SolarEvent): String? = synchronized(built) { usedModel[dayKey(date, event)] }

    companion object {
        val DISTANCES_KM = doubleArrayOf(0.0, 10.0, 25.0, 50.0, 100.0, 150.0, 200.0, 300.0, 400.0)
        /** Points from this far to [NEAREST_KM] are blended between the model's cells. */
        private const val BLEND_KM = 10.0
        private const val NEAREST_KM = 200.0
        private const val MAX_COORDS = GroundHeights.MAX_COORDS
        private const val MAX_DAYS = 16
        /** The marine forecast's days. */
        private const val MARINE_DAYS = 8
        /** Where in the window each event's azimuths are taken. */
        private val AZIMUTHS_AT = doubleArrayOf(0.25, 0.75)
        private const val HOUR_MS = 3600000.0
        private const val DAY_MS = 86400000.0
        /** Where a water cell's ground is looked at, in cells from its middle. */
        private val LAKE_SAMPLES = doubleArrayOf(-1.0 / 3, 0.0, 1.0 / 3).let { thirds -> thirds.flatMap { y -> thirds.map { x -> doubleArrayOf(y, x) } } }
        /** Open-Meteo's temperature_2m. */
        private const val SENSOR_M = 2.0
        private const val CELSIUS_ZERO_K = 273.15
        /** The gas constant of dry air as open-meteo-path.js has it. */
        private const val R_DRY = 287.05
        private const val SEA_TEMPERATURE = "sea_surface_temperature"
        /** The `elevation` of a cell wanted at the model's own height. */
        private const val OWN_HEIGHT = "nan"

        /** The air along the paths of a place's sunrises and sunsets (blocking; Open-Meteo can take 30-50 s for a model not asked for in a while). */
        fun create(lat: Double, lon: Double, options: Options = Options()): OpenMeteoPathAtmosphere =
            begin(listOf(AirObserver(lat, lon)), listOf(SolarEvent.SUNRISE, SolarEvent.SUNSET), options).await()

        /**
         * The air along the paths of the visible sunrises (sunsets), each day's from its own vantage point ([ofDay]). The first requests are
         * laid out before this returns, so that several begun one after another share their cells in that order.
         */
        fun beginSpots(spots: List<AirObserver>, event: SolarEvent, options: Options): Future<OpenMeteoPathAtmosphere> = begin(spots, listOf(event), options)

        private fun begin(observers: List<AirObserver>, events: List<SolarEvent>, options: Options): Future<OpenMeteoPathAtmosphere> {
            val a = OpenMeteoPathAtmosphere(observers, events, options)
            val finish = a.download()
            return fetch { a.loaded = finish(); a }
        }

        private fun dayKey(date: LocalDate, event: SolarEvent) = "${date.year}-${date.monthValue}-${date.dayOfMonth}|${event.name.lowercase()}"

        /** Index of the azimuth nearest to [az]. */
        private fun nearest(azimuths: List<Double>, az: Double): Int {
            var best = 0
            for (i in 1 until azimuths.size) if (abs(azimuths[i] - az) < abs(azimuths[best] - az)) best = i
            return best
        }

        private fun sea(heights: List<Double?>) = heights.indices.filter { heights[it] == 0.0 }

        private fun utcDate(ms: Double) = Instant.ofEpochMilli(floor(ms).toLong()).atZone(ZoneOffset.UTC).toLocalDate().toString()

        /** Reading an answer. The heights Open-Meteo gives are geopotential, in standard gravity: made geometric here, once per cell. */
        private fun toSeries(json: Any, levels: IntArray = IntArray(0), latitudes: List<Double> = emptyList()): List<WeatherSeries> {
            val list = if (json is JSONArray) (0 until json.length()).map { json.getJSONObject(it) } else listOf(json as JSONObject)
            return list.mapIndexed { i, j ->
                val hourly = j.optJSONObject("hourly") ?: JSONObject()
                val time = hourly.optJSONArray("time")
                val cols = HashMap<String, DoubleArray>()
                for (k in hourly.keys()) if (k != "time") hourly.optJSONArray(k)?.let { a -> cols[k] = DoubleArray(a.length()) { WeatherHttp.num(a, it) } }
                if (levels.isNotEmpty()) {
                    val at = WeatherHttp.numOrNull(j, "latitude") ?: latitudes.getOrNull(i) ?: throw WeatherHttpException("missing weather cell latitude")
                    val factor = Refraction.G0 / Refraction.gravityAtLatitude(at)
                    for (p in levels) cols["geopotential_height_${p}hPa"]?.let { c ->
                        for (h in c.indices) { val x = c[h] * factor; c[h] = x / (1 - x / Refraction.GEOPOTENTIAL_R) }
                    }
                }
                fun has(k: String) = cols[k]?.any { !it.isNaN() } == true
                WeatherSeries(LongArray(time?.length() ?: 0) { time!!.getLong(it) }, cols, WeatherHttp.numOrNull(j, "elevation") ?: Double.NaN,
                    levels.filter { has("temperature_${it}hPa") && has("geopotential_height_${it}hPa") }, WeatherHttp.reportedCell(j))
            }
        }

        /**
         * A cell given at sea level, its lowest air moved to [height]: the temperature kept, the pressure that of its own column there (its
         * logarithm straight between the levels; below the sea, by the weight of air as warm as the lowest).
         */
        private fun atHeight(s: WeatherSeries, height: Double): WeatherSeries {
            val t2 = s.cols["temperature_2m"] ?: DoubleArray(0)
            val columns = s.levels.sortedDescending().map { Pair(it.toDouble(), s.cols["geopotential_height_${it}hPa"] ?: DoubleArray(0)) }
            val surface = s.cols["surface_pressure"] ?: DoubleArray(0)
            val pressure = DoubleArray(surface.size) { hour ->
                val p0 = surface[hour]
                val t = t2.getOrElse(hour) { Double.NaN }
                if (p0.isNaN() || t.isNaN()) return@DoubleArray Double.NaN
                if (height < 0) return@DoubleArray p0 * exp(-Refraction.G0 * height / (R_DRY * (t + CELSIUS_ZERO_K)))
                var belowH = 0.0; var belowP = p0
                var beforeH = 0.0; var beforeP = p0
                var found = false
                for ((p, column) in columns) {
                    val h = column.getOrElse(hour) { Double.NaN }
                    if (h.isNaN() || p >= belowP || h <= belowH) continue
                    beforeH = belowH; beforeP = belowP; belowH = h; belowP = p; found = true
                    if (h >= height) break
                }
                if (!found) Double.NaN// no level to go by
                else beforeP * (belowP / beforeP).pow((height - beforeH) / (belowH - beforeH))
            }
            return s.with(cols = s.cols + ("surface_pressure" to pressure), elevation = height)
        }

        /** One series from several cells', each column the weighted mean (missing where any cell lacks it). Weights sum to 1. */
        private fun blend(mix: List<Pair<WeatherSeries, Double>>): WeatherSeries {
            val first = mix[0].first
            if (mix.size == 1) return first
            val cols = first.cols.keys.associateWith { name ->
                val columns = mix.map { (s, w) -> Pair(s.cols[name] ?: DoubleArray(0), w) }
                DoubleArray(first.times.size) { h -> columns.fold(0.0) { sum, (c, w) -> sum + w * c.getOrElse(h) { Double.NaN } } }
            }
            return WeatherSeries(first.times, cols, mix.fold(0.0) { sum, (s, w) -> sum + w * s.elevation },
                first.levels.filter { p -> mix.all { p in it.first.levels } }, first.cell)
        }
    }
}
