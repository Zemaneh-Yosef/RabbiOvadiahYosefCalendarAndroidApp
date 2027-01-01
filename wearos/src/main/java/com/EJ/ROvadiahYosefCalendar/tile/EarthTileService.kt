package com.EJ.ROvadiahYosefCalendar.tile

import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.DimensionBuilders.degrees
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.sp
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
/** On a round screen: smaller, to leave the bottom edge for the zman's name and time, written along it. */
private const val GLOBE_FRACTION_ROUND = 0.72f
/** On a square screen, a line longer than this is set smaller, so it fits. */
private const val LONG_LINE = 20

private fun globeFraction(device: DeviceParametersBuilders.DeviceParameters) =
    if (device.screenShape == DeviceParametersBuilders.SCREEN_SHAPE_ROUND) GLOBE_FRACTION_ROUND else GLOBE_FRACTION

/**
 * A second tile: the Earth above the user's place, lit by the Sun as it is now (the night side dark), and the next zman with a
 * countdown under it. A tap anywhere opens the app. The globe is drawn again every [REDRAW] and at each zman.
 */
class EarthTileService : MainTileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<Tile> {
        if (!LocationResolver.hasPlace(sharedPref)) return super.onTileRequest(requestParams)// no place to show the Earth above
        val (_, next) = getPreviousAndNextZman(applicationContext)
        val nextTime = next?.zman
        val device = requestParams.deviceConfiguration
        val round = device.screenShape == DeviceParametersBuilders.SCREEN_SHAPE_ROUND
        val globeDp = device.screenWidthDp * globeFraction(device)
        val zmanLine = if (next != null && nextTime != null) next.title + "  " + Utils.formatZmanTime(applicationContext, next) else null
        val layout = materialScope(applicationContext, device) {
            val column = LayoutElementBuilders.Column.Builder()
                .setWidth(expand())
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .addContent(LayoutElementBuilders.Image.Builder()
                    .setResourceId(EARTH_ID)
                    .setWidth(dp(globeDp))
                    .setHeight(dp(globeDp))
                    .build())
            if (zmanLine != null && nextTime != null) {
                column.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(if (round) 2f else 4f)).build())
                // on a round screen the name and time go along the bottom edge (below), where a straight line is cut off
                if (!round) column.addContent(text(zmanLine.layoutString, maxLines = 1, color = colorScheme.onSurface,
                    typography = if (zmanLine.length > LONG_LINE) Typography.LABEL_SMALL else Typography.LABEL_MEDIUM))
                column.addContent(text(LayoutString(countdownText(Duration.between(Instant.now(), nextTime).coerceAtLeast(Duration.ZERO)),
                        dynamicCountdown(nextTime), "in 00 h 00 min".asLayoutConstraint()),
                        typography = Typography.BODY_SMALL, color = colorScheme.secondary))
            }
            val box = LayoutElementBuilders.Box.Builder()
                .setWidth(expand())
                .setHeight(expand())
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(openApp()).build())
            if (round && zmanLine != null) {
                // the globe and countdown, kept clear of the curved line
                box.addContent(LayoutElementBuilders.Box.Builder()
                    .setWidth(expand())
                    .setHeight(expand())
                    .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                    .setModifiers(ModifiersBuilders.Modifiers.Builder()
                        .setPadding(ModifiersBuilders.Padding.Builder().setBottom(dp(22f)).build()).build())
                    .addContent(column.build())
                    .build())
                box.addContent(LayoutElementBuilders.Arc.Builder()
                    .setAnchorAngle(degrees(180f))// the bottom
                    .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_CENTER)
                    .setArcDirection(LayoutElementBuilders.ARC_DIRECTION_COUNTER_CLOCKWISE)// left to right along the bottom
                    .addContent(LayoutElementBuilders.ArcText.Builder()
                        .setText(zmanLine)
                        .setArcDirection(LayoutElementBuilders.ARC_DIRECTION_COUNTER_CLOCKWISE)
                        .setFontStyle(LayoutElementBuilders.FontStyle.Builder()
                            .setSize(sp(14f))
                            .setWeight(LayoutElementBuilders.FONT_WEIGHT_MEDIUM)
                            .setColor(colorScheme.onSurface.prop)
                            .build())
                        .build())
                    .build())
            } else box.addContent(column.build())
            box.build()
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
        if (!LocationResolver.hasPlace(sharedPref)) return super.onTileResourcesRequest(requestParams)
        val geo = LocationResolver.getLastGeoLocation(sharedPref)
        val device = requestParams.deviceConfiguration
        val sizePx = (device.screenWidthDp * globeFraction(device) * device.screenDensity).toInt().coerceIn(120, 600)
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
