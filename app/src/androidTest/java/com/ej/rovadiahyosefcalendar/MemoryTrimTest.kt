package com.ej.rovadiahyosefcalendar

import android.content.ComponentCallbacks2
import androidx.test.platform.app.InstrumentationRegistry
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionSupport
import com.kosherjava.zmanim.util.GeoLocation
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.ZoneOffset

class MemoryTrimTest {
    @Test fun backgroundTrimReleasesCalculatorsWhileHidingTheUiKeepsThemWarm() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as ZemanehYosefApplication
        val geo = GeoLocation("", 31.778, 35.235, 0.0, ZoneOffset.ofHours(2))
        fun calculator() = RefractionSupport.calculatorFor(null, geo)
        val active = calculator()
        instrumentation.runOnMainSync { app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) }
        assertSame(active, calculator())
        instrumentation.runOnMainSync { app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) }
        assertNotSame(active, calculator())
    }
}
