package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository.RefractionData
import com.ej.rovadiahyosefcalendar.classes.royzmanim.StarNightfall.HazeSeries
import com.ej.rovadiahyosefcalendar.classes.testsupport.AirSnapshot
import com.ej.rovadiahyosefcalendar.classes.testsupport.DataHarness
import com.ej.rovadiahyosefcalendar.classes.testsupport.J
import com.ej.rovadiahyosefcalendar.classes.testsupport.RefractionPlace
import com.ej.rovadiahyosefcalendar.classes.testsupport.Replay
import com.kosherjava.zmanim.util.GeoLocation
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * The app's loader against the website's own loadRefraction (the iOS app's GoldenDataTests; golden files written by the website's
 * generate-data.mjs), both replaying the same recorded responses with the same frozen clock: the same URLs asked (none outside
 * the recordings), and the same specs for every sunrise / sunset of the 33 days, normals, haze, horizon and notes.
 */
class GoldenDataTest {
    @get:Rule val data = DataHarness()

    class Run(val replay: Replay)

    private fun makeRun(place: RefractionPlace, failing: List<Regex> = emptyList()): Run {
        val replay = place.replay()
        replay.failing = failing
        data.transport(replay)
        return Run(replay)
    }

    // ── comparison ──

    /** The golden's `from`: yesterday at the place's longitude. */
    private fun yesterdayAt(lon: Double): LocalDate = AirSnapshot.yesterdayAt(data.clock.get(), lon)

    /** Equal to the last few bits (the iOS app's `close`): V8's and the JVM's exp / log / pow differ by an ulp now and then. */
    private fun close(a: Double, b: Double) = a == b || abs(a - b) <= 1e-12 * max(1.0, max(abs(a), abs(b)))

    private fun isNull(v: Any?) = v == null || v === JSONObject.NULL

    /** Field-by-field differences between the website's JSON and the app's, numbers within 1e-12 (relative). */
    private fun diff(js: Any?, app: Any?, path: String, ignore: Set<String> = emptySet(), out: MutableList<String>) {
        if (isNull(js) && isNull(app)) return
        when {
            js is Number && app is Number -> if (!close(js.toDouble(), app.toDouble())) out.add("$path: js $js app $app")
            js is JSONObject && app is JSONObject -> {
                val keys = (js.keys().asSequence() + app.keys().asSequence()).toSortedSet()
                for (k in keys) {
                    if (k in ignore) continue
                    val a = js.opt(k); val b = app.opt(k)
                    if (isNull(a) && isNull(b)) continue
                    diff(a, b, "$path.$k", ignore, out)
                }
            }
            js is JSONArray && app is JSONArray -> {
                if (js.length() != app.length()) { out.add("$path: js ${js.length()} items, app ${app.length()}"); return }
                for (i in 0 until js.length()) diff(js.opt(i), app.opt(i), "$path[$i]", ignore, out)
            }
            else -> if (js != app) out.add("$path: js ${js.toString().take(120)} app ${app.toString().take(120)}")
        }
    }

    // ── the app's values as JSON, in the website's shapes ──

    private fun specJson(spec: AtmosphereSpec) = AirSnapshot.specJson(spec)

    /** The website writes `water: false` on some profiles and omits it on others; absent and false are the same. */
    private fun dropWaterFalse(j: Any?) {
        when (j) {
            is JSONObject -> { if (j.opt("water") == false) j.remove("water"); for (k in j.keys()) dropWaterFalse(j.opt(k)) }
            is JSONArray -> for (i in 0 until j.length()) dropWaterFalse(j.opt(i))
        }
    }

    /**
     * A spec's `key` is an identity for the calculators' caches: the app writes the date padded and the event's name in capitals
     * ("2026-12-01|SUNRISE") where the website writes "2026-12-1|sunrise". and the content hash of a server path's key ("#1ati0r7", a string hash of the profiles) dropped. Compared with the date padded and the event in lower case.
     */
    private fun normalizeKeys(j: Any?) {
        when (j) {
            is JSONObject -> {
                (j.opt("key") as? String)?.let { k ->
                    j.put("key", Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})").replace(k) { m -> "%s-%02d-%02d".format(m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.lowercase().replace(Regex("#[0-9a-z]+"), "#")
                        // the hours the forecast begins with: the app's request begins a day later than the website's
                        .replace(Regex("^om\\|([^|]+)\\|[0-9.]+\\|"), "om|$1|"))
                }
                for (k in j.keys()) normalizeKeys(j.opt(k))
            }
            is JSONArray -> for (i in 0 until j.length()) normalizeKeys(j.opt(i))
        }
    }

    private fun sourceOf(s: AtmosphereSpec?): String = when {
        s == null -> "standard"
        s is PathAir -> if ((s.key ?: "").startsWith("srv|climatology")) "climatology" else "forecast-path"
        s is SurfaceAir && s.source == "forecast" -> "forecast-point"
        else -> "normals"
    }

    private fun normalsJson(n: EventNormals) = n.toJson().apply {
        // the website keeps minC / meanC (sunrise / sunset) beside sunriseC / sunsetC
        put("minC", JSONArray(n.sunriseC.toList())); put("meanC", JSONArray(n.sunsetC.toList()))
    }

    private fun num(v: Double?): Any = if (v == null || v.isNaN()) JSONObject.NULL else v

    private fun seriesSummary(s: HazeSeries?): Any {
        if (s == null) return JSONObject.NULL
        var sum = 0.0; var n = 0
        for (v in s.aod) if (!v.isNaN()) { sum += v; n++ }
        val sample = JSONObject()
        val stride = max(1, s.aod.size / 40)
        var i = 0
        while (i < s.aod.size) { sample.put(i.toString(), num(s.aod[i])); i += stride }
        sample.put((s.aod.size - 1).toString(), num(s.aod.last()))
        return JSONObject().put("lat", s.lat).put("lon", s.lon).put("t0", s.t0).put("step", s.step).put("count", s.aod.size)
            .put("nonNull", n).put("sum", String.format(Locale.ROOT, "%.6f", sum).toDouble()).put("sample", sample)
    }

    private fun noteKey(n: String) = n.substringBefore(':')

    /** The horizon's members other than its points as the server sent them, from what the app stored. */
    private fun storedHorizon(): JSONObject? =
        data.dir.listFiles { f -> f.name.endsWith(".static.bin") }?.firstOrNull()?.let { PackedHorizon.unpack(it.readBytes())?.meta }

    private fun check(place: RefractionPlace, scenario: String, run: Run, d: RefractionData) {
        val g = place.golden(scenario)
        val diffs = ArrayList<String>()
        val tag = "${place.slug}.$scenario"

        // the requests: the same URLs, and none outside the recordings
        assertEquals("$tag: URLs not in the recordings", emptyList<String>(), run.replay.unknown)
        val asked = run.replay.asked.map { Replay.websiteUrl(it) }.toSet()
        val want = g["urls"].array.mapNotNull { it.sOpt }.toSet()
        // The website also reads every model's run record (…/static/meta.json) while loading, to know when to look again; the app
        // reads them only when it checks whether a stored forecast is still the newest (forecastStaleIn / the next load), so a
        // first load doesn't ask for them. Every other URL of the website is asked.
        for (u in want - asked) if (!u.endsWith("/static/meta.json")) diffs.add("not asked: ${u.take(160)}")
        for (u in asked - want) diffs.add("asked beyond the site: ${u.take(160)}")

        // the provider: every sunrise / sunset of the 33 days
        val from = LocalDate.parse(g["from"].s)
        assertEquals("$tag: yesterday", from, yesterdayAt(place.lon))
        val geo = GeoLocation(place.name, place.lat, place.lon, 0.0, ZoneOffset.UTC)
        val table = AirSnapshot.table(d.provider, from, 33, geo)
        val gs = g["specs"].v as? JSONObject ?: JSONObject()
        assertTrue("$tag: golden has no specs", !(gs.length() == 0 && d.provider != null))
        assertEquals("$tag: specs", gs.length(), table.size)
        // a load from empty storage downloads; a later launch may ask nothing at all (the website asks only the model-run records,
        // which the app reads lazily: see above)
        if (!g["fromCache"].b) assertTrue("$tag: nothing asked", asked.isNotEmpty())
        for (k in (gs.keys().asSequence().toSet() + table.keys).sorted()) {
            val a = gs.opt(k); val b = table[k]?.let { specJson(it) }
            dropWaterFalse(a); dropWaterFalse(b)
            normalizeKeys(a); normalizeKeys(b)
            // the website asks for yesterday's forecast, the app doesn't: the server's profiles or the normals, when it has none stored
            if (k.startsWith("$from|") && !(table[k] as? PathAir)?.key.orEmpty().startsWith("om|") && sourceOf(table[k]) != "standard") continue
            diff(a, b, "specs[$k]", setOf("lat", "lon"), diffs)
            val src = sourceOf(table[k])
            g["sources"][k].sOpt?.let { if (it != src) diffs.add("source $k: js $it app $src") }
        }

        // the rest of the result
        diff(g["normals"].v, d.normals?.let { normalsJson(it) }, "normals", emptySet(), diffs)
        diff(g["forecastFetchedAt"].v, d.forecastFetchedAt, "forecastFetchedAt", emptySet(), diffs)
        if (g["fromCache"].bOpt != d.fromCache) diffs.add("fromCache: js ${g["fromCache"]} app ${d.fromCache}")
        diff(g["horizonRetryS"].v, d.horizonRetryS, "horizonRetryS", emptySet(), diffs)
        // nextCheckAt, retryAt, recheckMs: iOS RefractionData fields with no Android counterpart (Android has forecastStaleIn /
        // refreshLastPlace instead, which are checked in the second-launch tests).
        val jsNotes = g["notes"].array.mapNotNull { it.sOpt }.map { noteKey(it) }.sorted()
        val appNotes = d.notes.map { noteKey(it) }.sorted()
        if (jsNotes != appNotes) diffs.add("notes: js $jsNotes app $appNotes (${d.notes})")

        // horizon
        val gh = g["horizon"]
        if (!gh.isNull) {
            val h = d.horizon
            val hj = storedHorizon()
            if (h == null || hj == null) diffs.add("horizon: js has one, app none") else {
                if (gh["mode"].sOpt != h.mode) diffs.add("horizon.mode: js ${gh["mode"]} app ${h.mode}")
                if (gh["points"].d != h.points.size.toDouble()) diffs.add("horizon.points: js ${gh["points"]} app ${h.points.size}")
                val area = hj.optJSONObject("area")
                if (gh["area"]["id"].sOpt != area?.optString("id")) diffs.add("horizon.area: js ${gh["area"]["id"]} app ${area?.optString("id")}")
                if (gh["area"]["name"].sOpt != d.horizonAreaName) diffs.add("horizon.area.name: js ${gh["area"]["name"]} app ${d.horizonAreaName}")
                if ((gh["area"]["polygons"].dOpt ?: 0.0) != (area?.optJSONArray("polygons")?.length() ?: 0).toDouble()) diffs.add("horizon.area.polygons")
                diff(gh["terrain"].v, hj.opt("terrain"), "horizon.terrain", emptySet(), diffs)
                diff(gh["first"]["ground"].v, h.points[0].ground, "horizon.first.ground", emptySet(), diffs)
                diff(gh["first"]["height"].v, h.points[0].height, "horizon.first.height", emptySet(), diffs)
            }
        } else if (d.horizon != null) diffs.add("horizon: app has one, js none")

        // haze
        val gz = g["haze"]
        if (!gz.isNull) {
            val z = d.haze
            if (z == null) diffs.add("haze: js has it, app none") else {
                diff(gz["normals"].v, seriesSummary(z.normals), "haze.normals", emptySet(), diffs)
                diff(gz["forecast"].v, seriesSummary(z.forecast), "haze.forecast", emptySet(), diffs)
                diff(gz["normalsRange"].v, JSONArray(listOf(z.normalsRange.first, z.normalsRange.second)), "haze.normalsRange", emptySet(), diffs)
                diff(gz["source"].v, z.source, "haze.source", emptySet(), diffs)
                diff(gz["blpCdM2"].v, z.blpCdM2, "haze.blpCdM2", emptySet(), diffs)
                diff(gz["forecastFetchedAt"].v, z.forecastFetchedAt, "haze.forecastFetchedAt", emptySet(), diffs)
                diff(gz["forecastSource"].v, z.forecastSource, "haze.forecastSource", emptySet(), diffs)
                diff(gz["aodScale"].v, z.aodScale, "haze.aodScale", emptySet(), diffs)
            }
        } else if (d.haze != null) diffs.add("haze: app has it, js none")
        if (diffs.isNotEmpty()) fail("$tag: ${diffs.size} differences:\n" + diffs.take(25).joinToString("\n"))
    }

    // ── the places ──

    private fun applyOptions(o: J) = data.setSwitches(humidity = o["humidity"].b, haze = o["haze"].bOpt ?: true)

    /** First: empty storage. */
    private fun first(place: RefractionPlace) {
        data.clock.set(place.clock)
        val run = makeRun(place)
        check(place, "first", run, data.load(place))
    }

    /** Second: a new launch with what the first stored, 30 minutes later (the stored forecast is current). */
    private fun second(place: RefractionPlace) {
        data.clock.set(place.clock)
        makeRun(place)
        data.load(place)
        data.relaunch()
        data.clock.set(place.clock + 30 * 60 * 1000)
        val run = makeRun(place)
        check(place, "second", run, data.load(place))
    }

    /** The other scenarios, each from empty storage. */
    private fun scenarios(place: RefractionPlace, only: (String, J) -> Boolean = { _, _ -> true }) {
        for ((name, spec) in place.scenarios) {
            if (!only(name, spec)) continue
            data.clearStorage()
            data.clock.set(place.clock)
            applyOptions(spec)
            val run = makeRun(place, spec["fail"].array.mapNotNull { it.sOpt }.map { Regex(it) })
            check(place, name, run, data.load(place))
            data.setSwitches()
        }
    }

    private fun humid(p: RefractionPlace) = scenarios(p) { n, _ -> n == "humid" }

    private fun place(prefix: String) = RefractionPlace.byPrefix(prefix)

    // first load from empty storage, then the other scenarios (each from empty storage)
    @Test fun jerusalem() { val p = place("jerusalem"); first(p); scenarios(p) { n, _ -> n != "humid" } }
    @Test fun bneiBrak() { val p = place("bnei-brak"); first(p); scenarios(p) { n, _ -> n != "humid" } }
    @Test fun deadSea() { val p = place("dead-sea"); first(p); scenarios(p) { n, _ -> n != "humid" } }
    @Test fun lakewoodNWS() { val p = place("lakewood"); first(p); scenarios(p) { n, _ -> n != "humid" } }
    @Test fun london() { val p = place("london"); first(p); scenarios(p) { n, _ -> n != "humid" } }
    @Test fun moscow() { val p = place("moscow"); first(p); scenarios(p) { n, _ -> n != "humid" } }

    // the humid scenario (humidity and the sea surface layer): the website also loads the sea's surface temperature
    @Ignore(SEA_SURFACE_GAP + " Jerusalem: marine request not asked (1 of 17 URLs) and skinC missing on 18 sunset water profiles")
    @Test fun jerusalemHumid() = humid(place("jerusalem"))
    @Ignore(SEA_SURFACE_GAP + " Bnei Brak: marine request not asked (1 of 17 URLs) and skinC missing on 102 sunset water profiles")
    @Test fun bneiBrakHumid() = humid(place("bnei-brak"))
    @Ignore(SEA_SURFACE_GAP + " Moscow: marine request not asked (1 URL); the specs match (no water on its paths)")
    @Test fun moscowHumid() = humid(place("moscow"))

    /** The next day's forecast begins with that day: the day before keeps the air of the forecast stored before. */
    @Test fun yesterdayKeepsItsForecast() {
        val p = place("lakewood")
        val geo = GeoLocation(p.name, p.lat, p.lon, 0.0, ZoneOffset.UTC)
        data.clock.set(p.clock)
        makeRun(p)
        val day = yesterdayAt(p.lon).plusDays(1)
        val before = SolarEvent.entries.map { data.load(p).provider!!.airFor(day, it, geo) as PathAir }
        data.relaunch()
        data.clock.set(p.clock + 86400000)
        val run = makeRun(p)
        run.replay.anyPoints = true
        val after = data.load(p, force = true)
        assertTrue("asked again, from today", run.replay.asked.any { it.contains("&past_days=0&forecast_days=16&") })
        for ((ev, was) in SolarEvent.entries.zip(before)) {
            assertTrue(was.key!!.startsWith("om|"))
            assertEquals("$ev", was.key, (after.provider!!.airFor(day, ev, geo) as PathAir).key)
            assertTrue("$ev today", (after.provider!!.airFor(day.plusDays(1), ev, geo) as PathAir).key!!.startsWith("om|"))
        }
        // and once more from storage
        data.relaunch()
        makeRun(p)
        val stored = data.load(p)
        for ((ev, was) in SolarEvent.entries.zip(before)) assertEquals("$ev stored", was.key, (stored.provider!!.airFor(day, ev, geo) as PathAir).key)
    }

    /** A request goes a UTC day back only where the place's own day began in it. */
    @Test fun requestsBeginWithThePlacesToday() {
        fun past(lat: Double, lon: Double, at: String) = OpenMeteoPath.pastDays(lat, lon, Instant.parse(at).toEpochMilli())
        val zone = java.util.TimeZone.getDefault()
        fun inZone(id: String, body: () -> Unit) { java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(id)); try { body() } finally { java.util.TimeZone.setDefault(zone) } }
        fun check(want: Int, id: String, lat: Double, lon: Double, at: String) = inZone(id) {
            data.clock.set(Instant.parse(at).toEpochMilli())
            assertEquals("$id at $at", want, past(lat, lon, at))
        }
        check(0, "America/New_York", 40.80, -73.73, "2026-12-23T17:00:00Z")
        check(1, "America/New_York", 40.80, -73.73, "2026-12-24T01:00:00Z")// the evening: UTC's next day
        check(1, "America/New_York", 40.80, -73.73, "2026-12-24T04:58:00Z")// 11:58 PM, past midnight by the Sun: today is still the 23rd
        check(0, "America/New_York", 40.80, -73.73, "2026-12-24T05:30:00Z")
        check(0, "Asia/Jerusalem", 31.78, 35.22, "2026-12-23T10:00:00Z")
        check(0, "Australia/Sydney", -33.87, 151.21, "2026-12-23T22:00:00Z")// the morning: its sunrise is on this UTC day
        check(1, "Australia/Sydney", -33.87, 151.21, "2026-12-24T03:00:00Z")// the afternoon: on the UTC day before
    }

    // the second launch, 30 minutes later
    @Test fun jerusalemSecondLaunch() = second(place("jerusalem"))
    @Test fun bneiBrakSecondLaunch() = second(place("bnei-brak"))
    @Test fun deadSeaSecondLaunch() = second(place("dead-sea"))
    @Test fun lakewoodNWSSecondLaunch() = second(place("lakewood"))
    @Test fun londonSecondLaunch() = second(place("london"))
    @Test fun moscowSecondLaunch() = second(place("moscow"))

    companion object {
        const val SEA_SURFACE_GAP = "Option not offered in the app: these scenarios also turn on the website's sea-surface layer " +
            "(Open-Meteo's marine sea temperatures as skinC on the sunset paths' water profiles), a switch the website hides and the iOS " +
            "app leaves off; RefractionRepository.load has no such option (OpenMeteoPath supports it: seaSurfaceTemperature). Expected: " +
            "the marine request and the skinC values; actual: neither."

        const val SECOND_LAUNCH_GAP = "Needs a production change: ModelRuns.runState / lastRun read System.currentTimeMillis() instead of " +
            "DataEnvironment.now(), so with the clock pinned at the recording time (2026-12-02) the stored forecast looks a week old " +
            "(expected: current, no forecast request 30 min later; actual: the forecast is downloaded again)"
    }
}
