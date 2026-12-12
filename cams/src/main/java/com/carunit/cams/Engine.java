package com.carunit.cams;

import java.util.List;

/**
 * Works out, for every GPS fix: the speed, the road and its limit, the camera ahead (if any)
 * and when it has been passed. Plain Java so it can be tested off the device.
 */
final class Engine {
    static final int SOUND_START = 1;
    static final int SOUND_NEAR = 2;
    static final int SOUND_URGENT = 3;
    static final int SOUND_OVER = 4;

    static final int OK = 0;
    static final int WARN = 1;
    static final int BAD = 2;

    static final long DAY = 86_400_000L;

    interface Sites {
        List<Site> near(double lat, double lng, double radius);

        List<Site> onRoad(String key);
    }

    interface Out {
        /** kind is one of SOUND_*; type is the camera type for SOUND_START, else -1. */
        void sound(int kind, int type);

        /** A speed site was just passed: ask about it when it is potential, or confirmed but stale. */
        void passed(Site s, boolean stale);
    }

    static final class Config {
        final boolean[] on = {true, true, true, true};
        final int[] dist = {1000, 300, 300, 1000};
        int maybeMode = Prefs.MAYBE_QUIET;
        /** 0: never ask whether a confirmed mobile camera is still there. */
        int recheckDays = 7;
        boolean overBeep = false;
        boolean sounds = true;
        int limitHold = 2000;
        int limitSwitch = 3000;
    }

    /** The camera being approached. */
    static final class Alert {
        Site site;
        int dist;
        int total;
        int road;
        int detect;
        int level;
        boolean maybe;
        boolean stale;
        boolean muted;
    }

    /** Everything the screens need after a fix. */
    static final class Live {
        boolean hasFix;
        long time;
        double lat;
        double lng;
        float kmh;
        float heading;
        boolean moving;
        int limit;
        String road = "";
        String roadKey;
        boolean over;
        /** At or over the detection speed for the road's limit, camera or not. */
        boolean overDetect;
        Alert alert;
        Site next;
        int nextDist = -1;
    }

    private boolean haveLast;
    private double lastLat;
    private double lastLng;
    private long lastTime;
    private float heading;
    private long headingTime = -1_000_000L;

    private long wayId = -1;
    private String roadKey;
    private String roadName = "";
    private long roadTime;

    private Site cur;
    private double curMin;
    private int curMissing;
    private boolean curHalf;
    private boolean curMuted;
    private long lastUrgent;

    private long overSince;
    private long lastOverBeep = -1_000_000L;

    private int lastLimit;
    private String lastLimitRoad;

    private long nextAt;
    private Site next;
    private int nextDist = -1;

    void muteCurrent() {
        curMuted = true;
    }

    Live step(double lat, double lng, float speedMs, boolean hasSpeed, float bearing, boolean hasBearing,
              long now, Sites sites, Roads roads, Config cfg, Out out) {
        double moved = haveLast ? Geo.dist(lastLat, lastLng, lat, lng) : 0;
        double dt = haveLast ? Math.max(0.001, (now - lastTime) / 1000.0) : 0;
        // Some receivers report a speed of 0 while the car is clearly moving: trust the distance then.
        float calc = haveLast && dt < 10 ? (float) (moved / dt) : 0f;
        float spd = hasSpeed && (speedMs > 0.5f || calc < 2f) ? speedMs : calc;
        float kmh = spd * 3.6f;
        if (hasBearing && spd > 2.5f) {
            heading = bearing;
            headingTime = now;
        } else if (haveLast && moved > 12 && dt < 10) {
            heading = (float) Geo.bearing(lastLat, lastLng, lat, lng);
            headingTime = now;
        }
        boolean headingOk = now - headingTime < 15_000L;
        lastLat = lat;
        lastLng = lng;
        lastTime = now;
        haveLast = true;

        // The road under the car.
        if (roads != null) {
            Roads.Match m = null;
            try {
                m = roads.match(lat, lng, heading, headingOk && spd > 3f, 30, wayId);
            } catch (RuntimeException ignored) {
                m = null;
            }
            if (m != null) {
                wayId = m.way.id;
                roadKey = m.key;
                roadName = roads.name(m.way.name);
                roadTime = now;
            } else if (now - roadTime > 8000) {
                wayId = -1;
                roadKey = null;
                roadName = "";
            }
        }

        int limit = roadLimit(lat, lng, headingOk && kmh >= 8, sites, cfg);
        boolean over = limit > 0 && kmh >= limit + 1;
        boolean overDetect = limit > 0 && kmh >= Site.detectFor(limit);

        // The camera ahead.
        double maxDist = 0;
        for (int t = 0; t < Site.CAM_TYPES; t++) if (cfg.on[t]) maxDist = Math.max(maxDist, cfg.dist[t]);
        Site best = null;
        double bestD = Double.MAX_VALUE;
        if (maxDist > 0 && headingOk) {
            for (Site s : sites.near(lat, lng, maxDist + 30)) {
                if (!usable(s, cfg)) continue;
                double d = Geo.dist(lat, lng, s.lat, s.lng);
                boolean isCur = cur != null && cur.id.equals(s.id);
                if (d > cfg.dist[s.type] + (isCur ? 30 : 0)) continue;
                if (!ahead(s, d, lat, lng)) continue;
                int wb = s.watchBearing();
                if (wb >= 0 && Geo.diff(heading, wb) > 60) continue;
                if (d < bestD) {
                    bestD = d;
                    best = s;
                }
            }
        }

        if (cur != null) {
            double d = Geo.dist(lat, lng, cur.lat, cur.lng);
            boolean still = best != null && best.id.equals(cur.id);
            if (d < curMin) curMin = d;
            boolean passed = (curMin < 200 && d > curMin + 30) || (!still && curMin < 60);
            if (still && !passed) {
                curMissing = 0;
            } else {
                if (!still) curMissing++;
                if (passed || curMissing >= 4) {
                    Site done = cur;
                    cur = null;
                    if (passed && done.type == Site.SPEED) {
                        boolean stale = stale(done, now, cfg);
                        if (done.potential() || stale) out.passed(done, stale);
                    }
                    if (best != null && best.id.equals(done.id)) best = null;
                }
            }
        }
        if (cur == null && best != null && kmh >= 8) {
            cur = best;
            curMin = bestD;
            curMissing = 0;
            curHalf = false;
            curMuted = false;
            lastUrgent = 0;
            if (loud(cur, cfg)) out.sound(SOUND_START, cur.type);
        }

        Alert a = null;
        if (cur != null) {
            double d = Geo.dist(lat, lng, cur.lat, cur.lng);
            a = new Alert();
            a.site = cur.copy();
            a.dist = (int) Math.round(d);
            a.total = cfg.dist[cur.type];
            a.road = cur.road;
            a.detect = cur.detectSpeed();
            a.level = level(cur.type, kmh, a.road, a.detect);
            a.maybe = cur.potential();
            a.stale = stale(cur, now, cfg);
            a.muted = curMuted;
            boolean loud = loud(cur, cfg);
            if (!curHalf && d <= a.total * 0.4) {
                curHalf = true;
                if (loud) out.sound(SOUND_NEAR, -1);
            }
            if (a.level == BAD && loud && d <= a.total * 0.7 && now - lastUrgent >= 4000) {
                lastUrgent = now;
                out.sound(SOUND_URGENT, -1);
            }
        }

        // Driving over the road's limit (outside a camera alert, which has its own sound).
        if (over) {
            if (overSince == 0) overSince = now;
            if (a == null && cfg.overBeep && cfg.sounds && now - overSince >= 3000 && now - lastOverBeep >= 30_000L) {
                lastOverBeep = now;
                out.sound(SOUND_OVER, -1);
            }
        } else {
            overSince = 0;
        }

        // The next camera further ahead, for the home screen card.
        if (now >= nextAt) {
            nextAt = now + 3000;
            next = null;
            nextDist = -1;
            if (headingOk) {
                double nb = 8000;
                for (Site s : sites.near(lat, lng, 8000)) {
                    if (!usable(s, cfg)) continue;
                    double d = Geo.dist(lat, lng, s.lat, s.lng);
                    if (d >= nb) continue;
                    double ang = Geo.diff(Geo.bearing(lat, lng, s.lat, s.lng), heading);
                    boolean same = roadKey != null && roadKey.equals(s.roadKey);
                    if (ang > (same ? 75 : 35)) continue;
                    int wb = s.watchBearing();
                    if (wb >= 0 && Geo.diff(heading, wb) > 60) continue;
                    nb = d;
                    next = s;
                }
                if (next != null) nextDist = (int) Math.round(nb);
            }
        }

        Live l = new Live();
        l.hasFix = true;
        l.time = now;
        l.lat = lat;
        l.lng = lng;
        l.kmh = kmh;
        l.heading = heading;
        l.moving = kmh >= 8;
        l.limit = limit;
        l.road = roadName == null ? "" : roadName;
        l.roadKey = roadKey;
        l.over = over;
        l.overDetect = overDetect;
        l.alert = a;
        l.next = next == null ? null : next.copy();
        l.nextDist = nextDist;
        return l;
    }

    private boolean ahead(Site s, double d, double lat, double lng) {
        if (d < 40) return true;
        double ang = Geo.diff(Geo.bearing(lat, lng, s.lat, s.lng), heading);
        boolean sameRoad = roadKey != null && roadKey.equals(s.roadKey);
        if (sameRoad) return ang <= 75;
        double lateral = d * Math.sin(Math.toRadians(Math.min(90, ang)));
        return ang <= 30 && lateral <= 50;
    }

    static boolean stale(Site s, long now, Config cfg) {
        return s.type == Site.SPEED && s.status == Site.CONFIRMED && cfg.recheckDays > 0
                && now - s.confirmedAt > cfg.recheckDays * DAY;
    }

    /**
     * The road's limit from the speed points (cameras with a road speed, and limit points) on the
     * same road that watch the way the car goes: a passed point holds for limitHold metres, the next
     * one takes over once it is within limitSwitch (the lower wins when both apply); otherwise the
     * next one ahead; with none ahead the last limit stays.
     */
    private int roadLimit(double lat, double lng, boolean useHeading, Sites sites, Config cfg) {
        if (roadKey == null) {
            lastLimit = 0;
            lastLimitRoad = null;
            return 0;
        }
        if (!roadKey.equals(lastLimitRoad)) {
            lastLimit = 0;
            lastLimitRoad = roadKey;
        }
        double behindD = Double.MAX_VALUE;
        int behind = 0;
        double aheadD = Double.MAX_VALUE;
        int ahead = 0;
        for (Site s : sites.onRoad(roadKey)) {
            if (s.road <= 0) continue;
            double d = Geo.dist(lat, lng, s.lat, s.lng);
            if (d > 20_000) continue;
            int wb = s.watchBearing();
            if (useHeading && wb >= 0 && Geo.diff(heading, wb) > 60) continue;
            boolean isAhead;
            if (!useHeading) isAhead = false;
            else if (d < 25) isAhead = false;
            else isAhead = Geo.diff(Geo.bearing(lat, lng, s.lat, s.lng), heading) <= 80;
            if (isAhead) {
                if (d < aheadD) {
                    aheadD = d;
                    ahead = s.road;
                }
            } else if (d < behindD) {
                behindD = d;
                behind = s.road;
            }
        }
        int limit = 0;
        if (!useHeading) {
            // Stopped or no direction: keep what we had, else the nearest point.
            limit = lastLimit > 0 ? lastLimit : behind > 0 ? behind : ahead;
        } else {
            boolean hold = behind > 0 && behindD <= cfg.limitHold;
            boolean take = ahead > 0 && aheadD <= cfg.limitSwitch;
            if (hold && take) limit = Math.min(behind, ahead);
            else if (hold) limit = behind;
            else if (take) limit = ahead;
            else if (ahead > 0) limit = ahead;
            else if (lastLimit > 0) limit = lastLimit;
            else limit = behind;
        }
        if (limit > 0) lastLimit = limit;
        return limit;
    }

    private static boolean usable(Site s, Config cfg) {
        if (!s.camera() || !cfg.on[s.type] || s.muted) return false;
        return !(s.potential() && cfg.maybeMode == Prefs.MAYBE_OFF);
    }

    private boolean loud(Site s, Config cfg) {
        if (!cfg.sounds || curMuted) return false;
        return !(s.potential() && cfg.maybeMode == Prefs.MAYBE_QUIET);
    }

    static int level(int type, float kmh, int road, int detect) {
        if (type == Site.BELT || type == Site.LIMIT) return OK;
        if (detect > 0 && kmh >= detect) return BAD;
        if (road > 0 && kmh > road) return WARN;
        return OK;
    }
}
