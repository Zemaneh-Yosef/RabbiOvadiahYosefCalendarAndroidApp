package com.ej.rovadiahyosefcalendar.notifications;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import com.kosherjava.zmanim.util.GeoLocation;

import org.junit.Test;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ReminderPlaceTest {

    private final List<String> done = new ArrayList<>();

    private static GeoLocation place(String name, double lat, double lon) {
        return new GeoLocation(name, lat, lon, 0, ZoneOffset.UTC);
    }

    @Test
    public void onlyTheFirstAnswerIsUsed() {
        ReminderPlace place = new ReminderPlace(p -> done.add(p.getLocationName()), () -> done.add("finished"));
        place.answer(place("New York", 40.7, -74));
        place.answer(place("too late", 31.8, 35.2));
        assertEquals(Arrays.asList("New York", "finished"), done);
    }

    @Test
    public void noKnownPlaceOnlyFinishes() {
        new ReminderPlace(p -> done.add(p.getLocationName()), () -> done.add("finished")).answer(place("", 0, 0));
        assertEquals(Collections.singletonList("finished"), done);
    }

    @Test
    public void anErrorStillFinishes() {
        ReminderPlace place = new ReminderPlace(p -> { throw new IllegalStateException(); }, () -> done.add("finished"));
        assertThrows(IllegalStateException.class, () -> place.answer(place("New York", 40.7, -74)));
        assertEquals(Collections.singletonList("finished"), done);
    }
}
