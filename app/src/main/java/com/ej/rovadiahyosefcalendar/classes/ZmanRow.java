package com.ej.rovadiahyosefcalendar.classes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Display state independent of the mutable calendar entries. Exact instants stay in the adapter's current list. */
record ZmanRow(Key key, String title, String subtitle, boolean dimmed, String time, boolean next) {
    record Key(ZmanListEntryType type, String notificationKey, int occurrence) {}

    boolean sameLabels(ZmanRow other) {
        return Objects.equals(title, other.title) && Objects.equals(subtitle, other.subtitle) && dimmed == other.dimmed;
    }

    static List<ZmanRow> snapshot(List<ZmanListEntry> entries, Instant next, Function<ZmanListEntry, String> format) {
        Map<ZmanListEntryType, String> subtitles = new EnumMap<>(ZmanListEntryType.class);
        for (ZmanListEntry entry : entries) {
            ZmanListEntryType parent = switch (entry.getZmanListEntryType()) {
                case FAST_STARTS_NON_TISHA_BAV_ZMAN -> ZmanListEntryType.ALOT_HASHACHAR_ZMAN;
                case FAST_STARTS_TISHA_BAV_ZMAN -> ZmanListEntryType.SUNSET_ZMAN;
                case FAST_ENDS_ZMAN -> ZmanListEntryType.TZET_HAKOKHAVIM_LCHUMRA_ZMAN;
                default -> null;
            };
            if (parent != null) subtitles.putIfAbsent(parent, entry.getTitle());
        }
        Map<Key, Integer> seen = new HashMap<>();
        List<ZmanRow> rows = new ArrayList<>(entries.size());
        for (ZmanListEntry entry : entries) {
            ZmanListEntryType type = entry.getZmanListEntryType();
            String id = entry.getNotificationKey();
            int occurrence = seen.merge(new Key(type, id, 0), 1, Integer::sum);
            rows.add(new ZmanRow(new Key(type, id, occurrence), entry.getTitle(), subtitles.get(type),
                    entry.isShouldBeDimmed(), entry.getZman() == null ? "XX:XX" : format.apply(entry),
                    next != null && next.equals(entry.getZman())));
        }
        return rows;
    }
}
