package com.carunit.cams;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Picks from the unit's own log the few lines that explain why the unit went off, why the receiver
 * gave no position, or why an app was closed. Everything else is dropped, and what is kept has its
 * coordinates and long numbers taken out. No Android classes, so it is tested on its own.
 */
final class LogFilter {
    private static final long WINDOW = 10_000L;
    private static final Pattern NUMBERS = Pattern.compile("-?\\d+\\.\\d{4,}|\\d{7,}|\\S+@\\S+\\.\\w+");

    private static final String[] POWER = {"power", "shutdown", "battery", "healthd", "thermal", "watchdog", "bootstat",
            "reboot", "suspend", "sleep", "voltage"};
    private static final String[] GPS = {"gnss", "gps", "locationmanager", "lochidl"};
    /** Whole names, not parts of one. */
    private static final String CRASH = " androidruntime debug tombstoned lowmemorykiller lmkd ";
    private static final String[] CAMERA = {"cameraservice", "cameraprovider", "camera3", "camera2client"};
    /** The unit maker's own parts say a lot about the radio and the phone: only these words of theirs. */
    private static final Pattern MAKER = Pattern.compile("^(tw(?!itter)|topway|john|mcu|syu|fyt|com\\.syu|com\\.fyt).*");
    private static final Pattern MAKER_WORDS = Pattern.compile("(?<![a-z])(acc|sleep|wake|power|reverse|backcar|camera|volt|gps|reboot|shutdown)(?![a-z])");
    private static final String[] MANAGER_WORDS = {"com.carunit", "anr in", "system_server", "system process", "low memory"};

    private final Map<String, int[]> counts = new HashMap<>();
    private long windowAt;
    /** The receiver has no position: its lines matter now, otherwise one every few seconds is enough. */
    volatile boolean searching;

    /** The line to keep ("12-22 11:52:08.123 W Tag: text"), or null. line is in logcat's "threadtime" shape. */
    String take(String line, long now) {
        if (line == null || line.length() < 34 || line.charAt(2) != '-' || line.charAt(5) != ' ') return null;
        // 12-22 11:52:08.123  1234  5678 W Tag     : text
        int i = 18;
        for (int skip = 0; skip < 2; skip++) {
            while (i < line.length() && line.charAt(i) == ' ') i++;
            while (i < line.length() && line.charAt(i) != ' ') i++;
        }
        while (i < line.length() && line.charAt(i) == ' ') i++;
        if (i + 2 >= line.length()) return null;
        char level = line.charAt(i);
        if (level == 'V' || level == 'D') return null;
        int colon = line.indexOf(": ", i + 2);
        if (colon < 0) return null;
        String tag = line.substring(i + 2, colon).trim();
        String low = tag.toLowerCase(Locale.US);
        String text = line.substring(colon + 2);
        int most = limit(low, text, level);
        if (most == 0) return null;
        if (now - windowAt >= WINDOW || now < windowAt) {
            windowAt = now;
            counts.clear();
        }
        int[] n = counts.get(tag);
        if (n == null) counts.put(tag, n = new int[1]);
        if (n[0]++ >= most) return null;
        if (text.length() > 300) text = text.substring(0, 300) + "…";
        return line.substring(0, 18) + " " + level + " " + tag + ": " + clean(text);
    }

    /** How many lines of this tag to keep in ten seconds, 0 for none. */
    private int limit(String tag, String text, char level) {
        // What this unit says every second about nothing.
        if (tag.equals("powerhintcallback") || tag.equals("cam3powerperf") || tag.equals("batteryexternalstatsworker") || text.startsWith("svid:") || text.contains("ring_buffer_get")
                || text.contains("modem info is invalid") || text.contains("gps_getPowerResponse")) return 0;
        if (CRASH.contains(" " + tag + " ")) return 60;
        // The unit's word on reverse and its camera input, whatever the tag.
        if (text.contains("backcar") || text.contains("car-reverse") || text.contains("AHD")) return 4;
        String low = text.toLowerCase(Locale.US);
        if (tag.equals("activitymanager") || tag.equals("activitytaskmanager") || tag.equals("process")) {
            return has(low, MANAGER_WORDS) ? 10 : 0;
        }
        if (has(tag, GPS)) {
            if (text.contains("$G") || text.contains("$B") || low.contains("latitude")) return 0;
            if (!searching && (text.contains("reportLocation") || text.startsWith("incoming location"))) return 0;
            return searching ? 8 : level == 'I' ? 1 : 3;
        }
        if (has(tag, POWER)) return level == 'I' ? 4 : 8;
        if (has(tag, CAMERA)) return level == 'I' ? 2 : 5;
        if (MAKER.matcher(tag).matches()) return MAKER_WORDS.matcher(low).find() ? 4 : 0;
        // A system part that failed badly, whatever its name.
        return level == 'F' ? 10 : 0;
    }

    private static boolean has(String s, String[] words) {
        for (String w : words) if (s.contains(w)) return true;
        return false;
    }

    /** Without coordinates, and without anything as long as a phone number. */
    static String clean(String text) {
        return NUMBERS.matcher(text).replaceAll("#");
    }
}
