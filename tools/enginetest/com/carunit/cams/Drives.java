package com.carunit.cams;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Many random drives through the real map of Hail with made-up cameras on its main roads, seen
 * through a noisy GPS. Fails when the car is put on the wrong road, when cameras of other roads
 * alert, or when cameras of its own road do not, more often than they should.
 */
public class Drives {
    private static final class Own {
        Roads.Way way;
        int dir;
    }

    public static void main(String[] a) throws Exception {
        final Roads r = Roads.open(new File(a[0]));
        World w = new World(r, 7);
        List<Roads.Way> any = w.all(27.42, 41.55, 27.62, 41.82);
        List<Roads.Way> main = new ArrayList<>();
        for (Roads.Way x : any) if (x.cls <= Roads.SECONDARY && (x.flags & (Roads.LINK | Roads.ROUNDABOUT)) == 0) main.add(x);
        final List<Site> cams = new ArrayList<>();
        Map<String, Own> own = new HashMap<>();
        double gone = 0;
        for (Roads.Way x : main) {
            for (int i = 0; i + 1 < x.lat.length; i++) {
                Matcher.Spot s = World.spot(x, x.forward() ? i : i + 1, x.forward() ? 1 : -1, 0.5);
                gone += s.length();
                if (gone < 1200 || s.length() < 5) continue;
                gone = 0;
                Site c = new Site();
                c.id = "C" + cams.size();
                double[] at = World.beside(s.lat(), s.lng(), s.bearing(), 7 + w.rnd.nextDouble() * 6);
                c.lat = at[0];
                c.lng = at[1];
                c.type = Site.FIXED;
                c.road = x.cls <= Roads.TRUNK ? 100 : 80;
                Placement.of(r, c).apply(c);
                Own o = new Own();
                o.way = x;
                o.dir = s.dir;
                // Only cameras the map leaves no doubt about are counted.
                if (!c.on(x.id, s.dir) || c.ways.indexOf(',') >= 0) continue;
                own.put(c.id, o);
                cams.add(c);
            }
        }
        Engine.Sites st = new Engine.Sites() {
            @Override
            public List<Site> near(double la, double ln, double rad) {
                List<Site> o = new ArrayList<>();
                for (Site s : cams) if (Math.abs(s.lat - la) < 0.08 && Geo.dist(la, ln, s.lat, s.lng) <= rad) o.add(s);
                return o;
            }

            @Override
            public List<Site> onRoad(String k) {
                List<Site> o = new ArrayList<>();
                for (Site s : cams) if (k != null && k.equals(s.roadKey)) o.add(s);
                return o;
            }
        };
        Engine.Out quiet = new Engine.Out() {
            @Override
            public void sound(int k, int t) {
            }

            @Override
            public void passed(Site s, boolean b) {
            }

            @Override
            public void info(String s) {
            }
        };
        Engine.Config cfg = new Engine.Config();
        cfg.roadFocus = true;
        cfg.distBySpeed = true;
        int steps = 0;
        int right = 0;
        int alerts = 0;
        int wrong = 0;
        int passed = 0;
        int missed = 0;
        long nanos = 0;
        for (int d = 0; d < 160; d++) {
            List<Roads.Way> pool = d % 2 == 0 ? main : any;
            Roads.Way x = pool.get(w.rnd.nextInt(pool.size()));
            int dir = !x.oneway() && w.rnd.nextBoolean() || !x.forward() ? -1 : 1;
            List<World.Fix> fixes = w.drive(World.spot(x, dir > 0 ? 0 : x.lat.length - 1, dir, 0), 420, 3.5, 0.12, 0, 200);
            if (fixes.size() < 40) continue;
            Engine e = new Engine();
            String[] ids = new String[fixes.size()];
            for (int k = 0; k < ids.length; k++) {
                World.Fix f = fixes.get(k);
                long t0 = System.nanoTime();
                Engine.Live l = e.step(f.lat, f.lng, f.speed, true, f.bearing, true, f.accuracy, 1000L * k, 1000L * k, st, r, cfg, quiet);
                nanos += System.nanoTime() - t0;
                steps++;
                if (l.onMap && Roads.key(f.spot.way).equals(l.roadKey)) right++;
                ids[k] = l.alert == null ? null : l.alert.site.id;
                if (ids[k] != null && (k == 0 || !ids[k].equals(ids[k - 1]))) {
                    alerts++;
                    boolean real = false;
                    for (int q = Math.max(0, k - 2); q <= Math.min(ids.length - 1, k + 2); q++) if (ahead(r, fixes.get(q), l.alert.site, own.get(ids[k]), 2600) >= 0) real = true;
                    if (!real) wrong++;
                }
            }
            for (Site c : cams) {
                Own o = own.get(c.id);
                for (int k = 6; k < ids.length; k++) {
                    if (fixes.get(k).spot.way.id != o.way.id || fixes.get(k - 5).spot.way.id != o.way.id || Math.abs(fixes.get(k).lat - c.lat) > 0.002) continue;
                    double before = ahead(r, fixes.get(k - 1), c, o, 60);
                    if (before < 0 || ahead(r, fixes.get(k), c, o, 60) >= 0) continue;
                    passed++;
                    boolean seen = false;
                    for (int q = 0; q <= 5; q++) if (ids[k - q] != null && (ids[k - q].equals(c.id) || near(cams, ids[k - q], c) < 250)) seen = true;
                    if (!seen) missed++;
                    break;
                }
            }
        }
        System.out.printf("%d cameras, %.1f h of driving: right road %.1f%%, alerts %d (%d not on the car's road), passed %d (%d without an alert), %.2f ms a reading%n",
                cams.size(), steps / 3600.0, 100.0 * right / steps, alerts, wrong, passed, missed, nanos / 1e6 / steps);
        boolean ok = right > steps * 0.985 && wrong <= alerts * 0.03 && missed <= Math.max(2, passed * 0.015);
        System.out.println(ok ? "ALL OK" : "FAILED");
        if (!ok) System.exit(1);
    }

    private static double near(List<Site> cams, String id, Site c) {
        for (Site s : cams) if (s.id.equals(id)) return Geo.dist(s.lat, s.lng, c.lat, c.lng);
        return 1e9;
    }

    private static double ahead(Roads r, World.Fix f, Site c, Own o, double max) {
        Site x = new Site();
        x.lat = c.lat;
        x.lng = c.lng;
        x.ways = o.way.id + ":" + o.dir;
        return Path.trace(r, f.spot, max).along(x);
    }
}
