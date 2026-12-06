package com.EJ.ROvadiahYosefCalendar.classes;

import static com.EJ.ROvadiahYosefCalendar.presentation.MainActivity.SHARED_PREF;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.util.Log;

import androidx.core.content.ContextCompat;

import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

/**
 * The watch's own location, used only when the app shows the current location (not a saved place, a search or advanced
 * coordinates). The phone sends the place it is at; while the watch is more than {@link #MOVED_METERS} from it (the watch was
 * taken away from the phone), the watch's own place is used instead, and the phone is asked (path "watchLocation/") for the
 * table of its weather-dependent times there (path "zmanimHere/", kept apart from the phone's own table). When the phone can't
 * be reached, the times there are computed on the watch (KosherJava), without the weather.
 * <p>
 * The place kept is moved only when a new fix is more than {@link #MOVED_METERS} from it, so the table the phone sent for it
 * keeps matching while the watch moves a little.
 */
public final class DeviceLocation {
    private static final String TAG = "DeviceLocation";
    /** "A few km": how far the watch must be from the phone's place (and from the place kept) to use its own. */
    public static final double MOVED_METERS = 3000;
    public static final String PATH_REQUEST = "watchLocation/";
    public static final String PATH_TABLE = "zmanimHere/";
    /** The preference the table for the watch's own place is kept in (the phone's own place: {@link SyncedZmanim#PREF}). */
    public static final String PREF_TABLE = "syncedZmanimHere";
    private static final String KEY_LAT = "deviceLat", KEY_LON = "deviceLong", KEY_TZ = "deviceTimezone", KEY_NAME = "deviceLN";
    private static final String KEY_ASKED = "deviceTableAskedAt";
    /** Ask the phone again for the place's table after this long (its forecast changes every few hours). */
    private static final long ASK_AGAIN_MS = 60 * 60 * 1000L;

    private DeviceLocation() {}

    /** Whether the app shows the current location (none of the saved, searched or advanced places is chosen). */
    public static boolean currentLocationMode(SharedPreferences p) {
        if (p.getBoolean("useAdvanced", false) || p.getBoolean("useZipcode", false)) return false;
        for (int i = 1; i <= 5; i++) {
            if (p.getBoolean("useLocation" + i, false)) return false;
        }
        return true;
    }

    public static boolean hasPermission(Context c) {
        return ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private static boolean hasStored(SharedPreferences p) {
        return p.contains(KEY_LAT) && p.contains(KEY_LON);
    }

    private static double lat(SharedPreferences p) {
        return Double.longBitsToDouble(p.getLong(KEY_LAT, 0));
    }

    private static double lon(SharedPreferences p) {
        return Double.longBitsToDouble(p.getLong(KEY_LON, 0));
    }

    private static double phoneLat(SharedPreferences p) {
        try { return Double.parseDouble(p.getString("currentLat", "0")); } catch (NumberFormatException e) { return 0; }
    }

    private static double phoneLon(SharedPreferences p) {
        try { return Double.parseDouble(p.getString("currentLong", "0")); } catch (NumberFormatException e) { return 0; }
    }

    private static double distance(double lat1, double lon1, double lat2, double lon2) {
        float[] r = new float[1];
        Location.distanceBetween(lat1, lon1, lat2, lon2, r);
        return r[0];
    }

    /** Whether the phone has sent a place yet. */
    private static boolean phoneKnown(SharedPreferences p) {
        return phoneLat(p) != 0 || phoneLon(p) != 0;
    }

    /** Whether the watch's own place is used instead of the phone's: current location mode, and far enough from the phone. */
    public static boolean inUse(SharedPreferences p) {
        if (!currentLocationMode(p) || !hasStored(p)) return false;
        return !phoneKnown(p) || distance(lat(p), lon(p), phoneLat(p), phoneLon(p)) > MOVED_METERS;
    }

    public static String name(SharedPreferences p) {
        return p.getString(KEY_NAME, "");
    }

    public static double latitude(SharedPreferences p) {
        return lat(p);
    }

    public static double longitude(SharedPreferences p) {
        return lon(p);
    }

    public static String timeZone(SharedPreferences p) {
        return p.getString(KEY_TZ, TimeZone.getDefault().getID());
    }

    /**
     * Gets a fix (blocking, at most a few seconds: call off the main thread) and keeps it when it moved the place; asks the phone
     * for the table of the place used when it has none recent for it.
     * @return whether the place used changed (redraw)
     */
    public static boolean refresh(Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences p = app.getSharedPreferences(SHARED_PREF, Context.MODE_PRIVATE);
        if (!currentLocationMode(p) || !hasPermission(app)) return false;
        boolean wasInUse = inUse(p);
        Location fix = null;
        try {
            fix = Tasks.await(LocationServices.getFusedLocationProviderClient(app)
                    .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null), 15, TimeUnit.SECONDS);
        } catch (SecurityException e) {
            return false;
        } catch (Exception e) {
            Log.w(TAG, "No fix: " + e);
        }
        if (fix == null) {
            try {
                fix = Tasks.await(LocationServices.getFusedLocationProviderClient(app).getLastLocation(), 5, TimeUnit.SECONDS);
            } catch (Exception e) {
                Log.w(TAG, "No last location: " + e);
            }
        }
        boolean changed = false;
        if (fix != null) {
            // a new place: none kept yet, the watch moved away from the one kept, or it is now away from the phone
            boolean move = !hasStored(p) || distance(fix.getLatitude(), fix.getLongitude(), lat(p), lon(p)) > MOVED_METERS
                    || (!wasInUse && phoneKnown(p) && distance(fix.getLatitude(), fix.getLongitude(), phoneLat(p), phoneLon(p)) > MOVED_METERS);
            if (move) {
                double la = fix.getLatitude(), lo = fix.getLongitude();
                p.edit().putLong(KEY_LAT, Double.doubleToRawLongBits(la))
                        .putLong(KEY_LON, Double.doubleToRawLongBits(lo))
                        .putString(KEY_TZ, TimeZone.getDefault().getID())
                        .putString(KEY_NAME, placeName(app, la, lo))
                        .remove(KEY_ASKED)
                        .apply();
                changed = inUse(p) || wasInUse;
            }
        }
        if (inUse(p)) askPhoneIfStale(app, p);
        return changed;
    }

    /** A name for the place (the elevation is kept under it, as for every place); the coordinates when there is none. */
    private static String placeName(Context c, double la, double lo) {
        try {
            if (Geocoder.isPresent()) {
                List<Address> a = new Geocoder(c, Locale.getDefault()).getFromLocation(la, lo, 1);
                if (a != null && !a.isEmpty()) {
                    Address x = a.get(0);
                    String city = x.getLocality(), area = x.getAdminArea();
                    String n = city != null && area != null ? city + ", " + area : city != null ? city : area != null ? area : x.getCountryName();
                    if (n != null && !n.isEmpty()) return n;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "No place name: " + e);
        }
        return String.format(Locale.ROOT, "%.4f, %.4f", la, lo);
    }

    private static void askPhoneIfStale(Context app, SharedPreferences p) {
        SyncedZmanim table = SyncedZmanim.parse(p.getString(PREF_TABLE, null));
        boolean forHere = table != null && table.isAt(lat(p), lon(p));
        if (forHere && System.currentTimeMillis() - p.getLong(KEY_ASKED, 0) < ASK_AGAIN_MS) return;
        String msg;
        try {
            msg = new JSONObject().put("lat", lat(p)).put("lon", lon(p)).put("tz", timeZone(p)).toString();
        } catch (JSONException e) {
            return;
        }
        try {
            List<Node> nodes = Tasks.await(Wearable.getNodeClient(app).getConnectedNodes(), 10, TimeUnit.SECONDS);
            boolean sent = false;
            for (Node n : nodes) {
                try {
                    Tasks.await(Wearable.getMessageClient(app).sendMessage(n.getId(), PATH_REQUEST, msg.getBytes(StandardCharsets.UTF_8)), 10, TimeUnit.SECONDS);
                    sent = true;
                } catch (Exception e) {
                    Log.w(TAG, "Asking " + n.getDisplayName() + " failed: " + e);
                }
            }
            if (sent) p.edit().putLong(KEY_ASKED, System.currentTimeMillis()).apply();
        } catch (Exception e) {
            Log.w(TAG, "No phone in reach: " + e);
        }
    }

    /**
     * Keeps a table the phone sent for the watch's place, and its elevation under the place's name (where every place's elevation
     * is read from), so the place matches the table. A table for a place the watch has since left is dropped.
     */
    public static void saveTable(Context context, String json) {
        SharedPreferences p = context.getSharedPreferences(SHARED_PREF, Context.MODE_PRIVATE);
        SyncedZmanim table = SyncedZmanim.parse(json);
        if (table == null || !hasStored(p) || !table.isAt(lat(p), lon(p))) return;
        p.edit().putString(PREF_TABLE, json)
                .putString("elevation" + name(p), String.valueOf(table.elevation()))
                .apply();
    }
}
