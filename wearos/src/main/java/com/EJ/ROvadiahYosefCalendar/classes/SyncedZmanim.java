package com.EJ.ROvadiahYosefCalendar.classes;

import com.kosherjava.zmanim.util.GeoLocation;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The weather-dependent times the phone computed for a place, as sent to the watch (path "zmanim/"). The watch has no weather
 * data of its own, so it shows these instead of computing them; the phone shows the same table while a watch that has it is out
 * of reach (the phone app's WatchZmanimSync), so both always show the same times. The same class is in the phone app.
 * <p>
 * Format: {"v":1, "lat", "lon", "elev", "tz", "days": {"yyyy-MM-dd": {"srS", "sr", "ssS", "ss", "hsr", "hss", "netz", "tz7165",
 * "r85", "s85"}}, "equinox": {"year|degrees|sunset": percent}}. Times are ISO-8601 instants (exact, as computed), null where there
 * is none. "sr" / "ss" are the listed (elevated) sunrise and sunset, "hsr" / "hss" the pair the seasonal hours use (they differ
 * with a base level; see ROZmanimCalendar).
 */
public final class SyncedZmanim {
    public static final int VERSION = 1;

    /** One date's times; any of them may be null (no such time that day). */
    public static final class Day {
        public final Instant seaLevelSunrise, sunrise, seaLevelSunset, sunset, haNetz, tzet7165;
        /**
         * When the Sun is 8.5 degrees below the horizon in the morning and in the evening (null: it doesn't get that low), the
         * limits of the Amudei Horaah dawn and nightfall. Only when {@link #has85} (tables sent before they were added lack them).
         */
        public final Instant sunriseAt85, sunsetAt85;
        public final boolean has85;
        /**
         * The sunrise and sunset the seasonal hours use (with a base level, one base at both ends). Only when {@link #hasHours}
         * (tables sent before they were added lack them: then the hours use sunrise and sunset).
         */
        public final Instant hoursSunrise, hoursSunset;
        public final boolean hasHours;

        Day(JSONObject j) {
            seaLevelSunrise = instant(j, "srS");
            sunrise = instant(j, "sr");
            seaLevelSunset = instant(j, "ssS");
            sunset = instant(j, "ss");
            haNetz = instant(j, "netz");
            tzet7165 = instant(j, "tz7165");
            has85 = j.has("r85") && j.has("s85");
            sunriseAt85 = instant(j, "r85");
            sunsetAt85 = instant(j, "s85");
            hasHours = j.has("hsr") && j.has("hss");
            hoursSunrise = instant(j, "hsr");
            hoursSunset = instant(j, "hss");
        }

        private static Instant instant(JSONObject j, String key) {
            return !j.has(key) || j.isNull(key) ? null : Instant.parse(j.optString(key));
        }
    }

    private final double lat, lon, elev;
    private final String zone;
    private final Map<String, Day> days = new HashMap<>();
    private final Map<String, Double> equinox = new HashMap<>();

    private SyncedZmanim(JSONObject j) throws JSONException {
        lat = j.getDouble("lat");
        lon = j.getDouble("lon");
        elev = j.getDouble("elev");
        zone = j.getString("tz");
        JSONObject d = j.getJSONObject("days");
        for (Iterator<String> it = d.keys(); it.hasNext(); ) {
            String k = it.next();
            days.put(k, new Day(d.getJSONObject(k)));
        }
        JSONObject e = j.optJSONObject("equinox");
        if (e != null) {
            for (Iterator<String> it = e.keys(); it.hasNext(); ) {
                String k = it.next();
                equinox.put(k, e.getDouble(k));
            }
        }
    }

    /** The preference the watch keeps the last table in. */
    public static final String PREF = "syncedZmanim";

    private static final Map<String, String> lastJson = new HashMap<>();
    private static final Map<String, SyncedZmanim> lastParsed = new HashMap<>();

    /** The table kept in the preferences for the phone's place (parsed once per message), or null. */
    public static SyncedZmanim from(android.content.SharedPreferences prefs) {
        return from(prefs, PREF);
    }

    /**
     * The table kept for this place: the phone's, or the one the phone sent for the watch's own place
     * ({@link DeviceLocation#PREF_TABLE}); null when neither is for it.
     */
    public static SyncedZmanim forPlace(android.content.SharedPreferences prefs, GeoLocation g) {
        SyncedZmanim s = from(prefs, PREF);
        if (s != null && s.matches(g)) return s;
        s = from(prefs, DeviceLocation.PREF_TABLE);
        return s != null && s.matches(g) ? s : null;
    }

    private static synchronized SyncedZmanim from(android.content.SharedPreferences prefs, String key) {
        String json = prefs == null ? null : prefs.getString(key, null);
        if (json == null || !json.equals(lastJson.get(key))) {
            lastJson.put(key, json);
            lastParsed.put(key, parse(json));
        }
        return lastParsed.get(key);
    }

    /** The table in a message, or null when it is missing, unreadable or of another version. */
    public static SyncedZmanim parse(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            JSONObject j = new JSONObject(json);
            return j.optInt("v") == VERSION ? new SyncedZmanim(j) : null;
        } catch (JSONException e) {
            return null;
        }
    }

    /** Whether the table was computed for this place (the same coordinates, elevation and time zone). */
    public boolean matches(GeoLocation g) {
        return g != null && Math.abs(g.getLatitude() - lat) < 1e-6 && Math.abs(g.getLongitude() - lon) < 1e-6
                && Math.abs(g.getElevation() - elev) < 0.5 && g.getZoneId() != null && zone.equals(g.getZoneId().getId());
    }

    /** Whether the table was computed for these coordinates. */
    public boolean isAt(double latitude, double longitude) {
        return Math.abs(latitude - lat) < 1e-6 && Math.abs(longitude - lon) < 1e-6;
    }

    /** The elevation the table was computed with (m). */
    public double elevation() {
        return elev;
    }

    /** The date's times, or null when the table doesn't cover it. */
    public Day day(LocalDate date) {
        return date == null ? null : days.get(date.toString());
    }

    /** The equinox percentage of a seasonal hour for a dip (see ROZmanimCalendar), or null when the table doesn't have it. */
    public Double equinox(int year, double degrees, boolean sunset) {
        return equinox.get(equinoxKey(year, degrees, sunset));
    }

    public static String equinoxKey(int year, double degrees, boolean sunset) {
        return year + "|" + degrees + "|" + sunset;
    }
}
