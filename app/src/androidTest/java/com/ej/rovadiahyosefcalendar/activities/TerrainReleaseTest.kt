package com.ej.rovadiahyosefcalendar.activities

import android.app.Activity
import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import com.ej.rovadiahyosefcalendar.classes.netz.TerrainTiles
import org.junit.Assert.assertTrue
import org.junit.Test

class TerrainReleaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Suppress("UNCHECKED_CAST")
    private val decoded = TerrainTiles::class.java.getDeclaredField("decoded").apply { isAccessible = true }.get(null)
        as MutableMap<String, ShortArray>

    private fun holdsTile() = synchronized(decoded) { decoded.containsKey(TILE) }

    private fun closingFreesTheTiles(screen: Class<out Activity>) {
        val activity = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        synchronized(decoded) { decoded[TILE] = ShortArray(1) }
        instrumentation.runOnMainSync { activity.finish() }
        val end = System.currentTimeMillis() + 15_000// Android may destroy a closed screen only after a while
        while (holdsTile() && System.currentTimeMillis() < end) Thread.sleep(50)
        assertTrue("still held after ${screen.simpleName} closed", !holdsTile())
    }

    @Test fun closingTheNetzScreen() = closingFreesTheTiles(NetzActivity::class.java)

    @Test fun closingTheHorizonScreen() = closingFreesTheTiles(HorizonViewActivity::class.java)

    private companion object {
        const val TILE = "test"
    }
}
