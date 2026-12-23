package com.carunit.cams;

import com.carunit.shared.Events;
import com.carunit.shared.Report;
import com.carunit.shared.Crash;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;


/** Starts the crash keeper and the diary, and knows when one of the app's own screens is in front. */
public class App extends Application {
    private static volatile int resumed;

    /** True while one of this app's own screens is in front (the overlays stay out of its way). */
    static boolean inFront() {
        return resumed > 0;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Crash.watch(this);
        Report.live = new Report.Live() {
            @Override
            public void state(Context c, StringBuilder b) {
                Diag.state(c, b);
                SysLog.report(c, b);
                Report.head(b, "drives around a mistake (seconds, position, km/h, direction, accuracy, road, sure %, camera)");
                String tracks = Core.tracks(c);
                b.append(!Prefs.saveTracks(c) ? "(off in the settings)\n" : tracks.isEmpty() ? "(none)\n" : tracks);
            }
        };
        String ver = Crash.version(this);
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
