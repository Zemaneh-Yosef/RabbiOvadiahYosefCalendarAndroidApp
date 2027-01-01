package com.ej.rovadiahyosefcalendar.notifications;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class DamagedRemindersTest {

    @Test
    public void aDamagedLineIsSkippedAndTheOthersAreKept() {
        long noon = 1_799_168_484_000L;
        String saved = "Shkia\tSunset\toops\t5\nhalf a line\n" + ZmanReminders.save("", "Chatzot", "Noon", noon, noon);
        assertNull(ZmanReminders.find(saved, "Shkia", "Sunset", noon));
        assertArrayEquals(new long[]{noon, noon}, ZmanReminders.find(saved, "Chatzot", "Noon", noon));
        assertEquals("Chatzot\tNoon\t" + noon + "\t" + noon + "\nShkia\tSunset\t" + (noon + 1) + "\t7",
                ZmanReminders.save(saved, "Shkia", "Sunset", noon + 1, 7));
    }
}
