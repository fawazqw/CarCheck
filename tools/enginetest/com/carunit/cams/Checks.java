package com.carunit.cams;

import java.io.File;
import java.util.*;

/** Off-device checks of the alert rules on a small made-up map. */
public class Checks {
    static Roads roads;
    static List<Site> all = new ArrayList<>();
    static List<String> diary = new ArrayList<>();
    static int startSounds;

    static final double DLAT = 1.0 / 111_195;

    public static void main(String[] a) throws Exception {
        roads = Roads.open(new File(a[0]));
        int fails = 0;
        fails += focusParallel();
        fails += curvy();
        fails += standing();
        fails += limitHold();
        fails += bySpeed();
        fails += passedUnalerted();
        fails += roundabout();
        fails += divided();
        fails += beside();
        fails += notMine();
        fails += clockJump();
        fails += nmea();
        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }

    static Site cam(String id, double lat, double lng, int road) {
        Site s = new Site();
        s.id = id;
        s.lat = lat;
        s.lng = lng;
        s.type = Site.FIXED;
        s.road = road;
        s.bearing = Site.BOTH;
        Placement.of(roads, s).apply(s);
        return s;
    }

    static Engine.Sites sites() {
        return new Engine.Sites() {
            public List<Site> near(double la, double ln, double r) {
                List<Site> o = new ArrayList<>();
                for (Site s : all) if (Geo.dist(la, ln, s.lat, s.lng) <= r) o.add(s);
                return o;
            }

            public List<Site> onRoad(String k) {
                List<Site> o = new ArrayList<>();
                for (Site s : all) if (k != null && k.equals(s.roadKey)) o.add(s);
                return o;
            }
        };
    }

    static Engine.Out out() {
        return new Engine.Out() {
            public void sound(int k, int t) {
                if (k == Engine.SOUND_START) startSounds++;
            }

            public void passed(Site s, boolean st) {}

            public void info(String w) {
                diary.add(w);
            }
        };
    }

    static Engine.Config cfg(boolean focus, boolean bySpeed) {
        Engine.Config c = new Engine.Config();
        c.roadFocus = focus;
        c.distBySpeed = bySpeed;
        for (int t = 0; t < Site.CAM_TYPES; t++) c.dist[t] = 1000;
        return c;
    }

    /** Drives north along lng from lat0 to lat1 at kmh; returns the first alert's site id and distance. */
    static String drive(Engine e, Engine.Config cfg, double lng, double lat0, double lat1, float kmh, long[] t) {
        float ms = kmh / 3.6f;
        String first = null;
        for (double lat = lat0; lat <= lat1; lat += ms * DLAT) {
            Engine.Live l = e.step(lat, lng, ms, true, 0f, true, 3f, t[0], t[0], sites(), roads, cfg, out());
            t[0] += 1000;
            if (first == null && l.alert != null) first = l.alert.site.id + "@" + l.alert.dist;
        }
        return first;
    }

    static int check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        return ok ? 0 : 1;
    }

    static int focusParallel() {
        all.clear();
        diary.clear();
        Site main = cam("MAIN", 27.035, 41.0, 100);
        all.add(main);
        int f = 0;
        // On the main road: alerts at about 1000 m.
        String r = drive(new Engine(), cfg(true, false), 41.0, 27.020, 27.034, 90, new long[] {0});
        f += check("main road alerts its camera: " + r, r != null && r.startsWith("MAIN@") && Integer.parseInt(r.substring(5)) > 900);
        // On the named street 45 m east: the old rule alerts, the road focus does not.
        r = drive(new Engine(), cfg(false, false), 41.00045, 27.020, 27.034, 50, new long[] {0});
        f += check("street 45 m beside it, old rule: " + r, r != null);
        diary.clear();
        r = drive(new Engine(), cfg(true, false), 41.00045, 27.020, 27.034, 50, new long[] {0});
        f += check("street 45 m beside it, road focus: " + r + " " + diary, r == null);
        // On the unnamed service road 25 m east.
        r = drive(new Engine(), cfg(true, false), 41.00025, 27.020, 27.034, 50, new long[] {0});
        f += check("service road 25 m beside it, road focus: " + r, r == null);
        // Across the tile edge at 27.03 and the way joint at 27.02, from far.
        r = drive(new Engine(), cfg(true, false), 41.0, 27.010, 27.034, 120, new long[] {0});
        f += check("from before a way joint and a tile edge: " + r, r != null && r.startsWith("MAIN@"));
        return f;
    }

    /** Follows a polyline at a speed, heading along it. */
    static String follow(Engine e, Engine.Config cfg, double[][] line, float kmh, long[] t) {
        float ms = kmh / 3.6f;
        String first = null;
        for (int i = 0; i + 1 < line.length; i++) {
            double len = Geo.dist(line[i][0], line[i][1], line[i + 1][0], line[i + 1][1]);
            float b = (float) Geo.bearing(line[i][0], line[i][1], line[i + 1][0], line[i + 1][1]);
            for (double m = 0; m < len; m += ms) {
                double f = m / len;
                double la = line[i][0] + (line[i + 1][0] - line[i][0]) * f;
                double ln = line[i][1] + (line[i + 1][1] - line[i][1]) * f;
                Engine.Live l = e.step(la, ln, ms, true, b, true, 3f, t[0], t[0], sites(), roads, cfg, out());
                t[0] += 1000;
                if (first == null && l.alert != null) first = l.alert.site.id + "@" + l.alert.dist;
            }
        }
        return first;
    }

    static int curvy() {
        all.clear();
        all.add(cam("CURVE", 27.117, 41.0665, 80));
        double[][] line = {{27.100, 41.050}, {27.105, 41.050}, {27.110, 41.050}, {27.114, 41.0535}, {27.1155, 41.0565}};
        Engine.Config c1 = cfg(true, false);
        Engine.Config c2 = cfg(false, false);
        for (int t = 0; t < Site.CAM_TYPES; t++) { c1.dist[t] = 1500; c2.dist[t] = 1500; }
        String focus = follow(new Engine(), c1, line, 60, new long[] {0});
        String old = follow(new Engine(), c2, line, 60, new long[] {0});
        System.out.println("     (old rule round the bend: " + old + ")");
        return check("camera round the bend on the same road (focus): " + focus, focus != null);
    }

    static int standing() {
        all.clear();
        diary.clear();
        all.add(cam("MAIN", 27.035, 41.0, 100));
        startSounds = 0;
        Engine e = new Engine();
        Engine.Config cfg = cfg(true, false);
        long[] t = {0};
        drive(e, cfg, 41.0, 27.020, 27.030, 60, t);
        int f = 0;
        // Stand 90 s with a little drift and no speed.
        Engine.Live l = null;
        boolean lost = false;
        for (int i = 0; i < 90; i++) {
            l = e.step(27.030 + (i % 3) * 2 * DLAT, 41.0, 0f, true, 0f, false, 3f, t[0], t[0], sites(), roads, cfg, out());
            t[0] += 1000;
            if (l.alert == null || l.limit == 0) lost = true;
        }
        f += check("standing 90 s keeps alert, road and limit", !lost && l.alert != null && l.limit == 100);
        drive(e, cfg, 41.0, 27.030, 27.040, 60, t);
        f += check("one first sound for the camera: " + startSounds, startSounds == 1);
        boolean passedLine = false;
        for (String d : diary) if (d.startsWith("تعديت")) passedLine = true;
        f += check("diary says it was passed: " + diary, passedLine);
        return f;
    }

    static int limitHold() {
        all.clear();
        Site p1 = cam("P1", 27.000, 41.0, 100);
        p1.type = Site.LIMIT;
        Site p2 = cam("P2", 27.150, 41.0, 80); // about 16.7 km on
        p2.type = Site.LIMIT;
        all.add(p1);
        all.add(p2);
        Engine e = new Engine();
        Engine.Config cfg = cfg(true, false);
        long[] t = {0};
        float ms = 120 / 3.6f;
        StringBuilder sb = new StringBuilder();
        int at5 = -1, at12 = -1, at15 = -1;
        for (double lat = 27.0005; lat <= 27.149; lat += ms * DLAT) {
            Engine.Live l = e.step(lat, 41.0, ms, true, 0f, true, 3f, t[0], t[0], sites(), roads, cfg, out());
            t[0] += 1000;
            double km = (lat - 27.0) / DLAT / 1000;
            if (at5 < 0 && km >= 5) at5 = l.limit;
            if (at12 < 0 && km >= 12) at12 = l.limit;
            if (at15 < 0 && km >= 15) at15 = l.limit;
        }
        return check("limit 100 holds past 2 km until 80 is within 3 km: 5 km " + at5 + ", 12 km " + at12 + ", 15 km " + at15,
                at5 == 100 && at12 == 100 && at15 == 80);
    }

    static int bySpeed() {
        int f = 0;
        Engine.Config cfg = cfg(true, true);
        Site s80 = cam("S80", 27.035, 41.0, 80);
        Site s140 = cam("S140", 27.035, 41.0, 140);
        Site s0 = cam("S0", 27.035, 41.0, 0);
        f += check("80 → " + Engine.alertDist(s80, 0, cfg), Engine.alertDist(s80, 0, cfg) == 300);
        f += check("140 → " + Engine.alertDist(s140, 0, cfg), Engine.alertDist(s140, 0, cfg) == 2000);
        f += check("no road speed, limit 120 now → " + Engine.alertDist(s0, 120, cfg), Engine.alertDist(s0, 120, cfg) == 1200);
        f += check("no road speed, no limit → type distance " + Engine.alertDist(s0, 0, cfg), Engine.alertDist(s0, 0, cfg) == 1000);
        all.clear();
        all.add(s140);
        String r = drive(new Engine(), cfg, 41.0, 27.010, 27.034, 140, new long[] {0});
        f += check("140 road alerts from about 2 km: " + r, r != null && Integer.parseInt(r.substring(r.indexOf('@') + 1)) > 1900);
        all.clear();
        all.add(s80);
        r = drive(new Engine(), cfg, 41.0, 27.010, 27.034, 80, new long[] {0});
        f += check("80 road alerts from about 300 m: " + r, r != null && Integer.parseInt(r.substring(r.indexOf('@') + 1)) <= 300);
        return f;
    }

    static int roundabout() {
        all.clear();
        diary.clear();
        all.add(cam("AFTER", 27.1935, 41.030, 80));
        int f = 0;
        // Coming up to the roundabout: the camera 350 m past it is straight ahead but not alerted.
        String r = drive(new Engine(), cfg(true, false), 41.030, 27.183, 27.1894, 50, new long[] {0});
        f += check("no alert before a roundabout for a camera after it: " + r, r == null);
        String old = drive(new Engine(), cfg(false, false), 41.030, 27.183, 27.1894, 50, new long[] {0});
        System.out.println("     (old rule before the roundabout: " + old + ")");
        // Out of it on that camera's road: alerted.
        r = drive(new Engine(), cfg(true, false), 41.030, 27.1905, 27.1930, 40, new long[] {0});
        f += check("alert once out on the camera's road: " + r, r != null && r.startsWith("AFTER@"));
        return f;
    }

    static int passedUnalerted() {
        all.clear();
        diary.clear();
        Site s = cam("OFF", 27.035, 41.0, 100);
        all.add(s);
        Engine.Config cfg = cfg(true, false);
        cfg.dist[Site.FIXED] = 1000;
        // Alerts off for the type: passing it is not noted (not usable). With it on but a muted site: also not.
        // A site the focus leaves out but that the car then passes right beside: noted.
        s.ways = "999:0"; // pretend its road is another one
        String r = drive(new Engine(), cfg, 41.00025, 27.020, 27.040, 50, new long[] {0});
        boolean noted = false;
        for (String d : diary) if (d.startsWith("مريت جنب")) noted = true;
        return check("passing right beside a camera without an alert is noted: " + r + " " + diary, noted);
    }

    /** A highway with its two sides 30 m apart, a camera on each side. */
    static int divided() {
        int f = 0;
        Site north = cam("NORTH", 27.045, 41.10040, 120);
        north.bearing = -1;
        Placement.of(roads, north).apply(north);
        Site south = cam("SOUTH", 27.0452, 41.09990, 120);
        south.bearing = -1;
        Placement.of(roads, south).apply(south);
        f += check("each camera is on its own side: " + north.ways + " / " + south.ways, north.ways.equals("701:1") && south.ways.equals("702:1"));
        all.clear();
        all.add(north);
        all.add(south);
        diary.clear();
        long[] t = {0};
        List<String> seen = alerts(new Engine(), 41.10030, 27.020, 27.055, 120, t);
        f += check("going north only the north one alerts: " + seen, seen.size() == 1 && seen.get(0).equals("NORTH"));
        // The service road 25 m beside the north side, at town speed.
        seen = alerts(new Engine(), 41.10055, 27.020, 27.055, 50, new long[] {0});
        f += check("on the service road beside it nothing alerts: " + seen, seen.isEmpty());
        return f;
    }

    /** Every camera that alerted on a drive north. */
    static List<String> alerts(Engine e, double lng, double lat0, double lat1, float kmh, long[] t) {
        List<String> out = new ArrayList<>();
        float ms = kmh / 3.6f;
        for (double lat = lat0; lat <= lat1; lat += ms * DLAT) {
            Engine.Live l = e.step(lat, lng, ms, true, 0f, true, 3f, t[0], t[0], sites(), roads, cfg(true, true), out());
            t[0] += 1000;
            if (l.alert != null && !out.contains(l.alert.site.id)) out.add(l.alert.site.id);
        }
        return out;
    }

    /** On a road the map does not have, 26 m west of the highway's south side. */
    static int beside() {
        all.clear();
        Site s = cam("BIG", 27.045, 41.09990, 120);
        all.add(s);
        List<String> seen = alerts(new Engine(), 41.09974, 27.020, 27.055, 45, new long[] {0});
        return check("on a road missing from the map, beside the highway: " + seen, seen.isEmpty());
    }

    static int notMine() {
        all.clear();
        Site s = cam("MAIN", 27.035, 41.0, 100);
        all.add(s);
        Engine e = new Engine();
        long[] t = {0};
        String r = drive(e, cfg(true, false), 41.0, 27.026, 27.030, 80, t);
        String[] said = e.notMine(t[0]);
        s.away = said == null ? "" : said[1];
        int f = check("held the bubble: " + r + " → " + (said == null ? null : said[0] + " " + said[1]), said != null && said[1].endsWith(":1"));
        r = drive(new Engine(), cfg(true, false), 41.0, 27.020, 27.034, 80, new long[] {0});
        f += check("no alert from that road again: " + r, r == null);
        return f;
    }

    /** The unit's clock jumping years ahead in the middle of an alert changes nothing. */
    static int clockJump() {
        all.clear();
        all.add(cam("MAIN", 27.035, 41.0, 100));
        startSounds = 0;
        Engine e = new Engine();
        long wall = 1_000;
        long up = 5_000;
        boolean lost = false;
        for (double lat = 27.026; lat < 27.033; lat += 22 * DLAT) {
            if (lat > 27.029 && wall < 1_000_000_000L) wall = 1_766_000_000_000L;
            Engine.Live l = e.step(lat, 41.0, 22f, true, 0f, true, 3f, up, wall, sites(), roads, cfg(true, false), out());
            up += 1000;
            wall += 1000;
            if (lat > 27.0275 && l.alert == null) lost = true;
        }
        return check("the clock jumping ahead keeps the alert, one first sound: " + startSounds, !lost && startSounds == 1);
    }

    static int nmea() {
        Nmea n = new Nmea();
        int f = 0;
        n.read(sum("$GNGGA,092750.000,2731.2345,N,04141.4567,E,1,15,0.8,980.0,M,-10.0,M,,"));
        boolean ok = n.read(sum("$GNRMC,092750.000,A,2731.2345,N,04141.4567,E,54.0,181.5,221226,,,A"));
        f += check("position from the receiver's lines: " + n.lat + "," + n.lng + " " + n.speed * 3.6f + " km/h " + n.state(),
                ok && Math.abs(n.lat - 27.520575) < 1e-5 && Math.abs(n.lng - 41.690945) < 1e-5 && Math.abs(n.speed * 3.6f - 100) < 0.1);
        f += check("the same line again is not a new position", !n.read(sum("$GNRMC,092750.000,A,2731.2345,N,04141.4567,E,54.0,181.5,221226,,,A")));
        f += check("not valid: no position", !n.read(sum("$GNRMC,092751.000,V,,,,,,,221226,,,N")));
        f += check("a broken line is left out", !n.read("$GNRMC,092752.000,A,2731.2345,N,04141.4567,E,54.0,181.5,221226,,,A*00"));
        return f;
    }

    static String sum(String s) {
        int x = 0;
        for (int i = 1; i < s.length(); i++) x ^= s.charAt(i);
        return s + String.format("*%02X\r\n", x);
    }
}
