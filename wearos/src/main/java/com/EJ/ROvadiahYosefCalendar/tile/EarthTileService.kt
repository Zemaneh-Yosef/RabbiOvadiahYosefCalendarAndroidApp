package com.EJ.ROvadiahYosefCalendar.tile

import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.types.LayoutString
import androidx.wear.protolayout.types.asLayoutConstraint
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders.Tile
import com.EJ.ROvadiahYosefCalendar.classes.LocationResolver
import com.EJ.ROvadiahYosefCalendar.classes.Utils
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.time.Duration
import java.time.Instant

private const val EARTH_ID = "earth"
/** How often the globe is drawn again (the night side moves a quarter of a degree a minute). */
private val REDRAW: Duration = Duration.ofMinutes(10)
/** The part of the screen's width the picture takes (the globe is [EarthRenderer.GLOBE_IN_IMAGE] of it, with the pointer around it). */
private const val GLOBE_FRACTION = 0.8f

/**
 * A second tile: the Earth above the user's place, lit by the Sun as it is now (the night side dark), and the next zman with a
 * countdown under it. A tap anywhere opens the app. The globe is drawn again every [REDRAW] and at each zman.
 */
class EarthTileService : MainTileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<Tile> {
        val (_, next) = getPreviousAndNextZman(applicationContext)
        val nextTime = next?.zman
        val device = requestParams.deviceConfiguration
        val globeDp = device.screenWidthDp * GLOBE_FRACTION
        val layout = materialScope(applicationContext, device) {
            val column = LayoutElementBuilders.Column.Builder()
                .setWidth(expand())
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .addContent(LayoutElementBuilders.Image.Builder()
                    .setResourceId(EARTH_ID)
                    .setWidth(dp(globeDp))
                    .setHeight(dp(globeDp))
                    .build())
            if (next != null && nextTime != null) {
                column.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(4f)).build())
                    .addContent(text((next.title + "  " + Utils.formatZmanTime(applicationContext, next)).layoutString,
                        typography = Typography.LABEL_MEDIUM, maxLines = 1, color = colorScheme.onSurface))
                    .addContent(text(LayoutString(countdownText(Duration.between(Instant.now(), nextTime).coerceAtLeast(Duration.ZERO)),
                        dynamicCountdown(nextTime), "in 00 h 00 min".asLayoutConstraint()),
                        typography = Typography.BODY_SMALL, color = colorScheme.secondary))
            }
            LayoutElementBuilders.Box.Builder()
                .setWidth(expand())
                .setHeight(expand())
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(openApp()).build())
                .addContent(column.build())
                .build()
        }
        // drawn again every few minutes, at the next zman if sooner
        val now = Instant.now()
        var refresh = now.plus(REDRAW)
        if (nextTime != null && nextTime.isBefore(refresh)) refresh = nextTime
        return Futures.immediateFuture(Tile.Builder()
            .setResourcesVersion(resourcesVersion(now))
            .setFreshnessIntervalMillis((Duration.between(now, refresh).toMillis() + 100).coerceAtLeast(60_000))
            .setTileTimeline(Timeline.fromLayoutElement(layout))
            .build())
    }

    /** A new version for each drawing period, so the globe is asked for again. */
    private fun resourcesVersion(now: Instant) = "earth-" + now.epochSecond / REDRAW.seconds

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> {
        val geo = LocationResolver.getLastGeoLocation(sharedPref)
        val device = requestParams.deviceConfiguration
        val sizePx = (device.screenWidthDp * GLOBE_FRACTION * device.screenDensity).toInt().coerceIn(120, 600)
        val next = getPreviousAndNextZman(applicationContext)[1]
        val now = Instant.now()
        val minutes = next?.zman?.let { Duration.between(now, it).seconds / 60.0 }?.coerceAtLeast(0.0)
        val jpeg = EarthRenderer.render(applicationContext, geo.latitude, geo.longitude, now, sizePx, minutes, next?.title)
        return Futures.immediateFuture(ResourceBuilders.Resources.Builder()
            .setVersion(requestParams.version)
            .addIdToImageMapping(EARTH_ID, ResourceBuilders.ImageResource.Builder()
                .setInlineResource(ResourceBuilders.InlineImageResource.Builder()
                    .setData(jpeg)
                    .setWidthPx(sizePx)
                    .setHeightPx(sizePx)
                    .setFormat(ResourceBuilders.IMAGE_FORMAT_UNDEFINED)// JPEG bytes, decoded by the tile renderer
                    .build())
                .build())
            .build())
    }
}
