package com.carunit.cams;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Which road the car is on, followed from reading to reading.
 *
 * The nearest road to one reading is often the wrong one where roads run side by side (a main road
 * and the service road beside it are 15 to 25 m apart). So several guesses are kept at once, each a
 * place on a road and a direction, and each reading moves every guess along the road network by as
 * much as the car moved. A guess can only get from the main road to the service road where the two
 * are joined, so the guesses that do not fit the drive fall behind within a few seconds. One more
 * guess stands for "on no road of the map" (a parking lot, a road the map does not have).
 * Plain Java so it can be tested off the device.
 */
final class Matcher {
    /** A place on a road: between point i and point i+dir of the way, going that way. */
    static final class Spot {
        Roads.Way way;
        int i;
        int dir;
        /** 0..1 from point i to point i+dir. */
        double t;
        /** Metres from the reading to the road's line. */
        double off;
        /** Lower is likelier; the best is 0. */
        double cost;
        /** Share of all guesses, 0..1. */
        double p;

        double bearing() {
            return Geo.bearing(way.lat[i] / 1e6, way.lng[i] / 1e6, way.lat[i + dir] / 1e6, way.lng[i + dir] / 1e6);
        }

        double length() {
            return Geo.dist(way.lat[i] / 1e6, way.lng[i] / 1e6, way.lat[i + dir] / 1e6, way.lng[i + dir] / 1e6);
        }

        double lat() {
            return (way.lat[i] + (way.lat[i + dir] - way.lat[i]) * t) / 1e6;
        }

        double lng() {
            return (way.lng[i] + (way.lng[i + dir] - way.lng[i]) * t) / 1e6;
        }

        /** The same stretch of road, whichever tile it was read from. */
        long id() {
            return segment(way, i, dir);
        }
    }

    private static final int MAX = 14;
    private static final double PRUNE = 14;
    /** Getting onto a road the network says the car could not have reached (a road missing in the map). */
    private static final double JUMP = 8;
    private static final double LEAVE = 5;
    private static final double RETURN = 1.5;
    /** Readings one second apart share most of their error: each counts for part of its weight. */
    private static final double WEIGHT = 0.5;

    private List<Spot> spots = new ArrayList<>();
    /** Cost of "on no road of the map". */
    private double offCost = 1e9;
    private double offP;
    private boolean have;
    private double lastLat;
    private double lastLng;
    private long lastAt;

    /** The guesses, likeliest first; empty when nothing is near. */
    List<Spot> spots() {
        return spots;
    }

    /** How sure it is that the car is on no road of the map, 0..1. */
    double offRoad() {
        return offP;
    }

    /** The likeliest place on a road, or null when "on no road" is likelier. */
    Spot best() {
        return spots.isEmpty() || offP > spots.get(0).p && offP > 0.5 ? null : spots.get(0);
    }

    void reset() {
        spots = new ArrayList<>();
        have = false;
        offCost = 1e9;
        offP = 0;
    }

    /** now is in milliseconds of a clock that never jumps. */
    void step(Roads roads, double lat, double lng, float kmh, double heading, boolean headingOk, double accuracy, long now) {
        double moved = have ? Geo.dist(lastLat, lastLng, lat, lng) : 0;
        // Standing: the readings wander around the car, and say nothing new about the road.
        if (have && !spots.isEmpty() && kmh < 6 && moved < 12) {
            lastAt = now;
            return;
        }
        double sigma = Math.min(20, Math.max(5, accuracy * 0.8));
        List<Roads.Match> near = roads.candidates(lat, lng, Math.max(45, Math.min(80, 2.5 * accuracy)));
        // How far beside a road the car can be and still be on it: a slow car 17 m away is on another
        // road; at highway speed it is the map that is drawn a little off.
        double edge = kmh <= 50 ? 12 : kmh >= 100 ? 28 : 12 + (kmh - 50) * 0.32;
        double offEach = WEIGHT * edge * edge / (2 * 5 * 5);

        Map<Long, Spot> next = new HashMap<>();
        double nextOff;
        boolean fresh = !have || now - lastAt > 12_000L || moved > 450;
        if (fresh) {
            for (Roads.Match m : near) enter(next, m, 0, lat, lng, kmh, heading, headingOk, sigma);
            nextOff = 2 + offEach;
        } else {
            double budget = moved * 1.35 + 20;
            for (Spot s : spots) expand(roads, next, s, moved, budget, lat, lng, kmh, heading, headingOk, sigma);
            double best = spots.isEmpty() ? offCost : Math.min(spots.get(0).cost, offCost);
            double base = Math.min(best + JUMP, offCost + RETURN);
            for (Roads.Match m : near) enter(next, m, base, lat, lng, kmh, heading, headingOk, sigma);
            nextOff = Math.min(offCost, best + LEAVE) + offEach;
        }
        have = true;
        lastLat = lat;
        lastLng = lng;
        lastAt = now;

        List<Spot> all = new ArrayList<>(next.values());
        Collections.sort(all, BY_COST);
        double min = all.isEmpty() ? nextOff : Math.min(all.get(0).cost, nextOff);
        List<Spot> kept = new ArrayList<>();
        double sum = Math.exp(-(nextOff - min));
        for (Spot s : all) {
            s.cost -= min;
            if (s.cost > PRUNE || kept.size() >= MAX) break;
            kept.add(s);
            sum += Math.exp(-s.cost);
        }
        offCost = Math.min(nextOff - min, PRUNE);
        offP = Math.exp(-(nextOff - min)) / sum;
        for (Spot s : kept) s.p = Math.exp(-s.cost) / sum;
        spots = kept;
    }

    private static final Comparator<Spot> BY_COST = new Comparator<Spot>() {
        @Override
        public int compare(Spot a, Spot b) {
            return Double.compare(a.cost, b.cost);
        }
    };

    /** A guess that starts at the nearest point of a way, in each direction it can be driven. */
    private static void enter(Map<Long, Spot> next, Roads.Match m, double base, double lat, double lng, float kmh,
                              double heading, boolean headingOk, double sigma) {
        for (int dir = -1; dir <= 1; dir += 2) {
            if (dir > 0 ? !m.way.forward() : !m.way.backward()) continue;
            Spot s = new Spot();
            s.way = m.way;
            s.i = dir > 0 ? m.index : m.index + 1;
            s.dir = dir;
            s.t = dir > 0 ? m.t : 1 - m.t;
            s.off = m.dist;
            double b = dir > 0 ? m.bearing : m.bearing + 180;
            s.cost = base + fit(m.way, m.dist, b, kmh, heading, headingOk, sigma);
            put(next, s);
        }
    }

    private static void put(Map<Long, Spot> next, Spot s) {
        long id = s.id();
        Spot old = next.get(id);
        if (old == null || s.cost < old.cost) next.put(id, s);
    }

    private static final class Step {
        Roads.Way way;
        int i;
        int dir;
        /** Metres driven when this stretch starts. */
        double at;
    }

    /** Moves one guess along the roads by about as much as the car moved, at every junction every way. */
    private static void expand(Roads roads, Map<Long, Spot> next, Spot from, double moved, double budget, double lat, double lng,
                               float kmh, double heading, boolean headingOk, double sigma) {
        double slack = Math.max(5, moved * 0.2);
        double[] seg = new double[3];
        ArrayDeque<Step> todo = new ArrayDeque<>();
        Map<Long, Double> seen = new HashMap<>();
        Step first = new Step();
        first.way = from.way;
        first.i = from.i;
        first.dir = from.dir;
        first.at = -from.t * from.length();
        todo.add(first);
        int steps = 0;
        while (!todo.isEmpty() && steps++ < 400) {
            Step e = todo.poll();
            Roads.Way w = e.way;
            int j = e.i + e.dir;
            Geo.toSegment(lat, lng, w.lat[e.i] / 1e6, w.lng[e.i] / 1e6, w.lat[j] / 1e6, w.lng[j] / 1e6, seg);
            double len = Geo.dist(w.lat[e.i] / 1e6, w.lng[e.i] / 1e6, w.lat[j] / 1e6, w.lng[j] / 1e6);
            if (seg[0] < 90) {
                Spot s = new Spot();
                s.way = w;
                s.i = e.i;
                s.dir = e.dir;
                s.t = seg[2];
                s.off = seg[0];
                double route = e.at + seg[2] * len;
                s.cost = from.cost + Math.min(12, WEIGHT * Math.abs(route - moved) / slack)
                        + fit(w, seg[0], seg[1], kmh, heading, headingOk, sigma);
                put(next, s);
            }
            double end = e.at + len;
            if (end > budget) continue;
            // On through the end of this stretch: the same way, and every way that meets it there.
            for (Roads.Node n : roads.at(w.lat[j], w.lng[j])) {
                for (int dir = -1; dir <= 1; dir += 2) {
                    int k = n.index + dir;
                    if (k < 0 || k >= n.way.lat.length) continue;
                    if (dir > 0 ? !n.way.forward() : !n.way.backward()) continue;
                    // Not straight back.
                    if (n.way.lat[k] == w.lat[e.i] && n.way.lng[k] == w.lng[e.i]) continue;
                    long id = segment(n.way, n.index, dir);
                    Double was = seen.get(id);
                    if (was != null && was <= end) continue;
                    seen.put(id, end);
                    Step g = new Step();
                    g.way = n.way;
                    g.i = n.index;
                    g.dir = dir;
                    g.at = end;
                    todo.add(g);
                }
            }
        }
    }

    /** How badly a stretch of road fits a reading: beside it, across it, or too fast for it. */
    private static double fit(Roads.Way w, double dist, double bearing, float kmh, double heading, boolean headingOk, double sigma) {
        // Anywhere between the kerbs is on the road, and nearer its line a little likelier.
        double d = Math.max(0, dist - halfWidth(w));
        double c = WEIGHT * (Math.min(18, d * d / (2 * sigma * sigma)) + Math.min(2, dist * dist / 200));
        if (headingOk && kmh > 8) {
            double a = Geo.diff(bearing, heading) / (kmh > 30 ? 12 : 20);
            c += WEIGHT * Math.min(14, a * a / 2);
        }
        double top = w.cls == Roads.SERVICE ? 60 : w.cls == Roads.RESIDENTIAL ? 80 : w.cls == Roads.MINOR ? 115 : 999;
        if ((w.flags & Roads.LINK) != 0) top = Math.min(top, 105);
        if (kmh > top) c += (kmh - top) / 20;
        return c;
    }

    static double halfWidth(Roads.Way w) {
        if ((w.flags & Roads.LINK) != 0) return 3;
        switch (w.cls) {
            case Roads.MOTORWAY:
            case Roads.TRUNK:
            case Roads.PRIMARY:
                return 6;
            case Roads.SECONDARY:
                return 5;
            case Roads.TERTIARY:
                return 4;
            default:
                return 2.5;
        }
    }

    static long segment(Roads.Way w, int i, int dir) {
        long a = ((long) w.lat[i] << 32) ^ (w.lng[i] & 0xFFFFFFFFL);
        long b = ((long) w.lat[i + dir] << 32) ^ (w.lng[i + dir] & 0xFFFFFFFFL);
        return a * 1_000_003L + b * 31 + w.id;
    }
}
