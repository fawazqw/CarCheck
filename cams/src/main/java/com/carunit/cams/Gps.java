package com.carunit.cams;

import android.content.Context;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.location.OnNmeaMessageListener;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import com.carunit.shared.Events;

/**
 * The receiver: a reading every second, and what to do when none comes. Works on its own thread,
 * so a busy screen never holds a reading back.
 */
final class Gps implements LocationListener {
    interface Out {
        void onFix(Location l);
    }

    // What the receiver did lately: for the launcher's card, the setup screen and the report.
    static volatile long lastCallback;
    static volatile long lastMove;
    static volatile float lastSpeed = -1f;
    static volatile float lastAccuracy = -1f;
    /** Satellites used and seen; -1 before the first word about them. */
    static volatile int satUsed = -1;
    static volatile int satSeen = -1;
    /** The mean strength of the four strongest satellites in dB-Hz (over 35 good, under 25 weak), -1 unknown. */
    static volatile int signal = -1;
    static volatile int restarts;
    static volatile long lastRestart;
    static volatile String lastWhy = "";
    /** Since when there is no position, 0 while there is one. */
    static volatile long searchingSince;
    static volatile String nmeaState = "";
    static volatile boolean fromNmea;
    static volatile int fixes;

    private static final long COLD_WAIT = 240_000L;

    private final Context app;
    private final Out out;
    private final HandlerThread thread = new HandlerThread("gps");
    private Handler handler;
    private LocationManager lm;
    private GnssStatus.Callback gnss;
    private OnNmeaMessageListener lines;
    private final Nmea nmea = new Nmea();
    private boolean closed;

    private long startedAt;
    private boolean firstFix;
    private long lastNanos;
    private double lastLat = 999;
    private double lastLng = 999;
    private int sameCount;
    /** Wait before restarting a receiver that went quiet after giving readings; doubles each time. */
    private long quietWait = 20_000L;
    /** Since when it uses enough satellites for a position without giving one. */
    private long stuckSince;
    private int stuckTries;

    Gps(Context c, Out out) {
        app = c.getApplicationContext();
        this.out = out;
    }

    /** Throws when the receiver isn't there yet (right after the unit starts). */
    void start() {
        lm = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
        thread.start();
        handler = new Handler(thread.getLooper());
        startedAt = SystemClock.elapsedRealtime();
        lastCallback = startedAt;
        searchingSince = startedAt;
        fromNmea = false;
        lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, thread.getLooper());
        try {
            gnss = new GnssStatus.Callback() {
                @Override
                public void onSatelliteStatusChanged(GnssStatus st) {
                    int used = 0;
                    int n = st.getSatelliteCount();
                    float[] top = new float[4];
                    for (int i = 0; i < n; i++) {
                        if (st.usedInFix(i)) used++;
                        float v = st.getCn0DbHz(i);
                        for (int k = 0; k < 4; k++) {
                            if (v <= top[k]) continue;
                            float out = top[k];
                            top[k] = v;
                            v = out;
                        }
                    }
                    signal = Math.round((top[0] + top[1] + top[2] + top[3]) / 4f);
                    satUsed = used;
                    satSeen = n;
                }
            };
            lm.registerGnssStatusCallback(gnss, handler);
        } catch (Throwable t) {
            gnss = null;
        }
        try {
            lines = new OnNmeaMessageListener() {
                @Override
                public void onNmeaMessage(String message, long timestamp) {
                    onLine(message);
                }
            };
            lm.addNmeaListener(lines, handler);
        } catch (Throwable t) {
            lines = null;
        }
        help();
        handler.postDelayed(watchdog, 5000L);
    }

    void stop() {
        closed = true;
        handler.removeCallbacksAndMessages(null);
        try {
            lm.removeUpdates(this);
            if (gnss != null) lm.unregisterGnssStatusCallback(gnss);
            if (lines != null) lm.removeNmeaListener(lines);
        } catch (Throwable ignored) {
            // already removed
        }
        thread.quitSafely();
        searchingSince = 0;
    }

    /** Asks the system to give the receiver the time and the satellites' places from the internet. */
    private void help() {
        try {
            lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_time_injection", new Bundle());
            lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_xtra_injection", new Bundle());
        } catch (Throwable ignored) {
            // it finds them from the sky, only slower
        }
    }

    /** The satellites' time minus the time since the unit started: the right time whatever its clock says. */
    private static volatile long timeBase;

    /** The time now by the satellites, 0 when not known. */
    static long time() {
        return timeBase == 0 ? 0 : timeBase + SystemClock.elapsedRealtime();
    }

    static String sats() {
        return satSeen < 0 ? "؟" : satUsed + "/" + satSeen;
    }

    /** The satellites with how strong they come in: a weak aerial and a stuck system look alike otherwise. */
    static String sky() {
        return sats() + (signal > 0 ? " إشارتها " + signal : "");
    }

    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            long now = SystemClock.elapsedRealtime();
            long quiet = now - lastCallback;
            nmeaState = nmea.state();
            if (quiet > 4000 && searchingSince == 0) searchingSince = lastCallback;
            if (!firstFix || quiet > 8000) unstick(now, quiet);
            if (firstFix && quiet > quietWait) {
                restart("ما وصلت قراءات من GPS");
                quietWait = Math.min(quietWait * 2, COLD_WAIT);
            }
            handler.postDelayed(this, 5000L);
        }
    };

    /**
     * No position yet. While it is still looking for satellites it is left alone (starting it again
     * starts the search over). But when it already uses enough of them and still hands over nothing,
     * which this unit does for minutes after a restart, it is started again, and the third time with
     * its stored data cleared.
     */
    private void unstick(long now, long quiet) {
        if (satUsed >= 5) {
            if (stuckSince == 0) stuckSince = now;
            long wait = stuckTries == 0 ? 25_000L : stuckTries < 3 ? 60_000L : COLD_WAIT;
            if (now - stuckSince >= wait) {
                stuckTries++;
                stuckSince = now;
                if (stuckTries == 3) {
                    try {
                        lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "delete_aiding_data", null);
                    } catch (Throwable ignored) {
                        // the restart alone then
                    }
                }
                help();
                restart("يستخدم " + sky() + " أقمار وما يعطي موقع (المحاولة " + stuckTries + " · " + nmea.state() + ")");
            }
        } else {
            stuckSince = 0;
            if (!firstFix && quiet > COLD_WAIT) restart("ما فيه قراءة GPS من 4 دقايق (أقمار " + sky() + " · " + nmea.state() + ")");
        }
    }

    private void restart(String why) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastRestart < 15_000L && lastRestart != 0) return;
        lastRestart = now;
        restarts++;
        lastWhy = why;
        lastCallback = now;
        sameCount = 0;
        Events.add(app, "إعادة تشغيل GPS: " + why);
        try {
            lm.removeUpdates(this);
        } catch (Throwable ignored) {
            // not registered
        }
        // Given a moment to really stop: asked again at once it would just go on as it was.
        handler.postDelayed(ask, 1500L);
    }

    private final Runnable ask = new Runnable() {
        @Override
        public void run() {
            if (closed) return;
            try {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, Gps.this, thread.getLooper());
            } catch (Throwable t) {
                handler.postDelayed(this, 5000L);
            }
        }
    };

    /** The launcher's home screen came up (the car was likely just switched on): wake the receiver if it is quiet. */
    void nudge() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                // Only when readings stopped coming, never while it is still finding satellites.
                if (firstFix && SystemClock.elapsedRealtime() - lastCallback > 5_000L) restart("تشغيل السيارة");
            }
        });
    }

    // ---------------------------------------------------------------- readings

    private void onLine(String line) {
        if (!nmea.read(line)) return;
        long now = SystemClock.elapsedRealtime();
        // The system's own readings come first; these only fill in when it gives none.
        if (now - lastSystemFix < 3500L || now - startedAt < 5000L) return;
        // Just found its first satellites: such a position can be a street away and its speed made up.
        if (nmea.hdop > 4 && !fromNmea && now - startedAt < 60_000L) return;
        Location l = new Location("nmea");
        l.setLatitude(nmea.lat);
        l.setLongitude(nmea.lng);
        if (nmea.speed >= 0 && nmea.hdop <= 4) l.setSpeed(nmea.speed);
        if (nmea.bearing >= 0) l.setBearing(nmea.bearing);
        l.setAccuracy(nmea.hdop > 0 ? Math.max(3f, Math.min(40f, nmea.hdop * 5f)) : 10f);
        l.setTime(System.currentTimeMillis());
        l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        if (!fromNmea) {
            fromNmea = true;
            Events.add(app, "الموقع من أسطر المستقبل مباشرة، لأن النظام ما يعطيه (أقمار " + sky() + " · " + nmea.state() + ")");
        }
        take(l, now);
    }

    private long lastSystemFix = -1_000_000L;

    @Override
    public void onLocationChanged(Location l) {
        if (l == null || closed) return;
        long now = SystemClock.elapsedRealtime();
        lastSystemFix = now;
        if (fromNmea) {
            fromNmea = false;
            Events.add(app, "رجع النظام يعطي الموقع");
        }
        // 2024 or later: a receiver that has just started can hand over an old date.
        if (l.getTime() > 1_704_067_200_000L) timeBase = l.getTime() - l.getElapsedRealtimeNanos() / 1_000_000L;
        // The same reading handed over again and again (some units do after they wake up).
        long nanos = l.getElapsedRealtimeNanos();
        sameCount = nanos != 0 && nanos == lastNanos ? sameCount + 1 : 0;
        lastNanos = nanos;
        take(l, now);
        if (sameCount >= 5) restart("قراءة GPS ما تتغير");
    }

    private void take(Location l, long now) {
        if (!firstFix) {
            firstFix = true;
            Events.add(app, "أول قراءة GPS بعد " + (now - startedAt) / 1000 + " ث · أقمار " + sky()
                    + " · دقة " + Math.round(l.getAccuracy()) + " م · " + nmea.state());
            if (now - startedAt > 100_000L) SysLog.snap(app, "position after " + (now - startedAt) / 1000 + " s");
        } else if (searchingSince != 0 && now - searchingSince > 15_000L) {
            Events.add(app, "رجع الموقع بعد انقطاع " + (now - searchingSince) / 1000 + " ث · أقمار " + sky() + " · دقة " + Math.round(l.getAccuracy()) + " م");
            if (now - searchingSince > 100_000L) SysLog.snap(app, "position back after " + (now - searchingSince) / 1000 + " s");
        }
        searchingSince = 0;
        stuckSince = 0;
        stuckTries = 0;
        lastCallback = now;
        quietWait = 20_000L;
        fixes++;
        lastSpeed = l.hasSpeed() ? l.getSpeed() * 3.6f : -1f;
        lastAccuracy = l.hasAccuracy() ? l.getAccuracy() : -1f;
        if (l.getLatitude() != lastLat || l.getLongitude() != lastLng || l.getSpeed() > 0.5f) lastMove = now;
        lastLat = l.getLatitude();
        lastLng = l.getLongitude();
        out.onFix(l);
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
        // not needed
    }

    @Override
    public void onProviderEnabled(String provider) {
        Events.add(app, "النظام شغّل " + provider);
    }

    @Override
    public void onProviderDisabled(String provider) {
        Events.add(app, "النظام طفّى " + provider);
    }
}
