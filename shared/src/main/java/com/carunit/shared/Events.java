package com.carunit.shared;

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
public final class Events {
    /** About two or three days of driving; the file is cut back to half when it passes the size. */
    private static final int KEEP = 5000;
    private static final long MAX_BYTES = 1_000_000L;

    private Events() {}

    public static File file(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "events.txt");
    }

    /** Lines not in the file yet, and the thread that writes them: no screen waits for the disk. */
    private static final java.util.ArrayDeque<String> WAITING = new java.util.ArrayDeque<>();
    private static android.os.Handler writer;
    private static Context app;
    private static SimpleDateFormat stamp;

    private static final Runnable WRITE = new Runnable() {
        @Override
        public void run() {
            write();
        }
    };

    public static void add(Context c, String what) {
        try {
            synchronized (WAITING) {
                if (app == null) app = c.getApplicationContext() == null ? c : c.getApplicationContext();
                if (stamp == null) stamp = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US);
                WAITING.add(stamp.format(new Date()) + " (+" + (SystemClock.elapsedRealtime() / 1000) + "ث) " + what + "\n");
                if (writer == null) {
                    android.os.HandlerThread t = new android.os.HandlerThread("diary", android.os.Process.THREAD_PRIORITY_BACKGROUND);
                    t.start();
                    writer = new android.os.Handler(t.getLooper());
                }
                // The lines of the next second or so go in one write.
                if (WAITING.size() == 1) writer.postDelayed(WRITE, 1000);
            }
        } catch (Throwable ignored) {
            // the diary is only a help
        }
    }

    /** Writes what is waiting now (before reading the file, and when the app is about to die). */
    public static void write() {
        StringBuilder b = new StringBuilder();
        Context c;
        synchronized (Events.class) {
            synchronized (WAITING) {
                c = app;
                while (!WAITING.isEmpty()) b.append(WAITING.poll());
            }
            if (c == null || b.length() == 0) return;
            try {
                File f = file(c);
                if (f.length() > MAX_BYTES) trim(f);
                FileOutputStream out = new FileOutputStream(f, true);
                try {
                    out.write(b.toString().getBytes(StandardCharsets.UTF_8));
                    // On the disk before the power can go: the last minutes before the unit goes off
                    // are the ones that matter most.
                    out.getFD().sync();
                } finally {
                    out.close();
                }
            } catch (Throwable ignored) {
                // the diary is only a help
            }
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
    public static synchronized List<String> last(Context c, int n) {
        write();
        try {
            return read(file(c), n);
        } catch (Throwable t) {
            return new ArrayList<>();
        }
    }

    /** The whole diary, oldest first (for the report). */
    public static synchronized String all(Context c) {
        write();
        try {
            File f = file(c);
            if (!f.exists()) return "";
            RandomAccessFile r = new RandomAccessFile(f, "r");
            try {
                byte[] b = new byte[(int) r.length()];
                r.readFully(b);
                return clean(new String(b, StandardCharsets.UTF_8));
            } finally {
                r.close();
            }
        } catch (Throwable t) {
            return "(couldn't read the diary: " + t + ")";
        }
    }

    /**
     * The power can go while a line is being written (the car switched off): the file system then
     * leaves a run of zero bytes. They are dropped when reading, and with them the cut line's gap.
     */
    private static String clean(String s) {
        return s.indexOf((char) 0) < 0 ? s : s.replace(String.valueOf((char) 0), "");
    }

    /** The last n lines, reading only the end of the file (it can be a megabyte). */
    private static List<String> read(File f, int n) throws Exception {
        List<String> all = new ArrayList<>();
        if (!f.exists()) return all;
        RandomAccessFile r = new RandomAccessFile(f, "r");
        try {
            long len = r.length();
            long want = Math.min(len, n * 400L);
            r.seek(len - want);
            byte[] b = new byte[(int) want];
            r.readFully(b);
            String[] parts = clean(new String(b, StandardCharsets.UTF_8)).split("\n");
            // When the read starts inside the file, its first piece is a cut line.
            for (int i = want < len ? 1 : 0; i < parts.length; i++) if (!parts[i].trim().isEmpty()) all.add(parts[i]);
        } finally {
            r.close();
        }
        return all.size() > n ? new ArrayList<>(all.subList(all.size() - n, all.size())) : all;
    }
}
