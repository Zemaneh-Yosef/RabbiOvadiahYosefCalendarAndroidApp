package com.ej.rovadiahyosefcalendar.classes;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The app's own recent log lines (logcat), to show and share from the device without a computer. An app may read only its
 * own lines, so no permission is needed; lines of earlier runs are there while the system's log buffer still holds them.
 * Most of them are the system's and libraries' (Maps, graphics, memory); the lines can be kept to chosen tags.
 */
public final class AppLog {
    /** The most lines read: about the last few hours of a session, small enough for an email. */
    private static final int MAX_LINES = 3000;

    /**
     * The tags the app's own code logs with (shown first, and the ones chosen until the user picks): a test checks that every
     * tag in the app's Log calls is here.
     */
    public static final Set<String> APP_TAGS = Collections.unmodifiableSet(new LinkedHashSet<>(List.of(
            "NetzPanorama", "NetzSky", "NetzActivity", "HorizonViewActivity", "RefractionRepository", "RefractionSupport", "OwnBases",
            "AtmosphereGuard", "ROYSPACalculator", "RefractionRefreshJob", "VisibleSunriseJob", "WatchZmanimSync",
            "ZmanimFragment", "NextZman", "LimudFragment", "From main app", "Exception")));

    /** A line of `logcat -v threadtime`: date, time, process, thread, level, then the tag up to ": ". */
    private static final Pattern THREADTIME = Pattern.compile("^\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d+\\s+\\d+\\s+\\d+ [VDIWEFA] (.*?)\\s*: ");

    private AppLog() {}

    /** The lines, oldest first (blocking: call it off the main thread), or why they could not be read. */
    public static String read() {
        try {
            Process p = new ProcessBuilder("logcat", "-d", "-v", "threadtime", "-t", String.valueOf(MAX_LINES))
                    .redirectErrorStream(true).start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                for (String line; (line = r.readLine()) != null; ) out.append(line).append('\n');
            }
            p.waitFor();
            return out.toString();
        } catch (IOException e) {
            return "The log could not be read: " + e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "The log could not be read: interrupted";
        }
    }

    /** A line's tag, or null for a line that is not a log entry (logcat's "--------- beginning of main" and the like). */
    public static String tagOf(String line) {
        Matcher m = THREADTIME.matcher(line);
        return m.find() ? m.group(1) : null;
    }

    /** The tags in a log with their numbers of lines: the app's first (in [APP_TAGS]' order), then the others, most lines first. */
    public static Map<String, Integer> tags(String log) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String line : log.split("\n")) {
            String tag = tagOf(line);
            if (tag != null) counts.merge(tag, 1, Integer::sum);
        }
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String tag : APP_TAGS) if (counts.containsKey(tag)) out.put(tag, counts.get(tag));
        List<Map.Entry<String, Integer>> others = new ArrayList<>();
        for (Map.Entry<String, Integer> e : counts.entrySet()) if (!APP_TAGS.contains(e.getKey())) others.add(e);
        others.sort((a, b) -> b.getValue() - a.getValue());
        for (Map.Entry<String, Integer> e : others) out.put(e.getKey(), e.getValue());
        return out;
    }

    /** The lines of a log whose tags are in [shown], in order (lines that are not entries are left out). */
    public static String filter(String log, Collection<String> shown) {
        StringBuilder out = new StringBuilder();
        for (String line : log.split("\n")) {
            String tag = tagOf(line);
            if (tag != null && shown.contains(tag)) out.append(line).append('\n');
        }
        return out.toString();
    }
}
