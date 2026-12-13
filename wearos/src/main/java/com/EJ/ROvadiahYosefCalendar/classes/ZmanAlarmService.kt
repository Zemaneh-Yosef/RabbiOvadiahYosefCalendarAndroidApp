package com.EJ.ROvadiahYosefCalendar.classes

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.EJ.ROvadiahYosefCalendar.R
import com.EJ.ROvadiahYosefCalendar.presentation.ZmanAlarmActivity

/**
 * Rings and vibrates like an alarm clock for a zman (the "alarm" setting), until dismissed or for [RING_MS].
 * Wear OS doesn't open a full-screen alarm from a notification, and a notification's own sound and buzz are silenced off the
 * wrist and in Do Not Disturb: so the sound (as an alarm) and the vibration are played here, from a foreground service of the
 * media playback type (Android mutes the sound of an app in the background otherwise).
 * Its notification opens [ZmanAlarmActivity], whose Dismiss stops this.
 */
class ZmanAlarmService : Service() {

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private val stopRinging = Runnable { stopSelf() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISMISS) {
            stopSelf()
            return START_NOT_STICKY
        }
        val extras = intent?.extras ?: run { stopSelf(); return START_NOT_STICKY }
        val notification = buildNotification(extras.getString("zmanName").orEmpty(), extras.getString("text").orEmpty(), extras)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        // a second zman while ringing: the notification is replaced and the ringing goes on, timed from now
        if (player == null) startRinging()
        handler.removeCallbacks(stopRinging)
        handler.postDelayed(stopRinging, RING_MS)
        return START_NOT_STICKY
    }

    private fun buildNotification(title: String, text: String, extras: android.os.Bundle): Notification {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        // silent: the service plays the sound and the vibration itself
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, getString(R.string.use_alarm_clock_for_zemanim_notifications), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        val open = PendingIntent.getActivity(this, 0, Intent(this, ZmanAlarmActivity::class.java).putExtras(extras),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val dismiss = PendingIntent.getService(this, 1, Intent(this, ZmanAlarmService::class.java).setAction(ACTION_DISMISS),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.baseline_av_timer_24)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(0xFFC6AA14.toInt())
            .setOngoing(true)
            .setContentIntent(open)
            .setDeleteIntent(dismiss)// swiped away: stop ringing
            .addAction(R.drawable.outline_alarm_24, getString(R.string.alarm_dismiss), dismiss)
            .build()
    }

    private fun startRinging() {
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ROvadiahYosefCalendar:zmanAlarm")
            .apply { acquire(RING_MS + 5_000) }

        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as Vibrator
        }
        val pattern = VibrationEffect.createWaveform(longArrayOf(0, 600, 300, 600, 300, 600), 1)// loops until cancelled
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator?.vibrate(pattern, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(pattern, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }

        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
                setDataSource(this@ZmanAlarmService, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.w(TAG, "No alarm sound (a watch without a speaker?): vibrating only", e)
        }
    }

    /** The system ends the service (its time limit for the type): stop ringing. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(stopRinging)
        try { player?.stop() } catch (_: IllegalStateException) {}
        player?.release(); player = null
        vibrator?.cancel(); vibrator = null
        wakeLock?.takeIf { it.isHeld }?.release(); wakeLock = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ZmanAlarmService"
        private const val CHANNEL_ID = "ZmanimAlarmRinging"
        private const val NOTIFICATION_ID = 7_301
        private const val ACTION_DISMISS = "dismiss"
        /** How long it rings when nobody dismisses it. */
        private const val RING_MS = 2 * 60_000L

        /** Starts ringing for a zman. The extras are those [ZmanAlarmActivity] reads, plus "text", the notification's line. */
        @JvmStatic
        fun start(context: Context, extras: android.os.Bundle) {
            context.startForegroundService(Intent(context, ZmanAlarmService::class.java).putExtras(extras))
        }

        /** Stops the ringing (the alarm screen's Dismiss). */
        @JvmStatic
        fun dismiss(context: Context) {
            context.stopService(Intent(context, ZmanAlarmService::class.java))
        }
    }
}
