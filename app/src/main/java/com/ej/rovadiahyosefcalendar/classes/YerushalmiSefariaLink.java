package com.ej.rovadiahyosefcalendar.classes;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Sefaria numbers the Jerusalem Talmud by chapter, halacha and segment, not by daf. Its index has a "Vilna" map from each
 * Vilna amud to a range of segments, so the link for a daf is looked up there: from the start of amud a to the end of amud b.
 */
public final class YerushalmiSefariaLink {

    public interface Callback {
        void onLink(String url);
    }

    private YerushalmiSefariaLink() {
    }

    /** Calls back on the main thread with the link for the daf, or the masechta's link if the lookup fails. */
    public static void link(String masechta, int daf, Callback callback) {
        String book = "Jerusalem_Talmud_" + masechta;
        String fallback = "https://www.sefaria.org/" + book;
        Handler mainHandler = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String url = fallback;
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL("https://www.sefaria.org/api/v2/index/" + book).openConnection();
                connection.setConnectTimeout(10_000);
                connection.setReadTimeout(10_000);
                try (InputStream in = connection.getInputStream()) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                    String range = segmentRange(new JSONObject(out.toString(StandardCharsets.UTF_8.name())), daf);
                    if (range != null) {
                        url = fallback + "." + range;
                    }
                }
            } catch (Exception ignored) {
                // offline or unexpected data: open the masechta instead
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
            String result = url;
            mainHandler.post(() -> callback.onLink(result));
        }).start();
    }

    /** E.g. "1.1.1-1.6.11" for the daf, from the index's Vilna map, or null if it isn't there. */
    public static String segmentRange(JSONObject index, int daf) {
        String title = index.optString("title");
        JSONObject alts = index.optJSONObject("alts");
        JSONObject vilna = alts == null ? null : alts.optJSONObject("Vilna");
        JSONArray nodes = vilna == null ? null : vilna.optJSONArray("nodes");
        if (title.isEmpty() || nodes == null) {
            return null;
        }
        int amudA = (daf - 1) * 2;
        List<String> refs = new ArrayList<>();
        for (int i = 0; i < nodes.length(); i++) {
            JSONObject node = nodes.optJSONObject(i);
            if (node == null) {
                continue;
            }
            Integer start = amudIndex(node.optString("startingAddress"));
            JSONArray nodeRefs = node.optJSONArray("refs");
            if (start == null || nodeRefs == null) {
                continue;
            }
            for (int offset = 0; offset < nodeRefs.length(); offset++) {
                if (start + offset == amudA || start + offset == amudA + 1) {
                    refs.add(nodeRefs.optString(offset));
                }
            }
        }
        if (refs.isEmpty()) {
            return null;
        }
        int[][] first = segments(refs.get(0), title);
        int[][] last = segments(refs.get(refs.size() - 1), title);
        if (first == null || last == null) {
            return null;
        }
        return join(first[0]) + "-" + join(last[1]);
    }

    /** "12a" is amud 22 (counting from 1a = 0). */
    private static Integer amudIndex(String address) {
        if (address.length() < 2) {
            return null;
        }
        char side = address.charAt(address.length() - 1);
        if (side != 'a' && side != 'b') {
            return null;
        }
        try {
            return (Integer.parseInt(address.substring(0, address.length() - 1)) - 1) * 2 + (side == 'b' ? 1 : 0);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** "Jerusalem Talmud Berakhot 1:1:31-2:7" is from {1, 1, 31} to {1, 2, 7}. */
    private static int[][] segments(String ref, String title) {
        if (!ref.startsWith(title + " ")) {
            return null;
        }
        try {
            String[] parts = ref.substring(title.length() + 1).split("-");
            int[] start = numbers(parts[0]);
            if (start.length != 3) {
                return null;
            }
            if (parts.length != 2) {
                return new int[][]{start, start};
            }
            int[] endPart = numbers(parts[1]);
            if (endPart.length < 1 || endPart.length > 3) {
                return null;
            }
            int[] end = start.clone();
            System.arraycopy(endPart, 0, end, 3 - endPart.length, endPart.length);
            return new int[][]{start, end};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int[] numbers(String text) {
        String[] parts = text.split(":");
        int[] numbers = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            numbers[i] = Integer.parseInt(parts[i].trim());
        }
        return numbers;
    }

    private static String join(int[] numbers) {
        return numbers[0] + "." + numbers[1] + "." + numbers[2];
    }
}
