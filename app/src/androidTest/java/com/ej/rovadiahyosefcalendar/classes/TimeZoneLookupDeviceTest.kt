package com.ej.rovadiahyosefcalendar.classes

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** The borders are read with the phone's own libraries, and nothing of them stays in memory. */
@RunWith(AndroidJUnit4::class)
class TimeZoneLookupDeviceTest {
    private fun zonesAt(latitude: Double, longitude: Double): List<ZoneId>? {
        val zones = CompletableFuture<List<ZoneId>?>()
        val start = System.nanoTime()
        TimeZoneLookup.find(latitude, longitude) { zones.complete(it) }
        return zones.get(2, TimeUnit.MINUTES).also { Log.i("TimeZoneLookupTest", "$it in ${(System.nanoTime() - start) / 1_000_000} ms") }
    }

    private fun usedMemory(): Long {
        repeat(3) { Runtime.getRuntime().gc(); System.runFinalization(); Thread.sleep(100) }
        return Runtime.getRuntime().run { totalMemory() - freeMemory() }
    }

    @Test
    fun findsZonesWithoutKeepingTheBorders() {
        assertEquals(listOf(ZoneId.of("America/New_York")), zonesAt(40.7128, -74.006))
        val before = usedMemory()
        assertEquals(listOf(ZoneId.of("Asia/Jerusalem")), zonesAt(31.7683, 35.2137))
        assertEquals(listOf(ZoneId.of("Asia/Jerusalem")), zonesAt(31.7683, 35.2137))
        val kept = (usedMemory() - before) / 1024
        Log.i("TimeZoneLookupTest", "kept $kept KB")
        assertTrue("kept $kept KB", kept < 5 * 1024)
    }
}
