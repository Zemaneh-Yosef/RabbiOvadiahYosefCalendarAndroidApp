package com.ej.rovadiahyosefcalendar.classes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.time.ZoneId;

public class SavedZoneTest {

    @Test
    public void aDamagedTimezoneIsNotUsed() {
        assertEquals(ZoneId.of("Asia/Jerusalem"), LocationResolver.zoneOrNull("Asia/Jerusalem"));
        for (String id : new String[]{null, "", "Mars/Base", "not a zone"}) {
            assertNull(LocationResolver.zoneOrNull(id));
        }
    }
}
