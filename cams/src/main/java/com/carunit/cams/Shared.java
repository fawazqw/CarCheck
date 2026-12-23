package com.carunit.cams;

import com.carunit.shared.Events;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

/** Tells the launcher what to show on its camera card (only apps signed with our key can listen). */
final class Shared {
    static final String ACTION = "com.carunit.cams.LIVE";
    static final String PERMISSION = "com.carunit.permission.SHARED";
    /** From the launcher: its home screen came to the front ("shown" true) or left it. */
    static final String HOME_ACTION = "com.carunit.home.SHOWN";

    private Shared() {}

    /** Settings changed what the home screen shows: send the live state again right away. */
    static void sendHomeMode(Context c) {
        toHome(c, Core.get(c).live());
    }

    static volatile int sent;
    private static volatile boolean failedOnce;

    static void toHome(Context c, Engine.Live l) {
        if (l == null) return;
        try {
            Intent i = new Intent(ACTION);
            i.setPackage(CamService.CARHOME);
            boolean fresh = Core.fresh(l, 10_000L);
            i.putExtra("fix", fresh);
            // Without a position the card says so, and how the search goes.
            i.putExtra("searching", !fresh);
            i.putExtra("running", Tracker.running);
            i.putExtra("satUsed", Gps.satUsed);
            i.putExtra("satSeen", Gps.satSeen);
            i.putExtra("searchSec", Gps.searchingSince == 0 ? 0 : (int) ((SystemClock.elapsedRealtime() - Gps.searchingSince) / 1000));
            i.putExtra("gpsTime", Gps.time());
            i.putExtra("speed", Math.round(l.kmh));
            i.putExtra("limit", l.limit);
            i.putExtra("road", l.road == null ? "" : l.road);
            i.putExtra("over", l.over);
            i.putExtra("overDetect", l.overDetect);
            i.putExtra("homeMode", Prefs.homeMode(c));
            i.putExtra("signOn", Prefs.signOn(c));
            Engine.Alert a = l.alert;
            i.putExtra("alert", a != null);
            if (a != null) {
                i.putExtra("aId", a.site.id);
                i.putExtra("aType", a.site.type);
                i.putExtra("aLabel", Overlays.label(a.site));
                i.putExtra("aDist", a.dist);
                i.putExtra("aTotal", a.total);
                i.putExtra("aRoad", a.road);
                i.putExtra("aDetect", a.detect);
                i.putExtra("aLevel", a.level);
                i.putExtra("aMaybe", a.maybe);
                i.putExtra("aState", Overlays.stateText(a, Prefs.maybeMode(c) == Prefs.MAYBE_QUIET));
            }
            i.putExtra("nextDist", l.nextDist);
            if (l.next != null) {
                i.putExtra("nextId", l.next.id);
                i.putExtra("nextType", l.next.type);
            }
            c.sendBroadcast(i, PERMISSION);
            sent++;
        } catch (Throwable t) {
            // the launcher is not there
            if (!failedOnce) {
                failedOnce = true;
                Events.add(c, "الإرسال للواجهة فشل: " + t);
            }
        }
    }
}
