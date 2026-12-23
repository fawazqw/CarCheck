package com.carunit.cams;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Drives through a real roads map: a car that takes random turns, seen through a noisy GPS. */
final class World {
    final Roads roads;
    final Random rnd;
    final List<Site> sites = new ArrayList<>();

    World(Roads roads, long seed) {
        this.roads = roads;
        this.rnd = new Random(seed);
    }

    /** Where the car really is, and what the receiver says. */
    static final class Fix {
        Matcher.Spot spot;
        double lat;
        double lng;
        float speed;
        float bearing;
        float accuracy;
    }

    static float cruise(Roads.Way w) {
        if ((w.flags & Roads.LINK) != 0) return 50;
        switch (w.cls) {
            case Roads.MOTORWAY: return 125;
            case Roads.TRUNK: return 100;
            case Roads.PRIMARY: return 85;
            case Roads.SECONDARY: return 72;
            case Roads.TERTIARY: return 58;
            case Roads.MINOR: return 48;
            case Roads.SERVICE: return 40;
            default: return 34;
        }
    }

    /** Every way of the map inside a box once. */
    List<Roads.Way> all(double minLat, double minLng, double maxLat, double maxLng) {
        List<Roads.Way> out = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (double la = minLat; la < maxLat; la += 0.05) {
            for (double ln = minLng; ln < maxLng; ln += 0.05) {
                List<Roads.Way> w = new ArrayList<>();
                roads.ways(Roads.DETAIL, la, ln, la + 0.0499, ln + 0.0499, w);
                for (Roads.Way x : w) if (seen.add(x.id * 31 + x.lat[0])) out.add(x);
            }
        }
        return out;
    }

    /** A point beside a way: right of the travel direction by off metres. */
    static double[] beside(double lat, double lng, double bearing, double off) {
        double b = Math.toRadians(bearing + 90);
        return new double[] {lat + Math.cos(b) * off / Geo.M_PER_DEG,
                lng + Math.sin(b) * off / (Geo.M_PER_DEG * Math.cos(Math.toRadians(lat)))};
    }

    static Matcher.Spot spot(Roads.Way w, int i, int dir, double t) {
        Matcher.Spot s = new Matcher.Spot();
        s.way = w;
        s.i = i;
        s.dir = dir;
        s.t = t;
        return s;
    }

    /**
     * A drive of some minutes from a place: at junctions it mostly goes straight on, sometimes turns.
     * shift moves the whole drive to the right of its road by that many metres (a road the map lacks).
     */
    List<Fix> drive(Matcher.Spot from, int seconds, double sigma, double turnChance, double shift, float cap) {
        List<Fix> out = new ArrayList<>();
        Matcher.Spot s = spot(from.way, from.i, from.dir, from.t);
        double eLat = rnd.nextGaussian() * sigma;
        double eLng = rnd.nextGaussian() * sigma;
        double bLat = rnd.nextGaussian() * 1.5;
        double bLng = rnd.nextGaussian() * 1.5;
        float v = Math.min(cap, cruise(s.way)) * 0.8f;
        double heading = s.bearing();
        for (int k = 0; k < seconds; k++) {
            Fix f = new Fix();
            f.spot = spot(s.way, s.i, s.dir, s.t);
            double b = s.bearing();
            // The course turns over a second or two, not at once.
            double turn = ((b - heading + 540) % 360) - 180;
            heading = (heading + Math.max(-50, Math.min(50, turn)) + 360) % 360;
            double[] at = beside(s.lat(), s.lng(), b, 2 + shift);
            eLat = 0.92 * eLat + rnd.nextGaussian() * sigma * 0.39;
            eLng = 0.92 * eLng + rnd.nextGaussian() * sigma * 0.39;
            f.lat = at[0] + (eLat + bLat) / Geo.M_PER_DEG;
            f.lng = at[1] + (eLng + bLng) / (Geo.M_PER_DEG * Math.cos(Math.toRadians(at[0])));
            f.speed = Math.max(0, v + (float) rnd.nextGaussian()) / 3.6f;
            f.bearing = (float) ((heading + rnd.nextGaussian() * 2.5 + 360) % 360);
            f.accuracy = (float) Math.max(2, sigma);
            out.add(f);
            float want = Math.min(cap, cruise(s.way));
            if (Math.abs(turn) > 35) want = Math.min(want, 25);
            v += Math.max(-12, Math.min(6, want - v));
            double go = v / 3.6;
            while (go > 0) {
                double len = s.length();
                double left = len * (1 - s.t);
                if (go < left) {
                    s.t += go / len;
                    break;
                }
                go -= left;
                Matcher.Spot n = turnAt(s, turnChance);
                if (n == null) return out;
                s = n;
            }
        }
        return out;
    }

    private Matcher.Spot turnAt(Matcher.Spot s, double turnChance) {
        int j = s.i + s.dir;
        double b = s.bearing();
        List<Matcher.Spot> on = new ArrayList<>();
        List<Double> turns = new ArrayList<>();
        for (Roads.Node n : roads.at(s.way.lat[j], s.way.lng[j])) {
            for (int dir = -1; dir <= 1; dir += 2) {
                int k = n.index + dir;
                if (k < 0 || k >= n.way.lat.length) continue;
                if (dir > 0 ? !n.way.forward() : !n.way.backward()) continue;
                if (n.way.lat[k] == s.way.lat[s.i] && n.way.lng[k] == s.way.lng[s.i]) continue;
                Matcher.Spot t = spot(n.way, n.index, dir, 0);
                if (t.length() < 0.1) continue;
                on.add(t);
                turns.add(Geo.diff(t.bearing(), b));
            }
        }
        if (on.isEmpty()) return null;
        int best = 0;
        for (int i = 1; i < on.size(); i++) if (turns.get(i) < turns.get(best)) best = i;
        if (on.size() > 1 && rnd.nextDouble() < turnChance) return on.get(rnd.nextInt(on.size()));
        return on.get(best);
    }
}
