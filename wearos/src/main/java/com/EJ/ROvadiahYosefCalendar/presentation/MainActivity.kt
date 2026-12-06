package com.EJ.ROvadiahYosefCalendar.presentation

import android.Manifest
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.PendingIntent
import android.app.PendingIntent.CanceledException
import android.content.ComponentName
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration.UI_MODE_NIGHT_YES
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Switch
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.ToggleChip
import androidx.wear.compose.material.curvedText
import androidx.wear.remote.interactions.RemoteActivityHelper
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.EJ.ROvadiahYosefCalendar.R
import com.EJ.ROvadiahYosefCalendar.classes.EnglishDatePickerDialog
import com.EJ.ROvadiahYosefCalendar.classes.HebrewDatePickerDialog
import com.EJ.ROvadiahYosefCalendar.classes.JewishCalendarWithExtraMethods
import com.EJ.ROvadiahYosefCalendar.classes.JewishDateInfo
import com.EJ.ROvadiahYosefCalendar.classes.LocationResolver
import com.EJ.ROvadiahYosefCalendar.classes.ROZmanimCalendar
import com.EJ.ROvadiahYosefCalendar.classes.SyncedZmanim
import com.EJ.ROvadiahYosefCalendar.classes.DeviceLocation
import com.EJ.ROvadiahYosefCalendar.classes.Utils
import com.EJ.ROvadiahYosefCalendar.classes.ZmanListEntry
import com.EJ.ROvadiahYosefCalendar.classes.ZmanimFactory
import com.EJ.ROvadiahYosefCalendar.classes.ZmanimFactory.addZmanim
import com.EJ.ROvadiahYosefCalendar.classes.ZmanimNotifications
import com.EJ.ROvadiahYosefCalendar.complication.MainComplicationService
import com.EJ.ROvadiahYosefCalendar.complication.NextZmanComplicationService
import com.EJ.ROvadiahYosefCalendar.complication.NextZmanTextComplicationService
import com.EJ.ROvadiahYosefCalendar.presentation.theme.DarkGray
import com.EJ.ROvadiahYosefCalendar.presentation.theme.RabbiOvadiahYosefCalendarTheme
import com.EJ.ROvadiahYosefCalendar.tile.MainTileService
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import com.kosherjava.zmanim.hebrewcalendar.Daf
import com.kosherjava.zmanim.hebrewcalendar.HebrewDateFormatter
import com.kosherjava.zmanim.hebrewcalendar.JewishCalendar
import com.kosherjava.zmanim.hebrewcalendar.TefilaRules
import com.kosherjava.zmanim.hebrewcalendar.YerushalmiYomiCalculator
import com.kosherjava.zmanim.hebrewcalendar.YomiCalculator
import com.kosherjava.zmanim.util.GeoLocation
import com.kosherjava.zmanim.util.ZmanimFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.time.Clock
import kotlin.time.Instant

class MainActivity : ComponentActivity() {

    companion object {
        private const val LOCATION_PERMISSION_REQUEST = 2
        @JvmField
        var SHARED_PREF: String = "MyWatchPrefsFile"

        @JvmField
        var sCurrentLocationName: String = ""

        @JvmField
        var sLatitude: Double = 0.0

        @JvmField
        var sLongitude: Double = 0.0

        @JvmField
        var sElevation: Double = 0.0

        @JvmField
        var sCurrentTimeZoneID: String = TimeZone.getDefault().id

        @JvmField
        var sNextUpcomingZman: Instant? = Clock.System.now()
    }

    private lateinit var sharedPref: SharedPreferences
    private var mCurrentDateShown = LocalDate.now()
    private lateinit var locationResolver: LocationResolver
    private var zmanim: CopyOnWriteArrayList<ZmanListEntry> = CopyOnWriteArrayList()
    private var mROZmanimCalendar = ROZmanimCalendar(GeoLocation(), null)
    private var mJewishDateInfo = JewishDateInfo(false)
    private var mLastTimeUserWasInApp: Date = Date()
    private val mHebrewDateFormatter = HebrewDateFormatter()
    private val mHandler: Handler = Handler(Looper.getMainLooper())
    private var mNextZmanUpdater: Runnable? = null
    private val refreshExecutor = Executors.newSingleThreadExecutor()
    /** Gets the watch's own fix (it can take seconds), apart from the refreshes. */
    private val locationExecutor = Executors.newSingleThreadExecutor()
    private val dafYomiStartDate: LocalDate = LocalDate.of(1923, Month.SEPTEMBER, 11)
    private val dafYomiYerushalmiStartDate: LocalDate = LocalDate.of(1980, Month.FEBRUARY, 2)
    private lateinit var messageListener: MessageClient.OnMessageReceivedListener
    private var sNotificationLauncher: ActivityResultLauncher<Intent>? = null
    private var nextUpcomingZmanIndex = 0
    /**
     * What the screen shows: the list and a number that goes up with each new list. The screen is set once and these are
     * updated; setting it again for every new list (each day swiped to, each zman that passed) rebuilt the whole screen and froze
     * it for a frame or more.
     */
    private val shownZmanim = mutableStateOf<List<ZmanListEntry>>(listOf(ZmanListEntry("")))
    private val shownVersion = mutableIntStateOf(0)
    private var contentSet = false

    /** Shows the current list (call on the main thread). */
    private fun showZmanim() {
        val list = ArrayList<ZmanListEntry>(zmanim)
        if (list.isEmpty()) list.add(ZmanListEntry(""))
        shownZmanim.value = list
        shownVersion.intValue++
        if (!contentSet) {
            contentSet = true
            setContent { WearApp(shownZmanim.value, shownVersion.intValue) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        sNotificationLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { setNotifications() }
        mJewishDateInfo.resetLocale(this)
        mHebrewDateFormatter.isUseGershGershayim = false
        sharedPref = getSharedPreferences(SHARED_PREF, MODE_PRIVATE)
        locationResolver = LocationResolver(this, this)
        messageListener = MessageClient.OnMessageReceivedListener { messageEvent ->
            if (messageEvent.path == "prefs/") {
                val message = String(messageEvent.data, StandardCharsets.UTF_8) // convert bytes to String
                val jsonPreferences = JSONObject(message) // We can just pass that JSON string into the constructor! :)
                if (savePreferencesToLocalDevice(jsonPreferences)) {
                    sharedPref.edit { putBoolean("hasGottenDataFromApp", true) }
                }
            }
            if (messageEvent.path == "zmanim/") { // the phone's weather-dependent times (SyncedZmanim)
                sharedPref.edit { putString(SyncedZmanim.PREF, String(messageEvent.data, StandardCharsets.UTF_8)) }
            }
            if (messageEvent.path == DeviceLocation.PATH_TABLE) { // the phone's times for the watch's own place
                DeviceLocation.saveTable(this, String(messageEvent.data, StandardCharsets.UTF_8))
            }
            if (messageEvent.path == "chaiTable/") {
                val message = String(messageEvent.data, StandardCharsets.UTF_8) // convert bytes to String
                sharedPref.edit {
                    putString(
                        "chaiTable" + Utils.removePostalCode(sharedPref.getString("locationName", "")),
                        message
                    )
                } // The location name should be set already from the previous message
            }
            updateAppContents() // with the new preferences
        }

        // If PreferenceListener received a prefs message while this app was not running
        // it saved the raw JSON to SharedPreferences. Process it now and clear it so
        // it is not replayed on subsequent launches.
        val pendingJson = sharedPref.getString("pendingPrefsJson", null)
        if (!pendingJson.isNullOrEmpty()) {
            try {
                if (savePreferencesToLocalDevice(JSONObject(pendingJson))) {
                    sharedPref.edit { putBoolean("hasGottenDataFromApp", true) }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            sharedPref.edit { remove("pendingPrefsJson") }
        }

        updateAppContents()

        refreshAllComplications()

        // To test JSON object transfer, uncomment:

//        savePreferencesToLocalDevice(JSONTest.getJSONPreferencesObject(sharedPref, sharedPref))
//        sharedPref.edit {
//            putString("chaiTable" + Utils.removePostalCode(sharedPref.getString("locationName", "")), "1766319591:1768825127:1771415244:1773918088:1776507280:1779010685:1781601992:1784108342:1786702047:1766406020:1768911495:1771501579:1774004396:1776593595:1779097028:1781688399:1784194785:1786788502:1766492447:1768997858:1771587905:1774090697:1776679914:1779183371:1781774806:1784281229:1786874961:1766578872:1769084212:1771674221:1774176989:1776766236:1779269725:1781861214:1784367681:1786961423:1766665294:1769170572:1771760536:1774263295:1776852544:1779356079:1781947624:1784454128:1787047885:1766751715:1769256934:1771846856:1774349601:1776938848:1779442436:1782034037:1784540572:1787134347:1766838134:1769343295:1771933174:1774435901:1777025163:1779528794:1782120451:1784627022:1787220811:1766924550:1769429651:1772019486:1774522193:1777111474:1779615159:1782206867:1784713472:1787307278:1767010964:1769516002:1772105797:1774608484:1777197789:1779701521:1782293284:1784799920:1787393732:1767097376:1769602358:1772192099:1774694787:1777284107:1779787883:1782379701:1784886373:1787480184:1764590649:1767183783:1769688711:1772278395:1774781090:1777370431:1779874248:1782466122:1784972830:1787566636:1764677111:1767270191:1769775061:1772364721:1774867391:1777456751:1779960618:1782552545:1785059292:1787653090:1764763568:1767356599:1769861405:1772451046:1774953692:1777543060:1780046986:1782638967:1785145750:1787739540:1764850026:1767443002:1769947746:1772537358:1775039993:1777629367:1780133358:1782725393:1785232198:1787825981:1764936481:1767529402:1770034085:1772623664:1775126287:1777715678:1780219734:1782811821:1785318649:1787912425:1765022936:1767615799:1770120406:1772709970:1775212584:1777801996:1780306111:1782898250:1785405101:1787998879:1765109393:1767702195:1770206734:1772796268:1775298894:1777888315:1780392499:1782984678:1785491567:1788085330:1765195846:1767788592:1770293067:1772882543:1775385202:1777974637:1780478886:1783071111:1785578025:1788171786:1765282297:1767874983:1770379397:1772968842:1775471512:1778060961:1780565269:1783157544:1785664480:1788258245:1765368745:1767961375:1770465728:1773055136:1775557823:1778147289:1780651655:1783243979:1785750927:1788344701:1765455194:1768047763:1770552057:1773141429:1775644139:1778233618:1780738043:1783330408:1785837385:1788431151:1765541644:1768134145:1770638383:1773227732:1775730447:1778319945:1780824433:1783416843:1785923849:1788517605:1765628090:1768220527:1770724703:1773314014:1775816757:1778406294:1780910820:1783503277:1786010310:1788604054:1765714534:1768306909:1770811021:1773400319:1775903064:1778492632:1780997209:1783589713:1786096771:1788690505:1765800976:1768393282:1770897341:1773486610:1775989371:1778578971:1781083603:1783676142:1786183234:1788776959:1765887416:1768479653:1770983658:1773572917:1776075682:1778665301:1781169995:1783762574:1786269701:1788863410:1765973855:1768566032:1771069991:1773659221:1776161997:1778751646:1781256390:1783849011:1786356167:1788949865:1766060292:1768652406:1771156320:1773745507:1776248315:1778837994:1781342787:1783935453:1786442639:1789036329:1766146727:1768738766:1771242623:1773831792:1776334638:1778924342:1781429186:1784021896:1786529113:1789122795:1766233160:1771328933:1776420962:1781515589:1786615585:")
//            putBoolean("hasGottenDataFromApp", true)
//        }
    }

    private fun SharedPreferences.Editor.putIntIfPresent(json: JSONObject, key: String): SharedPreferences.Editor =
        if (json.has(key)) putInt(key, json.getInt(key)) else this // an absent key must not overwrite the watch's own default

    private fun savePreferencesToLocalDevice(jsonPreferences: JSONObject): Boolean {
        val editor = sharedPref.edit()

        try {
            // the phone's one elevation switch (ground elevation and terrain horizon), as in use there; the old key is not used
            editor.remove("useElevation")
                .putBoolean("useGroundAndHorizonElevation", jsonPreferences.optBoolean("useGroundAndHorizonElevation", true))
                .putBoolean("ShowSeconds", jsonPreferences.optBoolean("ShowSeconds", false))
                .putBoolean("inIsrael", jsonPreferences.optBoolean("inIsrael", false))
                .putBoolean("ShowElevation", jsonPreferences.optBoolean("ShowElevation", false))
                .putBoolean("ShowElevatedSunrise", jsonPreferences.optBoolean("ShowElevatedSunrise", false))
                .putString("tekufaOpinions", jsonPreferences.optString("tekufaOpinions", "1"))
                .putBoolean("RoundUpRT", jsonPreferences.optBoolean("RoundUpRT", false))
                .putBoolean("showShabbatMevarchim", jsonPreferences.optBoolean("showShabbatMevarchim", false))
                .putBoolean("ShowShmitaYear", jsonPreferences.optBoolean("ShowShmitaYear", false))
                .putBoolean("ShowLeapYear", jsonPreferences.optBoolean("ShowLeapYear", false))
                .putBoolean("ShowDST", jsonPreferences.optBoolean("ShowDST", false))
                .putBoolean("LuachAmudeiHoraah", jsonPreferences.optBoolean("LuachAmudeiHoraah", false))
                .putBoolean("isZmanimInHebrew", jsonPreferences.optBoolean("isZmanimInHebrew", false))
                .putBoolean("isZmanimEnglishTranslated", jsonPreferences.optBoolean("isZmanimEnglishTranslated", false))
                .putBoolean("isZmanimAmericanized", jsonPreferences.optBoolean("isZmanimAmericanized", false))
                .putBoolean("ShowMishorAlways", jsonPreferences.optBoolean("ShowMishorAlways", false))
                .putString("plagOpinion", jsonPreferences.optString("plagOpinion", "1"))
                .putString("CandleLightingOffset", jsonPreferences.optString("CandleLightingOffset", "20"))
                .putBoolean("ShowWhenShabbatChagEnds", jsonPreferences.optBoolean("ShowWhenShabbatChagEnds", false))
                .putString("EndOfShabbatOffset", jsonPreferences.optString("EndOfShabbatOffset", "40"))
                .putString("EndOfShabbatOpinion", jsonPreferences.optString("EndOfShabbatOpinion", "1"))
                .putBoolean("overrideAHEndShabbatTime", jsonPreferences.optBoolean("overrideAHEndShabbatTime", false))
                .putBoolean("overrideRTZman", jsonPreferences.optBoolean("overrideRTZman", false))
                .putBoolean("alwaysShowTzeitLChumra", jsonPreferences.optBoolean("alwaysShowTzeitLChumra", false))
                .putBoolean("AlwaysShowRT", jsonPreferences.optBoolean("AlwaysShowRT", false))
                .putBoolean("useZipcode", jsonPreferences.optBoolean("useZipcode", false))
                .putString("Zipcode", jsonPreferences.optString("Zipcode", ""))
                .putString("oldZipcode", jsonPreferences.optString("oldZipcode", "None"))
                .putString("oldLocationName", jsonPreferences.optString("oldLocationName", ""))
                .putLong("oldLat", jsonPreferences.optLong("oldLat", 0))
                .putLong("oldLong", jsonPreferences.optLong("oldLong", 0))
                .putString("locationName", jsonPreferences.optString("locationName", ""))
                .putString(
                    "elevation" + jsonPreferences.optString("locationName", ""),
                    jsonPreferences.optString("elevation" + jsonPreferences.optString("locationName", ""), "0")
                )//use the locationName in JSON since we do not know if the location name is the same in the watch
                .putBoolean("SetElevationToLastKnownLocation", jsonPreferences.optBoolean("SetElevationToLastKnownLocation", false))

                .putString("currentLN", jsonPreferences.optString("currentLN", ""))
                .putString("currentLat", jsonPreferences.optString("currentLat", "0"))
                .putString("currentLong", jsonPreferences.optString("currentLong", "0"))
                .putString("currentTimezone", jsonPreferences.optString("currentTimezone", TimeZone.getDefault().id))

                .putBoolean("useAdvanced", jsonPreferences.optBoolean("useAdvanced", false))
                .putString("advancedLN", jsonPreferences.optString("advancedLN", ""))
                .putString("advancedLat", jsonPreferences.optString("advancedLat", "0"))
                .putString("advancedLong", jsonPreferences.optString("advancedLong", "0"))
                .putString("advancedTimezone", jsonPreferences.optString("advancedTimezone", TimeZone.getDefault().id))

                .putBoolean("useLocation1", jsonPreferences.optBoolean("useLocation1", false))
                .putString("location1", jsonPreferences.optString("location1", ""))
                .putLong("location1Lat", jsonPreferences.optLong("location1Lat", 0))
                .putLong("location1Long", jsonPreferences.optLong("location1Long", 0))
                .putString("location1Timezone", jsonPreferences.optString("location1Timezone", ""))

                .putBoolean("useLocation2", jsonPreferences.optBoolean("useLocation2", false))
                .putString("location2", jsonPreferences.optString("location2", ""))
                .putLong("location2Lat", jsonPreferences.optLong("location2Lat", 0))
                .putLong("location2Long", jsonPreferences.optLong("location2Long", 0))
                .putString("location2Timezone", jsonPreferences.optString("location2Timezone", ""))

                .putBoolean("useLocation3", jsonPreferences.optBoolean("useLocation3", false))
                .putString("location3", jsonPreferences.optString("location3", ""))
                .putLong("location3Lat", jsonPreferences.optLong("location3Lat", 0))
                .putLong("location3Long", jsonPreferences.optLong("location3Long", 0))
                .putString("location3Timezone", jsonPreferences.optString("location3Timezone", ""))

                .putBoolean("useLocation4", jsonPreferences.optBoolean("useLocation4", false))
                .putString("location4", jsonPreferences.optString("location4", ""))
                .putLong("location4Lat", jsonPreferences.optLong("location4Lat", 0))
                .putLong("location4Long", jsonPreferences.optLong("location4Long", 0))
                .putString("location4Timezone", jsonPreferences.optString("location4Timezone", ""))

                .putBoolean("useLocation5", jsonPreferences.optBoolean("useLocation5", false))
                .putString("location5", jsonPreferences.optString("location5", ""))
                .putLong("location5Lat", jsonPreferences.optLong("location5Lat", 0))
                .putLong("location5Long", jsonPreferences.optLong("location5Long", 0))
                .putString("location5Timezone", jsonPreferences.optString("location5Timezone", ""))

                .putBoolean("zmanim_notifications", jsonPreferences.optBoolean("zmanim_notifications", false))
                .putIntIfPresent(jsonPreferences, "NightChatzot")
                .putIntIfPresent(jsonPreferences, "RT")
                .putIntIfPresent(jsonPreferences, "ShabbatEnd")
                .putIntIfPresent(jsonPreferences, "FastEnd")
                .putIntIfPresent(jsonPreferences, "TzeitHacochavimLChumra")
                .putIntIfPresent(jsonPreferences, "TzeitHacochavim")
                .putIntIfPresent(jsonPreferences, "Shkia")
                .putIntIfPresent(jsonPreferences, "CandleLighting")
                .putIntIfPresent(jsonPreferences, "PlagHaMinchaYY")
                .putIntIfPresent(jsonPreferences, "PlagHaMinchaHB")
                .putIntIfPresent(jsonPreferences, "MinchaKetana")
                .putIntIfPresent(jsonPreferences, "MinchaGedola")
                .putIntIfPresent(jsonPreferences, "Chatzot")
                .putIntIfPresent(jsonPreferences, "SofZmanBiurChametz")
                .putIntIfPresent(jsonPreferences, "SofZmanTefila")
                .putIntIfPresent(jsonPreferences, "SofZmanAchilatChametz")
                .putIntIfPresent(jsonPreferences, "SofZmanShmaGRA")
                .putIntIfPresent(jsonPreferences, "SofZmanShmaMGA")
                .putIntIfPresent(jsonPreferences, "HaNetz")
                .putIntIfPresent(jsonPreferences, "TalitTefilin")
                .putIntIfPresent(jsonPreferences, "Alot")
                .putBoolean("zmanim_notifications_on_shabbat", jsonPreferences.optBoolean("zmanim_notifications_on_shabbat", false))
                .putIntIfPresent(jsonPreferences, "autoDismissNotifications")
                .apply()

            if (sharedPref.getBoolean("ShowWhenShabbatChagEnds", false)) {
                editor.putBoolean("Show Regular Minutes", jsonPreferences.optBoolean("Show Regular Minutes", false))
                    .putBoolean("Show Rabbeinu Tam", jsonPreferences.optBoolean("Show Rabbeinu Tam", false)).apply()
            }
            return true
        } catch (e:JSONException) {
            e.printStackTrace()
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    AlertDialog.Builder(this)
                        .setTitle(R.string.error)
                        .setMessage(getString(R.string.json_error))
                        .setCancelable(false)
                        .setNeutralButton(getString(R.string.ok)) { dialog, _ ->
                            dialog.dismiss()
                        }
                        .show()
                }
            }
            return false
        }
    }

    private fun refreshAllComplications() {
        listOf(
            NextZmanComplicationService::class.java,
            NextZmanTextComplicationService::class.java,
            MainComplicationService::class.java
        ).forEach { serviceClass ->
            ComplicationDataSourceUpdateRequester
                .create(
                    this,
                    ComponentName(this, serviceClass)
                )
                .requestUpdateAll()
        }
    }

    private fun showHebrewDatePickerDialog() {
        val hebrewDatePickerDialog = HebrewDatePickerDialog(
            this, this,
            { _, selectedYear, selectedMonth, selectedDay ->
                mCurrentDateShown = LocalDate.of(selectedYear, selectedMonth, selectedDay)
            },
            mJewishDateInfo.jewishCalendar,
            {
                syncCalendars()
                updateAppContents() },
            { showDatePickerDialog() },
            {  }//Do nothing the dismiss function will be called internally
        )
        hebrewDatePickerDialog.show()
    }

    /**
     * Shows a custom date picker dialog. The original DatePickerDialog stopped working in Android 36
     */
    private fun showDatePickerDialog() {
        val englishDatePickerDialog = EnglishDatePickerDialog(
            this, this,
            { _, selectedYear, selectedMonth, selectedDay ->
                mCurrentDateShown = LocalDate.of(selectedYear, selectedMonth, selectedDay)
            },
            GregorianCalendar(mCurrentDateShown.year, mCurrentDateShown.monthValue - 1, mCurrentDateShown.dayOfMonth),
            {
                syncCalendars()
                updateAppContents() },
            { showHebrewDatePickerDialog() },
            {  }//Do nothing the dismiss function will be called internally
        )
        englishDatePickerDialog.show()
    }

    override fun onStart() {
        super.onStart()
        Wearable.getMessageClient(this).addListener(messageListener)
        refreshDeviceLocation()
    }

    /**
     * In current location mode, gets the watch's own place (DeviceLocation): when the watch is a few km from the phone, its
     * place is shown and the phone is asked for the times there. Redraws when the place shown changed.
     */
    private fun refreshDeviceLocation() {
        if (!DeviceLocation.currentLocationMode(sharedPref) || !DeviceLocation.hasPermission(this) || locationExecutor.isShutdown) return
        locationExecutor.execute {
            if (DeviceLocation.refresh(this) && !refreshExecutor.isShutdown) updateAppContents()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == LOCATION_PERMISSION_REQUEST) {
            refreshDeviceLocation()
            setNotifications() // it waited for this answer: one permission prompt at a time
        }
    }

    override fun onStop() {
        Wearable.getMessageClient(this).removeListener(messageListener)
        super.onStop()
    }

    override fun onDestroy() {
        mHandler.removeCallbacksAndMessages(null)
        refreshExecutor.shutdown()
        locationExecutor.shutdown()
        super.onDestroy()
    }

    override fun onResume() {
        TileService.getUpdater(applicationContext).requestUpdate(MainTileService::class.java)
        if (System.currentTimeMillis() - mLastTimeUserWasInApp.time > 120_000) {
            mCurrentDateShown = LocalDate.now()
            sharedPref = getSharedPreferences(SHARED_PREF, MODE_PRIVATE) //sharedPref could be null if the app was not used for a while
            syncCalendars()
            updateAppContents()
            mLastTimeUserWasInApp = Date()
        }
        return super.onResume()
    }

    private fun updateAppContents() {
        // One refresh at a time, so a second call cannot publish a half built list.
        refreshExecutor.execute {
            locationResolver.acquireLatitudeAndLongitude()
            resolveElevation()
            initZmanimCalendar()
            mJewishDateInfo.jewishCalendar.inIsrael = sharedPref.getBoolean("inIsrael", false) // the phone syncs this flag, apply it before anything reads the calendar
            if (!(sCurrentLocationName.contains("Lat:") && sCurrentLocationName.contains("Long:"))) {
                sharedPref.edit { putString("name", sCurrentLocationName) }
            }
            updateZmanimList()
            setNextUpcomingZman()
            createBackgroundThreadForNextUpcomingZman()
            // Both UI operations MUST run on the main thread.
            // setNotifications() can show an AlertDialog which requires the UI thread.
            runOnUiThread {
                showZmanim()
                setNotifications()
            }
        }
    }

    private fun setNotifications() {
        // asked once, in current location mode only: the watch then uses its own place when it is a few km from the phone
        if (DeviceLocation.currentLocationMode(sharedPref) && !DeviceLocation.hasPermission(this)
            && !sharedPref.getBoolean("hasAskedForLocation", false)) {
            sharedPref.edit { putBoolean("hasAskedForLocation", true) }
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                LOCATION_PERMISSION_REQUEST)
            return // called again with the answer (onRequestPermissionsResult)
        }
        if (sharedPref.getBoolean("zmanim_notifications", false)) { //if the user wants notifications
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { // ask for permission to send notifications for newer versions of android ughhhh...
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    if (!sharedPref.getBoolean("hasAskedForNotificationPermissions", false)) {
                        ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                        sharedPref.edit { putBoolean("hasAskedForNotificationPermissions", true) }
                    }
                }
            }
            // Asked once, like the notification permission: without it the notifications are still set, only less exactly
            // (Utils.setExactAndAllowWhileIdle). Asking every time trapped the user in a loop when the switch didn't take.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !(getSystemService(ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
                && !sharedPref.getBoolean("hasAskedForExactAlarms", false)) { // more annoying android permission garbage
                sharedPref.edit { putBoolean("hasAskedForExactAlarms", true) }
                val builder = AlertDialog.Builder(this)
                builder.setTitle(R.string.zmanim_notifications_will_not_work)
                builder.setMessage(R.string.if_you_would_like_to_receive_zmanim_notifications)
                builder.setCancelable(false)
                builder.setPositiveButton(getString(R.string.yes)) { _: DialogInterface?, _: Int ->
                    // no history: left with a swipe instead of back, the settings page stayed on top of the app and came back on every launch
                    sNotificationLauncher?.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:$packageName".toUri())
                        .addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY))
                }
                builder.setNegativeButton(getString(R.string.no)) { dialog: DialogInterface, _: Int -> dialog.dismiss() }
                if (!isFinishing && !isDestroyed) {
                    builder.show()
                }
            }
        }
        setAllNotifications()
    }

    private fun setAllNotifications() {
        val zmanIntent = Intent(applicationContext, ZmanimNotifications::class.java)
        val zmanimPendingIntent = PendingIntent.getBroadcast(
            applicationContext,
            0,
            zmanIntent,
            PendingIntent.FLAG_IMMUTABLE
        )
        try {
            zmanimPendingIntent.send()
        } catch (e: CanceledException) {
            e.printStackTrace()
        }
    }

    private fun initZmanimCalendar() {
        mROZmanimCalendar = ROZmanimCalendar(
            GeoLocation(
                sCurrentLocationName,
                sLatitude,
                sLongitude,
                sElevation,
                ZoneId.of(sCurrentTimeZoneID)),
            sharedPref
        )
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
        mROZmanimCalendar.localDate = mCurrentDateShown
    }

    private fun resolveElevation() {
        var sUserIsOffline = false
        if (sCurrentLocationName.contains("Lat:") && sCurrentLocationName.contains("Long:")
            && sharedPref.getBoolean("SetElevationToLastKnownLocation", false)
        ) { //only if the user has enabled the setting to set the elevation to the last known location
            sUserIsOffline = true
            sElevation =
                sharedPref.getString("elevation" + sharedPref.getString("name", ""), "0")?.toDouble() ?: 0.0 //lastKnownLocation
        } else { //user is online, get the elevation from the shared preferences for the current location
            sElevation =
                sharedPref.getString("elevation$sCurrentLocationName", "0")?.toDouble() ?: 0.0 //get the last value of the current location or 0 if it doesn't exist
        }
        if (!sUserIsOffline && sharedPref.getBoolean("useGroundAndHorizonElevation", true) && !sharedPref.getBoolean("LuachAmudeiHoraah", false)) { //update if the user is online and the elevation setting is enabled
            sElevation = sharedPref.getString("elevation$sCurrentLocationName", "0")?.toDouble() ?: 0.0
        }
        if (!sharedPref.getBoolean("useGroundAndHorizonElevation", true)) { //if the user has disabled the elevation setting, set the elevation to 0
            sElevation = 0.0
        }
        sElevation = sElevation.coerceAtLeast(0.0) //GeoLocation.setElevation rejects negative values
    }

    private fun updateZmanimList() {
        zmanim = CopyOnWriteArrayList()

        zmanim.add(ZmanListEntry(mROZmanimCalendar.geoLocation.locationName))

        val sb = StringBuilder()

        sb.append(mROZmanimCalendar.localDate.dayOfMonth)
        sb.append(" ")
        sb.append(
            mROZmanimCalendar.localDate.month.getDisplayName(
                TextStyle.SHORT,
                Locale.getDefault()
            )
        )
        sb.append(", ")
        sb.append(mROZmanimCalendar.localDate.year)

        if (mROZmanimCalendar.localDate.equals(LocalDate.now())) {
            sb.append("\n   ▼   \n") //add a down arrow to indicate that this is the current day
        } else {
            sb.append("\n")
        }

        sb.append(mJewishDateInfo.jewishCalendar.toString())

        zmanim.add(ZmanListEntry(sb.toString()))

        zmanim.add(ZmanListEntry(mJewishDateInfo.thisWeeksParsha))
        
        val haftorah = mJewishDateInfo.thisWeeksHaftarah.toString()
        if (haftorah.isNotEmpty()) {
            zmanim.add(ZmanListEntry(haftorah))
        }

        if (sharedPref.getBoolean("showShabbatMevarchim", false)) {
            if (mJewishDateInfo.jewishCalendar.isShabbosMevorchim) {
                zmanim.add(ZmanListEntry("שבת מברכים"))
            }
        }

        if (Utils.isLocaleHebrew(baseContext)) {
            zmanim.add(
                ZmanListEntry(
                    mROZmanimCalendar.localDate.dayOfWeek
                        .getDisplayName(TextStyle.FULL, Locale.getDefault())
                )
            )
        } else {
            zmanim.add(
                ZmanListEntry(
                    (mROZmanimCalendar.localDate.dayOfWeek
                        .getDisplayName(TextStyle.FULL, Locale.getDefault())
                        ?.plus(" / ") ?: "") +
                            mROZmanimCalendar.localDate.dayOfWeek
                                .getDisplayName(TextStyle.FULL, Locale.Builder().setLanguage("he").setRegion("IL").build()
                            )
                )
            )
        }

        val day: String = mJewishDateInfo.getSpecialDay(false)
        if (day.isNotEmpty()) {
            zmanim.add(ZmanListEntry(day))
        }
        if (mJewishDateInfo.isEruvTavshilimMadeToday) {
            zmanim.add(ZmanListEntry(getString(R.string.eruv_tavshilin)))
        }
        val dayOfOmer = mJewishDateInfo.addDayOfOmer("")
        if (dayOfOmer.isNotEmpty()) {
            zmanim.add(ZmanListEntry(dayOfOmer))
        }

        if (mJewishDateInfo.jewishCalendar.isRoshHashana && mJewishDateInfo.isShmitaYear) {
            zmanim.add(ZmanListEntry(getString(R.string.this_year_is_a_shmita_year)))
        }

        if (mJewishDateInfo.is3Weeks) {
            if (mJewishDateInfo.is9Days) {
                if (mJewishDateInfo.isShevuahShechalBo) {
                    zmanim.add(ZmanListEntry(getString(R.string.shevuah_shechal_bo)))
                } else {
                    zmanim.add(ZmanListEntry(getString(R.string.nine_days)))
                }
            } else {
                zmanim.add(ZmanListEntry(getString(R.string.three_weeks)))
            }
        }

        val isOKToListenToMusic: String = mJewishDateInfo.isOKToListenToMusic()
        if (isOKToListenToMusic.isNotEmpty()) {
            zmanim.add(ZmanListEntry(isOKToListenToMusic))
        }

        val hallel: String = mJewishDateInfo.hallelOrChatziHallel
        if (hallel.isNotEmpty()) {
            zmanim.add(ZmanListEntry(hallel))
        }

        val ulChaparatPesha: String = mJewishDateInfo.isUlChaparatPeshaSaid
        if (ulChaparatPesha.isNotEmpty()) {
            zmanim.add(ZmanListEntry(ulChaparatPesha))
        }

        zmanim.add(ZmanListEntry(mJewishDateInfo.isTachanunSaid))

        if (mJewishDateInfo.isPurimMeshulash) {
            zmanim.add(ZmanListEntry(getString(R.string.no_tachanun_in_yerushalayim_or_a_safek_mukaf_choma)))
        }

        val birchatLevana: String = mJewishDateInfo.getBirchatLevana(mROZmanimCalendar.geoLocation.zoneId)
        if (birchatLevana.isNotEmpty()) {
            zmanim.add(ZmanListEntry(birchatLevana))
        }

        if (mJewishDateInfo.jewishCalendar.isBirkasHachamah) {
            zmanim.add(ZmanListEntry(getString(R.string.birchat_hachamah_is_said_today)))
        }

        if (mJewishDateInfo.tomorrow().jewishCalendar.dayOfWeek == Calendar.SATURDAY
            && mJewishDateInfo.tomorrow().jewishCalendar.getYomTovIndex() == JewishCalendar.EREV_PESACH) {
            zmanim.add(ZmanListEntry(getString(R.string.burn_your_ametz_today)))
        }

        val tekufaOpinions: String? = sharedPref.getString("tekufaOpinions", "1")
        when (tekufaOpinions) {
            "1" -> addTekufaTime(
                zmanim,
                sharedPref.getBoolean("LuachAmudeiHoraah", false)
            )
            "2" -> addTekufaTime(zmanim, false)
            "3" -> addTekufaTime(zmanim, true)
            else -> {
                addTekufaTime(zmanim, true)
                addTekufaTime(zmanim, false)
            }
        }
        addTekufaLength(
            zmanim,
            tekufaOpinions!!,
            sharedPref.getBoolean("LuachAmudeiHoraah", false)
        )

        addZmanim(zmanim, false, sharedPref, mROZmanimCalendar, mJewishDateInfo, true)

        if (!mCurrentDateShown.isBefore(dafYomiStartDate)) {
            zmanim.add(
                ZmanListEntry(
                    getString(R.string.daf_yomi) + " " + YomiCalculator.getDafYomiBavli(
                        mJewishDateInfo.jewishCalendar
                    ).masechta
                            + " " +
                            mHebrewDateFormatter.formatHebrewNumber(
                                YomiCalculator.getDafYomiBavli(
                                    mJewishDateInfo.jewishCalendar
                                ).daf
                            )
                )
            )
        }
        if (!mCurrentDateShown.isBefore(dafYomiYerushalmiStartDate)) {
            val dafYomiYerushalmi: Daf? =
                YerushalmiYomiCalculator.getDafYomiYerushalmi(mJewishDateInfo.jewishCalendar)
            if (dafYomiYerushalmi != null) {
                val masechta: String = dafYomiYerushalmi.yerushalmiMasechta
                val daf: String = mHebrewDateFormatter.formatHebrewNumber(dafYomiYerushalmi.daf)
                zmanim.add(ZmanListEntry(getString(R.string.yerushalmi_yomi) + " " + masechta + " " + daf))
            } else {
                zmanim.add(ZmanListEntry(getString(R.string.no_daf_yomi_yerushalmi)))
            }
        }

        zmanim.add(ZmanListEntry(getSeasonalPrayerChanges()))

        if (!sharedPref.getBoolean("LuachAmudeiHoraah", false)) {
            zmanim.add(
                ZmanListEntry(
                    getString(R.string.shaah_zmanit_gr_a) + " " + formatDuration(
                        mROZmanimCalendar.shaahZmanisGRA
                    )
                )
            )
            zmanim.add(
                ZmanListEntry(
                    getString(R.string.mg_a) + " (" + getString(R.string.ohr_hachaim) + ") " + formatDuration(
                       mROZmanimCalendar.shaahZmanis72MinutesZmanis
                    )
                )
            )
        } else {
            val shaahZmanitMGA: Duration = mROZmanimCalendar.getTemporalHour(
                mROZmanimCalendar.alotHashachar,
                mROZmanimCalendar.tzais72Zmanis
            )
            zmanim.add(
                ZmanListEntry(
                    getString(R.string.shaah_zmanit_gr_a) + " " + formatDuration(
                       mROZmanimCalendar.shaahZmanisGRA
                    )
                )
            )
            zmanim.add(
                ZmanListEntry(
                    getString(R.string.mg_a) + " (" + getString(R.string.amudei_horaah) + ") " + formatDuration(
                        shaahZmanitMGA
                    )
                )
            )
        }

        if (sharedPref.getBoolean("ShowLeapYear", false)) {
            zmanim.add(ZmanListEntry(mJewishDateInfo.isJewishLeapYear()))
        }

        if (sharedPref.getBoolean("ShowDST", false)) {
            zmanim.add(ZmanListEntry(getDSTStatus()))
        }

        if (sharedPref.getBoolean("ShowShmitaYear", false)) {
            when (mJewishDateInfo.yearOfShmitaCycle) {
                1 -> zmanim.add(ZmanListEntry(getString(R.string.first_year_of_shmita)))
                2 -> zmanim.add(ZmanListEntry(getString(R.string.second_year_of_shmita)))
                3 -> zmanim.add(ZmanListEntry(getString(R.string.third_year_of_shmita)))
                4 -> zmanim.add(ZmanListEntry(getString(R.string.fourth_year_of_shmita)))
                5 -> zmanim.add(ZmanListEntry(getString(R.string.fifth_year_of_shmita)))
                6 -> zmanim.add(ZmanListEntry(getString(R.string.sixth_year_of_shmita)))
                else -> zmanim.add(ZmanListEntry(getString(R.string.this_year_is_a_shmita_year)))
            }
        }

        if (sharedPref.getBoolean("ShowElevation", false)) {
            zmanim.add(
                ZmanListEntry(
                    getString(R.string.elevation) + " " + mROZmanimCalendar.geoLocation.elevation + " " + getString(
                        R.string.meters
                    )
                )
            )
        }
        // each row's text is made here, on the refresh thread: made while the list was drawn, it slowed each new list's first frame
        val hebrew = sharedPref.getBoolean("isZmanimInHebrew", false)
        for (entry in zmanim) {
            if (entry.isZman) {
                val zmanTime = Utils.formatZmanTime(this, entry)
                entry.displayText = if (hebrew) zmanTime + " :" + entry.title else entry.title + ": " + zmanTime
            }
        }
    }

    private fun getSeasonalPrayerChanges(): String {
        val rules = TefilaRules()
        if (rules.isMashivHaruachEndDate(mJewishDateInfo.jewishCalendar)) {
            return "במוסף מוריד הטל / ברכנו"
        }
        if (rules.isMashivHaruachStartDate(mJewishDateInfo.jewishCalendar)) {
            return "במוסף משיב הרוח / ברכנו"
        }
        if (rules.isVeseinTalUmatarStartDate(
                mJewishDateInfo.tomorrow().jewishCalendar
            )
        ) {
            return "בערבית משיב הרוח / ברך עלינו"
        }
        return (mJewishDateInfo.isMashivHaruchOrMoridHatalSaid
                + " / " +
                mJewishDateInfo.isBarcheinuOrBarechAleinuSaid)
    }

    private fun getDSTStatus(): String {
        val zoneId: ZoneId = mROZmanimCalendar.geoLocation.zoneId
        val currentDate: LocalDate = mROZmanimCalendar.localDate

        // atStartOfDay() safely handles edge cases where 00:00 is skipped due to a DST gap
        val startOfDay = currentDate.atStartOfDay(zoneId)
        val endOfDay = startOfDay.plusDays(1)

        val isDSTAtStartOfDay = zoneId.rules.isDaylightSavings(startOfDay.toInstant())

        var dstStatus: String = if (isDSTAtStartOfDay)
            getString(R.string.daylight_savings_time_is_on)
        else
            getString(R.string.daylight_savings_time_is_off)

        // Find the next transition starting from just before the start of the day
        val transition = zoneId.rules.nextTransition(startOfDay.toInstant().minusNanos(1))

        // If a transition exists and occurs before the next day begins, it happens today
        if (transition != null && transition.instant.isBefore(endOfDay.toInstant())) {
            val transitionTime = DateTimeFormatter
                .ofPattern(
                    Utils.dateFormatPattern(
                        applicationContext,
                        sharedPref.getBoolean(
                            "ShowSeconds",
                            false
                        )
                    )
                )
                .withZone(zoneId)
                .format(transition.instant)

            val transitionText =
                if (Utils.isLocaleHebrew(applicationContext)) " ב " else " at "

            // Update the base string to reflect the transition
            dstStatus = ((if (isDSTAtStartOfDay)
                getString(R.string.daylight_savings_time_is_off)
            else
                getString(R.string.daylight_savings_time_is_on))
                    + transitionText + transitionTime)
        }

        return dstStatus
    }

    /**
     * True if the tekufa (checked via the given accessor) falls on the same calendar day as
     * zmanimCalendarCopy's current date. Tekufa can land a day earlier than expected, so callers
     * should have already advanced the copy by one day before checking, per the existing pattern.
     */
    private fun isTekufaToday(
        zmanimCalendarCopy: ROZmanimCalendar,
        tekufaDate: java.time.Instant?
    ): Boolean {
        if (tekufaDate == null) return false
        val localDate: LocalDate = zmanimCalendarCopy.localDate
        val localDate2 = tekufaDate.atZone(ZoneId.of(sCurrentTimeZoneID)).toLocalDate()
        return localDate == localDate2
    }

    /**
     * Adds the time for the Tekufa/Season Change to the list passed in as a string.
     * @param list the list of ZmanListEntry to add to
     * @param amudeiHoraah method JewishCalendar::getTekufaAsDate or JewishCalendar::getAmudeiHoraahTekufaAsDate
     */
    private fun addTekufaTime(
        list: MutableList<ZmanListEntry>,
        amudeiHoraah: Boolean
    ) {
        val noSecondDateFormat = DateTimeFormatter.ofPattern(
            Utils.dateFormatPattern(
                applicationContext,
                false
            )
        )
            .withLocale(
                applicationContext
                    .resources
                    .configuration
                    .locales
                    .get(0)
            )
            .withZone(
                ZoneId.of(sCurrentTimeZoneID)
            )
        val zmanimCalendarCopy: ROZmanimCalendar =
            mROZmanimCalendar.getCopy()
        val jewishDateInfoCopy: JewishDateInfo =
            mJewishDateInfo.getCopy()

        // Check tomorrow first (tekufa can land a day earlier than expected), then today.
        for (dayOffset in intArrayOf(1, 0)) {
            zmanimCalendarCopy.setLocalDate(
                zmanimCalendarCopy.localDate.plusDays(dayOffset.toLong())
            )
            jewishDateInfoCopy.setLocalDate(zmanimCalendarCopy.localDate)
            zmanimCalendarCopy.setLocalDate(
                zmanimCalendarCopy.localDate.plusDays(-dayOffset.toLong())
            )

            val jc: JewishCalendarWithExtraMethods =
                jewishDateInfoCopy.jewishCalendar
            if (jc.getTekufaAsInstant(amudeiHoraah) == null) continue

            val tekufaDate: java.time.Instant? = jc.getTekufaAsInstant(amudeiHoraah)
            if (!isTekufaToday(zmanimCalendarCopy, tekufaDate)) continue

            val hebrewDateFormatter = HebrewDateFormatter()
            hebrewDateFormatter.isHebrewFormat = Utils.isLocaleHebrew(applicationContext)

            val label =
                hebrewDateFormatter.formatTekufaName(jc) + " היום בשעה " + noSecondDateFormat.format(
                    tekufaDate
                )
            val labelEn = (hebrewDateFormatter.formatTekufaName(jc)
                .replace("Tekufas", "Tekufa")
                .replace("Tishrei", "Tishri")
                .replace("Teves", "Tevet")
                    + " is today at " + noSecondDateFormat.format(
                tekufaDate
            ))
            list.add(
                ZmanListEntry(
                    if (Utils.isLocaleHebrew(
                            applicationContext
                        )
                    ) label else labelEn
                )
            )
        }
    }

    fun addTekufaLength(
        zmanim: MutableList<ZmanListEntry>,
        opinion: String,
        amudeiHoraah: Boolean
    ) {
        val noSecondDateFormat = DateTimeFormatter.ofPattern(
            Utils.dateFormatPattern(
                applicationContext,
                false
            )
        )
            .withLocale(
                applicationContext
                    .resources
                    .configuration
                    .locales
                    .get(0)
            )
            .withZone(
                ZoneId.of(sCurrentTimeZoneID)
            )

        val tekufa = findTodayTekufaDate(false)
        val aHTekufa = findTodayTekufaDate(true)

        if (tekufa == null || aHTekufa == null) return

        val half_hour = Duration.ofMinutes(30)
        val start: java.time.Instant
        val end: java.time.Instant
        when (opinion) {
            "1" -> {
                val base = if (amudeiHoraah) aHTekufa else tekufa
                start = base.minus(half_hour)
                end = base.plus(half_hour)
            }

            "2" -> {
                start = tekufa.minus(half_hour)
                end = tekufa.plus(half_hour)
            }

            "3" -> {
                start = aHTekufa.minus(half_hour)
                end = aHTekufa.plus(half_hour)
            }

            else -> {
                start = aHTekufa.minus(half_hour)
                end = tekufa.plus(half_hour)
            }
        }

        val startText = noSecondDateFormat.format(start)
        val endText = noSecondDateFormat.format(end)
        val range =
            if (Utils.isLocaleHebrew(applicationContext)) "$endText - $startText" else "$startText - $endText"
        zmanim.add(ZmanListEntry(getString(R.string.tekufa_length) + range))
    }

    /** Same tomorrow-then-today walk as addTekufaTimeUnified, but returns the Date instead of appending a ZmanListEntry.  */
    private fun findTodayTekufaDate(amudeiHoraah: Boolean): java.time.Instant? {
        val zmanimCalendarCopy: ROZmanimCalendar =
            mROZmanimCalendar.getCopy()
        val jewishDateInfoCopy: JewishDateInfo =
            mJewishDateInfo.getCopy()

        for (dayOffset in intArrayOf(1, 0)) {
            zmanimCalendarCopy.setLocalDate(
                zmanimCalendarCopy.localDate.plusDays(dayOffset.toLong())
            )
            jewishDateInfoCopy.setLocalDate(zmanimCalendarCopy.localDate)
            zmanimCalendarCopy.setLocalDate(
                zmanimCalendarCopy.localDate.plusDays(-dayOffset.toLong())
            )

            val jc: JewishCalendarWithExtraMethods =
                jewishDateInfoCopy.getJewishCalendar()
            if (jc.getTekufaAsInstant(amudeiHoraah) == null) continue

            val tekufaDate: java.time.Instant? = jc.getTekufaAsInstant(amudeiHoraah)
            if (isTekufaToday(zmanimCalendarCopy, tekufaDate)) return tekufaDate
        }
        return null
    }

    private fun setNextUpcomingZman() {
        val nextZman = ZmanimFactory.getNextUpcomingZman(mCurrentDateShown, mROZmanimCalendar, mJewishDateInfo, sharedPref)
        sNextUpcomingZman = if (nextZman == null || nextZman.zman == null) {
            Instant.fromEpochSeconds(Clock.System.now().epochSeconds + 30) // try again in 30 seconds
        } else {
            Instant.fromEpochSeconds(nextZman.zman.epochSecond)
        }
        setNextUpcomingZmanIndex()
    }

    /**
     * Whether the entry is the next upcoming zman. The entries hold java.time Instants and sNextUpcomingZman is a kotlin.time
     * Instant, which are never equal to each other, so the seconds are compared (sNextUpcomingZman is kept to the second).
     */
    private fun isNextUpcomingZman(entry: ZmanListEntry): Boolean {
        val next = sNextUpcomingZman ?: return false
        return entry.zman?.epochSecond == next.epochSeconds
    }

    private fun setNextUpcomingZmanIndex() {
        for ((index, entry) in zmanim.asSequence().withIndex()) {
            if (isNextUpcomingZman(entry)) {
                nextUpcomingZmanIndex = index
            }
        }
    }

    private fun createBackgroundThreadForNextUpcomingZman() {
        mNextZmanUpdater?.let { mHandler.removeCallbacks(it) }
        val nextZmanUpdater = Runnable {
            if (refreshExecutor.isShutdown) return@Runnable // a refresh running during onDestroy can still post this
            refreshExecutor.execute {
                updateZmanimList()
                setNextUpcomingZman()
                runOnUiThread {
                    showZmanim()
                }
                createBackgroundThreadForNextUpcomingZman() //start a new thread to update the next upcoming zman
            }
        }
        mNextZmanUpdater = nextZmanUpdater
        if (sNextUpcomingZman != null) {
            mHandler.postDelayed(
                nextZmanUpdater,
                sNextUpcomingZman!!.toEpochMilliseconds() - Clock.System.now().toEpochMilliseconds() + 1000
            ) //add 1 second to make sure we don't get the same zman again
        }
    }

    private fun syncCalendars() {
        mROZmanimCalendar.localDate = mCurrentDateShown
        mJewishDateInfo.jewishCalendar.setGregorianDate(mCurrentDateShown)
    }

    private suspend fun isPhoneConnected(context: Context): Boolean {
        return try {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            // isNearby means the node is actively reachable over Bluetooth,
            // as opposed to being known but out of range via cloud relay.
            nodes.any { it.isNearby }
        } catch (e: Exception) {
            Log.e("MainActivity", "Failed to get connected nodes", e)
            false
        }
    }

    @OptIn(ExperimentalMaterialApi::class)
    @Composable
    fun WearApp(zmanimList: List<ZmanListEntry>, version: Int = 0) {
        val context = LocalContext.current
        val sharedPref = remember { getSharedPreferences(SHARED_PREF, MODE_PRIVATE) }
        var isAlarmMode by remember { mutableStateOf(sharedPref.getBoolean("zmanim_alarm_mode", false)) }
        val remoteActivityHelper = remember { RemoteActivityHelper(context) }
        val refreshScope = rememberCoroutineScope()
        var refreshing by remember { mutableStateOf(false) }

        fun refresh() = refreshScope.launch {
            refreshing = true
            // acquireLatitudeAndLongitude() may do disk / network I/O; dispatch it to
            // the IO thread pool so it cannot block the main thread and cause an ANR.
            withContext(Dispatchers.IO) {
                locationResolver.acquireLatitudeAndLongitude()
            }
            // Resume on main — all Compose / UI calls must stay here.
            initZmanimCalendar()
            mCurrentDateShown = LocalDate.now()
            syncCalendars()
            updateZmanimList()
            setNextUpcomingZman()
            createBackgroundThreadForNextUpcomingZman()
            showZmanim()
            refreshing = false
        }
        val pullRefreshState = rememberPullRefreshState(refreshing, ::refresh)
        // a new list starts centred on the upcoming zman, drawn large, as when the screen was rebuilt for each list
        val scalingLazyListState = remember { ScalingLazyListState(initialCenterItemIndex = nextUpcomingZmanIndex) }
        LaunchedEffect(version) { if (version > 1) scalingLazyListState.scrollToItem(nextUpcomingZmanIndex) }
        val drag = remember(version) { mutableFloatStateOf(1.0f) }
        val height = remember { mutableIntStateOf(1) }
        val focusRequester = remember { FocusRequester() }
        val coroutineScope = rememberCoroutineScope()
        // made again with each list's drag (each new list starts large): kept from the first list, scrolling shrank that one's
        // upcoming zman, and the shown one stayed large
        val nestedScrollConnection = remember(drag) {
            object : NestedScrollConnection {
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (drag.floatValue == 1.0f) {
                        Thread {
                            while (drag.floatValue < 2.0f) {
                                drag.floatValue += 0.05f
                                Thread.sleep(10)
                            }
                        }.start()
                    }
                    return super.onPostScroll(consumed, available, source)
                }
            }
        }
        RabbiOvadiahYosefCalendarTheme {
            Scaffold(
                timeText = { TimeText(
                    endLinearContent = { Text(text = "זמני יוסף") },
                    endCurvedContent = { curvedText(text = "זמני יוסף")} ) },
                modifier = Modifier.onGloballyPositioned { height.intValue = it.size.height },
                positionIndicator = {
                    // Hack to ALWAYS show the scrollbars...Google happy now
                    PositionIndicator(
                        state = AlwaysShowScrollBarScalingLazyColumnStateAdapter(
                            state = scalingLazyListState,
                            viewportHeightPx = height,
                        ),
                        //region Original values from PositionIndicator
                        indicatorHeight = 50.dp,
                        indicatorWidth = 4.dp,
                        paddingHorizontal = 5.dp,
                        reverseDirection = false,
                        //endregion
                    )
                }
            ) {
                var swipedRight = false
                Box(modifier = Modifier
                    .pullRefresh(pullRefreshState)
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(onDragEnd = {
                            val forward = swipedRight
                            // the day's list is built on the refresh thread: on the main thread it froze the screen for each
                            // swipe, and it could run at the same time as the next-zman update, which uses the same calendars
                            if (!refreshExecutor.isShutdown) refreshExecutor.execute {
                                mCurrentDateShown = if (forward) {
                                    mCurrentDateShown.plusDays(1)
                                } else {
                                    mCurrentDateShown.minusDays(1)
                                }
                                syncCalendars()
                                updateZmanimList()
                                runOnUiThread {
                                    showZmanim()
                                }
                            }
                        }) { _, dragAmount ->
                            swipedRight = dragAmount <= 0 // do not delete
                        }
                    }) {
                    LaunchedEffect(Unit) {
                        focusRequester.requestFocus()
                    }
                    ScalingLazyColumn(
                        modifier = Modifier
                            .background(MaterialTheme.colors.background)
                            .nestedScroll(nestedScrollConnection)
                            .onRotaryScrollEvent {
                                coroutineScope.launch {
                                    scalingLazyListState.scrollBy(it.verticalScrollPixels)
                                    scalingLazyListState.animateScrollBy(0f)
                                }
                                true
                            }
                            .focusRequester(focusRequester)
                            .focusable(),
                        autoCentering = AutoCenteringParams(
                            itemIndex = 0
                        ),
                        state = scalingLazyListState
                    ) {
                        items(zmanimList.size) { index ->
                            if (refreshing.not()) {
                                if (zmanimList[index].isZman) {
                                    val zmanTitleAndTime: String = zmanimList[index].displayText ?: run {
                                        val zmanTime = Utils.formatZmanTime(context, zmanimList[index])
                                        if (sharedPref.getBoolean("isZmanimInHebrew", false)) {
                                            zmanTime + " :" + zmanimList[index].title
                                        } else {
                                            zmanimList[index].title + ": " + zmanTime
                                        }
                                    }
                                    DarkChip(
                                        text = zmanTitleAndTime,
                                        upcoming = isNextUpcomingZman(zmanimList[index]),
                                        drag = drag.floatValue
                                    )
                                } else {
                                    Column(
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        if (index == 0) {
                                            if (!sharedPref.getBoolean(
                                                    "hasGottenDataFromApp",
                                                    false
                                                )
                                            ) {
                                                Box(modifier = Modifier.padding(vertical = 36.dp)) {
                                                    DarkChip(
                                                        text = getString(R.string.settings_not_recieved),
                                                        onClick = {
                                                            coroutineScope.launch {
                                                                val connected = withContext(Dispatchers.IO) { isPhoneConnected(context) }
                                                                if (connected) {
                                                                    // If connected and we still did not get the data, push the URL to the phone. Ideally, I would want open the app on the phone but it doesn't seem to be working, so I will just open the browser with instructions instead.
                                                                    remoteActivityHelper.startRemoteActivity(Intent(Intent.ACTION_VIEW)
                                                                        .addCategory(Intent.CATEGORY_BROWSABLE)
                                                                        .setData("https://support.google.com/wearos/answer/6056630?hl=en&co=GENIE.Platform%3DAndroid".toUri()))
                                                                    Toast.makeText(context,
                                                                        getString(R.string.opening_on_your_phone), Toast.LENGTH_SHORT).show()
                                                                } else {
                                                                    // If NOT connected, show a local alert on the watch
                                                                    AlertDialog.Builder(context)
                                                                        .setTitle(getString(R.string.error))
                                                                        .setMessage(getString(R.string.watch_not_connected_please_ensure_bluetooth_is_on_and_the_phone_is_nearby))
                                                                        .setPositiveButton(getString(R.string.ok)) { d, _ -> d.dismiss() }
                                                                        .show()
                                                                }
                                                            }
                                                        },
                                                        drag = 1f,
                                                        isBlueText = true,
                                                        isUnderlined = true,
                                                        isEnabled = true
                                                    )
                                                }
                                            }
                                        }

                                        DarkChip(text = zmanimList[index].title, upcoming = index == 1, drag = if (index == 1) 2f else 1f, onClick = {if (index == 1) showDatePickerDialog() }, isEnabled = index == 1)

                                        if (index == zmanimList.size - 1) {
                                            ToggleChip(
                                                label = { Text(stringResource(R.string.use_alarm_clock_for_zemanim_notifications), maxLines = 3, overflow = TextOverflow.Ellipsis) },
                                                checked = isAlarmMode, // Use the state variable here
                                                toggleControl = { Switch(checked = isAlarmMode) },
                                                onCheckedChange = { newValue ->
                                                    isAlarmMode = newValue // Update the state to trigger recomposition
                                                    sharedPref.edit { putBoolean("zmanim_alarm_mode", newValue) }
                                                },
                                            )
                                            RedChipWithWhiteX("", onRemove = { finish() })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    PullRefreshIndicator(refreshing, pullRefreshState, Modifier.align(Alignment.TopCenter))
                }
            }
        }
    }

    @Composable
    fun DarkChip(text: String, upcoming: Boolean = false, drag: Float, onClick: () -> Unit = { }, isEnabled: Boolean = false, isBlueText: Boolean = false, isUnderlined: Boolean = false) {
        var modifier = Modifier
            .clickable(onClick = onClick, enabled = isEnabled)
            .background(
                if (upcoming) DarkGray else Color.Transparent,
                if (resources.configuration.isScreenRound) CircleShape else RoundedCornerShape(2)
            )
            .fillMaxWidth()

        modifier = if (upcoming && drag <= 2.0f) {
            modifier.aspectRatio(drag)
        } else {
            modifier.padding(8.dp)
        }
        Row(
            modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = text,
                textAlign = TextAlign.Center,
                textDecoration = if (isUnderlined) TextDecoration.Underline else TextDecoration.None,
                color = if (isBlueText) Color(0xFF1A73E8) else MaterialTheme.colors.primary
            )
        }
    }

    @Composable
    fun RedChipWithWhiteX(text: String, onRemove: () -> Unit) {
        Box(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .background(Color.Red, CircleShape)
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = text,
                        color = Color.White,
                        style = MaterialTheme.typography.body2
                    )

                    IconButton(
                        onClick = { onRemove() },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = null,
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }

    @Preview(device = "id:wearos_large_round", showSystemUi = true, uiMode = UI_MODE_NIGHT_YES)
    @Composable
    fun DefaultPreview() {
        WearApp(zmanimList = arrayListOf(
            ZmanListEntry("Test"),
            ZmanListEntry("Test"),
            ZmanListEntry("Test"),
            ZmanListEntry("Test"),
        ))
    }

    /**
     * A duration as "H:MM" (KosherJava's SEXAGESIMAL_FORMAT). Not ZmanimFormatter.format(Duration): it calls
     * Duration.toSeconds(), which Android only has from 12 (API 31), and crashes on older watches.
     */
    private fun formatDuration(duration: Duration?): String {
        val d = duration ?: Duration.ZERO
        val seconds = d.abs().seconds
        return String.format(Locale.getDefault(), "%s%d:%02d", if (d.isNegative) "-" else "", seconds / 3600, seconds / 60 % 60)
    }
}
