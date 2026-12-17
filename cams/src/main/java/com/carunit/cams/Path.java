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
 * straight ahead but behind a junction the car would have to turn at, does not alert.
 * Plain Java so it can be tested off the device.
 */
final class Path {
    /** Two ways join where they share a point; a little room for rounding (about 3 m). */
    private static final int JOIN = 30;

    private final List<double[]> pts = new ArrayList<>();
    final Set<String> keys = new HashSet<>();
    double length;

    int size() {
        return pts.size();
    }

    /** The far end of the line. */
    double[] end() {
        return pts.isEmpty() ? null : pts.get(pts.size() - 1);
    }

    /** Distance in metres from a point to the line (a large number for an empty line). */
    double distTo(double lat, double lng) {
        if (pts.isEmpty()) return Double.MAX_VALUE;
        if (pts.size() == 1) return Geo.dist(lat, lng, pts.get(0)[0], pts.get(0)[1]);
        double[] seg = new double[3];
        double best = Double.MAX_VALUE;
        for (int i = 0; i + 1 < pts.size(); i++) {
            double[] a = pts.get(i);
            double[] b = pts.get(i + 1);
            Geo.toSegment(lat, lng, a[0], a[1], b[0], b[1], seg);
            if (seg[0] < best) best = seg[0];
        }
        return best;
    }

    private void add(double lat, double lng) {
        if (!pts.isEmpty()) {
            double[] p = pts.get(pts.size() - 1);
            length += Geo.dist(p[0], p[1], lat, lng);
        }
        pts.add(new double[] {lat, lng});
    }

    private double lastBearing(double fallback) {
        if (pts.size() < 2) return fallback;
        double[] a = pts.get(pts.size() - 2);
        double[] b = pts.get(pts.size() - 1);
        if (Geo.dist(a[0], a[1], b[0], b[1]) < 0.5) return fallback;
        return Geo.bearing(a[0], a[1], b[0], b[1]);
    }

    /** Null when the car is on no known way. */
    static Path trace(Roads roads, Roads.Way way, double lat, double lng, double heading, double maxDist) {
        if (roads == null || way == null || way.lat.length < 2) return null;
        // Where on its way the car is.
        double[] seg = new double[3];
        int k = 0;
        double bestD = Double.MAX_VALUE;
        double t = 0;
        double segBearing = 0;
        for (int i = 0; i + 1 < way.lat.length; i++) {
            Geo.toSegment(lat, lng, way.lat[i] / 1e6, way.lng[i] / 1e6, way.lat[i + 1] / 1e6, way.lng[i + 1] / 1e6, seg);
            if (seg[0] < bestD) {
                bestD = seg[0];
                k = i;
                t = seg[2];
                segBearing = seg[1];
            }
        }
        Path p = new Path();
        double aLat = way.lat[k] / 1e6;
        double aLng = way.lng[k] / 1e6;
        double bLat = way.lat[k + 1] / 1e6;
        double bLng = way.lng[k + 1] / 1e6;
        p.add(aLat + (bLat - aLat) * t, aLng + (bLng - aLng) * t);
        p.keys.add(Roads.key(way));
        boolean fwd = Geo.diff(segBearing, heading) <= 90;
        int step = fwd ? 1 : -1;
        int idx = fwd ? k + 1 : k;
        Roads.Way cw = way;
        int hops = 0;
        double arrive = fwd ? segBearing : (segBearing + 180) % 360;
        if (closedRing(way)) {
            // In a roundabout: out by the exit that goes on the way the car came in.
            List<Roads.Way> near = new ArrayList<>();
            roads.ways(Roads.DETAIL, lat - 0.0008, lng - 0.0008, lat + 0.0008, lng + 0.0008, near);
            Next n = ringExit(near, way, way, k, heading, Roads.key(way), false);
            if (n == null) return p;
            if (n.via != null) for (double[] v : n.via) p.add(v[0], v[1]);
            cw = n.way;
            step = n.step;
            idx = n.index + step;
            p.keys.add(Roads.key(cw));
        }
        while (p.length < maxDist) {
            while (idx >= 0 && idx < cw.lat.length && p.length < maxDist) {
                p.add(cw.lat[idx] / 1e6, cw.lng[idx] / 1e6);
                idx += step;
            }
            if (p.length >= maxDist || ++hops > 40) break;
            int endIdx = idx - step;
            arrive = p.lastBearing(arrive);
            Next n = next(roads, cw, cw.lat[endIdx], cw.lng[endIdx], arrive);
            if (n == null) break;
            // Round a roundabout or over a junction: the points in between, then the way that goes on.
            if (n.via != null) for (double[] v : n.via) p.add(v[0], v[1]);
            if (n.jump) p.add(n.way.lat[n.index] / 1e6, n.way.lng[n.index] / 1e6);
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
        /** The point of index is not where the last way ended: add it (and via before it). */
        boolean jump;
        List<double[]> via;
    }

    /** The way that carries the road on from a point, or null where the road ends or splits off. */
    private static Next next(Roads roads, Roads.Way from, int eLat, int eLng, double arrive) {
        double lat = eLat / 1e6;
        double lng = eLng / 1e6;
        List<Roads.Way> ways = new ArrayList<>();
        roads.ways(Roads.DETAIL, lat - 0.0004, lng - 0.0004, lat + 0.0004, lng + 0.0004, ways);
        String fromKey = Roads.key(from);
        boolean named = from.name >= 0;
        Next best = null;
        double bestScore = Double.MAX_VALUE;
        // Into a roundabout: out by the exit that carries the road on.
        Next round = roundabout(ways, from, eLat, eLng, arrive, fromKey, named);
        if (round != null) return round;
        for (Roads.Way w : ways) {
            if (w == from || closedRing(w)) continue;
            if (eLat < w.minLat - JOIN || eLat > w.maxLat + JOIN || eLng < w.minLng - JOIN || eLng > w.maxLng + JOIN) continue;
            for (int i = 0; i < w.lat.length; i++) {
                if (Math.abs(w.lat[i] - eLat) > JOIN || Math.abs(w.lng[i] - eLng) > JOIN) continue;
                for (int dir = -1; dir <= 1; dir += 2) {
                    int j = i + dir;
                    if (j < 0 || j >= w.lat.length) continue;
                    if ((w.flags & Roads.ONEWAY) != 0 && dir < 0) continue;
                    if ((w.flags & Roads.ONEWAY_BACK) != 0 && dir > 0) continue;
                    double b = Geo.bearing(w.lat[i] / 1e6, w.lng[i] / 1e6, w.lat[j] / 1e6, w.lng[j] / 1e6);
                    double turn = Geo.diff(b, arrive);
                    if (turn > 100) continue;
                    boolean sameWay = w.id == from.id;
                    boolean sameName = named && Roads.key(w).equals(fromKey);
                    // A crossing or branching road is not the road going on (a slip road merges wider).
                    if (!sameWay && !sameName && turn > ((from.flags & Roads.LINK) != 0 ? 70 : 45)) continue;
                    double score = turn - (sameWay ? 100 : 0) - (sameName ? 60 : 0) + ((w.flags & Roads.LINK) != 0 && (from.flags & Roads.LINK) == 0 ? 30 : 0);
                    if (score < bestScore) {
                        bestScore = score;
                        if (best == null) best = new Next();
                        best.way = w;
                        best.index = i;
                        best.step = dir;
                    }
                }
            }
        }
        if (best == null && named) best = sameName(roads, from, lat, lng, arrive, fromKey);
        return best;
    }

    private static boolean closedRing(Roads.Way w) {
        int n = w.lat.length;
        return n >= 4 && (w.flags & Roads.ONEWAY) != 0
                && Math.abs(w.lat[0] - w.lat[n - 1]) <= JOIN && Math.abs(w.lng[0] - w.lng[n - 1]) <= JOIN;
    }

    /**
     * Into a roundabout (a closed one-way ring): out by the exit that goes on most nearly the way
     * the car came in (the same road name first), with the ring's points on the way round.
     */
    private static Next roundabout(List<Roads.Way> near, Roads.Way from, int eLat, int eLng, double arrive, String fromKey, boolean named) {
        for (Roads.Way ring : near) {
            if (ring == from || !closedRing(ring)) continue;
            int n = ring.lat.length;
            int entry = -1;
            for (int i = 0; i < n - 1; i++) {
                if (Math.abs(ring.lat[i] - eLat) <= JOIN && Math.abs(ring.lng[i] - eLng) <= JOIN) {
                    entry = i;
                    break;
                }
            }
            if (entry < 0) continue;
            Next best = ringExit(near, ring, from, entry, arrive, fromKey, named);
            if (best != null) return best;
        }
        return null;
    }

    private static Next ringExit(List<Roads.Way> near, Roads.Way ring, Roads.Way from, int entry, double arrive, String fromKey, boolean named) {
        int n = ring.lat.length;
        Next best = null;
        double bestScore = Double.MAX_VALUE;
        List<double[]> arc = new ArrayList<>();
        for (int s = 1; s < n - 1; s++) {
            int v = (entry + s) % (n - 1);
            arc.add(new double[] {ring.lat[v] / 1e6, ring.lng[v] / 1e6});
            for (Roads.Way w : near) {
                if (w == ring || w == from || w.id == ring.id) continue;
                for (int i = 0; i < w.lat.length; i++) {
                    if (Math.abs(w.lat[i] - ring.lat[v]) > JOIN || Math.abs(w.lng[i] - ring.lng[v]) > JOIN) continue;
                    for (int dir = -1; dir <= 1; dir += 2) {
                        int j = i + dir;
                        if (j < 0 || j >= w.lat.length) continue;
                        if ((w.flags & Roads.ONEWAY) != 0 && dir < 0) continue;
                        if ((w.flags & Roads.ONEWAY_BACK) != 0 && dir > 0) continue;
                        double b = Geo.bearing(w.lat[i] / 1e6, w.lng[i] / 1e6, w.lat[j] / 1e6, w.lng[j] / 1e6);
                        double turn = Geo.diff(b, arrive);
                        if (turn > 120) continue;
                        boolean sameName = named && Roads.key(w).equals(fromKey);
                        double score = turn - (sameName ? 90 : 0);
                        if (score < bestScore) {
                            bestScore = score;
                            if (best == null) best = new Next();
                            best.way = w;
                            best.index = i;
                            best.step = dir;
                            best.via = new ArrayList<>(arc);
                        }
                    }
                }
            }
        }
        return best;
    }

    /**
     * A named road that stops at a junction and goes on under the same name a little further
     * (a split roundabout, the two sides of a divided road meeting): over to it, up to 150 m.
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
                    if ((w.flags & Roads.ONEWAY) != 0 && dir < 0) continue;
                    if ((w.flags & Roads.ONEWAY_BACK) != 0 && dir > 0) continue;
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
