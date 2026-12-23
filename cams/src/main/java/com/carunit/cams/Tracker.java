package com.carunit.cams;

import com.carunit.shared.Events;
import com.carunit.shared.Health;
import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.IBinder;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;

/**
 * Runs while the unit is on: keeps the receiver's readings coming (Gps) and hands them to the
 * engine, tells the launcher every few seconds that it is alive even with no position, and keeps
 * the diary of how it goes.
 */
public class Tracker extends Service implements Gps.Out {
    private static final String CHANNEL = "tracking";
    static volatile boolean running;

    private static Tracker self;
    private final Handler watch = new Handler(Looper.getMainLooper());
    private Gps gps;
    private long lastMinute;
    private long lastLine;
    private String lastState = "";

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
        gps = new Gps(this, this);
        startGps();
        OverlayHost.quiet();
        shake = new Shake(this);
        if (shake.start(watch)) Events.add(this, "المسجل فيه حساس حركة");
        SysLog.start(this);
        watch.post(beat);
    }

    private void startGps() {
        try {
            gps.start();
            Events.add(this, "بدأت خدمة الموقع");
        } catch (SecurityException | IllegalArgumentException e) {
            // Right after the unit starts, GPS may not be there yet: try again shortly.
            Events.add(this, "خدمة الموقع ما قدرت تبدأ: " + e.getClass().getSimpleName() + " " + e.getMessage() + "، أحاول بعد 5 ث");
            gps.stop();
            gps = new Gps(this, this);
            watch.postDelayed(new Runnable() {
                @Override
                public void run() {
                    startGps();
                }
            }, 5000L);
        }
    }

    @Override
    public void onFix(android.location.Location l) {
        Core.get(this).onFix(l);
    }

    /** Every five seconds. */
    private final Runnable beat = new Runnable() {
        @Override
        public void run() {
            watch.postDelayed(this, 5000L);
            long now = SystemClock.elapsedRealtime();
            Core core = Core.get(Tracker.this);
            // No reading for a while: the launcher still hears from us, with what the receiver is doing.
            if (!Core.fresh(core.live(), 4000L)) Shared.toHome(Tracker.this, core.live());
            if (beats++ % 3 == 0) alive(core);
            listen(core, now);
            if (now - lastMinute >= 60_000L) {
                lastMinute = now;
                minute(core, now);
                // Starts by itself after the permission was given, or when the log's reader ended.
                SysLog.start(Tracker.this);
            }
        }
    };

    private int beats;
    private Shake shake;
    private final Silence silence = new Silence();

    /** Says it when there is no position, so no alerts, and when they are back. */
    private void listen(Core core, long now) {
        Engine.Live l = core.live();
        boolean fix = Core.fresh(l, 5000L);
        SysLog.searching(!fix);
        int what = silence.look(now, SystemClock.uptimeMillis(), fix, l.kmh);
        if (what == Silence.NOTHING) return;
        if (what == Silence.FORGET) {
            OverlayHost.quiet();
            return;
        }
        boolean lost = what == Silence.LOST;
        boolean say = Prefs.silenceNote(this);
        Events.add(this, lost ? "التنبيهات واقفة: ما فيه موقع · أقمار " + Gps.sky() + " · " + Gps.nmeaState + (say ? "" : " (الإشعار مطفي)")
                : "رجعت التنبيهات");
        if (!say) return;
        if (Prefs.sounds(this)) core.sound(lost ? Engine.SOUND_LOST : Engine.SOUND_BACK, -1);
        OverlayHost.silence(lost);
    }

    /** Off the main thread: it writes to the disk. */
    private void alive(final Core core) {
        final Engine.Live l = core.live();
        final int kmh = Core.fresh(l, 20_000L) ? Math.round(l.kmh) : -1;
        final int jolt = shake.take();
        core.onWorker(new Runnable() {
            @Override
            public void run() {
                String line = Health.alive(core.app, kmh, jolt);
                if (line == null) return;
                java.util.List<Health.Reboot> r = Health.parse(line);
                if (r.isEmpty()) return;
                Events.add(core.app, (r.get(0).driving() ? "!! المسجل كله طفى وأنت تسوق واشتغل من جديد: آخر لحظة "
                        : "المسجل اشتغل من جديد (كان طافي بالكامل، مو سكون): آخر لحظة ") + r.get(0).text());
                String was = Health.lastMinutes(core.app);
                if (!was.isEmpty()) Events.add(core.app, "آخر دقايقه (حرارة/ذاكرة/هزة/سرعة كل 15 ث): " + was);
            }
        });
    }

    /**
     * What came in and what went out. A drive that goes well is one line every ten minutes; a line
     * comes sooner when something in it changed (the position came or went, the launcher, the windows).
     */
    private void minute(Core core, long now) {
        Engine.Live l = core.live();
        OverlayHost h = OverlayHost.instance;
        boolean fix = Core.fresh(l, 10_000L);
        String state = (fix ? "موقع" : "بدون موقع") + (Gps.fromNmea ? " (من أسطر المستقبل)" : "")
                + " · الرئيسية ظاهرة " + App.yesNo(Prefs.homeShown(this))
                + " · النوافذ " + (h == null ? "ما فيه" : h.viaAccessibility ? "إمكانية الوصول" : "فوق التطبيقات");
        boolean few = fix && Gps.fixes < 40;
        if (!state.equals(lastState) || !fix || few || now - lastLine >= 600_000L) {
            lastLine = now;
            lastState = state;
            Events.add(this, "دقيقة: " + state + " · قراءات " + Gps.fixes + " · للواجهة " + Shared.sent
                    + " · كلمات الواجهة " + HomeShown.heard
                    + (fix ? " · السرعة " + Math.round(l.kmh) + " · الحد " + (l.limit > 0 ? l.limit : "—")
                    + " · الطريق " + (l.road == null || l.road.isEmpty() ? "—" : l.road) + " " + Math.round(l.sure * 100) + "%" : "")
                    + " · معالجة " + Core.lastStepMs + " مث"
                    + " · أقمار " + Gps.sky() + (Gps.lastAccuracy >= 0 && fix ? " · دقة " + Math.round(Gps.lastAccuracy) + " م" : "")
                    + (fix ? "" : " · " + Gps.nmeaState) + " · حرارة " + Health.temperature(this) + "°");
        }
        Gps.fixes = 0;
        Shared.sent = 0;
        HomeShown.heard = 0;
    }

    /** The launcher's home screen came up: wake the receiver if it is quiet. */
    static void nudge() {
        Tracker t = self;
        if (t != null && t.gps != null) t.gps.nudge();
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
        if (shake != null) shake.stop();
        if (gps != null) gps.stop();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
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
