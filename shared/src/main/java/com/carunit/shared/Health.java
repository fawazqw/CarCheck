package com.carunit.shared;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Tells when the whole unit went off by itself. A small file says every few seconds that the unit
 * is alive (time, speed, heat); when the app starts and the unit has been started again since, the
 * file holds the last moment before it went off. Each such time is a line in reboots.txt.
 */
public final class Health {
    private static final String ALIVE = "alive.txt";
    private static final String LIST = "reboots.txt";
    private static final int KEEP = 60;

    /** What the file said when the unit was started again; its line waits for the clock to be right. */
    private static long[] before;
    private static boolean checked;
    /** How the unit was in its last minutes (heat, free memory, shaking), one piece for each look. */
    private static final java.util.ArrayDeque<String> HISTORY = new java.util.ArrayDeque<>();
    private static final int LOOKS = 20;
    private static String lastMinutes = "";
    /** This start's line in the list, once it is written. */
    private static String found;

    private Health() {}

    public static File file(Context c) {
        File f = new File(c.getFilesDir(), LIST);
        if (!f.exists()) {
            try {
                //noinspection ResultOfMethodCallIgnored
                f.createNewFile();
            } catch (Throwable ignored) {
                // read as missing
            }
        }
        return f;
    }

    private static int boots(Context c) {
        try {
            return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT);
        } catch (Throwable t) {
            return -1;
        }
    }

    /**
     * Every few seconds while the unit is on. kmh is the car's speed, -1 when it is not known; shake
     * is the hardest jolt since the last call in tenths of m/s², -1 without a motion sensor.
     * Returns a line for the diary when it found that the unit went off by itself, else null.
     */
    public static synchronized String alive(Context c, int kmh, int shake) {
        String found = null;
        long wall = System.currentTimeMillis();
        long up = SystemClock.elapsedRealtime();
        check(c);
        if (before != null) {
            // The unit starts with a clock months back until it finds the time: wait for it.
            boolean clockRight = wall >= before[0];
            if (clockRight || up > 15 * 60_000L) {
                found = line(before, clockRight ? wall - up : 0);
                Health.found = found;
                before = null;
                append(c, found);
            } else {
                return null;
            }
        }
        try {
            int heat = temperature(c);
            HISTORY.add(heat + "°/" + freeMb(c) + "/" + (shake < 0 ? "-" : shake / 10 + "." + shake % 10) + "/" + (kmh < 0 ? "-" : kmh));
            while (HISTORY.size() > LOOKS) HISTORY.poll();
            StringBuilder h = new StringBuilder();
            for (String x : HISTORY) h.append(h.length() == 0 ? "" : " ").append(x);
            String s = wall + "|" + up + "|" + kmh + "|" + heat + "|" + boots(c) + "\n" + h;
            RandomAccessFile f = new RandomAccessFile(new File(c.getFilesDir(), ALIVE), "rw");
            try {
                f.write(s.getBytes(StandardCharsets.UTF_8));
                f.setLength(f.getFilePointer());
                f.getFD().sync();
            } finally {
                f.close();
            }
        } catch (Throwable ignored) {
            // the next time then
        }
        return found;
    }

    private static long[] read(Context c) {
        try {
            String[] p = Report.readFile(new File(c.getFilesDir(), ALIVE), 4000).split("\n")[0].trim().split("\\|");
            if (p.length < 5) return null;
            long[] v = new long[5];
            for (int i = 0; i < 5; i++) v[i] = Long.parseLong(p[i].trim());
            return v;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String tail(Context c) {
        String[] l = Report.readFile(new File(c.getFilesDir(), ALIVE), 4000).split("\n");
        return l.length > 1 ? l[1].trim() : "";
    }

    /** The unit's last minutes before it went off: heat/free memory/jolt/speed, a piece every 15 s, oldest first. */
    public static synchronized String lastMinutes(Context c) {
        check(c);
        return lastMinutes;
    }

    /** Once: whether the unit has been started again since the file was last written. */
    private static void check(Context c) {
        if (checked) return;
        checked = true;
        before = read(c);
        if (before == null) return;
        int boots = boots(c);
        boolean again = boots >= 0 && before[4] >= 0 ? boots != before[4] : SystemClock.elapsedRealtime() < before[1];
        if (again) {
            lastMinutes = tail(c);
        } else {
            before = null;
            // Only the app started again: its last minutes go on.
            for (String x : tail(c).split(" ")) if (!x.isEmpty()) HISTORY.add(x);
        }
    }

    private static int freeMb(Context c) {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo m = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(m);
            return (int) (m.availMem >> 20);
        } catch (Throwable t) {
            return -1;
        }
    }

    /** "22/12 11:52:08|82|63|225|reboot": last moment alive, speed, heat, seconds dark (-1 not known), the system's reason. */
    private static String line(long[] was, long bootWall) {
        long dark = bootWall > 0 ? Math.max(0, (bootWall - was[0]) / 1000) : -1;
        return was[0] + "|" + was[2] + "|" + was[3] + "|" + dark + "|" + bootReason();
    }

    private static String reasons;

    /** Everything the system lets an app read about why it started ("name=value", one a line). */
    public static synchronized String bootFacts() {
        if (reasons != null) return reasons;
        StringBuilder b = new StringBuilder();
        for (String l : Report.run(3000, "getprop").split("\n")) {
            String low = l.toLowerCase(Locale.US);
            if (!low.contains("reason") && !low.contains("bootcause") && !low.contains("pwroff") && !low.contains("pwrup")
                    && !low.contains("poweroff") && !low.contains("boot.mode") && !low.contains("bootmode")) continue;
            int m = l.indexOf("]: [");
            if (!l.startsWith("[") || m < 0 || !l.trim().endsWith("]")) continue;
            String v = l.trim().substring(m + 4, l.trim().length() - 1).trim();
            if (v.isEmpty() || v.equalsIgnoreCase("unknown")) continue;
            b.append(l, 1, m).append('=').append(v.length() > 120 ? v.substring(0, 120) : v).append('\n');
        }
        reasons = b.toString();
        return reasons;
    }

    /** The unit's own log said why it started (it takes a permission): put it on this start's line. */
    public static synchronized void reason(Context c, String why) {
        reasons = bootFacts() + "log.bootcause=" + why + "\n";
        try {
            File f = file(c);
            String[] l = Report.readFile(f, 20_000).trim().split("\n");
            String last = l[l.length - 1];
            String[] p = last.split("\\|");
            // The line of this start is written a moment before or after this word.
            if (p.length != 4 || found == null || !found.startsWith(last)) return;
            l[l.length - 1] = last + (last.endsWith("|") ? "" : "|") + why.replace('|', '/');
            FileOutputStream out = new FileOutputStream(f, false);
            try {
                for (String x : l) out.write((x + "\n").getBytes(StandardCharsets.UTF_8));
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
            // the diary has it
        }
    }

    /** The one word of it that says the most, "" when the system says nothing. */
    private static String bootReason() {
        String best = "";
        int rank = 9;
        String[] order = {"sys.boot.reason", "bootcause", "ro.boot.bootreason", "reason"};
        for (String l : bootFacts().split("\n")) {
            int eq = l.indexOf('=');
            if (eq < 0) continue;
            String name = l.substring(0, eq);
            for (int i = 0; i < rank && i < order.length; i++) {
                if (name.contains(order[i]) && !name.contains("last")) {
                    rank = i;
                    best = l.substring(eq + 1);
                }
            }
        }
        best = best.replace('|', '/').replace('\n', ' ');
        return best.length() > 60 ? best.substring(0, 60) : best;
    }

    private static void append(Context c, String line) {
        try {
            String[] old = Report.readFile(file(c), 20_000).split("\n");
            StringBuilder b = new StringBuilder();
            for (int i = Math.max(0, old.length - KEEP + 1); i < old.length; i++) if (!old[i].trim().isEmpty()) b.append(old[i].trim()).append('\n');
            b.append(line).append('\n');
            FileOutputStream out = new FileOutputStream(file(c), false);
            try {
                out.write(b.toString().getBytes(StandardCharsets.UTF_8));
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
            // the diary has it
        }
    }

    /** One line of reboots.txt, taken apart. */
    public static final class Reboot {
        public long at;
        public int kmh;
        public int heat;
        public long dark;
        /** What the system gave as the reason it started, "" when nothing. */
        public String why = "";

        /** Off while the car was moving: not a car switched off. */
        public boolean driving() {
            return kmh >= 15;
        }

        public String text() {
            java.util.Calendar t = java.util.Calendar.getInstance();
            t.setTimeInMillis(at);
            StringBuilder b = new StringBuilder(new SimpleDateFormat("d/M h:mm", Locale.US).format(new Date(at)));
            b.append(t.get(java.util.Calendar.HOUR_OF_DAY) >= 12 ? " م" : " ص");
            b.append(driving() ? " · السرعة " + kmh : kmh >= 0 ? " · السيارة واقفة" : "");
            if (heat > 0) b.append(" · الحرارة ").append(heat).append("°");
            if (dark >= 0) b.append(" · طفى ").append(dark < 90 ? dark + " ث" : (dark / 60) + " د");
            if (!why.isEmpty()) b.append(" · السبب عند النظام: ").append(why);
            return b.toString();
        }
    }

    public static java.util.List<Reboot> parse(String text) {
        java.util.List<Reboot> out = new java.util.ArrayList<>();
        for (String l : text.split("\n")) {
            String[] p = l.trim().split("\\|");
            if (p.length < 4) continue;
            try {
                Reboot r = new Reboot();
                r.at = Long.parseLong(p[0]);
                r.kmh = Integer.parseInt(p[1]);
                r.heat = Integer.parseInt(p[2]);
                r.dark = Long.parseLong(p[3]);
                if (p.length > 4) r.why = p[4].trim();
                out.add(r);
            } catch (NumberFormatException ignored) {
                // a cut line
            }
        }
        return out;
    }

    /** The zones worth reading, found once; null before the first look. */
    private static java.util.List<String[]> zones;

    /**
     * The hottest part of the unit in degrees (NaN when it can't be read), leaving out the battery and
     * charger, which are made-up numbers in a car. all, when given, gets every part with its heat.
     */
    public static synchronized float hottest(java.util.List<String> all) {
        if (zones == null) {
            zones = new java.util.ArrayList<>();
            int misses = 0;
            for (int i = 0; i < 64 && misses < 6; i++) {
                File d = new File("/sys/class/thermal/thermal_zone" + i);
                if (!d.exists()) {
                    misses++;
                    continue;
                }
                misses = 0;
                String type = firstLine(new File(d, "type"));
                String name = type == null ? "zone" + i : type.trim();
                String low = name.toLowerCase(Locale.US);
                if (low.contains("battery") || low.contains("charger") || low.contains("usb") || low.contains("bms")) continue;
                if (firstLine(new File(d, "temp")) != null) zones.add(new String[] {name, d.getPath() + "/temp"});
            }
        }
        float max = Float.NaN;
        for (String[] z : zones) {
            String raw = firstLine(new File(z[1]));
            if (raw == null) continue;
            float t;
            try {
                t = Float.parseFloat(raw.trim());
            } catch (NumberFormatException e) {
                continue;
            }
            if (t > 1000) t /= 1000f;
            else if (t > 200) t /= 10f;
            if (t < 5 || t > 150) continue;
            if (all != null) all.add(z[0] + ": " + Math.round(t) + "°");
            if (Float.isNaN(max) || t > max) max = t;
        }
        return max;
    }

    private static String firstLine(File f) {
        try {
            BufferedReader r = new BufferedReader(new FileReader(f));
            try {
                return r.readLine();
            } finally {
                r.close();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    /** The hottest part of the unit in whole degrees, 0 when nothing can be read. */
    public static int temperature(Context c) {
        float t = hottest(null);
        if (!Float.isNaN(t)) return Math.round(t);
        try {
            Intent b = c.getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int v = b == null ? 0 : b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
            return v > 0 ? Math.round(v / 10f) : 0;
        } catch (Throwable e) {
            return 0;
        }
    }
}
