package com.ej.rovadiahyosefcalendar.notifications;

import static android.Manifest.permission.ACCESS_COARSE_LOCATION;
import static android.Manifest.permission.ACCESS_FINE_LOCATION;
import static android.content.pm.PackageManager.PERMISSION_GRANTED;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.SHARED_PREF;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.ej.rovadiahyosefcalendar.R;
import com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity;
import com.ej.rovadiahyosefcalendar.classes.ElevationSetting;
import com.ej.rovadiahyosefcalendar.classes.JewishDateInfo;
import com.ej.rovadiahyosefcalendar.classes.LocationResolver;
import com.ej.rovadiahyosefcalendar.classes.ROZmanimCalendar;
import com.ej.rovadiahyosefcalendar.classes.Utils;
import com.ej.rovadiahyosefcalendar.classes.ZmanListEntry;
import com.ej.rovadiahyosefcalendar.classes.ZmanimFactory;
import com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository;
import com.kosherjava.zmanim.util.GeoLocation;

import java.time.LocalDate;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import kotlin.Unit;
import kotlin.jvm.functions.Function2;

public class NextZmanCountdownNotification extends Service {

    private static final String CHANNEL_ID = "next_zman_countdown_channel";
    private static final int NOTIFICATION_ID = 1000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable refresh = this::calculate;
    private final Runnable tick = this::updateProgress;
    private final AtomicInteger generation = new AtomicInteger();
    private SharedPreferences shared, settings;
    private boolean foreground, stopped;
    private GeoLocation location;
    private PendingIntent openCalendar;
    private NotificationCompat.Builder notification;
    private long target, duration;
    private int locationRequest;

    private final SharedPreferences.OnSharedPreferenceChangeListener settingsListener = (prefs, key) -> {
        if (!enabled()) dismissNotification();
        else if (key == null || ElevationSetting.KEY.equals(key)) selectLocation(false);
        else requestRefresh();
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener placeListener = (prefs, key) -> {
        if (changesPlace(key)) {
            selectLocation(false);
        } else if (key.equals("inIsrael") || key.startsWith("isZmanim")) {
            requestRefresh();
        }
    };
    private final Function2<Double, Double, Unit> dataListener = (lat, lon) -> {
        handler.post(() -> {
            if (!stopped && location != null && Math.abs(lat - location.getLatitude()) < 1e-5
                    && Math.abs(lon - location.getLongitude()) < 1e-5) requestRefresh();
        });
        return Unit.INSTANCE;
    };
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                if (target <= System.currentTimeMillis()) requestRefresh();
                else updateProgress();
            } else if (Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction())) {
                selectLocation(false);
            } else {
                requestRefresh();
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        foreground = updateNotificationWithSkeleton();
        shared = getSharedPreferences(SHARED_PREF, MODE_PRIVATE);
        settings = PreferenceManager.getDefaultSharedPreferences(this);
        openCalendar = PendingIntent.getActivity(this, 0, new Intent(this, MainFragmentManagerActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        shared.registerOnSharedPreferenceChangeListener(placeListener);
        settings.registerOnSharedPreferenceChangeListener(settingsListener);
        RefractionRepository.addListener(dataListener);
        IntentFilter filter = new IntentFilter(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_LOCALE_CHANGED);
        ContextCompat.registerReceiver(this, changes, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    /**
     * Whether a change of this preference (null: all were cleared) can change the stored place. "name" is written after "Lat" and
     * "Long", once the geocoder answers, and the place's elevation is stored under it.
     */
    static boolean changesPlace(String key) {
        return key == null || key.equals("Lat") || key.equals("Long") || key.equals("name")
                || key.equals("Zipcode") || key.equals("oldLat") || key.equals("oldLong") || key.equals("oldLocationName")
                || key.startsWith("useLocation") || (key.startsWith("location") && !key.equals("locationNameFN"))
                || key.startsWith("advanced") || key.startsWith("savedZipcodeTimezone")
                || key.equals("useAdvanced") || key.equals("useZipcode") || key.startsWith("elevation");
    }

    private boolean enabled() {
        return settings.getBoolean("showNextZmanNotification", false);
    }

    private boolean updateNotificationWithSkeleton() {
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.baseline_av_timer_24)
                .setContentTitle(getString(R.string.updating))
                .setSubText(getString(R.string.updating))
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setWhen(System.currentTimeMillis())
                .setProgress(100, 0, false)
                .setOngoing(true);

        Notification notification = builder.build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } catch (Exception exception) {
                exception.printStackTrace();
                return false;
            }
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        return true;
    }

    private void selectLocation(boolean requestFix) {
        if (stopped) return;
        int request = ++locationRequest;
        LocationResolver resolver = new LocationResolver(this, null);
        location = resolver.getRealtimeNotificationData(null, true);
        requestRefresh();
        if (requestFix && (ActivityCompat.checkSelfPermission(this, ACCESS_FINE_LOCATION) == PERMISSION_GRANTED ||
                ActivityCompat.checkSelfPermission(this, ACCESS_COARSE_LOCATION) == PERMISSION_GRANTED)) {
            resolver.getRealtimeNotificationData(fix -> {
                if (fix == null) return;
                resolver.getFullLocationName(fix.getLatitude(), fix.getLongitude(), true, name ->
                        resolver.resolveElevation(() -> handler.post(() -> {
                            if (stopped || request != locationRequest) return;
                            location = new GeoLocation(name, fix.getLatitude(), fix.getLongitude(),
                                    resolver.getElevation(), resolver.getZoneID());
                            requestRefresh();
                        })));
            }, false);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (stopped && enabled()) foreground = updateNotificationWithSkeleton();
        if (!foreground || !enabled()) {
            dismissNotification();
            return START_NOT_STICKY;
        }
        stopped = false;
        selectLocation(true);
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    // Merge bursts of preference and weather callbacks, keeping only the most recent calculation.
    private void requestRefresh() {
        if (stopped || location == null) return;
        generation.incrementAndGet();
        handler.removeCallbacks(refresh);
        handler.removeCallbacks(tick);
        handler.postDelayed(refresh, 100);
    }

    private void calculate() {
        final int request = generation.get();
        GeoLocation place = location;
        worker.execute(() -> {
            if (request != generation.get()) return;
            ZmanListEntry entry = null;
            try {
                boolean israel = shared.getBoolean("inIsrael", false);
                ROZmanimCalendar calendar = new ROZmanimCalendar(place);
                calendar.setCandleLightingOffset(Utils.parseDoubleOrDefault(settings.getString("CandleLightingOffset", "20"), 20));
                String offset = settings.getString("EndOfShabbatOffset", israel ? "30" : "40");
                calendar.setAteretTorahSunsetOffset(israel && "40".equals(offset) ? 30 :
                        Utils.parseDoubleOrDefault(offset, israel ? 30 : 40));
                entry = ZmanimFactory.getNextUpcomingZman(LocalDate.now(place.getZoneId()), calendar,
                        new JewishDateInfo(israel), settings, shared);
            } catch (RuntimeException e) {
                android.util.Log.w("NextZman", "Could not calculate the next zeman", e);
            }
            ZmanListEntry next = entry;
            handler.post(() -> {
                if (!stopped && request == generation.get()) show(next, place);
            });
        });
    }

    private void show(ZmanListEntry entry, GeoLocation place) {
        long now = System.currentTimeMillis();
        if (entry != null && entry.getZman() != null && entry.getZman().toEpochMilli() <= now) {
            // The target passed while computing it. Ask for its successor without a one-minute gap.
            requestRefresh();
            return;
        }
        if (entry == null || entry.getZman() == null) {
            target = 0;
            notification = null;
            post(new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.baseline_av_timer_24).setContentTitle(getString(R.string.updating))
                    .setContentIntent(openCalendar).setSilent(true).setOngoing(true).build());
            handler.removeCallbacks(refresh);
            handler.postDelayed(refresh, CountdownTiming.INTERVAL);
            return;
        }
        long time = entry.getZman().toEpochMilli();
        if (time != target || time - now > duration) duration = time - now;
        target = time;
        String formatted = Utils.formatZmanTime(this, entry, place.getZoneId());
        String title = shared.getBoolean("isZmanimInHebrew", false)
                ? formatted + " : " + entry.getTitle() : entry.getTitle() + " is at " + formatted;
        notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.baseline_av_timer_24).setContentTitle(title)
                .setSubText(place.getLocationName()).setContentIntent(openCalendar)
                .setSilent(true).setOnlyAlertOnce(true).setOngoing(true)
                .setWhen(target).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true);
        updateProgress();
    }

    // System UI ticks the seconds. Only refresh the progress bar once a minute or at rollover.
    private void updateProgress() {
        handler.removeCallbacks(tick);
        if (stopped) return;
        long left = target - System.currentTimeMillis();
        if (left <= 0 || notification == null) {
            requestRefresh();
            return;
        }
        post(notification.setProgress(1000, CountdownTiming.progress(left, duration), false).build());
        handler.postDelayed(tick, CountdownTiming.delay(left));
    }

    @android.annotation.SuppressLint("MissingPermission")
    private void post(Notification value) {
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, value);
    }

    private void dismissNotification() {
        stopped = true;
        generation.incrementAndGet();
        handler.removeCallbacksAndMessages(null);
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void createNotificationChannel() {
        String description = "Next Zman Countdown Channel";
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, description, NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(description);
        channel.enableVibration(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    @Override public void onDestroy() {
        stopped = true;
        generation.incrementAndGet();
        shared.unregisterOnSharedPreferenceChangeListener(placeListener);
        settings.unregisterOnSharedPreferenceChangeListener(settingsListener);
        RefractionRepository.removeListener(dataListener);
        unregisterReceiver(changes);
        handler.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
