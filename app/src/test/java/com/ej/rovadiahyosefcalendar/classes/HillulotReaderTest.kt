package com.ej.rovadiahyosefcalendar.classes

import com.kosherjava.zmanim.hebrewcalendar.JewishDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Compares [HillulotReader] with the parsing it replaced, which turned the whole year file into org.json objects.
 */
class HillulotReaderTest {

    private val files = listOf("he", "en").map { File("src/main/res/raw/$it.json") }

    /** Leap and regular years, of every length. */
    private val years = 5784..5790

    @Test
    fun everyDayMatchesTheOldParsing() {
        for (file in files) {
            val year = JSONObject(file.readText())
            val seen = mutableSetOf<String>()
            var adarDays = 0
            forEachDay { date ->
                val keys = HillulotReader.keysFor(date)
                seen.addAll(keys)
                if (keys.size == 2) adarDays++
                val days = file.reader().use { HillulotReader.readDays(it, keys.toSet()) }
                assertEquals("${file.name} $date", oldList(year, date), HillulotReader.forDay(days, keys).map(::fields))
            }
            assertTrue("every day of the file was compared", seen.containsAll(year.keys().asSequence().toSet()))
            // 30 Adar I has no entry in either file, so it shows nothing, as before
            assertEquals(setOf("1230"), seen - year.keys().asSequence().toSet())
            assertTrue("Adar with Adar II was compared", adarDays >= 29)
        }
    }

    @Test
    fun aWeekReadInOnePassMatchesDayByDay() {
        for (file in files) {
            val year = JSONObject(file.readText())
            val dates = mutableListOf<JewishDate>()
            forEachDay { dates.add(it.clone() as JewishDate) }
            for (week in dates.chunked(7)) {
                val keys = week.flatMap { HillulotReader.keysFor(it) }.toSet()
                val days = file.reader().use { HillulotReader.readDays(it, keys) }
                assertEquals(keys, days.keys)
                for (date in week) {
                    val list = HillulotReader.forDay(days, HillulotReader.keysFor(date))
                    assertEquals("${file.name} $date", oldList(year, date), list.map(::fields))
                }
            }
        }
    }

    @Test
    fun adarTakesAdarIIsNamesOnceInARegularYear() {
        val json = """{"1301":[{"name":"B","desc":"other","src":"s"},{"name":"C","desc":"d","src":"s"}],
            "1201":[{"name":"A","desc":"d","src":"s"},{"name":"B","desc":"d","src":"s","extra":[1,{}]}]}"""
        val regular = HillulotReader.keysFor(JewishDate(5785, JewishDate.ADAR, 1))
        val days = HillulotReader.readDays(json.reader(), regular.toSet())
        assertEquals(listOf("A d", "B d", "C d"), HillulotReader.forDay(days, regular).map { "${it.limudTitle} ${it.description}" })

        val leap = HillulotReader.keysFor(JewishDate(5784, JewishDate.ADAR, 1))
        assertEquals(listOf("1201"), leap)
    }

    private fun forEachDay(action: (JewishDate) -> Unit) {
        val date = JewishDate(years.first, JewishDate.TISHREI, 1)
        while (date.jewishYear <= years.last) {
            action(date)
            date.plusDays(1)
        }
    }

    private fun fields(entry: LimudListEntry) =
        listOf(entry.limudTitle, entry.description, entry.source, entry.hasSource().toString())

    /** The removed LimudFragment.getHillulotList(), after its parsing of the file. */
    private fun oldList(year: JSONObject, date: JewishDate): List<List<String>> {
        val month = date.jewishMonth
        val day = date.jewishDayOfMonth
        val monthString = if (month <= 9) "0$month" else "$month"
        val dayString = if (day <= 9) "0$day" else "$day"
        val hillulot = mutableListOf<LimudListEntry>()
        // the old code called getString, which Android's org.json allows on an array and the tests' org.json does not
        // a day the file does not have ended the old parsing with what it had so far
        fun entries(key: String) = JSONArray(year.opt(key)?.toString() ?: "[]").let { array -> (0 until array.length()).map { array.getJSONObject(it) } }
        fun entry(json: JSONObject) = LimudListEntry(json.getString("name"), json.getString("desc"), json.getString("src"))
        entries(monthString + dayString).forEach { hillulot.add(entry(it)) }
        if (!date.isJewishLeapYear && month == JewishDate.ADAR) {
            entries("${JewishDate.ADAR_II}$dayString").forEach { json ->
                val added = entry(json)
                if (hillulot.none { it.limudTitle == added.limudTitle }) hillulot.add(added)
            }
        }
        return hillulot.map(::fields)
    }
}
