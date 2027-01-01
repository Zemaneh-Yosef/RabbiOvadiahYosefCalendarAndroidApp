package com.EJ.ROvadiahYosefCalendar.classes;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.time.ZoneId;

public class DamagedSavedDataTest {

    @Test
    public void aDamagedLineIsSkippedAndTheOthersAreKept() {
        long noon = 1_799_168_484_000L;
        String saved = "Shkia\tSunset\toops\t5\nhalf a line\n" + ZmanReminders.save("", "Chatzot", "Noon", noon, noon);
        assertNull(ZmanReminders.find(saved, "Shkia", "Sunset", noon));
        assertArrayEquals(new long[]{noon, noon}, ZmanReminders.find(saved, "Chatzot", "Noon", noon));
        assertEquals("Chatzot\tNoon\t" + noon + "\t" + noon + "\nShkia\tSunset\t" + (noon + 1) + "\t7",
                ZmanReminders.save(saved, "Shkia", "Sunset", noon + 1, 7));
    }

    @Test
    public void aDamagedTimezoneIsTheWatchsOwn() {
        assertEquals(ZoneId.of("America/New_York"), Utils.zoneOrDefault("America/New_York"));
        for (String id : new String[]{null, "", "Mars/Base", "not a zone"}) {
            assertEquals(ZoneId.systemDefault(), Utils.zoneOrDefault(id));
        }
    }
}
