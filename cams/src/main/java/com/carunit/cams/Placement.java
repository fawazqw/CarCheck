package com.carunit.cams;

import java.util.ArrayList;
import java.util.List;

/**
 * Works out which road a camera belongs to, and the way it watches. A camera stands beside its
 * road, often between it and a service road or a second carriageway, so the nearest line on the
 * map is not always its own: a camera of a 100 road does not belong to the service road next to it.
 * Plain Java so it can be tested off the device.
 */
final class Placement {
    /** For Site.ways, Site.roadKey, Site.autoBearing and (when the written one was snapped) Site.bearing. */
    String ways = "";
    String roadKey = "";
    int autoBearing = -1;
    int bearing;

    /** Scores this near each other (metres) leave open which of two roads a camera belongs to. */
    private static final double EITHER = 7;

    private static final class Option {
        Roads.Match m;
        int dir;
        double travel;
        double score;
        /** The road that runs along a bigger one for its shops and turns. */
        boolean beside;
    }

    static Placement of(Roads roads, Site s) {
        Placement p = new Placement();
        p.bearing = s.bearing;
        List<Roads.Match> near = roads.candidates(s.lat, s.lng, 60);
        if (near.isEmpty() || near.get(0).dist > 45) return p;
        if (s.bearing >= 0) p.bearing = snap(s.bearing, near);

        List<Option> all = new ArrayList<>();
        for (Roads.Match m : near) {
            for (int dir = -1; dir <= 1; dir += 2) {
                if (dir > 0 ? !m.way.forward() : !m.way.backward()) continue;
                Option o = new Option();
                o.m = m;
                o.dir = dir;
                o.travel = (m.bearing + (dir > 0 ? 0 : 180)) % 360;
                o.beside = beside(m, near);
                o.score = m.dist + standing(m.way, s) + (o.beside ? speed(s) >= 100 ? 25 : speed(s) >= 80 ? 10 : 0 : 0);
                if (p.bearing >= 0 && Geo.diff(o.travel, p.bearing) > 60) o.score += 200;
                all.add(o);
            }
        }
        Option best = null;
        for (Option o : all) if (o.m.dist <= 45 && (best == null || o.score < best.score)) best = o;
        if (best == null) return p;
        p.roadKey = best.m.key;

        // A traffic light watches every road that comes to it, unless its direction is written.
        boolean light = s.type == Site.SIGNAL && p.bearing < 0;
        List<Option> own = new ArrayList<>();
        for (Option o : all) {
            boolean in;
            if (o == best) {
                in = true;
            } else if (light) {
                in = o.m.dist <= 35 && o.m.way.cls <= Math.max(best.m.way.cls, Roads.TERTIARY);
            } else {
                double turn = Geo.diff(o.travel, best.travel);
                boolean sameRoad = o.m.key.equals(best.m.key)
                        || (o.m.way.cls == best.m.way.cls && o.m.way.name < 0 && best.m.way.name < 0);
                if (turn <= 40) {
                    // The next piece of the same road, where the map cuts it beside the camera; or two
                    // big roads side by side with the camera between them, when it could be either's.
                    in = sameRoad && o.m.dist <= best.m.dist + 12
                            || o.score <= best.score + EITHER && (!o.beside || best.beside) && o.m.way.cls <= Roads.SECONDARY && best.m.way.cls <= Roads.SECONDARY;
                } else if (turn >= 140) {
                    // The other direction: written as both ways, a two-way road, or a camera between the two sides.
                    boolean sameWay = o.m.way.id == best.m.way.id && !best.m.way.oneway();
                    boolean both = p.bearing == Site.BOTH;
                    in = p.bearing < 0 && (sameWay || sameRoad && (both || Math.abs(o.m.dist - best.m.dist) <= 8));
                } else {
                    in = false;
                }
            }
            if (in) own.add(o);
        }

        StringBuilder b = new StringBuilder();
        boolean oneDirection = true;
        for (int i = 0; i < own.size(); i++) {
            Option o = own.get(i);
            if (Geo.diff(o.travel, best.travel) > 60) oneDirection = false;
            boolean done = false;
            for (int k = 0; k < i; k++) if (own.get(k).m.way.id == o.m.way.id && own.get(k).dir == o.dir) done = true;
            if (done) continue;
            if (b.length() > 0) b.append(',');
            b.append(o.m.way.id).append(':').append(o.dir);
        }
        p.ways = b.toString();
        if (p.bearing == -1 && oneDirection && best.m.way.oneway()) p.autoBearing = (int) Math.round(best.travel) % 360;
        return p;
    }

    private static int speed(Site s) {
        return s.road > 0 ? s.road : s.type == Site.LIMIT ? 0 : 80;
    }

    /**
     * A one-way road without a name, close beside a named one of a bigger class that goes the same
     * way: its frontage road, whatever class the map gives it. A driver on it is not on the camera's road.
     */
    private static boolean beside(Roads.Match m, List<Roads.Match> near) {
        if (m.way.name >= 0 || !m.way.oneway() || (m.way.flags & Roads.LINK) != 0) return false;
        for (Roads.Match o : near) {
            if (o.way.name >= 0 && o.way.oneway() && o.way.cls < m.way.cls && o.dist <= 45
                    && Geo.diff(Roads.travel(o), Roads.travel(m)) <= 25) return true;
        }
        return false;
    }

    /** Metres added to a road that is an unlikely one for this camera (by the camera's road speed). */
    private static double standing(Roads.Way w, Site s) {
        int speed = speed(s);
        double add;
        switch (w.cls) {
            case Roads.SERVICE:
                add = 30;
                break;
            case Roads.RESIDENTIAL:
                add = speed >= 100 ? 30 : speed >= 70 ? 18 : 0;
                break;
            case Roads.MINOR:
                add = speed >= 100 ? 15 : speed >= 70 ? 8 : 0;
                break;
            case Roads.TERTIARY:
                add = speed >= 100 ? 8 : 0;
                break;
            case Roads.SECONDARY:
            case Roads.PRIMARY:
                // Beside a highway, the camera of a 100 road is more likely the highway's.
                add = speed >= 100 ? 4 : 0;
                break;
            default:
                add = 0;
        }
        return add + ((w.flags & Roads.LINK) != 0 ? 12 : 0);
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

    void apply(Site s) {
        s.ways = ways;
        s.roadKey = roadKey;
        s.autoBearing = autoBearing;
        s.bearing = bearing;
    }
}
