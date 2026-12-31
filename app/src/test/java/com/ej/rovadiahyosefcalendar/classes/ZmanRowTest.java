package com.ej.rovadiahyosefcalendar.classes;

import java.time.Instant;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ZmanRowTest {
    @Test public void duplicateLabelsAndMutableTimes() {
        ZmanListEntry dawn = new ZmanListEntry("Dawn", Instant.EPOCH, SecondTreatment.ROUND_EARLIER,
                ZmanListEntryType.ALOT_HASHACHAR_ZMAN, "Alot");
        var entries = Arrays.asList(new ZmanListEntry("Info"), new ZmanListEntry("Info"), dawn);
        var before = ZmanRow.snapshot(entries, null, e -> "6:00");
        assertNotEquals(before.get(0).key(), before.get(1).key());
        dawn.setZman(Instant.EPOCH.plusSeconds(1));
        assertEquals(before, ZmanRow.snapshot(entries, null, e -> "6:00"));
        var after = ZmanRow.snapshot(entries, dawn.getZman(), e -> "6:01");
        assertTrue(before.get(2).sameLabels(after.get(2)));
        assertNotEquals(before.get(2), after.get(2));
        assertTrue(after.get(2).next());
    }

    @Test public void fastDayChangesTheVisibleParent() {
        var sunset = new ZmanListEntry("Sunset", ZmanListEntryType.SUNSET_ZMAN);
        var fast = new ZmanListEntry("Fast starts", ZmanListEntryType.FAST_STARTS_TISHA_BAV_ZMAN);
        var before = ZmanRow.snapshot(Arrays.asList(sunset, fast), null, e -> "").get(0);
        var after = ZmanRow.snapshot(Arrays.asList(sunset), null, e -> "").get(0);
        assertEquals("Fast starts", before.subtitle());
        assertEquals(before.key(), after.key());
        assertFalse(before.sameLabels(after));
    }
}
