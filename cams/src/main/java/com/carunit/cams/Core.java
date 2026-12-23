package com.carunit.cams;

import com.carunit.shared.Events;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.location.Location;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Ties the parts together: sites, roads, the alert engine (on its own thread), sounds, and
 * the screens and overlays that watch the results.
 */
final class Core implements Engine.Sites, Engine.Out, SiteStore.Listener {
    interface Watcher {
        void onLive(Engine.Live l);

        void onPrompt(Site s, boolean stale);
    }

    private static Core instance;

    static synchronized Core get(Context c) {
        if (instance == null) instance = new Core(c.getApplicationContext());
        return instance;
    }

    /** The running core, or null when it was not started in this process (for the report). */
    static synchronized Core peek() {
        return instance;
    }

    final Context app;
    final SiteStore store;
    private final Handler worker;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Engine engine = new Engine();
    private final Beeper beeper;
    private final List<Watcher> watchers = new CopyOnWriteArrayList<>();
    private volatile Roads roads;
    private volatile boolean roadsReady;
    private volatile Engine.Live live = new Engine.Live();
    private long lastSave;

    private Core(Context c) {
        app = c;
        store = SiteStore.get(c);
        HandlerThread t = new HandlerThread("cams");
        t.start();
        worker = new Handler(t.getLooper());
        beeper = new Beeper(c);
        store.addListener(this);
        Prefs.sp(c).registerOnSharedPreferenceChangeListener(prefsChanged);
        Events.add(c, "بدأ تطبيق الكاميرات (" + store.count() + " موقع)");
        worker.post(new Runnable() {
            @Override
            public void run() {
                openRoads();
                matchSites();
            }
        });
    }

    // ---------------------------------------------------------------- what screens use

    Engine.Live live() {
        return live;
    }

    /** Whether a state is of the last few moments. */
    static boolean fresh(Engine.Live l, long within) {
        return l != null && l.hasFix && SystemClock.elapsedRealtime() - l.time < within;
    }

    void onWorker(Runnable r) {
        worker.post(r);
    }

    Roads roads() {
        return roads;
    }

    boolean roadsReady() {
        return roadsReady;
    }

    void addWatcher(Watcher w) {
        if (!watchers.contains(w)) watchers.add(w);
    }

    void removeWatcher(Watcher w) {
        watchers.remove(w);
    }

    /**
     * Only the newest reading is worked on: when the worker is busy (opening the roads, matching the
     * sites after an update) the readings that pile up are dropped instead of being worked through
     * one by one, which left the screen minutes behind the car (speed 0 from the parking spot).
     */
    private final java.util.concurrent.atomic.AtomicReference<Location> pendingFix = new java.util.concurrent.atomic.AtomicReference<>();

    private final Runnable stepLatest = new Runnable() {
        @Override
        public void run() {
            Location l = pendingFix.getAndSet(null);
            if (l != null) step(l);
        }
    };

    /** For the setup screen: how long the last reading took to work on, and how old it was by then. */
    static volatile long lastStepMs;
    static volatile long lastFixAgeMs;
    static volatile int dropped;

    void onFix(final Location loc) {
        if (pendingFix.getAndSet(loc) == null) worker.post(stepLatest);
        else dropped++;
    }

    // ---------------------------------------------------------------- the drive around a mistake

    private static final String TRACKS = "tracks.txt";
    private final Track track = new Track();
    private String oddWhy;
    private String oddWhen;
    private long oddAt;
    private long oddLast = -1_000_000L;
    private String seenAlert = "";
    private long seenAlertAt;

    private final Runnable writeTrack = new Runnable() {
        @Override
        public void run() {
            if (oddWhy == null) return;
            String text = track.text(oddWhy, oddWhen, oddAt);
            oddWhy = null;
            if (track.isEmpty()) return;
            try {
                File f = new File(app.getFilesDir(), TRACKS);
                if (f.length() > 300_000L) {
                    String half = com.carunit.shared.Report.readFile(f, 150_000);
                    int cut = half.indexOf("\n" + Track.HEAD);
                    text = (cut >= 0 ? half.substring(cut + 1) : "") + text;
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
                OutputStream o = new FileOutputStream(f, true);
                try {
                    o.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } finally {
                    o.close();
                }
            } catch (Throwable t) {
                Events.add(app, "ما قدرت أحفظ المسار: " + t);
            }
        }
    };

    /** On the worker: something looked wrong. The drive up to now and the next 20 seconds are kept. */
    private void odd(String why, boolean asked) {
        if (!Prefs.saveTracks(app)) return;
        long now = SystemClock.elapsedRealtime();
        if (oddWhy != null) {
            oddWhy += " + " + why;
            return;
        }
        if (!asked && now - oddLast < 120_000L) return;
        oddLast = now;
        oddAt = now;
        oddWhy = why;
        oddWhen = com.carunit.shared.Report.stamp(System.currentTimeMillis());
        worker.postDelayed(writeTrack, 20_000L);
    }

    /** Switched off in the settings: what was kept goes too. */
    void forgetTracks() {
        worker.post(new Runnable() {
            @Override
            public void run() {
                oddWhy = null;
                //noinspection ResultOfMethodCallIgnored
                new File(app.getFilesDir(), TRACKS).delete();
            }
        });
    }

    /** The kept drives, for the report. */
    static String tracks(Context c) {
        return com.carunit.shared.Report.readFile(new File(c.getFilesDir(), TRACKS), 400_000);
    }

    /** "Something happened now", from the launcher's button. */
    void mark() {
        worker.post(new Runnable() {
            @Override
            public void run() {
                Engine.Live l = live;
                boolean fix = fresh(l, 10_000L);
                OverlayHost h = OverlayHost.instance;
                Events.add(app, "★★ ضغطت «صار شي الحين» · " + (fix ? "السرعة " + Math.round(l.kmh) + " · الطريق "
                        + (l.road == null || l.road.isEmpty() ? "—" : l.road) + " " + Math.round(l.sure * 100) + "% · الحد " + (l.limit > 0 ? l.limit : "—")
                        : "ما فيه موقع") + (fix && l.alert != null ? " · ينبه عن " + l.alert.site.id + " على بعد " + l.alert.dist : "")
                        + (l.next != null ? " · الجاية " + l.next.id + " بعد " + l.nextDist : "")
                        + " · أقمار " + Gps.sky() + " · " + Gps.nmeaState + " · حرارة " + com.carunit.shared.Health.temperature(app) + "°"
                        + " · النوافذ: " + (h == null ? "ما فيه" : h.state()));
                odd("ضغطت «صار شي الحين»", true);
                SysLog.snap(app, "the button was pressed");
            }
        });
    }

    /** "Not on my road", from the bubble: this camera no longer alerts from the road the car is on. */
    void notMine() {
        worker.post(new Runnable() {
            @Override
            public void run() {
                String[] r = engine.notMine(SystemClock.elapsedRealtime());
                if (r == null) return;
                odd("«مو على طريقي» عن " + r[0], true);
                if (!r[1].isEmpty()) store.setAway(r[0], r[1]);
                Events.add(app, "قلت إن " + r[0] + " مو على طريقك: " + (r[1].isEmpty() ? "ما عرفت الطريق، سكّتها هالمرة بس" : "ما بينبهك منها على هالطريق (" + r[1] + ")"));
            }
        });
    }

    void muteCurrent() {
        worker.post(new Runnable() {
            @Override
            public void run() {
                engine.muteCurrent();
            }
        });
    }

    /** The answer to "was there a camera?" (stale=false) or "is it still there?" (stale=true). */
    void answer(final String id, final boolean stale, final boolean yes) {
        worker.post(new Runnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();
                Events.add(app, "جوابك عن " + id + (stale ? " (لازالت موجودة؟)" : " (فيه كاميرا؟)") + ": " + (yes ? "نعم" : "لا"));
                if (yes) store.setConfirmed(id, true, now);
                else if (stale) store.setConfirmed(id, false, now);
                // "No camera": with "once per site", leave it alone for 30 days.
                if (!yes) Prefs.setNoAskUntil(app, id, now + 30 * Engine.DAY);
            }
        });
    }

    void testSound() {
        worker.post(new Runnable() {
            @Override
            public void run() {
                beeper.play(Engine.SOUND_START, -1);
            }
        });
    }

    /** Plays a camera type's first-alert sound now (the settings screen's ▶). */
    void previewSound(final int type) {
        worker.post(new Runnable() {
            @Override
            public void run() {
                beeper.play(Engine.SOUND_START, type);
            }
        });
    }

    static long endOfDay(long now) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(java.util.Calendar.HOUR_OF_DAY, 23);
        c.set(java.util.Calendar.MINUTE, 59);
        c.set(java.util.Calendar.SECOND, 59);
        return c.getTimeInMillis();
    }

    // ---------------------------------------------------------------- engine

    private boolean firstStep = true;
    private long lastWall;
    private long lastUp;

    private void step(Location loc) {
        long wall = System.currentTimeMillis();
        long up = SystemClock.elapsedRealtime();
        if (lastUp != 0) {
            long jump = (wall - lastWall) - (up - lastUp);
            if (Math.abs(jump) > 60_000L) Events.add(app, "تغير وقت الجهاز " + (jump > 0 ? "قدّام " : "ورا ") + Math.abs(jump) / 60_000L + " د");
        }
        lastWall = wall;
        lastUp = up;
        long nanos = loc.getElapsedRealtimeNanos();
        if (nanos > 0) lastFixAgeMs = (SystemClock.elapsedRealtimeNanos() - nanos) / 1_000_000L;
        Engine.Live l;
        try {
            l = engine.step(loc.getLatitude(), loc.getLongitude(), loc.getSpeed(), loc.hasSpeed(),
                    loc.getBearing(), loc.hasBearing(), loc.hasAccuracy() ? loc.getAccuracy() : 0, up, wall, this, roads, config(), this);
        } catch (Throwable t) {
            // One bad reading must not stop the next; the first few of each kind are kept.
            if (stepErrors++ < 5) Events.add(app, "!! خطأ في المعالجة: " + t + " · " + (t.getStackTrace().length > 0 ? t.getStackTrace()[0] : ""));
            return;
        } finally {
            lastStepMs = SystemClock.elapsedRealtime() - up;
        }
        live = l;
        Engine.Alert a = l.alert;
        track.add(up, loc.getLatitude(), loc.getLongitude(), l.kmh, loc.hasBearing() ? loc.getBearing() : -1,
                loc.hasAccuracy() ? loc.getAccuracy() : -1, l.roadKey == null ? null : l.roadKey + " " + l.road, l.sure,
                a == null ? null : a.site.id + "@" + a.dist);
        String now = a == null ? "" : a.site.id;
        if (!now.isEmpty()) {
            // Right after another camera's alert it is not late, only waiting for its turn.
            boolean turn = up - seenAlertAt < 8000L;
            if (!now.equals(seenAlert) && !turn && l.kmh >= 50 && a.dist < a.total * 0.4) odd("بدأ متأخر: " + now + " على بعد " + a.dist, false);
            seenAlert = now;
            seenAlertAt = up;
        }
        if (up - lastSave > 60_000L || lastSave == 0) {
            lastSave = up;
            Prefs.setLast(app, l.lat, l.lng);
        }
        main.removeCallbacks(tell);
        main.post(tell);
    }

    private int stepErrors;

    /** Hands the newest state to the windows, the screens and the launcher. */
    private final Runnable tell = new Runnable() {
        @Override
        public void run() {
            Engine.Live l = live;
            for (Watcher w : watchers) w.onLive(l);
            // Always to the launcher: its card listens only while its home screen shows, so it
            // never depends on having heard when the home screen came up (that word could be
            // missed when the unit starts, and the card stayed hidden).
            Shared.toHome(app, l);
            note(l);
            if (firstStep) {
                firstStep = false;
                Events.add(app, "أول معالجة: سرعة " + Math.round(l.kmh) + "، الطريق " + (l.road == null || l.road.isEmpty() ? "—" : l.road)
                        + "، الحد " + (l.limit > 0 ? l.limit : "—") + "، أرسلت للواجهة");
            }
        }
    };

    private int lastLimit = -1;
    private String limitRoad = "";
    private long overSince;
    private int overTop;
    private int overLimit;

    /** Diary lines for a drive (the engine writes the alerts): each limit change, each stretch past detection. */
    private void note(Engine.Live l) {
        if (l.hasFix && l.limit != lastLimit) {
            String road = l.road == null || l.road.isEmpty() ? "—" : l.road;
            if (lastLimit >= 0) {
                Events.add(app, "صار الحد " + (l.limit > 0 ? String.valueOf(l.limit) : "—") + " (كان " + (lastLimit > 0 ? String.valueOf(lastLimit) : "—")
                        + ") · الطريق " + road + (limitRoad.equals(road) ? "" : " (كان " + limitRoad + ")") + " · سرعتك " + Math.round(l.kmh));
            }
            lastLimit = l.limit;
        }
        limitRoad = l.road == null || l.road.isEmpty() ? "—" : l.road;
        // One line for a whole stretch over the detection speed, when it ends.
        long now = SystemClock.elapsedRealtime();
        if (l.overDetect) {
            if (overSince == 0) {
                overSince = now;
                overTop = 0;
            }
            overTop = Math.max(overTop, Math.round(l.kmh));
            overLimit = l.limit;
        } else if (overSince != 0) {
            if (now - overSince > 5000) {
                Events.add(app, "فوق سرعة الرصد " + (now - overSince) / 1000 + " ث: وصلت " + overTop + " والحد " + overLimit);
            }
            overSince = 0;
        }
    }

    /** The settings as the engine takes them, read again only after one of them changed. */
    private volatile Engine.Config config;
    private volatile int configChange;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener prefsChanged =
            new android.content.SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(android.content.SharedPreferences sp, String key) {
                    configChange++;
                    config = null;
                }
            };

    private Engine.Config config() {
        Engine.Config have = config;
        if (have != null) return have;
        int change = configChange;
        Engine.Config c = new Engine.Config();
        for (int t = 0; t < Site.CAM_TYPES; t++) {
            c.on[t] = Prefs.typeOn(app, t);
            c.dist[t] = Prefs.dist(app, t);
        }
        c.maybeMode = Prefs.maybeMode(app);
        c.recheckDays = Prefs.recheckDays(app);
        c.overBeep = Prefs.overBeep(app);
        c.sounds = Prefs.sounds(app);
        c.limitHold = Prefs.limitHold(app);
        c.limitSwitch = Prefs.limitSwitch(app);
        c.distBySpeed = Prefs.distBySpeed(app);
        for (int b = 0; b < c.speedDist.length; b++) c.speedDist[b] = Prefs.speedDist(app, b);
        c.roadFocus = Prefs.roadFocus(app);
        if (change == configChange) config = c;
        return c;
    }

    @Override
    public List<Site> near(double lat, double lng, double radius) {
        return store.near(lat, lng, radius);
    }

    @Override
    public List<Site> onRoad(String key) {
        return store.onRoad(key);
    }

    @Override
    public void sound(int kind, int type) {
        beeper.play(kind, type);
    }

    @Override
    public void info(String what) {
        Events.add(app, what);
        if (what.startsWith("انتهى تنبيه") || what.startsWith("مريت جنب")) odd(what, false);
    }

    @Override
    public void passed(final Site s, final boolean stale) {
        long now = System.currentTimeMillis();
        if (!stale) {
            int mode = Prefs.askMode(app);
            if (mode == Prefs.ASK_NEVER) return;
            if (mode == Prefs.ASK_ONCE && Prefs.noAskUntil(app, s.id) > now) return;
        }
        // At most one question every five minutes.
        if (now - Prefs.lastAsk(app) < 5 * 60_000L && now >= Prefs.lastAsk(app)) return;
        Prefs.setLastAsk(app, now);
        Events.add(app, "أسأل عن " + s.id + (stale ? " (هل لازالت موجودة)" : " (موقع محتمل)"));
        // Not answered: not again the same day.
        if (!stale) Prefs.setNoAskUntil(app, s.id, endOfDay(now));
        main.post(new Runnable() {
            @Override
            public void run() {
                for (Watcher w : watchers) w.onPrompt(s, stale);
            }
        });
    }

    @Override
    public void onSitesChanged() {
        worker.post(new Runnable() {
            @Override
            public void run() {
                queueMatch();
            }
        });
    }

    // ---------------------------------------------------------------- roads

    /** Copies the bundled roads file out of the app (once per app version) and opens it. */
    private void openRoads() {
        try {
            File f = new File(app.getFilesDir(), "roads.bin");
            String stamp = "";
            try {
                PackageInfo pi = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
                stamp = pi.versionCode + ":" + pi.lastUpdateTime;
            } catch (Throwable ignored) {
                // use an empty stamp
            }
            if (!f.exists() || !stamp.equals(Prefs.roadsStamp(app))) {
                File tmp = new File(app.getFilesDir(), "roads.tmp");
                InputStream in = app.getAssets().open("roads/hail.bin");
                OutputStream out = new FileOutputStream(tmp);
                try {
                    byte[] b = new byte[65536];
                    int n;
                    while ((n = in.read(b)) > 0) out.write(b, 0, n);
                } finally {
                    in.close();
                    out.close();
                }
                if (f.exists() && !f.delete()) throw new IllegalStateException("old roads file");
                if (!tmp.renameTo(f)) throw new IllegalStateException("rename");
                Prefs.setRoadsStamp(app, stamp);
                store.clearRoadKeys();
                Events.add(app, "نسخت الخريطة بعد التحديث، وبيعاد ربط المواقع");
            }
            roads = Roads.open(f);
            Events.add(app, "الخريطة جاهزة");
        } catch (Throwable t) {
            roads = null;
            Events.add(app, "الخريطة ما فتحت: " + t);
        }
        roadsReady = true;
    }

    /** Finds the road each camera belongs to and the direction it watches (see Placement). */
    private boolean matchQueued;

    private final Runnable matchTask = new Runnable() {
        @Override
        public void run() {
            matchQueued = false;
            matchSites();
        }
    };

    /** On the worker: queues a matching round unless one is waiting already. */
    private void queueMatch() {
        if (matchQueued) return;
        matchQueued = true;
        worker.post(matchTask);
    }

    private static final int MATCH_CHUNK = 40;

    private void matchSites() {
        Roads r = roads;
        if (r == null) return;
        List<Site> all = store.needingRoad();
        if (all.isEmpty()) return;
        // A few at a time, so the readings of the car get worked on in between.
        boolean more = all.size() > MATCH_CHUNK;
        List<Site> need = more ? all.subList(0, MATCH_CHUNK) : all;
        Map<String, Placement> places = new HashMap<>();
        for (Site s : need) {
            try {
                places.put(s.id, Placement.of(r, s));
            } catch (RuntimeException e) {
                Placement none = new Placement();
                none.bearing = s.bearing;
                places.put(s.id, none);
            }
        }
        store.place(places, !more);
        if (more) queueMatch();
        else Events.add(app, "ربطت الكاميرات بطرقها");
    }
}
