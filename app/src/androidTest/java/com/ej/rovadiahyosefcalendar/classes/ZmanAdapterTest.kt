package com.ej.rovadiahyosefcalendar.classes

import android.content.Intent
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.platform.app.InstrumentationRegistry
import com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity
import com.ej.rovadiahyosefcalendar.activities.ZmanimLanguageActivity
import com.kosherjava.zmanim.util.GeoLocation
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ZmanAdapterTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun entry(title: String, type: ZmanListEntryType, second: Long) =
        ZmanListEntry(title, Instant.ofEpochSecond(1_800_000_000L + second), SecondTreatment.ROUND_LATER, type, title)

    private fun day(start: Long, expanded: Boolean) = listOfNotNull(
        entry("Dawn", ZmanListEntryType.ALOT_HASHACHAR_ZMAN, start),
        entry("Talit", ZmanListEntryType.MISHEYAKIR_60_ZMAN, start + 600),
        if (expanded) entry("Talit (66)", ZmanListEntryType.MISHEYAKIR_66_ZMAN, start + 900) else null,
        entry("Sunrise", ZmanListEntryType.HANETZ_ZMAN, start + 3000),
    )

    /** The second time, the 66 minute row's view is a reused one, which already has a height to slide in from. */
    @Test fun expandedRowEndsInItsPlaceEachTime() {
        val calendar = MainFragmentManagerActivity.sROZmanimCalendar
        val activity = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, ZmanimLanguageActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            lateinit var list: RecyclerView
            lateinit var adapter: ZmanAdapter
            instrumentation.runOnMainSync {
                MainFragmentManagerActivity.sROZmanimCalendar =
                    ROZmanimCalendar(GeoLocation("", 40.7, -74.0, 0.0, ZoneId.of("America/New_York")))
                adapter = ZmanAdapter(activity, day(0, false), null)
                list = RecyclerView(activity).apply { layoutManager = LinearLayoutManager(activity) }
                list.adapter = adapter
                activity.setContentView(NestedScrollView(activity).apply { addView(list) })
            }
            Thread.sleep(SETTLE_MS)
            fun show(start: Long, expanded: Boolean) {
                instrumentation.runOnMainSync { adapter.setZmanim(day(start, expanded)) }
                Thread.sleep(SETTLE_MS)
            }
            for (start in listOf(0L, 86_400L, 172_800L)) {
                show(start, false)
                show(start, true)
                instrumentation.runOnMainSync {
                    val row = checkNotNull(list.layoutManager?.findViewByPosition(2))
                    assertEquals("offset on day $start", 0f, row.translationY, 0f)
                    assertEquals("alpha on day $start", 1f, row.alpha, 0f)
                }
            }
        } finally {
            instrumentation.runOnMainSync {
                MainFragmentManagerActivity.sROZmanimCalendar = calendar
                activity.finish()
            }
        }
    }

    private companion object { const val SETTLE_MS = 700L }
}
