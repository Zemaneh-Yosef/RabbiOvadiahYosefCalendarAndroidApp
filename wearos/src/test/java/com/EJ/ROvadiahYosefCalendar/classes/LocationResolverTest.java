package com.EJ.ROvadiahYosefCalendar.classes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

/** With no place stored, the watch must say so instead of calculating for latitude 0, longitude 0. */
public class LocationResolverTest {

    private final Map<String, Object> stored = new HashMap<>();
    private final SharedPreferences preferences = (SharedPreferences) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> method.getName().equals("contains")
                    ? stored.containsKey((String) args[0]) : stored.getOrDefault((String) args[0], args[1]));

    @Test
    public void noPlaceOnAFreshInstall() {
        assertFalse(LocationResolver.hasPlace(preferences));
    }

    @Test
    public void noPlaceWhenThePhoneHasNone() {
        stored.put("currentLat", "0.0");
        stored.put("currentLong", "0.0");
        assertFalse(LocationResolver.hasPlace(preferences));
    }

    @Test
    public void noPlaceWhenTheChosenSavedPlaceIsEmpty() {
        stored.put("useLocation1", true);
        stored.put("currentLat", "40.7128");// not the chosen one
        stored.put("currentLong", "-74.006");
        assertFalse(LocationResolver.hasPlace(preferences));
    }

    @Test
    public void thePhonesPlace() {
        stored.put("currentLat", "40.7128");
        stored.put("currentLong", "-74.006");
        assertTrue(LocationResolver.hasPlace(preferences));
        assertEquals(40.7128, LocationResolver.getLastGeoLocation(preferences).getLatitude(), 0);
    }

    @Test
    public void theWatchsOwnPlaceWithoutAPhone() {
        stored.put("deviceLat", Double.doubleToRawLongBits(31.778));
        stored.put("deviceLong", Double.doubleToRawLongBits(35.2354));
        assertTrue(LocationResolver.hasPlace(preferences));
        assertEquals(35.2354, LocationResolver.getLastGeoLocation(preferences).getLongitude(), 0);
    }

    @Test
    public void onTheEquatorOrTheGreenwichMeridianIsAPlace() {
        assertTrue(LocationResolver.isPlace(0, 36.8));
        assertTrue(LocationResolver.isPlace(51.5, 0));
    }
}
