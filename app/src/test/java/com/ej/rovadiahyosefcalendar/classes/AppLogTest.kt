package com.ej.rovadiahyosefcalendar.classes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The app log's tags: read from logcat's lines (a phone's, OUKITEL WP100 Titan, Android 15), and kept to the chosen ones. */
class AppLogTest {
    private val log = """
        --------- beginning of main
        12-09 15:50:23.374 11562 11613 D libMEOW : meow new tls: 0xb4000073db1d31b0
        12-09 15:50:24.574 11562 11650 E Google Android Maps SDK: Authorization failure.  Please see https://developers.google.com/maps/documentation/android-sdk/start
        12-09 15:50:35.171 11562 11562 E From main app: Failed to get the connected nodes: com.google.android.gms.common.api.ApiException: 17: API: Wearable.API is not available
        12-09 15:50:47.328 11562 11870 I NetzPanorama: panorama 720x1640: render 840 ms (columns 682 ms on 8 cores, tiles 156 ms for 38 height + 16 imagery), bitmap 3 ms
        12-09 15:50:47.667 11562 11562 I NetzSky : sky 24x54: sky 2635 ms (new tables), render 136 ms, next in 5 s
        12-09 15:50:48.303 11562 11886 I NetzPanorama: panorama 720x1640: render 617 ms (columns 512 ms on 8 cores, tiles 103 ms for 38 height + 16 imagery), bitmap 2 ms
        12-09 15:50:23.817 11562 11562 D libMEOW : applied 1 plugins for [com.EJ.ROvadiahYosefCalendar.debug]:
        12-09 15:50:23.817 11562 11562 D libMEOW :   plugin 1: [libMEOW_gift.so]:
    """.trimIndent()

    @Test
    fun tagsAreReadFromEachLine() {
        val lines = log.lines()
        assertNull(AppLog.tagOf(lines[0]))
        assertEquals("libMEOW", AppLog.tagOf(lines[1]))
        assertEquals("Google Android Maps SDK", AppLog.tagOf(lines[2]))// a tag with spaces
        assertEquals("From main app", AppLog.tagOf(lines[3]))// a message with ": " in it
        assertEquals("NetzPanorama", AppLog.tagOf(lines[4]))
        assertEquals("NetzSky", AppLog.tagOf(lines[5]))// padded before the colon
        assertEquals("libMEOW", AppLog.tagOf(lines[8]))// a message that starts with spaces
    }

    @Test
    fun theAppsTagsComeFirstThenTheMostLines() {
        assertEquals(
            listOf("NetzPanorama" to 2, "NetzSky" to 1, "From main app" to 1, "libMEOW" to 3, "Google Android Maps SDK" to 1),
            AppLog.tags(log).toList(),
        )
    }

    @Test
    fun onlyTheChosenTagsAreKept() {
        val kept = AppLog.filter(log, setOf("NetzPanorama", "NetzSky")).lines().filter { it.isNotEmpty() }
        assertEquals(3, kept.size)
        assertTrue(kept.all { AppLog.tagOf(it) in setOf("NetzPanorama", "NetzSky") })
        assertEquals(log.lines()[4], kept[0])// as they were, in order
    }

    /** Every tag the app's code logs with is one of the app's, so that it is shown (and listed first) until the user picks. */
    @Test
    fun everyTagInTheAppsCodeIsListed() {
        val literal = Regex("""Log\.[vdiwe]\(\s*"([^"]+)"""")
        val constant = Regex("""\bTAG\s*=\s*"([^"]+)"""")
        val found = File("src/main/java").walk().filter { it.extension == "java" || it.extension == "kt" }.flatMap { f ->
            val text = f.readText()
            (literal.findAll(text) + constant.findAll(text)).map { it.groupValues[1] }
        }.toSet()
        assertTrue("no tags found: wrong folder?", found.size > 5)
        assertEquals("tags missing from AppLog.APP_TAGS", emptySet<String>(), found - AppLog.APP_TAGS)
    }
}
