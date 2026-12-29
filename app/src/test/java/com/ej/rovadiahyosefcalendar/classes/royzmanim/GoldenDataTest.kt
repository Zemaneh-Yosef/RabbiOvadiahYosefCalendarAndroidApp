package com.ej.rovadiahyosefcalendar.classes.royzmanim

import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository.RefractionData
import com.ej.rovadiahyosefcalendar.classes.royzmanim.StarNightfall.HazeSeries
import com.ej.rovadiahyosefcalendar.classes.testsupport.AirSnapshot
import com.ej.rovadiahyosefcalendar.classes.testsupport.DataHarness
import com.ej.rovadiahyosefcalendar.classes.testsupport.FakeTransport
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
     * ("2026-12-01|SUNRISE") where the website writes "2026-12-1|sunrise", and the content hash of a server path's key ("#1ati0r7", a string hash of the profiles) dropped. Compared with the date padded and the event in lower case.
     */
    private fun normalizeKeys(j: Any?) {
        when (j) {
            is JSONObject -> {
                (j.opt("key") as? String)?.let { k ->
                    j.put("key", Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})").replace(k) { m -> "%s-%02d-%02d".format(m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.lowercase().replace(Regex("#[0-9a-z]+"), "#"))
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

    /** The generator's profileSummary. */
    private fun summary(p: HorizonProfile?): Any {
        val e = p?.points?.map { it as DemHorizonPoint }
        if (e.isNullOrEmpty()) return JSONObject.NULL
        fun sum(f: (DemHorizonPoint) -> Double) = String.format(Locale.ROOT, "%.6f", e.fold(0.0) { a, q -> a + f(q) }).toDouble()
        fun pairs(f: (DemHorizonPoint) -> List<DoubleArray>?) = sum { q -> (f(q) ?: emptyList()).fold(0.0) { a, x -> a + 1000 + x[0] + x[1] } }
        return JSONArray(listOf(e.size, sum { it.azimuthDeg }, sum { it.distanceKm }, sum { it.heightM }, sum { it.floorM.let { f -> if (f == null || f.isNaN()) 1e5 else f } },
            pairs { it.alternates }, pairs { it.baseCandidates }))
    }

    private fun checkHorizon(g: J, h: HorizonSet?, what: String, out: MutableList<String>) {
        if (g.isNull) { if (h != null) out.add("$what: app has one, js none"); return }
        if (h == null) { out.add("$what: js has one, app none"); return }
        diff(g["mode"].v, h.mode, "$what.mode", emptySet(), out)
        diff(g["points"].v, h.points.size, "$what.points", emptySet(), out)
        diff(g["id"].v, h.id, "$what.id", emptySet(), out)
        diff(g["window"]["from"].v, h.window?.from?.toString(), "$what.window.from", emptySet(), out)
        diff(g["window"]["to"].v, h.window?.to?.toString(), "$what.window.to", emptySet(), out)
        for ((k, v) in listOf("needed" to h.needed, "hasBase" to (h.hasBase == true), "baseLeftOut" to h.baseLeftOut)) if (g[k].b != v) out.add("$what.$k: js ${g[k]} app $v")
        diff(g["first"]["ground"].v, h.points[0].ground, "$what.first.ground", emptySet(), out)
        diff(g["first"]["height"].v, h.points[0].height, "$what.first.height", emptySet(), out)
        if (!g["profiles"].isNull) diff(g["profiles"].v, JSONArray(h.points.map { JSONArray(listOf(summary(it.sunrise), summary(it.sunset))) }), "$what.profiles", emptySet(), out)
        if (!g["lowest"].isNull) diff(g["lowest"].v, JSONArray(h.points.map { p ->
            p.lowest?.let { l -> JSONObject().also { j -> for ((ev, x) in l) j.put(ev.name.lowercase(), JSONArray(listOf(num(x.floorM), num(x.terrainM)))) } } ?: JSONObject.NULL
        }), "$what.lowest", emptySet(), out)
        if (!g["wins"].isNull) diff(g["wins"].v, JSONArray(h.points.map { p ->
            JSONObject().also { j -> for ((ev, w) in p.wins) j.put(ev.name.lowercase(), JSONArray(w.map { JSONArray(it.toList()) })) }
        }), "$what.wins", emptySet(), out)
    }

    /** Every sunrise / sunset of the 33 days, and the visible ones' own air. */
    private fun table(p: AtmosphereProvider?, from: LocalDate, geo: GeoLocation): Map<String, AtmosphereSpec> {
        val t = HashMap<String, AtmosphereSpec>(AirSnapshot.table(p, from, 33, geo))
        if (p != null) for (i in 0L until 33) for (ev in SolarEvent.entries) p.visibleAir(from.plusDays(i), ev)?.let { t[VisibleAirProvider.key(from.plusDays(i), ev)] = it }
        return t
    }

    /** [whole]: with all of the horizon, where [d] has only its first part. */
    private fun check(place: RefractionPlace, scenario: String, run: Run, d: RefractionData, whole: RefractionData) {
        val g = place.golden(scenario)
        val diffs = ArrayList<String>()
        val tag = "${place.slug}.$scenario"

        // the requests: the same URLs, and none outside the recordings
        assertEquals("$tag: URLs not in the recordings", emptyList<String>(), run.replay.unknown)
        val asked = run.replay.asked.flatMap { Replay.points(it) }.toSet()
        val want = g["urls"].array.mapNotNull { it.sOpt }.flatMap { Replay.points(it) }.toSet()
        // The website also reads every model's run record (…/static/meta.json) while loading, to know when to look again; the app
        // reads them only when it checks whether a stored forecast is still the newest (forecastStaleIn / the next load), so a
        // first load doesn't ask for them. Every other URL of the website is asked.
        // With our Open-Meteo server down, its ready-made air is asked for only if that isn't known yet: another part of the load, on
        // another thread, may have found out first.
        val serverDown = run.replay.failing.any { it.containsMatchIn(OpenMeteoServer.URL + "/runs.json") }
        for (u in want - asked) if (!u.endsWith("/static/meta.json") && !(serverDown && u.startsWith(OpenMeteoServer.URL + "/v1/air?"))) diffs.add("not asked: ${u.take(400)}")
        for (u in asked - want) diffs.add("asked beyond the site: ${u.take(400)}")

        // the provider: every sunrise / sunset of the 33 days
        val from = LocalDate.parse(g["from"].s)
        assertEquals("$tag: yesterday", from, yesterdayAt(place.lon))
        val geo = GeoLocation(place.name, place.lat, place.lon, 0.0, ZoneOffset.UTC)
        val table = table(d.provider, from, geo)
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
            diff(a, b, "specs[$k]", setOf("lat", "lon"), diffs)
            val src = sourceOf(table[k])
            g["sources"][k].sOpt?.let { if (it != src) diffs.add("source $k: js $it app $src") }
        }

        // the rest of the result
        diff(g["normals"].v, d.normals?.let { normalsJson(it) }, "normals", emptySet(), diffs)
        diff(g["forecastFetchedAt"].v, d.forecastFetchedAt, "forecastFetchedAt", emptySet(), diffs)
        diff(g["netzFetchedAt"].v, d.netzFetchedAt, "netzFetchedAt", emptySet(), diffs)
        if (g["fromCache"].bOpt != d.fromCache) diffs.add("fromCache: js ${g["fromCache"]} app ${d.fromCache}")
        diff(g["horizonRetryS"].v, d.horizonRetryS, "horizonRetryS", emptySet(), diffs)
        // nextCheckAt, retryAt, recheckMs: iOS RefractionData fields with no Android counterpart (Android has forecastStaleIn /
        // refreshLastPlace instead, which are checked in the second-launch tests).
        val jsNotes = g["notes"].array.mapNotNull { it.sOpt }.map { noteKey(it) }.sorted()
        val appNotes = d.notes.map { noteKey(it) }.sorted()
        if (jsNotes != appNotes) diffs.add("notes: js $jsNotes app $appNotes (${d.notes})")

        // horizon
        checkHorizon(g["part"], d.horizon.takeIf { d.loadRest != null }, "part", diffs)
        val gh = g["horizon"]
        checkHorizon(gh, whole.horizon, "horizon", diffs)
        if (!gh.isNull) {
            val h = whole.horizon
            val hj = storedHorizon()
            if (h == null || hj == null) diffs.add("horizon: not stored") else {
                val area = hj.optJSONObject("area")
                if (gh["area"]["id"].sOpt != area?.optString("id")) diffs.add("horizon.area: js ${gh["area"]["id"]} app ${area?.optString("id")}")
                if (gh["area"]["name"].sOpt != whole.horizonAreaName) diffs.add("horizon.area.name: js ${gh["area"]["name"]} app ${whole.horizonAreaName}")
                if ((gh["area"]["polygons"].dOpt ?: 0.0) != (area?.optJSONArray("polygons")?.length() ?: 0).toDouble()) diffs.add("horizon.area.polygons")
                diff(gh["terrain"].v, hj.opt("terrain"), "horizon.terrain", emptySet(), diffs)
                val own = OwnBases.find(place.lat, place.lon, place.elevation, h)
                val go = g["own"]
                if (go.isNull != (own == null)) diffs.add("own: js ${if (go.isNull) "none" else "has one"}, app ${if (own == null) "none" else "has one"}")
                else if (own != null) {
                    for ((k, v) in listOf("lat" to own.point.lat, "lon" to own.point.lon, "height" to own.point.height, "ground" to own.point.ground, "base" to own.base,
                        "sunrise" to summary(own.point.sunrise), "sunset" to summary(own.point.sunset))) diff(go[k].v, v, "own.$k", emptySet(), diffs)
                }
            }
        }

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

    /** As the website's run: a first visit's load, then the rest of the horizon. With the visible sunset's own air, as there. */
    private fun loadAndCheck(place: RefractionPlace, scenario: String?, run: Run, force: Boolean = false) {
        RefractionRepository.visibleSunsetAir = true
        val d = data.load(place, force, quick = true)
        val rest = d.loadRest
        val whole = if (rest == null) d else rest() ?: d
        if (scenario != null) check(place, scenario, run, d, whole)
    }

    /** First: empty storage. */
    private fun first(place: RefractionPlace) {
        data.clock.set(place.clock)
        val run = makeRun(place)
        loadAndCheck(place, "first", run)
    }

    /** An ordinary load, then 30 minutes; a new launch, or the same one (the ground heights are remembered, as in the website's run). */
    private fun loadedBefore(place: RefractionPlace, newLaunch: Boolean = true) {
        data.clock.set(place.clock)
        loadAndCheck(place, null, makeRun(place))
        if (newLaunch) data.relaunch()
        data.clock.set(place.clock + 30 * 60 * 1000)
    }

    /** Second: a new launch with what the first stored (the stored forecast is current). */
    private fun second(place: RefractionPlace) {
        loadedBefore(place)
        loadAndCheck(place, "second", makeRun(place))
    }

    private fun failing(spec: J) = spec["fail"].array.mapNotNull { it.sOpt }.map { Regex(it) }

    /** The other scenarios, each from empty storage, or half an hour after an ordinary load. */
    private fun scenarios(place: RefractionPlace, only: (String, J) -> Boolean = { _, _ -> true }) {
        for ((name, spec) in place.scenarios) {
            if (!only(name, spec)) continue
            data.clearStorage()
            data.clock.set(place.clock)
            if (!spec["after"].isNull) loadedBefore(place, newLaunch = false)
            applyOptions(spec)
            loadAndCheck(place, name, makeRun(place, failing(spec)), spec["force"].b)
            data.setSwitches()
        }
    }

    private fun storedForecastAt() = JSONObject(data.dir.listFiles { f -> f.name.endsWith(".forecast5.json") }!!.single().readText()).getLong("fetchedAt")

    /** Open-Meteo's 429 in the middle of a load: the stored forecast is used and kept, and nothing more is asked until the wait is over. */
    @Test fun aRateLimitKeepsTheStoredForecast() {
        val p = place("lakewood")
        val geo = GeoLocation(p.name, p.lat, p.lon, 0.0, ZoneOffset.UTC)
        data.clock.set(p.clock)
        makeRun(p)
        val before = data.load(p)
        data.relaunch()
        data.clock.set(p.clock + 30 * 60 * 1000)
        val replay = p.replay()
        val api = "https://api.open-meteo.com/v1/"
        val net = FakeTransport { url ->
            if (url.startsWith(api)) FakeTransport.response(429, """{"error":true,"reason":"Too many requests"}""", mapOf("Retry-After" to "3600"))
            else if (url.startsWith(OpenMeteoServer.URL)) FakeTransport.response(503, "")
            else replay.get(url, emptyMap(), 0, 0)
        }
        data.transport(net)
        val after = data.load(p, force = true)
        assertTrue("${after.notes}", after.notes.any { it.startsWith("path forecast download failed; using the stored one") })
        assertEquals(p.clock, after.forecastFetchedAt)
        assertTrue(after.fromCache)
        assertEquals("not overwritten", p.clock, storedForecastAt())
        val from = yesterdayAt(p.lon)
        fun paths(d: RefractionData) = table(d.provider, from, geo).filterValues { (it as? PathAir)?.key?.startsWith("om|") == true }.mapValues { (it.value as PathAir).key }
        assertTrue(paths(before).size >= 12)
        assertEquals(paths(before), paths(after))
        val asked = net.count(api)
        data.load(p)
        assertEquals("the wait isn't over", asked, net.count(api))
    }

    /** A download with something missing (the lakes' ground): used with the stored forecast, which is kept. */
    @Test fun aPartialDownloadDoesNotReplaceTheStoredForecast() {
        val p = place("dead-sea")
        data.clock.set(p.clock)
        makeRun(p)
        data.load(p)
        data.relaunch()
        data.clock.set(p.clock + 30 * 60 * 1000)
        makeRun(p, listOf(Regex("open-meteo/v1/air"), Regex("/v1/elevation\\?.*31\\.1152")))
        val after = data.load(p, force = true)
        assertTrue("${after.notes}", after.notes.any { it.startsWith("path forecast incomplete; the stored one (30 min old) fills in and is kept") })
        assertEquals("the new one is in use", data.clock.get(), after.forecastFetchedAt)
        assertEquals("the stored one is kept", p.clock, storedForecastAt())
    }

    /** The visible sunset's own air is off in the app: nothing is asked or stored for it, and the rest is the same. */
    @Test fun visibleSunsetAirIsOff() {
        assertEquals(false, RefractionRepository.VISIBLE_SUNSET_AIR)
        val p = place("jerusalem")
        for (scenario in listOf("first", "hosted")) {
            data.clearStorage()
            data.clock.set(p.clock)
            data.setSwitches()
            makeRun(p, p.scenarios[scenario]?.let { failing(it) } ?: emptyList())
            val g = p.golden(scenario)
            val got = table(data.load(p).provider, LocalDate.parse(g["from"].s), GeoLocation(p.name, p.lat, p.lon, 0.0, ZoneOffset.UTC))
            val gs = g["specs"].v as JSONObject
            val want = gs.keys().asSequence().filter { !it.endsWith("|shkiya") }.toSet()
            assertEquals(scenario, want, got.keys)
            assertTrue(scenario, want.any { it.endsWith("|netz") })
            val diffs = ArrayList<String>()
            for (k in want) {
                val a = gs.opt(k); val b = specJson(got[k]!!)
                dropWaterFalse(a); dropWaterFalse(b); normalizeKeys(a); normalizeKeys(b)
                diff(a, b, "specs[$k]", setOf("lat", "lon"), diffs)
            }
            assertEquals(scenario, emptyList<String>(), diffs.take(25))
            val stored = data.dir.listFiles { f -> f.name.endsWith(".netz5.json") }!!.single().readText()
            assertTrue(scenario, "|netz" in stored && "|shkiya" !in stored)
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
    @Ignore(SEA_SURFACE_GAP)
    @Test fun jerusalemHumid() = humid(place("jerusalem"))
    @Ignore(SEA_SURFACE_GAP)
    @Test fun bneiBrakHumid() = humid(place("bnei-brak"))
    @Ignore(SEA_SURFACE_GAP)
    @Test fun moscowHumid() = humid(place("moscow"))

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
            "app leaves off; RefractionRepository.load has no such option (OpenMeteoPathAtmosphere supports it: seaSurfaceTemperature). Expected: " +
            "the marine request and the skinC values; actual: neither."
    }
}
