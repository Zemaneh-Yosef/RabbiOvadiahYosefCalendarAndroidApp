package com.EJ.ROvadiahYosefCalendar.tile

import android.content.Context
import android.content.SharedPreferences
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicFloat
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInstant
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicString
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.ProgressIndicatorColors
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.circularProgressIndicator
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.types.LayoutString
import androidx.wear.protolayout.types.asLayoutConstraint
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.TileService
import com.EJ.ROvadiahYosefCalendar.classes.JewishDateInfo
import com.EJ.ROvadiahYosefCalendar.classes.LocationResolver
import com.EJ.ROvadiahYosefCalendar.classes.ROZmanimCalendar
import com.EJ.ROvadiahYosefCalendar.classes.Utils
import com.EJ.ROvadiahYosefCalendar.classes.ZmanListEntry
import com.EJ.ROvadiahYosefCalendar.classes.ZmanimFactory
import com.EJ.ROvadiahYosefCalendar.presentation.MainActivity
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.kosherjava.zmanim.util.GeoLocation
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

private const val RESOURCES_VERSION = "2"
/** The ring fills over the time from the last zman to the next one; this long when there was none. */
private val DEFAULT_RING_SPAN: Duration = Duration.ofHours(3)

/**
 * The tile: the next zman (Material 3), its name and time, a countdown to it, and a ring around the edge that fills as it
 * approaches. The countdown and the ring move by themselves; the tile is built again at the zman. A tap anywhere opens the app.
 */
open class MainTileService : TileService() {

    companion object {
        /** New times or settings: both tiles are built again (each tile class is asked on its own). */
        @JvmStatic
        fun requestUpdates(context: Context) {
            val updater = getUpdater(context)
            updater.requestUpdate(MainTileService::class.java)
            updater.requestUpdate(EarthTileService::class.java)
        }
    }

    protected lateinit var sharedPref: SharedPreferences
    private var mROZmanimCalendar = ROZmanimCalendar(GeoLocation(), null)
    private var mJewishDateInfo = JewishDateInfo(false)

    override fun onCreate() {
        super.onCreate()
        sharedPref = getSharedPreferences(MainActivity.SHARED_PREF, MODE_PRIVATE)
    }

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<Tile> {
        val (previous, next) = getPreviousAndNextZman(applicationContext)
        val nextTime = next?.zman
        val layout = materialScope(applicationContext, requestParams.deviceConfiguration) {
            if (next == null || nextTime == null) emptyLayout() else zmanLayout(next, nextTime, previous?.zman)
        }
        val tile = Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setTileTimeline(Timeline.fromLayoutElement(layout))
        if (nextTime != null) {
            // built again at the next zman, or at sunset if sooner (the Hebrew date on top changes then)
            val sunset = todaysSunset()?.takeIf { it.isAfter(Instant.now()) }
            val refresh = if (sunset != null && sunset.isBefore(nextTime)) sunset else nextTime
            tile.setFreshnessIntervalMillis((Duration.between(Instant.now(), refresh).toMillis() + 100).coerceAtLeast(60_000))
        } else {
            tile.setFreshnessIntervalMillis(Duration.ofMinutes(30).toMillis())// no place yet: look again later
        }
        return Futures.immediateFuture(tile.build())
    }

    protected fun openApp(): Clickable = Clickable.Builder()
        .setId("launchApp")
        .setOnClick(
            ActionBuilders.LaunchAction.Builder()
                .setAndroidActivity(ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(applicationContext.packageName)
                    .setClassName("com.EJ.ROvadiahYosefCalendar.presentation.MainActivity").build())
                .build()
        )
        .build()

    protected fun hebrew() = Utils.isLocaleHebrew(applicationContext)

    /** Today's listed sunset, where the Hebrew date changes (null: none today). */
    protected fun todaysSunset(): Instant? {
        val cal = mROZmanimCalendar.copy
        cal.localDate = LocalDate.now(mROZmanimCalendar.geoLocation.zoneId)
        return try { cal.listedSunset } catch (e: Exception) { null }
    }

    /** The day's special day (Chanukah, Rosh Chodesh...), else the Hebrew date; after sunset, the next day's. */
    protected fun title(): String {
        val sunset = todaysSunset()
        val today = LocalDate.now(mROZmanimCalendar.geoLocation.zoneId)
        val date = if (sunset != null && Instant.now().isAfter(sunset)) today.plusDays(1) else today
        mJewishDateInfo.setLocalDate(date)
        val day = try { mJewishDateInfo.getSpecialDay(false) } catch (e: Exception) { "" }
        return day.ifEmpty { mJewishDateInfo.jewishCalendar.toString() }
    }

    /** "in 2 h 5 min" / "in 23 min" until a time, kept up to date by the watch. */
    protected fun dynamicCountdown(time: Instant): DynamicString {
        val untilZman = DynamicInstant.platformTimeWithSecondsPrecision().durationUntil(DynamicInstant.withSecondsPrecision(time))
        val minutesLeft = untilZman.toIntMinutes().plus(1)// "in 1 min" for the last minute, not "in 0 min"
        val hours = untilZman.toIntHours()
        return DynamicString.onCondition(hours.gt(0))
            .use(if (hebrew()) DynamicString.constant("בעוד ").concat(hours.format()).concat(DynamicString.constant(" שע׳ "))
                .concat(untilZman.minutesPart.format()).concat(DynamicString.constant(" דק׳"))
                else DynamicString.constant("in ").concat(hours.format()).concat(DynamicString.constant(" h "))
                .concat(untilZman.minutesPart.format()).concat(DynamicString.constant(" min")))
            .elseUse(if (hebrew()) DynamicString.constant("בעוד ").concat(minutesLeft.format()).concat(DynamicString.constant(" דק׳"))
                else DynamicString.constant("in ").concat(minutesLeft.format()).concat(DynamicString.constant(" min")))
    }

    private fun MaterialScope.zmanLayout(next: ZmanListEntry, nextTime: Instant, previousTime: Instant?): LayoutElementBuilders.LayoutElement {
        val now = Instant.now()
        val span = Duration.between(previousTime ?: now.minus(DEFAULT_RING_SPAN), nextTime).coerceAtLeast(Duration.ofMinutes(1))
        val left = Duration.between(now, nextTime).coerceAtLeast(Duration.ZERO)
        val staticProgress = (1f - left.seconds.toFloat() / span.seconds).coerceIn(0f, 1f)
        // seconds until the zman, kept up to date by the watch
        val untilZman = DynamicInstant.platformTimeWithSecondsPrecision().durationUntil(DynamicInstant.withSecondsPrecision(nextTime))
        val secondsLeft = untilZman.toIntSeconds().asFloat()
        val progress = DynamicFloat.constant(1f).minus(secondsLeft.div(span.seconds.toFloat()))
        val countdown = dynamicCountdown(nextTime)
        val staticCountdown = countdownText(left)
        val content = primaryLayout(
            titleSlot = { text(title().layoutString, maxLines = 1) },
            mainSlot = {
                LayoutElementBuilders.Column.Builder()
                    .setWidth(expand())
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .addContent(text(next.title.layoutString, typography = Typography.TITLE_MEDIUM, maxLines = 2, color = colorScheme.onSurfaceVariant))
                    .addContent(text(Utils.formatZmanTime(applicationContext, next).layoutString, typography = Typography.DISPLAY_SMALL, maxLines = 1,
                        color = colorScheme.primary))
                    .addContent(text(LayoutString(staticCountdown, countdown, "in 00 h 00 min".asLayoutConstraint()),
                        typography = Typography.BODY_MEDIUM, color = colorScheme.secondary))
                    .build()
            },
            bottomSlot = {
                textEdgeButton(onClick = openApp(), modifier = LayoutModifier.contentDescription(if (hebrew()) "פתח" else "Open")) {
                    text((if (hebrew()) "פתח" else "Open").layoutString)
                }
            },
            onClick = openApp(),
        )
        // the ring along the edge, open at the bottom for the button
        val ring = circularProgressIndicator(
            staticProgress = staticProgress,
            dynamicProgress = progress,
            startAngleDegrees = 215f,
            endAngleDegrees = 505f,
            size = expand(),
            // the default track is nearly black: one step lighter, so the ring shows while it is still empty
            colors = ProgressIndicatorColors(colorScheme.primary, colorScheme.surfaceContainerHigh),
        )
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(openApp()).build())
            .addContent(ring)
            .addContent(content)
            .build()
    }

    protected fun countdownText(left: Duration): String {
        val h = left.toHours()
        val m = if (h > 0) left.toMinutes() % 60 else left.toMinutes() + 1
        return if (hebrew()) (if (h > 0) "בעוד $h שע׳ $m דק׳" else "בעוד $m דק׳")
        else (if (h > 0) "in $h h $m min" else "in $m min")
    }

    /** No zmanim yet (the phone hasn't sent a place): ask to open the app. */
    protected fun MaterialScope.emptyLayout(): LayoutElementBuilders.LayoutElement = primaryLayout(
        mainSlot = { text((if (hebrew()) "פתח את האפליקציה בטלפון" else "Open the app on your phone").layoutString, maxLines = 3) },
        bottomSlot = {
            textEdgeButton(onClick = openApp(), modifier = LayoutModifier.contentDescription(if (hebrew()) "פתח" else "Open")) {
                text((if (hebrew()) "פתח" else "Open").layoutString)
            }
        },
        onClick = openApp(),
    )

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        Futures.immediateFuture(
            ResourceBuilders.Resources.Builder()
            .setVersion(RESOURCES_VERSION)
            .build())

    /** The last zman and the next one; neither when no place is known yet. */
    protected fun getPreviousAndNextZman(context: Context?): Array<ZmanListEntry?> {
        if (context != null) {
            sharedPref = context.getSharedPreferences(MainActivity.SHARED_PREF, MODE_PRIVATE)
        }
        if (!LocationResolver.hasPlace(sharedPref)) return arrayOf(null, null)
        mROZmanimCalendar = ROZmanimCalendar(LocationResolver.getLastGeoLocation(sharedPref), sharedPref)
        mROZmanimCalendar.candleLightingOffset =
            sharedPref.getString("CandleLightingOffset", "20")?.toDoubleOrNull() ?: 20.0
        mROZmanimCalendar.ateretTorahSunsetOffset =
            sharedPref.getString("EndOfShabbatOffset", null)?.toDoubleOrNull()
                ?: if (sharedPref.getBoolean("inIsrael", false)) 30.0 else 40.0
        if (sharedPref.getBoolean("inIsrael", false) && sharedPref.getString(
                "EndOfShabbatOffset",
                "40"
            ) == "40"
        ) {
            mROZmanimCalendar.ateretTorahSunsetOffset = 30.0
        }

        var sUserIsOffline = false
        var elevation: Double
        if (mROZmanimCalendar.geoLocation.locationName.contains("Lat:") && mROZmanimCalendar.geoLocation.locationName.contains(
                "Long:"
            )
            && sharedPref.getBoolean("SetElevationToLastKnownLocation", false)
        ) { //only if the user has enabled the setting to set the elevation to the last known location
            sUserIsOffline = true
            elevation =
                sharedPref.getString("elevation" + sharedPref.getString("name", ""), "0")
                    ?.toDouble() ?: 0.0 //lastKnownLocation
        } else { //user is online, get the elevation from the shared preferences for the current location
            elevation =
                sharedPref.getString("elevation${mROZmanimCalendar.geoLocation.locationName}", "0")
                    ?.toDouble()
                    ?: 0.0 //get the last value of the current location or 0 if it doesn't exist
        }
        if (!sUserIsOffline && sharedPref.getBoolean(
                "useGroundAndHorizonElevation",
                true
            ) && !sharedPref.getBoolean("LuachAmudeiHoraah", false)
        ) { //update if the user is online and the elevation setting is enabled
            elevation =
                sharedPref.getString("elevation${mROZmanimCalendar.geoLocation.locationName}", "0")
                    ?.toDouble() ?: 0.0
        }
        if (!sharedPref.getBoolean(
                "useGroundAndHorizonElevation",
                true
            )
        ) { //if the user has disabled the elevation setting, set the elevation to 0
            elevation = 0.0
        }
        mROZmanimCalendar.geoLocation.elevation = elevation.coerceAtLeast(0.0) //GeoLocation.setElevation rejects negative values

        mJewishDateInfo.resetLocale(context)
        mJewishDateInfo.jewishCalendar.inIsrael = sharedPref.getBoolean("inIsrael", false)

        return ZmanimFactory.getPreviousAndNextZman(LocalDate.now(mROZmanimCalendar.geoLocation.zoneId), mROZmanimCalendar, mJewishDateInfo, sharedPref)
    }

}

