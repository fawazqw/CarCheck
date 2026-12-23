package com.carunit.shared;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Process;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Keeps the details of a crash: in the diary, in a history for the report, and once for the
 * app's own screen (the head unit has no other way to hand them over).
 */
public final class Crash {
    private static final String LAST = "last-crash.txt";

    private Crash() {}

    public static void watch(Context c) {
        final Context app = c.getApplicationContext() == null ? c : c.getApplicationContext();
        final Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                Events.add(app, "!! خطأ أوقف التطبيق: " + e);
                Events.write();
                keep(app, t, e);
                if (before != null) {
                    before.uncaughtException(t, e);
                } else {
                    Process.killProcess(Process.myPid());
                    System.exit(10);
                }
            }
        });
    }

    private static void keep(Context c, Thread t, Throwable e) {
        try {
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            pw.println(c.getPackageName() + " " + version(c) + " · Android " + Build.VERSION.RELEASE + " · " + Build.MODEL);
            pw.println(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + " · " + t.getName());
            e.printStackTrace(pw);
            pw.flush();
            String text = sw.toString();
            if (text.length() > 6000) text = text.substring(0, 6000);
            put(new File(c.getFilesDir(), LAST), text);
            File all = new File(c.getFilesDir(), Report.CRASHES);
            put(all, Report.readFile(all, 40_000) + "\n" + text + "\n");
        } catch (Throwable ignored) {
            // nothing more we can do
        }
    }

    private static void put(File f, String text) throws Exception {
        FileOutputStream out = new FileOutputStream(f, false);
        try {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } finally {
            out.close();
        }
    }

    /** The last crash (shortened for the screen), once; null when there is none. */
    public static String take(Context c) {
        File f = new File(c.getFilesDir(), LAST);
        if (!f.exists()) return null;
        try {
            String[] lines = Report.readFile(f, 8000).split("\n");
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < lines.length && i < 18; i++) b.append(lines[i].trim()).append('\n');
            return b.toString().trim();
        } finally {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    public static String version(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName;
        } catch (Throwable t) {
            return "?";
        }
    }
}
