package com.carunit.cams;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.IBinder;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;

/** Keeps GPS fixes coming once a second while the unit is on, and hands them to the engine. */
public class Tracker extends Service implements LocationListener {
    private static final String CHANNEL = "tracking";
    static volatile boolean running;

    // What the receiver did lately, for the setup screen.
    static volatile long lastCallback;
    static volatile long lastMove;
    static volatile float lastSpeed = -1f;
    /** Satellites used in the last fix and seen, and the last reading's accuracy (for the diary). */
    static volatile int satUsed = -1;
    static volatile int satSeen = -1;
    static volatile float lastAccuracy = -1f;
    private GnssStatus.Callback gnss;

    static volatile int restarts;
    static volatile long lastRestart;
    static volatile String lastWhy = "";

    private static Tracker self;
    private final Handler watch = new Handler(Looper.getMainLooper());
    private long lastNanos;
    private double lastLat = 999;
    private double lastLng = 999;
    private int sameCount;
    /** Wait before restarting a receiver that went quiet after giving readings; doubles each time. */
    private long quietWait = 20_000L;
    private static final long COLD_WAIT = 240_000L;
    /** A "same spot" restart was done for this stop; another waits until the car moves. */
    private boolean stillRestarted;
    private long startedAt;
    private long lastBeat;
    private int fixes;
    private boolean firstFix;

    private LocationManager lm;

    static boolean canRun(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static void start(Context c) {
        start(c, false);
    }

    /** again: also when it is running, so it picks up the windows (after the permission was given). */
    static void start(Context c, boolean again) {
        if (running && !again) return;
        if (!canRun(c)) {
            Events.add(c, "ما شغّلت خدمة الموقع: ما فيه إذن الموقع (" + c.getClass().getSimpleName() + ")");
            return;
        }
        if (!running) Events.add(c, "أشغّل خدمة الموقع من " + c.getClass().getSimpleName());
        try {
            c.startForegroundService(new Intent(c, Tracker.class));
        } catch (Throwable t) {
            Events.add(c, "تشغيل خدمة الموقع فشل: " + t);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        startForeground(1, notification());
        running = true;
        self = this;
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        startedAt = SystemClock.elapsedRealtime();
        firstFix = false;
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper());
            Events.add(this, "بدأت خدمة الموقع");
        } catch (SecurityException | IllegalArgumentException e) {
            // Right after the unit starts, GPS may not be there yet: try again shortly.
            Events.add(this, "خدمة الموقع ما قدرت تبدأ: " + e.getClass().getSimpleName() + " " + e.getMessage() + "، أحاول بعد 5 ث");
            final android.content.Context app = getApplicationContext();
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    Tracker.start(app, true);
                }
            }, 5000L);
            stopSelf();
            return;
        }
        lastCallback = SystemClock.elapsedRealtime();
        watch.postDelayed(watchdog, 10_000L);
        try {
            gnss = new GnssStatus.Callback() {
                @Override
                public void onSatelliteStatusChanged(GnssStatus st) {
                    int used = 0;
                    for (int i = 0; i < st.getSatelliteCount(); i++) if (st.usedInFix(i)) used++;
                    satUsed = used;
                    satSeen = st.getSatelliteCount();
                }
            };
            lm.registerGnssStatusCallback(gnss, new Handler(Looper.getMainLooper()));
        } catch (Throwable ignored) {
            gnss = null;
        }
    }

    private static String sats() {
        return satSeen < 0 ? "؟" : satUsed + "/" + satSeen;
    }

    /**
     * Some units keep handing a listener the same old position (speed 0) after they wake up, or
     * stop calling it at all; asking the receiver again brings the live position back.
     */
    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            long now = SystemClock.elapsedRealtime();
            long quiet = now - lastCallback;
            if (!firstFix) {
                // After the unit was off the receiver starts cold: finding the satellites takes
                // minutes, and asking it again starts that over (it once took eight minutes
                // because of restarts every 20 s). Give it four minutes each time.
                if (quiet > COLD_WAIT) restart("ما فيه قراءة GPS من 4 دقايق");
            } else if (quiet > quietWait) {
                restart("ما وصلت قراءات من GPS");
                quietWait = Math.min(quietWait * 2, COLD_WAIT);
            }
            // Once a minute: what came in and what went out.
            if (now - lastBeat >= 60_000L) {
                lastBeat = now;
                Engine.Live l = Core.get(Tracker.this).live();
                OverlayHost h = OverlayHost.instance;
                Events.add(Tracker.this, "دقيقة: قراءات GPS " + fixes + " · للواجهة " + Shared.sent + " (بموقع حديث " + Shared.sentFresh + ")"
                        + " · كلمات الواجهة " + HomeShown.heard + " · الرئيسية ظاهرة " + App.yesNo(Prefs.homeShown(Tracker.this))
                        + " · السرعة " + Math.round(l.kmh) + " · الحد " + (l.limit > 0 ? l.limit : "—")
                        + " · النوافذ " + (h == null ? "ما فيه" : h.viaAccessibility ? "إمكانية الوصول" : "فوق التطبيقات")
                        + " · معالجة " + Core.lastStepMs + " مث"
                        + " · أقمار " + sats() + (lastAccuracy >= 0 ? " · دقة " + Math.round(lastAccuracy) + " م" : ""));
                fixes = 0;
                Shared.sent = 0;
                Shared.sentFresh = 0;
                HomeShown.heard = 0;
            }
            watch.postDelayed(this, 10_000L);
        }
    };

    private void restart(String why) {
        if (lm == null) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastRestart < 15_000L) return;
        lastRestart = now;
        restarts++;
        lastWhy = why;
        lastCallback = now;
        sameCount = 0;
        Events.add(this, "إعادة تشغيل GPS: " + why);
        try {
            lm.removeUpdates(this);
        } catch (Throwable ignored) {
            // not registered
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper());
        } catch (Throwable ignored) {
            // tried again by the watchdog
        }
    }

    /** The launcher's home screen came up (the car was likely just switched on): wake the receiver if it is quiet. */
    static void nudge() {
        Tracker t = self;
        if (t == null) return;
        // Only when readings stopped coming, never while the receiver is still finding satellites.
        if (t.firstFix && SystemClock.elapsedRealtime() - lastCallback > 5_000L) t.restart("تشغيل السيارة");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        OverlayHost.startWithPermission(this);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        Events.add(this, "وقفت خدمة الموقع");
        running = false;
        if (self == this) self = null;
        watch.removeCallbacksAndMessages(null);
        OverlayHost.serviceGone(this);
        try {
            if (lm != null) lm.removeUpdates(this);
            if (lm != null && gnss != null) lm.unregisterGnssStatusCallback(gnss);
        } catch (Throwable ignored) {
            // already removed
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onLocationChanged(Location location) {
        if (location == null) return;
        long now = SystemClock.elapsedRealtime();
        if (!firstFix) {
            firstFix = true;
            Events.add(this, "أول قراءة GPS بعد " + (now - startedAt) / 1000 + " ث · أقمار " + sats()
                    + " · دقة " + Math.round(location.getAccuracy()) + " م");
        }
        lastCallback = now;
        quietWait = 20_000L;
        fixes++;
        lastSpeed = location.hasSpeed() ? location.getSpeed() * 3.6f : -1f;
        lastAccuracy = location.hasAccuracy() ? location.getAccuracy() : -1f;
        // The same reading again (same fix time, or the very same spot without speed for a minute): stale.
        long nanos = location.getElapsedRealtimeNanos();
        boolean sameFix = nanos != 0 && nanos == lastNanos;
        boolean sameSpot = location.getLatitude() == lastLat && location.getLongitude() == lastLng;
        lastNanos = nanos;
        lastLat = location.getLatitude();
        lastLng = location.getLongitude();
        if (!sameSpot || location.getSpeed() > 0.5f) {
            lastMove = now;
            stillRestarted = false;
        }
        sameCount = sameFix || (sameSpot && location.getSpeed() <= 0.5f) ? sameCount + 1 : 0;
        if (sameFix && sameCount >= 5) {
            restart("قراءة GPS ما تتغير");
        } else if (sameCount >= 60) {
            // Standing still (parked, at a light) gives the very same spot too: restart once per
            // stop in case the receiver froze, not every minute while the car waits.
            if (!stillRestarted) {
                stillRestarted = true;
                restart("الموقع ثابت دقيقة كاملة");
            } else {
                sameCount = 0;
            }
        }
        Core.get(this).onFix(location);
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
        // not needed
    }

    @Override
    public void onProviderEnabled(String provider) {
        Events.add(this, "النظام شغّل " + provider);
    }

    @Override
    public void onProviderDisabled(String provider) {
        Events.add(this, "النظام طفّى " + provider);
    }

    private Notification notification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "تنبيهات الكاميرات", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("الكاميرات شغّال")
                .setContentText("يتابع موقعك عشان التنبيهات ولوحة السرعة")
                .setContentIntent(open)
                .setOngoing(true)
                .build();
    }
}
