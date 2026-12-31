package com.ej.rovadiahyosefcalendar.notifications;

import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CountdownPlaceTest {
    /** After a move the app stores the coordinates first and the name (which the elevation is stored under) later. */
    @Test public void everyPartOfTheStoredPlaceIsFollowed() {
        for (String key : new String[]{"Lat", "Long", "name", "elevationNew York", "oldLat", "oldLong", "oldLocationName",
                "useZipcode", "useAdvanced", "advancedLN", "useLocation1", "location1Lat", null}) {
            assertTrue(String.valueOf(key), NextZmanCountdownNotification.changesPlace(key));
        }
    }

    @Test public void otherPreferencesDoNotReselectThePlace() {
        for (String key : new String[]{"locationNameFN", "isZmanimInHebrew", "inIsrael", "weeklyMode", "steadyFixLat"}) {
            assertFalse(key, NextZmanCountdownNotification.changesPlace(key));
        }
    }
}
