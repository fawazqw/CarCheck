package com.carunit.home;

import android.app.Application;
import android.os.Build;
import android.os.Process;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Keeps a crash in the diary and in the crash history, so the report can show it. */
public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                Events.add(App.this, "!! خطأ أوقف الواجهة: " + e);
                keep(t, e);
                if (before != null) {
                    before.uncaughtException(t, e);
                } else {
                    Process.killProcess(Process.myPid());
                    System.exit(10);
                }
            }
        });
    }

    private void keep(Thread t, Throwable e) {
        try {
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            String version = "?";
            try {
                version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Throwable ignored) {
                // unknown
            }
            pw.println("CarHome " + version + " · Android " + Build.VERSION.RELEASE + " · " + Build.MODEL);
            pw.println(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + " · " + t.getName());
            e.printStackTrace(pw);
            pw.flush();
            String text = sw.toString();
            if (text.length() > 6000) text = text.substring(0, 6000);
            File f = new File(getFilesDir(), Report.CRASHES);
            String old = Report.readFile(f, 40_000);
            FileOutputStream out = new FileOutputStream(f, false);
            try {
                out.write((old + "\n" + text + "\n").getBytes("UTF-8"));
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
            // nothing more we can do
        }
    }
}
