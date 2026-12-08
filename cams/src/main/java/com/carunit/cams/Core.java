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

    void onFix(final Location loc) {
        worker.post(new Runnable() {
            @Override
            public void run() {
                step(loc);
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
                if (yes) store.setConfirmed(id, true, now);
                else if (stale) store.setConfirmed(id, false, now);
            }
        });
    }

    void testSound() {
        worker.post(new Runnable() {
            @Override
            public void run() {
                beeper.play(Engine.SOUND_START);
            }
        });
    }

    // ---------------------------------------------------------------- engine

    private void step(Location loc) {
        long now = System.currentTimeMillis();
        Engine.Live l;
        try {
            l = engine.step(loc.getLatitude(), loc.getLongitude(), loc.getSpeed(), loc.hasSpeed(),
                    loc.getBearing(), loc.hasBearing(), now, this, roads, config(), this);
        } catch (Throwable t) {
            return;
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
            }
        });
    }

    private Engine.Config config() {
        Engine.Config c = new Engine.Config();
        for (int t = 0; t < 3; t++) {
            c.on[t] = Prefs.typeOn(app, t);
            c.dist[t] = Prefs.dist(app, t);
        }
        c.maybeMode = Prefs.maybeMode(app);
        c.pct = Prefs.detectPct(app);
        c.recheckDays = Prefs.recheckDays(app);
        c.askMaybe = Prefs.askMaybe(app);
        c.overBeep = Prefs.overBeep(app);
        c.sounds = Prefs.sounds(app);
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
    public void sound(int kind) {
        beeper.play(kind);
    }

    @Override
    public void passed(final Site s, final boolean stale) {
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
                matchSites();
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
            }
            roads = Roads.open(f);
        } catch (Throwable t) {
            roads = null;
        }
        roadsReady = true;
    }

    /** Finds the road each site sits on, and the travel direction when it is a one-way carriageway. */
    private void matchSites() {
        Roads r = roads;
        if (r == null) return;
        List<Site> need = store.needingRoad();
        if (need.isEmpty()) return;
        Map<String, String> keys = new HashMap<>();
        Map<String, Integer> bearings = new HashMap<>();
        for (Site s : need) {
            Roads.Match m = null;
            try {
                m = r.match(s.lat, s.lng, 0, false, 35, -1);
            } catch (RuntimeException ignored) {
                m = null;
            }
            keys.put(s.id, m == null ? "" : m.key);
            if (m != null) {
                if ((m.way.flags & Roads.ONEWAY) != 0) bearings.put(s.id, (int) Math.round(m.bearing) % 360);
                else if ((m.way.flags & Roads.ONEWAY_BACK) != 0) bearings.put(s.id, (int) Math.round(m.bearing + 180) % 360);
            }
        }
        store.setRoadKeys(keys, bearings);
    }
}
