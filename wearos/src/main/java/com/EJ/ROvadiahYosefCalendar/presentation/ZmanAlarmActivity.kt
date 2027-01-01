package com.EJ.ROvadiahYosefCalendar.presentation

import android.app.KeyguardManager
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import com.EJ.ROvadiahYosefCalendar.R
import com.EJ.ROvadiahYosefCalendar.classes.SecondTreatment
import com.EJ.ROvadiahYosefCalendar.classes.Utils
import com.EJ.ROvadiahYosefCalendar.classes.ZmanAlarmService
import com.EJ.ROvadiahYosefCalendar.classes.ZmanNotification
import java.time.Instant

private val Gold = Color(0xFFC6AA14)

class ZmanAlarmActivity : ComponentActivity() {

    private lateinit var sharedPref: SharedPreferences

    // Compose-observable: updated from both onCreate and onNewIntent
    private val zmanName = mutableStateOf("")
    private val zmanTime = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupWindowFlags()

        sharedPref = getSharedPreferences(MainActivity.SHARED_PREF, MODE_PRIVATE)
        processIntent(intent)

        setContent {
            ZmanAlarmScreen(
                zmanName = zmanName.value,
                zmanTime = zmanTime.value,
                onDismiss = ::dismissAlarm
            )
        }

        onBackPressedDispatcher.addCallback(this) { dismissAlarm() }
    }

    /**
     * A second alarm fires while the screen is already showing — update state in place.
     * Requires android:launchMode="singleTop" in the manifest.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        processIntent(intent)
    }

    // ── Window flags ──────────────────────────────────────────────────────────

    private fun setupWindowFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            (getSystemService(KEYGUARD_SERVICE) as KeyguardManager)
                .requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON   or
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // ── Intent ────────────────────────────────────────────────────────────────

    private fun processIntent(intent: Intent) {
        val name = intent.getStringExtra(ZmanNotification.EXTRA_ZMAN_NAME) ?: return finish()
        val timeLong = intent.getLongExtra(ZmanNotification.EXTRA_ZMAN_TIME, -1L).takeIf { it > 0L }
            ?: intent.getStringExtra(ZmanNotification.EXTRA_ZMAN_TIME)?.toLongOrNull()
            ?: return finish()

        val treatmentIndex = intent.getIntExtra(ZmanNotification.EXTRA_SECONDS_TREATMENT, 0)
        val treatment = SecondTreatment.entries.getOrElse(treatmentIndex) { SecondTreatment.ALWAYS_DISPLAY }
        zmanName.value = name
        zmanTime.value = Utils.formatZmanTime(applicationContext, Instant.ofEpochMilli(timeLong), treatment)
    }

    // ── Dismiss ───────────────────────────────────────────────────────────────

    private fun dismissAlarm() {
        ZmanAlarmService.dismiss(this)// the ringing, the vibration and its notification
        finish()
    }
}

// UI
@Composable
private fun ZmanAlarmScreen(
    zmanName: String,
    zmanTime: String,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(top = 18.dp, start = 18.dp, end = 18.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Alarm icon
            Icon(
                painter = painterResource(R.drawable.outline_alarm_24),
                contentDescription = null,
                tint = Gold,
                modifier = Modifier.size(26.dp)
            )

            Spacer(Modifier.height(8.dp))

            // Zman name — up to two lines for long Hebrew names
            Text(
                text = zmanName,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(12.dp))

            // Zman time — the focal point of the screen
            Text(
                text = zmanTime,
                color = Gold,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

        }

        EdgeButton(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Gold)
        ) {
            Text(
                text = stringResource(R.string.alarm_dismiss),
                textAlign = TextAlign.Center,
                color = Color.Black,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
