package com.ej.rovadiahyosefcalendar.classes

import android.content.SharedPreferences
import com.kosherjava.zmanim.util.GeoLocation
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The next zmanim ([ZmanimFactory.getUpcomingZmanim]) are those of yesterday's, today's and tomorrow's whole lists put together. */
class UpcomingZmanimTest {
    private fun prefs(values: Map<String, Any>) = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, m, args ->
        if (m.name.startsWith("get")) values[args[0]] ?: args[1] else throw UnsupportedOperationException(m.name)
    } as SharedPreferences

    private val places = listOf(
        GeoLocation("Jerusalem", 31.7857, 35.175, 750.0, ZoneId.of("Asia/Jerusalem")),
        GeoLocation("Great Neck", 40.8007, -73.7285, 0.0, ZoneId.of("America/New_York")),// chatzot layla before 12 AM on some nights
        GeoLocation("London", 51.57, -0.2, 50.0, ZoneId.of("Europe/London")),
    )

    @Test fun selectedPlaceDeterminesBothDatesAcrossMidnight() {
        val info = JewishDateInfo(false)
        // At one instant it is already January in Jerusalem and still December in New York.
        val instant = Instant.parse("2026-12-31T22:30:00Z")
        for ((geo, expected) in listOf(places[0] to LocalDate.of(2027, 1, 1), places[1] to LocalDate.of(2026, 12, 31))) {
            val cal = ROZmanimCalendar(geo, null)
            cal.setToday(info, instant)
            assertEquals(expected, cal.localDate)
            assertEquals(expected, info.jewishCalendar.localDate)
            assertEquals(expected.plusDays(1), info.tomorrow().jewishCalendar.localDate)
        }
    }

    private fun check(amudeiHoraah: Boolean, seed: Int) {
        val settings = prefs(mapOf("LuachAmudeiHoraah" to amudeiHoraah, "ShowWhenShabbatChagEnds" to true, "AlwaysShowRT" to true,
            "displayRTOrShabbatRegTime" to setOf("Show Regular Minutes", "Show Rabbeinu Tam")))
        val shared = prefs(emptyMap())
        for (geo in places) {
            val cal = ROZmanimCalendar(geo, null).apply { ateretTorahSunsetOffset = 40.0 }
            val info = JewishDateInfo(geo.locationName == "Jerusalem")
            val lists = HashMap<LocalDate, List<ZmanListEntry>>()
            fun list(d: LocalDate) = lists.getOrPut(d) {
                val c = cal.copy.apply { localDate = d }
                val i = JewishDateInfo(geo.locationName == "Jerusalem").apply { setLocalDate(d) }
                ArrayList<ZmanListEntry>().also { ZmanimFactory.addZmanim(it, false, settings, shared, c, i, true) }
            }
            val random = java.util.Random(seed.toLong())
            for (k in 0 until 365 step 3) {
                val day = LocalDate.of(2027, 1, 1).plusDays(k.toLong())
                val start = day.atStartOfDay(geo.zoneId).toInstant()
                val midnight = cal.copy.apply { localDate = day }.solarMidnight
                // any time of the day, and the times around both midnights
                val times = listOf(start.plusSeconds(1), start.plusSeconds(3600L * 3), start.plusSeconds(random.nextInt(86_000).toLong()), midnight.minusSeconds(1), midnight.plusSeconds(1),
                    midnight.minusSeconds(86_400))
                for (now: Instant in times) {
                    val today = now.atZone(geo.zoneId).toLocalDate()
                    val yesterdayEnds = cal.copy.apply { localDate = today.minusDays(1) }.solarMidnight
                    // yesterday's list without its times of tomorrow (when Shabbat ends, on a Friday): today's own list has them
                    val want = (list(today.minusDays(1)).filter { it.zman != null && !it.zman.isAfter(yesterdayEnds) } + list(today) + list(today.plusDays(1))).filter { it.zman != null && it.zman.isAfter(now) }.sortedBy { it.zman }
                    for (count in listOf(1, 5, 12)) {
                        val got = ZmanimFactory.getUpcomingZmanim(today, now, day, cal, info, settings, shared, count)
                        assertEquals("${geo.locationName} $now, $count", want.take(count).map { it.title to it.zman }, got.map { it.title to it.zman })
                        assertEquals("the date shown is put back", day, info.jewishCalendar.localDate)
                    }
                }
            }
        }
    }

    @Test fun sameAsTheWholeLists() = check(false, 1)
    @Test fun sameAsTheWholeListsAmudeiHoraah() = check(true, 2)

    /** Chatzot and chatzot layla are half a day apart, the night's after the day's. */
    @Test
    fun chatzotAndMidnight() {
        for (geo in places) for (k in 0 until 365 step 7) {
            val c = ROZmanimCalendar(geo, null).apply { localDate = LocalDate.of(2027, 1, 1).plusDays(k.toLong()) }
            assertEquals(c.sunTransit, c.chatzot)
            assertEquals(12 * 3600.0, Duration.between(c.chatzot, c.solarMidnight).seconds.toDouble(), 30.0)
        }
    }
}
