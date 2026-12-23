package com.carunit.cams;

/** One camera site from the sites file or added in the app. */
final class Site {
    /** Speed cameras move between the possible sites. */
    static final int SPEED = 0;
    /** Seat belt and phone cameras (fixed). */
    static final int BELT = 1;
    /** Traffic light cameras (fixed); they also catch speed at a fixed 80. */
    static final int SIGNAL = 2;
    /** Fixed speed cameras: always there, never asked about. */
    static final int FIXED = 3;
    /** A speed limit point: no alert, it only gives the road its limit. */
    static final int LIMIT = 4;

    /** Types 0..CAM_TYPES-1 are cameras that alert. */
    static final int CAM_TYPES = 4;
    static final int TYPES = 5;

    /** bearing value for a site the user said is watched both ways. */
    static final int BOTH = -2;

    /** A possible speed site with no camera seen there yet. */
    static final int POTENTIAL = 0;
    /** A speed site the user confirmed. */
    static final int CONFIRMED = 1;

    static final int SIGNAL_DETECT = 80;

    String id = "";
    double lat;
    double lng;
    int type = SPEED;
    /** Road speed limit, 0 when unknown. */
    int road;
    /** Detection speed from the file, 0 to work it out from the road speed. */
    int detect;
    /** Direction the camera watches (degrees); -1 not given (worked out from the road), BOTH both ways. */
    int bearing = -1;
    int status = POTENTIAL;
    long confirmedAt;
    boolean muted;
    boolean manual;
    String note = "";
    /** Road this site sits on (from the roads data), "" when none, null when not worked out yet. */
    String roadKey;
    /**
     * The ways it watches, as "id:dir,id:dir" (dir 1 as drawn, -1 against, 0 both), "" when it is on
     * no known road, null when not worked out yet.
     */
    String ways;
    /** The ways the driver said this camera does not watch (same form), "" when none. */
    String away = "";
    private Ways onWays;
    private Ways notWays;
    /** Travel direction of the one-way carriageway the site sits on, -1 when the road is two-way. */
    int autoBearing = -1;

    Site copy() {
        Site s = new Site();
        s.id = id;
        s.lat = lat;
        s.lng = lng;
        s.type = type;
        s.road = road;
        s.detect = detect;
        s.bearing = bearing;
        s.status = status;
        s.confirmedAt = confirmedAt;
        s.muted = muted;
        s.manual = manual;
        s.note = note;
        s.roadKey = roadKey;
        s.ways = ways;
        s.away = away;
        s.autoBearing = autoBearing;
        return s;
    }

    /** Whether the roads it watches are known. */
    boolean placed() {
        return ways != null && !ways.isEmpty();
    }

    /** Whether it watches cars going this way (1 as drawn, -1 against) on a way of the map. */
    boolean on(long way, int dir) {
        if (!placed()) return false;
        if (onWays == null || !onWays.text.equals(ways)) onWays = new Ways(ways);
        return onWays.has(way, dir);
    }

    /** Whether the driver said it does not watch this way. */
    boolean not(long way, int dir) {
        if (away.isEmpty()) return false;
        if (notWays == null || !notWays.text.equals(away)) notWays = new Ways(away);
        return notWays.has(way, dir);
    }

    /** Its place, type or speed changed: its road has to be worked out again. */
    void unplace() {
        roadKey = null;
        ways = null;
        autoBearing = -1;
    }

    /** A list of ways "id:dir,id:dir", read once. */
    private static final class Ways {
        final String text;
        private final long[] ids;
        private final int[] dirs;

        Ways(String text) {
            this.text = text;
            String[] p = text.split(",");
            ids = new long[p.length];
            dirs = new int[p.length];
            for (int i = 0; i < p.length; i++) {
                int c = p[i].indexOf(':');
                try {
                    ids[i] = Long.parseLong(c < 0 ? p[i] : p[i].substring(0, c));
                    dirs[i] = c < 0 ? 0 : Integer.parseInt(p[i].substring(c + 1));
                } catch (NumberFormatException e) {
                    ids[i] = -1;
                }
            }
        }

        boolean has(long way, int dir) {
            for (int i = 0; i < ids.length; i++) if (ids[i] == way && (dirs[i] == 0 || dirs[i] == dir)) return true;
            return false;
        }
    }

    /** Fixed cameras are always there; a speed site only once it is confirmed. */
    boolean confirmed() {
        return type != SPEED || status == CONFIRMED;
    }

    /** The direction the camera watches: from the file, else from its one-way carriageway. */
    int watchBearing() {
        if (bearing >= 0) return bearing;
        if (bearing == BOTH) return -1;
        return autoBearing;
    }

    boolean camera() {
        return type >= 0 && type < CAM_TYPES;
    }

    /** Fixed cameras (fixed speed, belt and phone, lights) are always confirmed. */
    boolean fixed() {
        return type == FIXED || type == BELT || type == SIGNAL;
    }

    boolean potential() {
        return type == SPEED && status != CONFIRMED;
    }

    /** Speed that triggers the camera: the file's value, 80 for lights, else worked out from the road speed. */
    int detectSpeed() {
        if (type == BELT || type == LIMIT) return 0;
        if (detect > 0) return detect;
        if (type == SIGNAL) return SIGNAL_DETECT;
        return detectFor(road);
    }

    /** The usual detection speed for a road speed: +11, or +6 from 140 up (120 -> 131, 140 -> 146). */
    static int detectFor(int road) {
        if (road <= 0) return 0;
        return road >= 140 ? road + 6 : road + 11;
    }

    String typeName() {
        switch (type) {
            case BELT:
                return "حزام وجوال";
            case SIGNAL:
                return "إشارة";
            case FIXED:
                return "سرعة ثابتة";
            case LIMIT:
                return "حد سرعة";
            default:
                return "سرعة";
        }
    }

    static String typeName(int type) {
        Site s = new Site();
        s.type = type;
        return s.typeName();
    }

    static int parseType(String raw) {
        String n = Text.norm(raw);
        if (n.isEmpty()) return SPEED;
        if (n.contains("حدسرعه") || n.contains("حدالسرعه") || n.contains("speedlimit") || n.equals("limit")
                || n.equals("حد") || n.contains("تحديدسرعه")) return LIMIT;
        if (n.contains("اشار") || n.contains("signal") || n.contains("light") || n.contains("red")) return SIGNAL;
        if (n.contains("حزام") || n.contains("جوال") || n.contains("هاتف") || n.contains("belt")
                || n.contains("phone") || n.contains("seat")) return BELT;
        if (n.contains("ثابت") || n.contains("fix") || n.contains("static")) return FIXED;
        return SPEED;
    }
}
