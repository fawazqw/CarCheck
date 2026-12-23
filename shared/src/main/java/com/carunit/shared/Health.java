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
     * Every few seconds while the unit is on. kmh is the car's speed, -1 when it is not known.
     * Returns a line for the diary when it found that the unit went off by itself, else null.
     */
    public static synchronized String alive(Context c, int kmh) {
        String found = null;
        long wall = System.currentTimeMillis();
        long up = SystemClock.elapsedRealtime();
        if (!checked) {
            checked = true;
            before = read(c);
            if (before != null) {
                int boots = boots(c);
                boolean again = boots >= 0 && before[4] >= 0 ? boots != before[4] : up < before[1];
                if (!again) before = null;
            }
        }
        if (before != null) {
            // The unit starts with a clock months back until it finds the time: wait for it.
            boolean clockRight = wall >= before[0];
            if (clockRight || up > 15 * 60_000L) {
                found = line(before, clockRight ? wall - up : 0);
                before = null;
                append(c, found);
            } else {
                return null;
            }
        }
        try {
            String s = wall + "|" + up + "|" + kmh + "|" + temperature(c) + "|" + boots(c);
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
            String[] p = Report.readFile(new File(c.getFilesDir(), ALIVE), 200).trim().split("\\|");
            if (p.length < 5) return null;
            long[] v = new long[5];
            for (int i = 0; i < 5; i++) v[i] = Long.parseLong(p[i].trim());
            return v;
        } catch (Throwable t) {
            return null;
        }
    }

    /** "22/12 11:52:08|82|63|225": last moment alive, speed, heat, seconds dark (-1 not known). */
    private static String line(long[] was, long bootWall) {
        long dark = bootWall > 0 ? Math.max(0, (bootWall - was[0]) / 1000) : -1;
        return was[0] + "|" + was[2] + "|" + was[3] + "|" + dark;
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
