package com.carunit.cams;

import java.util.ArrayList;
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
    /** No position any more, so no alerts; and they are back (Silence decides, not the engine). */
    static final int SOUND_LOST = 5;
    static final int SOUND_BACK = 6;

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
        /** The next cameras along the road (up to three, nearest first), and the metres to each. */
        List<Site> upcoming = java.util.Collections.emptyList();
        int[] upcomingDist = {};
        /** How sure it is of the road under the car (0..1), and whether the car is on a road of the map. */
        float sure = 1f;
        boolean onMap = true;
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

    private final Matcher matcher = new Matcher();
    private String roadKey;
    private String roadName = "";
    private long roadTime;
    /** The road the limit is read for: a named road goes on through a piece the map has no name for. */
    private String limitKey;
    private int limitCls;
    private long limitKeyAt;

    /** A road traced ahead of one guess of where the car is. */
    private static final class Traced {
        Path path;
        double p;
        long id;
        double lat;
        double lng;
        long at;
    }

    private List<Traced> traced = new ArrayList<>();
    private static final int TRACE = 2600;

    private Site cur;
    private double curMin;
    /** Metres to it along the road at the last reading (-1 when it was not on the road ahead). */
    private double curAlong = -1;
    private float curMinKmh;
    private int curMissing;
    private boolean curHalf;
    private boolean curMuted;
    private int curTotal;
    private long lastUrgent;

    /** The camera just passed: no new alert for it while it is still close behind. */
    private Site passedSite;
    private long passedAt = -1_000_000L;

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
    private List<Site> upcoming = new ArrayList<>();
    private int[] upcomingDist = {};

    /**
     * "Not on my road": ends the alert, and gives the camera's id and the ways it was thought to
     * watch from here (as "id:dir,…", "" when unknown); null when nothing is alerting.
     */
    String[] notMine(long now) {
        if (cur == null) return null;
        StringBuilder b = new StringBuilder();
        for (Traced t : traced) {
            String w = t.path.wayAt(cur);
            if (w == null || (',' + b.toString() + ',').contains(',' + w + ',')) continue;
            if (b.length() > 0) b.append(',');
            b.append(w);
        }
        String[] r = {cur.id, b.toString()};
        passedSite = cur;
        passedAt = now;
        cur = null;
        return r;
    }

    /** For the checks off the device. */
    Matcher matcher() {
        return matcher;
    }

    void muteCurrent() {
        curMuted = true;
    }

    /** Works on one reading: accuracy in metres (0 when not known), now by a clock that never jumps, wall by the unit's clock. */
    Live step(double lat, double lng, float speedMs, boolean hasSpeed, float bearing, boolean hasBearing, float accuracy,
              long now, long wall, Sites sites, Roads roads, Config cfg, Out out) {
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
            try {
                matcher.step(roads, lat, lng, kmh, heading, headingOk, accuracy > 0 ? accuracy : 5, now);
            } catch (RuntimeException e) {
                matcher.reset();
            }
            follow(roads, matcher.best(), now);
        }

        int limit = roadLimit(lat, lng, headingOk && kmh >= 8, now, sites, cfg);
        boolean over = limit > 0 && kmh >= limit + 1;
        boolean overDetect = limit > 0 && kmh >= Site.detectFor(limit);

        // The camera ahead.
        double maxDist = maxAlertDist(cfg);
        Site best = null;
        double bestD = Double.MAX_VALUE;
        int bestTotal = 0;
        double curNow = -1;
        boolean focus = cfg.roadFocus && roads != null;
        if (focus && headingOk) trace(roads, lat, lng, now);
        else traced.clear();
        if (maxDist > 0 && headingOk) {
            for (Site s : sites.near(lat, lng, maxDist + 30)) {
                if (!usable(s, cfg)) continue;
                double d = Geo.dist(lat, lng, s.lat, s.lng);
                boolean isCur = cur != null && cur.id.equals(s.id);
                int total = isCur ? curTotal : alertDist(s, limit, cfg);
                if (d > total + (isCur ? 30 : 0)) continue;
                int wb = s.watchBearing();
                if (wb >= 0 && Geo.diff(heading, wb) > 75) continue;
                if (justPassed(s, now)) continue;
                double to;
                if (focus) {
                    double[] on = onRoad(s);
                    if (s.placed() || !traced.isEmpty()) {
                        // Sure enough that it is on the car's road to start, and to go on once started.
                        if (on[0] < (isCur ? 0.2 : 0.45)) {
                            if (!isCur && d >= 100 && ahead(s, d, lat, lng)) {
                                note("skip " + s.id, now, "تجاهلت " + Site.typeName(s.type) + " " + s.id + " على بعد " + Math.round(d)
                                        + " م: مو على طريقك (" + where() + (on[0] > 0 ? " · احتمال " + Math.round(on[0] * 100) + "%" : "") + ")");
                            }
                            continue;
                        }
                        to = on[1];
                        if (to > total + (isCur ? 60 : 0)) continue;
                        // Just after two roads part it takes a few seconds to know which one it is.
                        if (!isCur && on[0] < 0.85 && to > total * 0.5 && wait(s.id, now)) continue;
                    } else {
                        // Neither the car nor the camera is on a road of the map: straight ahead then.
                        if (!ahead(s, d, lat, lng)) continue;
                        to = d;
                    }
                } else {
                    if (!ahead(s, d, lat, lng)) continue;
                    to = d;
                }
                if (isCur) curNow = to;
                if (to < bestD) {
                    bestD = to;
                    best = s;
                    bestTotal = total;
                }
            }
        }

        if (cur != null) {
            double d = Geo.dist(lat, lng, cur.lat, cur.lng);
            // The camera being approached stays the one shown until it is passed.
            boolean still = curNow >= 0;
            if (d < curMin) {
                curMin = d;
                curMinKmh = kmh;
            }
            boolean passed = (curMin < 200 && d > curMin + 30) || (!still && (curMin < 60 || curAlong >= 0 && curAlong < Math.max(40, spd * 2)));
            curAlong = still ? curNow : Math.max(0, curAlong - moved);
            if (still && !passed) {
                curMissing = 0;
            } else {
                if (!still) curMissing++;
                if (passed || curMissing >= 4) {
                    Site done = cur;
                    cur = null;
                    if (passed) {
                        passedSite = done;
                        passedAt = now;
                        out.info("تعديت " + Site.typeName(done.type) + " " + done.id + ": أقرب مسافة " + Math.round(curMin)
                                + " م وسرعتك عندها " + Math.round(curMinKmh));
                    } else {
                        out.info("انتهى تنبيه " + done.id + " قبل ما تتعداها: آخر مسافة " + Math.round(d) + " م · سرعتك "
                                + Math.round(kmh) + (headingOk ? " · طلعت من طريقها (" + where() + ")" : " · ما فيه اتجاه"));
                        endedId = done.id;
                        endedAt = now;
                        endedHalf = curHalf;
                        endedMuted = curMuted;
                    }
                    if (passed && done.type == Site.SPEED) {
                        boolean stale = stale(done, wall, cfg);
                        if (done.potential() || stale) out.passed(done, stale);
                    }
                    if (best != null && (best.id.equals(done.id) || justPassed(best, now))) best = null;
                }
            }
        }
        if (cur == null && best != null && kmh >= 8) {
            // The same camera again soon after its alert broke off (a stop, a bad reading): carry on
            // quietly instead of starting over with its first sound.
            boolean resumed = best.id.equals(endedId) && now - endedAt < 120_000L;
            cur = best;
            curMin = Geo.dist(lat, lng, best.lat, best.lng);
            curAlong = bestD;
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
                    + " · طريقك " + where()
                    + (cur.potential() ? " · محتمل" : "") + (curMuted ? " · مكتوم" : ""));
            if (loud(cur, cfg) && !resumed) out.sound(SOUND_START, cur.type);
        }
        if (cur != null) alertedAt.put(cur.id, now);
        if (kmh >= 20) passedUnalerted(lat, lng, kmh, now, sites, cfg);

        Alert a = null;
        if (cur != null) {
            // Along the road, as the car will drive it.
            double d = curAlong;
            a = new Alert();
            a.site = cur.copy();
            a.dist = (int) Math.round(d);
            a.total = curTotal;
            a.road = cur.road;
            a.detect = cur.detectSpeed();
            a.level = level(cur.type, kmh, a.road, a.detect);
            a.maybe = cur.potential();
            a.stale = stale(cur, wall, cfg);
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
            findNext(lat, lng, headingOk, focus ? roads : null, now, sites, cfg);
        } else if (moved > 0 && upcomingDist.length > 0) {
            int[] nearer = new int[upcomingDist.length];
            for (int i = 0; i < nearer.length; i++) nearer[i] = (int) Math.max(0, upcomingDist[i] - Math.round(moved));
            upcomingDist = nearer;
        }

        Live l = new Live();
        l.hasFix = true;
        l.time = now;
        l.sure = focus ? sure() : 1f;
        l.onMap = roads == null || matcher.best() != null;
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
        l.upcoming = upcoming;
        l.upcomingDist = upcomingDist;
        if (!upcoming.isEmpty()) {
            l.next = upcoming.get(0);
            l.nextDist = upcomingDist[0];
        }
        return l;
    }

    private String where() {
        if (roadName != null && !roadName.isEmpty()) return roadName;
        return matcher.best() == null ? "خارج طرق الخريطة" : "طريق بدون اسم";
    }

    /** The camera whose road is not certain yet, and since when. */
    private String waitId;
    private long waitSince;
    private long waitLast;

    private boolean wait(String id, long now) {
        if (!id.equals(waitId) || now - waitLast > 3000) {
            waitId = id;
            waitSince = now;
        }
        waitLast = now;
        return now - waitSince < 5000;
    }

    private float sure() {
        Matcher.Spot b = matcher.best();
        if (b == null) return (float) matcher.offRoad();
        double p = 0;
        for (Matcher.Spot s : matcher.spots()) if (s.way.id == b.way.id && s.dir == b.dir) p += s.p;
        return (float) p;
    }

    /** Names the road the car is on, and the road its limit is read for. */
    private void follow(Roads roads, Matcher.Spot spot, long now) {
        if (spot == null) {
            if (now - roadTime > 4000) {
                roadKey = null;
                roadName = "";
            }
        } else {
            roadKey = Roads.key(spot.way);
            roadName = roads.name(spot.way.name);
            roadTime = now;
        }
        if (spot != null && spot.way.name >= 0) {
            limitKey = roadKey;
            limitCls = spot.way.cls;
            limitKeyAt = now;
        } else if (limitKey != null) {
            // Through a slip road, a junction, or a stretch without a name the road's limit goes on;
            // into a street of another kind it does not.
            boolean goesOn = spot == null || (spot.way.flags & Roads.LINK) != 0 || Math.abs(spot.way.cls - limitCls) <= 1;
            if (now - limitKeyAt > (goesOn ? 60_000L : 3000L)) {
                limitKey = spot == null ? null : roadKey;
                limitCls = spot == null ? 0 : spot.way.cls;
                limitKeyAt = now;
            }
        } else {
            limitKey = roadKey;
        }
    }

    /** The road ahead of every likely guess of where the car is; kept for two seconds on the same stretch. */
    private void trace(Roads roads, double lat, double lng, long now) {
        List<Traced> fresh = new ArrayList<>();
        for (Matcher.Spot s : matcher.spots()) {
            if (s.p < 0.04 || fresh.size() >= 6) break;
            long id = s.id();
            Traced t = null;
            for (Traced o : traced) {
                if (o.id == id && now - o.at < 1500 && Geo.dist(o.lat, o.lng, lat, lng) < 2) t = o;
            }
            if (t == null) {
                t = new Traced();
                try {
                    t.path = Path.trace(roads, s, TRACE);
                } catch (RuntimeException e) {
                    continue;
                }
                t.id = id;
                t.lat = lat;
                t.lng = lng;
                t.at = now;
            }
            t.p = s.p;
            fresh.add(t);
        }
        traced = fresh;
    }

    /** How likely a camera is on the car's road ahead (0..1), and the metres to it along that road. */
    private double[] onRoad(Site s) {
        double p = 0;
        double to = -1;
        for (Traced t : traced) {
            double a = t.path.along(s);
            if (a < 0) continue;
            p += t.p;
            if (to < 0) to = a;
        }
        return new double[] {p, to};
    }

    /**
     * The camera just passed, and the ones standing with it: the pair for the other direction, the
     * other corners of the same traffic light. They do not alert behind it.
     */
    private boolean justPassed(Site s, long now) {
        if (passedSite == null || now - passedAt > 60_000L) return false;
        if (s.id.equals(passedSite.id)) return true;
        double apart = Geo.dist(s.lat, s.lng, passedSite.lat, passedSite.lng);
        return apart < (s.type == Site.SIGNAL && passedSite.type == Site.SIGNAL ? 90 : 25) && now - passedAt < 20_000L;
    }

    /** The next cameras ahead within 8 km, along the road when the map knows it. */
    private void findNext(double lat, double lng, boolean headingOk, Roads roads, long now, Sites sites, Config cfg) {
        final List<Site> found = new ArrayList<>();
        final java.util.Map<Site, Double> at = new java.util.IdentityHashMap<>();
        Path road = null;
        Matcher.Spot spot = roads == null ? null : matcher.best();
        if (headingOk && spot != null) {
            try {
                road = Path.trace(roads, spot, 8000);
            } catch (RuntimeException e) {
                road = null;
            }
        }
        if (headingOk && (roads == null || road != null)) {
            for (Site s : sites.near(lat, lng, 8000)) {
                if (!usable(s, cfg) || justPassed(s, now)) continue;
                double d;
                if (roads != null) {
                    d = road.along(s);
                    if (d < 0) continue;
                } else {
                    d = Geo.dist(lat, lng, s.lat, s.lng);
                    if (Geo.diff(Geo.bearing(lat, lng, s.lat, s.lng), heading) > 35) continue;
                    int wb = s.watchBearing();
                    if (wb >= 0 && Geo.diff(heading, wb) > 60) continue;
                }
                found.add(s);
                at.put(s, d);
            }
            java.util.Collections.sort(found, new java.util.Comparator<Site>() {
                @Override
                public int compare(Site a, Site b) {
                    return Double.compare(at.get(a), at.get(b));
                }
            });
        }
        int n = Math.min(3, found.size());
        List<Site> three = new ArrayList<>(n);
        int[] dist = new int[n];
        for (int i = 0; i < n; i++) {
            three.add(found.get(i).copy());
            dist[i] = (int) Math.round(at.get(found.get(i)));
        }
        upcoming = three;
        upcomingDist = dist;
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
    /** The camera beside it (the other direction's, on the same spot) was just alerted: nothing was missed. */
    private boolean twin(Site s, long now, Sites sites) {
        for (Site o : sites.near(s.lat, s.lng, 60)) {
            if (o.id.equals(s.id)) continue;
            Long a = alertedAt.get(o.id);
            if (cur != null && cur.id.equals(o.id) || a != null && now - a < 60_000L) return true;
        }
        return false;
    }

    private void passedUnalerted(double lat, double lng, float kmh, long now, Sites sites, Config cfg) {
        for (Site s : sites.near(lat, lng, 40)) {
            if (!usable(s, cfg)) continue;
            if (cur != null && cur.id.equals(s.id)) continue;
            Long a = alertedAt.get(s.id);
            if (a != null && now - a < 180_000L) continue;
            int wb = s.watchBearing();
            if (wb >= 0 && Geo.diff(heading, wb) > 60) continue;
            double d = Geo.dist(lat, lng, s.lat, s.lng);
            if (d > 30 || twin(s, now, sites)) continue;
            note("miss " + s.id, now, "مريت جنب " + Site.typeName(s.type) + " " + s.id + " (" + Math.round(d) + " م) بدون تنبيه · سرعتك "
                    + Math.round(kmh) + " · طريقك " + where());
        }
    }

    private boolean ahead(Site s, double d, double lat, double lng) {
        if (d < 40) return true;
        double ang = Geo.diff(Geo.bearing(lat, lng, s.lat, s.lng), heading);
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
    private int roadLimit(double lat, double lng, boolean useHeading, long now, Sites sites, Config cfg) {
        String roadKey = limitKey;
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
