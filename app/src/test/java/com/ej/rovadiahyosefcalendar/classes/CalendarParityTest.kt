package com.ej.rovadiahyosefcalendar.classes

import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionSupport
import com.ej.rovadiahyosefcalendar.classes.testsupport.DataHarness
import com.ej.rovadiahyosefcalendar.classes.testsupport.J
import com.ej.rovadiahyosefcalendar.classes.testsupport.RefractionPlace
import com.kosherjava.zmanim.util.GeoLocation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * ROZmanimCalendar against the website's ZemanFunctions (the iOS app's CalendarParityTests; golden files from the website's
 * generate-calendar.mjs), with the same recorded data loaded by the app's loader (replay, frozen clock) and the same settings:
 * the base level, the sunrise and sunset pairs, the visible sunrise and its fallback, the full disk, candle lighting, the haze
 * delay, and the GRA seasonal zmanim counted from the hours' pair. The app's other zmanim follow the Android app, not the
 * website, and are not compared.
 */
class CalendarParityTest {
    @get:Rule val data = DataHarness()

    @Before fun resetCalendarState() { RefractionSupport.hazeMaxDelayMinutes = 15.0 }
    @After fun restoreCalendarState() { RefractionSupport.hazeMaxDelayMinutes = 15.0 }

    /**
     * The whole disk's sunrise: a day not computed yet is answered with an estimate from a neighbouring day while it is computed in the
     * background (there is no computeNow variant, as getHaNetz has), so wait for that and ask again.
     */
    private fun fullDisk(cal: ROZmanimCalendar): Instant? {
        val first = cal.sunriseFullDisk
        val end = System.nanoTime() + 120_000_000_000L
        while (ROZmanimCalendar.isUpdating(cal.geoLocation, cal.localDate, true) && System.nanoTime() < end) Thread.sleep(5)
        return if (ROZmanimCalendar.isUpdating(cal.geoLocation, cal.localDate, true)) first else cal.sunriseFullDisk
    }

    private fun ms(i: Instant) = i.epochSecond * 1000.0 + i.nano / 1e6

    /** (label, getter, website key, only when elevation is on) */
    private class Compared(val label: String, val key: String, val needsElevation: Boolean, val get: (ROZmanimCalendar) -> Instant?)

    private fun compared() = listOf(
        Compared("hours sunrise", "range.hoursSunrise", false) { it.sunriseBasedOnElevationSetting },
        Compared("hours sunset", "range.hoursSunset", false) { it.sunsetBasedOnElevationSetting },
        Compared("sea-level sunrise", "range.seaLevelSunrise", false) { it.seaLevelSunrise },
        Compared("listed sunset", "getShkiya", false) { it.listedSunset },
        Compared("elevated sunrise", "getElevatedSunrise", true) { it.sunrise },
        Compared("HaNetz", "getNetz", false) { it.getHaNetz(true) ?: it.haNetzFallback },
        Compared("full disk", "testSunriseHBWorking", false) { fullDisk(it) },
        Compared("candle lighting", "getCandleLighting", false) { it.candleLighting },
        Compared("Sof Zman Shma GRA", "getSofZemanShemaGRA", false) { it.sofZmanShmaGRA },
        Compared("Brachot Shma", "getSofZemanBerakhothShema", false) { it.sofZmanTfilaGRA },
        Compared("Mincha Ketana", "getMinchaKetana", false) { it.minchaKetanaGRA },
        Compared("Plag HaMincha (HB)", "getPlagHaminhaHalachaBrurah", false) { it.plagHaminchaGRA },
    )

    private class Stats {
        val max = HashMap<String, Pair<Double, String>>()
        var count = 0
        fun note(key: String, dev: Double, what: String) { count++; if (dev > (max[key]?.first ?: -1.0)) max[key] = dev to what }
        val overall get() = max.values.maxOfOrNull { it.first } ?: 0.0
        fun report(title: String) = "$title: $count compared, max $overall ms\n" + max.keys.sorted().joinToString("\n") { "    $it: ${max[it]!!.first} ms (${max[it]!!.second})" }
    }

    /** The switches the app's settings make of a variant: the data on or off (weather, terrain, haze), as the iOS test sets them. */
    private fun applySettings(v: J) {
        val c = v["config"]
        val on = v["data"].b
        data.setSwitches(weather = on, terrain = on, haze = on && c["hazeTzet"].b, humidity = c["humidity"].b)
        RefractionSupport.hazeMaxDelayMinutes = c["hazeMaxDelayMinutes"].dOpt
    }

    /** What fails is collected (as the iOS XCTAssert continues) and reported together, with the largest deviation per label. */
    private class Soft {
        val errors = ArrayList<String>()
        val byLabel = LinkedHashMap<String, Int>()
        fun fail(label: String, msg: String) { errors.add(msg); byLabel.merge(label, 1, Int::plus) }
        fun check(label: String, ok: Boolean, msg: () -> String) { if (!ok) fail(label, msg()) }
    }

    private fun runPlace(prefix: String) {
        val place = RefractionPlace.byPrefix(prefix)
        val g = place.calendarGolden()
        val elevation = g["elevation"].d
        val zone = ZoneId.of(g["tz"].s)

        data.clock.set(place.clock)
        val replay = place.replay()
        data.transport(replay)
        // the place's data as the app loads it: the loader over the recordings at the website run's clock
        data.setSwitches()
        val loaded = RefractionRepository.load(place.lat, place.lon)
        assertEquals("${place.slug}: URLs not in the recordings", emptyList<String>(), replay.unknown)
        assertNotNull(loaded.provider); assertNotNull(loaded.horizon); assertNotNull(loaded.haze)

        // the three switches off fetch nothing (from empty storage: what is stored stays in use when a switch is turned off)
        data.clearStorage()
        replay.reset()
        data.setSwitches(weather = false, terrain = false, haze = false)
        val none = RefractionRepository.load(place.lat, place.lon)
        assertNull(none.provider); assertNull(none.horizon); assertNull(none.haze)
        assertEquals("${place.slug}: the three switches off fetch nothing", emptyList<String>(), replay.asked)

        // the calendars read the data as stored (RefractionSupport.dataFor), as the app builds them
        data.clearStorage()
        data.setSwitches()
        RefractionRepository.load(place.lat, place.lon)
        val stats = Stats()
        val soft = Soft()
        for (v in g["variants"].array) {
            val name = v["name"].s
            applySettings(v)
            val c = v["config"]
            val tag = "${place.slug} $name"
            val geo = GeoLocation(g["name"].s, g["lat"].d, g["lon"].d, elevation, zone)
            val cal = ROZmanimCalendar(geo)
            // resolvedUseElevation: the iOS app resolves the user's choice / Israel / data into "use elevation"; the Android app's
            // switch is ElevationSetting (a preference: on unless the refraction server was unreachable), which needs a Context, so
            // that resolution is not compared: the website's resolved value is applied to the calendar.
            cal.isUseElevation = c["elevation"].b
            soft.check("base level available", (v["data"].b && v["baseAvailable"].b) == cal.isBaseLevelAvailable) { "$tag: base level available: expected ${v["data"].b && v["baseAvailable"].b}" }
            cal.setAmudehHoraah(!c["fixedMil"].b)
            cal.candleLightingOffset = c["candleLighting"].d
            val days = (v["days"].v as org.json.JSONObject)
            for (dayString in days.keys().asSequence().sorted()) {
                cal.localDate = LocalDate.parse(dayString)
                val gd = v["days"][dayString]
                val what = "$tag $dayString"
                for (cmp in compared()) {
                    if (cmp.needsElevation && !c["elevation"].b) continue
                    val want = if (cmp.key.startsWith("range.")) gd["range"][cmp.key.removePrefix("range.")] else gd[cmp.key]
                    val w = want.dOpt
                    val got = cmp.get(cal)
                    if (w == null) { soft.check(cmp.label, got == null) { "$what ${cmp.label}: website has none, app $got" }; continue }
                    if (got == null) { soft.fail(cmp.label, "$what ${cmp.label}: null, website $w"); continue }
                    val dev = abs(ms(got) - w)
                    stats.note(cmp.label, dev, what)
                    soft.check(cmp.label, dev <= TOLERANCE_MS) { "$what ${cmp.label}: off by $dev ms (app ${ms(got)}, website $w)" }
                }
                soft.check("netz visible", gd["netzIsVisual"].b == (cal.getHaNetz(true) != null)) { "$what netz visible: website ${gd["netzIsVisual"].b}" }
                val r = gd["range"]
                val day = cal.baseLevelDay
                if (r["base"].isNull) soft.check("base level", day == null) { "$what: base level, website has none" }
                else if (day != null) {
                    soft.check("base sunrise", abs(r["base"]["sunrise"].d - day.sunriseBaseM()) <= 1e-6) { "$what base sunrise: website ${r["base"]["sunrise"].d} app ${day.sunriseBaseM()}" }
                    soft.check("base sunset", abs(r["base"]["sunset"].d - day.sunsetBaseM()) <= 1e-6) { "$what base sunset: website ${r["base"]["sunset"].d} app ${day.sunsetBaseM()}" }
                    soft.check("hours from", r["base"]["hoursFrom"].s == (if (day.hoursFromSunset()) "sunset" else "sunrise")) { "$what hours from: website ${r["base"]["hoursFrom"].s}" }
                } else soft.fail("base level", "$what: no base level, website has one")
                val degree = c["melakha"]["degree"].dOpt ?: 7.165
                val haze = cal.getHazeDelay(degree)
                val h = gd["hazeDelayMs"].dOpt
                if (h != null) {
                    if (haze == null) soft.fail("haze delay", "$what haze delay: null, website $h")
                    else soft.check("haze delay", abs(h - haze.toMillis()) <= 1.0) { "$what haze delay: website $h app ${haze.toMillis()}" }
                } else soft.check("haze delay", haze == null) { "$what haze delay: website none, app $haze" }
            }
        }
        println(stats.report(place.slug))
        if (soft.errors.isNotEmpty()) fail("${place.slug}: ${soft.errors.size} differences ${soft.byLabel}; largest per label:\n" +
            stats.report("") + "\nfirst:\n" + soft.errors.take(12).joinToString("\n"))
    }

    @Test fun jerusalem() = runPlace("jerusalem")
    @Test fun bneiBrak() = runPlace("bnei-brak")
    @Test fun deadSea() = runPlace("dead-sea")
    @Test fun lakewood() = runPlace("lakewood")
    @Test fun london() = runPlace("london")
    @Test fun moscow() = runPlace("moscow")

    companion object {
        /** Allowed difference (ms), the iOS app's tolerance. */
        const val TOLERANCE_MS = 1000.0
    }
}
