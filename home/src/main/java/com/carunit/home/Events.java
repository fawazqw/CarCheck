package com.carunit.home;

import android.content.Context;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * A short diary of what the app did (started, GPS, the launcher's word, the weather), kept in a
 * file so it can be read after the fact: opening the app to look must not hide what went wrong.
 * Each line has the wall time and the seconds since the unit started, which shows a wrong clock.
 */
final class Events {
    private static final int KEEP = 120;
    private static final long MAX_BYTES = 24_000L;

    private Events() {}

    private static File file(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "events.txt");
    }

    static synchronized void add(Context c, String what) {
        try {
            String line = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(new Date())
                    + " (+" + (SystemClock.elapsedRealtime() / 1000) + "ث) " + what + "\n";
            File f = file(c);
            if (f.length() > MAX_BYTES) trim(f);
            FileOutputStream out = new FileOutputStream(f, true);
            try {
                out.write(line.getBytes(StandardCharsets.UTF_8));
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
            // the diary is only a help
        }
    }

    private static void trim(File f) throws Exception {
        List<String> lines = read(f, KEEP / 2);
        FileOutputStream out = new FileOutputStream(f, false);
        try {
            for (String l : lines) out.write((l + "\n").getBytes(StandardCharsets.UTF_8));
        } finally {
            out.close();
        }
    }

    /** The last lines, oldest first. */
    static synchronized List<String> last(Context c, int n) {
        try {
            return read(file(c), n);
        } catch (Throwable t) {
            return new ArrayList<>();
        }
    }

    private static List<String> read(File f, int n) throws Exception {
        List<String> all = new ArrayList<>();
        if (!f.exists()) return all;
        RandomAccessFile r = new RandomAccessFile(f, "r");
        try {
            byte[] b = new byte[(int) r.length()];
            r.readFully(b);
            for (String l : new String(b, StandardCharsets.UTF_8).split("\n")) if (!l.isEmpty()) all.add(l);
        } finally {
            r.close();
        }
        return all.size() > n ? new ArrayList<>(all.subList(all.size() - n, all.size())) : all;
    }
}
