package com.carunit.cams;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The road ahead of the car, as a line: from the car along the road it is on, then on through
 * the ways that carry that road on (the same way in the next tile, the same name, or for an
 * unnamed road the way going on nearly straight), up to a distance. A camera counts as being on
 * the car's road when it is close to this line, so a camera on a parallel road, or one that is
 * straight ahead but behind a junction the car would have to turn at, does not alert. The line
 * stops at a roundabout: the car can leave it by any exit, so a camera after it alerts once the
 * car is out on that camera's road.
 * Plain Java so it can be tested off the device.
 */
final class Path {
    /** Two ways join where they share a point; a little room for rounding (about 3 m). */
    private static final int JOIN = 30;

    /** A point of the line: where, how far along from the car, and the way that leads to it. */
    private static final class Point {
        double lat;
        double lng;
        double at;
        Roads.Way way;
        /** 1 along the way as drawn, -1 against it. */
        int dir;
    }

    private final List<Point> pts = new ArrayList<>();
    final Set<String> keys = new HashSet<>();
    double length;

    int size() {
        return pts.size();
    }

    /** The far end of the line. */
    double[] end() {
        return pts.isEmpty() ? null : new double[] {pts.get(pts.size() - 1).lat, pts.get(pts.size() - 1).lng};
    }

    /** Distance in metres from a point to the line (a large number for an empty line). */
    double distTo(double lat, double lng) {
        double[] f = find(lat, lng, null, Double.MAX_VALUE);
        return f == null ? Double.MAX_VALUE : f[1];
    }

    /**
     * How far along the line a camera is, or -1 when it is not on it. The camera's own roads (worked
     * out when it was added) decide: the line has to run on one of them, the way it watches, where it
     * passes the camera. A camera with no road of its own counts within 25 m of the line.
     */
    double along(Site s) {
        double[] f = find(s.lat, s.lng, s, s.placed() ? 60 : 25);
        return f == null || f[0] < 1 ? -1 : f[0];
    }

    /** The way (as "id:dir") on which the line passes a camera, or null. */
    String wayAt(Site s) {
        double[] f = find(s.lat, s.lng, s, s.placed() ? 60 : 25);
        if (f == null) return null;
        Point p = pts.get((int) f[2]);
        return p.way == null ? null : p.way.id + ":" + p.dir;
    }

    /** The nearest place of the line to a point: metres along, metres beside, and the point it leads to. */
    private double[] find(double lat, double lng, Site on, double within) {
        if (pts.isEmpty()) return null;
        double[] best = null;
        double[] seg = new double[3];
        for (int i = 0; i + 1 < pts.size(); i++) {
            Point a = pts.get(i);
            Point b = pts.get(i + 1);
            if (on != null && b.way != null && (on.placed() && !on.on(b.way.id, b.dir) || on.not(b.way.id, b.dir))) continue;
            // Too far whatever the segment's direction: skip the exact sum.
            if (within < 1e6) {
                double pad = within / Geo.M_PER_DEG;
                if (lat < Math.min(a.lat, b.lat) - pad || lat > Math.max(a.lat, b.lat) + pad) continue;
                pad *= 1.4;
                if (lng < Math.min(a.lng, b.lng) - pad || lng > Math.max(a.lng, b.lng) + pad) continue;
            }
            Geo.toSegment(lat, lng, a.lat, a.lng, b.lat, b.lng, seg);
            if (seg[0] > within) continue;
            if (best == null || seg[0] < best[1]) {
                if (best == null) best = new double[3];
                best[0] = a.at + (b.at - a.at) * seg[2];
                best[1] = seg[0];
                best[2] = i + 1;
            }
        }
        if (best == null && pts.size() == 1 && on == null) {
            double d = Geo.dist(lat, lng, pts.get(0).lat, pts.get(0).lng);
            if (d <= within) best = new double[] {0, d, 0};
        }
        return best;
    }

    private void add(double lat, double lng, Roads.Way way, int dir) {
        if (!pts.isEmpty()) {
            Point p = pts.get(pts.size() - 1);
            length += Geo.dist(p.lat, p.lng, lat, lng);
        }
        Point p = new Point();
        p.lat = lat;
        p.lng = lng;
        p.at = length;
        p.way = way;
        p.dir = dir;
        pts.add(p);
    }

    private double lastBearing(double fallback) {
        if (pts.size() < 2) return fallback;
        Point a = pts.get(pts.size() - 2);
        Point b = pts.get(pts.size() - 1);
        if (Geo.dist(a.lat, a.lng, b.lat, b.lng) < 0.5) return fallback;
        return Geo.bearing(a.lat, a.lng, b.lat, b.lng);
    }

    /** The road ahead from a place on a road. */
    static Path trace(Roads roads, Matcher.Spot from, double maxDist) {
        Path p = new Path();
        Roads.Way cw = from.way;
        int step = from.dir;
        p.add(from.lat(), from.lng(), cw, step);
        p.keys.add(Roads.key(cw));
        // In a roundabout: which exit is not known yet.
        if (roundabout(cw)) return p;
        double arrive = from.bearing();
        int idx = from.i + step;
        int hops = 0;
        while (p.length < maxDist) {
            while (idx >= 0 && idx < cw.lat.length && p.length < maxDist) {
                p.add(cw.lat[idx] / 1e6, cw.lng[idx] / 1e6, cw, step);
                idx += step;
            }
            if (p.length >= maxDist || ++hops > 60) break;
            int endIdx = idx - step;
            arrive = p.lastBearing(arrive);
            Next n = next(roads, cw, cw.lat[endIdx], cw.lng[endIdx], arrive);
            if (n == null) break;
            // Over a junction to where the same road goes on.
            if (n.jump) p.add(n.way.lat[n.index] / 1e6, n.way.lng[n.index] / 1e6, null, 0);
            cw = n.way;
            step = n.step;
            idx = n.index + step;
            p.keys.add(Roads.key(cw));
        }
        return p;
    }

    private static final class Next {
        Roads.Way way;
        int index;
        int step;
        /** The point of index is not where the last way ended: add it. */
        boolean jump;
    }

    /** The way that carries the road on from a point, or null where the road ends or splits off. */
    private static Next next(Roads roads, Roads.Way from, int eLat, int eLng, double arrive) {
        String fromKey = Roads.key(from);
        boolean named = from.name >= 0;
        boolean link = (from.flags & Roads.LINK) != 0;
        List<Roads.Node> meet = roads.at(eLat, eLng);
        // Into a roundabout: the road ahead ends here (any exit can be taken).
        for (Roads.Node n : meet) if (n.way != from && roundabout(n.way)) return null;
        Next best = null;
        double bestScore = Double.MAX_VALUE;
        for (Roads.Node n : meet) {
            Roads.Way w = n.way;
            if (w == from) continue;
            for (int dir = -1; dir <= 1; dir += 2) {
                int j = n.index + dir;
                if (j < 0 || j >= w.lat.length) continue;
                if (dir > 0 ? !w.forward() : !w.backward()) continue;
                double b = Geo.bearing(w.lat[n.index] / 1e6, w.lng[n.index] / 1e6, w.lat[j] / 1e6, w.lng[j] / 1e6);
                double turn = Geo.diff(b, arrive);
                if (turn > 100) continue;
                boolean sameWay = w.id == from.id;
                boolean sameName = named && w.name == from.name;
                // A crossing or branching road is not the road going on (a slip road merges wider).
                if (!sameWay && !sameName && turn > (link ? 70 : 45)) continue;
                double score = turn - (sameWay ? 100 : 0) - (sameName ? 60 : 0)
                        + ((w.flags & Roads.LINK) != 0 && !link ? 30 : 0)
                        // Between two that go on straight, the one of the same standing.
                        + 6 * Math.min(3, Math.abs(w.cls - from.cls));
                if (score < bestScore) {
                    bestScore = score;
                    if (best == null) best = new Next();
                    best.way = w;
                    best.index = n.index;
                    best.step = dir;
                }
            }
        }
        if (best == null && named) best = sameName(roads, from, eLat / 1e6, eLng / 1e6, arrive, fromKey);
        return best;
    }

    private static boolean closedRing(Roads.Way w) {
        int n = w.lat.length;
        return n >= 4 && (w.flags & Roads.ONEWAY) != 0
                && Math.abs(w.lat[0] - w.lat[n - 1]) <= JOIN && Math.abs(w.lng[0] - w.lng[n - 1]) <= JOIN;
    }

    static boolean roundabout(Roads.Way w) {
        return (w.flags & Roads.ROUNDABOUT) != 0 || closedRing(w);
    }

    /**
     * A named road that stops at a junction and goes on under the same name a little further
     * (the two sides of a divided road meeting): over to it, up to 150 m.
     */
    private static Next sameName(Roads roads, Roads.Way from, double lat, double lng, double arrive, String fromKey) {
        List<Roads.Way> ways = new ArrayList<>();
        roads.ways(Roads.DETAIL, lat - 0.0015, lng - 0.0016, lat + 0.0015, lng + 0.0016, ways);
        Next best = null;
        double bestD = Double.MAX_VALUE;
        for (Roads.Way w : ways) {
            if (w == from || w.id == from.id || !Roads.key(w).equals(fromKey)) continue;
            for (int i = 0; i < w.lat.length; i++) {
                double vLat = w.lat[i] / 1e6;
                double vLng = w.lng[i] / 1e6;
                double d = Geo.dist(lat, lng, vLat, vLng);
                if (d < 1 || d > 150 || d >= bestD) continue;
                if (Geo.diff(Geo.bearing(lat, lng, vLat, vLng), arrive) > 70) continue;
                for (int dir = -1; dir <= 1; dir += 2) {
                    int j = i + dir;
                    if (j < 0 || j >= w.lat.length) continue;
                    if (dir > 0 ? !w.forward() : !w.backward()) continue;
                    double b = Geo.bearing(vLat, vLng, w.lat[j] / 1e6, w.lng[j] / 1e6);
                    if (Geo.diff(b, arrive) > 60) continue;
                    bestD = d;
                    if (best == null) best = new Next();
                    best.way = w;
                    best.index = i;
                    best.step = dir;
                    best.jump = true;
                }
            }
        }
        return best;
    }
}
