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

        /** A line for the diary (alerts, cameras left out, cameras passed without an alert). */
        void info(String what);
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
        /** Alert distance from the road's speed (speedDist by band) instead of the type's distance. */
        boolean distBySpeed = false;
        final int[] speedDist = {250, 300, 700, 1200, 2000};
        /** Alert only for cameras on the road the car is on (the road traced ahead). */
        boolean roadFocus = false;
    }

    /** The bands of speedDist: up to 60, 80, 100, 120, and over 120. */
    static final int[] SPEED_BANDS = {60, 80, 100, 120};

    static int band(int roadSpeed) {
        for (int i = 0; i < SPEED_BANDS.length; i++) if (roadSpeed <= SPEED_BANDS[i]) return i;
        return SPEED_BANDS.length;
    }

    /** How far ahead a camera starts its alert: by its road's speed (or the limit now), else by its type. */
    static int alertDist(Site s, int limitNow, Config cfg) {
        int r = s.road > 0 ? s.road : limitNow;
        if (!cfg.distBySpeed || r <= 0) return cfg.dist[s.type];
        return cfg.speedDist[band(r)];
    }

    private static int maxAlertDist(Config cfg) {
        int m = 0;
        for (int t = 0; t < Site.CAM_TYPES; t++) if (cfg.on[t]) m = Math.max(m, cfg.dist[t]);
        if (cfg.distBySpeed && m > 0) for (int d : cfg.speedDist) m = Math.max(m, d);
        return m;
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
    /** Where the heading was last seen: standing there, the car still faces the same way. */
    private double headLat;
    private double headLng;
    private boolean haveHead;

    private long wayId = -1;
    private String roadKey;
    private String roadName = "";
    private long roadTime;
    private Roads.Way roadWay;
    private double roadLat;
    private double roadLng;

    private Path path;
    private long pathAt;
    private double pathLat;
    private double pathLng;
    private long pathWay = -2;

    private Site cur;
    private double curMin;
    private float curMinKmh;
    private int curMissing;
    private boolean curHalf;
    private boolean curMuted;
    private int curTotal;
    private long lastUrgent;

    /** The camera just passed: no new alert for it while it is still close behind. */
    private String passedId;
    private long passedAt;

    /** The alert that just ended without the camera being passed (to resume it quietly). */
    private String endedId;
    private long endedAt;
    private boolean endedHalf;
    private boolean endedMuted;

    /** Per camera: when it last alerted, when it was last noted as left out or passed unalerted. */
    private final java.util.Map<String, Long> alertedAt = new java.util.HashMap<>();
    private final java.util.Map<String, Long> notedAt = new java.util.HashMap<>();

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
        lastOut = out;
        double moved = haveLast ? Geo.dist(lastLat, lastLng, lat, lng) : 0;
        double dt = haveLast ? Math.max(0.001, (now - lastTime) / 1000.0) : 0;
        // Some receivers report a speed of 0 while the car is clearly moving: trust the distance then.
        float calc = haveLast && dt < 10 ? (float) (moved / dt) : 0f;
        float spd = hasSpeed && (speedMs > 0.5f || calc < 2f) ? speedMs : calc;
        float kmh = spd * 3.6f;
        if (hasBearing && spd > 2.5f) {
            heading = bearing;
            headingTime = now;
            headLat = lat;
            headLng = lng;
            haveHead = true;
        } else if (haveLast && moved > 12 && dt < 10) {
            heading = (float) Geo.bearing(lastLat, lastLng, lat, lng);
            headingTime = now;
            headLat = lat;
            headLng = lng;
            haveHead = true;
        }
        // Standing (at a light, in traffic) the car still faces the way it came: the direction,
        // the road and the alert stay instead of coming and going.
        boolean standing = haveHead && Geo.dist(headLat, headLng, lat, lng) < 20;
        boolean headingOk = now - headingTime < 15_000L || standing;
        lastLat = lat;
        lastLng = lng;
        lastTime = now;
        haveLast = true;

        // The road under the car.
        if (roads != null) {
            boolean keep = spd <= 3f && roadWay != null && Geo.dist(roadLat, roadLng, lat, lng) < 20;
            if (keep) {
                roadTime = now;
            } else {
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
                    roadWay = m.way;
                    roadLat = lat;
                    roadLng = lng;
                } else if (now - roadTime > 8000) {
                    wayId = -1;
                    roadKey = null;
                    roadName = "";
                    roadWay = null;
                }
            }
        }

        int limit = roadLimit(lat, lng, headingOk && kmh >= 8, sites, cfg);
        boolean over = limit > 0 && kmh >= limit + 1;
        boolean overDetect = limit > 0 && kmh >= Site.detectFor(limit);

        // The camera ahead.
        double maxDist = maxAlertDist(cfg);
        Site best = null;
        double bestD = Double.MAX_VALUE;
        int bestTotal = 0;
        Path road = null;
        boolean focus = cfg.roadFocus && roads != null && roadWay != null && headingOk;
        if (maxDist > 0 && headingOk) {
            for (Site s : sites.near(lat, lng, maxDist + 30)) {
                if (!usable(s, cfg)) continue;
                double d = Geo.dist(lat, lng, s.lat, s.lng);
                boolean isCur = cur != null && cur.id.equals(s.id);
                int total = isCur ? curTotal : alertDist(s, limit, cfg);
                if (d > total + (isCur ? 30 : 0)) continue;
                int wb = s.watchBearing();
                if (wb >= 0 && Geo.diff(heading, wb) > 60) continue;
                if (passedId != null && passedId.equals(s.id) && now - passedAt < 60_000L) continue;
                if (!ahead(s, d, lat, lng)) {
                    // Off the straight line ahead: on a winding road it can still be on the car's road.
                    if (!focus) continue;
                    if (d >= 40 && Geo.diff(Geo.bearing(lat, lng, s.lat, s.lng), heading) > 100) continue;
                }
                if (focus) {
                    if (road == null) road = path(roads, lat, lng, maxDist + 100, now);
                    if (road != null && !onRoad(road, s, d, kmh)) {
                        if (d >= 100 && ahead(s, d, lat, lng)) {
                            note("skip " + s.id, now, "تجاهلت " + Site.typeName(s.type) + " " + s.id + " على بعد " + Math.round(d)
                                    + " م: مو على طريقك (" + (roadName.isEmpty() ? "—" : roadName) + ")");
                        }
                        continue;
                    }
                    if (road == null && !ahead(s, d, lat, lng)) continue;
                }
                if (d < bestD) {
                    bestD = d;
                    best = s;
                    bestTotal = total;
                }
            }
        }

        if (cur != null) {
            double d = Geo.dist(lat, lng, cur.lat, cur.lng);
            boolean still = best != null && best.id.equals(cur.id);
            if (d < curMin) curMin = d;
            boolean passed = (curMin < 200 && d > curMin + 30) || (!still && curMin < 60);
            if (d <= curMin) curMinKmh = kmh;
            if (still && !passed) {
                curMissing = 0;
            } else {
                if (!still) curMissing++;
                if (passed || curMissing >= 4) {
                    Site done = cur;
                    cur = null;
                    if (passed) {
                        passedId = done.id;
                        passedAt = now;
                        out.info("تعديت " + Site.typeName(done.type) + " " + done.id + ": أقرب مسافة " + Math.round(curMin)
                                + " م وسرعتك عندها " + Math.round(curMinKmh));
                    } else {
                        out.info("انتهى تنبيه " + done.id + " قبل ما تتعداها: آخر مسافة " + Math.round(d) + " م · سرعتك "
                                + Math.round(kmh) + (headingOk ? " · طلعت من طريقها" : " · ما فيه اتجاه"));
                        endedId = done.id;
                        endedAt = now;
                        endedHalf = curHalf;
                        endedMuted = curMuted;
                    }
                    if (passed && done.type == Site.SPEED) {
                        boolean stale = stale(done, now, cfg);
                        if (done.potential() || stale) out.passed(done, stale);
                    }
                    if (best != null && best.id.equals(done.id)) best = null;
                }
            }
        }
        if (cur == null && best != null && kmh >= 8) {
            // The same camera again soon after its alert broke off (a stop, a bad reading): carry on
            // quietly instead of starting over with its first sound.
            boolean resumed = best.id.equals(endedId) && now - endedAt < 120_000L;
            cur = best;
            curMin = bestD;
            curMinKmh = kmh;
            curMissing = 0;
            curTotal = bestTotal;
            curHalf = resumed && endedHalf;
            curMuted = resumed && endedMuted;
            lastUrgent = 0;
            alertedAt.put(cur.id, now);
            out.info((resumed ? "رجع تنبيه " : "تنبيه: ") + Site.typeName(cur.type) + " " + cur.id + " على بعد " + Math.round(bestD)
                    + " م · سرعتك " + Math.round(kmh) + " · الرصد " + cur.detectSpeed() + " · يبدأ من " + curTotal + " م"
                    + (cfg.distBySpeed ? " (سرعة الطريق " + (cur.road > 0 ? cur.road : limit) + ")" : "")
                    + " · طريقك " + (roadName.isEmpty() ? "—" : roadName)
                    + (focus ? (road != null ? " · على طريقك" : " · بدون تتبع الطريق") : "")
                    + (cur.potential() ? " · محتمل" : "") + (curMuted ? " · مكتوم" : ""));
            if (loud(cur, cfg) && !resumed) out.sound(SOUND_START, cur.type);
        }
        if (cur != null) alertedAt.put(cur.id, now);
        if (kmh >= 20) passedUnalerted(lat, lng, kmh, now, sites, cfg);

        Alert a = null;
        if (cur != null) {
            double d = Geo.dist(lat, lng, cur.lat, cur.lng);
            a = new Alert();
            a.site = cur.copy();
            a.dist = (int) Math.round(d);
            a.total = curTotal;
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

    /** The road traced ahead of the car, kept for two seconds or 60 metres on the same way. */
    private Path path(Roads roads, double lat, double lng, double maxDist, long now) {
        if (path != null && pathWay == roadWay.id && now - pathAt < 2000 && Geo.dist(pathLat, pathLng, lat, lng) < 60) return path;
        try {
            path = Path.trace(roads, roadWay, lat, lng, heading, maxDist);
        } catch (RuntimeException e) {
            path = null;
        }
        pathAt = now;
        pathLat = lat;
        pathLng = lng;
        pathWay = roadWay.id;
        return path;
    }

    /**
     * On the traced road: within 35 m of it; when the camera's own road is known by name and the
     * traced road never takes that name (a service road beside the main road), within 15 m below 90 km/h.
     */
    private static boolean onRoad(Path road, Site s, double d, float kmh) {
        double off = road.distTo(s.lat, s.lng);
        boolean named = s.roadKey != null && s.roadKey.startsWith("n");
        // At highway speed the car is on the main road even if the map put it on the service road
        // beside it: the camera of the main road must not be lost.
        double tol = named && !road.keys.contains(s.roadKey) && kmh < 90 ? 15 : 35;
        return off <= tol;
    }

    /** A diary line about a camera, at most once in ten minutes for each kind and camera. */
    private void note(String key, long now, String what) {
        Long last = notedAt.get(key);
        if (last != null && now - last < 600_000L) return;
        notedAt.put(key, now);
        out(what);
    }

    private Out lastOut;

    private void out(String what) {
        if (lastOut != null) lastOut.info(what);
    }

    /** A camera right beside the car, watching its way, that gave no alert: worth knowing. */
    private void passedUnalerted(double lat, double lng, float kmh, long now, Sites sites, Config cfg) {
        for (Site s : sites.near(lat, lng, 40)) {
            if (!usable(s, cfg)) continue;
            if (cur != null && cur.id.equals(s.id)) continue;
            Long a = alertedAt.get(s.id);
            if (a != null && now - a < 180_000L) continue;
            int wb = s.watchBearing();
            if (wb >= 0 && Geo.diff(heading, wb) > 60) continue;
            double d = Geo.dist(lat, lng, s.lat, s.lng);
            if (d > 30) continue;
            note("miss " + s.id, now, "مريت جنب " + Site.typeName(s.type) + " " + s.id + " (" + Math.round(d) + " م) بدون تنبيه · سرعتك "
                    + Math.round(kmh) + " · طريقك " + (roadName.isEmpty() ? "—" : roadName));
        }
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
     * one takes over once it is within limitSwitch (the lower wins when both apply); in between the
     * last limit stays; with nothing known yet, the nearest passed point, else the next one ahead.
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
            // Past the hold the passed limit stays until the next point is near: a point far
            // ahead (it can be 20 km) is not the limit of the road the car is on now.
            if (hold && take) limit = Math.min(behind, ahead);
            else if (hold) limit = behind;
            else if (take) limit = ahead;
            else if (lastLimit > 0) limit = lastLimit;
            else if (behind > 0) limit = behind;
            else limit = ahead;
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
