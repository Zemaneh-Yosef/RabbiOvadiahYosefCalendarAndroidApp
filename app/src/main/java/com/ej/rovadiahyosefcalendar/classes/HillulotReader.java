package com.ej.rovadiahyosefcalendar.classes;

import com.google.gson.stream.JsonReader;
import com.kosherjava.zmanim.hebrewcalendar.JewishDate;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the hillulot of single days out of the year files (res/raw/he.json and en.json). The files hold the whole year, so
 * they are streamed and only the wanted days are turned into objects. A file maps a day key (e.g. "1225" == 25th of Adar) to an
 * array of {name, desc, src}.
 */
public final class HillulotReader {

    private HillulotReader() {}

    /**
     * @return the keys of the days whose hillulot are shown on this date: its own, and in a year without a second Adar, the same
     * day of Adar II as well for a date in Adar.
     */
    public static List<String> keysFor(JewishDate date) {
        int month = date.getJewishMonth();
        int day = date.getJewishDayOfMonth();
        String dayString = twoDigits(day);
        List<String> keys = new ArrayList<>(2);
        keys.add(twoDigits(month) + dayString);
        if (month == JewishDate.ADAR && !date.isJewishLeapYear()) {
            keys.add(JewishDate.ADAR_II + dayString);
        }
        return keys;
    }

    private static String twoDigits(int number) {
        return number <= 9 ? "0" + number : String.valueOf(number);
    }

    /**
     * Reads the wanted days in one pass over a year file.
     * @return an entry for every wanted key, empty if the file does not have it
     */
    public static Map<String, List<LimudListEntry>> readDays(Reader file, Set<String> keys) throws IOException {
        Map<String, List<LimudListEntry>> days = new HashMap<>();
        for (String key : keys) {
            days.put(key, new ArrayList<>());
        }
        Set<String> remaining = new HashSet<>(keys);
        JsonReader reader = new JsonReader(file);
        reader.beginObject();
        while (!remaining.isEmpty() && reader.hasNext()) {
            String key = reader.nextName();
            if (remaining.remove(key)) {
                readDay(reader, days.get(key));
            } else {
                reader.skipValue();
            }
        }
        return days;
    }

    private static void readDay(JsonReader reader, List<LimudListEntry> day) throws IOException {
        reader.beginArray();
        while (reader.hasNext()) {
            String name = null;
            String desc = null;
            String src = null;
            reader.beginObject();
            while (reader.hasNext()) {
                switch (reader.nextName()) {
                    case "name" -> name = reader.nextString();
                    case "desc" -> desc = reader.nextString();
                    case "src" -> src = reader.nextString();
                    default -> reader.skipValue();
                }
            }
            reader.endObject();
            if (name != null && desc != null && src != null) {
                day.add(new LimudListEntry(name, desc, src));
            }
        }
        reader.endArray();
    }

    /**
     * @param days what {@link #readDays} returned, including these keys
     * @param keys what {@link #keysFor} returned for the date
     * @return the date's hillulot, without repeating a name when adding Adar II's
     */
    public static List<LimudListEntry> forDay(Map<String, List<LimudListEntry>> days, List<String> keys) {
        List<LimudListEntry> hillulot = new ArrayList<>();
        for (int i = 0; i < keys.size(); i++) {
            List<LimudListEntry> entries = days.get(keys.get(i));
            if (entries == null) {
                continue;
            }
            for (LimudListEntry entry : entries) {
                if (i == 0 || hillulot.stream().noneMatch(shown -> shown.getLimudTitle().equals(entry.getLimudTitle()))) {
                    hillulot.add(entry);
                }
            }
        }
        return hillulot;
    }
}
