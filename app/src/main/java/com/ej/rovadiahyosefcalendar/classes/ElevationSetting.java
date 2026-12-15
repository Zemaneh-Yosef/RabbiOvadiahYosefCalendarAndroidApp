package com.ej.rovadiahyosefcalendar.classes;

import static android.content.Context.MODE_PRIVATE;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.SHARED_PREF;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The one switch for elevation: the ground elevation of each location (its height above sea level) and the terrain horizon
 * downloaded for the visible sunrise and sunset (the ROYZmanim refraction server). Both are on or off together.
 * <p>
 * Until the user sets it, it is on, unless the refraction server could not be reached: then it falls back to the old default,
 * on in Israel and off outside it. The server is assumed reachable each time the app starts, until a request to it fails.
 * <p>
 * It is stored under a new name in the settings (default) preferences. The switches it replaces ("useElevation" for the ground
 * elevation and "useTerrainData" for the horizon) are not read any more and are removed, so everyone starts from the new default.
 */
public final class ElevationSetting {

    /** The setting's key, in the default (settings) preferences. */
    public static final String KEY = "useGroundAndHorizonElevation";

    /** The keys of the old switches, removed from both preference files. */
    private static final String[] RETIRED_KEYS = {"useElevation", "useTerrainData"};

    /** Whether the last request to the refraction server failed to reach it (since the app started). */
    private static volatile boolean sServerUnreachable = false;

    /** Told when the default changes because the server could or could not be reached. */
    private static final CopyOnWriteArrayList<Runnable> sDefaultListeners = new CopyOnWriteArrayList<>();

    private ElevationSetting() {}

    /** Whether the ground elevation and the terrain horizon are used: the user's choice, else the default. */
    public static boolean isEnabled(Context context) {
        SharedPreferences settings = PreferenceManager.getDefaultSharedPreferences(context);
        if (settings.contains(KEY)) {
            return settings.getBoolean(KEY, true);
        }
        return getDefault(context);
    }

    /**
     * What the setting is while the user hasn't set it: on, unless the refraction server could not be reached; then as before, on
     * in Israel and off outside it.
     */
    public static boolean getDefault(Context context) {
        if (!sServerUnreachable) {
            return true;
        }
        return context.getSharedPreferences(SHARED_PREF, MODE_PRIVATE).getBoolean("inIsrael", false);
    }

    /** The user's choice. */
    public static void set(Context context, boolean enabled) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(KEY, enabled).apply();
    }

    /** Whether the server answered (true) or could not be reached (false) on the last request to it. */
    public static void reportServerReachable(boolean reachable) {
        boolean unreachable = !reachable;
        if (sServerUnreachable == unreachable) {
            return;
        }
        sServerUnreachable = unreachable;
        for (Runnable listener : sDefaultListeners) {
            try {
                listener.run();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    /** Whether the last request to the refraction server failed to reach it. */
    public static boolean isServerUnreachable() {
        return sServerUnreachable;
    }

    /** Runs when the default changes because the server could or could not be reached (on the thread that found out). */
    public static void addDefaultListener(Runnable listener) {
        sDefaultListeners.add(listener);
    }

    /**
     * Where a location's stored elevation ("elevation" + name, in the app preferences) came from, kept beside it under this
     * prefix + name: {@link #SOURCE_SERVER} (the ground height from hanetz.royzmanim.com's terrain), {@link #SOURCE_AWS} (the AWS
     * Terrain Tiles standing in while the server had no answer: used, but asked of the server again) or {@link #SOURCE_USER}
     * (typed in, or Mishor). A stored elevation without one predates this and may be from an elevation service used before: it is looked up again.
     */
    public static final String SOURCE_KEY_PREFIX = "elevationSource:";
    public static final String SOURCE_SERVER = "hanetz";
    public static final String SOURCE_AWS = "aws";
    public static final String SOURCE_USER = "user";
    /**
     * With an AWS stand-in: when the refraction server expected its tile for the location to be ready (epoch ms, from its 503
     * "computing" etaS), prefix + name. Absent when it gave no estimate, or once its height is stored.
     */
    public static final String READY_AT_KEY_PREFIX = "elevationServerReadyAt:";

    /**
     * Whether the location has an elevation that is final: from the refraction server, or set by the user. False when there is
     * none, only a stand-in ({@link #hasTemporaryElevation}), or one stored before the source was kept (from an older elevation service).
     */
    public static boolean hasElevation(SharedPreferences app, String locationName) {
        String source = app.getString(SOURCE_KEY_PREFIX + locationName, null);
        return app.contains("elevation" + locationName) && (SOURCE_SERVER.equals(source) || SOURCE_USER.equals(source));
    }

    /** Whether the location's elevation is AWS's stand-in: use it now, and ask the server again in the background. */
    public static boolean hasTemporaryElevation(SharedPreferences app, String locationName) {
        return app.contains("elevation" + locationName) && SOURCE_AWS.equals(app.getString(SOURCE_KEY_PREFIX + locationName, null));
    }

    /** Stores a location's elevation with where it came from ({@link #SOURCE_SERVER}, {@link #SOURCE_AWS} or {@link #SOURCE_USER}). */
    public static void putElevation(SharedPreferences.Editor editor, String locationName, String meters, String source) {
        editor.putString("elevation" + locationName, meters).putString(SOURCE_KEY_PREFIX + locationName, source);
    }

    /**
     * Copies a location's stored elevation (and where it came from) to a new name for the same place, unless the new name already
     * has one. Used when the Hebrew location names got as detailed as the English ones, so the old name's elevation is not lost.
     */
    public static void copyToNewName(SharedPreferences app, String oldName, String newName) {
        if (oldName.equals(newName) || !app.contains("elevation" + oldName) || app.contains("elevation" + newName)) {
            return;
        }
        SharedPreferences.Editor editor = app.edit().putString("elevation" + newName, app.getString("elevation" + oldName, "0"));
        String source = app.getString(SOURCE_KEY_PREFIX + oldName, null);
        if (source != null) {
            editor.putString(SOURCE_KEY_PREFIX + newName, source);
        }
        editor.apply();
    }

    /** Told (on the thread that stored it, with the location's name) when a location's stored elevation changes. */
    private static final CopyOnWriteArrayList<java.util.function.Consumer<String>> sElevationListeners = new CopyOnWriteArrayList<>();

    /** Runs when a location's elevation is replaced by a better one (the server's for AWS's stand-in), off the main thread. */
    public static void addElevationListener(java.util.function.Consumer<String> listener) {
        sElevationListeners.add(listener);
    }

    /** Tells the listeners that the location's stored elevation changed. */
    public static void notifyElevationChanged(String locationName) {
        for (java.util.function.Consumer<String> listener : sElevationListeners) {
            try {
                listener.accept(locationName);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    /** Removes the old switches ("useElevation", "useTerrainData") from both preference files, so they are reset for everyone. */
    public static void removeRetiredKeys(Context context) {
        SharedPreferences settings = PreferenceManager.getDefaultSharedPreferences(context);
        SharedPreferences app = context.getSharedPreferences(SHARED_PREF, MODE_PRIVATE);
        SharedPreferences.Editor settingsEditor = null;
        SharedPreferences.Editor appEditor = null;
        for (String key : RETIRED_KEYS) {
            if (settings.contains(key)) {
                if (settingsEditor == null) settingsEditor = settings.edit();
                settingsEditor.remove(key);
            }
            if (app.contains(key)) {
                if (appEditor == null) appEditor = app.edit();
                appEditor.remove(key);
            }
        }
        if (settingsEditor != null) settingsEditor.apply();
        if (appEditor != null) appEditor.apply();
    }
}
