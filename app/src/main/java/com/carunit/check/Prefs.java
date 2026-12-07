package com.carunit.check;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

/** Small persistent store: last crash and test history. */
final class Prefs {
    private static final String FILE = "carcheck";
    private static final String KEY_CRASH = "crash";
    private static final String KEY_HISTORY = "history";
    private static final int MAX_HISTORY = 12;

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static void installCrashHandler(Context c) {
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        if (prev instanceof CrashHandler) return;
        Thread.setDefaultUncaughtExceptionHandler(new CrashHandler(c.getApplicationContext(), prev));
    }

    static String crash(Context c) {
        return sp(c).getString(KEY_CRASH, null);
    }

    static void clearCrash(Context c) {
        sp(c).edit().remove(KEY_CRASH).apply();
    }

    /** One test run: time | smoothness score | fps | jank % | worst ms | write MB/s (-1 if not run). */
    static void addHistory(Context c, long time, int score, float fps, float jank, float worstMs, float writeMBs) {
        List<String> list = new ArrayList<>(historyLines(c));
        list.add(0, time + "|" + score + "|" + fps + "|" + jank + "|" + worstMs + "|" + writeMBs);
        while (list.size() > MAX_HISTORY) list.remove(list.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (String s : list) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(s);
        }
        sp(c).edit().putString(KEY_HISTORY, sb.toString()).apply();
    }

    static List<String> historyLines(Context c) {
        List<String> out = new ArrayList<>();
        String all = sp(c).getString(KEY_HISTORY, "");
        if (all == null || all.isEmpty()) return out;
        for (String s : all.split("\n")) if (s.trim().length() > 0) out.add(s.trim());
        return out;
    }

    static final class Entry {
        long time;
        int score = -1;
        float fps = -1;
        float jank = -1;
        float worstMs = -1;
        float writeMBs = -1;
    }

    static List<Entry> history(Context c) {
        List<Entry> out = new ArrayList<>();
        for (String line : historyLines(c)) {
            String[] p = line.split("\\|");
            if (p.length < 6) continue;
            try {
                Entry e = new Entry();
                e.time = Long.parseLong(p[0]);
                e.score = Integer.parseInt(p[1]);
                e.fps = Float.parseFloat(p[2]);
                e.jank = Float.parseFloat(p[3]);
                e.worstMs = Float.parseFloat(p[4]);
                e.writeMBs = Float.parseFloat(p[5]);
                out.add(e);
            } catch (NumberFormatException ignored) {
                // skip broken line
            }
        }
        return out;
    }

    private static final class CrashHandler implements Thread.UncaughtExceptionHandler {
        private final Context ctx;
        private final Thread.UncaughtExceptionHandler prev;

        CrashHandler(Context ctx, Thread.UncaughtExceptionHandler prev) {
            this.ctx = ctx;
            this.prev = prev;
        }

        @Override
        public void uncaughtException(Thread t, Throwable e) {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                String text = Ui.clock(System.currentTimeMillis()) + " • " + t.getName() + "\n" + sw;
                if (text.length() > 6000) text = text.substring(0, 6000);
                sp(ctx).edit().putString(KEY_CRASH, text).commit();
            } catch (Throwable ignored) {
                // nothing else we can do
            }
            if (prev != null) {
                prev.uncaughtException(t, e);
            } else {
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        }
    }
}
