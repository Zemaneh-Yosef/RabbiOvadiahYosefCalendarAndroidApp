package com.ej.rovadiahyosefcalendar.classes;

import static android.Manifest.permission.ACCESS_BACKGROUND_LOCATION;
import static android.Manifest.permission.ACCESS_COARSE_LOCATION;
import static android.Manifest.permission.ACCESS_FINE_LOCATION;
import static android.content.pm.PackageManager.PERMISSION_GRANTED;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.SHARED_PREF;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sCurrentLocationName;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sCurrentTimeZoneID;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sLatitude;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sLongitude;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.NetworkOnMainThreadException;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.preference.PreferenceManager;

import com.ej.rovadiahyosefcalendar.R;
import com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity;
import com.kosherjava.zmanim.util.GeoLocation;

import net.iakovlev.timeshape.TimeZoneEngine;


import java.io.IOException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public class LocationResolver {

    public interface EngineInitializationCallback {
        void onInitialized();
    }
    private static final List<EngineInitializationCallback> callbacks = new ArrayList<>();
    public static TimeZoneEngine ENGINE = null;
    private static final ExecutorService GEOCODER_EXECUTOR = Executors.newSingleThreadExecutor();
    private static boolean sTimeZoneEngineHasBeenInitialized = false;
    private final Context mContext;
    private final Activity mActivity;
    private final Geocoder mGeocoder;
    private final SharedPreferences mSharedPreferences;
    private String mLocationName;
    private double mLatitude;
    private double mLongitude;
    private double mElevation;
    private ZoneId mTimeZone = ZoneId.systemDefault();
    private boolean hasShownToast;

    public LocationResolver(Context context, Activity activity) {
        mContext = context;
        mActivity = activity;
        mGeocoder = new Geocoder(mContext, context
                .getResources()
                .getConfiguration()
                .getLocales()
                .get(0));
        mSharedPreferences = mContext.getSharedPreferences(SHARED_PREF, Context.MODE_PRIVATE);
    }

    /**
     * This method gets the device's latitude and longitude. It will ask for permission
     * if we do not have it, and it will alert the user if location services is disabled.
     * <p>
     * As of Android 11 (API 30) there is a more accurate way of getting the current location of the
     * device, however, the process is slower as it needs to actually make a call to the GPS service
     * if the location has not been updated recently.
     * <p>
     * I originally wanted to just allow users to use a zip code to find their location, but I noticed that it also takes into account any address.
     * The old keys for shared preferences are still there as zipcodes because I did not want to change them and undo the work the users have done.
     */
    public void acquireLatitudeAndLongitude(Consumer<Location> consumer) {
        if (mSharedPreferences.getBoolean("useAdvanced", false)) {
            sCurrentLocationName = mSharedPreferences.getString("advancedLN", "");
            try {
                sLatitude = Double.parseDouble(mSharedPreferences.getString("advancedLat", "0.0"));
                sLongitude = Double.parseDouble(mSharedPreferences.getString("advancedLong", "0.0"));
            } catch (NumberFormatException e) {
                sLatitude = 0.0;
                sLongitude = 0.0;
            }
        } else if (mSharedPreferences.getBoolean("useLocation1", false)) {
            sCurrentLocationName = mSharedPreferences.getString("location1", "");
            sLatitude = Double.longBitsToDouble(mSharedPreferences.getLong("location1Lat", 0));
            sLongitude = Double.longBitsToDouble(mSharedPreferences.getLong("location1Long", 0));
        } else if (mSharedPreferences.getBoolean("useLocation2", false)) {
            sCurrentLocationName = mSharedPreferences.getString("location2", "");
            sLatitude = Double.longBitsToDouble(mSharedPreferences.getLong("location2Lat", 0));
            sLongitude = Double.longBitsToDouble(mSharedPreferences.getLong("location2Long", 0));
        } else if (mSharedPreferences.getBoolean("useLocation3", false)) {
            sCurrentLocationName = mSharedPreferences.getString("location3", "");
            sLatitude = Double.longBitsToDouble(mSharedPreferences.getLong("location3Lat", 0));
            sLongitude = Double.longBitsToDouble(mSharedPreferences.getLong("location3Long", 0));
        } else if (mSharedPreferences.getBoolean("useLocation4", false)) {
            sCurrentLocationName = mSharedPreferences.getString("location4", "");
            sLatitude = Double.longBitsToDouble(mSharedPreferences.getLong("location4Lat", 0));
            sLongitude = Double.longBitsToDouble(mSharedPreferences.getLong("location4Long", 0));
        } else if (mSharedPreferences.getBoolean("useLocation5", false)) {
            sCurrentLocationName = mSharedPreferences.getString("location5", "");
            sLatitude = Double.longBitsToDouble(mSharedPreferences.getLong("location5Lat", 0));
            sLongitude = Double.longBitsToDouble(mSharedPreferences.getLong("location5Long", 0));
        } else if (mSharedPreferences.getBoolean("useZipcode", false)) {
            getLatitudeAndLongitudeFromSearchQuery();
        } else {
            if (ActivityCompat.checkSelfPermission(mContext, ACCESS_FINE_LOCATION) != PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(mContext, ACCESS_COARSE_LOCATION) != PERMISSION_GRANTED) {
                if (mActivity != null) {
                    ActivityCompat.requestPermissions(mActivity, new String[]{ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION}, 1);
                }
            } else {
                LocationManager locationManager = (LocationManager) mContext.getSystemService(Context.LOCATION_SERVICE);
                if (locationManager != null) {
                    if (!locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) && !locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) && !hasShownToast) {
                        Toast.makeText(mContext, mContext.getString(R.string.please_enable_gps), Toast.LENGTH_SHORT).show();
                        hasShownToast = true;
                    }
                    // As of now, we make two requests and the GPS, which is usually more accurate, takes longer to respond. For now, this results in the UI being updated twice with the more accurate GPS location. Maybe only update the UI if the GPS is more accurate?
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        if (locationManager.getAllProviders().contains(LocationManager.NETWORK_PROVIDER)) {
                            locationManager.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, Runnable::run, location -> consumer.accept(steady(location)));
                        }
                        if (locationManager.getAllProviders().contains(LocationManager.GPS_PROVIDER)) {
                            locationManager.getCurrentLocation(LocationManager.GPS_PROVIDER, null, Runnable::run, location -> consumer.accept(steady(location)));
                        }
                    } else {
                        if (locationManager.getAllProviders().contains(LocationManager.GPS_PROVIDER)) {
                            Location location = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);//location might be old
                            if (location == null) {
                                if (locationManager.getAllProviders().contains(LocationManager.NETWORK_PROVIDER)) {
                                    location = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                                }
                            }
                            location = steady(location);
                            if (location != null) {
                                sLatitude = location.getLatitude();
                                sLongitude = location.getLongitude();
                            }
                        }
                    }
                }
            }
        }
        resolveCurrentLocationName();
    }

    /**
     * Resolves the current location name to be a latitude and longitude if the current location name is empty
     * @see MainFragmentManagerActivity#sCurrentLocationName
     */
    public void resolveCurrentLocationName() {
        getFullLocationName(true, locationName -> {
            if (locationName != null && !locationName.isEmpty()) {
                sCurrentLocationName = locationName;
            } else {
                String lat = String.format(mContext
                        .getResources()
                        .getConfiguration()
                        .getLocales()
                        .get(0), "%.3f", sLatitude);
                String longitude = String.format(mContext
                        .getResources()
                        .getConfiguration()
                        .getLocales()
                        .get(0), "%.3f", sLongitude);

                sCurrentLocationName = "Lat: " + lat + ", Long: " + longitude;
            }
            mSharedPreferences.edit().putString("name", sCurrentLocationName).apply();
        });
    }

    public void getFullLocationName(boolean postalCode, @NonNull LocationNameCallback callback) {
        String advancedLocationName = mSharedPreferences.getString("advancedLN", "");
        if (mSharedPreferences.getBoolean("useAdvanced", false) && !advancedLocationName.isEmpty()) {// the advanced elevation is saved under this name, so do not replace it
            new Handler(Looper.getMainLooper()).post(() -> callback.onResult(advancedLocationName));
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mGeocoder.getFromLocation(sLatitude, sLongitude, resultCount(), new Geocoder.GeocodeListener() {
                @Override
                public void onGeocode(@NonNull List<Address> addresses) {
                    String result = buildLocationString(addresses, postalCode);
                    callback.onResult(result);
                }

                @Override
                public void onError(@Nullable String errorMessage) {
                    callback.onResult(null);
                }
            });
        } else { // older versions
             GEOCODER_EXECUTOR.execute(() -> {
                String result = null;
                try {
                    List<Address> addresses = mGeocoder.getFromLocation(sLatitude, sLongitude, resultCount());
                    result = buildLocationString(addresses, postalCode);
                } catch (IOException ignored) {}

                String finalResult = result;
                new Handler(Looper.getMainLooper()).post(() -> callback.onResult(finalResult)
                );
            });
        }
    }

    public void getFullLocationName(double latitude, double longitude, boolean postalCode, @NonNull LocationNameCallback callback) {
        mLatitude = latitude;
        mLongitude = longitude;
        mLocationName = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mGeocoder.getFromLocation(latitude, longitude, resultCount(), new Geocoder.GeocodeListener() {
                @Override
                public void onGeocode(@NonNull List<Address> addresses) {
                    mLocationName = buildLocationString(addresses, postalCode);
                    callback.onResult(mLocationName);
                }

                @Override
                public void onError(@Nullable String errorMessage) {
                    callback.onResult(null);
                }
            });
        } else { // older versions
            GEOCODER_EXECUTOR.execute(() -> {
                try {
                    List<Address> addresses = mGeocoder.getFromLocation(latitude, longitude, resultCount());
                    mLocationName = buildLocationString(addresses, postalCode);
                } catch (IOException ignored) {}

                new Handler(Looper.getMainLooper()).post(() -> callback.onResult(mLocationName));
            });
        }
    }

    /** How many results to ask the Geocoder for: in Hebrew the first ones are streets with English names, the Hebrew names come in the place-level results after them. */
    private int resultCount() {
        return Utils.isLocaleHebrew(mContext) ? 25 : 1;
    }

    /**
     * One part of the name (the city, the state...): in Hebrew, the first result that has it in Hebrew, since Google often only
     * has a place's Hebrew name in the results for the place itself, not its streets; otherwise, or if none has, the first result's.
     */
    private String namePart(@NonNull List<Address> addresses, @NonNull java.util.function.Function<Address, String> part) {
        if (Utils.isLocaleHebrew(mContext)) {
            for (Address address : addresses) {
                String value = part.apply(address);
                if (value != null && isHebrew(value)) {
                    return value;
                }
            }
        }
        return part.apply(addresses.get(0));
    }

    private static boolean isHebrew(@NonNull String text) {
        return text.codePoints().anyMatch(c -> Character.UnicodeBlock.of(c) == Character.UnicodeBlock.HEBREW);
    }

    @Nullable
    private String buildLocationString(@Nullable List<Address> addresses, boolean postalCode) {
        if (addresses == null || addresses.isEmpty()) return null;

        StringBuilder result = new StringBuilder();
        Address address = addresses.get(0);
        String country = namePart(addresses, Address::getCountryName);

        String featureName = address.getFeatureName();
        if (featureName != null && Utils.isLocaleHebrew(mContext) && !isHebrew(featureName)) {
            featureName = null;// a place name only in English
        }
        if (featureName != null
                && !featureName.matches("^[0-9-]*$")
                && (address.getAddressLine(0) == null || !address.getAddressLine(0).startsWith(featureName))
                && !featureName.equals(country)) {
            result.append(featureName).append(", ");
        }

        String city = namePart(addresses, Address::getLocality);
        if (city != null && (featureName == null || !featureName.equals(city))) {
            result.append(city).append(", ");
        }

        String county = namePart(addresses, Address::getSubAdminArea);
        if (county != null && (city == null || !county.contains(city))) {
            // County city check made for Los Angeles, that has a county of "Los Angeles County"
            result.append(county).append(", ");
        }

        String state = namePart(addresses, Address::getAdminArea);
        if (state != null && (city == null || !state.contains(city)) && (!state.equals(county))) {
            // State city check made for Jerusalem, that has a county of "Jerusalem"
            // County equals check to account Rio De Janeiro
            result.append(state);
        }

        if (result.toString().endsWith(", ")) {
            result.deleteCharAt(result.length() - 1);
            result.deleteCharAt(result.length() - 1);
        }

        if ((city == null && state == null) || (featureName != null && featureName.equals(country))) {
            if (featureName != null && featureName.equals(country)) {
                result.append(", ");
            }
            result.append(country);
        }

        if (result.toString().endsWith(", ")) {
            result.deleteCharAt(result.length() - 2);
        }

        if (postalCode) {
            String postalCodeNum = address.getPostalCode();
            if (postalCodeNum != null) {
                result.append(" (").append(postalCodeNum).append(")");
            }
        }

        String name = result.toString().trim();
        if (Utils.isLocaleHebrew(mContext)) {
            ElevationSetting.copyToNewName(mSharedPreferences, oldHebrewLocationName(addresses.subList(0, Math.min(5, addresses.size()))), name);
        }
        return name;
    }

    /** The Hebrew name as it was built before it matched the English one (city and state of the last Hebrew result of the first 5), which saved elevations are still stored under. */
    private static String oldHebrewLocationName(@NonNull List<Address> addresses) {
        Address address = null;
        for (Address add : addresses) {
            if (add.getLocale().getDisplayLanguage(Locale.US).equals("Hebrew")) {
                address = add;
            }
        }
        StringBuilder result = new StringBuilder();
        String city = address != null ? address.getLocality() : null;
        if (city != null) {
            result.append(city).append(", ");
        }
        String state = address != null ? address.getAdminArea() : null;
        if (state != null) {
            result.append(state);
        }
        if (result.toString().endsWith(", ")) {
            result.deleteCharAt(result.length() - 2);
        }
        if (city == null && state == null) {
            result.append(address != null ? address.getCountryName() : null);
        }
        return result.toString().trim();
    }

    /**
     * This method uses the Geocoder class to get a latitude and longitude coordinate from the user
     * specified zip code/area.
     *
     * @see Geocoder
     */
    public void getLatitudeAndLongitudeFromSearchQuery() {
        String zipcode = mSharedPreferences.getString("Zipcode", "");
        if (zipcode.equals(mSharedPreferences.getString("oldZipcode", "None"))) {
            getOldSearchLocation();
            return;
        } else {// new zipcode input, remove the old timezone
            mSharedPreferences.edit().remove("savedZipcodeTimezone" + mSharedPreferences.getString("oldZipcode", "")).apply();
        }
        List<Address> address = null;
        try {
            address = mGeocoder.getFromLocationName(zipcode, 1);
        } catch (IOException e) {
            e.printStackTrace();
        }
        if ((address != null ? address.size() : 0) > 0) {
            Address first = address.get(0);
            sLatitude = first.getLatitude();
            sLongitude = first.getLongitude();
            getFullLocationName(true, locationName -> {
                if (locationName != null) {
                    sCurrentLocationName = locationName;
                }
                mLocationName = sCurrentLocationName;
                mLatitude = sLatitude;
                mLongitude = sLongitude;
                mSharedPreferences.edit()
                        .putString("oldZipcode", zipcode)
                        .putString("oldLocationName", sCurrentLocationName)
                        .putLong("oldLat", Double.doubleToRawLongBits(sLatitude))
                        .putLong("oldLong", Double.doubleToRawLongBits(sLongitude))
                        .apply();
            });
        } else {
            mSharedPreferences.edit().putString("Zipcode", mSharedPreferences.getString("oldZipcode", "None")).apply();
            new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(mContext, R.string.error, Toast.LENGTH_SHORT).show());
            getOldSearchLocation();
        }
    }

    /**
     * This method retrieves the old location data from the device's storage if it has already been
     * setup beforehand.
     *
     * @see #getLatitudeAndLongitudeFromSearchQuery()
     */
    public void getOldSearchLocation() {
        sCurrentLocationName = mSharedPreferences.getString("oldLocationName", "");
        mLocationName = sCurrentLocationName;
        double oldLat = Double.longBitsToDouble(mSharedPreferences.getLong("oldLat", 0));
        double oldLong = Double.longBitsToDouble(mSharedPreferences.getLong("oldLong", 0));

        if (oldLat != 0 && oldLong != 0) {
            sLatitude = oldLat;
            sLongitude = oldLong;
        }
        mLatitude = sLatitude;
        mLongitude = sLongitude;
    }

    /**
     * Async method to initialize the TimeZoneEngine and let all callbacks know it has been initialized.
     * @param callback to run after the engine has been initialized. Should not be null.
     */
    public static void getTimeshapeEngineAsync(EngineInitializationCallback callback) {
        if (ENGINE != null) {
            callback.onInitialized();
            return;
        }

        synchronized (callbacks) {
            callbacks.add(callback);
        }

        if (!sTimeZoneEngineHasBeenInitialized) {
            sTimeZoneEngineHasBeenInitialized = true;
            new Thread(() -> {
                try {
                    ENGINE = TimeZoneEngine.initialize();
                } catch (Throwable t) {
                    t.printStackTrace();
                    sTimeZoneEngineHasBeenInitialized = false; // allow a retry
                }

                // Notify all listeners once initialization is complete
                synchronized (callbacks) {
                    for (EngineInitializationCallback cb : callbacks) {
                        cb.onInitialized();
                    }
                    callbacks.clear();
                }
            }).start();
        }
    }

    /**
     * Returns the TimeZoneEngine object. It is by default null until it is initialized.
     * @return The TimeZoneEngine or null if it has not been initialized.
     */
    @Nullable
    public static TimeZoneEngine getTimeshapeEngine() {
        return ENGINE;
    }

    /**
     * This method will try to find the timezone of the location set. It uses the TimeZoneMap to get the current timezone ID when using a zipcode
     */
    public void setTimeZoneID() {
        if (mSharedPreferences.getBoolean("useAdvanced", false)) {
            mTimeZone = ZoneId.of(mSharedPreferences.getString("advancedTimezone", TimeZone.getDefault().getID()));
        } else if (mSharedPreferences.getBoolean("useLocation1", false)) {
            mTimeZone = ZoneId.of(mSharedPreferences.getString("location1Timezone", TimeZone.getDefault().getID()));
        } else if (mSharedPreferences.getBoolean("useLocation2", false)) {
            mTimeZone = ZoneId.of(mSharedPreferences.getString("location2Timezone", TimeZone.getDefault().getID()));
        } else if (mSharedPreferences.getBoolean("useLocation3", false)) {
            mTimeZone = ZoneId.of(mSharedPreferences.getString("location3Timezone", TimeZone.getDefault().getID()));
        } else if (mSharedPreferences.getBoolean("useLocation4", false)) {
            mTimeZone = ZoneId.of(mSharedPreferences.getString("location4Timezone", TimeZone.getDefault().getID()));
        } else if (mSharedPreferences.getBoolean("useLocation5", false)) {
            mTimeZone = ZoneId.of(mSharedPreferences.getString("location5Timezone", TimeZone.getDefault().getID()));
        } else {
            if (mSharedPreferences.getBoolean("useZipcode", false)) {
                if (!mSharedPreferences.getString("savedZipcodeTimezone" + mSharedPreferences.getString("Zipcode", ""), "").isEmpty()) {
                    mTimeZone = ZoneId.of(mSharedPreferences.getString("savedZipcodeTimezone" + mSharedPreferences.getString("Zipcode", ""), TimeZone.getDefault().getID()));
                    sCurrentTimeZoneID = mTimeZone.getId();
                } else {// we never set a timezone for this zipcode before
                    try {
                        double latitude = sLatitude != 0.0 && sLongitude != 0.0 ? sLatitude : mLatitude;
                        double longitude = sLatitude != 0.0 && sLongitude != 0.0 ? sLongitude : mLongitude;
                        if (latitude != 0.0 && longitude != 0.0) {
                            getTimeshapeEngineAsync(() -> {
                                String zoneID = TimeZone.getDefault().getID();
                                if (getTimeshapeEngine() != null) {
                                    List<ZoneId> allZones = getTimeshapeEngine().queryAll(latitude, longitude);// first query all possible time zones in the area. There could be multiple due to border disputes
                                    if (allZones.size() > 1) {// if there are multiple
                                        for (ZoneId zone : allZones) {
                                            zoneID = zone.toString();
                                            if (zone.toString().equals(TimeZone.getDefault().getID())) {// if the zone is the device default, assumingly use that
                                                break;
                                            }
                                        }
                                    } else if (allZones.size() == 1) {// if there is only one
                                        zoneID = allZones.get(0).toString();
                                    }
                                    mTimeZone = ZoneId.of(zoneID);
                                    sCurrentTimeZoneID = mTimeZone.getId();// need to set this for the saveLocationInformation method
                                    mSharedPreferences.edit().putString("savedZipcodeTimezone" + mSharedPreferences.getString("Zipcode", ""), zoneID).apply();
                                    saveLocationInformation();// only want to use this when people search their location
                                } else {
                                    mTimeZone = ZoneId.systemDefault();
                                    sCurrentTimeZoneID = mTimeZone.getId();
                                }
                            });
                        }
                    } catch (IllegalArgumentException e) {
                        mTimeZone = ZoneId.systemDefault();
                    }
                }
            } else {// using device location
                mTimeZone = ZoneId.systemDefault();
            }
        }
        if (mTimeZone.getId().equals("Asia/Gaza") || mTimeZone.getId().equals("Asia/Hebron")) {
            mTimeZone = ZoneId.of("Asia/Jerusalem");
        }
        sCurrentTimeZoneID = mTimeZone.getId();
    }

    /**
     * Convenience method to get the timezone of a place when the user selects a place on the map. AKA advancedLocation
     */
    public void acquireTimeZoneID() {
        getTimeshapeEngineAsync(() -> {
            if (getTimeshapeEngine() != null) {
                try {
                    String zoneID = TimeZone.getDefault().getID();
                    List<ZoneId> allZones = getTimeshapeEngine().queryAll(sLatitude, sLongitude);// first query all possible time zones in the area. There could be multiple due to border disputes
                    if (allZones.size() > 1) {// if there are multiple
                        for (ZoneId zone : allZones) {
                            zoneID = zone.toString();
                            if (zone.toString().equals(TimeZone.getDefault().getID())) {// if the zone is the device default, assumingly use that
                                break;
                            }
                        }
                    } else if (allZones.size() == 1) {// if there is only one
                        zoneID = allZones.get(0).toString();
                    }
                    mTimeZone = ZoneId.of(zoneID);
                } catch (IllegalArgumentException e) {
                    mTimeZone = ZoneId.systemDefault();
                }
            } else {
                mTimeZone = ZoneId.systemDefault();
            }
            if (mTimeZone.getId().equals("Asia/Gaza") || mTimeZone.getId().equals("Asia/Hebron")) {
                mTimeZone = ZoneId.of("Asia/Jerusalem");
            }
            sCurrentTimeZoneID = mTimeZone.getId();
            mSharedPreferences.edit().putString("advancedTimezone", sCurrentTimeZoneID).apply();
        });
    }

    private void saveLocationInformation() {
        Set<String> locations = new HashSet<>();
        locations.add(mSharedPreferences.getString("location1", ""));
        locations.add(mSharedPreferences.getString("location2", ""));
        locations.add(mSharedPreferences.getString("location3", ""));
        locations.add(mSharedPreferences.getString("location4", ""));
        locations.add(mSharedPreferences.getString("location5", ""));

        if (!sCurrentLocationName.isEmpty() && !locations.contains(sCurrentLocationName)) { // if the current location is not empty and the location is not in the last 5 locations

            mSharedPreferences.edit().putString("location5", mSharedPreferences.getString("location4", ""))
                    .putLong("location5Lat", mSharedPreferences.getLong("location4Lat", 0))
                    .putLong("location5Long", mSharedPreferences.getLong("location4Long", 0))
                    .putString("location5Timezone", mSharedPreferences.getString("location4Timezone", "")).apply(); // swap location values

            mSharedPreferences.edit().putString("location4", mSharedPreferences.getString("location3", ""))
                    .putLong("location4Lat", mSharedPreferences.getLong("location3Lat", 0))
                    .putLong("location4Long", mSharedPreferences.getLong("location3Long", 0))
                    .putString("location4Timezone", mSharedPreferences.getString("location3Timezone", "")).apply(); // swap location values

            mSharedPreferences.edit().putString("location3", mSharedPreferences.getString("location2", ""))
                    .putLong("location3Lat", mSharedPreferences.getLong("location2Lat", 0))
                    .putLong("location3Long", mSharedPreferences.getLong("location2Long", 0))
                    .putString("location3Timezone", mSharedPreferences.getString("location2Timezone", "")).apply(); // swap location values

            mSharedPreferences.edit().putString("location2", mSharedPreferences.getString("location1", ""))
                    .putLong("location2Lat", mSharedPreferences.getLong("location1Lat", 0))
                    .putLong("location2Long", mSharedPreferences.getLong("location1Long", 0))
                    .putString("location2Timezone", mSharedPreferences.getString("location1Timezone", "")).apply(); // swap location values

            mSharedPreferences.edit().putString("location1", sCurrentLocationName)
                    .putLong("location1Lat", Double.doubleToRawLongBits(sLatitude))
                    .putLong("location1Long", Double.doubleToRawLongBits(sLongitude))
                    .putString("location1Timezone", sCurrentTimeZoneID).apply(); // save the current location last and we will get the elevation later
        }
    }

    /**
     * Resolves the ground elevation of the current location from the ROYZmanim refraction server (hanetz.royzmanim.com): the
     * height of its terrain at the point, the same terrain its horizons and the sunrise and sunset base levels are computed from.
     * When the server has no answer, the AWS Terrain Tiles stand in: stored as temporary ({@link ElevationSetting#SOURCE_AWS}),
     * used at once, and replaced when the server answers on a later lookup ({@link #refreshTemporaryElevation}). When neither
     * answers nothing is stored, so the lookup is tried again next time. Must run off the main UI thread (network); any code
     * to run after it in the background goes in the second parameter, UI code (run on the handler's looper) in the third.
     * @param handler a Handler object with the main ui thread as the main looper.
     * @param codeToRunInBackground a Runnable piece of code that needs to be ran after the web call, or null if not needed.
     * @param codeToRunOnMainThread a Runnable piece of code that also needs to be ran after the web call. I believe it can also be null if not desired.
     */
    public void getElevationFromWebService(Handler handler, Runnable codeToRunInBackground, Runnable codeToRunOnMainThread) {
        lookUpAndStoreElevation();
        runAfterElevation(handler, codeToRunInBackground, codeToRunOnMainThread);
    }

    /** Temporary (AWS) elevations, by location name: when the server is next worth asking (epoch ms). */
    private static final java.util.concurrent.ConcurrentHashMap<String, Long> sTemporaryElevationNextTry = new java.util.concurrent.ConcurrentHashMap<>();
    /** Retries scheduled at the time the server said its tile would be ready, by location name (so far, this run). */
    private static final java.util.concurrent.ConcurrentHashMap<String, Integer> sScheduledElevationRetries = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ScheduledExecutorService sElevationRetryExecutor =
            Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "elevation-retry"); t.setDaemon(true); return t; });
    /** Without a word from the server (unreachable, or no tile), how long until it is asked again. */
    private static final long TEMPORARY_ELEVATION_RETRY_MS = 10 * 60 * 1000L;
    /** At most this many retries are scheduled per location from the server's estimates (a run of re-estimates stops). */
    private static final int MAX_SCHEDULED_ELEVATION_RETRIES = 20;

    /**
     * When the current location's stored elevation is AWS's stand-in, asks the refraction server again in the background (no
     * sooner than it said its tile would be ready, else every ten minutes) and stores its answer: the screens showing the
     * location then recompute ({@link ElevationSetting#notifyElevationChanged}). Returns at once.
     */
    public void refreshTemporaryElevation() {
        String locationName = currentElevationLocationName();
        if (!ElevationSetting.hasTemporaryElevation(mSharedPreferences, locationName)) {
            return;
        }
        Long next = sTemporaryElevationNextTry.get(locationName);
        if (next != null && System.currentTimeMillis() < next) {
            return;
        }
        double[] at = elevationCoordinates();
        sTemporaryElevationNextTry.put(locationName, System.currentTimeMillis() + TEMPORARY_ELEVATION_RETRY_MS);// no second try meanwhile
        new Thread(() -> lookUpAndStoreElevation(locationName, at[0], at[1]), "elevation-refresh").start();
    }

    private String currentElevationLocationName() {
        return mLocationName != null && !mLocationName.isEmpty() ? mLocationName : sCurrentLocationName;
    }

    private double[] elevationCoordinates() {
        boolean useResolvedLocation = mLatitude != 0 || mLongitude != 0;
        return new double[]{useResolvedLocation ? mLatitude : sLatitude, useResolvedLocation ? mLongitude : sLongitude};
    }

    /** The lookup for the current location (blocking). */
    private void lookUpAndStoreElevation() {
        double[] at = elevationCoordinates();
        lookUpAndStoreElevation(currentElevationLocationName(), at[0], at[1]);
    }

    /**
     * The lookup itself (blocking): the server's ground height, else AWS's as temporary, else nothing stored. When the server
     * said it is making the tile (503 "computing"), when it expects to be done is kept for the elevation screen, and the
     * server is asked again then.
     */
    private void lookUpAndStoreElevation(String locationName, double latitude, double longitude) {
        com.ej.rovadiahyosefcalendar.classes.netz.TerrainTiles.Ground ground = null;
        try {
            com.ej.rovadiahyosefcalendar.classes.netz.TerrainTiles tiles = new com.ej.rovadiahyosefcalendar.classes.netz.TerrainTiles(mContext.getCacheDir(),
                    com.ej.rovadiahyosefcalendar.classes.royzmanim.RefractionRepository.REFRACTION_SERVER);
            ground = tiles.ground(latitude, longitude);
            Boolean reached = tiles.getServerReached();
            if (reached != null) {// while the server can't be reached, the elevation setting falls back to its old default
                ElevationSetting.reportServerReachable(reached);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (ground == null || !Double.isFinite(ground.getMetres())) {
            return;// neither answered: nothing is stored (not even a zero), so the next resolution asks again
        }
        if (!ground.getFromServer() && ElevationSetting.hasElevation(mSharedPreferences, locationName)) {
            return;// never replace the server's (or the user's) height with AWS's
        }
        double meters = Math.max(0, Math.round(ground.getMetres() * 100) / 100.0);
        // a height already in use (AWS's stand-in, or one from before the source was kept) that this one replaces
        String before = mSharedPreferences.contains("elevation" + locationName) ? mSharedPreferences.getString("elevation" + locationName, null) : null;
        SharedPreferences.Editor editor = mSharedPreferences.edit();
        ElevationSetting.putElevation(editor, locationName, String.valueOf(meters),
                ground.getFromServer() ? ElevationSetting.SOURCE_SERVER : ElevationSetting.SOURCE_AWS);
        Integer eta = ground.getServerEtaS();
        if (ground.getFromServer() || eta == null) {
            editor.remove(ElevationSetting.READY_AT_KEY_PREFIX + locationName);
        } else {
            editor.putLong(ElevationSetting.READY_AT_KEY_PREFIX + locationName, System.currentTimeMillis() + eta * 1000L);
        }
        editor.apply();
        if (ground.getFromServer()) {
            sTemporaryElevationNextTry.remove(locationName);
            sScheduledElevationRetries.remove(locationName);
        } else {
            scheduleElevationRetry(locationName, latitude, longitude, ground.getRetryAfterS());
        }
        if (before != null && Utils.parseDoubleOrDefault(before, Double.NaN) != meters) {
            ElevationSetting.notifyElevationChanged(locationName);// the screens showing it recompute their times
        }
    }

    /**
     * After AWS stood in: when the server said it is making the tile, it is asked again at the time it gave (retryAfterS; it
     * keeps making the tile meanwhile); otherwise only on a later resolution, after ten minutes.
     */
    private void scheduleElevationRetry(String locationName, double latitude, double longitude, Integer retryAfterS) {
        if (retryAfterS == null) {
            sTemporaryElevationNextTry.put(locationName, System.currentTimeMillis() + TEMPORARY_ELEVATION_RETRY_MS);
            return;
        }
        int count = sScheduledElevationRetries.merge(locationName, 1, Integer::sum);
        long delayMs = Math.max(3, Math.min(600, retryAfterS)) * 1000L;
        sTemporaryElevationNextTry.put(locationName, System.currentTimeMillis() + delayMs);
        if (count > MAX_SCHEDULED_ELEVATION_RETRIES) {
            return;// left to the next resolutions
        }
        sElevationRetryExecutor.schedule(() -> {
            if (ElevationSetting.hasTemporaryElevation(mSharedPreferences, locationName)) {
                lookUpAndStoreElevation(locationName, latitude, longitude);
            }
        }, delayMs, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    /** What getElevationFromWebService runs once the elevation is stored. */
    private static void runAfterElevation(Handler handler, Runnable codeToRunInBackground, Runnable codeToRunOnMainThread) {
        if (codeToRunInBackground != null) {
            try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
                Future<?> future = executor.submit(codeToRunInBackground);  // Submit codeToRunInBackground and get a Future
                // Wait for codeToRunInBackground to complete
                executor.execute(() -> {
                    try {
                        future.get();  // This will block until codeToRunInBackground finishes

                        // Now post codeToRunOnMainThread to the main thread
                        handler.post(codeToRunOnMainThread);

                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
            }
        } else {
            // If codeToRunInBackground is null, just run codeToRunOnMainThread on the main thread
            handler.post(codeToRunOnMainThread);
        }
    }

    /**
     * This method will attempt to get the current location of the device as a GeoLocation object. If the user set a location via the advanced
     * location or a zipcode, it will use that instead and it will not request the device's location.
     * <p> 
     * NOTE: As of Android 10, we can only request the device's location if it is being called by a Service, BroadcastReceiver, or some service 
     * that is in the Foreground. All other requests while the app is not in the foreground will silently fail as Android will log a warning and 
     * not request the location, resulting in the consumer method not being called. Therefore, use the isForWidget parameter to determine if the
     * request is being made by a widget or any other UI element that is not in the foreground.
     * @param consumer the block of code to run when the location is retrieved
     * @param isForWidget if the request is being made by a widget or not
     * @return a GeoLocation object containing the current location
     */
    public GeoLocation getRealtimeNotificationData(Consumer<Location> consumer, boolean isForWidget) {
        if (mSharedPreferences.getBoolean("useAdvanced", false)) {
            mLocationName = mSharedPreferences.getString("advancedLN", "");
            mLatitude = Utils.parseDoubleOrDefault(mSharedPreferences.getString("advancedLat", "0"), 0);
            mLongitude = Utils.parseDoubleOrDefault(mSharedPreferences.getString("advancedLong", "0"), 0);
            setElevationFromSP();
            setTimeZoneID();
            return new GeoLocation(mLocationName, mLatitude, mLongitude, mElevation, mTimeZone);
        } else if (mSharedPreferences.getBoolean("useLocation1", false)) {
            mLocationName = mSharedPreferences.getString("location1", "");
            mLatitude = Double.longBitsToDouble(mSharedPreferences.getLong("location1Lat", 0));
            mLongitude = Double.longBitsToDouble(mSharedPreferences.getLong("location1Long", 0));
            setElevationFromSP();
            setTimeZoneID();
            return new GeoLocation(mLocationName, mLatitude, mLongitude, mElevation, mTimeZone);
        } else if (mSharedPreferences.getBoolean("useLocation2", false)) {
            mLocationName = mSharedPreferences.getString("location2", "");
            mLatitude = Double.longBitsToDouble(mSharedPreferences.getLong("location2Lat", 0));
            mLongitude = Double.longBitsToDouble(mSharedPreferences.getLong("location2Long", 0));
            setElevationFromSP();
            setTimeZoneID();
            return new GeoLocation(mLocationName, mLatitude, mLongitude, mElevation, mTimeZone);
        } else if (mSharedPreferences.getBoolean("useLocation3", false)) {
            mLocationName = mSharedPreferences.getString("location3", "");
            mLatitude = Double.longBitsToDouble(mSharedPreferences.getLong("location3Lat", 0));
            mLongitude = Double.longBitsToDouble(mSharedPreferences.getLong("location3Long", 0));
            setElevationFromSP();
            setTimeZoneID();
            return new GeoLocation(mLocationName, mLatitude, mLongitude, mElevation, mTimeZone);
        } else if (mSharedPreferences.getBoolean("useLocation4", false)) {
            mLocationName = mSharedPreferences.getString("location4", "");
            mLatitude = Double.longBitsToDouble(mSharedPreferences.getLong("location4Lat", 0));
            mLongitude = Double.longBitsToDouble(mSharedPreferences.getLong("location4Long", 0));
            setElevationFromSP();
            setTimeZoneID();
            return new GeoLocation(mLocationName, mLatitude, mLongitude, mElevation, mTimeZone);
        } else if (mSharedPreferences.getBoolean("useLocation5", false)) {
            mLocationName = mSharedPreferences.getString("location5", "");
            mLatitude = Double.longBitsToDouble(mSharedPreferences.getLong("location5Lat", 0));
            mLongitude = Double.longBitsToDouble(mSharedPreferences.getLong("location5Long", 0));
            setElevationFromSP();
            setTimeZoneID();
            return new GeoLocation(mLocationName, mLatitude, mLongitude, mElevation, mTimeZone);
        }
        if (mSharedPreferences.getBoolean("useZipcode", false)) {
            mLocationName = mSharedPreferences.getString("oldLocationName", "");
            double oldLat = Double.longBitsToDouble(mSharedPreferences.getLong("oldLat", 0));
            double oldLong = Double.longBitsToDouble(mSharedPreferences.getLong("oldLong", 0));

            if (oldLat != 0 && oldLong != 0) {
                mLatitude = oldLat;
                mLongitude = oldLong;
            }
            setElevationFromSP();
            setTimeZoneID();
            return new GeoLocation(mLocationName, mLatitude, mLongitude, mElevation, mTimeZone);
        } else {// we are using the devices location
            if (ActivityCompat.checkSelfPermission(mContext, ACCESS_BACKGROUND_LOCATION) != PERMISSION_GRANTED || isForWidget) {
                return getLastKnownGeoLocation();
            } else {// this code can only run in a service, broadcast receiver, or some other service that is in the foreground. Widgets can't use this while the app is not in the foreground
                LocationManager locationManager = (LocationManager) mContext.getSystemService(Context.LOCATION_SERVICE);
                boolean askedForLocation = false;
                if (locationManager != null && consumer != null) {
                    List<String> providers = locationManager.getAllProviders();
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        AtomicInteger pendingRequests = new AtomicInteger((providers.contains(LocationManager.NETWORK_PROVIDER) ? 1 : 0) + (providers.contains(LocationManager.GPS_PROVIDER) ? 1 : 0));
                        AtomicBoolean forwarded = new AtomicBoolean();
                        Consumer<Location> firstFix = location -> {
                            if ((location != null || pendingRequests.decrementAndGet() == 0) && forwarded.compareAndSet(false, true)) {
                                consumer.accept(steady(location));// a null only once every provider has answered
                            }
                        };
                        if (providers.contains(LocationManager.NETWORK_PROVIDER)) {
                            locationManager.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, Runnable::run, firstFix);
                            askedForLocation = true;
                        }
                        if (providers.contains(LocationManager.GPS_PROVIDER)) {
                            locationManager.getCurrentLocation(LocationManager.GPS_PROVIDER, null, Runnable::run, firstFix);
                            askedForLocation = true;
                        }
                    } else {
                        if (providers.contains(LocationManager.GPS_PROVIDER)) {
                            Location location = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);//location might be old
                            if (location == null) {
                                if (providers.contains(LocationManager.NETWORK_PROVIDER)) {
                                    location = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                                }
                            }
                            location = steady(location);
                            if (location != null) {
                                mLatitude = location.getLatitude();
                                mLongitude = location.getLongitude();
                                setElevationFromSP();
                                setTimeZoneID();
                                return new GeoLocation(getLocationAsName(mLatitude, mLongitude), mLatitude, mLongitude, mElevation, mTimeZone);
                            }
                        }
                    }
                }
                if (consumer != null && !askedForLocation) {
                    consumer.accept(null);
                }
            }
            return new GeoLocation();// the consumer should update with the actual location
        }
    }

    /**
     * A fix's accuracy is the radius the phone is in 68 times in 100 ({@link Location#getAccuracy()}); this many times it is the one it is
     * in 95 times in 100, for errors spread normally in both directions.
     */
    private static final double RADIUS_95 = Math.sqrt(Math.log(1 - 0.95) / Math.log(1 - 0.68));

    /**
     * Whether a new fix can be of the same place as the last one: whether they are no further apart than their own errors explain. The last
     * one's counts for no more than the new one's, so that a rough first fix gives way to a precise one.
     * @param accuracy the new fix's, in meters
     * @param lastAccuracy the last one's
     */
    static boolean isSamePlace(float meters, float accuracy, float lastAccuracy) {
        return meters <= RADIUS_95 * Math.hypot(accuracy, Math.min(accuracy, lastAccuracy));
    }

    /**
     * The position to use for a new GPS / network fix: the last one unless the new one shows that the phone has moved ({@link #isSamePlace}),
     * else the new one (which becomes the last). So reopening the app in the same place gives the same coordinates: the zemanim
     * don't move by fractions of a second each time, and what was computed and stored for the exact place (the visible sunrise) is
     * found again instead of computed again.
     */
    private Location steady(Location location) {
        if (location == null) {
            return null;
        }
        synchronized (LocationResolver.class) {
            if (mSharedPreferences.contains("steadyFixLat") && mSharedPreferences.contains("steadyFixLong")) {
                double lat = Double.longBitsToDouble(mSharedPreferences.getLong("steadyFixLat", 0));
                double lon = Double.longBitsToDouble(mSharedPreferences.getLong("steadyFixLong", 0));
                float[] meters = new float[1];
                Location.distanceBetween(lat, lon, location.getLatitude(), location.getLongitude(), meters);
                // (one kept by an older version of the app has no accuracy: taken to be as good as the new one)
                if (isSamePlace(meters[0], location.getAccuracy(), mSharedPreferences.getFloat("steadyFixAccuracy", Float.MAX_VALUE))) {
                    Location same = new Location(location);
                    same.setLatitude(lat);
                    same.setLongitude(lon);
                    return same;
                }
            }
            mSharedPreferences.edit()
                    .putLong("steadyFixLat", Double.doubleToRawLongBits(location.getLatitude()))
                    .putLong("steadyFixLong", Double.doubleToRawLongBits(location.getLongitude()))
                    .putFloat("steadyFixAccuracy", location.getAccuracy())
                    .apply();
            return location;
        }
    }

    public @NonNull GeoLocation getLastKnownGeoLocation() {
        if (!ElevationSetting.isEnabled(mContext)) {//if the elevation setting is off, set the elevation to 0
            mElevation = 0;
        } else {
            mElevation = Utils.parseDoubleOrDefault(mSharedPreferences.getString("elevation" + mSharedPreferences.getString("name", ""), "0"), 0);//lastKnownLocation
        }
        return new GeoLocation(
                mSharedPreferences.getString("name", ""),
                Double.longBitsToDouble(mSharedPreferences.getLong("Lat", 0)),
                Double.longBitsToDouble(mSharedPreferences.getLong("Long", 0)),
                mElevation,
                ZoneId.systemDefault()
        );
    }

    public void resolveElevation(Runnable codeToRunAfter) {
        boolean sUserIsOffline = false;
        if (mLocationName != null && mLocationName.contains("Lat:") && mLocationName.contains("Long:")
                && PreferenceManager.getDefaultSharedPreferences(mContext).getBoolean("SetElevationToLastKnownLocation", false)) {//only if the user has enabled the setting to set the elevation to the last known location
            sUserIsOffline = true;
            mElevation = Utils.parseDoubleOrDefault(mSharedPreferences.getString("elevation" + mSharedPreferences.getString("name", ""), "0"), 0);//lastKnownLocation
        } else {//user is online, get the elevation from the shared preferences for the current location
            mElevation = Utils.parseDoubleOrDefault(mSharedPreferences.getString("elevation" + mLocationName, "0"), 0);//get the last value of the current location or 0 if it doesn't exist
        }

        if (!sUserIsOffline && ElevationSetting.isEnabled(mContext)) {//update if the user is online and the elevation setting is enabled (in Amudei Horaah mode too, as on the screen)
            if (!ElevationSetting.hasElevation(mSharedPreferences, mLocationName)
                    && !ElevationSetting.hasTemporaryElevation(mSharedPreferences, mLocationName)) {//never set, or stored before it came from the refraction server
                Thread thread = new Thread(() -> getElevationFromWebService(new Handler(Looper.getMainLooper()),
                        // the setting is checked again: its default is off outside Israel when the server couldn't be reached
                        () -> mElevation = ElevationSetting.isEnabled(mContext) ? Utils.parseDoubleOrDefault(mSharedPreferences.getString("elevation" + mLocationName, "0"), 0) : 0,
                        codeToRunAfter));
                thread.start();
            } else {// use elevation that was set before (an AWS stand-in too, while the server is asked again in the background)
                mElevation = Utils.parseDoubleOrDefault(mSharedPreferences.getString("elevation" + mLocationName, "0"), 0);
                refreshTemporaryElevation();
                codeToRunAfter.run();
            }
        } else {// user does not want elevation
            mElevation = 0;
            codeToRunAfter.run();
        }
    }

    /**
     * This method create a synchronous call to get the location as a name. This name will be shorter than the
     * {@link LocationResolver#getFullLocationName(boolean, LocationNameCallback)} method and it should only be called on a background thread that
     * will not have an issue with ANP errors.
     * @param latitude the latitude of the location
     * @param longitude the longitude of the location
     * @return the short name of the location as a string
     */
    public String getLocationAsName(double latitude, double longitude) {
        StringBuilder result = new StringBuilder();
        List<Address> addresses = null;
        try {
            if (Utils.isLocaleHebrew(mContext)) {
                addresses = mGeocoder.getFromLocation(latitude, longitude, 5);
            } else {
                addresses = mGeocoder.getFromLocation(latitude, longitude, 1);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
        if (addresses != null && !addresses.isEmpty()) {

            if (Utils.isLocaleHebrew(mContext)) {
                Address address = null;
                for (Address add:addresses) {
                    if (add.getLocale().getDisplayLanguage(new Locale.Builder().setLanguage("en").setRegion("US").build()).equals("Hebrew")) {
                        address = add;
                    }
                }
                String city = null;
                if (address != null) {
                    city = address.getLocality();
                }
                if (city != null) {
                    result.append(city).append(", ");
                }

                String state = null;
                if (address != null) {
                    state = address.getAdminArea();
                }
                if (state != null) {
                    result.append(state);
                }

                if (result.toString().endsWith(", ")) {
                    result.deleteCharAt(result.length() - 2);
                }

                if (city == null && state == null) {
                    String country = null;
                    if (address != null) {
                        country = address.getCountryName();
                    }
                    result.append(country);
                }
            } else {
                String city = addresses.get(0).getLocality();
                if (city != null) {
                    result.append(city).append(", ");
                }

                String state = addresses.get(0).getAdminArea();
                if (state != null) {
                    result.append(state);
                }

                if (result.toString().endsWith(", ")) {
                    result.deleteCharAt(result.length() - 2);
                }

                if (city == null && state == null) {
                    String country = addresses.get(0).getCountryName();
                    result.append(country);
                }
            }
        }
        mLocationName = result.toString().trim();
        if (mLocationName.isEmpty()) {
            mLocationName = "Lat: " + String.format(mContext
                    .getResources()
                    .getConfiguration()
                    .getLocales()
                    .get(0), "%.3f", latitude)
                    + " Long: " + String.format(mContext
                    .getResources()
                    .getConfiguration()
                    .getLocales()
                    .get(0), "%.3f", longitude);
        }
        mLatitude = latitude;
        mLongitude = longitude;
        mSharedPreferences.edit().putString("name", mLocationName).apply();
        return mLocationName;
    }

    private void setElevationFromSP() {
        if (!ElevationSetting.isEnabled(mContext)) {//if the elevation setting is off, set the elevation to 0
            mElevation = 0;
        } else {
            mElevation = Utils.parseDoubleOrDefault(mSharedPreferences.getString("elevation" + mLocationName, "0"), 0);//lastKnownLocation
        }
    }

    public double getElevation() {
        return mElevation;
    }

    public ZoneId getZoneID() {
        setTimeZoneID();
        return mTimeZone;
    }
}
