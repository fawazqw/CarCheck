package com.carunit.cams;

import android.app.Application;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Process;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Keeps the details of a crash so the next start can show them on screen: the head unit has
 * no other way to hand them over.
 */
public class App extends Application {
    private static final String FILE = "last-crash.txt";

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                save(t, e);
                if (before != null) {
                    before.uncaughtException(t, e);
                } else {
                    Process.killProcess(Process.myPid());
                    System.exit(10);
                }
            }
        });
    }

    private void save(Thread t, Throwable e) {
        try {
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            String version = "?";
            try {
                PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                version = pi.versionName + " (" + pi.versionCode + ")";
            } catch (Throwable ignored) {
                // unknown
            }
            pw.println("CarCams " + version + " · Android " + Build.VERSION.RELEASE + " · " + Build.MODEL);
            pw.println(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + " · " + t.getName());
            e.printStackTrace(pw);
            pw.flush();
            String text = sw.toString();
            if (text.length() > 6000) text = text.substring(0, 6000);
            FileOutputStream out = new FileOutputStream(new File(getFilesDir(), FILE));
            try {
                out.write(text.getBytes("UTF-8"));
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
            // nothing more we can do
        }
    }

    /** The saved crash (shortened for the screen), once; null when there is none. */
    static String takeCrash(Context c) {
        File f = new File(c.getFilesDir(), FILE);
        if (!f.exists()) return null;
        try {
            byte[] b = new byte[(int) Math.min(f.length(), 8000)];
            FileInputStream in = new FileInputStream(f);
            int n;
            try {
                n = in.read(b);
            } finally {
                in.close();
            }
            String text = n > 0 ? new String(b, 0, n, "UTF-8") : "";
            String[] lines = text.split("\n");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < lines.length && i < 18; i++) sb.append(lines[i].trim()).append('\n');
            return sb.toString().trim();
        } catch (Throwable t) {
            return null;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
