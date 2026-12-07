package com.ej.rovadiahyosefcalendar.activities

import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.ej.rovadiahyosefcalendar.R
import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar
import com.ej.rovadiahyosefcalendar.classes.handasi.GeometricTesting
import com.kosherjava.zmanim.ZmanimCalendar
import com.ej.rovadiahyosefcalendar.classes.Utils
import com.ej.rovadiahyosefcalendar.classes.ZmanimNames
import com.ej.rovadiahyosefcalendar.classes.netz.Panorama
import com.ej.rovadiahyosefcalendar.classes.netz.PanoramaRenderer
import com.ej.rovadiahyosefcalendar.classes.netz.PanoramaView
import com.ej.rovadiahyosefcalendar.classes.netz.PhysicalSky
import com.ej.rovadiahyosefcalendar.classes.netz.SkyAir
import com.ej.rovadiahyosefcalendar.classes.netz.SkyAirClient
import com.ej.rovadiahyosefcalendar.classes.netz.SkyColors
import com.ej.rovadiahyosefcalendar.classes.netz.SkyMoon
import com.ej.rovadiahyosefcalendar.classes.netz.TerrainTiles
import com.ej.rovadiahyosefcalendar.classes.royzmanim.DemHorizonPoint
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonProfile
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonSet
import com.ej.rovadiahyosefcalendar.classes.royzmanim.HorizonSetPoint
import com.ej.rovadiahyosefcalendar.classes.royzmanim.Limb
import com.ej.rovadiahyosefcalendar.classes.royzmanim.VisibleOptions
import com.ej.rovadiahyosefcalendar.classes.royzmanim.ROYSPACalculator
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionStatus
import com.ej.rovadiahyosefcalendar.classes.royzmanim.SolarEvent
import com.ej.rovadiahyosefcalendar.classes.royzmanim.StarNightfall
import com.kosherjava.zmanim.util.GeoLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan
import kotlin.time.Duration.Companion.milliseconds

/**
 * The horizon view, for checking the visible sunrise (and sunset) of a date: the place's terrain toward it, drawn as on the Netz
 * screen, the sky and the Sun at a chosen moment of the day, and what the calendar says about it. Opened from the location
 * dialog. The Sun is placed in the air the calendar computes the visible sunrise with (ROYSPACalculator.getRefractionFor, as
 * the website's horizon-3d page does), so at the calendar's time its top (Any Peak) or bottom (Full Reveal) meets the ridge.
 * Where the refraction server has a horizon the ridge is the Netz screen's gold line; elsewhere only the drawn terrain, dashed.
 */
class HorizonViewActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    // a calendar equals another for the same place and date (KosherJava's equals), so a new one with newer data or a visible
    // sunrise just computed would not count as a change: never equal, and counted, for the effects that depend on it
    private var calendar by mutableStateOf<ROZmanimCalendar?>(null, neverEqualPolicy())
    private var calendarStamp by mutableIntStateOf(0)
    /** The weather, terrain or visible sunrise is still loading for the date shown: the times may still move (the banner). */
    private var updating by mutableStateOf(false)
    private var shownDate: LocalDate? = null
    private var fullDisk = false

    private val refractionListener: (Double, Double) -> Unit = { _, _ ->
        runOnUiThread { if (!isFinishing && !isDestroyed) { calendar = newCalendar(); calendarStamp++ } }
    }
    private val statusListener = Runnable { runOnUiThread { updateStatus() } }

    private fun updateStatus() {
        val geo = calendar?.geoLocation ?: return
        val date = shownDate ?: return
        updating = ROZmanimCalendar.isUpdating(geo, date, fullDisk)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        supportActionBar?.hide()
        prefs = getSharedPreferences(MainFragmentManagerActivity.SHARED_PREF, MODE_PRIVATE)
        calendar = newCalendar()
        val zone = ZoneId.of(MainFragmentManagerActivity.sCurrentTimeZoneID)
        val start = if (intent.hasExtra(EXTRA_DATE)) LocalDate.ofEpochDay(intent.getLongExtra(EXTRA_DATE, 0)) else LocalDate.now(zone)
        setContent { AppTheme { HorizonScreen(start) } }
    }

    override fun onStart() {
        super.onStart()
        RefractionRepository.addListener(refractionListener)
        RefractionStatus.addListener(statusListener)
        RefractionRepository.ensureFresh(MainFragmentManagerActivity.sLatitude, MainFragmentManagerActivity.sLongitude)
        updateStatus()
    }

    override fun onStop() {
        RefractionRepository.removeListener(refractionListener)
        RefractionStatus.removeListener(statusListener)
        super.onStop()
    }

    private fun newCalendar() = GeometricTesting.calendar(
        GeoLocation(
            MainFragmentManagerActivity.sCurrentLocationName,
            MainFragmentManagerActivity.sLatitude,
            MainFragmentManagerActivity.sLongitude,
            0.0, // as on the Netz screen: the eye height comes from the horizon's vantage point
            ZoneId.of(MainFragmentManagerActivity.sCurrentTimeZoneID),
        )
    )

    private fun zmanimNames(): ZmanimNames {
        val hebrew = prefs.getBoolean("isZmanimInHebrew", false)
        val translated = !hebrew && prefs.getBoolean("isZmanimEnglishTranslated", false)
        val americanized = !hebrew && !translated && prefs.getBoolean("isZmanimAmericanized", false)
        return ZmanimNames(hebrew, translated, americanized)
    }

    /** The app's Material 3 look: its light or dark mode, with the wallpaper's colours where Android has them (as the main screen). */
    @Composable
    private fun AppTheme(content: @Composable () -> Unit) {
        val dark = isSystemInDarkTheme()
        val context = LocalContext.current
        val scheme = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dark -> darkColorScheme()
            else -> lightColorScheme()
        }
        MaterialTheme(colorScheme = scheme, content = content)
    }

    // ------------------------------------------------------------------------------------------------ the day's moments

    /** A date's moments. netz: the visible sunrise of the kind chosen (netzVisible) or the sea-level fallback; shkia: the listed sunset. */
    private class Moments(
        val alot: Instant?, val netz: Instant?, val netzVisible: Boolean, val seaRise: Instant?, val chatzot: Instant?,
        val plag: Instant?, val shkia: Instant?, val seaSet: Instant?, val tzet: Instant?,
        /** the slider's ends: the Sun 19.8 degrees below the horizon in the morning and the evening */
        val rangeFrom: Instant?, val rangeTo: Instant?,
    )

    private fun momentsOf(cal: ROZmanimCalendar, date: LocalDate, kind: NetzActivity.SunriseKind): Moments {
        cal.localDate = date
        val visible = if (kind == NetzActivity.SunriseKind.FULL_REVEAL) cal.sunriseFullDisk else cal.haNetz
        return Moments(
            cal.alotHashachar, visible ?: cal.haNetzFallback, visible != null, cal.seaLevelSunrise, cal.chatzot,
            cal.plagHaminchaYalkutYosef, cal.listedSunset, cal.seaLevelSunset, cal.tzeit,
            cal.getSunriseOffsetByDegrees(ZmanimCalendar.GEOMETRIC_ZENITH + RANGE_DEPRESSION_DEG),
            cal.getSunsetOffsetByDegrees(ZmanimCalendar.GEOMETRIC_ZENITH + RANGE_DEPRESSION_DEG),
        )
    }

    /** The air at a date's sunrise or sunset, for the sky's colours (as the Netz screen works it out for the sunrise). Blocking. */
    private fun skyAirAt(cal: ROZmanimCalendar, data: RefractionRepository.RefractionData?, date: LocalDate, event: SolarEvent, at: Instant?): SkyAir {
        val geo = cal.geoLocation
        val ozone = geo?.let { SkyAir.ozoneClimatologyDu(it.latitude, it.longitude, date.dayOfYear) }
        if (data == null) return SkyAir.TYPICAL.copy(ozoneDu = SkyAir.of(null, null, null, ozone).ozoneDu)
        val aod = try {
            StarNightfall.hazeOn(data.haze, date, StarNightfall.HazeMoment(SUN_AT_HORIZON_DEPRESSION_DEG, event == SolarEvent.SUNRISE))?.aod
        } catch (e: Exception) { Log.e(TAG, "Haze failed", e); null }
        val spec = try {
            geo?.let { data.provider?.airFor(date, event, it) }
        } catch (e: Exception) { Log.e(TAG, "Weather failed", e); null }
        val haze = if (data.haze == null || geo == null || at == null) null else try {
            SkyAirClient.at(geo.latitude, geo.longitude, at)
        } catch (e: Exception) { Log.e(TAG, "The haze's make-up failed", e); null }
        return SkyAir.of(aod, spec, haze, ozone)
    }

    /** The vantage point of the horizon set that wins this event in this direction (as the website picks it). */
    private fun vantageFor(set: HorizonSet?, event: SolarEvent, azDeg: Double): HorizonSetPoint? {
        if (set == null || set.points.isEmpty()) return null
        for (p in set.points) for (w in p.wins[event] ?: emptyList()) {
            val inside = if (w[0] <= w[1]) azDeg >= w[0] && azDeg <= w[1] else azDeg >= w[0] || azDeg <= w[1]
            if (inside) return p
        }
        return set.points.firstOrNull { it.profile(event) != null } ?: set.points[0]
    }

    /** Which of the server's horizons a direction belongs to: the east's (sunrise) or the west's (sunset). */
    private fun facingOf(azDeg: Double) = if (ServerHorizon.norm(azDeg) >= 180.0) SolarEvent.SUNSET else SolarEvent.SUNRISE

    /** An angle's difference brought into -180..180. */
    private fun wrapDeg(d: Double) = ((d % 360.0) + 540.0) % 360.0 - 180.0

    /**
     * A marked direction, for its label: the azimuth, the drawn ridge's altitude and, where the server has the horizon there, its
     * ridge as the calendar traces it (when it is the vantage point and air the picture is drawn with) and how far and high it is.
     */
    private fun markerInfo(az: Double, set: HorizonSet?, pano: Panorama?, pictureVantage: HorizonSetPoint?, air: ROYSPACalculator.AirRefraction?): String {
        val facing = facingOf(az)
        val v = vantageFor(set, facing, az)
        val p = ServerHorizon(v?.profile(facing)).at(az)
        val parts = mutableListOf("%.2f°".format(az))
        pano?.skylineAltAt(az)?.let { parts += getString(R.string.horizon_marker_drawn, "%.2f°".format(it)) }
        if (p != null) {
            if (air != null && pictureVantage != null && v == pictureVantage) {
                parts += getString(R.string.horizon_marker_calendar, "%.3f°".format(air.ridgeOf(p)))
            }
            parts += "%.1f km, %.0f m".format(p.distanceKm, p.heightM)
        }
        return parts.joinToString("  ·  ")
    }

    /** The server's horizon point toward a direction: the nearest within [MAX_GAP_DEG], else null (no server horizon there). */
    private class ServerHorizon(profile: HorizonProfile?) {
        private val pts = profile?.points?.filterIsInstance<DemHorizonPoint>()?.sortedBy { norm(it.azimuthDeg) } ?: emptyList()
        private val az = DoubleArray(pts.size) { norm(pts[it].azimuthDeg) }

        fun at(azDeg: Double): DemHorizonPoint? {
            if (pts.isEmpty()) return null
            val a = norm(azDeg)
            var i = java.util.Arrays.binarySearch(az, a)
            if (i < 0) i = -i - 1
            var best: DemHorizonPoint? = null
            var bestD = MAX_GAP_DEG
            for (j in intArrayOf(i - 1, i, i + 1, 0, pts.size - 1)) {
                if (j < 0 || j >= pts.size) continue
                val d = abs(((az[j] - a) % 360 + 540) % 360 - 180)
                if (d <= bestD) { bestD = d; best = pts[j] }
            }
            return best
        }

        /** The two points either side of a direction and how far along from the first it is (as the visible times interpolate). */
        fun around(azDeg: Double): Triple<DemHorizonPoint, DemHorizonPoint, Double>? {
            if (pts.size < 2) return null
            val a = norm(azDeg)
            var lo: Int
            var hi: Int
            if (a < az[0] || a >= az[pts.size - 1]) { lo = pts.size - 1; hi = 0 } else {
                lo = 0; hi = pts.size - 1
                while (hi - lo > 1) { val m = (lo + hi) shr 1; if (az[m] <= a) lo = m else hi = m }
            }
            val gap = ((az[hi] - az[lo]) % 360 + 360) % 360
            if (gap > MAX_INTERPOLATION_GAP_DEG) return null
            return Triple(pts[lo], pts[hi], if (gap == 0.0) 0.0 else (((a - az[lo]) % 360 + 360) % 360) / gap)
        }

        companion object {
            fun norm(a: Double) = ((a % 360.0) + 360.0) % 360.0
        }
    }

    /**
     * The Sun at a moment as the calendar sees it against its horizon, and where to draw it on the panorama (whose terrain is in
     * standard air, k = 0.13). top / bottom: the apparent altitudes of its limbs; ridge: the ridge's apparent elevation toward it,
     * both in the calendar's air when the server has the ridge there (else the drawn ridge and standard air); drawnCentre /
     * drawnHalfHeight: the disc on the panorama, moved by what the drawing leaves out of the ridge so it stands where it really
     * is against it (as the website's horizon-3d page places it).
     */
    private class SunPlacement(
        val trueAlt: Double, val azimuth: Double, val top: Double, val bottom: Double, val ridge: Double?, val ridgeKm: Double?,
        val calendarAir: Boolean, val weather: Boolean, val drawnCentre: Double, val drawnHalfHeight: Double,
        /** The calendar's own test: the Sun's true altitude by its own position, its radius, and its threshold toward it (true degrees). */
        val calTrue: Double? = null, val calRadius: Double? = null, val calThreshold: Double? = null,
        /** The picture's own ridge toward the Sun (apparent, standard air), where the server has one there too. */
        val drawnRidge: Double? = null,
    ) {
        val centre get() = (top + bottom) / 2
    }

    /** The calendar's air and its own thresholds for the vantage point shown (what its visible times compare the Sun with). */
    private class CalendarCheck(
        val air: ROYSPACalculator.AirRefraction, val calc: ROYSPACalculator, val geo: GeoLocation,
        val thresholds: ROYSPACalculator.Thresholds?,
    ) {
        /** The threshold toward a direction, interpolated as the visible times do; null where they would find no horizon. */
        fun thresholdAt(a0: Double): Double? {
            val th = thresholds ?: return null
            val az = th.azimuthDeg
            val thr = th.thresholdDeg
            val n = az.size
            if (n < 2) return null
            val a = ((a0 % 360) + 360) % 360
            var lo: Int
            var hi: Int
            if (a < az[0] || a >= az[n - 1]) { lo = n - 1; hi = 0 } else {
                lo = 0; hi = n - 1
                while (hi - lo > 1) { val m = (lo + hi) shr 1; if (az[m] <= a) lo = m else hi = m }
            }
            val gap = ((az[hi] - az[lo]) % 360 + 360) % 360
            if (gap == 0.0) return max(thr[lo], thr[hi])
            if (gap > MAX_INTERPOLATION_GAP_DEG) return null
            return thr[lo] + (thr[hi] - thr[lo]) * (((a - az[lo]) % 360 + 360) % 360) / gap
        }
    }

    /** What the sky is drawn for: a moment (to [SKY_EVERY_S]), the picture's size and view, and the air. */
    private data class SkyRequest(
        val second: Long?, val wPx: Int, val hPx: Int, val heading: Double, val centreAlt: Double, val fov: Double,
        val air: SkyAir?, val lightPollution: Double?, val elevation: Double,
    )

    /**
     * How far the picture's ridge stands from the calendar's toward the Sun at the calendar's sunrise / sunset (the Netz screen's
     * sunOffset): the Sun is moved by it, so at that moment its limb is on the drawn line. One amount for the day, not one per
     * azimuth, so the Sun moves steadily over the bumps of the drawn terrain. ridge: the calendar's ridge then.
     */
    private class SunAnchor(val bend: Double, val ridge: Double)

    private fun anchorAt(at: Instant?, check: CalendarCheck?, horizon: ServerHorizon, pano: Panorama?): SunAnchor? {
        if (at == null || check == null || pano == null) return null
        val st = check.calc.sunTrue(at.toEpochMilli() / 86_400_000.0 + 2440587.5, check.geo)
        val p = placeSunIn(st, check.air, horizon, pano, null)
        val ridge = p.ridge ?: return null
        val drawn = p.drawnRidge ?: return null
        return SunAnchor((ridge - drawn).coerceIn(-MAX_SUN_BEND_DEG, MAX_SUN_BEND_DEG), ridge)
    }

    private fun placeSun(sun: DoubleArray, at: Instant, check: CalendarCheck?, horizon: ServerHorizon, pano: Panorama?, anchor: SunAnchor?): SunPlacement {
        if (check == null) return placeSunIn(sun, null, horizon, pano, anchor)
        // the calendar's own Sun position for the vantage point, and its own test against its thresholds
        val st = check.calc.sunTrue(at.toEpochMilli() / 86_400_000.0 + 2440587.5, check.geo)
        val placed = placeSunIn(st, check.air, horizon, pano, anchor)
        val threshold = check.thresholdAt(st[1]) ?: return placed
        return SunPlacement(placed.trueAlt, placed.azimuth, placed.top, placed.bottom, placed.ridge, placed.ridgeKm, placed.calendarAir,
            placed.weather, placed.drawnCentre, placed.drawnHalfHeight, st[0], check.air.sunRadiusDeg, threshold, placed.drawnRidge)
    }

    /** The anchor's share at a Sun this high (apparent centre) over the day's ridge: all of it near the ridge, none well above it. */
    private fun anchorShare(centre: Double, anchor: SunAnchor): Double =
        ((SUN_BEND_FADE_TO_DEG - (centre - anchor.ridge)) / (SUN_BEND_FADE_TO_DEG - SUN_BEND_FULL_TO_DEG)).coerceIn(0.0, 1.0)

    private fun placeSunIn(sun: DoubleArray, air: ROYSPACalculator.AirRefraction?, horizon: ServerHorizon, pano: Panorama?, anchor: SunAnchor?): SunPlacement {
        val server = horizon.at(sun[1])
        val t = sun[0]
        if (air == null) {// until the calendar's air is ready: standard refraction, the drawn ridge
            val c = SkyColors.apparentAltitude(t)
            return SunPlacement(t, sun[1], c + SUN_RADIUS_DEG, c - SUN_RADIUS_DEG, pano?.skylineAltAt(sun[1]), null, false, false, c, SUN_RADIUS_DEG)
        }
        val sd = air.sunRadiusDeg
        val top = air.apparentOf(t + sd)
        val bottom = air.apparentOf(t - sd)
        val centre = (top + bottom) / 2
        // drawn where the calendar puts it, moved by the day's anchor (see SunAnchor) while it is near the ridge
        val drawnCentre = centre - (anchor?.let { it.bend * anchorShare(centre, it) } ?: 0.0)
        if (server == null || pano == null) {
            return SunPlacement(t, sun[1], top, bottom, pano?.skylineAltAt(sun[1]), null, false, air.provided, drawnCentre, (top - bottom) / 2)
        }
        // the ridge exactly as the calendar reduces it (its own floor, the highest of the point and its alternates, never below
        // the sea horizon); which of them it is, for the distance and for where the drawing puts it
        val ridge = horizon.around(sun[1])?.let { (lo, hi, f) -> air.ridgeOf(lo) + (air.ridgeOf(hi) - air.ridgeOf(lo)) * f } ?: air.ridgeOf(server)
        var km = server.distanceKm
        var best = air.elevationOf(server.heightM, server.distanceKm * 1000)
        for (a in server.alternates) {
            val e = air.elevationOf(a[1], a[0] * 1000)
            if (e > best) { best = e; km = a[0] }
        }
        // where the picture has the ridge toward the Sun (for the readout and the anchor): its drawn top; where nothing was drawn
        // there, the server's point drawn as the panorama would draw it (straight lines from the eye, the Earth's curvature less k)
        val d = km * 1000
        val hm = if (km == server.distanceKm) server.heightM else server.alternates.first { it[0] == km }[1]
        val drawn = pano.skylineAltAt(sun[1]) ?: Math.toDegrees(atan2(hm - pano.eyeM - d * d * (1 - PANORAMA_K) / (2 * EARTH_RADIUS_M), d))
        return SunPlacement(t, sun[1], top, bottom, ridge, km, true, air.provided, drawnCentre, (top - bottom) / 2, drawnRidge = drawn)
    }

    // ------------------------------------------------------------------------------------------------ the screen

    @Composable
    private fun HorizonScreen(startDate: LocalDate) {
        val cal = calendar ?: return
        val stamp = calendarStamp
        val lat = MainFragmentManagerActivity.sLatitude
        val lon = MainFragmentManagerActivity.sLongitude
        val zone = remember(cal) { ZoneId.of(MainFragmentManagerActivity.sCurrentTimeZoneID) }
        val names = remember { zmanimNames() }
        val clock = remember { DateTimeFormatter.ofPattern(Utils.dateFormatPattern(this, true)) }

        var kind by remember {
            mutableStateOf(if (prefs.getString(PREF_KIND, null) == NetzActivity.SunriseKind.FULL_REVEAL.pref) NetzActivity.SunriseKind.FULL_REVEAL else NetzActivity.SunriseKind.ANY_PEAK)
        }
        var showPicker by remember { mutableStateOf(false) }
        var date by remember { mutableStateOf(startDate) }
        // today opens at the current time, another day at its sunrise (once it is known)
        var time by remember { mutableStateOf(if (startDate == LocalDate.now(zone)) Instant.now() else null) }
        var event by remember { mutableStateOf<SolarEvent?>(null) }
        var follow by remember { mutableStateOf(false) }
        var readoutsOpen by remember { mutableStateOf(false) }
        // looking around: a direction chosen by dragging (null: the event's Sun, or the Sun followed), the zoom by pinching,
        // whether a finger is down (the terrain is redrawn once it lifts), a marked direction, and the eye raised above the vantage
        var look by remember { mutableStateOf<Double?>(null) }
        var zoom by remember { mutableStateOf(1.0) }
        var gesturing by remember { mutableStateOf(false) }
        var marker by remember { mutableStateOf<Double?>(null) }
        var eyeExtra by remember { mutableStateOf(0.0) }
        SideEffect {
            shownDate = date
            fullDisk = kind == NetzActivity.SunriseKind.FULL_REVEAL
        }
        LaunchedEffect(stamp, date, kind) { updateStatus() }

        var moments by remember { mutableStateOf<Pair<Pair<LocalDate, NetzActivity.SunriseKind>, Moments>?>(null) }
        // each new calendar in turn, never cancelling the one under way (a burst of them after a start would keep restarting it)
        LaunchedEffect(date, kind) {
            snapshotFlow { calendarStamp }.conflate().collect {
                val copy = (calendar ?: return@collect).copy
                val m = withContext(Dispatchers.Default) { momentsOf(copy, date, kind) }
                moments = Pair(Pair(date, kind), m)
            }
        }
        val day = moments?.takeIf { it.first.first == date }?.second
        // the visible sunrise computed afresh now, by the calendar's own calculator and options (the calendar may show one stored
        // by an earlier run): if the two differ, the stored one is stale
        var fresh by remember { mutableStateOf<Pair<Pair<LocalDate, NetzActivity.SunriseKind>, Instant?>?>(null) }
        LaunchedEffect(date, kind) {
            snapshotFlow { calendarStamp }.conflate().collect {
                val c = calendar ?: return@collect
                val copy = c.copy
                val set = c.refractionData?.horizon
                val r = withContext(Dispatchers.Default) {
                    try {
                        val calc = copy.royCalculator ?: return@withContext null
                        if (set == null) return@withContext null
                        val options = if (kind == NetzActivity.SunriseKind.FULL_REVEAL) VisibleOptions(24, 10.0, null, false, Limb.FULL, null)
                            else VisibleOptions(24, 10.0, null, true, Limb.ANY, null)
                        val ms = calc.getVisibleSunrise(date, copy.geoLocation, set, options)
                        if (ms.isFinite()) Instant.ofEpochMilli(Math.round(ms)) else null
                    } catch (e: Exception) { Log.e(TAG, "Recomputing the visible sunrise failed", e); null }
                }
                fresh = Pair(Pair(date, kind), r)
            }
        }
        val freshNetz = fresh?.takeIf { it.first == Pair(date, kind) }?.second
        LaunchedEffect(day) {
            if (day != null && time == null) time = day.netz ?: day.seaRise
        }
        val t = time
        val sunNow = t?.let { StarNightfall.sunAltAz(it.toEpochMilli().toDouble(), lat, lon) }
        // which way to face: chosen, else by where the Sun is at the moment shown
        val ev = event ?: if (sunNow != null && sunNow[1] >= 180.0) SolarEvent.SUNSET else SolarEvent.SUNRISE
        val evInstant = if (ev == SolarEvent.SUNRISE) day?.netz ?: day?.seaRise else day?.shkia ?: day?.seaSet
        val evAltAz = evInstant?.let { StarNightfall.sunAltAz(it.toEpochMilli().toDouble(), lat, lon) }

        val data = cal.refractionData
        var skyAirState by remember { mutableStateOf<SkyAir?>(null) }
        LaunchedEffect(data, date, ev, evInstant) {
            skyAirState = withContext(Dispatchers.IO) { skyAirAt(cal, data, date, ev, evInstant) }
        }
        val skyAir = skyAirState

        val picture: @Composable (Modifier) -> Unit = { pictureModifier ->
            BoxWithConstraints(pictureModifier) {
                val wPx = constraints.maxWidth
                val hPx = constraints.maxHeight
                val renderW = min(wPx, MAX_RENDER_WIDTH).coerceAtLeast(1)
                val renderH = (hPx.toLong() * renderW / max(1, wPx)).toInt().coerceAtLeast(1)
                val aspect = renderW.toDouble() / renderH
                val baseFov = (VERTICAL_FOV_DEG * aspect).coerceIn(MIN_BASE_FOV_DEG, MAX_FOV_DEG)
                val fov = (baseFov / zoom).coerceIn(MIN_FOV_DEG, MAX_FOV_DEG)

                // facing the direction dragged to, else the event's Sun, or (following) the Sun now
                val heading = look ?: when {
                    follow && sunNow != null -> sunNow[1]
                    evAltAz != null -> (evAltAz[1] * 10).roundToInt() / 10.0
                    else -> if (ev == SolarEvent.SUNRISE) 90.0 else 270.0
                }
                // following a Sun high in the sky raises the view just enough to keep it FOLLOW_SUN_ABOVE of the picture over the
                // horizon's row (the horizon then leaves the picture): a point at altitude a is f * (tan a - tan c) above that row
                val vFov = fov / aspect
                val centreAlt = if (follow && sunNow != null) {
                    val tanApp = tan(Math.toRadians(SkyColors.apparentAltitude(sunNow[0])))
                    val room = FOLLOW_SUN_ABOVE * hPx / ((wPx / 2.0) / tan(Math.toRadians(fov / 2)))
                    if (tanApp > room) Math.toDegrees(kotlin.math.atan(tanApp - room)) else 0.0
                } else 0.0
                // The terrain is drawn for a settled view; in between, the last picture is moved and scaled to the view now (so the
                // view can follow the Sun smoothly while the time slider moves). It settles once no finger is on the picture and
                // the view has kept still a moment, or at once when the picture moved would leave much of the view uncovered.
                var settled by remember { mutableStateOf(Triple(heading, fov, centreAlt)) }
                LaunchedEffect(heading, fov, centreAlt, gesturing) {
                    if (gesturing) return@LaunchedEffect
                    val (h0, f0, c0) = settled
                    if (h0 == heading && f0 == fov && c0 == centreAlt) return@LaunchedEffect
                    val far = abs(wrapDeg(heading - h0)) > fov * RESETTLE_SHARE || abs(centreAlt - c0) > vFov * RESETTLE_SHARE
                    if (!far) delay(SETTLE_MS.milliseconds)
                    settled = Triple(heading, fov, centreAlt)
                }
                val (drawHeading, drawFov, drawCentreAlt) = settled
                val facing = facingOf(drawHeading)
                val horizonSet = data?.horizon
                val vantage = vantageFor(horizonSet, facing, drawHeading)
                val profile = vantage?.profile(facing)
                val server = remember(profile) { ServerHorizon(profile) }
                val eyeM = vantage?.height?.plus(eyeExtra)
                // the Sun is checked from the vantage point that serves its own direction, whichever way the picture faces
                val sunFacing = sunNow?.let { facingOf(it[1]) } ?: facing
                val sunVantage = sunNow?.let { vantageFor(horizonSet, sunFacing, it[1]) } ?: vantage
                val sunProfile = sunVantage?.profile(sunFacing)
                val sunServer = remember(sunProfile) { ServerHorizon(sunProfile) }
                val sunEyeM = sunVantage?.height?.plus(eyeExtra)

                // the calendar's air for this date, event and vantage point (traced the first time, so off the main thread)
                var air by remember { mutableStateOf<Pair<String, CalendarCheck?>?>(null) }
                val airKey = "$date|$sunFacing|${sunVantage?.lat}|${sunVantage?.lon}|$sunEyeM|${data?.hashCode()}"
                LaunchedEffect(airKey) {
                    val copy = cal.copy
                    val r = withContext(Dispatchers.Default) {
                        try {
                            val calc = copy.royCalculator ?: return@withContext null
                            val geo = GeoLocation("", sunVantage?.lat ?: lat, sunVantage?.lon ?: lon, max(0.0, sunEyeM ?: 0.0), zone)
                            val refraction = calc.getRefractionFor(date, geo, sunFacing, sunEyeM, sunVantage?.ground)
                            val thresholds = sunProfile?.let { calc.getHorizonThresholds(date, geo, it, sunFacing, sunEyeM, sunVantage?.ground) }
                            CalendarCheck(refraction, calc, geo, thresholds)
                        } catch (e: Exception) {
                            Log.e(TAG, "The calendar's refraction failed", e); null
                        }
                    }
                    air = Pair(airKey, r)
                }
                val check = air?.takeIf { it.first == airKey }?.second
                val calAir = check?.air

                // drawn wider than the view by a margin each side (the same pixels per degree), so the picture can be moved
                // while the view follows the Sun or is turned, before it is drawn again
                val marginPx = (renderW * PICTURE_MARGIN).roundToInt()
                val drawWidth = renderW + 2 * marginPx
                val drawWideFov = Math.toDegrees(2 * kotlin.math.atan(tan(Math.toRadians(drawFov / 2)) * drawWidth / renderW)).coerceAtMost(170.0)
                val view = if (skyAir == null) null else PanoramaView(
                    lat = vantage?.lat ?: lat, lon = vantage?.lon ?: lon, eyeM = eyeM,
                    headingDeg = drawHeading, centreAltDeg = drawCentreAlt, horizonFraction = HORIZON_FRACTION, hFovDeg = drawWideFov,
                    width = drawWidth, height = renderH, horizon = profile, terrainKey = horizonSet?.terrainKey, air = skyAir,
                )

                // the sky at the moment shown (every few seconds of it), on a small grid stretched over the picture
                val skyElevation = eyeM ?: 0.0
                val lightPollution = data?.haze?.blpCdM2
                val skySecond = t?.let { it.epochSecond / SKY_EVERY_S * SKY_EVERY_S }
                var skyImage by remember { mutableStateOf<Triple<ImageBitmap, Float, Float>?>(null) }
                // one renderer for the screen's life, always drawing the newest moment asked for: while the slider is dragged it
                // skips the moments passed over instead of starting (and dropping) a sky for each, so the sky keeps up with it
                val skyAsk = rememberUpdatedState(SkyRequest(skySecond, wPx, hPx, heading, centreAlt, fov, skyAir, lightPollution, skyElevation))
                LaunchedEffect(Unit) {
                    snapshotFlow { skyAsk.value }.distinctUntilChanged().conflate().collect { ask ->
                    val skySecond = ask.second ?: return@collect
                    skyImage = withContext(Dispatchers.Default) {
                        val (_, wPx, hPx, heading, centreAlt, fov, skyAir, lightPollution, skyElevation) = ask
                        try {
                            val sun = StarNightfall.sunAltAz(skySecond * 1000.0, lat, lon)
                            val year = Instant.ofEpochSecond(skySecond).atZone(zone).year
                            val moon = try { SkyMoon.at(skySecond * 1000, lat, lon, skyElevation) } catch (e: Exception) { null }
                            val ps = PhysicalSky(SkyColors.apparentAltitude(sun[0]), sun[1], skyAir ?: SkyAir.TYPICAL, skyElevation, lightPollution, year, moon)
                            val rows = (SKY_COLS.toLong() * hPx / max(1, wPx)).toInt().coerceIn(SKY_COLS / 2, SKY_COLS * 3)
                            val im = ps.render(SKY_COLS, rows, max(1, wPx), max(1, hPx), heading, centreAlt, HORIZON_FRACTION, fov)
                            Triple(Bitmap.createBitmap(im.argb, im.cols, im.rows, Bitmap.Config.ARGB_8888).asImageBitmap(),
                                (im.ground * 256).roundToInt() / 256f, (im.groundColour * 64).roundToInt() / 64f)
                        } catch (e: Exception) {
                            Log.e(TAG, "Drawing the sky failed", e)
                            null
                        }
                    } ?: skyImage
                    }
                }
                val ground = skyImage?.second ?: PhysicalSky.MIN_GROUND.toFloat()
                val groundColour = skyImage?.third ?: 0f

                var panorama by remember { mutableStateOf<Panorama?>(null) }
                var image by remember { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(view) {
                    if (view == null) { panorama = null; image = null; return@LaunchedEffect }
                    suspend fun renderOnce(preview: Boolean): Panorama? = try {
                        withContext(Dispatchers.IO) {
                            PanoramaRenderer.render(TerrainTiles(cacheDir, terrainKey = view.terrainKey), view, preview) { !isActive }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Rendering the panorama failed", e); null
                    } catch (e: OutOfMemoryError) {
                        Log.e(TAG, "Not enough memory for the panorama", e); null
                    }
                    // a rough picture first when the real one takes a while, then redrawn while it is partly AWS heights
                    var redraws = 0
                    var first = true
                    while (isActive) {
                        val p = if (!first) renderOnce(false) else coroutineScope {
                            val full = async { renderOnce(false) }
                            if (withTimeoutOrNull(PREVIEW_AFTER_MS.milliseconds) { full.join() } == null) {
                                val rough = renderOnce(true)
                                if (rough != null && !full.isCompleted) { image = rough.bitmap.asImageBitmap(); panorama = rough }
                            }
                            full.await()
                        }
                        first = false
                        if (p != null) {
                            image = p.bitmap.asImageBitmap(); panorama = p
                            if (p.complete || ++redraws > MAX_REDRAWS) break
                        }
                        delay(RETRY_MS.milliseconds)
                    }
                }
                val pano = panorama
                val scale = wPx.toFloat() / renderW
                // the day's anchor: at the calendar's sunrise / sunset of the side the Sun is on, from the vantage point that serves
                // that direction (not the one serving the Sun now, which changes as it moves), worked out once for the picture's vantage
                val anchorInstant = if (sunFacing == SolarEvent.SUNRISE) day?.netz ?: day?.seaRise else day?.shkia ?: day?.seaSet
                var anchorBase by remember { mutableStateOf<Pair<String, Pair<CalendarCheck, ServerHorizon>?>?>(null) }
                val anchorKey = "$date|$sunFacing|$anchorInstant|$eyeExtra|${data?.hashCode()}|${horizonSet?.terrainKey}"
                LaunchedEffect(anchorKey) {
                    val at = anchorInstant ?: return@LaunchedEffect
                    val copy = cal.copy
                    val r = withContext(Dispatchers.Default) {
                        try {
                            val calc = copy.royCalculator ?: return@withContext null
                            val jd = at.toEpochMilli() / 86_400_000.0 + 2440587.5
                            val az = calc.sunTrue(jd, GeoLocation("", lat, lon, 0.0, zone))[1]
                            val v = vantageFor(horizonSet, sunFacing, az) ?: return@withContext null
                            val prof = v.profile(sunFacing) ?: return@withContext null
                            val e = v.height + eyeExtra
                            val geo = GeoLocation("", v.lat, v.lon, max(0.0, e), zone)
                            val c = CalendarCheck(calc.getRefractionFor(date, geo, sunFacing, e, v.ground), calc, geo, null)
                            Pair(c, ServerHorizon(prof))
                        } catch (e: Exception) {
                            Log.e(TAG, "The day's Sun anchor failed", e); null
                        }
                    }
                    anchorBase = Pair(anchorKey, r)
                }
                val base = anchorBase?.takeIf { it.first == anchorKey }?.second
                var anchorHeld by remember(base, vantage) { mutableStateOf<SunAnchor?>(null) }
                LaunchedEffect(base, vantage, pano) {
                    if (anchorHeld == null && base != null && pano != null) anchorHeld = anchorAt(anchorInstant, base.first, base.second, pano)
                }
                val anchor = anchorHeld
                // while a new vantage point's check is traced, the Sun is drawn with the last one rather than with standard air
                var lastCheck by remember(date, sunFacing, eyeExtra, data) { mutableStateOf<Pair<CalendarCheck, ServerHorizon>?>(null) }
                LaunchedEffect(check) { if (check != null) lastCheck = Pair(check, sunServer) }
                val placement = sunNow?.let { placeSun(it, t!!, check, sunServer, pano, anchor) }
                val drawnPlacement = if (check != null) placement else sunNow?.let { s ->
                    lastCheck?.let { (c, h) -> placeSun(s, t!!, c, h, pano, anchor) } ?: placement
                }
                val darken = remember(ground, groundColour) {
                    ColorFilter.colorMatrix(ColorMatrix().apply {
                        setToSaturation(groundColour)
                        timesAssign(ColorMatrix().apply { setToScale(ground, ground, ground, 1f) })
                    })
                }
                val labelPaint = remember {
                    android.graphics.Paint().apply {
                        color = 0xFFFFFFFF.toInt(); textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true
                        setShadowLayer(6f, 0f, 2f, 0x59000000)
                    }
                }

                // the view now, for the gestures (their handlers outlive a composition)
                val live = rememberUpdatedState(Triple(heading, fov, wPx))
                val liveBaseFov = rememberUpdatedState(baseFov)
                val markerSlop = with(LocalDensity.current) { 24.dp.toPx() }
                Canvas(
                    Modifier.fillMaxSize()
                        .pointerInput(Unit) {
                            // a finger down holds the terrain still (it is moved and scaled) until every finger lifts
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                gesturing = true
                                do { val e = awaitPointerEvent(PointerEventPass.Final) } while (e.changes.any { it.pressed })
                                gesturing = false
                            }
                        }
                        .pointerInput(Unit) {
                            // drag: turn (all the way round); pinch: zoom
                            detectTransformGestures { _, pan, zoomBy, _ ->
                                val (h, fv, w) = live.value
                                val f = (w / 2.0) / tan(Math.toRadians(fv / 2))
                                if (pan.x != 0f) {
                                    look = ServerHorizon.norm((look ?: h) - Math.toDegrees(pan.x / f))
                                    follow = false
                                }
                                if (zoomBy != 1f) {
                                    val b = liveBaseFov.value
                                    zoom = (zoom * zoomBy).coerceIn(b / MAX_FOV_DEG, b / MIN_FOV_DEG)
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            // tap: mark that direction (a tap on the mark clears it)
                            detectTapGestures { p ->
                                val (h, fv, w) = live.value
                                val f = (w / 2.0) / tan(Math.toRadians(fv / 2))
                                val m = marker
                                val mx = m?.let { w / 2.0 + f * tan(Math.toRadians(wrapDeg(it - h).coerceIn(-89.0, 89.0))) }
                                marker = if (mx != null && abs(mx - p.x) < markerSlop) null
                                else ServerHorizon.norm(h + Math.toDegrees(atan((p.x - w / 2.0) / f)))
                            }
                        },
                ) {
                    val skyImg = skyImage?.first
                    if (skyImg == null) drawRect(Color(NIGHT_SKY)) else drawImage(
                        skyImg, srcOffset = IntOffset.Zero, srcSize = IntSize(skyImg.width, skyImg.height),
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium,
                    )
                    val fNow = (size.width / 2.0) / tan(Math.toRadians(fov / 2))
                    if (pano != null) {
                    // the picture drawn for the settled view, moved and scaled to the view now (the same once it settles): turned,
                    // zoomed, and raised or lowered (a view raised by d puts everything f * tan(d) lower)
                    // The picture is drawn wider than the view (a margin each side, for following and turning to move into): its
                    // middle is the view's middle. scale: picture pixels to screen pixels at the settled view.
                    val pv = pano.view
                    val f = (pv.width / 2.0) / tan(Math.toRadians(pv.hFovDeg / 2))
                    val zf = (fNow / (f * scale)).toFloat()
                    val ox = (pv.width - renderW) / 2f * scale
                    val shift = (fNow * tan(Math.toRadians(wrapDeg(pv.headingDeg - heading).coerceIn(-80.0, 80.0)))).toFloat()
                    val lift = (fNow * (tan(Math.toRadians(centreAlt)) - tan(Math.toRadians(pv.centreAltDeg)))).toFloat()
                    withTransform({
                        translate(shift, lift)
                        scale(zf, zf, Offset(size.width / 2, size.height * HORIZON_FRACTION))
                        translate(-ox, 0f)
                    }) {
                    // the Sun behind the terrain (drawn first, so the ridge hides what is below it), flattened as the air flattens it
                    if (drawnPlacement != null && drawnPlacement.top > -1.5) pano.project(drawnPlacement.azimuth, drawnPlacement.drawnCentre)?.let { c ->
                        val rx = max(4.0, f * tan(Math.toRadians(SUN_RADIUS_DEG))).toFloat() * scale
                        val ry = rx * (drawnPlacement.drawnHalfHeight / SUN_RADIUS_DEG).coerceIn(0.5, 1.0).toFloat()
                        val centre = Offset(c.x * scale, c.y * scale)
                        drawCircle(Brush.radialGradient(listOf(Color(0x99FFC861), Color(0x00FFC861)), centre, rx * 4), radius = rx * 4, center = centre)
                        drawOval(Color(0xFFFFE6A3), topLeft = Offset(centre.x - rx, centre.y - ry), size = Size(2 * rx, 2 * ry))
                    }
                    image?.let { img ->
                        drawImage(
                            img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height),
                            dstSize = IntSize((pv.width * scale).roundToInt(), size.height.roundToInt()),
                            colorFilter = darken, filterQuality = FilterQuality.Medium,
                        )
                    }
                    // the ridge: the Netz screen's gold line (with its thin dark edge) where the server has the horizon the
                    // calendar computes with; a faint dashed line where it is only the drawn terrain
                    val step = 2.dp.toPx()
                    val gold = Path()
                    val dashed = Path()
                    var inGold = false
                    var inDashed = false
                    var x = 0f
                    while (x <= pv.width * scale) {
                        val top = pano.skylineAt(x / scale)
                        if (top < pano.view.height - 0.5f) {
                            val y = top * scale
                            val covered = server.at(pano.azimuthAt(x / scale)) != null
                            if (covered) {
                                if (inGold) gold.lineTo(x, y) else gold.moveTo(x, y)
                                if (inDashed) dashed.lineTo(x, y)
                            } else {
                                if (inDashed) dashed.lineTo(x, y) else dashed.moveTo(x, y)
                                if (inGold) gold.lineTo(x, y)
                            }
                            inGold = covered
                            inDashed = !covered
                        } else { inGold = false; inDashed = false }
                        x += step
                    }
                    drawPath(dashed, Color(0x99FFFFFF), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
                    drawPath(gold, Color(0xCC7C2D12), style = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(gold, Color(0xFFF5B400), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    // the marked direction: a white pin standing on the ridge (or on the horizon where no terrain was drawn)
                    marker?.let { m ->
                        val ridgeAlt = pano.skylineAltAt(m)
                        pano.project(m, ridgeAlt ?: 0.0)?.let { p ->
                            val c = Offset(p.x * scale, p.y * scale)
                            val px = 1f / zf
                            drawLine(Color.White, c, Offset(c.x, c.y - 40.dp.toPx() * px), 1.5.dp.toPx() * px,
                                pathEffect = if (ridgeAlt == null) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null)
                            drawCircle(Color.Black.copy(alpha = 0.35f), 5.dp.toPx() * px, c)
                            drawCircle(Color.White, 3.5.dp.toPx() * px, c)
                        }
                    }
                    }
                    }
                    // a compass along the bottom, for the view now: ticks finer as the view narrows, every other one labelled
                    labelPaint.textSize = 11.sp.toPx()
                    val tick = COMPASS_TICKS.firstOrNull { fov / it <= 12 } ?: COMPASS_TICKS.last()
                    var k = kotlin.math.floor((heading - fov / 2) / tick).toLong()
                    while (k * tick <= heading + fov / 2) {
                        val a = k * tick
                        val px = (size.width / 2 + fNow * tan(Math.toRadians(wrapDeg(a - heading).coerceIn(-89.0, 89.0)))).toFloat()
                        val major = k % 2 == 0L
                        drawLine(Color(0x99FFFFFF), Offset(px, size.height - (if (major) 16.dp else 10.dp).toPx()), Offset(px, size.height - 4.dp.toPx()), 1.dp.toPx())
                        if (major) {
                            val label = if (tick >= 1) "${ServerHorizon.norm(a.roundToInt().toDouble()).roundToInt()}°" else "%.1f°".format(ServerHorizon.norm(a))
                            drawContext.canvas.nativeCanvas.drawText(label, px, size.height - 20.dp.toPx(), labelPaint)
                        }
                        k++
                    }
                }

                // the label at the bottom: about the Sun while it is in the picture, else about the middle of the picture
                val sunInView = sunNow != null && abs(wrapDeg(sunNow[1] - heading)) < fov / 2
                val covered = pano != null && (if (sunInView) sunServer.at(sunNow!![1]) else server.at(heading)) != null
                // what the marked direction's ridge is: drawn, and (where the server has it) as the calendar traces it
                val markInfo = remember(marker, horizonSet, pano, calAir) {
                    marker?.let { m -> markerInfo(m, horizonSet, pano, if (facingOf(m) == sunFacing) sunVantage else null, calAir) }
                }
                PanoramaOverlays(date, zone, kind, pano != null, covered,
                    showReset = look != null || zoom != 1.0, markInfo = markInfo,
                    onDate = { date = it; time = if (it == LocalDate.now(zone)) Instant.now() else null },
                    onKind = { showPicker = true },
                    onReset = { look = null; zoom = 1.0 },
                    onClearMarker = { marker = null })

                SideEffect { readout = Readout(placement, pano?.complete, horizonSet?.terrainKey) }
            }
        }

        val controls: @Composable (Modifier) -> Unit = { m ->
            Controls(m, day, freshNetz, t, clock, names, ev, follow, readoutsOpen, kind, zone, eyeExtra, vantageKnown = data?.horizon?.points?.isNotEmpty() == true,
                onEvent = { follow = false; look = null; event = it },
                onFollow = { look = null; follow = !follow },
                onTime = { time = it },
                onReadouts = { readoutsOpen = !readoutsOpen },
                onEye = { eyeExtra = it })
        }
        // portrait: the picture over the controls; landscape: side by side
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            if (maxWidth > maxHeight) Row(Modifier.fillMaxSize()) {
                picture(Modifier.weight(0.6f).fillMaxHeight())
                controls(Modifier.weight(0.4f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing))
            } else Column(Modifier.fillMaxSize()) {
                picture(Modifier.fillMaxWidth().weight(0.55f))
                controls(Modifier.fillMaxWidth().weight(0.45f))
            }
        }

        if (showPicker) SunrisePicker(kind, onPick = {
            kind = it
            prefs.edit { putString(PREF_KIND, it.pref) }
            showPicker = false
        }, onDismiss = { showPicker = false })
    }

    /** What the picture says about the Sun at the moment shown, for the readouts. */
    private class Readout(val sun: SunPlacement?, val complete: Boolean?, val terrainKey: String?)
    private var readout by mutableStateOf<Readout?>(null)

    /** The Netz screen's furniture over the picture: round buttons, white text with a soft shadow, the pulsing banner. */
    @Composable
    private fun androidx.compose.foundation.layout.BoxScope.PanoramaOverlays(
        date: LocalDate, zone: ZoneId, kind: NetzActivity.SunriseKind, drawn: Boolean, serverCovers: Boolean,
        showReset: Boolean, markInfo: String?,
        onDate: (LocalDate) -> Unit, onKind: () -> Unit, onReset: () -> Unit, onClearMarker: () -> Unit,
    ) {
        val shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 2f), 8f)
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // the sunrise the Sun is checked against, as on the Netz screen: a round button that opens the picker
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.25f))
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.netz_pick_sunrise), onClick = onKind),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (kind == NetzActivity.SunriseKind.FULL_REVEAL) R.drawable.baseline_wb_sunny_24 else R.drawable.baseline_wb_twilight_24),
                    contentDescription = stringResource(R.string.netz_pick_sunrise), tint = Color.White, modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    MainFragmentManagerActivity.sCurrentLocationName, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, style = TextStyle(shadow = shadow),
                )
                Text(
                    date.format(DateTimeFormatter.ofPattern("d MMMM, yyyy")) + " ▾", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp,
                    style = TextStyle(shadow = shadow),
                    modifier = Modifier.clickable(role = Role.Button) {
                        DatePickerDialog(this@HorizonViewActivity, { _, y, m, d -> onDate(LocalDate.of(y, m + 1, d)) },
                            date.year, date.monthValue - 1, date.dayOfMonth).show()
                    }.padding(vertical = 2.dp),
                )
                if (date != LocalDate.now(zone)) Text(
                    stringResource(R.string.horizon_today), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    style = TextStyle(shadow = shadow), modifier = Modifier.clickable(role = Role.Button) { onDate(LocalDate.now(zone)) }.padding(2.dp),
                )
            }
            Text(
                "✕", color = Color.White.copy(alpha = 0.6f), fontSize = 22.sp,
                modifier = Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.quit)) { finish() }.padding(10.dp),
            )
        }

        if (!drawn) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(36.dp), color = Color.White, strokeWidth = 3.dp)
            Text(stringResource(R.string.horizon_loading), color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp), style = TextStyle(shadow = shadow))
        }

        Text(
            stringResource(if (serverCovers) R.string.horizon_server else R.string.horizon_drawn),
            color = Color.White, fontSize = 12.sp, style = TextStyle(shadow = shadow),
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 34.dp)
                .background(Color.Black.copy(alpha = 0.25f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
        )
        // back to the Sun's direction and the unzoomed view, once dragged or pinched away from them
        if (showReset) Text(
            stringResource(R.string.horizon_reset_view),
            color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, style = TextStyle(shadow = shadow),
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 34.dp)
                .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.25f))
                .clickable(role = Role.Button, onClick = onReset).padding(horizontal = 10.dp, vertical = 4.dp),
        )
        // the marked direction: what its ridge is (tapping the label clears the mark)
        if (markInfo != null) Row(
            Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 84.dp, start = 12.dp, end = 12.dp)
                .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.35f))
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.horizon_marker_clear), onClick = onClearMarker)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(markInfo, color = Color.White, fontSize = 12.sp, style = TextStyle(shadow = shadow, fontFeatureSettings = "tnum"), modifier = Modifier.weight(1f, fill = false))
            Text("  ✕", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        }

        if (updating) {
            // the Netz screen's slowly pulsing green banner
            val pulse by rememberInfiniteTransition(label = "refractionPulse").animateColor(
                colorResource(R.color.refraction_banner), colorResource(R.color.refraction_banner_pulse),
                infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "refractionPulseColor",
            )
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp)
                    .background(pulse, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                Text(stringResource(R.string.refraction_calculating_sunrise), color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp))
            }
        }
    }

    /** The controls, in the app's own Material look (as the zemanim screen under it). */
    @Composable
    private fun Controls(
        modifier: Modifier, day: Moments?, freshNetz: Instant?, t: Instant?, clock: DateTimeFormatter, names: ZmanimNames, ev: SolarEvent, follow: Boolean,
        readoutsOpen: Boolean, kind: NetzActivity.SunriseKind, zone: ZoneId, eyeExtra: Double, vantageKnown: Boolean,
        onEvent: (SolarEvent) -> Unit, onFollow: () -> Unit, onTime: (Instant) -> Unit, onReadouts: () -> Unit, onEye: (Double) -> Unit,
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = modifier) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!follow && ev == SolarEvent.SUNRISE, { onEvent(SolarEvent.SUNRISE) }, { Text(stringResource(R.string.horizon_sunrise)) })
                    FilterChip(!follow && ev == SolarEvent.SUNSET, { onEvent(SolarEvent.SUNSET) }, { Text(stringResource(R.string.horizon_sunset)) })
                    FilterChip(follow, onFollow, { Text(stringResource(R.string.horizon_follow_sun)) })
                }
                // the time, light and large as the date on the zemanim screen
                Text(
                    t?.atZone(zone)?.format(clock) ?: "--:--:--", fontSize = 40.sp, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Light,
                    style = TextStyle(fontFeatureSettings = "tnum"), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
                if (day != null && t != null) {
                    // from the Sun 19.8 degrees below the horizon in the morning to the same in the evening (where it never sinks
                    // that far: alot / tzet, else a sunrise and sunset an hour and a half out)
                    val from = day.rangeFrom ?: day.alot ?: (day.seaRise ?: t).minusSeconds(5400)
                    val to = day.rangeTo ?: day.tzet ?: (day.seaSet ?: t).plusSeconds(5400)
                    val span = max(1L, to.epochSecond - from.epochSecond).toFloat()
                    Slider(
                        value = (t.epochSecond - from.epochSecond).toFloat().coerceIn(0f, span),
                        onValueChange = { onTime(from.plusSeconds(it.roundToInt().toLong())) },
                        valueRange = 0f..span,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for ((label, s) in listOf("−10m" to -600L, "−1m" to -60L, "−10s" to -10L, "+10s" to 10L, "+1m" to 60L, "+10m" to 600L)) {
                            OutlinedButton({ onTime(t.plusSeconds(s)) }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) {
                                Text(label, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((label, at) in listOf(
                            names.alotString to day.alot, names.haNetzString to day.netz, names.chatzotString to day.chatzot,
                            names.plagHaminchaString to day.plag, names.sunsetString to day.shkia, names.tzaitHacochavimString to day.tzet,
                        )) if (at != null) FilterChip(abs(at.epochSecond - t.epochSecond) < 1, { onTime(at) }, { Text(label) })
                    }
                }
                Readouts(day, freshNetz, ev, clock, zone, names, kind, readoutsOpen, onReadouts, eyeExtra, vantageKnown, onEye)
                Text(
                    stringResource(R.string.netz_imagery_credit), fontSize = 9.sp, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            }
        }
    }

    @Composable
    private fun Readouts(
        day: Moments?, freshNetz: Instant?, ev: SolarEvent, clock: DateTimeFormatter, zone: ZoneId, names: ZmanimNames, kind: NetzActivity.SunriseKind,
        open: Boolean, onToggle: () -> Unit, eyeExtra: Double, vantageKnown: Boolean, onEye: (Double) -> Unit,
    ) {
        val r = readout
        val s = r?.sun
        OutlinedCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(stringResource(R.string.horizon_readouts), fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(if (open) "▴" else "▾", fontSize = 18.sp)
            }
            if (!open) return@OutlinedCard
            HorizontalDivider()
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                fun deg(v: Double?, d: Int = 2) = v?.let { "%.${d}f°".format(it) } ?: "—"
                fun time(i: Instant?) = i?.atZone(zone)?.format(clock) ?: "—"
                Line(stringResource(R.string.horizon_air), stringResource(when {
                    s == null || !s.calendarAir && !s.weather -> R.string.horizon_air_standard
                    s.weather -> R.string.horizon_air_weather
                    else -> R.string.horizon_air_default
                }))
                Line(stringResource(R.string.horizon_sun_altitude), "${deg(s?.trueAlt)} / ${deg(s?.centre)}")
                Line(stringResource(R.string.horizon_refraction_azimuth),
                    "${if (s != null) "%.1f′".format((s.centre - s.trueAlt) * 60) else "—"} · ${deg(s?.azimuth, 1)}")
                Line(stringResource(R.string.horizon_ridge), "${deg(s?.ridge)} · ${s?.ridgeKm?.let { "%.1f km".format(it) } ?: stringResource(R.string.horizon_no_server_distance)}")
                // the picture's own ridge toward the Sun: far from the server's (terrain tiles near the eye standing above it, in
                // flat places), the Sun is drawn against the picture's but decided against the server's
                if (s?.drawnRidge != null && s.ridge != null) Line(
                    stringResource(R.string.horizon_drawn_ridge), deg(s.drawnRidge),
                    if (abs(s.drawnRidge - s.ridge) > DRAWN_RIDGE_WARN_DEG) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                // the limb the kind of sunrise is decided by: the top (Any Peak) or the bottom (Full Reveal)
                val limb = if (s == null) null else if (kind == NetzActivity.SunriseKind.FULL_REVEAL) s.bottom else s.top
                val diff = if (limb != null && s?.ridge != null) limb - s.ridge else null
                Line(
                    stringResource(if (kind == NetzActivity.SunriseKind.FULL_REVEAL) R.string.horizon_bottom_vs_ridge else R.string.horizon_top_vs_ridge),
                    marginText(diff), marginColour(diff),
                )
                // the same limb by the calendar's own numbers: its Sun position, radius and thresholds, in true degrees
                val calLimb = s?.calTrue?.let { c -> s.calRadius?.let { r -> if (kind == NetzActivity.SunriseKind.FULL_REVEAL) c - r else c + r } }
                val calDiff = if (calLimb != null && s?.calThreshold != null) calLimb - s.calThreshold else null
                Line(
                    stringResource(R.string.horizon_calendar_test),
                    marginText(calDiff), marginColour(calDiff),
                )
                if (ev == SolarEvent.SUNRISE) {
                    val kindName = stringResource(if (kind == NetzActivity.SunriseKind.FULL_REVEAL) R.string.netz_full_reveal else R.string.netz_any_peak)
                    if (day?.netzVisible == true) Line("${names.haNetzString} ($kindName)", time(day.netz))
                    if (freshNetz != null) Line(stringResource(R.string.horizon_computed_now, "${names.haNetzString} ($kindName)"), time(freshNetz))
                    Line("${names.haNetzString} (${names.mishorString})", time(day?.seaRise))
                } else {
                    Line(names.sunsetString, time(day?.shkia))
                    Line("${names.sunsetString} (${names.mishorString})", time(day?.seaSet))
                }
                Line(stringResource(R.string.horizon_source), when {
                    s?.calendarAir == true -> stringResource(R.string.horizon_server) + (r?.terrainKey?.let { " · $it" } ?: "")
                    else -> stringResource(R.string.horizon_drawn)
                })
                if (r?.complete == false) Line(stringResource(R.string.horizon_tiles), stringResource(R.string.horizon_tiles_partial))
                // the eye raised above the server's vantage point: the picture and the Sun move, the calendar's times don't
                if (vantageKnown) {
                    Text(stringResource(R.string.horizon_eye), fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (m in EYE_STEPS_M) FilterChip(eyeExtra == m, { onEye(m) }, { Text(if (m == 0.0) "+0" else "+%.0f m".format(m)) })
                    }
                    if (eyeExtra != 0.0) Text(
                        stringResource(R.string.horizon_eye_note, "%.0f m".format(eyeExtra)), fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }

    /** A limb's margin over the ridge (degrees): above or below by it, or level with it when it rounds to 0.000. */
    @Composable
    private fun marginText(d: Double?): String = when {
        d == null -> "—"
        abs(d) < 0.0005 -> stringResource(R.string.horizon_level_with)
        else -> stringResource(if (d > 0) R.string.horizon_above_by else R.string.horizon_below_by, "%.3f°".format(abs(d)))
    }

    @Composable
    private fun marginColour(d: Double?): Color = when {
        d == null -> MaterialTheme.colorScheme.onSurface
        d > -0.0005 -> colorResource(R.color.green)
        else -> MaterialTheme.colorScheme.error
    }

    /** A readout row, as a zman on the zemanim screen: the name in bold, the value light. */
    @Composable
    private fun Line(label: String, value: String, valueColour: Color = MaterialTheme.colorScheme.onSurface) {
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.Light, color = valueColour, style = TextStyle(fontFeatureSettings = "tnum"))
        }
    }

    /** The Netz screen's picker: which sunrise the Sun is checked against. */
    @Composable
    private fun SunrisePicker(selected: NetzActivity.SunriseKind, onPick: (NetzActivity.SunriseKind) -> Unit, onDismiss: () -> Unit) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.netz_pick_sunrise)) },
            text = {
                Column {
                    for ((k, label) in listOf(NetzActivity.SunriseKind.ANY_PEAK to R.string.netz_any_peak, NetzActivity.SunriseKind.FULL_REVEAL to R.string.netz_full_reveal)) {
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = k == selected, role = Role.RadioButton) { onPick(k) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = k == selected, onClick = null)
                            Text(stringResource(label), Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
        )
    }

    companion object {
        private const val TAG = "HorizonViewActivity"
        /** The date to open on (epoch day); today when missing. */
        const val EXTRA_DATE = "date"

        @JvmStatic
        fun intent(context: Context, date: LocalDate): Intent =
            Intent(context, HorizonViewActivity::class.java).putExtra(EXTRA_DATE, date.toEpochDay())

        /** This screen's own choice of sunrise (the Netz screen's is left alone). */
        private const val PREF_KIND = "horizonViewSunriseKind"
        /** Where the horizon sits in the picture, from the top. */
        private const val HORIZON_FRACTION = 0.72f
        /** The Sun's centre below the horizon at a sea-level sunrise or sunset, where the haze is taken. */
        private const val SUN_AT_HORIZON_DEPRESSION_DEG = 0.833
        private const val MAX_RENDER_WIDTH = 720
        /** About this many degrees top to bottom: wider than the Netz screen's 14, so the Sun stays in the picture longer. */
        private const val VERTICAL_FOV_DEG = 20.0
        /** The narrowest the unzoomed view gets (a tall picture), and the narrowest pinching goes. */
        private const val MIN_BASE_FOV_DEG = 10.0
        /** The heights the eye can be raised by above the vantage point (metres). */
        private val EYE_STEPS_M = doubleArrayOf(0.0, 2.0, 10.0, 50.0, 100.0)
        private const val MIN_FOV_DEG = 1.0
        /** The compass's tick spacings (degrees), the finest that leaves at most 12 ticks across is used. */
        private val COMPASS_TICKS = doubleArrayOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 15.0, 30.0)
        private const val MAX_FOV_DEG = 90.0
        /** How long the view keeps still before the terrain is drawn for it. */
        private const val SETTLE_MS = 400L
        /** The share of the view the picture may be moved by before it is drawn again at once (else once the view keeps still). */
        private const val RESETTLE_SHARE = 0.18
        /** The picture's margin each side, as a share of the view's width. */
        private const val PICTURE_MARGIN = 0.2
        /** Where a high Sun followed is kept: this share of the picture's height above the horizon's row (0.72 from the top). */
        private const val FOLLOW_SUN_ABOVE = 0.42
        /** How far the nearest server horizon point may be from a direction for the server to count as covering it. */
        private const val MAX_GAP_DEG = 0.5
        /** The widest gap between server points the visible times interpolate across (their maxGapDeg). */
        private const val MAX_INTERPOLATION_GAP_DEG = 10.0
        /** A picture's ridge this far from the server's toward the Sun is shown as a warning. */
        private const val DRAWN_RIDGE_WARN_DEG = 0.1
        /** The Sun is moved by all of the day's anchor up to this far above the ridge, by none of it from the next. */
        private const val SUN_BEND_FULL_TO_DEG = 1.0
        private const val SUN_BEND_FADE_TO_DEG = 4.0
        /** At most this much (as the Netz screen's MAX_SUN_OFFSET_DEG bounds its own). */
        private const val MAX_SUN_BEND_DEG = 3.0
        private const val SKY_COLS = 24
        private const val SKY_EVERY_S = 5L
        /** the slider's ends: the Sun this far below the horizon, morning and evening */
        private const val RANGE_DEPRESSION_DEG = 19.8
        private const val SUN_RADIUS_DEG = 0.2666
        private const val RETRY_MS = 60_000L
        private const val MAX_REDRAWS = 3
        private const val PREVIEW_AFTER_MS = 1500L
        private const val NIGHT_SKY = 0xFF04060C
        /** The refraction coefficient and Earth radius the panorama's terrain is drawn with (PanoramaRenderer). */
        private const val PANORAMA_K = 0.13
        private const val EARTH_RADIUS_M = 6371008.8
    }
}
