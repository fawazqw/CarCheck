package com.carunit.cams;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.location.Location;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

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
        long now = System.currentTimeMillis();
        long up = android.os.SystemClock.elapsedRealtime();
        if (lastUp != 0) {
            long jump = (now - lastWall) - (up - lastUp);
            if (Math.abs(jump) > 60_000L) Events.add(app, "تغير وقت الجهاز " + (jump > 0 ? "قدّام " : "ورا ") + Math.abs(jump) / 60_000L + " د");
        }
        lastWall = now;
        lastUp = up;
        long t0 = android.os.SystemClock.elapsedRealtime();
        long nanos = loc.getElapsedRealtimeNanos();
        if (nanos > 0) lastFixAgeMs = (android.os.SystemClock.elapsedRealtimeNanos() - nanos) / 1_000_000L;
        Engine.Live l;
        try {
            l = engine.step(loc.getLatitude(), loc.getLongitude(), loc.getSpeed(), loc.hasSpeed(),
                    loc.getBearing(), loc.hasBearing(), now, this, roads, config(), this);
        } catch (Throwable t) {
            return;
        } finally {
            lastStepMs = android.os.SystemClock.elapsedRealtime() - t0;
        }
        live = l;
        if (now - lastSave > 60_000L) {
            lastSave = now;
            Prefs.setLast(app, l.lat, l.lng);
        }
        final Engine.Live out = l;
        main.post(new Runnable() {
            @Override
            public void run() {
                for (Watcher w : watchers) w.onLive(out);
                // Always to the launcher: its card listens only while its home screen shows, so it
                // never depends on having heard when the home screen came up (that word could be
                // missed when the unit starts, and the card stayed hidden).
                Shared.toHome(app, out);
                note(out);
                if (firstStep) {
                    firstStep = false;
                    Events.add(app, "أول معالجة: سرعة " + Math.round(out.kmh) + "، الطريق " + (out.road == null || out.road.isEmpty() ? "—" : out.road)
                            + "، الحد " + (out.limit > 0 ? out.limit : "—") + "، أرسلت للواجهة");
                }
            }
        });
    }

    private String lastAlertId;
    private int lastLimit = -1;
    private long lastOverNote;

    /** Diary lines for a drive: each camera alert and its end, each limit change, speeding past detection. */
    private void note(Engine.Live l) {
        String id = l.alert != null && l.alert.site != null ? l.alert.site.id : null;
        if (id != null && !id.equals(lastAlertId)) {
            Events.add(app, "تنبيه: " + Site.typeName(l.alert.site.type) + " " + id + " على بعد " + l.alert.dist + " م · سرعتك "
                    + Math.round(l.kmh) + " · الرصد " + l.alert.detect + (l.alert.maybe ? " · محتمل" : "") + (l.alert.muted ? " · مكتوم" : ""));
        } else if (id == null && lastAlertId != null) {
            Events.add(app, "انتهى تنبيه " + lastAlertId + " · سرعتك " + Math.round(l.kmh));
        }
        lastAlertId = id;
        if (l.hasFix && l.limit != lastLimit) {
            if (lastLimit >= 0) {
                Events.add(app, "صار الحد " + (l.limit > 0 ? String.valueOf(l.limit) : "—") + " (كان " + (lastLimit > 0 ? String.valueOf(lastLimit) : "—")
                        + ") · الطريق " + (l.road == null || l.road.isEmpty() ? "—" : l.road));
            }
            lastLimit = l.limit;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        if (l.overDetect && now - lastOverNote > 60_000L) {
            lastOverNote = now;
            Events.add(app, "فوق سرعة الرصد: " + Math.round(l.kmh) + " والحد " + l.limit);
        }
    }

    private Engine.Config config() {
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

    /**
     * Finds the road each site sits on and the direction it watches: a direction from the file (or
     * the dialog) is snapped to the nearer direction of travel on the road there, or both ways when
     * neither is near; with no direction, a one-way carriageway gives its travel direction, unless
     * the two carriageways of a divided road are equally near (then both ways).
     */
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
        Map<String, String> keys = new HashMap<>();
        Map<String, Integer> autos = new HashMap<>();
        Map<String, Integer> snapped = new HashMap<>();
        for (Site s : need) {
            List<Roads.Match> cands;
            try {
                cands = r.candidates(s.lat, s.lng, 40);
            } catch (RuntimeException ignored) {
                cands = new java.util.ArrayList<>();
            }
            Roads.Match m = null;
            try {
                m = r.match(s.lat, s.lng, 0, false, 35, -1);
            } catch (RuntimeException ignored) {
                m = null;
            }
            keys.put(s.id, m == null ? "" : m.key);
            if (s.bearing >= 0) {
                int b = snap(s.bearing, cands);
                if (b != s.bearing) snapped.put(s.id, b);
            } else if (m != null) {
                int t = Roads.travel(m);
                if (t >= 0 && !dividedHere(m, t, cands)) autos.put(s.id, t);
            }
        }
        store.setRoadKeys(keys, autos, snapped, !more);
        if (more) queueMatch();
    }

    /** The direction of travel nearest the written one, from the roads within reach; BOTH when none is near. */
    static int snap(int written, List<Roads.Match> cands) {
        if (cands.isEmpty()) return written;
        int best = -1;
        double bestDiff = 999;
        double nearest = cands.get(0).dist;
        for (Roads.Match m : cands) {
            if (m.dist > nearest + 25) break;
            int t = Roads.travel(m);
            int[] dirs = t >= 0 ? new int[]{t} : new int[]{(int) Math.round(m.bearing + 360) % 360, (int) Math.round(m.bearing + 180) % 360};
            for (int d : dirs) {
                double diff = Geo.diff(d, written);
                if (diff < bestDiff) {
                    bestDiff = diff;
                    best = d;
                }
            }
        }
        if (best < 0) return written;
        // Across the road (as near one way as the other): watch both ways.
        if (bestDiff > 80) return Site.BOTH;
        return best;
    }

    /** True when another carriageway going the other way is about as near as the matched one. */
    private static boolean dividedHere(Roads.Match m, int travel, List<Roads.Match> cands) {
        for (Roads.Match o : cands) {
            if (o.way == m.way || o.way.id == m.way.id) continue;
            int t = Roads.travel(o);
            if (t < 0) continue;
            if (Geo.diff(t, travel) < 120) continue;
            if (Math.abs(o.dist - m.dist) <= 12) return true;
        }
        return false;
    }
}
