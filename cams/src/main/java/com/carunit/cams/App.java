package com.carunit.cams;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Bundle;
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
    private static volatile int resumed;

    /** True while one of this app's own screens is in front (the overlays stay out of its way). */
    static boolean inFront() {
        return resumed > 0;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        String ver = "";
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable ignored) {
            // no version then
        }
        Events.add(this, "—— بدأ التطبيق " + ver + " · إذن الموقع " + yesNo(Tracker.canRun(this))
                + " · طوال الوقت " + yesNo(checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                + " · فوق التطبيقات " + yesNo(OverlayHost.canDraw(this)) + " · GPS " + gpsState(this));
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityResumed(Activity a) {
                Events.add(a, "فتحت شاشة " + a.getClass().getSimpleName());
                resumed++;
                OverlayHost.ownScreen(true);
            }

            @Override
            public void onActivityPaused(Activity a) {
                resumed = Math.max(0, resumed - 1);
                OverlayHost.ownScreen(false);
            }

            @Override
            public void onActivityCreated(Activity a, Bundle b) {
            }

            @Override
            public void onActivityStarted(Activity a) {
            }

            @Override
            public void onActivityStopped(Activity a) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity a, Bundle b) {
            }

            @Override
            public void onActivityDestroyed(Activity a) {
            }
        });
        final Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                Events.add(App.this, "!! خطأ أوقف التطبيق: " + e);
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
            keep(this, text);
        } catch (Throwable ignored) {
            // nothing more we can do
        }
    }

    /** Every crash also goes to a history kept for the report (the screen shows a crash only once). */
    static void keep(Context c, String text) {
        try {
            File f = new File(c.getFilesDir(), Report.CRASHES);
            String before = Report.readFile(f, 40_000);
            FileOutputStream out = new FileOutputStream(f, false);
            try {
                out.write((before + "\n" + text + "\n").getBytes("UTF-8"));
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

    static String yesNo(boolean b) {
        return b ? "نعم" : "لا";
    }

    static String gpsState(android.content.Context c) {
        try {
            android.location.LocationManager lm = (android.location.LocationManager) c.getSystemService(LOCATION_SERVICE);
            if (lm == null) return "ما فيه";
            if (!lm.getAllProviders().contains(android.location.LocationManager.GPS_PROVIDER)) return "مو موجود";
            return lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) ? "شغال" : "مطفي";
        } catch (Throwable t) {
            return "؟";
        }
    }
}
