package com.EJ.ROvadiahYosefCalendar.complication

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.core.graphics.toColorInt
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicFloat
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInstant
import androidx.wear.watchface.complications.data.ColorRamp
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import com.EJ.ROvadiahYosefCalendar.R
import com.EJ.ROvadiahYosefCalendar.classes.Utils
import com.EJ.ROvadiahYosefCalendar.classes.ZmanListEntry
import com.EJ.ROvadiahYosefCalendar.presentation.MainActivity
import java.time.Duration
import java.time.Instant

class NextZmanComplicationService : BaseZmanComplicationService() {

    companion object {
        private const val ALERT_WINDOW_MINUTES = 15f
        // not interpolated, so the arc is red for the last 5 minutes, yellow for the 5 before, green for the 5 before that
        private val COLOR_RAMP = ColorRamp(intArrayOf("#F44336".toColorInt(), "#FFC107".toColorInt(), "#4CAF50".toColorInt()), false)
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        if (!hasPlace()) noPlaceData(type) else getUpcomingZmanim(applicationContext).firstOrNull()?.let { build(it, true) }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline? {
        if (request.complicationType != ComplicationType.RANGED_VALUE) {
            return null
        }
        if (!hasPlace()) return noPlaceTimeline(request.complicationType)
        return timelineOf(getUpcomingZmanim(applicationContext), ::build)
    }

    /** The arc's value is the minutes left, inside the alert window, else empty. */
    private fun arcValue(minutesLeft: Float) = if (minutesLeft in 0f..ALERT_WINDOW_MINUTES) minutesLeft else 0f

    private fun build(zman: ZmanListEntry, isNext: Boolean): ComplicationData {
        // the watch face counts the minutes down itself (Wear OS 4+); older ones show the fallback until the next update
        val minutesLeft = DynamicInstant.platformTimeWithSecondsPrecision()
            .durationUntil(DynamicInstant.withSecondsPrecision(zman.zman))
            .toIntSeconds().asFloat().div(60f)
        val dynamicArc = DynamicFloat.onCondition(minutesLeft.gt(ALERT_WINDOW_MINUTES).or(minutesLeft.lt(0f)))
            .use(0f).elseUse(minutesLeft)
        // a later zman in the timeline starts when the one before it passes, which is never inside its alert window
        val fallback = if (isNext) arcValue(Duration.between(Instant.now(), zman.zman).seconds / 60f) else 0f

        val monochromaticImage = MonochromaticImage.Builder(
            image = Icon.createWithResource(this, R.drawable.baseline_av_timer_24),
        ).setAmbientImage(
            ambientImage = Icon.createWithResource(this, R.drawable.baseline_av_timer_24_burn_protect)
        ).build()

        val contentDescription = TimeDifferenceComplicationText.Builder(
            TimeDifferenceStyle.SHORT_DUAL_UNIT, CountDownTimeReference(zman.zman)
        ).setText("${zman.title}: ^1").build()

        return RangedValueComplicationData.Builder(
            dynamicValue = dynamicArc,
            fallbackValue = fallback,
            min = 0f,
            max = ALERT_WINDOW_MINUTES,
            contentDescription = contentDescription,
        )
            .setText(PlainComplicationText.Builder(text = Utils.formatZmanTimeWithoutSeconds(baseContext, zman)).build())
            .setMonochromaticImage(monochromaticImage)
            .setTitle(PlainComplicationText.Builder(text = shortenTitle(zman.title)).build())
            .setColorRamp(COLOR_RAMP)
            .setTapAction(
                PendingIntent.getActivity(
                    this, 0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
    }
}
