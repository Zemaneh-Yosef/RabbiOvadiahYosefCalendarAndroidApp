package com.ej.rovadiahyosefcalendar.classes.netz

import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonSet
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonSetPoint
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * The Sun's disc in a panorama's pixels (the panorama's own, not the screen's: the screen scales them): its centre, horizontal
 * radius and vertical radius (the drawn Sun is round here, [radiusY] equals [radius]).
 */
data class SunDisc(val x: Float, val y: Float, val radius: Double, val radiusY: Double)

/**
 * How the Netz countdown frames its picture, free of the screen so that it can be tested: where the camera looks, which vantage
 * point and terrain it shows, where the Sun's disc is drawn against the ridge and the line along the ridge. NetzActivity only
 * draws what this works out. The counterpart of the iOS app's NetzScene.
 */
object NetzScene {
    /** Where the counted sunrise's height sits on the screen, from the top. */
    const val HORIZON_FRACTION = 0.82f

    /** The widest picture rendered (px); it is stretched to the screen (the terrain is soft at this scale anyway). */
    const val MAX_RENDER_WIDTH = 720

    /**
     * Horizontal field of view per unit of aspect ratio: about 14 degrees top to bottom on any screen, so a ridge a few
     * tenths of a degree high still reads, and the 18% below the horizon reaches about 2.5 degrees down (the near ground,
     * which the imagery can't detail at this scale, kept to a strip).
     */
    const val BASE_FOV_DEG = 14.0
    const val MIN_FOV_DEG = 5.0
    const val MAX_FOV_DEG = 60.0

    /** The Sun is not drawn when its apparent altitude (with the offset) is at or below this: it is far enough under the horizon. */
    const val SUN_VISIBLE_ABOVE_DEG = -1.5

    /** The least radius (px of the panorama) the Sun's disc is drawn with, so that it stays visible on a wide field of view. */
    const val MIN_SUN_RADIUS_PX = 5.0

    /**
     * Apparent elevation angle (degrees) of a point as the panorama draws it: straight from the eye, in standard air (the
     * Earth's curvature less refraction's bending, PanoramaRenderer's radius and k).
     */
    fun elevationAngle(observerM: Double, heightM: Double, distM: Double): Double = Math.toDegrees(
        atan2(heightM - observerM - distM * distM * (1 - PanoramaRenderer.REFRACTION_K) / (2 * PanoramaRenderer.EARTH_RADIUS_M), distM))

    /** The width (px) the panorama is rendered at for a screen this wide: smaller than the screen, and stretched over it. */
    fun renderWidth(screenWidth: Int): Int = min(screenWidth, MAX_RENDER_WIDTH).coerceAtLeast(1)

    /** The height (px) the panorama is rendered at: the screen's, scaled by the same as the width. */
    fun renderHeight(screenWidth: Int, screenHeight: Int): Int =
        (screenHeight.toLong() * renderWidth(screenWidth) / max(1, screenWidth)).toInt().coerceAtLeast(1)

    /** The horizontal field of view (degrees) of a picture this size: [BASE_FOV_DEG] per unit of aspect ratio, kept sane. */
    fun hFovDeg(renderWidth: Int, renderHeight: Int): Double = (BASE_FOV_DEG * (renderWidth.toDouble() / renderHeight)).coerceIn(MIN_FOV_DEG, MAX_FOV_DEG)

    /**
     * The panorama for a screen of [screenWidth] x [screenHeight] px, aimed at the counted sunrise (the Sun's true altitude
     * [riseAltDeg] and azimuth [riseAzDeg] then), from the [vantage] point that sees it (else the place itself, its eye on the
     * ground). The heading is rounded to 0.1 degree and the centre altitude to 0.05, so that a sunrise a hair later doesn't
     * make a new picture.
     */
    fun view(
        lat: Double, lon: Double, set: HorizonSet?, vantage: HorizonSetPoint?, riseAltDeg: Double, riseAzDeg: Double,
        screenWidth: Int, screenHeight: Int, air: SkyAir = SkyAir.TYPICAL,
    ): PanoramaView {
        val renderW = renderWidth(screenWidth)
        val renderH = renderHeight(screenWidth, screenHeight)
        return PanoramaView(
            lat = vantage?.lat ?: lat,
            lon = vantage?.lon ?: lon,
            eyeM = vantage?.height,
            headingDeg = (riseAzDeg * 10).roundToInt() / 10.0,
            centreAltDeg = (SkyColors.apparentAltitude(riseAltDeg) * 20).roundToInt() / 20.0,
            horizonFraction = HORIZON_FRACTION,
            hFovDeg = hFovDeg(renderW, renderH),
            width = renderW,
            height = renderH,
            horizon = vantage?.sunrise,
            terrainKey = set?.terrainKey,
            air = air,
        )
    }

    /**
     * How far the drawn Sun is raised (degrees) so that at the counted sunrise its top (any peak) or bottom (full reveal) is
     * exactly on the drawn ridge: 0 without a terrain sunrise ([fromTerrain]) or a drawn ridge toward it (see
     * [NetzCountdown.sunOffsetDeg]).
     */
    fun sunOffset(pano: Panorama?, riseAltDeg: Double?, riseAzDeg: Double?, kind: SunriseKind, fromTerrain: Boolean): Double {
        val ridge = if (fromTerrain && riseAzDeg != null) pano?.skylineAltAt(riseAzDeg) else null
        return NetzCountdown.sunOffsetDeg(ridge, riseAltDeg, kind)
    }

    /**
     * Where the Sun's disc is drawn when it is at true altitude [sunAltDeg] and azimuth [sunAzDeg]: seen in standard air, moved by
     * [offsetDeg] ([sunOffset]). Null when it is out of sight (at or below [SUN_VISIBLE_ABOVE_DEG] apparent) or behind the camera.
     */
    fun sunDisc(pano: Panorama, sunAltDeg: Double, sunAzDeg: Double, offsetDeg: Double): SunDisc? {
        val f = (pano.view.width / 2.0) / tan(Math.toRadians(pano.view.hFovDeg / 2))
        val app = SkyColors.apparentAltitude(sunAltDeg) + offsetDeg
        if (app <= SUN_VISIBLE_ABOVE_DEG) return null
        val c = pano.project(sunAzDeg, app) ?: return null
        val r = max(MIN_SUN_RADIUS_PX, f * tan(Math.toRadians(NetzCountdown.SUN_RADIUS_DEG)))
        return SunDisc(c.x, c.y, r, r)
    }

    /**
     * The line along the drawn ridge, left to right every [stepPx] screen px from 0 to [widthPx] (the screen's px: [scale] is the
     * screen's width over the panorama's): where no terrain was hit the level horizon at [horizonY], so the gold line runs on
     * across the sea or a plain instead of dropping to the bottom.
     */
    fun ridge(pano: Panorama, scale: Float, widthPx: Float, stepPx: Float, horizonY: Float): List<ScreenPoint> {
        val points = ArrayList<ScreenPoint>()
        var x = 0f
        while (x <= widthPx) {
            val top = pano.skylineAt(x / scale)
            points += ScreenPoint(x, if (top >= pano.view.height - 0.5f) horizonY else top * scale)
            x += stepPx
        }
        return points
    }
}
